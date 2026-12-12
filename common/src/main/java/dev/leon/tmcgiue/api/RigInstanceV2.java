package dev.leon.tmcgiue.api;

/**
 * A rig instance in the V2 space (API v4): {@link RigInstance} with transforms instead of matrices, attachable to an entity, a model or a bone. The same instance
 * as {@link Translator#rigInstance} of the same key (see {@link Translator#rigInstanceV2}). Centimetres, Unreal's axes ({@link SpaceV2}).
 *
 * <p>Poses work as in {@link RigInstance}: written, then shown at once by {@link #commit}.
 *
 * @since API v4 (declare "v4+")
 */
public interface RigInstanceV2 {
    String key();

    RigV2 rig();

    /**
     * Its transform: in the world when not attached; relative to the attach point while attached (as an Unreal component's relative transform). Location in
     * centimetres. Default {@link TransformV2#IDENTITY}.
     */
    RigInstanceV2 transform(TransformV2 transform);

    /** The location of its transform (centimetres), keeping rotation and scale. */
    RigInstanceV2 at(double x, double y, double z);

    /** The rotation of its transform, keeping location and scale. */
    RigInstanceV2 rotation(RotatorV2 rotation);

    /**
     * Follows an entity (Minecraft's entity id): its interpolated position and its body's facing (a living entity's body yaw, otherwise its yaw), scale 1.
     * relative: this object's transform relative to that (null for {@link TransformV2#IDENTITY}), taken by the rules (null for
     * {@link AttachmentRulesV2#KEEP_RELATIVE}). While the entity is not loaded this object is not shown. Replaces any attachment.
     * In first person this instance, and whatever follows it, casts only its shadow when the entity is the player's own (as the player's body does).
     */
    RigInstanceV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows this translator's model: its whole transform (location, rotation and scale), combined with relative by the rules. While the model is hidden or
     * removed this object is not shown. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the model is not one of this translator's
     */
    RigInstanceV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows a bone or socket of this translator's rig instance (a name: a socket of the rig first, else a bone): that bone's final transform this frame (a
     * socket's own transform on top), combined with relative by the rules. Not the instance's transform: the bone's. While the instance is not shown this object
     * is not either. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or its rig has no socket or bone of this name
     */
    RigInstanceV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative);

    /** Ends the attachment; the object stays where it is in the world (its world transform this frame becomes its transform). */
    RigInstanceV2 detach();

    /** As {@link RigInstance#texture}. */
    RigInstanceV2 texture(int layer, int texture);

    RigInstanceV2 color(int argb);

    /** As {@link RigInstance#overlay}. */
    RigInstanceV2 overlay(float whiteFlash, boolean hurt);

    /** As {@link RigInstance#castShadow}. */
    RigInstanceV2 castShadow(boolean castShadow);

    RigInstanceV2 visible(boolean visible);

    /**
     * A bone's local pose relative to its parent's final transform: moved by the transform's location (centimetres), turned and scaled about the bone's pivot
     * ({@link RigV2#pivot}). Shown after {@link #commit}.
     */
    RigInstanceV2 pose(int bone, TransformV2 pose);

    /** A bone's final transform given whole, relative to the instance (its parent's is not applied), as {@link RigInstance#poseModel}. Shown after {@link #commit}. */
    RigInstanceV2 poseModel(int bone, TransformV2 pose);

    /** As {@link RigInstance#hidden}. */
    RigInstanceV2 hidden(int bone, boolean hidden);

    /** As {@link RigInstance#childrenHidden}. */
    RigInstanceV2 childrenHidden(int bone, boolean hidden);

    /** Shows the pose written since the last commit, all at once. */
    RigInstanceV2 commit();

    /** Removes the instance (both handles). */
    void remove();
}
