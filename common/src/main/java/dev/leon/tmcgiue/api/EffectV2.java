package dev.leon.tmcgiue.api;

/**
 * A particle effect in the V2 space (API v4): {@link Effect} with a whole transform for its emitters. The same effect as {@link Translator#effect} of the same key
 * (see {@link Translator#effectV2}). Centimetres, seconds, Unreal's axes ({@link SpaceV2}).
 *
 * <p>The emitters are in the effect's own space: their shapes, attractors, vortex axes and velocity cones are given relative to the effect's transform and turn,
 * move and scale with it (an attached effect follows the whole transform of what it is attached to, as a Niagara component). The exception is
 * {@link EmitterV2#acceleration}: a force such as gravity, in the world's axes. Particles of a {@link EmitterV2#worldSpace} emitter stay where they were born.
 *
 * @since API v4 (declare "v4+")
 */
public interface EffectV2 {
    String key();

    /**
     * Its transform: in the world when not attached; relative to the attach point while attached (as an Unreal component's relative transform). Location in
     * centimetres. Default {@link TransformV2#IDENTITY}.
     */
    EffectV2 transform(TransformV2 transform);

    /** The location of its transform (centimetres), keeping rotation and scale. */
    EffectV2 at(double x, double y, double z);

    /** The rotation of its transform, keeping location and scale. */
    EffectV2 rotation(RotatorV2 rotation);

    /**
     * Follows an entity (Minecraft's entity id): its interpolated position and its body's facing (a living entity's body yaw, otherwise its yaw), scale 1.
     * relative: this object's transform relative to that (null for {@link TransformV2#IDENTITY}), taken by the rules (null for
     * {@link AttachmentRulesV2#KEEP_RELATIVE}). While the entity is not loaded this object is not shown. Replaces any attachment.
     */
    EffectV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows this translator's model: its whole transform (location, rotation and scale), combined with relative by the rules. While the model is hidden or
     * removed this object is not shown. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the model is not one of this translator's
     */
    EffectV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows a bone or socket of this translator's rig instance (a name: a socket of the rig first, else a bone): that bone's final transform this frame (a
     * socket's own transform on top), combined with relative by the rules. Not the instance's transform: the bone's. While the instance is not shown this object
     * is not either. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or its rig has no socket or bone of this name
     */
    EffectV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative);

    /** Ends the attachment; the object stays where it is in the world (its world transform this frame becomes its transform). */
    EffectV2 detach();

    /** As {@link Effect#emitter}. */
    EmitterV2 emitter(String name);

    EffectV2 removeEmitter(String name);

    EffectV2 active(boolean active);

    EffectV2 trigger();

    /** The culling box: this many centimetres each way from the effect's location, 100 to 51200, default 2000. */
    EffectV2 reach(float centimetres);

    /** Removes the effect (both handles). */
    void remove();

    /** A light at the effect's location: colour 0 to 1, brightness as {@link Light#brightness}, radius in centimetres. */
    EffectV2 light(float r, float g, float b, float brightness, float radius);

    EffectV2 lightFlash(float seconds);

    EffectV2 lightFlicker(float amount);

    EffectV2 lightShadows(boolean shadows);

    EffectV2 removeLight();

    /**
     * One emitter, as {@link Effect.Emitter}, in the effect's space: centimetres, centimetres a second; colours, times and angles as there. The same emitter as the
     * old handle's of the same name.
     */
    interface EmitterV2 {
        int MAX_MODULES = Effect.Emitter.MAX_MODULES;

        String name();

        EmitterV2 rate(float perSecond);

        EmitterV2 burst(int count);

        EmitterV2 lifetime(float min, float max);

        /** Places the particle in a sphere (centimetres) about the effect's location. */
        EmitterV2 sphere(float radius, boolean surfaceOnly);

        /** Places the particle in a box of these half sizes (centimetres, the effect's axes). */
        EmitterV2 box(float halfX, float halfY, float halfZ);

        /** Adds a velocity in a cone around an axis of the effect's space, speed in centimetres a second. */
        EmitterV2 velocityCone(float axisX, float axisY, float axisZ, float halfAngleDegrees, float minSpeed, float maxSpeed);

        /** Adds a velocity outward from the effect's location, centimetres a second. */
        EmitterV2 velocityOutward(float minSpeed, float maxSpeed);

        /** The particle's size (centimetres) and aspect (height / width). */
        EmitterV2 size(float min, float max, float aspect);

        EmitterV2 color(float r, float g, float b, float a);

        EmitterV2 color(float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2);

        EmitterV2 rotation(float minDegrees, float maxDegrees);

        EmitterV2 subUvFrame(int min, int max);

        /** Adds an acceleration in the <b>world's</b> axes (centimetres a second a second): gravity is about (0, 0, -2000). Not turned with the effect. */
        EmitterV2 acceleration(float x, float y, float z);

        EmitterV2 drag(float perSecond);

        EmitterV2 colorOverLife(float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2);

        /** The size goes from birth to death (centimetres). */
        EmitterV2 sizeOverLife(float atBirth, float atDeath, float aspect);

        EmitterV2 spin(float degreesPerSecond);

        /** Swirls the particles around an axis of the effect's space through its location, as {@link Effect.Emitter#vortex}. */
        EmitterV2 vortex(float axisX, float axisY, float axisZ, float strength);

        /** Pulls toward a point of the effect's space (centimetres) within a radius (centimetres), strength in centimetres a second a second. */
        EmitterV2 attractor(float x, float y, float z, float strength, float radius);

        EmitterV2 colorCurve(float[] times, float[] rgba);

        /** The size (centimetres) over the particle's life. */
        EmitterV2 sizeCurve(float[] times, float[] sizes, float aspect);

        EmitterV2 subUvPlay(float framesPerSecond, boolean loop);

        EmitterV2 subUvOverLife();

        EmitterV2 collide(float bounce, float friction, boolean killOnHit);

        EmitterV2 sprite(int texture);

        EmitterV2 ribbon(int texture);

        EmitterV2 subUv(int columns, int rows);

        EmitterV2 worldSpace(boolean worldSpace);

        EmitterV2 blend(Effect.Blend blend);

        /** Soft edges, centimetres. */
        EmitterV2 softEdge(float centimetres);

        EmitterV2 clear();
    }
}
