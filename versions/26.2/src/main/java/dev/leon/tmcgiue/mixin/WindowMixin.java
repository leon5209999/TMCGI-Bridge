package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While the player uses the renderer's window, Minecraft's fullscreen setting (the F11 key, the video settings) is for that window (RendererWindow sends it), and
 * Minecraft's own window stays a window: one that is fullscreen leaves it once, and goes back to it when the renderer's window is gone.
 */
@Mixin(Window.class)
public abstract class WindowMixin {
    /** What the player asked for (26.3: fullscreenRequested). */
    @Shadow
    private boolean fullscreen;
    /** What the window is (26.3: fullscreen). */
    @Shadow
    private boolean actuallyFullscreen;

    @Unique
    private boolean tmcgiue$held;
    @Unique
    private boolean tmcgiue$requested;

    /**
     * Minecraft's window never has the focus while the player uses the renderer's window: Minecraft would pause the game for it every tick (pauseOnLostFocus),
     * reopening the pause menu as soon as it is closed, and lower its frame rate.
     */
    @Inject(method = "isFocused()Z", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$focused(CallbackInfoReturnable<Boolean> cir) {
        if (TmcgiUeBridgeClient.rendererHasInput()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "updateFullscreenIfChanged()V", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$holdWindowed(CallbackInfo ci) {
        // The overlay lies over Minecraft's own (borderless) fullscreen: it is not held back then.
        if (!TmcgiUeBridgeClient.rendererHasInput()) {
            return;
        }
        if (!actuallyFullscreen) {
            ci.cancel();
            return;
        }
        // Out of fullscreen, keeping what the player asked for.
        tmcgiue$held = true;
        tmcgiue$requested = fullscreen;
        fullscreen = false;
    }

    @Inject(method = "updateFullscreenIfChanged()V", at = @At("TAIL"))
    private void tmcgiue$restoreRequest(CallbackInfo ci) {
        if (tmcgiue$held) {
            tmcgiue$held = false;
            fullscreen = tmcgiue$requested;
        }
    }
}
