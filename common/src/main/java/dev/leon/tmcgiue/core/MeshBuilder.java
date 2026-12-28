package dev.leon.tmcgiue.core;

import java.util.Arrays;

/**
 * Collects vertices the way a game's vertex interface hands them out: a position starts a vertex, colour and texture coordinates that
 * follow belong to it. Reused for every mesh: begin, add, build.
 */
public final class MeshBuilder {
    private final int maxVertices;
    private float[] positions = new float[3 * 64];
    private float[] uvs = new float[2 * 64];
    private int[] colors = new int[64];
    private int count;
    private boolean triangles;
    /** Vertices per primitive. */
    private int per = 4;
    private boolean overflow;

    public MeshBuilder(int maxVertices) {
        this.maxVertices = maxVertices;
    }

    public void begin(boolean triangles) {
        this.triangles = triangles;
        per = triangles ? 3 : 4;
        count = 0;
        overflow = false;
    }

    /** A mesh that is not quads or triangles: build gives the vertices as they came, for Strips to make a mesh of. */
    public void beginVertices() {
        begin(false);
        per = 1;
    }

    public void vertex(float x, float y, float z) {
        if (count >= maxVertices) {
            overflow = true;
            return;
        }
        if (count == colors.length) {
            positions = Arrays.copyOf(positions, positions.length * 2);
            uvs = Arrays.copyOf(uvs, uvs.length * 2);
            colors = Arrays.copyOf(colors, colors.length * 2);
        }
        positions[3 * count] = x;
        positions[3 * count + 1] = y;
        positions[3 * count + 2] = z;
        uvs[2 * count] = 0.0f;
        uvs[2 * count + 1] = 0.0f;
        colors[count] = -1;
        count++;
    }

    public void color(int argb) {
        if (count > 0 && !overflow) {
            colors[count - 1] = argb;
        }
    }

    public void uv(float u, float v) {
        if (count > 0 && !overflow) {
            uvs[2 * count - 2] = u;
            uvs[2 * count - 1] = v;
        }
    }

    /** True when the last mesh had more vertices than the most it may have (build gave null for it). */
    public boolean overflowed() {
        return overflow;
    }

    /** The mesh, or null when it is empty, too large, or does not fill whole primitives. */
    public NeutralMesh build() {
        if (overflow || count == 0 || count % per != 0) {
            return null;
        }
        return new NeutralMesh(Arrays.copyOf(positions, 3 * count), Arrays.copyOf(uvs, 2 * count), Arrays.copyOf(colors, count), count, triangles);
    }
}
