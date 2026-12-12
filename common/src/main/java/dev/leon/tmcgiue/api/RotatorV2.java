package dev.leon.tmcgiue.api;

/**
 * A rotation in the V2 space (API v4), as Unreal's {@code FRotator}: pitch about the right axis (Y; positive raises the front), yaw about the up axis (Z; positive
 * turns the front from +X towards +Y), roll about the forward axis (X), all in degrees. Applied in Unreal's order: roll first, then pitch, then yaw. Unreal's axes:
 * X forward, Y right, Z up (left handed), see {@link SpaceV2}.
 *
 * <p>Immutable. Two rotators that turn the same way may have different numbers (yaw 360 is yaw 0): compare with {@link #equalsRotation}.
 *
 * @since API v4 (declare "v4+")
 */
public final class RotatorV2 {
    public static final RotatorV2 ZERO = new RotatorV2(0.0, 0.0, 0.0);

    private final double pitch;
    private final double yaw;
    private final double roll;

    private RotatorV2(double pitch, double yaw, double roll) {
        this.pitch = pitch;
        this.yaw = yaw;
        this.roll = roll;
    }

    /**
     * A rotator from degrees, as {@code FRotator(pitch, yaw, roll)}.
     *
     * @throws IllegalArgumentException for a value that is not finite
     */
    public static RotatorV2 of(double pitch, double yaw, double roll) {
        if (!Double.isFinite(pitch) || !Double.isFinite(yaw) || !Double.isFinite(roll)) {
            throw new IllegalArgumentException("TMCGI: a rotator needs finite angles (" + pitch + ", " + yaw + ", " + roll + ")");
        }
        return new RotatorV2(pitch, yaw, roll);
    }

    /**
     * The rotator that turns the forward axis (+X) to this direction, roll 0, as {@code FVector::Rotation()}. A zero (or not finite) vector gives {@link #ZERO}.
     */
    public static RotatorV2 fromDirection(double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || x * x + y * y + z * z < 1.0e-18) {
            return ZERO;
        }
        double yaw = Math.toDegrees(Math.atan2(y, x));
        double pitch = Math.toDegrees(Math.atan2(z, Math.sqrt(x * x + y * y)));
        return new RotatorV2(pitch, yaw, 0.0);
    }

    public double pitch() {
        return pitch;
    }

    public double yaw() {
        return yaw;
    }

    public double roll() {
        return roll;
    }

    /** Where the forward axis (+X) points after this rotation (a unit vector, Unreal's axes). */
    public double[] forward() {
        double[] m = matrix();
        return new double[] {m[0], m[1], m[2]};
    }

    /** Where the right axis (+Y) points after this rotation. */
    public double[] right() {
        double[] m = matrix();
        return new double[] {m[3], m[4], m[5]};
    }

    /** Where the up axis (+Z) points after this rotation. */
    public double[] up() {
        double[] m = matrix();
        return new double[] {m[6], m[7], m[8]};
    }

    /** Turns a vector (Unreal's axes) by this rotation. */
    public double[] rotate(double x, double y, double z) {
        double[] m = matrix();
        return new double[] {x * m[0] + y * m[3] + z * m[6], x * m[1] + y * m[4] + z * m[7], x * m[2] + y * m[5] + z * m[8]};
    }

    /**
     * This rotation followed by the parent's: what something turned by this rotation relative to the parent is turned by in the parent's space (as Unreal's
     * {@code FQuat child * parent} order of {@code FTransform}: first this, then the parent).
     */
    public RotatorV2 combine(RotatorV2 parent) {
        return fromMatrix(multiply(matrix(), parent.matrix()));
    }

    /** The rotation that undoes this one. */
    public RotatorV2 inverse() {
        double[] m = matrix();
        return fromMatrix(new double[] {m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]});
    }

    /** True when both turn everything the same way (within about 0.001 degree). */
    public boolean equalsRotation(RotatorV2 other) {
        double[] a = matrix();
        double[] b = other.matrix();
        for (int i = 0; i < 9; i++) {
            if (Math.abs(a[i] - b[i]) > 2.0e-5) {
                return false;
            }
        }
        return true;
    }

    /**
     * The rotation as three axes, row by row: forward (0 to 2), right (3 to 5), up (6 to 8), as Unreal's {@code FRotationMatrix} rows. A vector v turns to
     * {@code v.x * forward + v.y * right + v.z * up}.
     */
    public double[] matrix() {
        double sp = Math.sin(Math.toRadians(pitch)), cp = Math.cos(Math.toRadians(pitch));
        double sy = Math.sin(Math.toRadians(yaw)), cy = Math.cos(Math.toRadians(yaw));
        double sr = Math.sin(Math.toRadians(roll)), cr = Math.cos(Math.toRadians(roll));
        return new double[] {
            cp * cy, cp * sy, sp,
            sr * sp * cy - cr * sy, sr * sp * sy + cr * cy, -sr * cp,
            -(cr * sp * cy + sr * sy), cy * sr - cr * sp * sy, cr * cp
        };
    }

    /**
     * The rotator of a rotation matrix laid out as {@link #matrix()} (rows forward, right, up). The rows are made orthonormal first (a matrix with scale or a little
     * drift still gives its rotation).
     */
    public static RotatorV2 fromMatrix(double[] m) {
        double[] f = normalize(m[0], m[1], m[2], 1, 0, 0);
        double[] u0 = {m[6], m[7], m[8]};
        // Up without its part along forward, then right = up x forward (left handed: forward x right = up).
        double d = u0[0] * f[0] + u0[1] * f[1] + u0[2] * f[2];
        double[] u = normalize(u0[0] - d * f[0], u0[1] - d * f[1], u0[2] - d * f[2], 0, 0, 1);
        double[] r = {u[1] * f[2] - u[2] * f[1], u[2] * f[0] - u[0] * f[2], u[0] * f[1] - u[1] * f[0]};
        double sp = Math.max(-1.0, Math.min(1.0, f[2]));
        double pitch = Math.toDegrees(Math.asin(sp));
        double yaw;
        double roll;
        if (Math.abs(sp) > 0.999999) {
            // Straight up or down: yaw and roll turn about the same axis; all of it goes to yaw.
            roll = 0.0;
            yaw = Math.toDegrees(Math.atan2(-r[0], r[1]));
        } else {
            yaw = Math.toDegrees(Math.atan2(f[1], f[0]));
            roll = Math.toDegrees(Math.atan2(-r[2], u[2]));
        }
        return new RotatorV2(pitch, yaw, roll);
    }

    /** The rotation as a unit quaternion x, y, z, w (Unreal's {@code FQuat} of this rotator). */
    public double[] quaternion() {
        return quaternionOf(matrix());
    }

    static double[] quaternionOf(double[] m) {
        // Columns of the usual (column vector) rotation matrix are the rows of m.
        double m00 = m[0], m10 = m[1], m20 = m[2];
        double m01 = m[3], m11 = m[4], m21 = m[5];
        double m02 = m[6], m12 = m[7], m22 = m[8];
        double trace = m00 + m11 + m22;
        double x, y, z, w;
        if (trace > 0) {
            double s = Math.sqrt(trace + 1.0) * 2.0;
            w = 0.25 * s;
            x = (m21 - m12) / s;
            y = (m02 - m20) / s;
            z = (m10 - m01) / s;
        } else if (m00 > m11 && m00 > m22) {
            double s = Math.sqrt(1.0 + m00 - m11 - m22) * 2.0;
            w = (m21 - m12) / s;
            x = 0.25 * s;
            y = (m01 + m10) / s;
            z = (m02 + m20) / s;
        } else if (m11 > m22) {
            double s = Math.sqrt(1.0 + m11 - m00 - m22) * 2.0;
            w = (m02 - m20) / s;
            x = (m01 + m10) / s;
            y = 0.25 * s;
            z = (m12 + m21) / s;
        } else {
            double s = Math.sqrt(1.0 + m22 - m00 - m11) * 2.0;
            w = (m10 - m01) / s;
            x = (m02 + m20) / s;
            y = (m12 + m21) / s;
            z = 0.25 * s;
        }
        double length = Math.sqrt(x * x + y * y + z * z + w * w);
        return new double[] {x / length, y / length, z / length, w / length};
    }

    static double[] multiply(double[] child, double[] parent) {
        // Rows of the result: each axis of the child, turned by the parent.
        double[] out = new double[9];
        for (int row = 0; row < 3; row++) {
            double x = child[row * 3], y = child[row * 3 + 1], z = child[row * 3 + 2];
            out[row * 3] = x * parent[0] + y * parent[3] + z * parent[6];
            out[row * 3 + 1] = x * parent[1] + y * parent[4] + z * parent[7];
            out[row * 3 + 2] = x * parent[2] + y * parent[5] + z * parent[8];
        }
        return out;
    }

    private static double[] normalize(double x, double y, double z, double fx, double fy, double fz) {
        double length = Math.sqrt(x * x + y * y + z * z);
        if (!(length > 1.0e-12)) {
            return new double[] {fx, fy, fz};
        }
        return new double[] {x / length, y / length, z / length};
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof RotatorV2 r && Double.compare(r.pitch, pitch) == 0 && Double.compare(r.yaw, yaw) == 0 && Double.compare(r.roll, roll) == 0;
    }

    @Override
    public int hashCode() {
        return Double.hashCode(pitch) * 961 + Double.hashCode(yaw) * 31 + Double.hashCode(roll);
    }

    @Override
    public String toString() {
        return "RotatorV2(pitch " + pitch + ", yaw " + yaw + ", roll " + roll + ")";
    }
}
