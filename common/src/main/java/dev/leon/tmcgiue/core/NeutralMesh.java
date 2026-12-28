package dev.leon.tmcgiue.core;

/**
 * A mesh as the bridge itself declares it: positions, texture coordinates and colours of the vertices, in the order they were given.
 * Nothing here knows Minecraft, a version of it or a mod loader; the platform package turns what a game version offers into this.
 * Positions are in blocks, in the space of the caller's pose (for the entity capture: relative to the camera).
 */
public final class NeutralMesh {
    /** Three floats per vertex. */
    public final float[] positions;
    /** Two floats per vertex. */
    public final float[] uvs;
    /** One packed ARGB per vertex. */
    public final int[] colors;
    public final int vertexCount;
    /** Triangles (three vertices each) instead of quads (four). */
    public final boolean triangles;
    public final Kind kind;

    /**
     * SURFACE: quads or triangles. LEASH: the quads of a leash (untextured, see Strips.ribbon). LINES: line segments, two vertices each (see Strips.lines); triangles is
     * false.
     */
    public enum Kind {
        SURFACE, LEASH, LINES
    }

    NeutralMesh(float[] positions, float[] uvs, int[] colors, int vertexCount, boolean triangles) {
        this(positions, uvs, colors, vertexCount, triangles, Kind.SURFACE);
    }

    NeutralMesh(float[] positions, float[] uvs, int[] colors, int vertexCount, boolean triangles, Kind kind) {
        this.positions = positions;
        this.uvs = uvs;
        this.colors = colors;
        this.vertexCount = vertexCount;
        this.triangles = triangles;
        this.kind = kind;
    }

    /** A new mesh of the given primitives (triangles or quads, by index) of this one, in their order; its arrays are its own. */
    public NeutralMesh select(java.util.List<Integer> primitives) {
        int per = triangles ? 3 : 4;
        int count = primitives.size() * per;
        float[] p = new float[3 * count];
        float[] t = new float[2 * count];
        int[] c = new int[count];
        int out = 0;
        for (int primitive : primitives) {
            for (int i = 0; i < per; i++, out++) {
                int vertex = primitive * per + i;
                System.arraycopy(positions, 3 * vertex, p, 3 * out, 3);
                System.arraycopy(uvs, 2 * vertex, t, 2 * out, 2);
                c[out] = colors[vertex];
            }
        }
        return new NeutralMesh(p, t, c, count, triangles);
    }
}
