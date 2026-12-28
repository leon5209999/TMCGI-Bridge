package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.21.11 PORT: 26.2's surface handling (GpuSurface.configure and acquireNextTexture skipped while the renderer's window is used) has no counterpart: 1.21.11
 * presents with OpenGL (glfwSwapBuffers), which does not wait for a window nobody sees. The focus is asked with isWindowActive only (26.2: Window.isFocused too).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    /**
     * The renderer's window has the focus, not Minecraft's own: the input handlers ignore input without it, and Minecraft would pause the game for it every tick
     * (pauseOnLostFocus), reopening the pause menu as soon as it is closed, and lower its frame rate.
     */
    @Inject(method = "isWindowActive()Z", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$windowActive(CallbackInfoReturnable<Boolean> cir) {
        if (TmcgiUeBridgeClient.rendererHasInput()) {
            cir.setReturnValue(true);
        }
    }

    /** Before the frame's time (and with it the camera's place) is worked out. */
    @Inject(method = "runTick(Z)V", at = @At("HEAD"))
    private void tmcgiue$frameBegin(boolean advanceGameTime, CallbackInfo ci) {
        TmcgiUeBridgeClient.onFrameBegin();
    }
}
