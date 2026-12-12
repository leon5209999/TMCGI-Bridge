package dev.leon.tmcgiue.api;

/**
 * A place in the V2 space (API v4), as Unreal's {@code FTransform}: a location (centimetres, Unreal's axes, see {@link SpaceV2}), a {@link RotatorV2} and a scale
 * per axis. A point p goes to {@code location + rotation(scale * p)}.
 *
 * <p>Immutable.
 *
 * @since API v4 (declare "v4+")
 */
public final class TransformV2 {
    public static final TransformV2 IDENTITY = new TransformV2(0, 0, 0, RotatorV2.ZERO, 1, 1, 1);

    private final double x;
    private final double y;
    private final double z;
    private final RotatorV2 rotation;
    private final double sx;
    private final double sy;
    private final double sz;

    private TransformV2(double x, double y, double z, RotatorV2 rotation, double sx, double sy, double sz) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.rotation = rotation;
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
    }

    /** A location (centimetres), no rotation, scale 1. */
    public static TransformV2 of(double x, double y, double z) {
        return of(x, y, z, RotatorV2.ZERO, 1, 1, 1);
    }

    /** A location (centimetres) and a rotation, scale 1. */
    public static TransformV2 of(double x, double y, double z, RotatorV2 rotation) {
        return of(x, y, z, rotation, 1, 1, 1);
    }

    /**
     * A location (centimetres), a rotation and a scale per axis.
     *
     * @throws IllegalArgumentException for a value that is not finite, or a null rotation
     */
    public static TransformV2 of(double x, double y, double z, RotatorV2 rotation, double sx, double sy, double sz) {
        if (rotation == null) {
            throw new IllegalArgumentException("TMCGI: a transform needs a rotation (RotatorV2.ZERO for none)");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(sx) || !Double.isFinite(sy) || !Double.isFinite(sz)) {
            throw new IllegalArgumentException("TMCGI: a transform needs finite values");
        }
        return new TransformV2(x, y, z, rotation, sx, sy, sz);
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public RotatorV2 rotation() {
        return rotation;
    }

    public double scaleX() {
        return sx;
    }

    public double scaleY() {
        return sy;
    }

    public double scaleZ() {
        return sz;
    }

    /** This transform with another location. */
    public TransformV2 withLocation(double x, double y, double z) {
        return of(x, y, z, rotation, sx, sy, sz);
    }

    /** This transform with another rotation. */
    public TransformV2 withRotation(RotatorV2 rotation) {
        return of(x, y, z, rotation, sx, sy, sz);
    }

    /** This transform with another scale. */
    public TransformV2 withScale(double sx, double sy, double sz) {
        return of(x, y, z, rotation, sx, sy, sz);
    }

    /** Where a point (centimetres, in this transform's space) is. */
    public double[] transformPoint(double px, double py, double pz) {
        double[] r = rotation.rotate(px * sx, py * sy, pz * sz);
        return new double[] {x + r[0], y + r[1], z + r[2]};
    }

    /** Where a direction (in this transform's space) points; scale is not applied (as {@code FTransform::TransformVectorNoScale}). */
    public double[] transformDirection(double dx, double dy, double dz) {
        return rotation.rotate(dx, dy, dz);
    }

    /**
     * This transform followed by the parent's, as Unreal's {@code FTransform} {@code this * parent}: what something placed by this transform relative to the
     * parent is in the parent's space. With a scale that is not the same on all axes and a rotation in between, the result keeps the scales per axis (as Unreal's,
     * which also has no shear).
     */
    public TransformV2 combine(TransformV2 parent) {
        double[] at = parent.transformPoint(x, y, z);
        return new TransformV2(at[0], at[1], at[2], rotation.combine(parent.rotation), sx * parent.sx, sy * parent.sy, sz * parent.sz);
    }

    /**
     * What this transform is relative to a parent: the transform r with {@code r.combine(parent)} equal to this one (as Unreal's
     * {@code GetRelativeTransform}). A scale of 0 on an axis of the parent counts as 1.
     */
    public TransformV2 relativeTo(TransformV2 parent) {
        RotatorV2 inverse = parent.rotation.inverse();
        double[] d = inverse.rotate(x - parent.x, y - parent.y, z - parent.z);
        double psx = parent.sx == 0 ? 1 : parent.sx, psy = parent.sy == 0 ? 1 : parent.sy, psz = parent.sz == 0 ? 1 : parent.sz;
        return new TransformV2(d[0] / psx, d[1] / psy, d[2] / psz, rotation.combine(inverse), sx / psx, sy / psy, sz / psz);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TransformV2 t && Double.compare(t.x, x) == 0 && Double.compare(t.y, y) == 0 && Double.compare(t.z, z) == 0
            && t.rotation.equals(rotation) && Double.compare(t.sx, sx) == 0 && Double.compare(t.sy, sy) == 0 && Double.compare(t.sz, sz) == 0;
    }

    @Override
    public int hashCode() {
        return ((Double.hashCode(x) * 31 + Double.hashCode(y)) * 31 + Double.hashCode(z)) * 31 + rotation.hashCode();
    }

    @Override
    public String toString() {
        return "TransformV2(" + x + ", " + y + ", " + z + ", " + rotation + ", scale " + sx + ", " + sy + ", " + sz + ")";
    }
}
