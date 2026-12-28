package dev.leon.tmcgiue.platform;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.leon.tmcgiue.core.MeshBuilder;
import dev.leon.tmcgiue.core.NeutralMesh;

/**
 * PORTING SHEET (the Minecraft-version-specific surface of mesh capture is this file):
 *   - VertexConsumer: its abstract methods. 1.21.1 has 26.x's names (addVertex, setColor with r g b a, setUv, setUv1, setUv2, setNormal; no endVertex: a vertex is
 *     complete when the next one begins or the mesh is taken); 26.x adds setUv3 and setLineWidth. setColor(int) is packed ARGB.
 * Everything else goes to MeshBuilder, which knows no game. A subclass hears of the first vertex after begin (touched).
 */
public class RecordingVertexConsumer implements VertexConsumer {
    private final MeshBuilder builder;
    private boolean accepted = true;

    public RecordingVertexConsumer(MeshBuilder builder) {
        this.builder = builder;
    }

    /** A new mesh; accepted false: the primitives are not quads or triangles (lines, strips), and what is drawn is not kept. */
    public void begin(boolean triangles, boolean accepted) {
        this.accepted = accepted;
        builder.begin(triangles);
    }

    /** A new mesh of vertices as they come (a strip, lines): build gives them for core Strips. */
    public void beginVertices() {
        accepted = true;
        builder.beginVertices();
    }

    /** The mesh drawn since begin, or null (empty, too large, not whole primitives). */
    public NeutralMesh build() {
        return builder.build();
    }

    public boolean overflowed() {
        return builder.overflowed();
    }

    /** Called with each vertex. */
    protected void touched() {
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (accepted) {
            builder.vertex(x, y, z);
            touched();
        }
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        if (accepted) {
            builder.color((a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF));
        }
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        if (accepted) {
            builder.uv(u, v);
        }
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }
}
