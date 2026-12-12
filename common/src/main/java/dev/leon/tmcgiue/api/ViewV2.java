package dev.leon.tmcgiue.api;

/**
 * An extra view in the V2 space (API v4): {@link View} with the camera as a transform, attachable to an entity, a model or a bone (a camera on a turret, on a
 * head). The same view as {@link Translator#view} of the same key (see {@link Translator#viewV2}). The camera looks along its forward axis (+X), up is its up
 * axis (Z). Centimetres, Unreal's axes ({@link SpaceV2}).
 *
 * @since API v4 (declare "v4+")
 */
public interface ViewV2 {
    String key();

    /** The camera: in the world when not attached, relative to the attach point while attached. Scale is ignored. */
    ViewV2 camera(TransformV2 camera);

    /** The camera at a location (centimetres) with a rotation. */
    ViewV2 camera(double x, double y, double z, RotatorV2 rotation);

    /**
     * Follows an entity (Minecraft's entity id): its interpolated position and its body's facing (a living entity's body yaw, otherwise its yaw), scale 1.
     * relative: this object's transform relative to that (null for {@link TransformV2#IDENTITY}), taken by the rules (null for
     * {@link AttachmentRulesV2#KEEP_RELATIVE}). While the entity is not loaded this object is not shown. Replaces any attachment.
     */
    ViewV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows this translator's model: its whole transform (location, rotation and scale), combined with relative by the rules. While the model is hidden or
     * removed this object is not shown. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the model is not one of this translator's
     */
    ViewV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows a bone or socket of this translator's rig instance (a name: a socket of the rig first, else a bone): that bone's final transform this frame (a
     * socket's own transform on top), combined with relative by the rules. Not the instance's transform: the bone's. While the instance is not shown this object
     * is not either. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or its rig has no socket or bone of this name
     */
    ViewV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative);

    /** Ends the attachment; the object stays where it is in the world (its world transform this frame becomes its transform). */
    ViewV2 detach();

    /** As {@link View#feature}. */
    ViewV2 feature(String name, boolean on);

    /** As {@link View#filter}: a view filter lists models and rig instances by their old handles (the same objects, {@link Translator#model} of the key). */
    ViewV2 filter(ViewFilter filter);

    /** As {@link View#fov}. */
    ViewV2 fov(float degrees);

    /** As {@link View#size}. */
    ViewV2 size(int width, int height);

    /** As {@link View#rate}. */
    ViewV2 rate(float perSecond);

    /** As {@link View#paused}. */
    ViewV2 paused(boolean paused);

    /** As {@link View#textureId}. */
    String textureId();

    long pictures();

    /** Removes the view (both handles). */
    void remove();
}
