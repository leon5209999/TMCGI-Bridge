package dev.leon.tmcgiue.mixin;

import com.mojang.renderpearl.frontend.FrontendRenderPass;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft and the other mods run all their drawing code for the world, but the draw calls themselves are dropped (the picture is thrown away),
 * so the graphics card does no work for it. Only while TmcgiUeBridgeClient.discardDraws is set, which GameRendererMixin does around the drawing of the world.
 * PORTING SHEET: the draw methods of the render pass (FrontendRenderPass in 26.x; older versions draw through the GL/Blaze3D classes).
 */
@Mixin(FrontendRenderPass.class)
public abstract class FrontendRenderPassMixin {
    @Inject(method = {"draw", "drawIndexed", "multiDraw", "multiDrawIndexed", "drawIndirect", "drawIndexedIndirect", "drawMultipleIndexed"}, at = @At("HEAD"), cancellable = true)
    private void tmcgiue$dropDraw(CallbackInfo ci) {
        if (TmcgiUeBridgeClient.discardDraws) {
            ci.cancel();
        }
    }
}
