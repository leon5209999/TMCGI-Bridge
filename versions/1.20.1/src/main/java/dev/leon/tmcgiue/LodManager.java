package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelResource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The far terrain: what Distant Horizons has beyond the chunks that are sent as sections, in tiles that get coarser with the distance, sent to the renderer as heights and
 * colours (LOD_TILE), a few thousand cells for each tile, never a block at a time.
 *
 * The tiles are a quad tree: a square of 64 x 64 cells, whose cells are 4 blocks (near) to 64 blocks (far) wide, is split into four of half the size while it is near the camera
 * (closer than two of its own widths), so the cells are about as big on the screen everywhere and there are about a hundred tiles in all (never more than MAX_TILES: the
 * renderer makes one mesh for each). Tiles that lie inside the chunks that are sent as sections are not made. The squares that are in the way of a new tile stay until it is
 * there.
 *
 * Distant Horizons is read on threads of its own (see DhLodSource). Everything happens on them: the client thread only tells where the camera is (tick) and, when a block state
 * is new, works out its colour (it owns the models). Nothing is done when Distant Horizons is not installed.
 *
 * With the player's far mode TMCGI the renderer makes the far terrain itself, from the region files of a world of this computer: this only tells it where they are
 * (FAR_WORLD) and how far the far terrain goes (LOD_VIEW, the player's far.distance), and answers what it asks of block states (LOOK_REQUEST: their colours and
 * sprites in the palette, their kind and light level, LOD_NAMES). In a world of a server there is no far terrain then.
 */
final class LodManager {
    /**
     * The far mode in use (TmcgiSettings.farMode, Terrain / Far Terrain page): Distant Horizons is read only with its mode; with TMCGI's the renderer makes the far
     * terrain from the region files; off, neither. A change of the setting restarts the renderer (TmcgiSettings.changed,
     * applied when the TMCGI page is left), and the mode is taken anew with each connection: one renderer only ever sees one far terrain.
     */
    private static volatile int activeMode = TmcgiSettings.farMode;
    /** The connection the mode was taken for. */
    private int modeGeneration = Integer.MIN_VALUE;

    static boolean useDh() {
        return activeMode == TmcgiSettings.FAR_MODE_DH;
    }

    private static boolean useNative() {
        return activeMode == TmcgiSettings.FAR_MODE_TMCGI;
    }
    static final int KIND_AIR = 0, KIND_SOLID = 1, KIND_WATER = 2, KIND_LOOSE = 3;
    private static volatile LodManager instance;
    /** Block state texts the renderer asked about, waiting for the worker. */
    private final ConcurrentLinkedQueue<List<String>> lookRequests = new ConcurrentLinkedQueue<>();
    /** Per block state text that was answered: {palette id, kind, light level}. */
    private final Map<String, int[]> answered = new ConcurrentHashMap<>();
    /** Biome ids the renderer asked about (BIOME_REQUEST), waiting for the worker. */
    private final ConcurrentLinkedQueue<List<String>> biomeRequests = new ConcurrentLinkedQueue<>();
    /** Per biome id that was answered: {known, grass, foliage, water} (0xRRGGBB). */
    private final Map<String, int[]> biomeAnswered = new ConcurrentHashMap<>();
    /** The colours of a biome this game does not have (Minecraft's plains). */
    private static final int[] PLAINS_COLORS = {0, 0x91BD59, 0x77AB2F, 0x3F76E4};
    /** Dimension and folder of the FAR_WORLD that was sent, null for none. */
    private String sentWorld;
    private static final int CELLS = 64;
    private static final int MAX_LEVEL = 6;
    /** The finest cells are one block wide, only close to the camera; a level up doubles them, to 64 at level 6. */
    private static final int MIN_CELL = 1;
    /** Cells up to this wide keep the things that are under the top of their column (a tree: its trunk under the crown). */
    private static final int STACKED_CELL = 4;
    private static final int MAX_TILES = 220;
    private static final double SPLIT = 2.5;
    /**
     * Tiles are made even inside the chunks that are sent as sections, as far in as this many chunks: the renderer leaves out of them only what the sections really cover
     * (chunks that are not loaded yet, or not built yet, show the far terrain instead of a gap).
     */
    private static final int HOLE_MARGIN = 5;
    private static final long JOB_TIMEOUT_MILLIS = 60_000;
    private static final long FAILED_RETRY_MILLIS = 30_000;
    private static final int JOBS = 2;

    private record Snapshot(double x, double z, int chunkX, int chunkZ, int radius, String dimension, String regionFolder, int minY, int height) {
    }

    /** A tile: its level (cells are MIN_CELL << level blocks), and its place in the grid of tiles of that level. */
    record Key(int level, int x, int z) {
        int cell() {
            return MIN_CELL << level;
        }

        int span() {
            return CELLS * cell();
        }

        int minX() {
            return x * span();
        }

        int minZ() {
            return z * span();
        }
    }

    private static final class Loaded {
        int hash;
        TileData data;
        byte[] frame;
        long at;
    }

    private volatile int loadedLogged;
    private final BridgeConnection connection;
    private ChunkPreloader preloader;
    private final SectionTracker tracker;
    private final BridgeConfig config;
    private final DhLodSource source = new DhLodSource();
    private final LodPalette palette = new LodPalette();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(daemon("TMCGI-LOD"));
    private final ExecutorService jobs = Executors.newFixedThreadPool(JOBS, daemon("TMCGI-LOD-Read"));
    private final Map<Key, Loaded> loaded = new ConcurrentHashMap<>();
    private final Map<Key, Future<?>> running = new ConcurrentHashMap<>();
    private final Map<Key, Long> runningSince = new ConcurrentHashMap<>();
    private final Map<Key, Long> failedAt = new ConcurrentHashMap<>();

    private volatile Snapshot snapshot;
    private volatile boolean stopped;

    private String dimension;
    private DhLodSource.Level level;
    private long lastFind;
    private int generation = -1;
    private int clears;
    private int overflows;
    private List<Key> desired = List.of();
    private double plannedX = Double.NaN;
    private double plannedZ;
    private int plannedRadius = -1;
    private int plannedLod = -1;
    private int sentChunkX = Integer.MIN_VALUE;
    private int sentChunkZ;
    private int sentRadius = -1;
    private int sentLod = -1;
    private boolean viewEnabled;
    private long lastView;
    private boolean announced;
    private volatile int loggedTiles;

    LodManager(BridgeConnection connection, SectionTracker tracker, BridgeConfig config) {
        this.connection = connection;
        this.tracker = tracker;
        this.config = config;
        instance = this;
        if (config.lod) {
            worker.scheduleWithFixedDelay(this::stepSafely, 1000, 250, TimeUnit.MILLISECONDS);
            // Has the game's chunk system make the chunks the far terrain lacks, when the renderer asks (only with "allow terrain preloading" on).
            preloader = new ChunkPreloader(connection);
        }
    }

    private static java.util.concurrent.ThreadFactory daemon(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    void stop() {
        stopped = true;
        if (preloader != null) {
            preloader.stop();
        }
        worker.shutdownNow();
        jobs.shutdownNow();
    }

    /** Client thread, every tick: where the camera is. */
    void tick(Minecraft client) {
        if (!config.lod || client.level == null || client.player == null) {
            snapshot = null;
            return;
        }
        double x = client.player.getX();
        double z = client.player.getZ();
        String dimensionId = client.level.dimension().location().toString();
        // The region files of the world, when it is one of this computer's (only the integrated server has them here).
        String folder = null;
        IntegratedServer server = client.getSingleplayerServer();
        if (useNative() && server != null) {
            Snapshot last = snapshot;
            folder = last != null && last.dimension().equals(dimensionId) && last.regionFolder() != null ? last.regionFolder()
                : DimensionType.getStorageFolder(client.level.dimension(), server.getWorldPath(LevelResource.ROOT)).resolve("region").toAbsolutePath().toString();
        } else if (useNative() && ChunkCache.active(client)) {
            // A world of a server: the region files of the chunks this game received (ChunkCache), with "allow terrain preloading" on. Asked every tick (it is
            // remembered there per level): a proxy network changes the world without changing the dimension's name.
            folder = ChunkCache.regionFolder(client);
        }
        snapshot = new Snapshot(x, z, Math.floorDiv((int) Math.floor(x), 16), Math.floorDiv((int) Math.floor(z), 16), tracker.radius(), dimensionId, folder,
            client.level.getMinBuildHeight(), client.level.getHeight());
    }

    private void stepSafely() {
        try {
            step();
        } catch (RuntimeException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The far terrain failed", e);
        }
    }

    private void step() {
        if (stopped) {
            return;
        }
        if (connection.generation() != modeGeneration) {
            modeGeneration = connection.generation();
            if (activeMode != TmcgiSettings.farMode) {
                TmcgiUeBridgeClient.LOGGER.info("Far terrain: mode {} -> {} with the new connection", activeMode, TmcgiSettings.farMode);
                activeMode = TmcgiSettings.farMode;
            }
        }
        int mode = activeMode;
        if (mode == TmcgiSettings.FAR_MODE_OFF) {
            return;
        }
        if (mode == TmcgiSettings.FAR_MODE_TMCGI) {
            nativeStep();
            return;
        }
        if (source.missing()) {
            return;
        }
        Snapshot now = snapshot;
        if (now == null || !connection.isConnected()) {
            if (viewEnabled && now == null) {
                forget();
            }
            return;
        }
        if (!now.dimension().equals(dimension)) {
            forget();
            dimension = now.dimension();
            level = null;
        }
        long time = System.currentTimeMillis();
        if (level == null || time - lastFind > 2000) {
            lastFind = time;
            DhLodSource.Level found = source.find(dimension);
            if (found == null && level != null) {
                forget();
            }
            level = found;
        }
        if (level == null) {
            return;
        }
        if (!announced) {
            announced = true;
            TmcgiUeBridgeClient.LOGGER.info("Distant Horizons found: the far terrain is shown beyond the chunks that are sent as sections");
        }
        int lodRadius = Math.min(level.distanceChunks(), config.lodMaxChunks);
        int sectionRadius = now.radius();
        if (lodRadius <= sectionRadius) {
            if (viewEnabled) {
                forget();
            }
            return;
        }
        resendIfLost();
        sendView(now, sectionRadius, lodRadius, time);
        if (Double.isNaN(plannedX) || Math.hypot(now.x() - plannedX, now.z() - plannedZ) > 32 || plannedRadius != sectionRadius || plannedLod != lodRadius) {
            desired = plan(now, sectionRadius, lodRadius);
            plannedX = now.x();
            plannedZ = now.z();
            plannedRadius = sectionRadius;
            plannedLod = lodRadius;
        }
        startLoads(now, time);
        removeObsolete();
    }

    /** The renderer has lost what it was sent (a new connection, or frames that were dropped): everything is sent again. */
    private void resendIfLost() {
        int currentGeneration = connection.generation();
        int currentOverflows = connection.overflows();
        if (currentGeneration == generation && currentOverflows == overflows) {
            return;
        }
        generation = currentGeneration;
        overflows = currentOverflows;
        sentRadius = -1;
        // The renderer may be one that was running before (only the connection was new): what it still has of the far terrain is dropped first.
        connection.send(BridgeProtocol.lodView(false, 0, 0, 0, 0));
        viewEnabled = false;
        palette.resend();
        sendPalette();
        for (Map.Entry<Key, Loaded> entry : loaded.entrySet()) {
            byte[] frame = entry.getValue().frame;
            if (frame != null) {
                connection.send(frame);
            }
        }
    }

    private void sendView(Snapshot now, int sectionRadius, int lodRadius, long time) {
        boolean changed = !viewEnabled || now.chunkX() != sentChunkX || now.chunkZ() != sentChunkZ || sectionRadius != sentRadius || lodRadius != sentLod;
        if (!changed || (viewEnabled && time - lastView < 400 && sectionRadius == sentRadius)) {
            return;
        }
        lastView = time;
        viewEnabled = true;
        sentChunkX = now.chunkX();
        sentChunkZ = now.chunkZ();
        sentRadius = sectionRadius;
        sentLod = lodRadius;
        connection.send(BridgeProtocol.lodView(true, sentChunkX, sentChunkZ, sectionRadius, lodRadius));
    }

    /** Nothing to show (another dimension, Distant Horizons gone, the camera not in a world): the renderer drops its tiles, and so do we. */
    private void forget() {
        for (Future<?> job : running.values()) {
            job.cancel(true);
        }
        running.clear();
        runningSince.clear();
        loaded.clear();
        failedAt.clear();
        desired = List.of();
        plannedX = Double.NaN;
        plannedRadius = -1;
        if (viewEnabled) {
            viewEnabled = false;
            connection.send(BridgeProtocol.lodView(false, 0, 0, 0, 0));
        }
        sentRadius = -1;
    }

    // ---- which tiles ----

    private List<Key> plan(Snapshot now, int sectionRadius, int lodRadius) {
        double split = SPLIT;
        List<Key> leaves = new ArrayList<>();
        for (int attempt = 0; attempt < 8; attempt++) {
            leaves.clear();
            int rootSpan = new Key(MAX_LEVEL, 0, 0).span();
            double reach = lodRadius * 16.0;
            int firstX = (int) Math.floor((now.x() - reach) / rootSpan);
            int lastX = (int) Math.floor((now.x() + reach) / rootSpan);
            int firstZ = (int) Math.floor((now.z() - reach) / rootSpan);
            int lastZ = (int) Math.floor((now.z() + reach) / rootSpan);
            for (int x = firstX; x <= lastX; x++) {
                for (int z = firstZ; z <= lastZ; z++) {
                    expand(new Key(MAX_LEVEL, x, z), now, sectionRadius, reach, split, leaves);
                }
            }
            if (leaves.size() <= MAX_TILES) {
                break;
            }
            // Too many tiles (a renderer pays for each): bigger cells sooner.
            split *= 0.8;
        }
        return leaves;
    }

    private void expand(Key tile, Snapshot now, int sectionRadius, double reach, double split, List<Key> leaves) {
        double minX = tile.minX();
        double minZ = tile.minZ();
        double maxX = minX + tile.span();
        double maxZ = minZ + tile.span();
        if (minX > now.x() + reach || maxX < now.x() - reach || minZ > now.z() + reach || maxZ < now.z() - reach) {
            return;
        }
        // Inside the chunks that are sent as sections: nothing to show.
        int deep = Math.max(0, sectionRadius - HOLE_MARGIN);
        double holeMinX = (now.chunkX() - deep) * 16.0;
        double holeMaxX = (now.chunkX() + deep + 1) * 16.0;
        double holeMinZ = (now.chunkZ() - deep) * 16.0;
        double holeMaxZ = (now.chunkZ() + deep + 1) * 16.0;
        if (minX >= holeMinX && maxX <= holeMaxX && minZ >= holeMinZ && maxZ <= holeMaxZ) {
            return;
        }
        double dx = Math.max(Math.max(minX - now.x(), now.x() - maxX), 0);
        double dz = Math.max(Math.max(minZ - now.z(), now.z() - maxZ), 0);
        // The one block cells are only for what is really close (they cost a lot of triangles).
        double reachSplit = tile.level == 1 ? tile.span() * 0.9 : tile.span() * split;
        if (tile.level > 0 && Math.hypot(dx, dz) < reachSplit) {
            for (int cx = 0; cx < 2; cx++) {
                for (int cz = 0; cz < 2; cz++) {
                    expand(new Key(tile.level - 1, tile.x * 2 + cx, tile.z * 2 + cz), now, sectionRadius, reach, split, leaves);
                }
            }
            return;
        }
        leaves.add(tile);
    }

    private static boolean overlaps(Key a, Key b) {
        return a.minX() < b.minX() + b.span() && b.minX() < a.minX() + a.span() && a.minZ() < b.minZ() + b.span() && b.minZ() < a.minZ() + a.span();
    }

    // ---- loading ----

    private void startLoads(Snapshot now, long time) {
        // Jobs that do not return (Distant Horizons can wait for ever for data that it does not get): given up on, tried again later.
        for (Map.Entry<Key, Long> entry : runningSince.entrySet()) {
            if (time - entry.getValue() > JOB_TIMEOUT_MILLIS) {
                Future<?> job = running.remove(entry.getKey());
                runningSince.remove(entry.getKey());
                failedAt.put(entry.getKey(), time);
                if (job != null) {
                    job.cancel(true);
                }
                TmcgiUeBridgeClient.LOGGER.warn("Distant Horizons did not return the far terrain of {} in time", entry.getKey());
            }
        }
        if (running.size() >= JOBS) {
            return;
        }
        List<Key> wanted = new ArrayList<>();
        for (Key key : desired) {
            Long failed = failedAt.get(key);
            if (!loaded.containsKey(key) && !running.containsKey(key) && (failed == null || time - failed > FAILED_RETRY_MILLIS)) {
                wanted.add(key);
            }
        }
        if (wanted.isEmpty()) {
            // Everything is there: look again at the tiles that are old, the world under them may have changed (Distant Horizons goes on generating).
            for (Key key : desired) {
                Loaded tile = loaded.get(key);
                long every = key.level <= 1 ? 20_000 : 60_000;
                if (tile != null && time - tile.at > every && !running.containsKey(key)) {
                    wanted.add(key);
                }
            }
        }
        wanted.sort(Comparator.comparingDouble(key -> distance(now, key)));
        for (Key key : wanted) {
            if (running.size() >= JOBS) {
                return;
            }
            runningSince.put(key, time);
            DhLodSource.Level target = level;
            running.put(key, jobs.submit(() -> {
                try {
                    load(key, target);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable t) {
                    failedAt.put(key, System.currentTimeMillis());
                    TmcgiUeBridgeClient.LOGGER.warn("The far terrain of {} could not be read", key, t);
                } finally {
                    running.remove(key);
                    runningSince.remove(key);
                }
            }));
        }
    }

    private static double distance(Snapshot now, Key key) {
        double dx = Math.max(Math.max(key.minX() - now.x(), now.x() - (key.minX() + key.span())), 0);
        double dz = Math.max(Math.max(key.minZ() - now.z(), now.z() - (key.minZ() + key.span())), 0);
        return Math.hypot(dx, dz);
    }

    /** Squares that are not wanted any more go when everything that is wanted over them is there (so there is no flash of nothing while a coarser or finer one loads). */
    private void removeObsolete() {
        Set<Key> wanted = new HashSet<>(desired);
        for (Key key : new ArrayList<>(loaded.keySet())) {
            if (wanted.contains(key)) {
                continue;
            }
            boolean covered = true;
            for (Key other : desired) {
                if (overlaps(key, other) && !loaded.containsKey(other)) {
                    covered = false;
                    break;
                }
            }
            if (covered) {
                loaded.remove(key);
                connection.send(BridgeProtocol.lodTileRemove(key.cell(), key.minX(), key.minZ(), CELLS));
            }
        }
    }

    /** What is known of the cells of a tile: for each, the water above it and its solid segments from the top down (see DhLodSource.Cell). */
    private static final class TileData {
        static final int K = DhLodSource.MAX_SEGMENTS;
        final byte[] segs;
        final short[] water;
        final short[] top;
        final short[] bottom;
        final short[] id;

        TileData(int cells) {
            segs = new byte[cells * cells];
            water = new short[cells * cells];
            top = new short[cells * cells * K];
            bottom = new short[cells * cells * K];
            id = new short[cells * cells * K];
        }

        int hash() {
            int hash = Arrays.hashCode(segs);
            hash = 31 * hash + Arrays.hashCode(water);
            hash = 31 * hash + Arrays.hashCode(top);
            hash = 31 * hash + Arrays.hashCode(bottom);
            return 31 * hash + Arrays.hashCode(id);
        }

        void copyCell(TileData from, int i) {
            segs[i] = from.segs[i];
            water[i] = from.water[i];
            System.arraycopy(from.top, i * K, top, i * K, K);
            System.arraycopy(from.bottom, i * K, bottom, i * K, K);
            System.arraycopy(from.id, i * K, id, i * K, K);
        }
    }

    private static short clamp(int value) {
        return (short) Math.max(-32767, Math.min(32767, value));
    }

    private void load(Key key, DhLodSource.Level target) throws Exception {
        int cells = CELLS;
        int cell = key.cell();
        final int K = TileData.K;
        TileData data = new TileData(cells);
        String[] names = new String[cells * cells * K];
        Map<String, Object> unknown = new HashMap<>();
        Object cache = source.newCache();
        DhLodSource.Cell sample = new DhLodSource.Cell();
        DhLodSource.Cell best = new DhLodSource.Cell();
        int[] why = new int[6];
        // Each cell is read at its middle; the bigger ones at the middle of each quarter, the highest is taken (a peak would be missed otherwise).
        int[] offsets = cell >= 4 ? new int[] {cell / 4, cell * 3 / 4} : new int[] {cell / 2};
        // The small cells keep what is under the top of the column too (a tree's trunk under its crown); a big cell is the top of the column, filled down.
        boolean stacked = cell <= STACKED_CELL;
        long started = System.nanoTime();
        for (int cz = 0; cz < cells; cz++) {
            for (int cx = 0; cx < cells; cx++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException();
                }
                best.reset();
                boolean found = false;
                for (int oz : offsets) {
                    for (int ox : offsets) {
                        if (source.read(target, cache, key.minX() + cx * cell + ox, key.minZ() + cz * cell + oz, sample) && (!found || sample.groundY > best.groundY)) {
                            found = true;
                            best.copyFrom(sample);
                        }
                    }
                }
                int i = cz * cells + cx;
                if (!found) {
                    why[Math.min(5, sample.why)]++;
                    data.segs[i] = 0;
                    data.water[i] = DhLodSource.NONE;
                    continue;
                }
                data.water[i] = best.waterY == DhLodSource.NONE ? DhLodSource.NONE : clamp(best.waterY);
                int count = stacked ? best.segments : 1;
                data.segs[i] = (byte) count;
                for (int k = 0; k < count; k++) {
                    data.top[i * K + k] = clamp(best.segTop[k]);
                    // The lowest one has no bottom: it goes down as far as what is next to it.
                    data.bottom[i * K + k] = k == count - 1 ? DhLodSource.NONE : clamp(best.segBottom[k]);
                    names[i * K + k] = best.segSerial[k];
                    if (palette.idOf(best.segSerial[k]) < 0) {
                        unknown.putIfAbsent(best.segSerial[k], best.segState[k]);
                    }
                }
            }
        }
        if (!unknown.isEmpty()) {
            resolveColours(unknown);
        }
        for (int i = 0; i < cells * cells; i++) {
            int count = data.segs[i];
            for (int k = 0; k < count; k++) {
                int id = palette.idOf(names[i * K + k]);
                if (id < 0) {
                    // A state that has no colour: the column ends above it (no data at all when it is the first).
                    data.segs[i] = (byte) k;
                    if (k > 0) {
                        data.bottom[i * K + k - 1] = DhLodSource.NONE;
                    }
                    break;
                }
                data.id[i * K + k] = (short) id;
            }
        }
        if (loadedLogged < 40) {
            loadedLogged++;
            TmcgiUeBridgeClient.LOGGER.info("Far terrain {}: read in {} ms ({} columns)", key, (System.nanoTime() - started) / 1_000_000, cells * cells * offsets.length * offsets.length);
        }
        Loaded existing = loaded.get(key);
        if (existing != null && existing.data != null) {
            // Distant Horizons lets go of data that it does not use for a while: a cell that is not there any more keeps what it was, so that a tile never gets holes by itself.
            for (int i = 0; i < cells * cells; i++) {
                if (data.segs[i] == 0 && existing.data.segs[i] > 0) {
                    data.copyCell(existing.data, i);
                }
            }
        }
        if (loggedTiles < 60) {
            int missing = 0;
            int missingOnBorder = 0;
            for (int i = 0; i < cells * cells; i++) {
                if (data.segs[i] == 0) {
                    missing++;
                    int cx = i % cells;
                    int cz = i / cells;
                    if (cx == 0 || cz == 0 || cx == cells - 1 || cz == cells - 1) {
                        missingOnBorder++;
                    }
                }
            }
            if (missing > 0) {
                loggedTiles++;
                TmcgiUeBridgeClient.LOGGER.info("Far terrain {}: {} of {} cells have no data ({} of them on the border); reasons: none {}, no result {}, no points {}, empty {}, only air {}, not solid {}", key, missing, cells * cells, missingOnBorder, why[0], why[1], why[2], why[3], why[4], why[5]);
            }
        }
        int hash = data.hash();
        long time = System.currentTimeMillis();
        if (existing != null && existing.hash == hash) {
            existing.at = time;
            return;
        }
        Loaded fresh = new Loaded();
        fresh.hash = hash;
        fresh.at = time;
        fresh.data = data;
        fresh.frame = BridgeProtocol.lodTile(cell, key.minX(), key.minZ(), cells, data.segs, data.water, data.top, data.bottom, data.id, K);
        sendPalette();
        connection.send(fresh.frame);
        loaded.put(key, fresh);
    }

    private synchronized void sendPalette() {
        List<LodPalette.Entry> fresh = palette.takeUnsent();
        if (fresh.isEmpty()) {
            return;
        }
        connection.send(LodPalette.paletteFrame(fresh));
        // The textures of the near terrain: their images go first (once for each connection), then the names that the renderer finds them under.
        BlockExport exporter = tracker.exporter();
        List<String[]> names = new ArrayList<>();
        for (LodPalette.Entry entry : fresh) {
            String top = entry.top() == null ? null : exporter.ensureTexture(entry.top());
            String side = entry.side() == null ? null : exporter.ensureTexture(entry.side());
            names.add(new String[] {top, side});
        }
        connection.send(LodPalette.texturesFrame(names, fresh));
    }

    /** The colours of block states that are new: the client thread does that (it owns the models). */
    private void resolveColours(Map<String, Object> unknown) throws Exception {
        CompletableFuture<Void> done = new CompletableFuture<>();
        Minecraft.getInstance().execute(() -> {
            try {
                for (Map.Entry<String, Object> entry : unknown.entrySet()) {
                    LodColors.Look look = new LodColors.Look(0x808080, 0, null, 0xFFFFFF, null, 0xFFFFFF);
                    try {
                        if (source.unwrap(entry.getValue()) instanceof net.minecraft.world.level.block.state.BlockState state) {
                            look = LodColors.look(state);
                        }
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        // A grey one.
                    }
                    palette.add(entry.getKey(), look);
                }
                done.complete(null);
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        done.get(10, TimeUnit.SECONDS);
    }

    // ---- the renderer's own far terrain ----

    /** Read thread: a LOOK_REQUEST from the renderer, answered by the worker (the client thread works out the looks). */
    static void onLookRequest(java.nio.ByteBuffer buffer) {
        int count = buffer.getShort() & 0xFFFF;
        List<String> names = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            byte[] text = new byte[buffer.getShort() & 0xFFFF];
            buffer.get(text);
            names.add(new String(text, java.nio.charset.StandardCharsets.UTF_8));
        }
        LodManager manager = instance;
        if (manager != null && !names.isEmpty()) {
            manager.lookRequests.add(names);
        }
    }

    /** Read thread: a BIOME_REQUEST from the renderer, answered by the worker (the client thread reads the biomes' colours). */
    static void onBiomeRequest(java.nio.ByteBuffer buffer) {
        int count = buffer.getShort() & 0xFFFF;
        List<String> names = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            byte[] text = new byte[buffer.getShort() & 0xFFFF];
            buffer.get(text);
            names.add(new String(text, java.nio.charset.StandardCharsets.UTF_8));
        }
        LodManager manager = instance;
        if (manager != null && !names.isEmpty()) {
            manager.biomeRequests.add(names);
        }
    }

    /**
     * The colours Minecraft multiplies into grass, foliage and water in a biome: the resolvers the near terrain's tints are made with, asked with the biome alone (the
     * position only matters for the swamp's grass, a patchwork of two colours there). Client thread.
     */
    private static int[] biomeColorsOf(String name) {
        net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            throw new IllegalStateException("no level");
        }
        ResourceLocation id = ResourceLocation.tryParse(name);
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Biome biome = id == null ? null : biomes.get(id);
        if (biome == null) {
            return PLAINS_COLORS;
        }
        return new int[] {1, BiomeColors.GRASS_COLOR_RESOLVER.getColor(biome, 0.0, 0.0) & 0xFFFFFF, BiomeColors.FOLIAGE_COLOR_RESOLVER.getColor(biome, 0.0, 0.0) & 0xFFFFFF,
            BiomeColors.WATER_COLOR_RESOLVER.getColor(biome, 0.0, 0.0) & 0xFFFFFF};
    }

    /** Worker: the biomes the renderer asked about, their colours worked out on the client thread (once each), then sent. */
    private void answerBiomes() {
        List<String> asked = new ArrayList<>();
        List<String> batch;
        while ((batch = biomeRequests.poll()) != null) {
            for (String name : batch) {
                if (!asked.contains(name)) {
                    asked.add(name);
                }
            }
        }
        if (asked.isEmpty()) {
            return;
        }
        List<String> fresh = new ArrayList<>();
        for (String name : asked) {
            if (!biomeAnswered.containsKey(name)) {
                fresh.add(name);
            }
        }
        if (!fresh.isEmpty()) {
            CompletableFuture<Void> done = new CompletableFuture<>();
            Minecraft.getInstance().execute(() -> {
                try {
                    for (String name : fresh) {
                        biomeAnswered.put(name, biomeColorsOf(name));
                    }
                    done.complete(null);
                } catch (Throwable t) {
                    done.completeExceptionally(t);
                }
            });
            try {
                done.get(20, TimeUnit.SECONDS);
            } catch (Exception e) {
                TmcgiUeBridgeClient.LOGGER.warn("Far terrain: the colours of {} biomes could not be worked out", fresh.size(), e);
                // Asked again: the renderer waits for them (and gives up on its own after a few seconds).
                biomeRequests.add(asked);
                return;
            }
        }
        sendBiomeColors(asked);
    }

    private void sendBiomeColors(List<String> names) {
        List<String> known = new ArrayList<>();
        List<int[]> colors = new ArrayList<>();
        for (String name : names) {
            int[] c = biomeAnswered.get(name);
            if (c != null) {
                known.add(name);
                colors.add(c);
            }
        }
        for (int from = 0; from < known.size(); from += 1000) {
            connection.send(BridgeProtocol.biomeColors(known, colors, from, Math.min(known.size(), from + 1000)));
        }
    }

    private Map<String, Integer> farBlockColors = Map.of();
    /** The translators' looks the far terrain's names were answered with. */
    private dev.leon.tmcgiue.core.TranslatorRegistry.Looks farLooks = dev.leon.tmcgiue.core.TranslatorRegistry.Looks.NONE;

    private void nativeStep() {
        Snapshot now = snapshot;
        if (now == null || !connection.isConnected()) {
            if (now == null) {
                forgetNative();
            }
            return;
        }
        if (!now.dimension().equals(dimension)) {
            forgetNative();
            dimension = now.dimension();
        }
        dev.leon.tmcgiue.core.TranslatorRegistry.Looks looks = dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.looks();
        if (looks != farLooks) {
            // A changed block or fluid look: every name is answered again (water, air), and the world reopened.
            farLooks = looks;
            List<String> refresh = new ArrayList<>(answered.keySet());
            if (!refresh.isEmpty()) {
                refresh.forEach(answered::remove);
                lookRequests.add(refresh);
                if (sentWorld != null) {
                    connection.send(BridgeProtocol.farWorld(false, "", "", 0, 0));
                    sentWorld = null;
                    sentRadius = -1;
                }
                answerLooks();
            }
        }
        Map<String, Integer> colors = dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.blockColors();
        if (colors != farBlockColors) {
            List<String> refresh = new ArrayList<>();
            for (String name : answered.keySet()) {
                int bracket = name.indexOf('[');
                String id = bracket < 0 ? name : name.substring(0, bracket);
                if (!Objects.equals(colors.get(id), farBlockColors.get(id))) refresh.add(name);
            }
            farBlockColors = colors;
            if (!refresh.isEmpty()) {
                refresh.forEach(answered::remove);
                lookRequests.add(refresh);
                // Existing regions have baked colours. Reopen the same world with refreshed names.
                if (sentWorld != null) {
                    connection.send(BridgeProtocol.farWorld(false, "", "", 0, 0));
                    sentWorld = null;
                    sentRadius = -1;
                }
                answerLooks();
            }
        }
        long time = System.currentTimeMillis();
        int currentGeneration = connection.generation();
        int currentOverflows = connection.overflows();
        int currentClears = connection.clears();
        if (currentGeneration != generation || currentOverflows != overflows || currentClears != clears) {
            // A new connection (or lost frames, or a CLEAR that made the renderer forget the world and the names of the far terrain: the section tracker sends one right after
            // a connection, and it may come after what was sent here): the renderer is told everything again, the palette and the names first.
            generation = currentGeneration;
            overflows = currentOverflows;
            clears = currentClears;
            sentRadius = -1;
            viewEnabled = false;
            sentWorld = null;
            connection.send(BridgeProtocol.saveFormat(dev.leon.tmcgiue.core.SaveFormat.LAYOUTS, dev.leon.tmcgiue.core.SaveFormat.NAMES));
            palette.resend();
            sendPalette();
            sendNames(new ArrayList<>(answered.keySet()));
            sendBiomeColors(new ArrayList<>(biomeAnswered.keySet()));
        }
        String world = now.regionFolder() == null ? null : now.dimension() + "|" + now.regionFolder();
        if (!Objects.equals(world, sentWorld)) {
            sentWorld = world;
            connection.send(BridgeProtocol.farWorld(world != null, now.dimension(), world != null ? now.regionFolder() : "", now.minY(), now.height()));
            if (world != null) {
                TmcgiUeBridgeClient.LOGGER.info("Far terrain: the renderer reads {} ({})", now.regionFolder(), now.dimension());
            }
        }
        answerLooks();
        answerBiomes();
        int lodRadius = TmcgiSettings.farDistanceUsed();
        int sectionRadius = now.radius();
        if (world == null || lodRadius <= sectionRadius) {
            if (viewEnabled) {
                viewEnabled = false;
                connection.send(BridgeProtocol.lodView(false, 0, 0, 0, 0));
            }
            return;
        }
        sendView(now, sectionRadius, lodRadius, time);
    }

    private void forgetNative() {
        lookRequests.clear();
        biomeRequests.clear();
        if (viewEnabled) {
            viewEnabled = false;
            connection.send(BridgeProtocol.lodView(false, 0, 0, 0, 0));
        }
        if (sentWorld != null) {
            sentWorld = null;
            connection.send(BridgeProtocol.farWorld(false, "", "", 0, 0));
        }
        sentRadius = -1;
    }

    /** Worker: what the renderer asked about, its looks worked out on the client thread, then the palette entries and the names sent. */
    private void answerLooks() {
        List<String> asked = new ArrayList<>();
        List<String> batch;
        while ((batch = lookRequests.poll()) != null) {
            asked.addAll(batch);
        }
        if (asked.isEmpty()) {
            return;
        }
        List<String> fresh = new ArrayList<>();
        for (String name : asked) {
            if (!answered.containsKey(name)) {
                fresh.add(name);
            }
        }
        if (!fresh.isEmpty()) {
            CompletableFuture<Void> done = new CompletableFuture<>();
            Minecraft.getInstance().execute(() -> {
                try {
                    for (String name : fresh) {
                        answered.put(name, lookOf(name));
                    }
                    done.complete(null);
                } catch (Throwable t) {
                    done.completeExceptionally(t);
                }
            });
            try {
                done.get(20, TimeUnit.SECONDS);
            } catch (Exception e) {
                TmcgiUeBridgeClient.LOGGER.warn("Far terrain: the looks of {} block states could not be worked out", fresh.size(), e);
                // Asked again: the renderer waits for them.
                lookRequests.add(fresh);
                return;
            }
            sendPalette();
        }
        sendNames(asked);
    }

    /** Client thread: {palette id, kind, light level} of a block state text. A text that is not a block state is air (no palette id). */
    private int[] lookOf(String name) {
        BlockState state = parseState(name);
        if (state == null) {
            if (answered.size() < 2000) {
                TmcgiUeBridgeClient.LOGGER.info("Far terrain: not a block state here: {}", name);
            }
            return new int[] {-1, KIND_AIR, 0, 0, 0, 0};
        }
        int kind;
        FluidState fluid = state.getFluidState();
        // The translators' looks (Translator.blockLook, fluidLook), as the near terrain has them (BLOCK_INFO).
        dev.leon.tmcgiue.core.TranslatorRegistry.Looks looks = dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.looks();
        int fluidKind = BlockExport.fluidKind(fluid, looks);
        boolean hiddenBlock = BlockExport.blockLook(state, looks).kind() == dev.leon.tmcgiue.api.BlockLook.Kind.HIDDEN;
        if (state.isAir()) {
            return new int[] {-1, KIND_AIR, 0, 0, 0, 0};
        } else if (fluidKind == BridgeProtocol.FLUID_WATER && (state.liquid() || !state.isSolid() || hiddenBlock)) {
            // Water as TMCGI draws it, and what stands in it without being solid (seagrass, kelp) or is hidden: the water surface.
            kind = KIND_WATER;
        } else if ((state.liquid() && fluidKind == BridgeProtocol.FLUID_HIDDEN) || hiddenBlock) {
            // A fluid or a block a translator draws itself.
            return new int[] {-1, KIND_AIR, 0, 0, 0, 0};
        } else if (state.isSolid() || state.liquid()) {
            // Solid things, and lava.
            kind = KIND_SOLID;
        } else {
            kind = KIND_LOOSE;
        }
        LodColors.Look look;
        try {
            look = LodColors.look(state);
        } catch (RuntimeException e) {
            look = new LodColors.Look(0x808080, kind == KIND_WATER ? LodPalette.FLAG_WATER : 0, null, 0xFFFFFF, null, 0xFFFFFF);
        }
        if (kind != KIND_WATER && (look.flags() & LodPalette.FLAG_WATER) != 0) {
            // Water a translator made plain: a coloured surface like lava, not the far terrain's water.
            look = new LodColors.Look(look.rgb(), look.flags() & ~LodPalette.FLAG_WATER, look.top(), look.topTint(), look.side(), look.sideTint());
        }
        LodPalette.Entry entry = palette.add(name, look);
        // For the renderer's far lights (it finds them in the region files itself): the light level when the block is one (lamps, lanterns, torches; not lava or
        // fire, as FarLights had it), whether it hides what is behind it (a lamp behind such blocks only is not seen), and the colour of its light.
        int emission = Math.min(15, state.getLightEmission());
        int farLight = FarLights.isFarEmitter(state) ? emission : 0;
        int color = -1;
        if (farLight > 0) {
            try {
                color = EmitterColor.of(state);
            } catch (RuntimeException e) {
                color = -1;
            }
        }
        // Bits 2 and 3: the biome colour the block takes (LodColors.tintKind: 0 none, 1 grass, 2 foliage), for the renderer to tint the far terrain by biome.
        int flags = (state.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO) ? 1 : 0) | (color >= 0 ? 2 : 0) | (kind == KIND_SOLID || kind == KIND_LOOSE ? LodColors.tintKind(state) << 2 : 0);
        return new int[] {entry.id(), kind, emission, farLight, flags, Math.max(color, 0)};
    }

    /** The oldest data version whose block states the save's chunks can have (1.13, the flattening). */
    private static final int OLDEST_FLAT_VERSION = 1451;

    /**
     * A block state from the text the renderer read in a region file. Chunks that were not loaded since the world was made in an older Minecraft (a map from 1.17,
     * say) keep the names and properties of then (grass_path, walls with north=true, grass for short_grass): those are made current with Minecraft's own data fixer,
     * as it does when it loads the chunk. Then the block alone (its default state) when only a property is unknown. Null when it is not a block.
     */
    private static BlockState parseState(String name) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), name, false).blockState();
        } catch (Exception ignored) {
            // Older text: below.
        }
        int open = name.indexOf('[');
        String block = open < 0 ? name : name.substring(0, open);
        try {
            CompoundTag tag = new CompoundTag();
            tag.putString("Name", block);
            if (open >= 0 && name.endsWith("]")) {
                CompoundTag properties = new CompoundTag();
                for (String pair : name.substring(open + 1, name.length() - 1).split(",")) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) {
                        properties.putString(pair.substring(0, eq), pair.substring(eq + 1));
                    }
                }
                tag.put("Properties", properties);
            }
            int current = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
            Dynamic<Tag> fixed = DataFixers.getDataFixer().update(References.BLOCK_STATE, new Dynamic<>(NbtOps.INSTANCE, tag), OLDEST_FLAT_VERSION, current);
            if (fixed.getValue() instanceof CompoundTag out) {
                BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), out);
                if (!state.isAir() || block.endsWith("air")) {
                    return state;
                }
            }
        } catch (RuntimeException ignored) {
            // Not fixable: the block alone, below.
        }
        ResourceLocation id = ResourceLocation.tryParse(block);
        if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
            Block found = BuiltInRegistries.BLOCK.get(id);
            return found.defaultBlockState();
        }
        return null;
    }

    private void sendNames(List<String> names) {
        List<String> known = new ArrayList<>();
        for (String name : names) {
            if (answered.containsKey(name)) {
                known.add(name);
            }
        }
        List<int[]> infos = new ArrayList<>(known.size());
        for (String name : known) {
            infos.add(answered.get(name));
        }
        for (int from = 0; from < known.size(); from += 2000) {
            connection.send(BridgeProtocol.lodNames(known, infos, from, Math.min(known.size(), from + 2000)));
        }
    }
}
