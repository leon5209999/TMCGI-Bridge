package dev.leon.tmcgiue.api;

/**
 * A light a translator adds to TMCGI's world. It shines, in every frame, until it is hidden or removed (nothing has to be sent per frame). All methods may be called
 * from any thread; changes show from the next frame. The methods return this light, to chain them.
 *
 * <p>Brightness is in TMCGI's own unit: 1 is as bright as a block of light level 15 (a glowstone), and the player's Block Light Intensity setting scales it like the
 * blocks' lights. Colours are sRGB (0xRRGGBB, alpha ignored).
 *
 * <p>Cost: each light is a light of the renderer; a light with shadows costs much more than one without.
 * There is no limit per translator since API v4 (before, the {@link #MAX_PER_TRANSLATOR} nearest ones were shown), but the player's Light Count Limit counts
 * translators' lights and block lights together: while it is on, the nearest lights of all get the places (default 256), the nearest of those that want
 * shadows cast them (default 64, within 48 blocks), and the others are dark or without shadows until they come nearer. A light cannot tell whether it has a place.
 */
public interface Light {
    /**
     * How many lights of a translator were shown before API v4.
     *
     * @deprecated since API v4 it no longer counts: only the player's light limit does. Kept for translators that use it.
     */
    @Deprecated
    int MAX_PER_TRANSLATOR = 64;

    enum Kind {
        /** Shines in all directions from its place. */
        POINT,
        /** Shines in a cone along its direction ({@link #cone}). */
        SPOT,
        /** A shining rectangle facing its direction ({@link #size}), like a screen or a window. */
        AREA
    }

    String key();

    Light kind(Kind kind);

    /** The world position (blocks). With {@link #attachToEntity}, the offset from the entity's position instead. */
    Light at(double x, double y, double z);

    /**
     * Follows an entity (Minecraft's entity id) every frame, at its interpolated position plus the offset given with {@link #at}; -1 (the default) for none. While
     * the entity is not loaded the light is off. Replaces any model attachment.
     */
    Light attachToEntity(int entityId);

    /**
     * Follows this translator's model at its world position plus (dx, dy, dz) in blocks. Replaces an entity or model attachment.
     * While attached, {@link #at} only updates the position to use after detaching. Pass null to detach and use that position in world coordinates.
     * A hidden model hides its lights until shown again. Removing the model leaves its lights off until explicitly rebound or detached,
     * even when a new model uses the same key.
     *
     * <p>While any light is attached (even a hidden light), the model is a lamp housing. Its opaque parts default to casting no shadows
     * from any light, including the sun. An explicit {@code model.castShadow(true)} overrides this and logs one warning per model.
     * Detaching or removing the last light restores the model's ordinary shadow setting.
     *
     * @throws IllegalArgumentException if the non-null model is not one of this translator's models
     */
    Light attachToModel(Model model, double dx, double dy, double dz);

    /**
     * Follows a socket or bone of this translator's rig instance (a name: a socket of the rig first, else a bone), plus (dx, dy, dz) in rig space, moved with the
     * bone's pose. Replaces an entity or model attachment; null detaches (see {@link #attachToModel}). While the instance is not shown (hidden, removed, its entity
     * not loaded) the light is off.
     *
     * <p>The bone the light is on casts no shadow by default (as a lamp housing, see {@link #attachToModel}); {@link RigInstance#castShadow} overrides it.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or the rig has no socket or bone of this name
     */
    Light attachToRig(RigInstance instance, String socketOrBone, double dx, double dy, double dz);

    /** Where a spot or area light points (any length, not zero). Default down. */
    Light direction(double dx, double dy, double dz);

    Light color(int rgb);

    /** 1 is a level 15 block light (see the class comment). Default 1. */
    Light brightness(float brightness);

    /** How far it reaches (blocks). Default 15, as a level 15 block light. */
    Light radius(float blocks);

    /** A spot light's inner (full brightness) and outer (no light) cone angles, in degrees from its direction. Default 20 and 35. */
    Light cone(float innerDegrees, float outerDegrees);

    /** An area light's size (blocks), or the radius of the round source of a point or spot light (softer shadows). Default 0. */
    Light size(float width, float height);

    /** Casts shadows (default false: cheaper, but it shines through walls within its radius). */
    Light shadows(boolean shadows);

    /** Flickers like a flame: 0 (default) steady, 1 strongly. The renderer animates it. */
    Light flicker(float amount);

    Light visible(boolean visible);

    /** Removes the light. The key can be used again afterwards. */
    void remove();
}
