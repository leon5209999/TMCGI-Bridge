package dev.leon.tmcgiue.api;

import java.util.Arrays;

/**
 * The shape of a {@link Cloth}: vertices that triangles share (a cloth is one connected sheet, not loose quads), each with a place, texture coordinates and how
 * far it may move away from its place.
 *
 * <p>Places are in blocks in the cloth's own axes (see {@link Cloth}): x to the left of what it is attached to, y up, z forward. The shape is the cloth at rest
 * (hanging straight, unwrinkled): the simulation keeps the distances between neighbouring vertices and the angles between neighbouring triangles. Texture
 * coordinates go from 0 to 1 over the texture (u to the right, v down).
 *
 * <p>Freedom: how far (blocks) a vertex may move from where its place is on the cloth's attachment. 0 pins it there (the top edge of a flag on its pole, the
 * shoulders of a cape); {@link #FREE} lets it go wherever the simulation takes it. Every cloth needs some pinned vertices, or it falls away.
 *
 * <p>Triangles are counter-clockwise seen from the cloth's front. {@link Material#OPAQUE} draws both sides; {@link Material#GUIDE} and {@link Material#GLASS}
 * only the front. A cloth simulates better with even triangles a few pixels across than with long thin ones; more vertices cost more CPU time per frame.
 *
 * <p>Not thread safe: build it on one thread, then give it to {@link Cloth#mesh} (which copies it).
 *
 * @since API v3 (declare "v3+": on a TMCGI with API v1 or v2 this class does not exist)
 */
public final class ClothMesh {
    /** At most this many vertices and triangles. */
    public static final int MAX_VERTICES = 4096, MAX_TRIANGLES = 8192;
    /** The freedom of a vertex that may move anywhere (16 blocks). */
    public static final float FREE = 16.0f;

    /** Per vertex x, y, z, u, v, freedom. */
    private float[] vertices = new float[6 * 64];
    private int vertexCount;
    private int[] triangles = new int[3 * 64];
    private int triangleCount;

    /** A free vertex. Returns its index, for {@link #triangle}. */
    public int vertex(float x, float y, float z, float u, float v) {
        return vertex(x, y, z, u, v, FREE);
    }

    /**
     * A vertex that may move at most freedom blocks from its place (0: pinned). Returns its index.
     *
     * @throws IllegalStateException with more than {@link #MAX_VERTICES}
     */
    public int vertex(float x, float y, float z, float u, float v, float freedom) {
        if (vertexCount == MAX_VERTICES) {
            throw new IllegalStateException("TMCGI: a cloth has at most " + MAX_VERTICES + " vertices");
        }
        if (vertices.length < (vertexCount + 1) * 6) {
            vertices = Arrays.copyOf(vertices, vertices.length * 2);
        }
        int at = vertexCount * 6;
        vertices[at] = finite(x);
        vertices[at + 1] = finite(y);
        vertices[at + 2] = finite(z);
        vertices[at + 3] = finite(u);
        vertices[at + 4] = finite(v);
        vertices[at + 5] = freedomOf(freedom);
        return vertexCount++;
    }

    /**
     * A triangle of three vertices (indices from {@link #vertex}), counter-clockwise seen from the front.
     *
     * @throws IllegalArgumentException for an index that is not a vertex, or the same vertex twice
     * @throws IllegalStateException with more than {@link #MAX_TRIANGLES}
     */
    public ClothMesh triangle(int a, int b, int c) {
        if (a < 0 || b < 0 || c < 0 || a >= vertexCount || b >= vertexCount || c >= vertexCount || a == b || b == c || a == c) {
            throw new IllegalArgumentException("TMCGI: a cloth triangle needs three different vertices of the mesh (" + a + ", " + b + ", " + c + ")");
        }
        if (triangleCount == MAX_TRIANGLES) {
            throw new IllegalStateException("TMCGI: a cloth has at most " + MAX_TRIANGLES + " triangles");
        }
        if (triangles.length < (triangleCount + 1) * 3) {
            triangles = Arrays.copyOf(triangles, triangles.length * 2);
        }
        triangles[triangleCount * 3] = a;
        triangles[triangleCount * 3 + 1] = b;
        triangles[triangleCount * 3 + 2] = c;
        triangleCount++;
        return this;
    }

    /** Changes how far a vertex may move (0 pins it). */
    public ClothMesh freedom(int vertex, float freedom) {
        if (vertex < 0 || vertex >= vertexCount) {
            throw new IllegalArgumentException("TMCGI: no vertex " + vertex + " in this cloth mesh");
        }
        vertices[vertex * 6 + 5] = freedomOf(freedom);
        return this;
    }

    /** Pins every vertex whose y is at least this (blocks): the top edge of a sheet. */
    public ClothMesh pinAbove(float y) {
        for (int i = 0; i < vertexCount; i++) {
            if (vertices[i * 6 + 1] >= y) {
                vertices[i * 6 + 5] = 0.0f;
            }
        }
        return this;
    }

    /**
     * A rectangular sheet hanging from its top edge: width across (x from -width/2 to width/2), height down (y from 0 to -height), z 0, its front facing +z.
     * columns x rows cells of two triangles; the texture region (u0, v0) to (u1, v1) is laid over it, (u0, v0) at the top left seen from the front (at -x,
     * as +x is to the right of someone looking at the front). No vertex is pinned: {@link #pinAbove}(0) pins the top edge.
     *
     * @throws IllegalArgumentException for a width or height not above 0, or fewer than 1 column or row
     */
    public static ClothMesh grid(float width, float height, int columns, int rows, float u0, float v0, float u1, float v1) {
        if (!(width > 0) || !(height > 0) || columns < 1 || rows < 1) {
            throw new IllegalArgumentException("TMCGI: a cloth grid needs a size above 0 and at least one column and row");
        }
        if ((columns + 1) * (rows + 1) > MAX_VERTICES) {
            throw new IllegalArgumentException("TMCGI: a cloth grid of " + columns + " x " + rows + " has more than " + MAX_VERTICES + " vertices");
        }
        ClothMesh mesh = new ClothMesh();
        for (int row = 0; row <= rows; row++) {
            float t = row / (float) rows;
            for (int column = 0; column <= columns; column++) {
                float s = column / (float) columns;
                mesh.vertex(-width / 2 + width * s, -height * t, 0, u0 + (u1 - u0) * s, v0 + (v1 - v0) * t);
            }
        }
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int topLeft = row * (columns + 1) + column;
                int bottomLeft = topLeft + columns + 1;
                mesh.triangle(topLeft, bottomLeft, topLeft + 1);
                mesh.triangle(topLeft + 1, bottomLeft, bottomLeft + 1);
            }
        }
        return mesh;
    }

    public int vertexCount() {
        return vertexCount;
    }

    public int triangleCount() {
        return triangleCount;
    }

    /** A copy of the vertices: per vertex x, y, z, u, v, freedom. */
    public float[] vertexData() {
        return Arrays.copyOf(vertices, vertexCount * 6);
    }

    /** A copy of the triangles: three vertex indices each. */
    public int[] triangleData() {
        return Arrays.copyOf(triangles, triangleCount * 3);
    }

    private static float finite(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    private static float freedomOf(float freedom) {
        return Float.isNaN(freedom) ? FREE : Math.max(0.0f, Math.min(freedom, FREE));
    }
}
