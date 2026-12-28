package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.nio.ByteBuffer;

/**
 * Decides which block sections go to the renderer, and builds them. Chunks within the configured radius of the camera are sent
 * nearest first. A changed block sends its section again, and a section next to a changed or newly loaded one is sent again later,
 * because its one block border changed. Client thread only, except the on... methods and the building of a section: the client thread
 * takes a copy of its blocks and its border (a few hundredths of a millisecond), and a thread of the pool builds it from that. A block the
 * player changed is built on the client thread at once. The renderer decides the order it bakes them in; it says how many sections it has
 * taken in, and no more are built while too many wait for it.
 */
final class SectionTracker {
    private static final long TICK_BUDGET_NANOS = 3_000_000L;
    /** A block change farther than this (blocks, to the middle of its section) from the camera is not urgent. */
    private static final double URGENT_RANGE = 64.0;
    private static final int MAX_URGENT_PER_FRAME = 8;
    /** The newly sent chunks whose sections are queued per tick, at most (each sends its height map). */
    private static final int MAX_CHUNKS_PER_TICK = 32;
    private static final int GRID = BridgeProtocol.GRID;
    private static final int BUILD_THREADS = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 4));
    /** Sections given to the pool and not back yet, at most. */
    private static final int MAX_BUILDING = BUILD_THREADS * 16;
    /** Sections sent that the renderer has not taken in yet, at most (it says how many it has taken in). */
    private static final long MAX_UNHANDLED = 3000;
    /** For a renderer that does not say how many sections it has taken in: what waits in the connection's queue, at most. */
    private static final long MAX_QUEUED_WITHOUT_WORD = 32L << 20;

    private record Event(int kind, long key) {
    }

    /** The four chunks beside a chunk, x and z. */
    private static final int[][] NEIGHBOURS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
    /** How long a new chunk waits for the ones beside it, in ticks. */
    private static final int NEIGHBOUR_WAIT_TICKS = 20;

    private static final int LOADED = 0;
    private static final int UNLOADED = 1;
    private static final int CHANGED = 2;

    private final BridgeConnection connection;
    /** The chunks around the camera that are sent (the largest of the x and z distances): Minecraft's render distance, or the configured radius. */
    private int radius;
    private final int fixedRadius;
    private final boolean followRenderDistance;
    private final int maxRadius;
    private final ConcurrentLinkedQueue<Event> events = new ConcurrentLinkedQueue<>();

    private Map<String, Integer> blockColors = Map.of();
    /** The translators' block and fluid looks the sent world was made with (BlockExport's BLOCK_INFO); a change sends it all again. */
    private dev.leon.tmcgiue.core.TranslatorRegistry.Looks looks = dev.leon.tmcgiue.core.TranslatorRegistry.Looks.NONE;
    private ClientLevel level;
    private final HashSet<Long> loadedChunks = new HashSet<>();
    private final HashSet<Long> sentChunks = new HashSet<>();
    /** Per chunk, the section indices the renderer has as non-empty sections. */
    private final HashMap<Long, BitSet> sentSections = new HashMap<>();
    /** Per chunk, the section indices the renderer has been told hold nothing but air, and the ones it has been told are buried in opaque blocks. */
    private final HashMap<Long, BitSet> sentAir = new HashMap<>();
    private final HashMap<Long, BitSet> sentBuried = new HashMap<>();
    /** The chunks whose sections are still to be queued, and the tick each was added in. */
    private final HashMap<Long, Integer> chunkQueue = new HashMap<>();
    /** The chunks sent while Minecraft did not have all four chunks beside them (NEIGHBOURS), a bit for each that was missing: their sides there were made against air. */
    private final HashMap<Long, Integer> openSides = new HashMap<>();
    /**
     * The sections of the new chunks, the one nearest to the camera where it is now first, above the ground or below it alike: the renderer decides the order it
     * bakes them in, and the cave the player is in comes as soon as the ground above it.
     */
    private final NearestQueue sectionQueue = new NearestQueue();
    private Vec3 cameraPosition;
    private final LinkedHashSet<Long> urgent = new LinkedHashSet<>();
    private final LinkedHashSet<Long> lazy = new LinkedHashSet<>();
    private int revision;
    /** The block states that give light, whose light level the renderer has been told on this connection. */
    private final HashSet<String> emissionSent = new HashSet<>();
    /** The height map last sent for each chunk, and the chunks whose blocks changed since. */
    private final HashMap<Long, short[]> sentHeights = new HashMap<>();
    private final HashSet<Long> heightDirty = new HashSet<>();
    private boolean polledUrgent;
    private int tickCounter;
    /** The copies of sections for the regions of this tick (made again each tick: the blocks change). Client thread. */
    private RenderRegionCache regionCache;

    /** Block models and textures are made on other threads (BlockExport), so a section whose states are not all done yet waits here, built, until they are. */
    private final BlockExport export;
    private record Deferred(boolean urgent, int chunkX, int sectionY, int chunkZ, int index, List<String> palette, List<BlockState> paletteStates, short[] indices,
                            List<String> emitterNames, List<int[]> emitterInfos, List<String> waiting) {
    }

    private final java.util.LinkedHashMap<Long, Deferred> deferred = new java.util.LinkedHashMap<>();

    /** A section's blocks, copied on the client thread for a thread of the pool: its own (a copy of the container) and its border (null inside). */
    /**
     * region: a copy of the sections around (Minecraft's own, which its threads build meshes from) when the section has blocks whose model depends on their place;
     * their models are asked there, on the pool thread.
     */
    private record Snapshot(int generation, int chunkX, int sectionY, int chunkZ, int index, PalettedContainer<BlockState> blocks, BlockState[] border,
                            BlockAndTintGetter region) {
    }

    /** What a thread of the pool made of a Snapshot. The frame is there when nothing has to wait (its revision is put in when it is sent). */
    private static final class Built {
        final Snapshot from;
        /** Built on the client thread instead: a model that depends on where it stands, or something that failed off the client thread. */
        boolean onClientThread;
        boolean buried;
        List<String> palette;
        List<BlockState> paletteStates;
        short[] indices;
        List<BlockState> emitters = new ArrayList<>();
        /** The palette names of the emitters (a variant's name for a model that depends on its place): the renderer finds their light by that name. */
        List<String> emitterStateNames = new ArrayList<>();
        List<String> waiting = new ArrayList<>();
        byte[] frame;

        Built(Snapshot from) {
            this.from = from;
        }
    }

    /** A section in the pool: built again when it is back (again), or its result is dropped (stale: built on the client thread meanwhile). */
    private static final class Building {
        boolean again;
        boolean stale;
    }

    private final java.util.concurrent.ExecutorService builders = java.util.concurrent.Executors.newFixedThreadPool(BUILD_THREADS, runnable -> {
        Thread thread = new Thread(runnable, "TMCGI-Section-Build");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private final HashMap<Long, Building> building = new HashMap<>();
    private final ConcurrentLinkedQueue<Built> builtQueue = new ConcurrentLinkedQueue<>();
    /** Bumped when what was sent is forgotten (resetSent): what the pool still works on is dropped. */
    private int buildGeneration;
    private int exportsSeen = -1;

    SectionTracker(BridgeConnection connection, int fixedRadius, boolean followRenderDistance, int maxRadius) {
        this.connection = connection;
        this.fixedRadius = fixedRadius;
        this.followRenderDistance = followRenderDistance;
        this.maxRadius = maxRadius;
        this.radius = fixedRadius;
        this.export = new BlockExport(connection);
    }

    // ---- keys

    private static long chunkKey(int chunkX, int chunkZ) {
        return (chunkX & 0xFFFFFFFFL) | ((long) chunkZ << 32);
    }

    private static int chunkKeyX(long key) {
        return (int) key;
    }

    private static int chunkKeyZ(long key) {
        return (int) (key >> 32);
    }

    /** 26 bits each for x and z, 12 for the section y. Plenty for a Minecraft world. */
    private static long sectionKey(int chunkX, int sectionY, int chunkZ) {
        return ((long) (chunkX & 0x3FFFFFF) << 38) | ((long) (chunkZ & 0x3FFFFFF) << 12) | (sectionY + 2048 & 0xFFF);
    }

    private static int sectionKeyX(long key) {
        return (int) (key >> 38) << 6 >> 6;
    }

    private static int sectionKeyZ(long key) {
        return (int) (key >> 12 & 0x3FFFFFF) << 6 >> 6;
    }

    private static int sectionKeyY(long key) {
        return (int) (key & 0xFFF) - 2048;
    }

    // ---- events, from any thread

    void onChunkLoad(int chunkX, int chunkZ) {
        events.add(new Event(LOADED, chunkKey(chunkX, chunkZ)));
    }

    void onChunkUnload(int chunkX, int chunkZ) {
        events.add(new Event(UNLOADED, chunkKey(chunkX, chunkZ)));
    }

    void onBlockChanged(BlockPos pos) {
        int chunkX = pos.getX() >> 4;
        int sectionY = pos.getY() >> 4;
        int chunkZ = pos.getZ() >> 4;
        events.add(new Event(CHANGED, sectionKey(chunkX, sectionY, chunkZ)));
        // On the edge of a section the block is part of the neighbour's border as well.
        int localX = pos.getX() & 15;
        int localY = pos.getY() & 15;
        int localZ = pos.getZ() & 15;
        if (localX == 0) events.add(new Event(CHANGED, sectionKey(chunkX - 1, sectionY, chunkZ)));
        if (localX == 15) events.add(new Event(CHANGED, sectionKey(chunkX + 1, sectionY, chunkZ)));
        if (localY == 0) events.add(new Event(CHANGED, sectionKey(chunkX, sectionY - 1, chunkZ)));
        if (localY == 15) events.add(new Event(CHANGED, sectionKey(chunkX, sectionY + 1, chunkZ)));
        if (localZ == 0) events.add(new Event(CHANGED, sectionKey(chunkX, sectionY, chunkZ - 1)));
        if (localZ == 15) events.add(new Event(CHANGED, sectionKey(chunkX, sectionY, chunkZ + 1)));
    }

    // ---- tick

    void tick(Minecraft minecraft) {
        var registry = dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE;
        registry.refreshBlockColors();
        Map<String, Integer> nextColors = registry.blockColors();
        if (blockColors != nextColors) {
            if (level != null && level == minecraft.level) refreshEmitterSections(nextColors);
            blockColors = nextColors;
        }
        registry.refreshLooks();
        dev.leon.tmcgiue.core.TranslatorRegistry.Looks nextLooks = registry.looks();
        boolean looksChanged = nextLooks != looks;
        looks = nextLooks;
        ClientLevel current = minecraft.level;
        if (current != level) {
            level = current;
            resetAll();
            connection.send(BridgeProtocol.clear());
            connection.noteClear();
            if (current == null) {
                return;
            }
        }
        if (current == null) {
            return;
        }

        drainEvents();

        // A changed look: every state's BLOCK_INFO (and model) goes again, and every section after it, as on a new connection.
        if (connection.consumeResync() | looksChanged) {
            if (looksChanged) {
                TmcgiUeBridgeClient.LOGGER.info("The translators' block or fluid looks changed: the world is sent to the renderer again");
            }
            resetSent();
            connection.send(BridgeProtocol.clear());
            connection.noteClear();
            updateRadius(minecraft);
        } else if (tickCounter % 10 == 0) {
            updateRadius(minecraft);
        }
        tickCounter++;
        regionCache = null;

        long start = System.nanoTime();
        closeOpenSides();
        queueNewChunks();
        finishBuilt();
        retryDeferred(false, start);
        while (System.nanoTime() - start < TICK_BUDGET_NANOS && building.size() < MAX_BUILDING
            && connection.maySendSections(MAX_UNHANDLED, MAX_QUEUED_WITHOUT_WORD)) {
            Long key = pollSection();
            if (key == null) {
                break;
            }
            if (polledUrgent) {
                sendSection(sectionKeyX(key), sectionKeyY(key), sectionKeyZ(key), true);
            } else {
                startBuild(sectionKeyX(key), sectionKeyY(key), sectionKeyZ(key));
            }
        }
    }

    /** Previously sent emitter metadata and deferred packets may still carry an old colour. */
    private void refreshEmitterSections(Map<String, Integer> next) {
        HashSet<String> changed = new HashSet<>(next.keySet());
        changed.addAll(blockColors.keySet());
        changed.removeIf(id -> java.util.Objects.equals(next.get(id), blockColors.get(id)));
        emissionSent.clear();
        lazy.addAll(deferred.keySet());
        deferred.clear();
        var blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK;
        sentSections.forEach((key, indices) -> {
            int x = chunkKeyX(key), z = chunkKeyZ(key);
            LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            if (chunk == null) return;
            for (int i = indices.nextSetBit(0); i >= 0; i = indices.nextSetBit(i + 1)) {
                if (chunk.getSection(i).getStates().maybeHas(s -> s.getLightEmission() > 0 && changed.contains(blocks.getKey(s.getBlock()).toString()))) {
                    lazy.add(sectionKey(x, level.getMinSection() + i, z));
                }
            }
        });
    }

    private void drainEvents() {
        Event event;
        while ((event = events.poll()) != null) {
            switch (event.kind) {
                case LOADED -> loadedChunks.add(event.key);
                case UNLOADED -> {
                    loadedChunks.remove(event.key);
                    // It may be another one when it comes back: the chunks beside it are sent again then.
                    for (int side = 0; side < NEIGHBOURS.length; side++) {
                        long beside = chunkKey(chunkKeyX(event.key) - NEIGHBOURS[side][0], chunkKeyZ(event.key) - NEIGHBOURS[side][1]);
                        if (sentChunks.contains(beside) && !chunkQueue.containsKey(beside)) {
                            openSides.merge(beside, 1 << side, (a, b) -> a | b);
                        }
                    }
                }
                case CHANGED -> {
                    if (sentChunks.contains(chunkKey(sectionKeyX(event.key), sectionKeyZ(event.key)))) {
                        // Only a change near the player is sent at once. Farther away (water that flows, blocks that grow) the changes can be thousands in a
                        // second, and each urgent one is baked on a thread of its own: they wait with the other sections, within the budget of the tick.
                        if (withinUrgentRange(event.key)) {
                            urgent.add(event.key);
                        } else {
                            lazy.add(event.key);
                        }
                        heightDirty.add(chunkKey(sectionKeyX(event.key), sectionKeyZ(event.key)));
                    }
                }
                default -> {
                }
            }
        }
    }

    /**
     * Sends the sections of blocks that were just changed, right now and without the per-tick budget. Called after every rendered frame, so a
     * change reaches the renderer within a frame instead of waiting for the next game tick (up to 50 ms).
     */
    void flushUrgent() {
        if (level == null || !connection.isConnected()) {
            return;
        }
        drainEvents();
        if (!heightDirty.isEmpty()) {
            for (long key : heightDirty) {
                LevelChunk changed = level.getChunkSource().getChunk(chunkKeyX(key), chunkKeyZ(key), ChunkStatus.FULL, false);
                if (changed != null && sentChunks.contains(key)) {
                    sendHeightmap(chunkKeyX(key), chunkKeyZ(key), changed);
                }
            }
            heightDirty.clear();
        }
        finishBuilt();
        retryDeferred(true, System.nanoTime());
        // At most a few per frame: the rest goes in the next one (a change still reaches the renderer within a few frames).
        for (int sent = 0; sent < MAX_URGENT_PER_FRAME && !urgent.isEmpty(); sent++) {
            Iterator<Long> it = urgent.iterator();
            long key = it.next();
            it.remove();
            sendSection(sectionKeyX(key), sectionKeyY(key), sectionKeyZ(key), true);
        }
    }

    /**
     * Sends the waiting sections whose block models are all done. Urgent ones (a block change) are looked at after every frame, the others once a tick, within
     * the tick's budget, and only when some model has been finished since the last look.
     */
    private void retryDeferred(boolean urgentOnly, long start) {
        if (deferred.isEmpty()) {
            return;
        }
        int finishedNow = export.finishedCount();
        if (!urgentOnly && finishedNow == exportsSeen) {
            return;
        }
        List<Long> ready = new ArrayList<>();
        for (java.util.Map.Entry<Long, Deferred> entry : deferred.entrySet()) {
            Deferred waiting = entry.getValue();
            if (urgentOnly && !waiting.urgent()) {
                continue;
            }
            boolean done = true;
            for (String name : waiting.waiting()) {
                if (!export.isReady(name)) {
                    done = false;
                    break;
                }
            }
            if (done) {
                ready.add(entry.getKey());
            }
        }
        boolean all = true;
        for (long key : ready) {
            if (!urgentOnly && System.nanoTime() - start >= TICK_BUDGET_NANOS) {
                all = false;
                break;
            }
            Deferred section = deferred.remove(key);
            if (section != null && level != null && sentChunks.contains(chunkKey(section.chunkX(), section.chunkZ()))) {
                finishSection(section.chunkX(), section.sectionY(), section.chunkZ(), section.index(), section.urgent(), section.palette(), section.paletteStates(),
                    section.indices(), section.emitterNames(), section.emitterInfos());
            }
        }
        if (!urgentOnly && all) {
            exportsSeen = finishedNow;
        }
    }

    private void resetSent() {
        export.reset();
        deferred.clear();
        buildGeneration++;
        building.clear();
        builtQueue.clear();
        exportsSeen = -1;
        emissionSent.clear();
        sentHeights.clear();
        heightDirty.clear();
        sentChunks.clear();
        sentSections.clear();
        sentAir.clear();
        sentBuried.clear();
        chunkQueue.clear();
        openSides.clear();
        sectionQueue.clear();
        urgent.clear();
        lazy.clear();
    }

    private void resetAll() {
        loadedChunks.clear();
        resetSent();
        events.clear();
    }

    /** The next section to send: block changes first, then the sections of the new chunks nearest first, then the neighbours whose border changed. */
    private Long pollSection() {
        polledUrgent = false;
        if (!urgent.isEmpty()) {
            Iterator<Long> it = urgent.iterator();
            Long key = it.next();
            it.remove();
            polledUrgent = true;
            return key;
        }
        if (!sectionQueue.isEmpty()) {
            sectionQueue.follow(cameraPosition);
            return sectionQueue.poll();
        }
        if (!lazy.isEmpty()) {
            Iterator<Long> it = lazy.iterator();
            Long key = it.next();
            it.remove();
            return key;
        }
        return null;
    }

    /**
     * Queues the sections of the newly sent chunks, the chunk nearest to the player right now first, whatever order they were queued in. A chunk waits until Minecraft has
     * the four beside it, as the sections' borders are theirs: sent before, it would be sent and baked again for each of them. Not longer than NEIGHBOUR_WAIT_TICKS.
     */
    private void queueNewChunks() {
        if (level == null || chunkQueue.isEmpty()) {
            return;
        }
        List<Long> ready = new ArrayList<>();
        for (Iterator<Map.Entry<Long, Integer>> it = chunkQueue.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, Integer> entry = it.next();
            if (!sentChunks.contains(entry.getKey())) {
                it.remove();
            } else if (tickCounter - entry.getValue() >= NEIGHBOUR_WAIT_TICKS || missingNeighbours(entry.getKey()) == 0) {
                ready.add(entry.getKey());
            }
        }
        if (cameraPosition != null && ready.size() > 1) {
            Vec3 camera = cameraPosition;
            ready.sort(java.util.Comparator.comparingDouble(key -> {
                double dx = (chunkKeyX(key) << 4) + 8 - camera.x;
                double dz = (chunkKeyZ(key) << 4) + 8 - camera.z;
                return dx * dx + dz * dz;
            }));
        }
        for (long chunk : ready.subList(0, Math.min(ready.size(), MAX_CHUNKS_PER_TICK))) {
            chunkQueue.remove(chunk);
            int missing = missingNeighbours(chunk);
            if (missing != 0) {
                openSides.put(chunk, missing);
            } else {
                openSides.remove(chunk);
            }
            int chunkX = chunkKeyX(chunk);
            int chunkZ = chunkKeyZ(chunk);
            LevelChunk loaded = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
            if (loaded != null) {
                sendHeightmap(chunkX, chunkZ, loaded);
            }
            int minSection = level.getMinSection();
            for (int i = 0; i < level.getSectionsCount(); i++) {
                sectionQueue.add(sectionKey(chunkX, minSection + i, chunkZ));
            }
        }
    }

    /** Which of the four chunks beside this one Minecraft does not have (a bit for each of NEIGHBOURS). */
    private int missingNeighbours(long chunk) {
        int missing = 0;
        for (int side = 0; side < NEIGHBOURS.length; side++) {
            if (level.getChunkSource().getChunk(chunkKeyX(chunk) + NEIGHBOURS[side][0], chunkKeyZ(chunk) + NEIGHBOURS[side][1], ChunkStatus.FULL, false) == null) {
                missing |= 1 << side;
            }
        }
        return missing;
    }

    /** Sends the chunks again that were sent without a chunk beside them, now that it is there. */
    private void closeOpenSides() {
        if (level == null || openSides.isEmpty()) {
            return;
        }
        for (Iterator<Map.Entry<Long, Integer>> it = openSides.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, Integer> entry = it.next();
            if (!sentChunks.contains(entry.getKey())) {
                it.remove();
                continue;
            }
            int left = entry.getValue() & missingNeighbours(entry.getKey());
            if (left == entry.getValue()) {
                continue;
            }
            refreshChunk(chunkKeyX(entry.getKey()), chunkKeyZ(entry.getKey()));
            if (left == 0) {
                it.remove();
            } else {
                entry.setValue(left);
            }
        }
    }

    /**
     * Sections by their distance from the camera, in shells of one section (16 blocks): adding and taking the nearest is cheap with tens of
     * thousands of them, and they are sorted into shells again (each one once) when the camera has moved a section away from where they were sorted.
     * The order within a shell does not matter.
     */
    private static final class NearestQueue {
        private final ArrayList<ArrayList<Long>> shells = new ArrayList<>();
        private Vec3 center;
        private int size;
        /** No shell below this one has a section. */
        private int lowest = Integer.MAX_VALUE;

        boolean isEmpty() {
            return size == 0;
        }

        void add(long key) {
            int shell = shellOf(key);
            while (shells.size() <= shell) {
                shells.add(new ArrayList<>());
            }
            shells.get(shell).add(key);
            lowest = Math.min(lowest, shell);
            size++;
        }

        /** Sorts the sections into shells around the camera again when it has moved a section away from the centre they were sorted around. */
        void follow(Vec3 camera) {
            if (camera == null || (center != null && center.distanceToSqr(camera) < 16.0 * 16.0)) {
                return;
            }
            center = camera;
            if (size == 0) {
                return;
            }
            ArrayList<Long> all = new ArrayList<>(size);
            for (ArrayList<Long> shell : shells) {
                all.addAll(shell);
                shell.clear();
            }
            size = 0;
            lowest = Integer.MAX_VALUE;
            for (long key : all) {
                add(key);
            }
        }

        /** Roughly how far the nearest section is from the camera (the inner radius of its shell), in blocks; infinite when there is none. */
        double nearestDistance() {
            return size == 0 ? Double.POSITIVE_INFINITY : findLowest() * 16.0;
        }

        Long poll() {
            if (size == 0) {
                return null;
            }
            ArrayList<Long> shell = shells.get(findLowest());
            size--;
            return shell.remove(shell.size() - 1);
        }

        void clear() {
            shells.clear();
            center = null;
            size = 0;
            lowest = Integer.MAX_VALUE;
        }

        private int findLowest() {
            while (shells.get(lowest).isEmpty()) {
                lowest++;
            }
            return lowest;
        }

        private int shellOf(long key) {
            if (center == null) {
                return 0;
            }
            double dx = (sectionKeyX(key) << 4) + 8 - center.x;
            double dy = (sectionKeyY(key) << 4) + 8 - center.y;
            double dz = (sectionKeyZ(key) << 4) + 8 - center.z;
            return (int) (Math.sqrt(dx * dx + dy * dy + dz * dz) / 16.0);
        }
    }

    /** Whether a block change in this section is sent as urgent: the player can be the one who made it, or stands next to it. Without a camera position, yes. */
    private boolean withinUrgentRange(long sectionKey) {
        Vec3 camera = cameraPosition;
        if (camera == null) {
            return true;
        }
        double dx = (sectionKeyX(sectionKey) << 4) + 8 - camera.x;
        double dy = (sectionKeyY(sectionKey) << 4) + 8 - camera.y;
        double dz = (sectionKeyZ(sectionKey) << 4) + 8 - camera.z;
        return dx * dx + dy * dy + dz * dz < URGENT_RANGE * URGENT_RANGE;
    }

    /** Queues what the renderer has of a chunk, or is about to get (in the pool, or waiting for its models), once more. */
    private void refreshChunk(int chunkX, int chunkZ) {
        BitSet sent = sentSections.get(chunkKey(chunkX, chunkZ));
        int minSection = level.getMinSection();
        for (int i = 0; i < level.getSectionsCount(); i++) {
            long key = sectionKey(chunkX, minSection + i, chunkZ);
            if (sent != null && sent.get(i) || building.containsKey(key) || deferred.containsKey(key)) {
                lazy.add(key);
            }
        }
    }

    BlockExport exporter() {
        return export;
    }

    /** The radius in chunks around the camera of the world that is sent as sections. */
    int radius() {
        return radius;
    }

    private void updateRadius(Minecraft minecraft) {
        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (camera == null || !camera.isInitialized()) {
            return;
        }
        // The radius follows the render distance of the video settings (and of the server, which may allow less) when it is changed in the game.
        int wanted = followRenderDistance ? Math.max(2, Math.min(maxRadius, minecraft.options.getEffectiveRenderDistance())) : fixedRadius;
        if (wanted != radius) {
            TmcgiUeBridgeClient.LOGGER.info("TMCGI UE bridge: sending {} chunks around the camera now (was {})", wanted, radius);
            radius = wanted;
        }
        Vec3 position = camera.getPosition();
        cameraPosition = position;
        int centerX = Mth.floor(position.x) >> 4;
        int centerZ = Mth.floor(position.z) >> 4;

        // Chunks around the player load first, often before the load events are tracked (or before the level reset above clears them), so the
        // chunks that are really there are looked up directly instead of trusting the events alone.
        if (level != null) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    long key = chunkKey(centerX + dx, centerZ + dz);
                    if (!loadedChunks.contains(key) && level.getChunkSource().getChunk(centerX + dx, centerZ + dz, ChunkStatus.FULL, false) != null) {
                        loadedChunks.add(key);
                    }
                }
            }
        }

        List<long[]> candidates = new ArrayList<>();
        for (long key : loadedChunks) {
            int distance = Math.max(Math.abs(chunkKeyX(key) - centerX), Math.abs(chunkKeyZ(key) - centerZ));
            if (distance <= radius && !sentChunks.contains(key)) {
                candidates.add(new long[] {distance, key});
            }
        }
        candidates.sort((a, b) -> Long.compare(a[0], b[0]));
        for (long[] candidate : candidates) {
            sentChunks.add(candidate[1]);
            chunkQueue.put(candidate[1], tickCounter);
        }

        Iterator<Long> it = sentChunks.iterator();
        while (it.hasNext()) {
            long key = it.next();
            int distance = Math.max(Math.abs(chunkKeyX(key) - centerX), Math.abs(chunkKeyZ(key) - centerZ));
            if (distance > radius + 1 || !loadedChunks.contains(key)) {
                it.remove();
                sentSections.remove(key);
                sentAir.remove(key);
                sentBuried.remove(key);
                sentHeights.remove(key);
                chunkQueue.remove(key);
                openSides.remove(key);
                connection.send(BridgeProtocol.chunkRemove(chunkKeyX(key), chunkKeyZ(key)));
            }
        }
    }

    /**
     * What the rain hits: the chunk's MOTION_BLOCKING height map, and after it the same without fluids (what the sun under water cannot go through), sent when either is
     * new or has changed.
     */
    private void sendHeightmap(int chunkX, int chunkZ, LevelChunk chunk) {
        short[] heights = new short[512];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                // getHeight is the highest block itself, one below the first free block that the frame carries.
                int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                heights[z * 16 + x] = (short) (top + 1);
                // Down through the fluid at the top (water, and what only holds it: seagrass, kelp) to the first block that stops motion.
                int y = top;
                pos.set((chunkX << 4) + x, y, (chunkZ << 4) + z);
                while (y >= minY) {
                    BlockState state = chunk.getBlockState(pos.setY(y));
                    // isSolid: what blocksMotion was built on (26.3 has no blocksMotion); seagrass and kelp are not solid, so the walk goes on through them.
                    if (state.isSolid() || state.getFluidState().isEmpty()) {
                        break;
                    }
                    y--;
                }
                heights[256 + z * 16 + x] = (short) (y + 1);
            }
        }
        long key = chunkKey(chunkX, chunkZ);
        short[] previous = sentHeights.get(key);
        if (previous != null && java.util.Arrays.equals(previous, heights)) {
            return;
        }
        sentHeights.put(key, heights);
        connection.send(BridgeProtocol.heightmap(chunkX, chunkZ, level.getMinSection() << 4, heights));
    }

    // ---- building a section

    private void sendSection(int chunkX, int sectionY, int chunkZ, boolean isUrgent) {
        // A waiting copy of this section is older than the one built now, and so is one that the pool is building.
        deferred.remove(sectionKey(chunkX, sectionY, chunkZ));
        Building inPool = building.get(sectionKey(chunkX, sectionY, chunkZ));
        if (inPool != null) {
            inPool.stale = true;
        }
        long chunkKey = chunkKey(chunkX, chunkZ);
        if (level == null || !sentChunks.contains(chunkKey)) {
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        int index = level.getSectionIndexFromSectionY(sectionY);
        if (chunk == null || index < 0 || index >= level.getSectionsCount()) {
            return;
        }
        LevelChunkSection section = chunk.getSection(index);
        if (section.hasOnlyAir()) {
            sendEmpty(chunkKey, chunkX, sectionY, chunkZ, index, BridgeProtocol.EMPTY_AIR);
            return;
        }

        short[] indices = new short[GRID * GRID * GRID];
        List<String> palette = new ArrayList<>();
        palette.add("minecraft:air");
        List<BlockState> paletteStates = new ArrayList<>();
        paletteStates.add(null);
        // By state, or by the name of the variant for a model that depends on its place (BlockExport.variantAt).
        java.util.HashMap<Object, Integer> ids = new java.util.HashMap<>();
        IdentityHashMap<BlockState, Boolean> opaque = new IdentityHashMap<>();
        IdentityHashMap<BlockState, String> stateNames = new IdentityHashMap<>();
        // A section has no visible face when every block in it, and every block that touches one of its six sides from outside, is a full opaque
        // cube. Glass, leaves, ice and the like are not, and neither is air (so unloaded neighbours count as open). Such a section is not sent.
        boolean mayShowFace = false;
        List<String> emitterNames = new ArrayList<>();
        List<int[]> emitterInfos = new ArrayList<>();
        List<String> waitingFor = new ArrayList<>();
        PalettedContainer<BlockState> states = section.getStates();
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        int baseX = chunkX << 4;
        int baseY = sectionY << 4;
        int baseZ = chunkZ << 4;
        for (int y = -1; y <= 16; y++) {
            for (int z = -1; z <= 16; z++) {
                for (int x = -1; x <= 16; x++) {
                    BlockState state;
                    if (x >= 0 && x < 16 && y >= 0 && y < 16 && z >= 0 && z < 16) {
                        state = states.get(x, y, z);
                    } else {
                        state = level.getBlockState(position.set(baseX + x, baseY + y, baseZ + z));
                    }
                    if (!mayShowFace) {
                        boolean innerX = x >= 0 && x < 16;
                        boolean innerY = y >= 0 && y < 16;
                        boolean innerZ = z >= 0 && z < 16;
                        // Inside the section, or one of the 6 x 256 blocks that touch a side; the edges and corners of the border cannot show a face.
                        boolean relevant = (innerX && innerY && innerZ)
                            || (!innerX && innerY && innerZ) || (innerX && !innerY && innerZ) || (innerX && innerY && !innerZ);
                        if (relevant) {
                            Boolean full = opaque.get(state);
                            if (full == null) {
                                full = !state.isAir() && state.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                                opaque.put(state, full);
                            }
                            if (!full) {
                                mayShowFace = true;
                            }
                        }
                    }
                    int id = 0;
                    if (!state.isAir()) {
                        // As in build: only a block of the section that is not closed in on all six sides takes its place's model.
                        boolean inner = x >= 0 && x < 16 && y >= 0 && y < 16 && z >= 0 && z < 16;
                        String variant = inner && export.isPositional(state) && !enclosedInLevel(baseX + x, baseY + y, baseZ + z, opaque)
                            ? export.variantName(state, stateNames.computeIfAbsent(state, BlockStateNames::of), level, position.set(baseX + x, baseY + y, baseZ + z)) : null;
                        Object key = variant != null ? variant : state;
                        Integer known = ids.get(key);
                        if (known == null) {
                            known = palette.size();
                            String stateName = variant != null ? variant : stateNames.computeIfAbsent(state, BlockStateNames::of);
                            palette.add(stateName);
                            paletteStates.add(state);
                            if (!export.isReady(stateName)) {
                                // Its model and textures are made on another thread: this section waits for them.
                                export.request(stateName, state, isUrgent);
                                waitingFor.add(stateName);
                            }
                            int emission = state.getLightEmission();
                            if (emission > 0 && !emissionSent.contains(stateName)) {
                                emitterNames.add(stateName);
                                int color = EmitterColor.of(state);
                                emitterInfos.add(new int[] {Math.min(emission, 15), (state.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? 1 : 0) | (color >= 0 ? 2 : 0), Math.max(color, 0)});
                            }
                            ids.put(key, known);
                        }
                        id = known;
                    }
                    indices[((y + 1) * GRID + (z + 1)) * GRID + (x + 1)] = (short) id;
                }
            }
        }
        if (!mayShowFace) {
            // Buried in solid blocks: nothing of it can be seen. If it was sent before (a block next to it was just filled), it is taken away.
            sendEmpty(chunkKey, chunkX, sectionY, chunkZ, index, BridgeProtocol.EMPTY_BURIED);
            return;
        }
        if (!waitingFor.isEmpty()) {
            deferred.put(sectionKey(chunkX, sectionY, chunkZ), new Deferred(isUrgent, chunkX, sectionY, chunkZ, index, palette, paletteStates, indices, emitterNames, emitterInfos,
                waitingFor));
            return;
        }
        finishSection(chunkX, sectionY, chunkZ, index, isUrgent, palette, paletteStates, indices, emitterNames, emitterInfos);
    }

    /** The section's own frame, with the light levels of its new emitters ahead of it. The block models it needs are queued before this. */
    private void finishSection(int chunkX, int sectionY, int chunkZ, int index, boolean isUrgent, List<String> palette, List<BlockState> paletteStates,
                               short[] indices, List<String> emitterNames, List<int[]> emitterInfos) {
        sendEmission(emitterNames, emitterInfos);
        connection.send(BridgeProtocol.section(chunkX, sectionY, chunkZ, (++revision & 0x7FFFFFFF) | (isUrgent ? 0x80000000 : 0), palette, indices,
            worldTints(level, chunkX, sectionY, chunkZ, palette, paletteStates, indices)));
        markSent(chunkX, chunkZ, index);
    }

    /** The light levels of the states that the renderer has not been told yet, ahead of the first section that has them, in the same queue. */
    private void sendEmission(List<String> emitterNames, List<int[]> emitterInfos) {
        List<String> newNames = new ArrayList<>();
        List<int[]> newInfos = new ArrayList<>();
        for (int i = 0; i < emitterNames.size(); i++) {
            if (!emissionSent.contains(emitterNames.get(i))) {
                newNames.add(emitterNames.get(i));
                newInfos.add(emitterInfos.get(i));
            }
        }
        if (!newNames.isEmpty()) {
            connection.send(BridgeProtocol.emission(newNames, newInfos));
            emissionSent.addAll(newNames);
        }
    }

    /** The names and light infos of the states that give light, as sendEmission takes them, of those the renderer has not been told yet. */
    private void emittersOf(List<BlockState> states, List<String> stateNames, List<int[]> infos, List<String> names) {
        for (int i = 0; i < states.size(); i++) {
            BlockState state = states.get(i);
            String name = stateNames.get(i);
            if (!emissionSent.contains(name)) {
                int color = EmitterColor.of(state);
                names.add(name);
                infos.add(new int[] {Math.min(state.getLightEmission(), 15), (state.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? 1 : 0) | (color >= 0 ? 2 : 0), Math.max(color, 0)});
            }
        }
    }

    private void markSent(int chunkX, int chunkZ, int index) {
        sentSections.computeIfAbsent(chunkKey(chunkX, chunkZ), k -> new BitSet()).set(index);
        BitSet air = sentAir.get(chunkKey(chunkX, chunkZ));
        if (air != null) {
            air.clear(index);
        }
        BitSet buried = sentBuried.get(chunkKey(chunkX, chunkZ));
        if (buried != null) {
            buried.clear(index);
        }
    }

    // ---- building a section on the pool

    /** Gives the section to the pool (or, if it is there already, has it built again when it is back). Client thread. */
    private void startBuild(int chunkX, int sectionY, int chunkZ) {
        long key = sectionKey(chunkX, sectionY, chunkZ);
        Building running = building.get(key);
        if (running != null) {
            running.again = true;
            return;
        }
        // A waiting copy of this section is older than the one built now.
        deferred.remove(key);
        long chunkKey = chunkKey(chunkX, chunkZ);
        if (level == null || !sentChunks.contains(chunkKey)) {
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        int index = level.getSectionIndexFromSectionY(sectionY);
        if (chunk == null || index < 0 || index >= level.getSectionsCount()) {
            return;
        }
        LevelChunkSection section = chunk.getSection(index);
        if (section.hasOnlyAir()) {
            sendEmpty(chunkKey, chunkX, sectionY, chunkZ, index, BridgeProtocol.EMPTY_AIR);
            return;
        }
        // Blocks whose model depends on their place (Continuity's connected textures): their models are asked on the pool thread, in a copy of the sections around.
        BlockAndTintGetter region = null;
        if (section.getStates().maybeHas(export::isPositional)) {
            if (regionCache == null) {
                regionCache = new RenderRegionCache();
            }
            BlockPos origin = new BlockPos(chunkX << 4, sectionY << 4, chunkZ << 4);
            region = regionCache.createRegion(level, origin, origin.offset(15, 15, 15), 1);
        }
        Snapshot snapshot = new Snapshot(buildGeneration, chunkX, sectionY, chunkZ, index, section.getStates().copy(), border(chunkX, sectionY, chunkZ), region);
        building.put(key, new Building());
        ClientLevel world = level;
        builders.execute(() -> builtQueue.add(build(snapshot, world)));
    }

    /** The blocks of the one block border of a section, from the 26 sections around it (air where there is none), indexed as the section's grid. Client thread. */
    @SuppressWarnings("unchecked")
    private BlockState[] border(int chunkX, int sectionY, int chunkZ) {
        PalettedContainer<BlockState>[] around = new PalettedContainer[27];
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                LevelChunk chunk = level.getChunkSource().getChunk(chunkX + dx, chunkZ + dz, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    int index = level.getSectionIndexFromSectionY(sectionY + dy);
                    if (index >= 0 && index < level.getSectionsCount()) {
                        around[((dy + 1) * 3 + (dz + 1)) * 3 + (dx + 1)] = chunk.getSection(index).getStates();
                    }
                }
            }
        }
        BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        BlockState[] border = new BlockState[GRID * GRID * GRID];
        for (int y = -1; y <= 16; y++) {
            int sy = y < 0 ? 0 : y > 15 ? 2 : 1;
            for (int z = -1; z <= 16; z++) {
                int sz = z < 0 ? 0 : z > 15 ? 2 : 1;
                for (int x = -1; x <= 16; x++) {
                    int sx = x < 0 ? 0 : x > 15 ? 2 : 1;
                    if (sx == 1 && sy == 1 && sz == 1) {
                        x = 15;
                        continue;
                    }
                    PalettedContainer<BlockState> states = around[(sy * 3 + sz) * 3 + sx];
                    border[((y + 1) * GRID + (z + 1)) * GRID + (x + 1)] = states == null ? air : states.get(x & 15, y & 15, z & 15);
                }
            }
        }
        return border;
    }

    /** A block of the level with a full opaque block on each of its six sides. Client thread. */
    private boolean enclosedInLevel(int x, int y, int z, IdentityHashMap<BlockState, Boolean> opaque) {
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        for (int[] step : SIDES) {
            if (!isFull(level.getBlockState(next.set(x + step[0], y + step[1], z + step[2])), opaque)) {
                return false;
            }
        }
        return true;
    }

    /** A block of the section with a full opaque block on each of its six sides (the copy's own blocks or its border). */
    private static boolean enclosed(Snapshot from, int x, int y, int z, IdentityHashMap<BlockState, Boolean> opaque) {
        for (int[] step : SIDES) {
            int nx = x + step[0];
            int ny = y + step[1];
            int nz = z + step[2];
            BlockState next = nx >= 0 && nx < 16 && ny >= 0 && ny < 16 && nz >= 0 && nz < 16
                ? from.blocks().get(nx, ny, nz) : from.border()[((ny + 1) * GRID + (nz + 1)) * GRID + (nx + 1)];
            if (!isFull(next, opaque)) {
                return false;
            }
        }
        return true;
    }

    private static final int[][] SIDES = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};

    private static boolean isFull(BlockState state, IdentityHashMap<BlockState, Boolean> opaque) {
        Boolean full = opaque.get(state);
        if (full == null) {
            full = !state.isAir() && state.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            opaque.put(state, full);
        }
        return full;
    }

    /** Builds a section from its copy, as sendSection does. A thread of the pool. */
    private Built build(Snapshot from, ClientLevel world) {
        Built built = new Built(from);
        try {
            short[] indices = new short[GRID * GRID * GRID];
            List<String> palette = new ArrayList<>();
            palette.add("minecraft:air");
            List<BlockState> paletteStates = new ArrayList<>();
            paletteStates.add(null);
            // By state, or by the name of the variant for a model that depends on its place.
            HashMap<Object, Integer> ids = new HashMap<>();
            IdentityHashMap<BlockState, Boolean> opaque = new IdentityHashMap<>();
            IdentityHashMap<BlockState, String> names = new IdentityHashMap<>();
            BlockPos.MutableBlockPos place = new BlockPos.MutableBlockPos();
            int baseX = from.chunkX() << 4;
            int baseY = from.sectionY() << 4;
            int baseZ = from.chunkZ() << 4;
            boolean mayShowFace = false;
            for (int y = -1; y <= 16; y++) {
                for (int z = -1; z <= 16; z++) {
                    for (int x = -1; x <= 16; x++) {
                        boolean innerX = x >= 0 && x < 16;
                        boolean innerY = y >= 0 && y < 16;
                        boolean innerZ = z >= 0 && z < 16;
                        int cell = ((y + 1) * GRID + (z + 1)) * GRID + (x + 1);
                        BlockState state = innerX && innerY && innerZ ? from.blocks().get(x, y, z) : from.border()[cell];
                        if (!mayShowFace) {
                            // Inside the section, or one of the 6 x 256 blocks that touch a side (as sendSection).
                            boolean relevant = (innerX && innerY && innerZ)
                                || (!innerX && innerY && innerZ) || (innerX && !innerY && innerZ) || (innerX && innerY && !innerZ);
                            if (relevant) {
                                Boolean full = opaque.get(state);
                                if (full == null) {
                                    full = !state.isAir() && state.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                                    opaque.put(state, full);
                                }
                                if (!full) {
                                    mayShowFace = true;
                                }
                            }
                        }
                        int id = 0;
                        if (!state.isAir()) {
                            String stateName = names.computeIfAbsent(state, BlockStateNames::of);
                            String variant = null;
                            // Only a block of the section that can be seen takes its place's model: the border is only there for what hides what, and a block closed
                            // in on all six sides shows nothing, whatever its model is.
                            if (innerX && innerY && innerZ && export.isPositional(state) && !enclosed(from, x, y, z, opaque)) {
                                if (from.region() == null) {
                                    // No copy of the sections around was made (not expected: it is made when the palette may hold such a block): the client thread builds it.
                                    built.onClientThread = true;
                                    return built;
                                }
                                variant = export.variantName(state, stateName, from.region(), place.set(baseX + x, baseY + y, baseZ + z));
                            }
                            Object key = variant != null ? variant : state;
                            Integer known = ids.get(key);
                            if (known == null) {
                                known = palette.size();
                                stateName = variant != null ? variant : stateName;
                                palette.add(stateName);
                                paletteStates.add(state);
                                if (!export.isReady(stateName)) {
                                    export.request(stateName, state, false);
                                    built.waiting.add(stateName);
                                }
                                if (state.getLightEmission() > 0) {
                                    built.emitters.add(state);
                                    built.emitterStateNames.add(stateName);
                                }
                                ids.put(key, known);
                            }
                            id = known;
                        }
                        indices[cell] = (short) id;
                    }
                }
            }
            if (!mayShowFace) {
                built.buried = true;
                return built;
            }
            built.palette = palette;
            built.paletteStates = paletteStates;
            built.indices = indices;
            if (built.waiting.isEmpty()) {
                built.frame = BridgeProtocol.section(from.chunkX(), from.sectionY(), from.chunkZ(), 0, palette, indices,
                    worldTints(world, from.chunkX(), from.sectionY(), from.chunkZ(), palette, paletteStates, indices));
            }
        } catch (RuntimeException e) {
            // A tint source or model that does not take being asked off the client thread: built there.
            built.onClientThread = true;
        }
        return built;
    }

    /** Sends what the pool has built. Client thread. */
    private void finishBuilt() {
        Built done;
        while ((done = builtQueue.poll()) != null) {
            Snapshot from = done.from;
            if (from.generation() != buildGeneration) {
                continue;
            }
            long key = sectionKey(from.chunkX(), from.sectionY(), from.chunkZ());
            Building state = building.remove(key);
            if (state == null) {
                continue;
            }
            if (!state.stale && level != null && sentChunks.contains(chunkKey(from.chunkX(), from.chunkZ()))) {
                if (done.onClientThread) {
                    sendSection(from.chunkX(), from.sectionY(), from.chunkZ(), false);
                } else if (done.buried) {
                    sendEmpty(chunkKey(from.chunkX(), from.chunkZ()), from.chunkX(), from.sectionY(), from.chunkZ(), from.index(), BridgeProtocol.EMPTY_BURIED);
                } else {
                    List<String> emitterNames = new ArrayList<>();
                    List<int[]> emitterInfos = new ArrayList<>();
                    emittersOf(done.emitters, done.emitterStateNames, emitterInfos, emitterNames);
                    if (done.frame == null) {
                        // Waits for its block models, as one built on the client thread (retryDeferred).
                        deferred.put(key, new Deferred(false, from.chunkX(), from.sectionY(), from.chunkZ(), from.index(), done.palette, done.paletteStates,
                            done.indices, emitterNames, emitterInfos, done.waiting));
                    } else {
                        sendEmission(emitterNames, emitterInfos);
                        // The revision is the one the frame was built with (0): the order of sending is the order of the revisions.
                        ByteBuffer.wrap(done.frame).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(17, ++revision & 0x7FFFFFFF);
                        connection.send(done.frame);
                        markSent(from.chunkX(), from.chunkZ(), from.index());
                    }
                }
            }
            if (state.again) {
                lazy.add(key);
            }
        }
    }

    /**
     * A section that is not sent, and why (BridgeProtocol.EMPTY_*): the renderer takes it away if it has it, and its search for the caves the camera can reach
     * goes through air and not through buried sections, and waits for the ones it has not been told about yet. Told once, until that changes.
     */
    private void sendEmpty(long chunkKey, int chunkX, int sectionY, int chunkZ, int index, int why) {
        BitSet sent = sentSections.computeIfAbsent(chunkKey, k -> new BitSet());
        BitSet told = (why == BridgeProtocol.EMPTY_AIR ? sentAir : sentBuried).computeIfAbsent(chunkKey, k -> new BitSet());
        BitSet other = (why == BridgeProtocol.EMPTY_AIR ? sentBuried : sentAir).get(chunkKey);
        if (!sent.get(index) && told.get(index)) {
            return;
        }
        sent.clear(index);
        told.set(index);
        if (other != null) {
            other.clear(index);
        }
        connection.send(BridgeProtocol.sectionRemove(chunkX, sectionY, chunkZ, why));
    }

    /**
     * The colours the world gives the blocks of the section (grass, leaves, vines, water: the biome, blended as Minecraft blends it), from Minecraft's own tint
     * sources, the way it colours a chunk it builds. Per block whose model has such quads, and per tint index: the block's index in the section (x + 16 z + 256 y)
     * and the tint index, then 0xRRGGBB, packed as (cell << 8 | tint) and colour. Also on a thread of the pool: Minecraft asks the level's tints from the threads
     * that build its own chunks too.
     */
    private int[] worldTints(ClientLevel level, int chunkX, int sectionY, int chunkZ, List<String> palette, List<BlockState> paletteStates, short[] indices) {
        int[][] tintsOf = new int[palette.size()][];
        boolean any = false;
        for (int id = 1; id < palette.size(); id++) {
            tintsOf[id] = export.worldTints(palette.get(id));
            any |= tintsOf[id] != null;
        }
        if (!any || level == null) {
            return new int[0];
        }
        net.minecraft.client.color.block.BlockColors colors = Minecraft.getInstance().getBlockColors();
        int[] out = new int[256];
        int count = 0;
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int id = indices[((y + 1) * GRID + (z + 1)) * GRID + (x + 1)];
                    int[] tints = id > 0 ? tintsOf[id] : null;
                    if (tints == null) {
                        continue;
                    }
                    BlockState state = paletteStates.get(id);
                    position.set((chunkX << 4) + x, (sectionY << 4) + y, (chunkZ << 4) + z);
                    for (int tint : tints) {
                        if (count + 2 > out.length) {
                            out = java.util.Arrays.copyOf(out, out.length * 2);
                        }
                        out[count++] = ((x + 16 * z + 256 * y) << 8) | tint;
                        // The fluid's own tint source (BLOCK_INFO's FLUID_WORLD_TINT), else the block's.
                        // 1.20.1: Fabric's FluidRenderHandler for the fluid, the block's BlockColor provider otherwise (-1 when it has none: white).
                        int color;
                        if (tint == BridgeProtocol.FLUID_TINT_INDEX) {
                            net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler handler =
                                net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry.INSTANCE.get(state.getFluidState().getType());
                            color = handler == null ? -1 : handler.getFluidColor(level, position, state.getFluidState());
                        } else {
                            color = colors.getColor(state, level, position, tint);
                        }
                        out[count++] = color == -1 ? 0xFFFFFF : color & 0xFFFFFF;
                    }
                }
            }
        }
        return java.util.Arrays.copyOf(out, count);
    }
}
