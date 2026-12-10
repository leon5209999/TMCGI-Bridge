package dev.leon.tmcgiue.api;

/**
 * A texture whose pixels the translator writes while it is shown: screens, monitors, displays, maps, terminals (API v2). Its {@link #id} is a texture for a
 * {@link Mesh}'s quads, like {@link Translator#texture}. A screen that should glow: {@link Model#emissive}(true).
 *
 * <p>Pixels are ARGB ints (sRGB colour, straight alpha), rows from the top, x to the right; uv (0, 0) is the top left pixel. A new texture is transparent black.
 *
 * <p>All methods may be called from any thread. The writes of one frame are merged: the renderer gets the rectangle around everything that changed, with the
 * newest pixels, once per frame. Only what changed is sent, so a small change (a cursor, one line of text) is cheap even on a large texture. All dynamic
 * textures together send at most {@link #FRAME_BUDGET_BYTES} a frame; the rest follow in the next frames (the newest pixels always arrive, nothing is lost).
 * A texture that no shown model uses is not sent at all.
 *
 * <p>What the screen shows and how the player works it (clicks, typing) stay the mod's own logic in Minecraft: the translator only writes what the mod's screen
 * shows into the pixels, and the renderer shows them in the next frame.
 *
 * @since API v2 (declare "v2+": on a TMCGI with API v1 this interface does not exist)
 */
public interface DynamicTexture {
    /** The largest width and height. */
    int MAX_SIZE = 1024;

    /** How many bytes of pixels (4 per pixel) all dynamic textures together send in one frame at most. */
    int FRAME_BUDGET_BYTES = 4 << 20;

    /** The texture id for {@link Mesh#quad}. Stays the same while the translator keeps the key, also after {@link #remove} and making it again. */
    int id();

    int width();

    int height();

    /** One pixel. Outside the texture: ignored. */
    DynamicTexture pixel(int x, int y, int argb);

    /** A rectangle of one colour, clipped to the texture. */
    DynamicTexture fill(int x, int y, int width, int height, int argb);

    /**
     * A rectangle of pixels, clipped to the texture: argb[offset + row * stride + column] is the pixel at (x + column, y + row).
     *
     * @throws IllegalArgumentException if the array is too short for the rectangle
     */
    DynamicTexture pixels(int x, int y, int width, int height, int[] argb, int offset, int stride);

    /**
     * All pixels: width() * height() of them, row by row.
     *
     * @throws IllegalArgumentException if the array is shorter
     */
    DynamicTexture pixels(int[] argb);

    /** Copies the current pixels (as written so far, the ones not sent yet included) into argb, row by row; for a translator that keeps no copy of its own. */
    void read(int[] argb);

    /** Smooth (bilinear) instead of sharp pixels (nearest, the default: pixel art and text stay crisp). */
    DynamicTexture linear(boolean linear);

    /** Lets go of the pixels, here and in the renderer; quads that still use the id show nothing textured. {@link Translator#dynamicTexture} with the key makes it again. */
    void remove();
}
