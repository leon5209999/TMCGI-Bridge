package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1 PORT of 26.3's FrontendRenderPassMixin and FrontendCommandEncoderMixin: Minecraft and the other mods run all their drawing code for the world, but the draw calls
 * are dropped (the picture is thrown away), so the graphics card does no work for it. Only while TmcgiUeBridgeClient.discardDraws is set (GameRendererMixin, around
 * renderLevel). On 1.20.1 every draw of the world goes through VertexBuffer: the sections' buffers, the sky's, and BufferUploader's for the immediate buffers (entities,
 * particles, block entities); the vertices are still uploaded and their buffers freed. A mod that calls OpenGL itself is not stopped.
 */
@Mixin(VertexBuffer.class)
public abstract class VertexBufferMixin {
    @Inject(method = {"draw()V", "drawWithShader"}, at = @At("HEAD"), cancellable = true)
    private void tmcgiue$dropDraw(CallbackInfo ci) {
        if (TmcgiUeBridgeClient.discardDraws) {
            // /tmcgi missed counts the draws that would have been made (DrawWatch).
            dev.leon.tmcgiue.DrawWatch.onPassCall("draw", null);
            ci.cancel();
        }
    }
}
