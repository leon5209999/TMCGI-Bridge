package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft's window never has the focus while the player uses the renderer's window: Minecraft would pause the game for it every tick (pauseOnLostFocus), reopening
 * the pause menu as soon as it is closed, and lower its frame rate. 1.20.1 asks Minecraft.isWindowActive (26.3: Window.isFocused).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftFocusMixin {
    @Inject(method = "isWindowActive()Z", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$focused(CallbackInfoReturnable<Boolean> cir) {
        if (TmcgiUeBridgeClient.rendererHasInput()) {
            cir.setReturnValue(true);
        }
    }
}
