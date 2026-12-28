package dev.leon.tmcgiue.platform;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.leon.tmcgiue.DrawWatch;

import java.util.Collection;
import java.util.function.Supplier;

/**
 * The render pass that does nothing, given out while the world's draws are dropped (CommandEncoderMixin). It is used again for every pass, and is never closed.
 * /tmcgi missed counts the draws that would have been made (DrawWatch).
 * 1.21.11 PORT: RenderPass is an interface here (a class on 26.2), so this implements it and needs no device. It has no indirect and no multi draws yet.
 * PORTING SHEET: every method of com.mojang.blaze3d.systems.RenderPass.
 */
public final class NoRenderPass implements RenderPass {
    public static final NoRenderPass INSTANCE = new NoRenderPass();

    private NoRenderPass() {
    }

    @Override
    public void pushDebugGroup(Supplier<String> label) {
    }

    @Override
    public void popDebugGroup() {
    }

    @Override
    public void setPipeline(RenderPipeline pipeline) {
        DrawWatch.onPipeline(pipeline);
    }

    @Override
    public void bindTexture(String name, GpuTextureView textureView, GpuSampler sampler) {
    }

    @Override
    public void setUniform(String name, GpuBuffer value) {
    }

    @Override
    public void setUniform(String name, GpuBufferSlice value) {
    }

    @Override
    public void enableScissor(int x, int y, int width, int height) {
    }

    @Override
    public void disableScissor() {
    }

    @Override
    public void setVertexBuffer(int slot, GpuBuffer vertexBuffer) {
    }

    @Override
    public void setIndexBuffer(GpuBuffer indexBuffer, VertexFormat.IndexType indexType) {
    }

    @Override
    public void drawIndexed(int baseVertex, int firstIndex, int indexCount, int instanceCount) {
        DrawWatch.onDraw();
    }

    @Override
    public <T> void drawMultipleIndexed(Collection<RenderPass.Draw<T>> draws, GpuBuffer defaultIndexBuffer, VertexFormat.IndexType defaultIndexType,
                                        Collection<String> dynamicUniforms, T uniformArgument) {
        DrawWatch.onDraw();
    }

    @Override
    public void draw(int firstVertex, int vertexCount) {
        DrawWatch.onDraw();
    }

    @Override
    public void close() {
    }
}
