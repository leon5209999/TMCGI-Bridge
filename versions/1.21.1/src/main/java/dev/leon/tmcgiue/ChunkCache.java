package dev.leon.tmcgiue;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The far terrain in a world of a server (with "allow terrain preloading" on): the mod has no region files there, so the chunks the player's own game receives are kept in
 * region files of its own, in the game folder (tmcgi/farcache/&lt;server&gt;/&lt;world&gt;/&lt;dimension&gt;/region/r.x.z.mca, the format of a saved world), and the renderer reads those as it reads a
 * saved world's (FAR_WORLD). What the player has been to is there the next time, and the far terrain shows it from further away than the server sends.
 * <p>
 * The client thread does the least: when a chunk comes in (and when it goes), it copies the paletted containers of its sections (a few microseconds each; nothing else is read of the
 * chunk), and a thread of its own turns the copies into the chunk's NBT (Minecraft's own codecs, the same layout the game saves) and writes it. When the writer is behind, chunks
 * are dropped rather than kept (they come again, or not: only a cache). Block changes since the chunk came in are in the copy made when it goes.
 * <p>
 * The world is the level's hashed seed, not only the server and dimension: the worlds behind one address of a proxy network
 * (BungeeCord, Velocity: a lobby, a survival world) have the same dimension names, and their chunks would go into the same files, the far terrain showing both at once.
 * <p>
 * Only blocks and biomes are kept: no light, no entities. It is a cache of what the server showed, never of anything the server did not send; deleting the folder loses nothing but time.
 */
final class ChunkCache {
    private static final int MAX_PENDING = 768;
    private static final int MAX_OPEN_REGIONS = 8;
    private static volatile ChunkCache instance;

    /** The copies of a chunk's sections, made on the client thread. */
    private record Snapshot(Path folder, ResourceKey<Level> dimension, PalettedContainerFactory factory, int x, int z, int minSectionY, int dataVersion,
                            PalettedContainer<BlockState>[] states, PalettedContainerRO<Holder<Biome>>[] biomes, boolean[] empty) {
    }

    private final BlockingQueue<Snapshot> pending = new ArrayBlockingQueue<>(MAX_PENDING);
    private final Thread thread;
    private final Map<Path, RegionFile> open = new LinkedHashMap<>(16, 0.75f, true);
    private final AtomicLong written = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private volatile boolean stopped;
    private long lastLog;

    private ChunkCache() {
        thread = new Thread(this::run, "TMCGI-ChunkCache");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    static synchronized void start() {
        if (instance == null) {
            instance = new ChunkCache();
        }
    }

    static synchronized void stop() {
        ChunkCache cache = instance;
        if (cache != null) {
            cache.stopped = true;
            cache.thread.interrupt();
            instance = null;
        }
    }

    /** Whether the game is in a world of a server that chunks are cached for: a server (not this computer's), known by its address, and the setting on. */
    static boolean active(Minecraft client) {
        if (!TmcgiSettings.farPreloadUsed() || client == null || client.level == null || client.getSingleplayerServer() != null) {
            return false;
        }
        ServerData server = client.getCurrentServer();
        return server != null && server.ip != null && !server.ip.isBlank();
    }

    /** The level regionFolder last worked out the folder for, and that folder: asked every tick, made once per level (a new world, a new dimension, a new server). */
    private static ClientLevel folderLevel;
    private static String folderOfLevel;

    /** The folder of the cached region files of the world the client is in (made), null when none is kept for it. Client thread. */
    static String regionFolder(Minecraft client) {
        if (!active(client)) {
            return null;
        }
        ClientLevel level = client.level;
        if (level == folderLevel) {
            return folderOfLevel;
        }
        Path folder = folderOf(client.getCurrentServer(), level);
        String path;
        try {
            Files.createDirectories(folder);
            path = folder.toAbsolutePath().toString();
        } catch (IOException e) {
            path = null;
        }
        folderLevel = level;
        folderOfLevel = path;
        return path;
    }

    private static Path folderOf(ServerData server, ClientLevel level) {
        String id = level.dimension().location().toString().replace(':', '_').replaceAll("[^A-Za-z0-9_.-]", "_");
        long seed = ((dev.leon.tmcgiue.mixin.BiomeManagerAccessor) level.getBiomeManager()).tmcgiue$biomeZoomSeed();
        return FabricLoader.getInstance().getGameDir().resolve("tmcgi").resolve("farcache").resolve(serverKey(server)).resolve("world-" + HexFormat.of().toHexDigits(seed))
            .resolve(id).resolve("region");
    }

    /** A folder name for the server: its address (as the player typed it, lower case), cleaned, and a short hash of it (two addresses that clean to the same text stay apart). */
    private static String serverKey(ServerData server) {
        String ip = server.ip.trim().toLowerCase(java.util.Locale.ROOT);
        String clean = ip.replaceAll("[^a-z0-9._-]", "_");
        if (clean.length() > 48) {
            clean = clean.substring(0, 48);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(ip.getBytes(StandardCharsets.UTF_8));
            return clean + "-" + HexFormat.of().formatHex(digest, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            return clean;
        }
    }

    /** Client thread: a chunk came in (or is going: the final state), its copies are queued for the writer. */
    static void onChunk(ClientLevel level, LevelChunk chunk) {
        ChunkCache cache = instance;
        Minecraft client = Minecraft.getInstance();
        if (cache == null || !active(client) || level != client.level) {
            return;
        }
        try {
            LevelChunkSection[] sections = chunk.getSections();
            @SuppressWarnings("unchecked")
            PalettedContainer<BlockState>[] states = new PalettedContainer[sections.length];
            @SuppressWarnings("unchecked")
            PalettedContainerRO<Holder<Biome>>[] biomes = new PalettedContainerRO[sections.length];
            boolean[] empty = new boolean[sections.length];
            for (int i = 0; i < sections.length; i++) {
                LevelChunkSection section = sections[i];
                // The blocks of a section of air alone are left out (the reader takes a section that is not there as air).
                empty[i] = section.hasOnlyAir();
                if (!empty[i]) {
                    states[i] = section.getStates().copy();
                }
                // 1.21.1: getBiomes gives the read-only view of what is a PalettedContainer (26.3: PalettedContainerRO.copy).
                biomes[i] = section.getBiomes() instanceof PalettedContainer<Holder<Biome>> container ? container.copy() : section.getBiomes().recreate();
            }
            ChunkPos pos = chunk.getPos();
            Snapshot snapshot = new Snapshot(folderOf(client.getCurrentServer(), level), level.dimension(), PalettedContainerFactory.of(level.registryAccess()), pos.x, pos.z,
                level.getMinSection(), SharedConstants.getCurrentVersion().getDataVersion().getVersion(), states, biomes, empty);
            if (!cache.pending.offer(snapshot)) {
                cache.dropped.incrementAndGet();
            }
        } catch (RuntimeException e) {
            // A chunk that cannot be copied is not cached.
        }
    }

    private void run() {
        while (!stopped) {
            Snapshot snapshot;
            try {
                snapshot = pending.take();
            } catch (InterruptedException e) {
                break;
            }
            try {
                write(snapshot);
                written.incrementAndGet();
            } catch (IOException | RuntimeException e) {
                TmcgiUeBridgeClient.LOGGER.warn("Chunk cache: chunk {}, {} not written: {}", snapshot.x(), snapshot.z(), e.toString());
            }
            long now = System.currentTimeMillis();
            if (now - lastLog > 60_000L && written.get() > 0) {
                lastLog = now;
                TmcgiUeBridgeClient.LOGGER.info("Chunk cache: {} chunks written, {} dropped (the writer was behind)", written.get(), dropped.get());
            }
        }
        for (RegionFile file : open.values()) {
            try {
                file.close();
            } catch (IOException ignored) {
                // Closing at the end.
            }
        }
        open.clear();
    }

    private RegionFile regionFile(Snapshot snapshot) throws IOException {
        int regionX = Math.floorDiv(snapshot.x(), 32);
        int regionZ = Math.floorDiv(snapshot.z(), 32);
        Path folder = snapshot.folder();
        Path file = folder.resolve("r." + regionX + "." + regionZ + ".mca");
        RegionFile region = open.get(file);
        if (region != null) {
            return region;
        }
        Files.createDirectories(folder);
        region = new RegionFile(new net.minecraft.world.level.chunk.storage.RegionStorageInfo("tmcgi", snapshot.dimension(), "chunk"), file, folder, RegionFileVersion.VERSION_DEFLATE, false);
        open.put(file, region);
        while (open.size() > MAX_OPEN_REGIONS) {
            Map.Entry<Path, RegionFile> eldest = open.entrySet().iterator().next();
            open.remove(eldest.getKey());
            eldest.getValue().close();
        }
        return region;
    }

    /** The chunk's NBT as the game saves a chunk of 1.18 and later (the part the far terrain reads), into its region file. */
    private void write(Snapshot snapshot) throws IOException {
        PalettedContainerFactory factory = snapshot.factory();
        ListTag sections = new ListTag();
        for (int i = 0; i < snapshot.states().length; i++) {
            CompoundTag section = new CompoundTag();
            section.putByte("Y", (byte) (snapshot.minSectionY() + i));
            if (!snapshot.empty()[i]) {
                Tag blocks = factory.blockStatesContainerCodec().encodeStart(NbtOps.INSTANCE, snapshot.states()[i]).result().orElse(null);
                if (blocks == null) {
                    continue;
                }
                section.put("block_states", blocks);
            }
            Tag biome = factory.biomeContainerCodec().encodeStart(NbtOps.INSTANCE, snapshot.biomes()[i]).result().orElse(null);
            if (biome != null) {
                section.put("biomes", biome);
            }
            sections.add(section);
        }
        CompoundTag root = new CompoundTag();
        root.putInt("DataVersion", snapshot.dataVersion());
        root.putInt("xPos", snapshot.x());
        root.putInt("zPos", snapshot.z());
        root.putInt("yPos", snapshot.minSectionY());
        root.putString("Status", "minecraft:full");
        root.put("sections", sections);
        RegionFile region = regionFile(snapshot);
        try (DataOutputStream out = region.getChunkDataOutputStream(new ChunkPos(snapshot.x(), snapshot.z()))) {
            NbtIo.write(root, out);
        }
    }
}
