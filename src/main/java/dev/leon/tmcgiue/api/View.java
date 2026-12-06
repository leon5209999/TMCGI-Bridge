package dev.leon.tmcgiue.api;

/**
 * An extra view: the renderer draws TMCGI's world from another camera into a picture that Minecraft gets back as a texture (a security camera, a mirror, a map, a
 * portal), see {@link Translator#view}. All methods may be called from any thread; the methods return this view, to chain them.
 *
 * <p>Cost: each update is about one more rendering of the main picture at its resolution (Lumen included), plus a copy back to Minecraft that arrives about a
 * frame later. Keep it small (256 to 512 pixels), update it about 10 times a second, pause it while it cannot be seen, remove it when done, and switch off what it
 * does not need ({@link #feature}): Lumen reflections, volumetric fog and clouds are most of the cost.
 */
public interface View {
    String key();

    /** The camera: position (blocks), yaw and pitch in degrees as Minecraft's (yaw 0 looks south, pitch 90 looks down), roll in degrees. */
    View camera(double x, double y, double z, float yaw, float pitch, float roll);

    /** Vertical field of view in degrees. Default 70. */
    View fov(float degrees);

    /** Picture size in pixels, 16 to 2048 each. Default 256 x 256. */
    View size(int width, int height);

    /** Updates per second, 0.1 to 60. Default 10. */
    View rate(float perSecond);

    /** Paused: no updates (the last picture stays). */
    View paused(boolean paused);

    /**
     * Switches a feature of the view's rendering on or off. Names as the renderer's show flags: "LumenGlobalIllumination", "LumenReflections", "Atmosphere",
     * "Cloud", "Fog", "VolumetricFog", "Particles", "Translucency", "DynamicShadows", "PostProcessing" (any of Unreal's show flags by name). An unknown name is logged and
     * ignored.
     */
    View feature(String name, boolean on);

    /**
     * What the view draws (see {@link ViewFilter}): everything but some layers and objects, or only some. null draws everything (the default). The models and rig
     * instances listed must be this translator's; one removed later simply matches nothing.
     *
     * @throws IllegalArgumentException if a model or rig instance is not one of this translator's
     */
    View filter(ViewFilter filter);

    /**
     * The picture as a texture Minecraft knows: its id ("tmcgi:view/3"), to draw with Minecraft's own rendering. It is black until the first picture arrives, and
     * keeps the last one while paused.
     */
    String textureId();

    /** How many pictures have arrived so far. */
    long pictures();

    void remove();
}
