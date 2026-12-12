package dev.leon.tmcgiue.api;

/**
 * The V2 space (API v4) and how it relates to Minecraft's.
 *
 * <p><b>V2 space</b> (every type and method with V2 in its name): Unreal's axes, X forward (Minecraft's east, +x), Y right (Minecraft's south, +z), Z up
 * (Minecraft's +y), left handed; lengths in centimetres, 1 block = {@link #CM_PER_BLOCK}; the origin is Minecraft's world origin (block 0, 0, 0's corner), not the
 * renderer's moving origin. Rotations are {@link RotatorV2}.
 *
 * <p><b>Minecraft space</b> (all API without V2, block coordinates and entity ids everywhere): Minecraft's axes (y up, right handed), blocks.
 *
 * <p>Going between them swaps y and z: the same point, only named in other axes. Both are seen the same way (a quad counter-clockwise seen from its front stays
 * so, {@link MeshV2}); but Unreal's axes are left handed, so a cross product of the same corners points the other way in them.
 *
 * @since API v4 (declare "v4+")
 */
public final class SpaceV2 {
    /** Centimetres per block. */
    public static final double CM_PER_BLOCK = 100.0;

    private SpaceV2() {
    }

    /** A point of Minecraft's (blocks) in the V2 space (centimetres): {x * 100, z * 100, y * 100}. */
    public static double[] fromMinecraft(double x, double y, double z) {
        return new double[] {x * CM_PER_BLOCK, z * CM_PER_BLOCK, y * CM_PER_BLOCK};
    }

    /** A point of the V2 space (centimetres) in Minecraft's (blocks). */
    public static double[] toMinecraft(double x, double y, double z) {
        return new double[] {x / CM_PER_BLOCK, z / CM_PER_BLOCK, y / CM_PER_BLOCK};
    }

    /** A direction or other vector of Minecraft's axes in Unreal's (no change of length): {x, z, y}. */
    public static double[] directionFromMinecraft(double x, double y, double z) {
        return new double[] {x, z, y};
    }

    /** A direction or other vector of Unreal's axes in Minecraft's (no change of length). */
    public static double[] directionToMinecraft(double x, double y, double z) {
        return new double[] {x, z, y};
    }

    /** The block (Minecraft's block coordinates x, y, z) a point of the V2 space is in. */
    public static int[] blockAt(double x, double y, double z) {
        return new int[] {(int) Math.floor(x / CM_PER_BLOCK), (int) Math.floor(z / CM_PER_BLOCK), (int) Math.floor(y / CM_PER_BLOCK)};
    }

    /** The centre of a block (Minecraft's block coordinates) in the V2 space. */
    public static double[] blockCenter(int x, int y, int z) {
        return fromMinecraft(x + 0.5, y + 0.5, z + 0.5);
    }

    /**
     * The rotator of Minecraft's yaw and pitch (degrees; yaw 0 looks south, 90 west; pitch 90 looks down): its forward axis is where they look. Yaw becomes
     * {@code yaw + 90}, pitch {@code -pitch}, roll 0.
     */
    public static RotatorV2 rotatorFromMinecraft(float yaw, float pitch) {
        return RotatorV2.of(-pitch, yaw + 90.0, 0.0);
    }

    /** Minecraft's yaw and pitch (degrees) that look where the rotator's forward axis points (its roll is lost). */
    public static float[] minecraftYawPitch(RotatorV2 rotation) {
        double[] f = rotation.forward();
        double yaw = Math.toDegrees(Math.atan2(f[1], f[0])) - 90.0;
        double pitch = -Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, f[2]))));
        return new float[] {(float) yaw, (float) pitch};
    }
}
