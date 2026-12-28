package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.systems.RenderPass;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft and the other mods run all their drawing code for the world, but the draw calls themselves are dropped (the picture is thrown away),
 * so the graphics card does no work for it. Only while TmcgiUeBridgeClient.discardDraws is set, which GameRendererMixin does around the drawing of the world.
 * PORTING SHEET: the draw methods of the render pass (com.mojang.blaze3d.systems.RenderPass in 26.2, FrontendRenderPass from 26.3 on).
 */
@Mixin(RenderPass.class)
public abstract class RenderPassMixin {
    @Inject(method = {
        "draw(IIII)V",
        "drawIndexed(IIIII)V",
        "multiDraw(Ljava/nio/IntBuffer;III)V",
        "multiDraw(Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;I)V",
        "multiDrawIndexed(Ljava/nio/IntBuffer;III)V",
        "multiDrawIndexed(Lorg/lwjgl/PointerBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;I)V",
        "drawIndirect(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;I)V",
        "drawIndexedIndirect(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;I)V",
        "drawMultipleIndexed"
    }, at = @At("HEAD"), cancellable = true)
    private void tmcgiue$dropDraw(CallbackInfo ci) {
        if (TmcgiUeBridgeClient.discardDraws) {
            ci.cancel();
        }
    }
}
