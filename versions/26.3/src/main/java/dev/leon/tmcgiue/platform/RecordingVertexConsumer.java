package dev.leon.tmcgiue.platform;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.leon.tmcgiue.core.MeshBuilder;

/**
 * PORTING SHEET (the whole Minecraft-version-specific surface of mesh capture is this file and CustomGeometryRecorder):
 *   - VertexConsumer: its abstract methods. 26.1.2 to 26.3 have the same ones, 26.3 adds setUv3; a new version that adds one more
 *     needs one more empty method here. Before 26.1 the colour methods take bytes in another order and the package differs.
 *   - setColor(int) is packed ARGB (BufferBuilder.putRgba converts it with ARGB.toABGR).
 * Everything else goes to MeshBuilder, which knows no game.
 */
final class RecordingVertexConsumer implements VertexConsumer {
    private final MeshBuilder builder;

    RecordingVertexConsumer(MeshBuilder builder) {
        this.builder = builder;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        builder.vertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        builder.color((a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF));
        return this;
    }

    @Override
    public VertexConsumer setColor(int argb) {
        builder.color(argb);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        builder.uv(u, v);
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
    public VertexConsumer setUv3(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        return this;
    }
}
