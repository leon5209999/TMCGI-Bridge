package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.TransformV2;

/**
 * A transform as Unreal's FTransform (location, quaternion, scale) in Unreal's axes (x Minecraft's x, y Minecraft's z, z Minecraft's y), with lengths in blocks: the
 * core's form of api.TransformV2, without the loss of rotators near straight up and down. Immutable.
 *
 * <p>Combined as Unreal does it: part by part (a scale never shears), and through matrices when a scale is negative.
 */
record Xf(double x, double y, double z, double qx, double qy, double qz, double qw, double sx, double sy, double sz) {
    static final Xf IDENTITY = new Xf(0, 0, 0, 0, 0, 0, 1, 1, 1, 1);

    private static final double CM = 100.0;

    static Xf of(TransformV2 t) {
        double[] q = t.rotation().quaternion();
        return new Xf(t.x() / CM, t.y() / CM, t.z() / CM, q[0], q[1], q[2], q[3], t.scaleX(), t.scaleY(), t.scaleZ());
    }

    /** At a place of Minecraft's (blocks), turned as the rotator. */
    static Xf at(double mcX, double mcY, double mcZ, RotatorV2 rotation) {
        double[] q = rotation.quaternion();
        return new Xf(mcX, mcZ, mcY, q[0], q[1], q[2], q[3], 1, 1, 1);
    }

    /** An entity's body: its place (Minecraft's x, y, z) and facing (Minecraft's yaw: 0 south, 90 west). */
    static Xf body(double[] pose) {
        return at(pose[0], pose[1], pose[2], RotatorV2.of(0, pose[3] + 90.0, 0));
    }

    /** Minecraft's x, y and z of the location. */
    double mcX() {
        return x;
    }

    double mcY() {
        return z;
    }

    double mcZ() {
        return y;
    }

    Xf withLocation(double x, double y, double z) {
        return new Xf(x, y, z, qx, qy, qz, qw, sx, sy, sz);
    }

    Xf withRotation(Xf from) {
        return new Xf(x, y, z, from.qx, from.qy, from.qz, from.qw, sx, sy, sz);
    }

    Xf withScale(Xf from) {
        return new Xf(x, y, z, qx, qy, qz, qw, from.sx, from.sy, from.sz);
    }

    /** Neither turned nor scaled. */
    boolean isPlace() {
        return qx == 0 && qy == 0 && qz == 0 && sx == 1 && sy == 1 && sz == 1;
    }

    double[] rotate(double vx, double vy, double vz) {
        // v + 2w(q x v) + 2 q x (q x v), as FQuat::RotateVector.
        double tx = 2 * (qy * vz - qz * vy), ty = 2 * (qz * vx - qx * vz), tz = 2 * (qx * vy - qy * vx);
        return new double[] {
            vx + qw * tx + (qy * tz - qz * ty),
            vy + qw * ty + (qz * tx - qx * tz),
            vz + qw * tz + (qx * ty - qy * tx)
        };
    }

    double[] point(double px, double py, double pz) {
        double[] r = rotate(px * sx, py * sy, pz * sz);
        return new double[] {x + r[0], y + r[1], z + r[2]};
    }

    private boolean mirrored() {
        return sx < 0 || sy < 0 || sz < 0;
    }

    /** This one given relative to parent, in parent's own space: this first, then parent. */
    Xf within(Xf parent) {
        double[] at = parent.point(x, y, z);
        if (mirrored() || parent.mirrored()) {
            double[] a = parent.axes(), b = axes(), m = new double[9];
            for (int column = 0; column < 3; column++) {
                for (int row = 0; row < 3; row++) {
                    m[column * 3 + row] = a[row] * b[column * 3] + a[3 + row] * b[column * 3 + 1] + a[6 + row] * b[column * 3 + 2];
                }
            }
            return fromAxes(m, at[0], at[1], at[2]);
        }
        return normalized(at[0], at[1], at[2],
            parent.qw * qx + parent.qx * qw + parent.qy * qz - parent.qz * qy,
            parent.qw * qy - parent.qx * qz + parent.qy * qw + parent.qz * qx,
            parent.qw * qz + parent.qx * qy - parent.qy * qx + parent.qz * qw,
            parent.qw * qw - parent.qx * qx - parent.qy * qy - parent.qz * qz,
            sx * parent.sx, sy * parent.sy, sz * parent.sz);
    }

    /** What this one is relative to parent: {@code relativeTo(p).within(p)} is this one again. A parent scale of 0 counts as 1. */
    Xf relativeTo(Xf parent) {
        double px = parent.sx == 0 ? 1 : parent.sx, py = parent.sy == 0 ? 1 : parent.sy, pz = parent.sz == 0 ? 1 : parent.sz;
        Xf inverse = new Xf(0, 0, 0, -parent.qx, -parent.qy, -parent.qz, parent.qw, 1, 1, 1);
        double[] d = inverse.rotate(x - parent.x, y - parent.y, z - parent.z);
        double lx = d[0] / px, ly = d[1] / py, lz = d[2] / pz;
        if (mirrored() || parent.mirrored()) {
            // The parent's inverse is 1 / scale after the turn back, so the columns only need turning and dividing.
            double[] b = axes(), m = new double[9];
            for (int column = 0; column < 3; column++) {
                double[] r = inverse.rotate(b[column * 3], b[column * 3 + 1], b[column * 3 + 2]);
                m[column * 3] = r[0] / px;
                m[column * 3 + 1] = r[1] / py;
                m[column * 3 + 2] = r[2] / pz;
            }
            return fromAxes(m, lx, ly, lz);
        }
        Xf turned = withLocation(0, 0, 0).withScale(IDENTITY).within(inverse);
        return new Xf(lx, ly, lz, turned.qx, turned.qy, turned.qz, turned.qw, sx / px, sy / py, sz / pz);
    }

    /** The images of the x, y and z axes, scaled: three columns, one after the other. */
    double[] axes() {
        double[] a = rotate(sx, 0, 0), b = rotate(0, sy, 0), c = rotate(0, 0, sz);
        return new double[] {a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2]};
    }

    /** From the images of the axes (see axes): any shear is lost; a mirrored one gets a negative x scale, as Unreal's. */
    static Xf fromAxes(double[] m, double x, double y, double z) {
        double sx = Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
        double sy = Math.sqrt(m[3] * m[3] + m[4] * m[4] + m[5] * m[5]);
        double sz = Math.sqrt(m[6] * m[6] + m[7] * m[7] + m[8] * m[8]);
        if (!(sx > 1.0e-9) || !(sy > 1.0e-9) || !(sz > 1.0e-9)) {
            // Flat: its turning cannot be told.
            return new Xf(x, y, z, 0, 0, 0, 1, sx, sy, sz);
        }
        double det = m[0] * (m[4] * m[8] - m[5] * m[7]) - m[3] * (m[1] * m[8] - m[2] * m[7]) + m[6] * (m[1] * m[5] - m[2] * m[4]);
        if (det < 0) {
            sx = -sx;
        }
        double ax = m[0] / sx, ay = m[1] / sx, az = m[2] / sx;
        double bx = m[3] / sy, by = m[4] / sy, bz = m[5] / sy;
        double d = ax * bx + ay * by + az * bz;
        bx -= d * ax;
        by -= d * ay;
        bz -= d * az;
        double length = Math.sqrt(bx * bx + by * by + bz * bz);
        if (!(length > 1.0e-9)) {
            return new Xf(x, y, z, 0, 0, 0, 1, sx, sy, sz);
        }
        bx /= length;
        by /= length;
        bz /= length;
        double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
        return fromRotation(new double[] {ax, ay, az, bx, by, bz, cx, cy, cz}, x, y, z, sx, sy, sz);
    }

    private static Xf fromRotation(double[] m, double x, double y, double z, double sx, double sy, double sz) {
        double m00 = m[0], m10 = m[1], m20 = m[2], m01 = m[3], m11 = m[4], m21 = m[5], m02 = m[6], m12 = m[7], m22 = m[8];
        double trace = m00 + m11 + m22;
        if (trace > 0) {
            double s = Math.sqrt(trace + 1.0) * 2.0;
            return normalized(x, y, z, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25 * s, sx, sy, sz);
        }
        if (m00 > m11 && m00 > m22) {
            double s = Math.sqrt(1.0 + m00 - m11 - m22) * 2.0;
            return normalized(x, y, z, 0.25 * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s, sx, sy, sz);
        }
        if (m11 > m22) {
            double s = Math.sqrt(1.0 + m11 - m00 - m22) * 2.0;
            return normalized(x, y, z, (m01 + m10) / s, 0.25 * s, (m12 + m21) / s, (m02 - m20) / s, sx, sy, sz);
        }
        double s = Math.sqrt(1.0 + m22 - m00 - m11) * 2.0;
        return normalized(x, y, z, (m02 + m20) / s, (m12 + m21) / s, 0.25 * s, (m10 - m01) / s, sx, sy, sz);
    }

    private static Xf normalized(double x, double y, double z, double qx, double qy, double qz, double qw, double sx, double sy, double sz) {
        double length = Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        return new Xf(x, y, z, qx / length, qy / length, qz / length, qw / length, sx, sy, sz);
    }

    /** From a matrix in Minecraft's axes (column major 4 x 4 at offset o, blocks), moved by a place of Minecraft's. */
    static Xf fromMatrix(float[] m, int o, double mcX, double mcY, double mcZ) {
        return fromAxes(new double[] {m[o], m[o + 2], m[o + 1], m[o + 8], m[o + 10], m[o + 9], m[o + 4], m[o + 6], m[o + 5]},
            mcX + m[o + 12], mcZ + m[o + 14], mcY + m[o + 13]);
    }

    /** As a matrix in Minecraft's axes (column major 4 x 4, blocks), relative to a place of Minecraft's. */
    float[] toMatrix(double mcX, double mcY, double mcZ) {
        double[] a = axes();
        return new float[] {
            (float) a[0], (float) a[2], (float) a[1], 0,
            (float) a[6], (float) a[8], (float) a[7], 0,
            (float) a[3], (float) a[5], (float) a[4], 0,
            (float) (x - mcX), (float) (z - mcY), (float) (y - mcZ), 1
        };
    }

    /** Only its turning and scale as a matrix in Minecraft's axes, or null when it has neither. */
    float[] linear() {
        return isPlace() ? null : withLocation(0, 0, 0).toMatrix(0, 0, 0);
    }
}
