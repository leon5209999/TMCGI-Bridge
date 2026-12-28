package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.opengl.GlRenderPass;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft and the other mods run all their drawing code for the world, but the draw calls themselves are dropped (the picture is thrown away),
 * so the graphics card does no work for it. Only while TmcgiUeBridgeClient.discardDraws is set, which GameRendererMixin does around the drawing of the world.
 * PORTING SHEET: the draw methods of the render pass. 1.21.11 PORT: RenderPass is an interface here, OpenGL's GlRenderPass is the only one Minecraft makes
 * (26.2: the class com.mojang.blaze3d.systems.RenderPass).
 */
@Mixin(GlRenderPass.class)
public abstract class RenderPassMixin {
    @Inject(method = {"draw(II)V", "drawIndexed(IIII)V", "drawMultipleIndexed"}, at = @At("HEAD"), cancellable = true)
    private void tmcgiue$dropDraw(CallbackInfo ci) {
        if (TmcgiUeBridgeClient.discardDraws) {
            ci.cancel();
        }
    }
}
