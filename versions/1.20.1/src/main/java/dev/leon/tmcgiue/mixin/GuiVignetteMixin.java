package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1 PORT: where the renderer's window shows the world, the interface is read back on a transparent background (UiCapture). 1.20.1's vignette (Fancy graphics)
 * darkens what is under it with blendFuncSeparate(ZERO, ONE_MINUS_SRC_COLOR, ONE, ZERO), which writes an alpha of 1 over the whole screen: the interface came out
 * black and covered the world, which showed only through the half-transparent slots of the hotbar. It is left out then (26.3's vignette keeps the alpha).
 */
@Mixin(Gui.class)
public abstract class GuiVignetteMixin {
    @Inject(method = "renderVignette", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$noVignetteOverWorld(GuiGraphics graphics, Entity entity, CallbackInfo ci) {
        if (TmcgiUeBridgeClient.overlayActive()) {
            ci.cancel();
        }
    }
}
