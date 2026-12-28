package dev.leon.tmcgiue;

import net.minecraft.client.Minecraft;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * An experiment, off unless the environment variable TMCGI_DH_PROBE is set: reads what Distant Horizons has stored around the player and writes it into the log, to learn
 * how its data looks (the size of a tile at each detail level, how far out there is data, at which detail). Nothing is sent to the renderer.
 *
 * Distant Horizons is reached only by reflection: the bridge does not depend on it at compile time, so it also runs without it, and the same code can follow the
 * differences between the versions of its API (see the names that are tried below).
 */
final class DhProbe {
    private static final boolean ENABLED = System.getenv("TMCGI_DH_PROBE") != null;
    private static final int ROUNDS = parseRounds(System.getenv("TMCGI_DH_PROBE"));
    private static final long INTERVAL_NANOS = 10_000_000_000L;
    private static long next;
    private static int rounds;
    private static boolean missing;

    private DhProbe() {
    }

    private static int parseRounds(String text) {
        try {
            return text == null ? 0 : Math.max(1, Integer.parseInt(text.trim()));
        } catch (NumberFormatException e) {
            return 12;
        }
    }

    private static final java.util.concurrent.ExecutorService WORKER = java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "TMCGI-DH-Probe");
        thread.setDaemon(true);
        return thread;
    });
    /** The reads themselves: one thread per read, so one that never returns is left behind (and counted) instead of holding up the others. */
    private static final java.util.concurrent.ExecutorService READS = java.util.concurrent.Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "TMCGI-DH-Read");
        thread.setDaemon(true);
        return thread;
    });
    private static final java.util.concurrent.atomic.AtomicInteger ABANDONED = new java.util.concurrent.atomic.AtomicInteger();
    private static final long READ_TIMEOUT_MILLIS = 4000;
    private static volatile long jobStarted;
    private static volatile boolean jobRunning;

    /**
     * Distant Horizons reads block on a future (the data may have to be loaded from its database first), and one for a level that it is not working on can wait for ever:
     * on the client thread that froze the game. So every read runs on a worker thread of its own, and the client thread only hands it the player's position.
     */
    static void tick(Minecraft client) {
        if (!ENABLED || missing || rounds >= ROUNDS || client.level == null || client.player == null) {
            return;
        }
        long now = System.nanoTime();
        if (jobRunning) {
            if (now - jobStarted > 15_000_000_000L && now >= next) {
                next = now + INTERVAL_NANOS;
                log("the last read has been waiting for " + (now - jobStarted) / 1_000_000_000L + " s, the client thread goes on");
            }
            return;
        }
        if (now < next) {
            return;
        }
        next = now + INTERVAL_NANOS;
        double x = client.player.getX();
        double z = client.player.getZ();
        String dimension = client.level.dimension().identifier().toString();
        jobRunning = true;
        jobStarted = now;
        WORKER.execute(() -> {
            try {
                run(x, z, dimension);
                rounds++;
            } catch (ClassNotFoundException e) {
                missing = true;
                log("Distant Horizons is not installed");
            } catch (Throwable t) {
                rounds++;
                TmcgiUeBridgeClient.LOGGER.warn("DH probe failed", t);
            } finally {
                jobRunning = false;
            }
        });
    }

    private static void run(double playerX, double playerZ, String dimension) throws Exception {
        Class<?> api = Class.forName("com.seibel.distanthorizons.api.DhApi");
        Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
        log("round " + (rounds + 1) + ": DH mod " + callStatic(api, "getModVersion") + ", API " + callStatic(api, "getApiMajorVersion") + "." + callStatic(api, "getApiMinorVersion")
            + "." + callStatic(api, "getApiPatchVersion"));
        Object repo = delayed.getField("terrainRepo").get(null);
        Object world = delayed.getField("worldProxy").get(null);
        Object configs = delayed.getField("configs").get(null);
        if (repo == null || world == null) {
            log("  not ready yet (terrainRepo " + (repo != null) + ", worldProxy " + (world != null) + ")");
            return;
        }
        boolean loaded = (Boolean) call(world, "worldLoaded");
        log("  world loaded: " + loaded);
        if (!loaded) {
            return;
        }
        if (configs != null) {
            Object graphics = call(configs, "graphics");
            log("  DH render distance (chunks): " + call(call(graphics, "chunkRenderDistance"), "getValue") + ", rendering enabled: " + call(call(graphics, "renderingEnabled"), "getValue")
                + ", vertical quality: " + call(call(graphics, "verticalQuality"), "getValue") + ", horizontal quality: " + call(call(graphics, "horizontalQuality"), "getValue"));
        }
        // The level objects of the API: in a single player game Distant Horizons has more than one (the server's and the client's), and only the one that it keeps
        // its data under gives an answer. Every one is tried, at the player's column, and the first that answers is used.
        int bx = (int) Math.floor(playerX);
        int bz = (int) Math.floor(playerZ);
        java.util.List<Object> candidates = new java.util.ArrayList<>();
        Object single = null;
        try {
            single = call(world, "getSinglePlayerLevel");
            if (single != null) {
                log("  single player level: " + describeLevel(single));
            }
        } catch (Exception e) {
            log("  getSinglePlayerLevel: " + (e.getCause() != null ? e.getCause() : e));
        }
        for (Object candidate : (Iterable<?>) call(world, "getAllLoadedLevelWrappers")) {
            boolean here = String.valueOf(call(candidate, "getDimensionName")).equals(dimension);
            log("  loaded level: " + describeLevel(candidate) + (here ? " (the player's)" : ""));
            // Only the player's dimension is read: a read in another one may never return. And of its levels the server's: the client's, when a server's is there, never
            // answers (its read waits for ever).
            if (here && String.valueOf(call(candidate, "getLevelType")).contains("SERVER")) {
                candidates.add(candidate);
            }
        }
        if (candidates.isEmpty() && single != null) {
            candidates.add(single);
        }
        Object cache = null;
        for (String name : new String[] {"createSoftCache", "getSoftCache"}) {
            try {
                cache = call(repo, name);
                log("  cache from " + name);
                break;
            } catch (NoSuchMethodException ignored) {
            }
        }
        Object level = null;
        for (Object candidate : candidates) {
            Object result = timedRead(repo, "getColumnDataAtBlockPos", candidate, bx, bz, cache);
            String message = messageOf(result);
            boolean answered = !message.contains("before the world has loaded");
            log("  level " + describeLevel(candidate) + " answers: " + answered + " (" + message + ")");
            if (answered && level == null) {
                level = candidate;
            }
        }
        if (level == null) {
            log("  no level answers yet");
            return;
        }
        log("  player at block " + bx + ", " + bz);
        for (int detail : rounds < 2 ? new int[] {0, 2, 4, 6, 8} : new int[] {4, 6}) {
            describeTile(repo, level, cache, detail, Math.floorDiv(bx, 1 << detail), Math.floorDiv(bz, 1 << detail));
        }
        for (int distance : new int[] {300, 500, 800, 1200, 2000}) {
            describeTile(repo, level, cache, 6, Math.floorDiv(bx + distance, 64), Math.floorDiv(bz, 64));
        }
        for (int distance : new int[] {0, 100, 200, 300, 400, 600, 800, 1200, 1600, 2400, 3200, 4000}) {
            describeColumn(repo, level, cache, bx + distance, bz);
        }
    }

    /** The data of the tile at a detail level: the size of the array and how many data points it has. */
    private static void describeTile(Object repo, Object level, Object cache, int detail, int tileX, int tileZ) {
        try {
            long start = System.nanoTime();
            Object result = timedRead(repo, "getAllTerrainDataAtDetailLevelAndPos", level, (byte) detail, tileX, tileZ, cache);
            long millis = (System.nanoTime() - start) / 1_000_000L;
            Object payload = payloadOf(result);
            if (payload == null) {
                log("  detail " + detail + " tile (" + tileX + ", " + tileZ + "): no data (" + messageOf(result) + "), " + millis + " ms");
                return;
            }
            int width = Array.getLength(payload);
            int depth = width > 0 ? Array.getLength(Array.get(payload, 0)) : 0;
            long points = 0;
            long solid = 0;
            long filled = 0;
            int most = 0;
            long[] byDetail = new long[16];
            Object sample = null;
            for (int x = 0; x < width; x++) {
                Object row = Array.get(payload, x);
                for (int z = 0; z < Array.getLength(row); z++) {
                    Object column = Array.get(row, z);
                    int length = column == null ? 0 : Array.getLength(column);
                    points += length;
                    if (length > 0) {
                        filled++;
                        most = Math.max(most, length);
                    }
                    for (int i = 0; i < length; i++) {
                        Object point = Array.get(column, i);
                        byDetail[Math.min(15, (Byte) point.getClass().getField("detailLevel").get(point))]++;
                        if (!isAir(point)) {
                            solid++;
                            if (sample == null) {
                                sample = point;
                            }
                        }
                    }
                }
            }
            StringBuilder details = new StringBuilder();
            for (int i = 0; i < byDetail.length; i++) {
                if (byDetail[i] > 0) {
                    details.append(" d").append(i).append('=').append(byDetail[i]);
                }
            }
            log("  detail " + detail + " tile (" + tileX + ", " + tileZ + "): " + width + " x " + depth + " columns, " + filled + " with data, " + points + " points (" + solid + " not air), at most "
                + most + " per column, " + millis + " ms, points by detail:" + details + (sample != null ? ", first solid: " + describePoint(sample) : ""));
        } catch (Exception e) {
            log("  detail " + detail + " tile failed: " + e);
        }
    }

    /** The column at a block: what Distant Horizons has there, and at which detail. */
    private static void describeColumn(Object repo, Object level, Object cache, int x, int z) {
        try {
            Object result = timedRead(repo, "getColumnDataAtBlockPos", level, x, z, cache);
            Object payload = payloadOf(result);
            if (payload == null || Array.getLength(payload) == 0) {
                log("  column at " + x + ", " + z + ": none (" + messageOf(result) + ")");
                return;
            }
            Object solid = null;
            int solidPoints = 0;
            for (int i = 0; i < Array.getLength(payload); i++) {
                Object point = Array.get(payload, i);
                if (!isAir(point)) {
                    solidPoints++;
                    if (solid == null) {
                        solid = point;
                    }
                }
            }
            log("  column at " + x + ", " + z + ": " + Array.getLength(payload) + " points, " + solidPoints + " not air, top solid " + (solid == null ? "none" : describePoint(solid)));
        } catch (Exception e) {
            log("  column at " + x + ", " + z + " failed: " + e);
        }
    }

    private static String describePoint(Object point) throws Exception {
        if (point == null) {
            return "null";
        }
        Class<?> type = point.getClass();
        Object state = type.getField("blockStateWrapper").get(point);
        String name = state == null ? "none" : String.valueOf(call(state, "getSerialString"));
        return String.format(Locale.ROOT, "{detail %s, y %s..%s, %s, block light %s, sky light %s}", type.getField("detailLevel").get(point), type.getField("bottomYBlockPos").get(point),
            type.getField("topYBlockPos").get(point), name, type.getField("blockLightLevel").get(point), type.getField("skyLightLevel").get(point));
    }

    private static boolean isAir(Object point) throws Exception {
        Object state = point.getClass().getField("blockStateWrapper").get(point);
        return state == null || (Boolean) call(state, "isAir");
    }

    private static String describeLevel(Object level) throws Exception {
        return level.getClass().getSimpleName() + " " + call(level, "getDimensionName") + " (" + call(level, "getLevelType") + ")";
    }

    private static Object payloadOf(Object result) throws Exception {
        return result == null ? null : result.getClass().getField("payload").get(result);
    }

    private static String messageOf(Object result) throws Exception {
        return result == null ? "null" : String.valueOf(result.getClass().getField("message").get(result));
    }

    /** Calls a method by name on an object: the first public method of that name that takes these arguments. */
    private static Object call(Object target, String name, Object... arguments) throws Exception {
        return invoke(target.getClass(), target, name, arguments);
    }

    /** A read of the data: it gives up after a few seconds (and the read is left behind, see READS). */
    private static Object timedRead(Object target, String name, Object... arguments) throws Exception {
        java.util.concurrent.Future<Object> read = READS.submit(() -> call(target, name, arguments));
        try {
            return read.get(READ_TIMEOUT_MILLIS, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            read.cancel(true);
            ABANDONED.incrementAndGet();
            throw new java.util.concurrent.TimeoutException(name + " did not return in " + READ_TIMEOUT_MILLIS + " ms (" + ABANDONED.get() + " left behind so far)");
        } catch (java.util.concurrent.ExecutionException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    private static Object callStatic(Class<?> type, String name, Object... arguments) throws Exception {
        return invoke(type, null, name, arguments);
    }

    private static Object invoke(Class<?> type, Object target, String name, Object[] arguments) throws Exception {
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != arguments.length) {
                continue;
            }
            Class<?>[] parameters = method.getParameterTypes();
            boolean fits = true;
            for (int i = 0; i < parameters.length; i++) {
                Object argument = arguments[i];
                fits &= argument == null ? !parameters[i].isPrimitive() : box(parameters[i]).isInstance(argument);
            }
            if (fits) {
                // The interface's method, not the implementation's (a class that is not public cannot be called through reflection).
                method.setAccessible(true);
                return method.invoke(target, arguments);
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name + " with " + arguments.length + " argument(s)");
    }

    private static Class<?> box(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        return switch (type.getName()) {
            case "int" -> Integer.class;
            case "byte" -> Byte.class;
            case "boolean" -> Boolean.class;
            case "long" -> Long.class;
            case "float" -> Float.class;
            case "double" -> Double.class;
            case "short" -> Short.class;
            default -> Character.class;
        };
    }

    private static void log(String text) {
        TmcgiUeBridgeClient.LOGGER.info("[DH probe] {}", text);
    }
}
