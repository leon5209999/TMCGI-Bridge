package dev.leon.tmcgiue.api;

/**
 * A screen buffer in the V2 space (API v4): {@link ScreenBuffer} with {@link #far} in centimetres. The same buffer as {@link Translator#screenBuffer} of the same
 * key (see {@link Translator#screenBufferV2}).
 *
 * @since API v4 (declare "v4+")
 */
public interface ScreenBufferV2 {
    String key();

    ScreenBuffer.Kind kind();

    ScreenBufferV2 size(int width, int height);

    ScreenBufferV2 rate(float perSecond);

    ScreenBufferV2 paused(boolean paused);

    /**
     * DEPTH and DEPTH_GRAY: the distance in centimetres that maps to 1, 100 to 10000000, default 25600. With DEPTH the depth is (r * 65536 + g * 256 + b) /
     * 16777215 * far centimetres.
     */
    ScreenBufferV2 far(float centimetres);

    ScreenBufferV2 throughWalls(boolean through);

    /** As {@link ScreenBuffer#mark(int, int)}. */
    ScreenBufferV2 mark(int entityId, int value);

    /** As {@link ScreenBuffer#mark(Model, int)}: the model by its old handle (the same object as {@link Translator#modelV2} of the key). */
    ScreenBufferV2 mark(Model model, int value);

    /** As {@link ScreenBuffer#mark(RigInstance, int)}. */
    ScreenBufferV2 mark(RigInstance instance, int value);

    ScreenBufferV2 clearMarks();

    String textureId();

    long pictures();

    void remove();
}
