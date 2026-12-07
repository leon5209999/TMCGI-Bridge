package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.DynamicTexture;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The translators' dynamic textures (API v2, version free). Translators write pixels from any thread; once per frame the platform calls send with the renderer ids
 * of the textures that shown models use, and the DYNAMIC_TEXTURE frames go out (BridgeProtocol): a define when the texture is new to the renderer (or its size or
 * filtering changed, or the connection is new), then the rectangle around what changed since the last frame, within DynamicTexture.FRAME_BUDGET_BYTES a frame.
 *
 * <p>A texture's name (ModelStore's texture names) is PREFIX + translator + NUL + key; its ModelStore handle is its id for meshes, for good.
 */
public final class DynamicTextureStore {
    public static final DynamicTextureStore INSTANCE = new DynamicTextureStore();

    /** Texture names of dynamic textures start with this (not a resource name: no colon before the slash). */
    public static final String PREFIX = "tmcgi-dynamic\u0000";

    private final Map<String, Impl> textures = new ConcurrentHashMap<>();
    private int sentEpoch = -1;
    /** Where the next frame starts in the list, so that a large texture that changes every frame does not keep the others waiting. */
    private int start;

    private DynamicTextureStore() {
    }

    public DynamicTexture texture(String translator, String key, int width, int height) {
        if (key == null) {
            throw new IllegalArgumentException("A dynamic texture needs a key");
        }
        if (width < 1 || height < 1 || width > DynamicTexture.MAX_SIZE || height > DynamicTexture.MAX_SIZE) {
            throw new IllegalArgumentException("A dynamic texture is 1 to " + DynamicTexture.MAX_SIZE + " pixels each way, not " + width + " x " + height);
        }
        String name = PREFIX + translator + "\u0000" + key;
        Impl texture = textures.computeIfAbsent(name, n -> new Impl(ModelStore.INSTANCE.texture(n), width, height));
        texture.ensure(width, height);
        return texture;
    }

    /** The label of a dynamic texture's name for logs and inspect ("translator key"), or null when the name is not one. */
    public static String label(String name) {
        return name.startsWith(PREFIX) ? name.substring(PREFIX.length()).replace('\u0000', ' ') : null;
    }

    /**
     * Render thread, each frame: the frames for the textures in ids (texture name to the renderer's id, the ones shown models have used), to out in order. epoch:
     * the connection's; a new one defines every texture again.
     */
    public void send(Map<String, Integer> ids, int epoch, Consumer<byte[]> out) {
        if (ids.isEmpty()) {
            return;
        }
        if (epoch != sentEpoch) {
            sentEpoch = epoch;
            for (Impl texture : textures.values()) {
                texture.forget();
            }
        }
        List<Map.Entry<String, Integer>> list = new ArrayList<>(ids.entrySet());
        int budget = DynamicTexture.FRAME_BUDGET_BYTES;
        boolean sentPixels = false;
        int count = list.size();
        start = start >= count ? 0 : start;
        for (int i = 0; i < count; i++) {
            Map.Entry<String, Integer> entry = list.get((start + i) % count);
            Impl texture = textures.get(entry.getKey());
            if (texture == null) {
                continue;
            }
            int used = texture.send(entry.getValue(), out, sentPixels ? budget : Integer.MAX_VALUE);
            if (used > 0) {
                budget -= used;
                sentPixels = true;
            }
        }
        start++;
    }

    private static final class Impl implements DynamicTexture {
        private final int handle;
        private int width;
        private int height;
        private int[] pixels;
        private boolean linear;
        private boolean removed;
        /** Counted up when the renderer has to define the texture anew (size, filtering, made again). */
        private int generation;
        /** The generation the renderer has, -1 none. */
        private int sentGeneration = -1;
        /** Pixels have been written since the texture (re)started: a define is followed by all of them. */
        private boolean written;
        /** The rectangle that changed since the last frame (empty while minX > maxX). */
        private int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;

        Impl(int handle, int width, int height) {
            this.handle = handle;
            this.width = width;
            this.height = height;
            this.pixels = new int[width * height];
        }

        synchronized void ensure(int width, int height) {
            if (removed || width != this.width || height != this.height) {
                removed = false;
                this.width = width;
                this.height = height;
                pixels = new int[width * height];
                written = false;
                clean();
                generation++;
            }
        }

        synchronized void forget() {
            sentGeneration = -1;
        }

        /** Its frames for this frame; how many pixel bytes went out (0 when none, or they did not fit in budget and wait). */
        synchronized int send(int id, Consumer<byte[]> out, int budget) {
            if (removed) {
                if (sentGeneration >= 0) {
                    out.accept(BridgeProtocol.dynamicTextureRemove(id));
                    sentGeneration = -1;
                }
                return 0;
            }
            if (sentGeneration != generation) {
                out.accept(BridgeProtocol.dynamicTextureDefine(id, width, height, linear));
                sentGeneration = generation;
                if (written) {
                    mark(0, 0, width, height);
                }
            }
            if (minX > maxX) {
                return 0;
            }
            int w = maxX - minX + 1, h = maxY - minY + 1;
            int bytes = w * h * 4;
            if (bytes > budget) {
                return 0;
            }
            out.accept(BridgeProtocol.dynamicTexturePixels(id, pixels, width, minX, minY, w, h));
            clean();
            return bytes;
        }

        private void clean() {
            minX = minY = Integer.MAX_VALUE;
            maxX = maxY = -1;
        }

        private void mark(int x, int y, int w, int h) {
            written = true;
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x + w - 1);
            maxY = Math.max(maxY, y + h - 1);
        }

        @Override
        public int id() {
            return handle;
        }

        @Override
        public synchronized int width() {
            return width;
        }

        @Override
        public synchronized int height() {
            return height;
        }

        @Override
        public synchronized DynamicTexture pixel(int x, int y, int argb) {
            if (!removed && x >= 0 && y >= 0 && x < width && y < height) {
                int index = y * width + x;
                if (pixels[index] != argb) {
                    pixels[index] = argb;
                    mark(x, y, 1, 1);
                }
            }
            return this;
        }

        @Override
        public synchronized DynamicTexture fill(int x, int y, int w, int h, int argb) {
            int x0 = Math.max(x, 0), y0 = Math.max(y, 0), x1 = Math.min(x + w, width), y1 = Math.min(y + h, height);
            if (removed || x0 >= x1 || y0 >= y1) {
                return this;
            }
            for (int row = y0; row < y1; row++) {
                java.util.Arrays.fill(pixels, row * width + x0, row * width + x1, argb);
            }
            mark(x0, y0, x1 - x0, y1 - y0);
            return this;
        }

        @Override
        public synchronized DynamicTexture pixels(int x, int y, int w, int h, int[] argb, int offset, int stride) {
            if (w <= 0 || h <= 0) {
                return this;
            }
            if (argb == null || offset < 0 || stride < w || (long) offset + (long) (h - 1) * stride + w > argb.length) {
                throw new IllegalArgumentException("The array is too short for a rectangle of " + w + " x " + h + " (offset " + offset + ", stride " + stride + ")");
            }
            int x0 = Math.max(x, 0), y0 = Math.max(y, 0), x1 = Math.min(x + w, width), y1 = Math.min(y + h, height);
            if (removed || x0 >= x1 || y0 >= y1) {
                return this;
            }
            for (int row = y0; row < y1; row++) {
                System.arraycopy(argb, offset + (row - y) * stride + (x0 - x), pixels, row * width + x0, x1 - x0);
            }
            mark(x0, y0, x1 - x0, y1 - y0);
            return this;
        }

        @Override
        public synchronized DynamicTexture pixels(int[] argb) {
            if (argb == null || argb.length < width * height) {
                throw new IllegalArgumentException("All pixels of a " + width + " x " + height + " texture are " + width * height + " ints");
            }
            if (!removed) {
                System.arraycopy(argb, 0, pixels, 0, width * height);
                mark(0, 0, width, height);
            }
            return this;
        }

        @Override
        public synchronized void read(int[] argb) {
            System.arraycopy(pixels, 0, argb, 0, Math.min(argb.length, pixels.length));
        }

        @Override
        public synchronized DynamicTexture linear(boolean linear) {
            if (this.linear != linear) {
                this.linear = linear;
                generation++;
            }
            return this;
        }

        @Override
        public synchronized void remove() {
            if (!removed) {
                removed = true;
                pixels = new int[0];
                written = false;
                clean();
            }
        }
    }
}
