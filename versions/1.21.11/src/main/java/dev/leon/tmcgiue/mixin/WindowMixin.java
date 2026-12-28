package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.TracyFrameCapture;
import com.mojang.blaze3d.platform.Window;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the player uses the renderer's window, Minecraft's fullscreen setting (the F11 key, the video settings) is for that window (RendererWindow sends it), and
 * Minecraft's own window stays a window: one that is fullscreen leaves it once, and goes back to it when the renderer's window is gone.
 * 1.21.11: "fullscreen" is what was asked for and "actuallyFullscreen" what the window is; updateDisplay calls updateFullscreen when they differ (26.3:
 * fullscreenRequested, fullscreen and updateFullscreenIfChanged). Focus: MinecraftMixin (1.21.11 asks Minecraft.isWindowActive).
 */
@Mixin(Window.class)
public abstract class WindowMixin {
    @Shadow
    private boolean fullscreen;
    @Shadow
    private boolean actuallyFullscreen;

    /** The window was made a window for the renderer's: it stays one until the renderer's window is gone. */
    @Unique
    private boolean tmcgiue$held;

    /** A window that is fullscreen when the renderer's window comes: updateDisplay is made to see a change, which leaves fullscreen below. */
    @Inject(method = "updateDisplay", at = @At("HEAD"))
    private void tmcgiue$leaveFullscreen(CallbackInfo ci) {
        if (TmcgiUeBridgeClient.rendererHasInput() && !tmcgiue$held && actuallyFullscreen && fullscreen) {
            actuallyFullscreen = false;
        }
    }

    @Redirect(method = "updateDisplay", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;updateFullscreen(ZLcom/mojang/blaze3d/TracyFrameCapture;)V"))
    private void tmcgiue$holdWindowed(Window window, boolean vsync, TracyFrameCapture tracy) {
        if (!TmcgiUeBridgeClient.rendererHasInput()) {
            tmcgiue$held = false;
            ((WindowInvoker) (Object) window).tmcgiue$updateFullscreen(vsync, tracy);
            return;
        }
        boolean requested = fullscreen;
        if (!tmcgiue$held) {
            // Out of fullscreen once, keeping what the player asked for.
            tmcgiue$held = true;
            fullscreen = false;
            ((WindowInvoker) (Object) window).tmcgiue$updateFullscreen(vsync, tracy);
            fullscreen = requested;
        }
        // The window stays a window: what it is, not what was asked for.
        actuallyFullscreen = false;
    }
}
