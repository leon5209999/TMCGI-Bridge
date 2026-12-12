package dev.leon.tmcgiue.api;

/**
 * Geometry for a {@link ModelV2} or a {@link RigV2} in the V2 space (API v4): quads and line segments, as {@link Mesh}, but in centimetres and Unreal's axes
 * (X forward, Y right, Z up; see {@link SpaceV2}), relative to the model's origin.
 *
 * <p>A quad's corners are <b>counter-clockwise seen from its front</b>, as in {@link Mesh}: the same quad in the world has its corners in the same order in either
 * space. Only the arithmetic differs: Unreal's axes are left handed, so in them the front normal is {@code cross(c2 - c0, c1 - c0)} (in Minecraft's right handed
 * axes it is {@code cross(c1 - c0, c2 - c0)}).
 *
 * <p>u, v go from 0 to 1 over the texture, as in {@link Mesh}. Not thread safe; hand it to a model when done, then do not change it.
 *
 * @since API v4 (declare "v4+")
 */
public final class MeshV2 {
    /** A quad without a texture, as {@link Mesh#NO_TEXTURE}. */
    public static final int NO_TEXTURE = Mesh.NO_TEXTURE;

    /** The same lists, the values as given (centimetres, Unreal's axes). */
    private final Mesh data = new Mesh();

    /** Adds a quad: c holds 20 floats, x y z (centimetres) u v of each corner in order, counter-clockwise seen from the front. */
    public MeshV2 quad(int texture, float[] c) {
        data.quad(texture, c);
        return this;
    }

    /** Adds a quad of one colour (ARGB) on all corners. */
    public MeshV2 quad(int texture, float[] c, int argb) {
        data.quad(texture, c, argb);
        return this;
    }

    /** Adds a quad with a colour per corner (ARGB, in the order of the corners). */
    public MeshV2 quad(int texture, float[] c, int argb0, int argb1, int argb2, int argb3) {
        data.quad(texture, c, argb0, argb1, argb2, argb3);
        return this;
    }

    /** Adds a line segment of one colour (ARGB), ends in centimetres. */
    public MeshV2 line(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        data.line(x0, y0, z0, x1, y1, z1, argb);
        return this;
    }

    /** Adds a line segment with a colour at each end (ARGB). */
    public MeshV2 line(float x0, float y0, float z0, float x1, float y1, float z1, int argb0, int argb1) {
        data.line(x0, y0, z0, x1, y1, z1, argb0, argb1);
        return this;
    }

    /** The twelve edges of a box (centimetres, relative to the origin) in one colour. */
    public MeshV2 box(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        data.box(x0, y0, z0, x1, y1, z1, argb);
        return this;
    }

    public int quadCount() {
        return data.quadCount();
    }

    public int texture(int quad) {
        return data.texture(quad);
    }

    /** Corner value: quad, corner 0 to 3, value 0 to 4 (x y z in centimetres, u v). */
    public float corner(int quad, int corner, int value) {
        return data.corner(quad, corner, value);
    }

    public boolean hasCornerColors() {
        return data.hasCornerColors();
    }

    public int cornerColor(int quad, int corner) {
        return data.cornerColor(quad, corner);
    }

    public int lineCount() {
        return data.lineCount();
    }

    /** Line value: line, end 0 or 1, value 0 to 2 (x y z in centimetres). */
    public float lineEnd(int line, int end, int value) {
        return data.lineEnd(line, end, value);
    }

    public int lineColor(int line, int end) {
        return data.lineColor(line, end);
    }
}
