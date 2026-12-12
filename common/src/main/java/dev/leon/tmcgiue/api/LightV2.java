package dev.leon.tmcgiue.api;

/**
 * A light in the V2 space (API v4): {@link Light} with a whole transform. It is the same light as {@link Translator#light} of the same key (one light, two
 * handles; what was set last counts, see {@link Translator#lightV2}). Lengths in centimetres, Unreal's axes ({@link SpaceV2}).
 *
 * <p>Orientation: a spot light shines along its forward axis (+X of its rotation); an area light is a rectangle facing forward, its width along its right axis
 * (Y) and its height along its up axis (Z). Attached, it turns with what it is attached to. Default rotation: pitch -90 (pointing down).
 *
 * <p>No limit per translator, but the player's Light Count Limit counts these lights together with the block lights, the nearest first (see {@link Light}).
 *
 * @since API v4 (declare "v4+")
 */
public interface LightV2 {
    String key();

    LightV2 kind(Light.Kind kind);

    /**
     * Its transform: in the world when not attached; relative to the attach point while attached (as an Unreal component's relative transform). Location in
     * centimetres. Default {@link TransformV2#IDENTITY}.
     */
    LightV2 transform(TransformV2 transform);

    /** The location of its transform (centimetres), keeping rotation and scale. */
    LightV2 at(double x, double y, double z);

    /** The rotation of its transform, keeping location and scale. */
    LightV2 rotation(RotatorV2 rotation);

    /**
     * Follows an entity (Minecraft's entity id): its interpolated position and its body's facing (a living entity's body yaw, otherwise its yaw), scale 1.
     * relative: this object's transform relative to that (null for {@link TransformV2#IDENTITY}), taken by the rules (null for
     * {@link AttachmentRulesV2#KEEP_RELATIVE}). While the entity is not loaded this object is not shown. Replaces any attachment.
     */
    LightV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows this translator's model: its whole transform (location, rotation and scale), combined with relative by the rules. While the model is hidden or
     * removed this object is not shown. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the model is not one of this translator's
     */
    LightV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows a bone or socket of this translator's rig instance (a name: a socket of the rig first, else a bone): that bone's final transform this frame (a
     * socket's own transform on top), combined with relative by the rules. Not the instance's transform: the bone's. While the instance is not shown this object
     * is not either. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or its rig has no socket or bone of this name
     */
    LightV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative);

    /** Ends the attachment; the object stays where it is in the world (its world transform this frame becomes its transform). */
    LightV2 detach();

    LightV2 color(int rgb);

    /** 1 is a level 15 block light (see {@link Light}). Default 1. */
    LightV2 brightness(float brightness);

    /** How far it reaches (centimetres). Default 1500. */
    LightV2 radius(float centimetres);

    /** A spot light's inner and outer cone angles, in degrees from its forward axis. Default 20 and 35. */
    LightV2 cone(float innerDegrees, float outerDegrees);

    /** An area light's width (along Y) and height (along Z), or the radius of the round source of a point or spot light, in centimetres. Default 0. */
    LightV2 size(float width, float height);

    /** Casts shadows (default false). */
    LightV2 shadows(boolean shadows);

    /** Flickers like a flame: 0 (default) steady, 1 strongly. */
    LightV2 flicker(float amount);

    LightV2 visible(boolean visible);

    /** Removes the light (both handles). The key can be used again afterwards. */
    void remove();
}
