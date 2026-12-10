package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import dev.leon.tmcgiue.UeInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.20.1: one grabOrReleaseMouse for both (26.3: grabMouse and releaseMouse), and isKeyDown takes the window. */
@Mixin(InputConstants.class)
public abstract class InputConstantsMixin {
    /** The renderer's window holds the mouse, Minecraft's must not take it from there. */
    @Inject(method = "grabOrReleaseMouse(JIDD)V", at = @At("HEAD"), cancellable = true)
    private static void tmcgiue$grab(long window, int mode, double x, double y, CallbackInfo ci) {
        if (TmcgiUeBridgeClient.rendererHasInput()) {
            ci.cancel();
        }
    }

    /** Where Minecraft asks the keyboard directly, the answer is what the renderer's window holds down. */
    @Inject(method = "isKeyDown(JI)Z", at = @At("HEAD"), cancellable = true)
    private static void tmcgiue$keyDown(long window, int key, CallbackInfoReturnable<Boolean> cir) {
        if (TmcgiUeBridgeClient.rendererHasInput()) {
            cir.setReturnValue(UeInput.isKeyDown(key));
        }
    }
}
