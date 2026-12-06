package dev.leon.tmcgiue.api;

/**
 * A skeleton: bones in a tree, each with meshes, defined once and shared by any number of {@link RigInstance}s (one per entity or object that uses it). Only the
 * instances' poses go to the renderer every frame: a bone's meshes are shapes of their own that the renderer moves, so an animated model costs a matrix per bone
 * per frame instead of its whole mesh.
 *
 * <p><b>Spaces.</b> A bone's meshes are given in rig space, in their rest pose (as the model is when nothing is animated), in blocks. A pose moves a bone's meshes
 * from rest to where they are: an instance's final matrix of a bone is {@code parent's final matrix × the bone's local pose}, or the bone's model space pose when it
 * was given as one ({@link RigInstance#poseModel}). The rest pose is the identity: an instance with no pose shows the meshes as they were given.
 *
 * <p><b>Matrices</b> are float[16], column major (as JOML's {@code Matrix4f.get(float[])} writes them), translation in elements 12 to 14 (blocks). Only the affine
 * part is used (the last row is taken as 0 0 0 1).
 *
 * <p><b>Layers.</b> A bone can have a mesh in several layers (at most {@link #MAX_LAYERS}): layer 0 is the model itself, further layers are drawn over it with
 * their own material (a glowing layer, a second texture). Each layer has one material for the whole rig ({@link #layer}).
 *
 * <p>All methods may be called from any thread. A change of the bones or meshes is built again on the render thread for every instance; do not change a rig per
 * frame (change the instances' poses). The methods that do not return a value return this rig, to chain them.
 */
public interface Rig {
    int MAX_BONES = 256;
    int MAX_LAYERS = 4;

    String key();

    /**
     * Adds a bone and returns its index (0, 1, 2, ... in the order of the calls; stable for the rig's life). parent: the index of a bone added before, or -1 for a
     * root. Names are unique within the rig; adding a name again returns the existing bone's index and changes nothing.
     *
     * @throws IllegalArgumentException if parent is not -1 or an existing bone
     * @throws IllegalStateException past {@link #MAX_BONES} bones
     */
    int bone(String name, int parent);

    /** The index of the bone of this name, or -1. */
    int boneIndex(String name);

    int boneCount();

    /** The bone's pivot in rig space (blocks): what {@link RigInstance#pose(int, float, float, float, float, float, float, float, float, float)} turns and scales about. Default 0 0 0. */
    Rig pivot(int bone, float x, float y, float z);

    /** The bone's mesh of a layer (rig space, rest pose); null removes it. */
    Rig mesh(int bone, int layer, Mesh mesh);

    /** A layer's material and whether it shines by itself (a glow mask). Default: {@link Material#OPAQUE}, not emissive. */
    Rig layer(int layer, Material material, boolean emissive);

    /**
     * A named point on a bone (rig space, rest pose): where lights attach ({@link Light#attachToRig}). A socket and a bone may have the same name; the socket
     * wins.
     */
    Rig socket(String name, int bone, float x, float y, float z);

    /** Removes the rig and its instances. The key can be used again afterwards. */
    void remove();
}
