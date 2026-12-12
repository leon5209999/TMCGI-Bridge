package dev.leon.tmcgiue.api;

/**
 * A model in the V2 space (API v4): {@link Model} with a {@link TransformV2} instead of a matrix, and attachable to an entity, a model or a bone. The same model as
 * {@link Translator#model} of the same key (see {@link Translator#modelV2}). Lengths in centimetres, Unreal's axes ({@link SpaceV2}).
 *
 * @since API v4 (declare "v4+")
 */
public interface ModelV2 {
    String key();

    /** Replaces the geometry. */
    ModelV2 mesh(MeshV2 mesh);

    /**
     * Its transform: in the world when not attached; relative to the attach point while attached (as an Unreal component's relative transform). Location in
     * centimetres. Default {@link TransformV2#IDENTITY}.
     */
    ModelV2 transform(TransformV2 transform);

    /** The location of its transform (centimetres), keeping rotation and scale. */
    ModelV2 at(double x, double y, double z);

    /** The rotation of its transform, keeping location and scale. */
    ModelV2 rotation(RotatorV2 rotation);

    /**
     * Follows an entity (Minecraft's entity id): its interpolated position and its body's facing (a living entity's body yaw, otherwise its yaw), scale 1.
     * relative: this object's transform relative to that (null for {@link TransformV2#IDENTITY}), taken by the rules (null for
     * {@link AttachmentRulesV2#KEEP_RELATIVE}). While the entity is not loaded this object is not shown. Replaces any attachment.
     * In first person this model, and whatever follows it, casts only its shadow when the entity is the player's own (as the player's body does).
     */
    ModelV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows this translator's model: its whole transform (location, rotation and scale), combined with relative by the rules. While the model is hidden or
     * removed this object is not shown. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the model is not one of this translator's
     */
    ModelV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows a bone or socket of this translator's rig instance (a name: a socket of the rig first, else a bone): that bone's final transform this frame (a
     * socket's own transform on top), combined with relative by the rules. Not the instance's transform: the bone's. While the instance is not shown this object
     * is not either. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or its rig has no socket or bone of this name
     */
    ModelV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative);

    /** Ends the attachment; the object stays where it is in the world (its world transform this frame becomes its transform). */
    ModelV2 detach();

    ModelV2 material(Material material);

    /** As {@link Model#color}. */
    ModelV2 color(int argb);

    /** As {@link Model#lighting}. */
    ModelV2 lighting(float lighting);

    /** With {@link Material#GLASS}: the refraction's slab thickness in centimetres (100 for a whole glass block; default 12.5), 0 to 1590. */
    ModelV2 glassThickness(float centimetres);

    ModelV2 emissive(boolean emissive);

    ModelV2 visible(boolean visible);

    /** As {@link Model#castShadow}. */
    ModelV2 castShadow(boolean castShadow);

    /** As {@link Model#lineWidth} (pixels of the screen). */
    ModelV2 lineWidth(float pixels);

    /** As {@link Model#throughBlocks}. */
    ModelV2 throughBlocks(boolean through);

    /** Not shown while the camera is farther than this from its location (centimetres; 0, the default, for any distance). */
    ModelV2 maxDistance(double centimetres);

    /** Removes the model (both handles). The key can be used again afterwards. */
    void remove();
}
