package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1 PORT: only the frame's start. 26.3's surface handling (GpuSurface.configure and acquireNextTexture skipped while the renderer's window is used) has no
 * counterpart: 1.20.1 presents with OpenGL (glfwSwapBuffers), which does not wait for a window nobody sees. isWindowActive is MinecraftFocusMixin.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    /** Before the frame's time (and with it the camera's place) is worked out. */
    @Inject(method = "runTick(Z)V", at = @At("HEAD"))
    private void tmcgiue$frameBegin(boolean advanceGameTime, CallbackInfo ci) {
        TmcgiUeBridgeClient.onFrameBegin();
    }
}
