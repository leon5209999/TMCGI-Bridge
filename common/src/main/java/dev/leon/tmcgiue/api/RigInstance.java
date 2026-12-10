package dev.leon.tmcgiue.api;

/**
 * One use of a {@link Rig}: an entity or an object in the world, with its own pose, texture and colour. Shown in every frame until hidden or removed.
 *
 * <p><b>Poses.</b> {@link #pose}, {@link #poseModel} and {@link #hidden} write a pose that is not shown yet; {@link #commit} makes all of it shown at once (never
 * half of one frame and half of the next). An instance shows its last committed pose until the next commit: commit only when the pose changed, or every frame
 * while animated. A bone that was given no pose has the identity (its rest pose). Matrices: see {@link Rig}.
 *
 * <p><b>Where.</b> An instance either follows an entity ({@link #attachToEntity}: at the entity's interpolated position, while the entity is loaded and TMCGI shows
 * it; hidden in the renderer with it, see {@link Visibility}; casting only its shadow when it is the camera's own entity in first person) or stands at a world
 * position ({@link #at}). {@link #transform} places the rig's space at that point.
 *
 * <p>All methods may be called from any thread. The methods return this instance, to chain them.
 */
public interface RigInstance {
    String key();

    Rig rig();

    /** Follows an entity (Minecraft's entity id); -1 (the default) for none. The position given with {@link #at} is then an offset from the entity's position. */
    RigInstance attachToEntity(int entityId);

    /** The world position (blocks); with {@link #attachToEntity}, the offset from the entity's position. */
    RigInstance at(double x, double y, double z);

    /**
     * Where the rig's space is relative to that point (turning, scale, offset; blocks): column major float[16], null for the identity. Not part of a committed
     * pose: it shows from the next frame. A translator that has every bone's matrix relative to the entity already (see {@link #poseModel}) leaves it the identity.
     */
    RigInstance transform(float[] matrix);

    /** The texture of every quad of a layer for this instance (a handle of {@link Translator#texture}); -1 (the default) for the meshes' own. */
    RigInstance texture(int layer, int texture);

    /** ARGB, multiplies the textures (the alpha is used by translucent layers). Default opaque white. */
    RigInstance color(int argb);

    /** Minecraft's overlay: a white flash (0 none to 1 full, the creeper about to explode) and the red of a hurt entity. Default none. */
    RigInstance overlay(float whiteFlash, boolean hurt);

    /**
     * Whether the opaque layers cast shadows. Default: true, except the bones a light is attached to ({@link Light#attachToRig}), so that the light is not trapped
     * in them. An explicit setting applies to every bone.
     */
    RigInstance castShadow(boolean castShadow);

    RigInstance visible(boolean visible);

    /** A bone's local pose: its matrix relative to its parent's final matrix (column major float[16]). Shown after {@link #commit}. */
    RigInstance pose(int bone, float[] matrix);

    /**
     * A bone's local pose from parts: moved by (tx, ty, tz) blocks, turned about its pivot ({@link Rig#pivot}) by rz, then ry, then rx (radians, applied to the
     * mesh in that order: {@code R = Rz · Ry · Rx}), scaled about its pivot (sx, sy, sz). As a matrix: {@code T(pivot + t) · Rz · Ry · Rx · S · T(-pivot)}.
     */
    RigInstance pose(int bone, float tx, float ty, float tz, float rx, float ry, float rz, float sx, float sy, float sz);

    /**
     * A bone's final matrix given whole, relative to the instance (column major float[16]): its parent's matrix is not applied (its children's local poses are
     * applied to it). For mods that compute every bone's matrix themselves.
     */
    RigInstance poseModel(int bone, float[] matrix);

    /** Hides a bone's own meshes (its children stay as they are). Part of the pose: shown after {@link #commit}. */
    RigInstance hidden(int bone, boolean hidden);

    /** Hides a bone's children and all below them (not the bone's own meshes). Part of the pose: shown after {@link #commit}. */
    RigInstance childrenHidden(int bone, boolean hidden);

    /** Shows the pose written since the last commit, all at once. */
    RigInstance commit();

    /** Removes the instance. The key can be used again afterwards. */
    void remove();
}
