package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.2 PORT: the water overlay is left out while GameRendererMixin draws the screen effects over the renderer's picture. From 26.3 on it is a part of the player's
 * render state, which is taken out there.
 */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
    @Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
    private static void tmcgiue$noWater(CallbackInfo ci) {
        if (TmcgiUeBridgeClient.skipWaterOverlay) {
            ci.cancel();
        }
    }
}
