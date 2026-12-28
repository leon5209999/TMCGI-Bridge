package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    /** The renderer's window has the focus, not Minecraft's own, which sits out of the way: the input handlers ignore input without it. */
    @Inject(method = "isWindowActive()Z", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$windowActive(CallbackInfoReturnable<Boolean> cir) {
        if (TmcgiUeBridgeClient.rendererHasInput()) {
            cir.setReturnValue(true);
        }
    }

    /**
     * While the player uses the renderer's window, Minecraft's own window shows nothing: its frame is not presented (the interface goes to the renderer from the
     * render target, UiCapture). The window is out of sight, and the system does not take the frames of a window nobody sees: waiting for one ended Minecraft
     * ("5s timeout reached when waiting for VK semaphore"). Without a texture of the window, Minecraft skips the blit and the present itself.
     */
    @Redirect(method = "renderFrame(Z)V", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuSurface;configure(Lcom/mojang/renderpearl/api/device/GpuSurface$Configuration;)V"))
    private void tmcgiue$configureWindowSurface(com.mojang.renderpearl.api.device.GpuSurface surface, com.mojang.renderpearl.api.device.GpuSurface.Configuration configuration)
            throws com.mojang.renderpearl.api.device.SurfaceException {
        // Nor is its surface made again for a new size while the window is out of sight (it waited for frames the window never showed). It is made when the
        // renderer's window is gone: Minecraft's window gets its own size back then, and a new size asks for it.
        if (TmcgiUeBridgeClient.rendererWindow()) {
            if (!tmcgiue$configureSkipped) {
                tmcgiue$configureSkipped = true;
                TmcgiUeBridgeClient.LOGGER.info("Minecraft's window surface is left as it is while the renderer's window is used ({} x {})", configuration.width(), configuration.height());
            }
            return;
        }
        tmcgiue$configureSkipped = false;
        surface.configure(configuration);
    }

    @org.spongepowered.asm.mixin.Unique
    private boolean tmcgiue$configureSkipped;

    @org.spongepowered.asm.mixin.Shadow
    private boolean windowSurfaceNeedsReconfiguring;

    /** The renderer's window is gone and Minecraft's surface was left as it was: it is made again for the window as it is now. */
    @Inject(method = "renderFrame(Z)V", at = @At("HEAD"))
    private void tmcgiue$reconfigureAfterRendererWindow(boolean advanceGameTime, CallbackInfo ci) {
        if (tmcgiue$configureSkipped && !TmcgiUeBridgeClient.rendererWindow()) {
            windowSurfaceNeedsReconfiguring = true;
        }
    }

    @Redirect(method = "renderFrame(Z)V", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuSurface;acquireNextTexture()V"))
    private void tmcgiue$acquireWindowTexture(com.mojang.renderpearl.api.device.GpuSurface surface) throws com.mojang.renderpearl.api.device.SurfaceException {
        if (!TmcgiUeBridgeClient.rendererWindow()) {
            dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_TICK);
            surface.acquireNextTexture();
            dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_ACQUIRE);
        }
    }

    /** Before the frame's time (and with it the camera's place) is worked out. */
    @Inject(method = "runTick(Z)V", at = @At("HEAD"))
    private void tmcgiue$frameBegin(boolean advanceGameTime, CallbackInfo ci) {
        TmcgiUeBridgeClient.onFrameBegin();
    }
}
