package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import dev.leon.tmcgiue.core.Platform;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeCocoa;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;

/**
 * The renderer's window is used in worlds only: outside of them (the title screen, the world list, the menus of a server), Minecraft's own window shows them, in
 * front, and the renderer's window waits minimized. When a world is entered, the renderer's window is brought to the front (WINDOW_FRONT 1); when it is left,
 * it minimizes itself (WINDOW_FRONT 0: the system does not let Minecraft, in the background, take the focus from it) and Minecraft's window is in front.
 *
 * While the player uses the renderer's window (TmcgiSettings.ueWindow), Minecraft's own window stays open but out of sight: Minecraft keeps drawing its interface in
 * it (UiCapture sends it), so it must not be minimized or hidden, which stops the graphics card from taking its frames. It is made fully transparent, not focusable
 * and borderless, and is kept at the size of the renderer's window, so that the interface is drawn at the size it is shown. Its fullscreen setting goes to the
 * renderer's window (WindowMixin), and so do its text fields (the system's input method opens in the window the player types in). Everything is put back when the
 * renderer's window goes. Render thread only.
 *
 * As an overlay (the renderer was started with -TMCGIOverlay, which RendererLauncher always does for its own window), none of that: Minecraft's window stays as it is, keeps the focus and reads
 * the keyboard and the mouse itself, and the renderer's window lies over it, shown in worlds and hidden outside them. Minecraft says
 * where its window is and whether it has the focus (OVERLAY, sendOverlay). Only over Minecraft's own borderless fullscreen (borderlessFullscreen): a window, or an
 * exclusive fullscreen, makes the game go back to Minecraft's window, and the renderer is started again for it (checkOverlayFullscreen).
 *
 * 1.20.1: GLFW windows (26.3: SDL). Minecraft 1.20.1's own fullscreen is exclusive: TMCGI gives it a borderless one (BorderlessWindowMixin, with TMCGI's
 * Exclusive Fullscreen setting in place of 26.3's). It has no text input area for the system's input method: in the overlay Minecraft's window keeps the keyboard.
 */
final class RendererWindow {
    private static boolean active;
    /** This time the renderer's window is an overlay (see the class comment). */
    private static boolean overlay;
    /** The last OVERLAY frame sent, on connection overlayEpoch. */
    private static final int[] OVERLAY_SENT = new int[5];
    private static long overlayHandleSent;
    private static int overlayEpoch = -1;
    /** Minecraft's native window (HWND, window number) for the SDL window it was read from. */
    private static long nativeFor;
    private static long nativeHandle;
    /** The renderer was asked to start again for Minecraft's window (checkOverlayFullscreen), once. */
    private static boolean fallingBack;
    private static int savedWidth;
    private static int savedHeight;
    private static int sizedWidth;
    private static int sizedHeight;
    private static int fullscreenSent = -1;
    private static int fullscreenEpoch = -1;
    private static boolean textSent;
    private static final float[] TEXT_AREA = new float[4];
    private static int textEpoch = -1;
    /** The connection whose renderer window Minecraft's window was last brought in front of. */
    private static int frontEpoch = -1;

    private RendererWindow() {
    }

    static boolean active() {
        return active;
    }

    /** The renderer's window takes the keyboard and the mouse and sends them over (UeInput): not as an overlay, where Minecraft's own window keeps them. */
    static boolean hasInput() {
        return active && !overlay;
    }

    /** Each frame, before the interface is captured. */
    static void update(BridgeConnection connection) {
        boolean rendererWindow = connection != null && connection.isConnected() && connection.rendererWidth() > 0 && connection.rendererHeight() > 0;
        boolean wanted = rendererWindow && Minecraft.getInstance().level != null;
        Window window = Minecraft.getInstance().getWindow();
        if (wanted != active) {
            if (wanted) {
                overlay = RendererLauncher.launchedOverlay();
                enter(window);
                if (!overlay) {
                    connection.sendUrgent(BridgeProtocol.windowFront(true));
                }
            } else {
                boolean wasOverlay = overlay;
                leave(window);
                if (rendererWindow && !wasOverlay) {
                    // The renderer's window has the focus, and the system does not let Minecraft (in the background) take it: the renderer's window goes
                    // out of the way itself, and Minecraft's, just behind it, is in front again.
                    connection.sendUrgent(BridgeProtocol.windowFront(false));
                }
            }
        }
        if (RendererLauncher.launchedOverlay()) {
            checkOverlayFullscreen();
        } else {
            fallingBack = false;
        }
        if (rendererWindow && RendererLauncher.launchedOverlay()) {
            sendOverlay(connection, window, active);
        }
        if (!active) {
            // A renderer window that has just opened covers Minecraft's: Minecraft's comes back in front, once for each connection.
            if (rendererWindow && connection.epoch() != frontEpoch) {
                frontEpoch = connection.epoch();
                bringToFront(window);
                connection.sendUrgent(BridgeProtocol.windowFront(false));
            }
            return;
        }
        frontEpoch = connection.epoch();
        if (overlay) {
            // The overlay follows Minecraft's window: Minecraft's window does not follow the renderer's size, and its fullscreen is its own.
            return;
        }
        // Minecraft leaves fullscreen first (WindowMixin): a fullscreen window takes the size of its screen.
        if (!((dev.leon.tmcgiue.mixin.WindowAccessor) (Object) window).tmcgiue$fullscreen()) {
            resize(window, connection.rendererWidth(), connection.rendererHeight());
        }
        boolean fullscreen = ((dev.leon.tmcgiue.mixin.WindowAccessor) (Object) window).tmcgiue$fullscreenRequested();
        if ((fullscreen ? 1 : 0) != fullscreenSent || connection.epoch() != fullscreenEpoch) {
            fullscreenSent = fullscreen ? 1 : 0;
            fullscreenEpoch = connection.epoch();
            connection.sendUrgent(BridgeProtocol.windowMode(fullscreen));
        }
        sendTextInput(connection, window);
    }

    private static void enter(Window window) {
        active = true;
        MacActivity.begin();
        if (overlay) {
            // Minecraft's window stays as it is, with the focus and the mouse: the renderer's window lies over it.
            TmcgiUeBridgeClient.LOGGER.info("The renderer's window lies over Minecraft's: Minecraft's window keeps the keyboard and the mouse");
            return;
        }
        long handle = window.getWindow();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            GLFW.glfwGetWindowSize(handle, width, height);
            savedWidth = width.get(0);
            savedHeight = height.get(0);
        }
        sizedWidth = 0;
        sizedHeight = 0;
        fullscreenSent = -1;
        textSent = false;
        textEpoch = -1;
        GLFW.glfwSetWindowOpacity(handle, 0.0f);
        // A window with a title bar is kept inside the screen (macOS), and the renderer's fullscreen window is as big as the screen.
        GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
        // Minecraft may hold the mouse already (the renderer's window came while the player was in the world): it is the renderer's window that holds it now, and
        // Minecraft's grab and release do not reach its own window any more (InputConstantsMixin).
        GLFW.glfwSetInputMode(handle, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        TmcgiUeBridgeClient.LOGGER.info("The renderer's window is the one the player uses: Minecraft's window is kept out of sight");
    }

    private static void leave(Window window) {
        active = false;
        MacActivity.end();
        if (overlay) {
            overlay = false;
            TmcgiUeBridgeClient.LOGGER.info("The renderer's overlay is hidden: Minecraft's window shows its menus");
            return;
        }
        long handle = window.getWindow();
        GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
        // Minecraft goes back to fullscreen by itself if it was (WindowMixin no longer holds it).
        if (savedWidth > 0 && savedHeight > 0 && !((dev.leon.tmcgiue.mixin.WindowAccessor) (Object) window).tmcgiue$fullscreen()) {
            GLFW.glfwSetWindowSize(handle, savedWidth, savedHeight);
        }
        GLFW.glfwSetWindowOpacity(handle, 1.0f);
        // Its window holds the mouse again as Minecraft thinks it does: its grabs and releases while the renderer's window was used did not reach it, and a mouse
        // that was left held hides the pointer on the title screen.
        GLFW.glfwSetInputMode(handle, GLFW.GLFW_CURSOR, Minecraft.getInstance().mouseHandler.isMouseGrabbed() ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL);
        bringToFront(window);
        TmcgiUeBridgeClient.LOGGER.info("The renderer's window is gone: Minecraft's window is shown again");
    }

    private static void bringToFront(Window window) {
        // macOS lets an app take the focus from another only when it asks to be activated.
        MacActivity.activateApp();
        GLFW.glfwFocusWindow(window.getWindow());
    }

    /** The renderer's window size is in pixels, GLFW's window size in screen coordinates (points on a Retina screen). */
    private static void resize(Window window, int width, int height) {
        if (width == sizedWidth && height == sizedHeight) {
            // Asked for already: the window may be slower than one frame to follow, or the screen holds it smaller. Asking again each frame would fight it.
            return;
        }
        sizedWidth = width;
        sizedHeight = height;
        float density;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer points = stack.mallocInt(1);
            IntBuffer pixels = stack.mallocInt(1);
            GLFW.glfwGetWindowSize(window.getWindow(), points, null);
            GLFW.glfwGetFramebufferSize(window.getWindow(), pixels, null);
            density = points.get(0) > 0 ? Math.max(pixels.get(0) / (float) points.get(0), 0.01f) : 1.0f;
        }
        GLFW.glfwSetWindowSize(window.getWindow(), Math.max(1, Math.round(width / density)), Math.max(1, Math.round(height / density)));
    }

    /** 1.20.1 has no text input area for the system's input method (26.3: TextInputManager): the renderer's window keeps its own off. */
    private static void sendTextInput(BridgeConnection connection, Window window) {
        if (!textSent && connection.epoch() == textEpoch) {
            return;
        }
        textSent = false;
        textEpoch = connection.epoch();
        connection.sendUrgent(BridgeProtocol.textInput(false, 0, 0, 0, 0));
    }

    /** Where Minecraft's window is and whether it has the focus, for the overlay: sent when it changed, and once on each connection. shown: in a world. */
    private static void sendOverlay(BridgeConnection connection, Window window, boolean shown) {
        long handle = window.getWindow();
        boolean focused = GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_FOCUSED) != 0;
        boolean minimized = GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_ICONIFIED) != 0 || GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_VISIBLE) == 0;
        int state = (shown ? BridgeProtocol.OVERLAY_SHOWN : 0) | (focused ? BridgeProtocol.OVERLAY_FOCUSED : 0) | (minimized ? BridgeProtocol.OVERLAY_MINIMIZED : 0);
        int x;
        int y;
        int width;
        int height;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer a = stack.mallocInt(1);
            IntBuffer b = stack.mallocInt(1);
            GLFW.glfwGetWindowPos(handle, a, b);
            x = a.get(0);
            y = b.get(0);
            GLFW.glfwGetWindowSize(handle, a, b);
            width = a.get(0);
            height = b.get(0);
        }
        long nativeWindow = nativeWindow(handle);
        if (connection.epoch() == overlayEpoch && nativeWindow == overlayHandleSent && OVERLAY_SENT[0] == state && OVERLAY_SENT[1] == x && OVERLAY_SENT[2] == y
            && OVERLAY_SENT[3] == width && OVERLAY_SENT[4] == height) {
            return;
        }
        overlayEpoch = connection.epoch();
        overlayHandleSent = nativeWindow;
        OVERLAY_SENT[0] = state;
        OVERLAY_SENT[1] = x;
        OVERLAY_SENT[2] = y;
        OVERLAY_SENT[3] = width;
        OVERLAY_SENT[4] = height;
        connection.sendUrgent(BridgeProtocol.overlay(state, nativeWindow, x, y, width, height));
    }

    /** Minecraft's window as the system knows it: its HWND on Windows, its window number on macOS (0 when not known). Read once per SDL window. */
    private static long nativeWindow(long handle) {
        if (handle == nativeFor) {
            return nativeHandle;
        }
        nativeFor = handle;
        nativeHandle = 0;
        try {
            if (Platform.current() == Platform.WINDOWS) {
                nativeHandle = GLFWNativeWin32.glfwGetWin32Window(handle);
            } else if (Platform.current() == Platform.MAC) {
                nativeHandle = MacActivity.windowNumber(GLFWNativeCocoa.glfwGetCocoaWindow(handle));
            }
        } catch (RuntimeException | LinkageError e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot read Minecraft's native window for the overlay: {}", e.toString());
        }
        TmcgiUeBridgeClient.LOGGER.info("Minecraft's native window for the overlay: {}", Long.toHexString(nativeHandle));
        return nativeHandle;
    }

    /**
     * Minecraft is in borderless fullscreen, or asked to be: its fullscreen setting is on and exclusive fullscreen off (Minecraft's video settings). What the player
     * asked for counts, not what the window is right now, which takes a moment to follow. Any thread (only reads).
     */
    static boolean borderlessFullscreen() {
        Minecraft minecraft = Minecraft.getInstance();
        Window window = minecraft != null ? minecraft.getWindow() : null;
        if (window == null) {
            // Not known yet (Minecraft is starting): the renderer's window is tried, and checked once there is one.
            return true;
        }
        // 1.20.1: Minecraft's own fullscreen is exclusive; TMCGI makes it borderless unless its Exclusive Fullscreen setting is on (BorderlessWindowMixin).
        // 1.20.1: Minecraft's fullscreen is borderless in the Unreal Engine window mode (BorderlessWindowMixin), so its fullscreen setting is all that counts here.
        return ((dev.leon.tmcgiue.mixin.WindowAccessor) (Object) window).tmcgiue$fullscreenRequested();
    }

    /**
     * 1.20.1 PORT: the window follows the mode the renderer starts in (RendererLauncher.launch). For the renderer's window Minecraft goes into fullscreen, which is
     * borderless then (BorderlessWindowMixin); 26.3 cannot do this, the player sets Fullscreen and Exclusive Fullscreen in Minecraft's video settings. For Minecraft's
     * window a borderless fullscreen turns back into 1.20.1's exclusive one. Render thread.
     */
    static void applyWindowMode() {
        Minecraft minecraft = Minecraft.getInstance();
        Window window = minecraft != null ? minecraft.getWindow() : null;
        if (window == null) {
            return;
        }
        boolean borderless = ((BorderlessWindowAccess) (Object) window).tmcgiue$isBorderless();
        if (TmcgiSettings.ueWindow && !window.isFullscreen()) {
            // Minecraft's own option: it toggles the window (borderless, as the mode says) and is saved in options.txt.
            minecraft.options.fullscreen().set(true);
            minecraft.options.save();
            TmcgiUeBridgeClient.LOGGER.info("Borderless fullscreen turned on for the renderer's window");
        } else if (window.isFullscreen() && borderless != TmcgiSettings.ueWindow) {
            ((dev.leon.tmcgiue.mixin.WindowInvoker) (Object) window).tmcgiue$setMode();
            minecraft.resizeDisplay();
            TmcgiUeBridgeClient.LOGGER.info("Fullscreen is {} now", TmcgiSettings.ueWindow ? "borderless" : "exclusive");
        }
    }

    /**
     * The renderer's window runs and Minecraft left borderless fullscreen (into a window, or exclusive fullscreen): the game goes back to Minecraft's window, the setting
     * is changed, and the renderer starts again for it. Once.
     */
    private static void checkOverlayFullscreen() {
        if (fallingBack || borderlessFullscreen()) {
            return;
        }
        fallingBack = true;
        TmcgiSettings.fallBackToMinecraftWindow();
        TmcgiUeBridgeClient.LOGGER.info("Minecraft left borderless fullscreen: back to Minecraft's window, the renderer starts again");
        RendererLauncher.notice = RendererLauncher.restart() ? "chat.ueWindowNeedsBorderless" : "chat.ueWindowNeedsBorderlessManual";
    }
}
