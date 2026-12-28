package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The water overlay is left out while GameRendererMixin draws the screen effects over the renderer's picture. 1.21.11 PORT: renderWater (26.2: submitWater). */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
    @Inject(method = "renderWater", at = @At("HEAD"), cancellable = true)
    private static void tmcgiue$noWater(CallbackInfo ci) {
        if (TmcgiUeBridgeClient.skipWaterOverlay) {
            ci.cancel();
        }
    }
}
