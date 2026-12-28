package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.screens.WinScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 1.21.1 PORT: the vignette over the end poem and the credits (renderVignette) darkens what is under it with blendFunc(ZERO, ONE_MINUS_SRC_COLOR), for the alpha too. Its texture
 * is opaque, so the whole screen got an alpha of 0: where the renderer's window shows the interface (UiCapture) the background was gone and the world showed through.
 * The colours are darkened as before and the alpha is kept, as 26.3's vignette does.
 */
@Mixin(WinScreen.class)
public abstract class WinScreenMixin {
    @Redirect(method = "renderVignette(Lnet/minecraft/client/gui/GuiGraphics;)V",
        at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;blendFunc(Lcom/mojang/blaze3d/platform/GlStateManager$SourceFactor;Lcom/mojang/blaze3d/platform/GlStateManager$DestFactor;)V"),
        require = 0)
    private void tmcgiue$keepAlpha(GlStateManager.SourceFactor source, GlStateManager.DestFactor destination) {
        RenderSystem.blendFuncSeparate(source, destination, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
    }
}
