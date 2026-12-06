package dev.leon.tmcgiue;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Reads the far terrain from Distant Horizons (an optional mod: it is reached by reflection only, so the bridge neither needs it to compile nor to run, and the same code
 * follows the differences between the versions of its API). Only the public API of Distant Horizons is used: DhApi.Delayed.terrainRepo, worldProxy and configs.
 *
 * The names below are the ones of its API 4 to 7; the only difference between them that matters here is the cache (getSoftCache before API 5, createSoftCache after).
 * Not for the client thread: a read waits for Distant Horizons to load its data and can take long, or never return (the callers run it on threads of their own).
 */
final class DhLodSource {
    static final int NONE = Short.MIN_VALUE;
    static final int MAX_SEGMENTS = 3;
    private static final java.util.Set<String> SEEN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** What was found in one column: the top face of the highest solid block and its block state, and the water surface above it. */
    static final class Cell {
        int groundY = NONE;
        int waterY = NONE;
        String groundSerial;
        Object groundState;
        /**
         * The solid things of the column from the top down, as far as MAX_SEGMENTS (the first is the ground fields above, the last is the lowest that there is): each is the top
         * and bottom of a data point of Distant Horizons and its block state. Between two of them there may be air (a tree's crown over its trunk, an overhang).
         */
        int segments;
        final int[] segTop = new int[MAX_SEGMENTS];
        final int[] segBottom = new int[MAX_SEGMENTS];
        final String[] segSerial = new String[MAX_SEGMENTS];
        final Object[] segState = new Object[MAX_SEGMENTS];
        /** Why a read found nothing (a diagnostic): 1 no result, 2 no points, 3 no points at all, 4 only air, 5 only things that are not solid. */
        int why;

        void reset() {
            why = 0;
            groundY = NONE;
            waterY = NONE;
            groundSerial = null;
            groundState = null;
            segments = 0;
        }

        /** Takes over what another read found. */
        void copyFrom(Cell other) {
            groundY = other.groundY;
            waterY = other.waterY;
            groundSerial = other.groundSerial;
            groundState = other.groundState;
            segments = other.segments;
            for (int i = 0; i < other.segments; i++) {
                segTop[i] = other.segTop[i];
                segBottom[i] = other.segBottom[i];
                segSerial[i] = other.segSerial[i];
                segState[i] = other.segState[i];
            }
        }
    }

    /** A level (dimension) of Distant Horizons that can be read, and how far it reaches. */
    record Level(Object wrapper, int distanceChunks) {
    }

    private Object repo;
    private Object world;
    private Object configs;
    private Method column;
    private boolean columnWithCache;
    private Method cacheFactory;
    private Field payload;
    private Field pointState;
    private Field pointTop;
    private Field pointBottom;
    private Method isAir;
    private Method isSolid;
    private Method isLiquid;
    private Method serial;
    private Method wrapped;
    private boolean missing;

    boolean missing() {
        return missing;
    }

    /**
     * The level that Distant Horizons has for a dimension, ready to read, or null (not installed, not loaded yet, rendering switched off in its settings, a dimension with a
     * ceiling, where the top of the terrain is the ceiling). Of the levels of a dimension the server's is taken: in a single player game the client's never answers.
     */
    Level find(String dimension) {
        try {
            if (!bind()) {
                return null;
            }
            if (!(Boolean) call(world, "worldLoaded")) {
                return null;
            }
            Object graphics = call(configs, "graphics");
            if (!(Boolean) call(call(graphics, "renderingEnabled"), "getValue")) {
                return null;
            }
            int distance = (Integer) call(call(graphics, "chunkRenderDistance"), "getValue");
            Object found = null;
            Object fallback = null;
            for (Object candidate : (Iterable<?>) call(world, "getAllLoadedLevelWrappers")) {
                if (!dimension.equals(String.valueOf(call(candidate, "getDimensionName")))) {
                    continue;
                }
                if (String.valueOf(call(candidate, "getLevelType")).contains("SERVER")) {
                    found = candidate;
                    break;
                }
                fallback = candidate;
            }
            Object level = found != null ? found : fallback;
            if (level == null || (Boolean) call(level, "hasCeiling")) {
                return null;
            }
            return new Level(level, distance);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** A cache for reads (they are much faster with one), or null when this version has none. One per thread. */
    Object newCache() {
        try {
            return cacheFactory == null ? null : cacheFactory.invoke(repo);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Reads the column at a block position. False when there is no data there. */
    boolean read(Level level, Object cache, int x, int z, Cell out) throws ReflectiveOperationException {
        out.reset();
        Object result = columnWithCache ? column.invoke(repo, level.wrapper(), x, z, cache) : column.invoke(repo, level.wrapper(), x, z);
        if (result == null) {
            out.why = 1;
            return false;
        }
        if (payload == null) {
            payload = result.getClass().getField("payload");
        }
        Object points = payload.get(result);
        if (points == null) {
            out.why = 2;
            return false;
        }
        int count = Array.getLength(points);
        if (count == 0) {
            out.why = 3;
        }
        String waterSerial = null;
        Object loose = null;
        int looseTop = NONE;
        String looseSerial = null;
        Object waterState = null;
        for (int i = 0; i < count; i++) {
            Object point = Array.get(points, i);
            if (pointState == null) {
                pointState = point.getClass().getField("blockStateWrapper");
                pointTop = point.getClass().getField("topYBlockPos");
                pointBottom = point.getClass().getField("bottomYBlockPos");
            }
            Object state = pointState.get(point);
            if (state == null) {
                continue;
            }
            if (isAir == null) {
                isAir = method(state, "isAir");
                isSolid = method(state, "isSolid");
                isLiquid = method(state, "isLiquid");
                serial = method(state, "getSerialString");
                wrapped = method(state, "getWrappedMcObject");
            }
            if ((Boolean) isAir.invoke(state)) {
                if (out.why == 0 || out.why == 3) {
                    out.why = 4;
                }
                continue;
            }
            int top = (Integer) pointTop.get(point);
            String name = (String) serial.invoke(state);
            boolean lava = name.contains("lava");
            if ((Boolean) isLiquid.invoke(state) && !lava) {
                if (out.waterY == NONE && out.segments == 0) {
                    out.waterY = top;
                    waterSerial = name;
                    waterState = state;
                }
                continue;
            }
            if (!(Boolean) isSolid.invoke(state) && !lava) {
                // Plants and the like: the block under them gives the colour.
                out.why = 5;
                if (loose == null) {
                    loose = state;
                    looseTop = (Integer) pointTop.get(point);
                    looseSerial = name;
                }
                if (SEEN.size() < 40 && SEEN.add(name)) {
                    TmcgiUeBridgeClient.LOGGER.info("Far terrain: not solid: {} (liquid {})", name, isLiquid.invoke(state));
                }
                continue;
            }
            int bottom = (Integer) pointBottom.get(point);
            // The first solid thing is the ground (the top of the column); the ones under it are kept as far as there is room, and the lowest of all always (the part that the
            // renderer fills down to what is next to it).
            int slot = out.segments < MAX_SEGMENTS ? out.segments++ : MAX_SEGMENTS - 1;
            out.segTop[slot] = top;
            out.segBottom[slot] = bottom;
            out.segSerial[slot] = name;
            out.segState[slot] = state;
            if (slot == 0) {
                out.groundY = top;
                out.groundSerial = name;
                out.groundState = state;
            }
        }
        if (out.segments > 0) {
            return true;
        }
        if (out.waterY != NONE) {
            // Water with nothing under it that is known: the water is the surface.
            out.groundY = out.waterY;
            out.groundSerial = waterSerial;
            out.groundState = waterState;
            out.waterY = NONE;
            out.segments = 1;
            out.segTop[0] = out.groundY;
            out.segBottom[0] = out.groundY - 1;
            out.segSerial[0] = out.groundSerial;
            out.segState[0] = out.groundState;
            return true;
        }
        if (loose != null) {
            // Only things that are not solid (and not water): the highest of them is the surface rather than a hole.
            out.groundY = looseTop;
            out.groundSerial = looseSerial;
            out.groundState = loose;
            out.segments = 1;
            out.segTop[0] = looseTop;
            out.segBottom[0] = looseTop - 1;
            out.segSerial[0] = looseSerial;
            out.segState[0] = loose;
            return true;
        }
        return false;
    }

    /** The Minecraft block state that wraps a block state of Distant Horizons. Not for threads other than the client's, which owns the model data. */
    Object unwrap(Object state) throws ReflectiveOperationException {
        return wrapped.invoke(state);
    }

    private boolean bind() throws ReflectiveOperationException {
        if (repo != null && world != null && configs != null) {
            return true;
        }
        if (missing) {
            return false;
        }
        Class<?> delayed;
        try {
            Class.forName("com.seibel.distanthorizons.api.DhApi");
            delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
        } catch (ClassNotFoundException e) {
            missing = true;
            return false;
        }
        Object terrain = delayed.getField("terrainRepo").get(null);
        Object worldProxy = delayed.getField("worldProxy").get(null);
        Object config = delayed.getField("configs").get(null);
        if (terrain == null || worldProxy == null || config == null) {
            // Not initialised yet.
            return false;
        }
        for (Method method : terrain.getClass().getMethods()) {
            if (method.getName().equals("getColumnDataAtBlockPos")) {
                if (method.getParameterCount() == 4) {
                    column = method;
                    columnWithCache = true;
                } else if (method.getParameterCount() == 3 && column == null) {
                    column = method;
                }
            } else if (method.getParameterCount() == 0 && (method.getName().equals("createSoftCache") || method.getName().equals("getSoftCache"))) {
                cacheFactory = method;
            }
        }
        if (column == null) {
            missing = true;
            TmcgiUeBridgeClient.LOGGER.warn("Distant Horizons is installed, but its terrain data API has no column read: the far terrain is not shown");
            return false;
        }
        column.setAccessible(true);
        if (cacheFactory != null) {
            cacheFactory.setAccessible(true);
        }
        repo = terrain;
        world = worldProxy;
        configs = config;
        return true;
    }

    private static Method method(Object target, String name) throws NoSuchMethodException {
        for (Method method : target.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == 0) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new NoSuchMethodException(target.getClass().getName() + "." + name);
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        return method(target, name).invoke(target);
    }
}
