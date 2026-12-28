package dev.leon.tmcgiue.platform;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.leon.tmcgiue.core.MeshBuilder;
import dev.leon.tmcgiue.core.NeutralMesh;

/**
 * PORTING SHEET (the Minecraft-version-specific surface of mesh capture is this file):
 *   - VertexConsumer: its abstract methods. 1.20.1 has vertex(double, double, double), color(int, int, int, int) in r g b a order, uv, overlayCoords, uv2, normal,
 *     endVertex, defaultColor and unsetDefaultColor (26.x: addVertex, setColor, setUv, setUv1, setUv2, setNormal, no endVertex).
 *   - A vertex is complete at endVertex on 1.20.1; the builder takes its parts as they come, so endVertex has nothing to do.
 * Everything else goes to MeshBuilder, which knows no game. A subclass hears of the first vertex after begin (touched).
 */
public class RecordingVertexConsumer implements VertexConsumer {
    private final MeshBuilder builder;
    private boolean accepted = true;
    private boolean defaultColor;
    private int defaultArgb = -1;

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
    public VertexConsumer vertex(double x, double y, double z) {
        if (accepted) {
            builder.vertex((float) x, (float) y, (float) z);
            if (defaultColor) {
                builder.color(defaultArgb);
            }
            touched();
        }
        return this;
    }

    @Override
    public VertexConsumer color(int r, int g, int b, int a) {
        if (accepted && !defaultColor) {
            builder.color((a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF));
        }
        return this;
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        if (accepted) {
            builder.uv(u, v);
        }
        return this;
    }

    @Override
    public VertexConsumer overlayCoords(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer uv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        return this;
    }

    @Override
    public void endVertex() {
    }

    @Override
    public void defaultColor(int r, int g, int b, int a) {
        defaultColor = true;
        defaultArgb = (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF);
    }

    @Override
    public void unsetDefaultColor() {
        defaultColor = false;
    }
}
