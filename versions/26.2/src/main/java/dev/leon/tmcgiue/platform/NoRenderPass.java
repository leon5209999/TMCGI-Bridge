package dev.leon.tmcgiue.platform;

import com.mojang.blaze3d.IndexType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.GpuDeviceBackend;
import com.mojang.blaze3d.systems.GpuQueryPool;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.leon.tmcgiue.DrawWatch;
import org.lwjgl.PointerBuffer;

import java.nio.IntBuffer;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

/**
 * The render pass that does nothing, given out while the world's draws are dropped (CommandEncoderMixin). It is used again for every pass, and is never closed.
 * /tmcgi missed counts the draws that would have been made (DrawWatch).
 * PORTING SHEET: 26.2's RenderPass is a class (an interface from 26.3 on, where a proxy does this): every public method of it is overridden here. One that is missed
 * would reach the card through a backend that is not there.
 */
public final class NoRenderPass extends RenderPass {
    private static NoRenderPass last;
    private static GpuDeviceBackend lastDevice;

    private NoRenderPass(GpuDeviceBackend device) {
        super(null, device, List.of(), () -> { }, null);
    }

    /** Render thread. */
    public static NoRenderPass of(GpuDeviceBackend device) {
        if (last == null || lastDevice != device) {
            last = new NoRenderPass(device);
            lastDevice = device;
        }
        return last;
    }

    @Override
    public void pushDebugGroup(Supplier<String> label) {
    }

    @Override
    public void popDebugGroup() {
    }

    @Override
    public void writeTimestamp(GpuQueryPool pool, int index) {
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
    public void setVertexBuffer(int slot, GpuBufferSlice vertexBuffer) {
    }

    @Override
    public void setIndexBuffer(GpuBuffer indexBuffer, IndexType indexType) {
    }

    @Override
    public void drawIndexed(int indexCount, int instanceCount, int firstIndex, int vertexOffset, int firstInstance) {
        DrawWatch.onDraw();
    }

    @Override
    public void multiDrawIndexed(IntBuffer drawParameters, int instanceCount, int firstInstance, int drawCount) {
        DrawWatch.onDraw();
    }

    @Override
    public void multiDrawIndexed(PointerBuffer firstIndexOffsets, IntBuffer indexCounts, IntBuffer vertexOffsets, int drawCount) {
        DrawWatch.onDraw();
    }

    @Override
    public void drawIndexedIndirect(GpuBufferSlice commands, int drawCount) {
        DrawWatch.onDraw();
    }

    @Override
    public <T> void drawMultipleIndexed(Collection<RenderPass.Draw<T>> draws, GpuBuffer defaultIndexBuffer, IndexType defaultIndexType, Collection<String> dynamicUniforms,
                                        T uniformArgument) {
        DrawWatch.onDraw();
    }

    @Override
    public void draw(int vertexCount, int instanceCount, int firstVertex, int firstInstance) {
        DrawWatch.onDraw();
    }

    @Override
    public void multiDraw(IntBuffer drawParameters, int instanceCount, int firstInstance, int drawCount) {
        DrawWatch.onDraw();
    }

    @Override
    public void multiDraw(IntBuffer firstVertices, IntBuffer vertexCounts, int drawCount) {
        DrawWatch.onDraw();
    }

    @Override
    public void drawIndirect(GpuBufferSlice commands, int drawCount) {
        DrawWatch.onDraw();
    }

    @Override
    public void close() {
    }
}
