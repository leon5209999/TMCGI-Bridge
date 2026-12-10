package dev.leon.tmcgiue.api;

/**
 * Something a translator shows in TMCGI's world: a mesh at a place, with a material. It stays shown, in every frame, until it is hidden or removed (nothing has to
 * be sent per frame). All methods may be called from any thread; changes show from the next frame. The methods return this model, to chain them.
 *
 * <p>Cost: the renderer makes one component per texture of the mesh. Prefer few textures per model and few models: merge what is near (a 16 block section, as
 * Minecraft's chunks), and hide what is far. A changed mesh is sent whole again.
 */
public interface Model {
    String key();

    /** Replaces the geometry. */
    Model mesh(Mesh mesh);

    /** The world position (blocks) of the mesh's origin. */
    Model at(double x, double y, double z);

    Model material(Material material);

    /** ARGB: multiplies the texture; with {@link Material#GUIDE} the alpha is its opacity (255 opaque, 0 invisible). Default opaque white. */
    Model color(int argb);

    /** With {@link Material#GUIDE}: how much the scene's light counts, 0 (not lit, fixed shade per face direction; the default) to 1 (lit by the scene). */
    Model lighting(float lighting);

    /**
     * With {@link Material#GLASS}: the thickness (blocks) of the slab the refraction shifts what is behind as through: 1 for a whole glass block, 2/16 (the default)
     * for a pane, 0 for none. Clamped to 0 .. 15.9.
     *
     * @since API v3
     */
    Model glassThickness(float blocks);

    /** Shines by itself (no light around it is needed to see it). */
    Model emissive(boolean emissive);

    Model visible(boolean visible);

    /**
     * Sets whether opaque parts cast shadows. The default is true except while a light is attached via {@link Light#attachToModel}.
     * An explicit setting takes precedence even on a lamp housing. Setting true on a housing can trap light inside it and logs once per model.
     * This affects shadows from all lights, including the sun. GUIDE and lines never cast shadows.
     */
    Model castShadow(boolean castShadow);

    /** The width of the mesh's lines in pixels of the screen, 0.25 to 63.75 (default 2): the same at any distance. */
    Model lineWidth(float pixels);

    /** The mesh's lines are seen through blocks and everything else (not hidden by what is in front). Default false. */
    Model throughBlocks(boolean through);

    /**
     * Turns, scales and shifts the mesh about its origin: a column major float[16] (blocks; the last row 0 0 0 1), applied to the mesh before it is placed at
     * {@link #at} (or on the rig bone, after {@link #attachToRig}'s matrix). null: none (the default). Cheap: only the placement of the model's components changes,
     * the mesh is not sent again, so it can change every frame (a turning wheel, a swinging door). Lights attached to the model ({@link Light#attachToModel}) take
     * their offset through it. Its culling ({@link #maxDistance}) still uses the origin.
     *
     * @throws IllegalArgumentException if the array is shorter than 16 or holds a value that is not finite
     */
    Model transform(float[] matrix);

    /**
     * A culling hint: the model is not shown while the camera is farther than this from its origin (blocks; 0, the default, for any distance). Cheap: nothing
     * is sent for a model out of range.
     */
    Model maxDistance(double blocks);

    /**
     * Follows a socket or bone of this translator's rig instance (a name: a socket of the rig first, else a bone): the model's origin is at that point, turned and
     * scaled with the bone, then placed by matrix (column major float[16] in the bone's space, blocks; null for the identity), every frame with the pose, so an
     * item held in a hand or a decoration on a back moves with it. null detaches: the model stands at {@link #at} again (while attached, {@code at} only keeps the
     * position to use after detaching).
     *
     * <p>The model is not shown while the instance is not (hidden, removed, its entity not loaded) or while the bone is hidden (by itself or an ancestor). On the
     * camera's own entity in first person it casts only its shadow, as the instance does. Lights attached to the model ({@link Light#attachToModel}) follow it.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or its rig has no socket or bone of this name
     */
    Model attachToRig(RigInstance instance, String socketOrBone, float[] matrix);

    /** Removes the model and lets go of its geometry. The key can be used again afterwards. */
    void remove();
}
