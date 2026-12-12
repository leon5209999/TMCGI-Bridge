package dev.leon.tmcgiue.api;

/**
 * A rig in the V2 space (API v4): {@link Rig} with meshes in {@link MeshV2} and sockets with a whole transform. The same rig as {@link Translator#rig} of the same
 * key (see {@link Translator#rigV2}). Rig space: centimetres, Unreal's axes ({@link SpaceV2}), rest pose.
 *
 * @since API v4 (declare "v4+")
 */
public interface RigV2 {
    String key();

    /** As {@link Rig#bone}. */
    int bone(String name, int parent);

    int boneIndex(String name);

    int boneCount();

    /** The bone's pivot in rig space (centimetres): what {@link RigInstanceV2#pose} turns and scales about. Default 0 0 0. */
    RigV2 pivot(int bone, float x, float y, float z);

    /** The bone's mesh of a layer (rig space, rest pose); null removes it. */
    RigV2 mesh(int bone, int layer, MeshV2 mesh);

    /** As {@link Rig#layer}. */
    RigV2 layer(int layer, Material material, boolean emissive);

    /** A named place on a bone (rig space, rest pose): location, rotation and scale. Things attach to it ({@link LightV2#attachToRig} and the others). */
    RigV2 socket(String name, int bone, TransformV2 transform);

    /** Removes the rig and its instances (both handles). The key can be used again afterwards. */
    void remove();
}
