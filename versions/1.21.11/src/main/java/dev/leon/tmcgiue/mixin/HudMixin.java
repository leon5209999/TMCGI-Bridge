package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The whole HUD (what other mods draw with it included) and the debug screen are left out while the exposure view shows the renderer's bare picture.
 * 1.21.11 PORT: the HUD is Gui.render and Gui.renderDebugOverlay (26.2: Hud.extractRenderState and extractDebugOverlay).
 */
@Mixin(Gui.class)
public abstract class HudMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$bareWorldPicture(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (TmcgiUeBridgeClient.hudHidden()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderDebugOverlay", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$noDebugScreen(GuiGraphics graphics, CallbackInfo ci) {
        if (TmcgiUeBridgeClient.hudHidden()) {
            ci.cancel();
        }
    }
}
