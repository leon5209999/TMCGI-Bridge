package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.ScreenManager;
import com.mojang.blaze3d.platform.VideoMode;
import com.mojang.blaze3d.platform.Window;
import dev.leon.tmcgiue.MacActivity;
import dev.leon.tmcgiue.BorderlessWindowAccess;
import dev.leon.tmcgiue.TmcgiSettings;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.21.11 PORT: a borderless fullscreen, which 26.3 has and 1.21.11 has not (its fullscreen puts the window on the monitor, exclusive, and on macOS in a Space of its
 * own). The renderer's window (RendererWindow, the overlay) can lie over a borderless window only. In the Unreal Engine window mode (TmcgiSettings.ueWindow) Minecraft's
 * fullscreen is borderless: the window loses its decorations and covers the monitor it is on, at the monitor's own video mode; on macOS the menu bar and the Dock hide
 * while Minecraft is in front. In the Minecraft window mode the fullscreen is 1.21.11's own exclusive one. RendererWindow.applyWindowMode switches between them when
 * the renderer starts in a mode. Out of fullscreen, the window gets its decorations and its last windowed place back.
 * PORTING SHEET: Window.setMode (all of 1.21.11's mode changes go through it, also the one in the constructor), the window created on the monitor in the constructor.
 */
@Mixin(Window.class)
public abstract class BorderlessWindowMixin implements BorderlessWindowAccess {
    @Shadow
    @Final
    private long handle;
    @Shadow
    @Final
    private ScreenManager screenManager;
    @Shadow
    private boolean fullscreen;
    @Shadow
    private int windowedX;
    @Shadow
    private int windowedY;
    @Shadow
    private int windowedWidth;
    @Shadow
    private int windowedHeight;
    @Shadow
    private int x;
    @Shadow
    private int y;
    @Shadow
    private int width;
    @Shadow
    private int height;

    /** The window is the borderless fullscreen now. */
    @Unique
    private boolean tmcgiue$borderless;

    /** RendererWindow.applyWindowMode: whether the window is the borderless fullscreen now. */
    @Unique
    public boolean tmcgiue$isBorderless() {
        return tmcgiue$borderless;
    }

    /** A window that starts in fullscreen is made as a window (not on the monitor) when it will be borderless: setMode makes it so right after. */
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J", remap = false), index = 3)
    private long tmcgiue$createAsWindow(long monitor) {
        return fullscreen && TmcgiSettings.ueWindowSetting() ? 0L : monitor;
    }

    @Inject(method = "setMode", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$borderless(CallbackInfo ci) {
        boolean wanted = fullscreen && TmcgiSettings.ueWindowSetting();
        if (!wanted) {
            if (tmcgiue$borderless) {
                // Back to a window or on to the exclusive fullscreen: Minecraft's own setMode does it from the window that was before the borderless one (it keeps the
                // windowed place only when it leaves a window, and the borderless one is a window to it).
                tmcgiue$borderless = false;
                GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
                MacActivity.autoHideMenuBar(false);
                x = windowedX;
                y = windowedY;
                width = windowedWidth;
                height = windowedHeight;
                GLFW.glfwSetWindowMonitor(handle, 0L, x, y, width, height, -1);
            }
            return;
        }
        Monitor monitor = screenManager.findBestMonitor((Window) (Object) this);
        if (monitor == null) {
            TmcgiUeBridgeClient.LOGGER.warn("No monitor found for the borderless fullscreen: the window stays as it is");
            fullscreen = false;
            ci.cancel();
            return;
        }
        boolean onMonitor = GLFW.glfwGetWindowMonitor(handle) != 0L;
        if (!tmcgiue$borderless && !onMonitor) {
            // Leaving a window: its place comes back when the fullscreen ends.
            windowedX = x;
            windowedY = y;
            windowedWidth = width;
            windowedHeight = height;
        }
        VideoMode mode = monitor.getCurrentMode();
        x = monitor.getX();
        y = monitor.getY();
        width = mode.getWidth();
        height = mode.getHeight();
        GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
        GLFW.glfwSetWindowMonitor(handle, 0L, x, y, width, height, -1);
        MacActivity.autoHideMenuBar(true);
        if (!tmcgiue$borderless) {
            TmcgiUeBridgeClient.LOGGER.info("Borderless fullscreen: {} x {} at {}, {}", width, height, x, y);
        }
        tmcgiue$borderless = true;
        ci.cancel();
    }
}
