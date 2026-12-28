package dev.leon.tmcgiue.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The sprites of one texture atlas by the place they have in it, for particles whose sprites are sent as pictures of their own instead of the whole atlas (the block
 * atlas of a high resolution pack is 16384 x 16384: more than one frame may carry, and a gigabyte in the renderer). A particle only says where in the atlas its
 * corners are; find gives the sprite around them, toPicture turns the corners into those of the sprite's own picture.
 * <p>
 * Made and asked on the render thread; an entry's state is also set by the thread that sends its picture.
 */
public final class SpriteIndex<S> {
    private static final int CELLS = 64;

    /** A sprite, and how far its picture is on its way to the renderer. */
    public static final class Entry<S> {
        public final S sprite;
        /** What the renderer knows the picture by. */
        public final String name;
        private final float u0;
        private final float v0;
        private final float u1;
        private final float v1;
        public volatile boolean sent;
        public volatile boolean sending;
        /** Not to be tried again before this time (nanoTime), when failed is set. */
        public volatile long retryAt;
        public volatile boolean failed;

        private Entry(S sprite, String name, float u0, float v0, float u1, float v1) {
            this.sprite = sprite;
            this.name = name;
            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;
        }

        /** Turns the four atlas coordinates from first on into coordinates of the sprite's own picture, 0 to 1. */
        public void toPicture(float[] u, float[] v, int first) {
            for (int i = first; i < first + 4; i++) {
                u[i] = Math.min(Math.max((u[i] - u0) / (u1 - u0), 0.0f), 1.0f);
                v[i] = Math.min(Math.max((v[i] - v0) / (v1 - v0), 0.0f), 1.0f);
            }
        }
    }

    /** The atlas's own collection of sprites this was made from: another one after a resource reload means that this is out of date. */
    public final Object source;
    private final List<List<Entry<S>>> cells = new ArrayList<>(CELLS * CELLS);

    public SpriteIndex(Object source) {
        this.source = source;
        for (int i = 0; i < CELLS * CELLS; i++) {
            cells.add(null);
        }
    }

    /** A sprite with its corners in the atlas (0 to 1). */
    public void add(S sprite, String name, float u0, float v0, float u1, float v1) {
        if (!(u1 > u0) || !(v1 > v0)) {
            return;
        }
        Entry<S> entry = new Entry<>(sprite, name, u0, v0, u1, v1);
        for (int y = cell(v0); y <= cell(v1); y++) {
            for (int x = cell(u0); x <= cell(u1); x++) {
                List<Entry<S>> list = cells.get(y * CELLS + x);
                if (list == null) {
                    list = new ArrayList<>(4);
                    cells.set(y * CELLS + x, list);
                }
                list.add(entry);
            }
        }
    }

    /** The sprite around the middle of the four corners from first on; null when there is none. */
    public Entry<S> find(float[] u, float[] v, int first) {
        float middleU = (u[first] + u[first + 1] + u[first + 2] + u[first + 3]) * 0.25f;
        float middleV = (v[first] + v[first + 1] + v[first + 2] + v[first + 3]) * 0.25f;
        List<Entry<S>> list = cells.get(cell(middleV) * CELLS + cell(middleU));
        if (list != null) {
            for (Entry<S> entry : list) {
                if (middleU >= entry.u0 && middleU <= entry.u1 && middleV >= entry.v0 && middleV <= entry.v1) {
                    return entry;
                }
            }
        }
        return null;
    }

    private static int cell(float value) {
        return Math.min(Math.max((int) (value * CELLS), 0), CELLS - 1);
    }

    /** Every how many-th texel a picture of width x height takes so that neither side is above max. */
    public static int step(int width, int height, int max) {
        return Math.max(1, (Math.max(width, height) + max - 1) / max);
    }
}
