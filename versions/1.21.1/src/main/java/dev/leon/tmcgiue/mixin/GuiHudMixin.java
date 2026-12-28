package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The whole HUD (the debug screen and what other mods draw with it included) is left out while the exposure view shows the renderer's bare picture. */
@Mixin(Gui.class)
public abstract class GuiHudMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$bareWorldPicture(GuiGraphics graphics, net.minecraft.client.DeltaTracker deltaTracker, CallbackInfo ci) {
        if (TmcgiUeBridgeClient.hudHidden()) {
            ci.cancel();
        }
    }
}
