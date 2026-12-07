package dev.leon.tmcgiue.api;

/**
 * A buffer of the renderer's main picture, as a texture Minecraft knows (API v2): its depth, or a mask of chosen entities and models, for thermal vision, night
 * vision, scanners, outlines and the like. No other camera renders anything: the buffer is read from the main picture's own depth and custom depth (stencil)
 * while it is drawn, shrunk to the buffer's size, and copied back like a view's picture ({@link View}). Pixel (0, 0) is the top left of the screen; the buffer
 * covers the whole picture, so give it the window's aspect for square pixels. It arrives a frame or two after the picture it was read from.
 *
 * <p>Draw it with Minecraft's own rendering (a HUD layer, a screen): TMCGI captures Minecraft's interface and lays it over the picture, so what the mod draws with
 * it shows in the renderer.
 *
 * <p>Cost: a pass over the picture at the buffer's size and the copy back; a mask also has the marked objects drawn once more into the custom depth. Keep it
 * small (a quarter of the window is plenty for an overlay), and pause or remove it when it is not used.
 *
 * <p>All methods may be called from any thread; the methods return this buffer, to chain them.
 *
 * @since API v2 (declare "v2+": on a TMCGI with API v1 this interface does not exist)
 */
public interface ScreenBuffer {
    enum Kind {
        /**
         * The depth of each pixel: its distance from the camera along the view direction, in blocks, divided by {@link #far} and stored in 24 bits: red the high
         * byte, green the middle, blue the low (depth = (r * 65536 + g * 256 + b) / 16777215 * far). The sky and anything at or beyond far is 1. Alpha 255.
         */
        DEPTH,
        /** The depth in 8 bits as grey: white at the camera, black at {@link #far} and beyond (the sky). For a quick look; DEPTH for measuring. */
        DEPTH_GRAY,
        /**
         * The marked entities and models ({@link #mark}): each pixel of one is grey at its value (1 to 255), everything else black. Where marked objects overlap,
         * the nearest one's value counts. Behind blocks and other objects only with {@link #throughWalls}. Translucent parts are not in it.
         */
        MASK
    }

    String key();

    Kind kind();

    /** Size in pixels, 16 to 2048 each. Default 256 x 144. */
    ScreenBuffer size(int width, int height);

    /** Updates per second, 0.1 to 60. Default 30. */
    ScreenBuffer rate(float perSecond);

    /** Paused: no updates (the last buffer stays). */
    ScreenBuffer paused(boolean paused);

    /** DEPTH and DEPTH_GRAY: the distance in blocks that maps to 1 (black in DEPTH_GRAY). 1 to 100000, default 256. */
    ScreenBuffer far(float blocks);

    /** MASK: the marked objects show where blocks and other objects are in front of them too. Default false (only where they are seen). */
    ScreenBuffer throughWalls(boolean through);

    /** MASK: marks one of Minecraft's entities (its id) with a value 1 to 255 (the grey it has in the mask); 0 unmarks it. Kept until changed or {@link #clearMarks}. */
    ScreenBuffer mark(int entityId, int value);

    /**
     * MASK: marks one of this translator's models; 0 unmarks it.
     *
     * @throws IllegalArgumentException if the model is not one of this translator's
     */
    ScreenBuffer mark(Model model, int value);

    /**
     * MASK: marks one of this translator's rig instances; 0 unmarks it.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's
     */
    ScreenBuffer mark(RigInstance instance, int value);

    /** MASK: unmarks everything. */
    ScreenBuffer clearMarks();

    /** The buffer as a texture Minecraft knows ("tmcgi:view/7"): black until the first buffer arrives, and keeps the last one while paused. */
    String textureId();

    /** How many buffers have arrived so far. */
    long pictures();

    void remove();
}
