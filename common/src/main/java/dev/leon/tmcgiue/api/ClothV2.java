package dev.leon.tmcgiue.api;

/**
 * A cloth in the V2 space (API v4): {@link Cloth} with a whole transform, attachable to an entity, a model or a bone. The same cloth as {@link Translator#cloth}
 * of the same key (see {@link Translator#clothV2}). Centimetres, Unreal's axes ({@link SpaceV2}).
 *
 * <p>The cloth's own space (its mesh and colliders): X forward, Y right, Z up, placed by its transform. Free, that is the world's; attached, it follows the attach
 * point's whole transform (an entity: its position and body facing, its forward the way the body faces).
 *
 * @since API v4 (declare "v4+")
 */
public interface ClothV2 {
    String key();

    /** The shape (copied). Without one the cloth is not shown. */
    ClothV2 mesh(ClothMeshV2 mesh);

    ClothV2 texture(int texture);

    ClothV2 material(Material material);

    ClothV2 color(int argb);

    /** With {@link Material#GLASS}: the refraction's slab thickness in centimetres. */
    ClothV2 glassThickness(float centimetres);

    ClothV2 fabric(Cloth.Fabric fabric);

    /** kg per square metre (0.01 to 10), as Unreal's Chaos cloth; silk about 0.1, cotton 0.2, denim 0.4. The same number as {@link Cloth#density} (1 block = 1 m). */
    ClothV2 density(float kgPerSquareMetre);

    ClothV2 stiffness(float stretch, float bend);

    ClothV2 damping(float damping);

    ClothV2 drag(float drag);

    ClothV2 gravity(float scale);

    /** Wind in the <b>world's</b> axes, centimetres a second, on top of the weather's. Not turned with the cloth. */
    ClothV2 wind(float x, float y, float z);

    ClothV2 weatherWind(float scale);

    /**
     * Its transform: in the world when not attached; relative to the attach point while attached (as an Unreal component's relative transform). Location in
     * centimetres. Default {@link TransformV2#IDENTITY}.
     */
    ClothV2 transform(TransformV2 transform);

    /** The location of its transform (centimetres), keeping rotation and scale. */
    ClothV2 at(double x, double y, double z);

    /** The rotation of its transform, keeping location and scale. */
    ClothV2 rotation(RotatorV2 rotation);

    /**
     * Follows an entity (Minecraft's entity id): its interpolated position and its body's facing (a living entity's body yaw, otherwise its yaw), scale 1.
     * relative: this object's transform relative to that (null for {@link TransformV2#IDENTITY}), taken by the rules (null for
     * {@link AttachmentRulesV2#KEEP_RELATIVE}). While the entity is not loaded this object is not shown. Replaces any attachment.
     */
    ClothV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows this translator's model: its whole transform (location, rotation and scale), combined with relative by the rules. While the model is hidden or
     * removed this object is not shown. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the model is not one of this translator's
     */
    ClothV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative);

    /**
     * Follows a bone or socket of this translator's rig instance (a name: a socket of the rig first, else a bone): that bone's final transform this frame (a
     * socket's own transform on top), combined with relative by the rules. Not the instance's transform: the bone's. While the instance is not shown this object
     * is not either. Replaces any attachment.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or its rig has no socket or bone of this name
     */
    ClothV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative);

    /** Ends the attachment; the object stays where it is in the world (its world transform this frame becomes its transform). */
    ClothV2 detach();

    /** Adds a sphere collider (cloth space, centimetres). */
    ClothV2 sphere(float x, float y, float z, float radius);

    /** Adds a capsule collider between two points (cloth space, centimetres). */
    ClothV2 capsule(float x1, float y1, float z1, float x2, float y2, float z2, float radius);

    ClothV2 clearColliders();

    ClothV2 visible(boolean visible);

    ClothV2 castShadow(boolean castShadow);

    ClothV2 reset();

    /** Removes the cloth (both handles). */
    void remove();
}
