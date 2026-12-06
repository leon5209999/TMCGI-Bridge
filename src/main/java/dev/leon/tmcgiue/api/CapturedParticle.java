package dev.leon.tmcgiue.api;

/** One particle TMCGI captured, handed to the translators' {@link ParticleHook}s before it is sent. Reused for the next one: do not keep it. */
public interface CapturedParticle {
    /** The particle type id ("minecraft:flame"), or null when not known. */
    String typeId();

    /** Its centre (world, blocks). */
    double x();

    double y();

    double z();

    /** Half its size (blocks). */
    float size();

    void size(float halfSize);

    /** ARGB. */
    int color();

    void color(int argb);

    /** Its brightness as Minecraft lit it (0 to 15). */
    int light();

    /** Shines by itself (full brightness, the renderer's emission), whatever light is around. */
    void emissive(boolean emissive);

    /** Leaves this particle out (this frame). */
    void hide();
}
