package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The lights of the whole saved world, for the renderer to draw far away as points of light (FAR_LIGHTS): the city at night, kilometres off, where neither the
 * sections nor the far terrain have a lamp of their own (a far terrain cell is 4 to 64 blocks and has one block).
 *
 * Only with a world of this computer (single player, or opened to LAN): the integrated server's region files are read. A thread of its own lists the chunks
 * that the region files have (their headers), the nearest regions first, and reads them one at a time through the server's own chunk storage
 * (ChunkMap.read, its IO worker: what it has not written yet comes from memory), so it never waits on, or for, the server thread. Of each section it takes the
 * states that give light (MIN_LEVEL and up; not fluids or fire, whose fields the near light manager makes lights of) and of those only the blocks with a side
 * that is not covered by a full opaque block of the same section: the inside of a glowstone wall is never seen.
 *
 * What a region gives goes to the renderer in one frame. The results are kept on the client thread, so a new connection gets them again without a new scan;
 * another dimension, another world or a disconnect forgets them. Chunks that change while the game runs are not read again (the near lights are the sections').
 */
final class FarLights {
    /** The weakest light that is drawn far away: a redstone torch (7) is, a candle (3) or magma (3) is not. */
    private static final int MIN_LEVEL = 6;
    /** Most lights one region frame carries (they are kept in the order they were found): a frame of 15 bytes a light. */
    private static final int MAX_PER_REGION = 200_000;
    private static final Pattern REGION_NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    private final BridgeConnection connection;
    private final BridgeConfig config;
    private final ConcurrentLinkedQueue<RegionLights> found = new ConcurrentLinkedQueue<>();
    /** Client thread: what each region gave, by region x, z, as sent. */
    private final Map<Long, byte[]> sent = new LinkedHashMap<>();
    private final IdentityHashMap<BlockState, int[]> infos = new IdentityHashMap<>();
    /** Frames of sent that a new connection has not been given yet. */
    private final ArrayDeque<byte[]> resend = new ArrayDeque<>();
    private Scan scan;
    private String world;
    private Map<String, Integer> blockColors = Map.of();
    private int epoch = -1;

    FarLights(BridgeConnection connection, BridgeConfig config) {
        this.connection = connection;
        this.config = config;
    }

    /** One region file's lights: world block x, y, z for each, and its state. */
    private record RegionLights(Scan scan, int regionX, int regionZ, int[] positions, BlockState[] states, int count) {
    }

    /** Whether the save is scanned for far lights in the Distant Horizons far mode: off (no far lights with Distant Horizons). */
    private static final boolean SCAN_FOR_DH = false;

    void tick(Minecraft client) {
        ClientLevel level = client.level;
        IntegratedServer server = client.getSingleplayerServer();
        // With TMCGI's own far terrain, the renderer finds the far lights in the region files as it reads them (every format, with a test of whether they
        // can be seen). This scan was for the Distant Horizons path; there are no far lights with Distant Horizons, and it stays
        // off (SCAN_FOR_DH).
        if (!SCAN_FOR_DH || !config.farLights || !LodManager.useDh() || level == null || server == null) {
            forget();
            return;
        }
        Map<String, Integer> next = dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.blockColors();
        if (blockColors != next) {
            forget();
            infos.clear();
            blockColors = next;
        }
        ServerLevel serverLevel = server.getLevel(level.dimension());
        if (serverLevel == null) {
            forget();
            return;
        }
        // The same world in the same dimension: the level the server has for it (a new one after the player left and came back).
        String key = System.identityHashCode(serverLevel) + " " + level.dimension().location();
        if (!key.equals(world)) {
            forget();
            world = key;
            Path folder = DimensionType.getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT)).resolve("region");
            int cameraX = client.gameRenderer.getMainCamera().getBlockPosition().getX() >> 4;
            int cameraZ = client.gameRenderer.getMainCamera().getBlockPosition().getZ() >> 4;
            scan = new Scan(serverLevel.getChunkSource().chunkMap, folder, cameraX, cameraZ, found);
            scan.start();
        }
        if (!connection.isConnected()) {
            return;
        }
        if (connection.epoch() != epoch) {
            // A new connection (or the renderer fell behind and starts over): it knows none of them.
            epoch = connection.epoch();
            connection.send(BridgeProtocol.farLightsClear());
            // Again a few a tick, as they came: all at once could be more than the queue takes, and it would start over again.
            resend.clear();
            resend.addAll(sent.values());
        }
        int budget = 4;
        while (budget > 0 && !resend.isEmpty()) {
            connection.send(resend.poll());
            budget--;
        }
        // A few regions a tick: each needs the colour of its new states (EmitterColor reads the textures, here on the client thread).
        for (int i = 0; i < budget; i++) {
            RegionLights region = found.poll();
            if (region == null) {
                break;
            }
            if (region.scan() != scan) {
                continue;
            }
            byte[] frame = frame(region);
            sent.put(regionKey(region.regionX(), region.regionZ()), frame);
            connection.send(frame);
        }
    }

    void stop() {
        forget();
    }

    private void forget() {
        if (scan != null) {
            scan.cancel();
            scan = null;
        }
        found.clear();
        if (world != null && !sent.isEmpty() && connection.isConnected() && connection.epoch() == epoch) {
            connection.send(BridgeProtocol.farLightsClear());
        }
        sent.clear();
        resend.clear();
        world = null;
    }

    private static long regionKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    private byte[] frame(RegionLights region) {
        int[] levels = new int[region.count()];
        int[] flags = new int[region.count()];
        int[] colors = new int[region.count()];
        for (int i = 0; i < region.count(); i++) {
            BlockState state = region.states()[i];
            int[] info = infos.computeIfAbsent(state, s -> {
                int color = EmitterColor.of(s);
                return new int[] {Math.min(s.getLightEmission(), 15), (s.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO) ? 1 : 0) | (color >= 0 ? 2 : 0), Math.max(color, 0)};
            });
            levels[i] = info[0];
            flags[i] = info[1];
            colors[i] = info[2];
        }
        return BridgeProtocol.farLights(region.regionX(), region.regionZ(), region.positions(), levels, flags, colors, region.count());
    }

    /** The thread that reads the region files. */
    /** Whether a block state is a far light (for the renderer's own far lights, see LodManager.lookOf). */
    static boolean isFarEmitter(BlockState state) {
        return Scan.isFarEmitter(state);
    }

    private static final class Scan extends Thread {
        private final ChunkMap storage;
        private final Path folder;
        private final int cameraX;
        private final int cameraZ;
        private final ConcurrentLinkedQueue<RegionLights> out;
        private volatile boolean cancelled;
        /** The block states of palette entries, by their tag's text: a city has few kinds of blocks. */
        private final Map<String, BlockState> states = new HashMap<>();
        private final Map<BlockState, Boolean> emitters = new IdentityHashMap<>();
        /** The region being read: world x, y, z of each light found so far, and its state. */
        private int[] positions;
        private BlockState[] foundStates;
        private int count;

        Scan(ChunkMap storage, Path folder, int cameraX, int cameraZ, ConcurrentLinkedQueue<RegionLights> out) {
            super("TMCGI-FarLights");
            this.storage = storage;
            this.folder = folder;
            this.cameraX = cameraX;
            this.cameraZ = cameraZ;
            this.out = out;
            setDaemon(true);
            setPriority(Thread.MIN_PRIORITY);
        }

        void cancel() {
            cancelled = true;
        }

        @Override
        public void run() {
            long start = System.nanoTime();
            List<int[]> regions = new ArrayList<>();
            try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "r.*.mca")) {
                for (Path file : files) {
                    Matcher name = REGION_NAME.matcher(file.getFileName().toString());
                    if (name.matches()) {
                        regions.add(new int[] {Integer.parseInt(name.group(1)), Integer.parseInt(name.group(2))});
                    }
                }
            } catch (IOException e) {
                TmcgiUeBridgeClient.LOGGER.info("Far lights: no region files in {} ({})", folder, e.toString());
                return;
            }
            // The nearest regions first, so that what is around the player lights up first.
            int cameraRegionX = cameraX >> 5;
            int cameraRegionZ = cameraZ >> 5;
            regions.sort((a, b) -> Long.compare(distance(a[0] - cameraRegionX, a[1] - cameraRegionZ), distance(b[0] - cameraRegionX, b[1] - cameraRegionZ)));
            int chunks = 0;
            int lights = 0;
            int failed = 0;
            for (int[] region : regions) {
                if (cancelled) {
                    return;
                }
                boolean[] present = presentChunks(folder.resolve("r." + region[0] + "." + region[1] + ".mca"));
                if (present == null) {
                    continue;
                }
                positions = new int[3 * 1024];
                foundStates = new BlockState[1024];
                count = 0;
                for (int index = 0; index < 1024 && count < MAX_PER_REGION; index++) {
                    if (!present[index] || cancelled) {
                        continue;
                    }
                    int chunkX = (region[0] << 5) + (index & 31);
                    int chunkZ = (region[1] << 5) + (index >> 5);
                    CompoundTag tag;
                    try {
                        // One at a time, and waited for: the server's IO worker is not flooded, and the chunks the player walks into still load at once.
                        Optional<CompoundTag> read = storage.read(new ChunkPos(chunkX, chunkZ)).get(30, TimeUnit.SECONDS);
                        if (read.isEmpty()) {
                            continue;
                        }
                        tag = read.get();
                    } catch (Exception e) {
                        if (cancelled) {
                            return;
                        }
                        // The world was closed under the scan, or a chunk cannot be read: the rest goes on, a closed world ends it.
                        if (++failed > 64) {
                            TmcgiUeBridgeClient.LOGGER.info("Far lights: stopped after {} chunks could not be read ({})", failed, e.toString());
                            return;
                        }
                        continue;
                    }
                    chunks++;
                    int before = count;
                    try {
                        readChunk(tag, chunkX, chunkZ);
                    } catch (RuntimeException e) {
                        // A chunk in a form this does not know: what it gave so far is dropped.
                        count = before;
                    }
                }
                if (count > 0) {
                    lights += count;
                    out.add(new RegionLights(this, region[0], region[1], positions, foundStates, count));
                }
            }
            TmcgiUeBridgeClient.LOGGER.info("Far lights: {} lights in {} chunks of {} regions, read in {} s", lights, chunks, regions.size(),
                String.format("%.1f", (System.nanoTime() - start) / 1e9));
        }

        private static long distance(int x, int z) {
            return (long) x * x + (long) z * z;
        }

        /** Which of the 32 x 32 chunks a region file has: its header's offsets. Null when it cannot be read. */
        private static boolean[] presentChunks(Path file) {
            ByteBuffer header = ByteBuffer.allocate(4096);
            try (SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.READ)) {
                while (header.hasRemaining() && channel.read(header) > 0) {
                }
            } catch (IOException e) {
                return null;
            }
            if (header.position() < 4096) {
                return null;
            }
            header.flip();
            boolean[] present = new boolean[1024];
            for (int i = 0; i < 1024; i++) {
                present[i] = header.getInt(i * 4) != 0;
            }
            return present;
        }

        /** Appends the exposed emitters of a chunk's sections to the region's (positions, foundStates, count). */
        private void readChunk(CompoundTag tag, int chunkX, int chunkZ) {
            ListTag sections = tag.getList("sections", Tag.TAG_COMPOUND);
            short[] indices = new short[4096];
            for (int s = 0; s < sections.size(); s++) {
                CompoundTag section = sections.getCompound(s);
                CompoundTag blockStates = section.getCompound("block_states");
                ListTag palette = blockStates.getList("palette", Tag.TAG_COMPOUND);
                if (palette.isEmpty()) {
                    continue;
                }
                BlockState[] paletteStates = new BlockState[palette.size()];
                boolean anyEmitter = false;
                for (int p = 0; p < paletteStates.length; p++) {
                    CompoundTag entry = palette.getCompound(p);
                    BlockState state = states.computeIfAbsent(entry.toString(), text -> NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry));
                    paletteStates[p] = state;
                    anyEmitter |= emitters.computeIfAbsent(state, Scan::isFarEmitter);
                }
                if (!anyEmitter) {
                    continue;
                }
                boolean[] emits = new boolean[paletteStates.length];
                boolean[] covers = new boolean[paletteStates.length];
                for (int p = 0; p < paletteStates.length; p++) {
                    emits[p] = emitters.get(paletteStates[p]);
                    covers[p] = paletteStates[p].isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO);
                }
                if (paletteStates.length == 1) {
                    Arrays.fill(indices, (short) 0);
                } else {
                    long[] data = blockStates.contains("data", Tag.TAG_LONG_ARRAY) ? blockStates.getLongArray("data") : null;
                    if (data == null) {
                        continue;
                    }
                    int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(paletteStates.length - 1));
                    int perLong = 64 / bits;
                    long mask = (1L << bits) - 1;
                    if (data.length < (4096 + perLong - 1) / perLong) {
                        continue;
                    }
                    for (int i = 0; i < 4096; i++) {
                        int value = (int) ((data[i / perLong] >>> ((i % perLong) * bits)) & mask);
                        indices[i] = (short) (value < paletteStates.length ? value : 0);
                    }
                }
                int sectionY = section.getByte("Y");
                for (int i = 0; i < 4096; i++) {
                    if (!emits[indices[i]]) {
                        continue;
                    }
                    int x = i & 15;
                    int z = (i >> 4) & 15;
                    int y = i >> 8;
                    // Covered on all six sides inside the section: never seen. A side at the section's edge counts as open.
                    if (x > 0 && x < 15 && y > 0 && y < 15 && z > 0 && z < 15 && covers[indices[i - 1]] && covers[indices[i + 1]] && covers[indices[i - 16]]
                        && covers[indices[i + 16]] && covers[indices[i - 256]] && covers[indices[i + 256]]) {
                        continue;
                    }
                    if (count >= MAX_PER_REGION) {
                        return;
                    }
                    if (count >= foundStates.length) {
                        foundStates = Arrays.copyOf(foundStates, foundStates.length * 2);
                        positions = Arrays.copyOf(positions, foundStates.length * 3);
                    }
                    positions[count * 3] = (chunkX << 4) + x;
                    positions[count * 3 + 1] = (sectionY << 4) + y;
                    positions[count * 3 + 2] = (chunkZ << 4) + z;
                    foundStates[count] = paletteStates[indices[i]];
                    count++;
                }
            }
        }

        /** Lamps, lanterns, torches and the like; not fluids (lava) and fire, whose fields the near light manager makes lights of, nor the dim ones. */
        static boolean isFarEmitter(BlockState state) {
            return state.getLightEmission() >= MIN_LEVEL && !state.liquid() && !(state.getBlock() instanceof BaseFireBlock);
        }
    }
}
