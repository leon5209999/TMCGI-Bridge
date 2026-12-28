package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.Platform;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.macosx.ObjCRuntime;

/**
 * macOS puts an app to sleep (App Nap) when none of its windows can be seen, it is not in front and plays no sound: its timers and the completion of its GPU work
 * are held back. While the player uses the renderer's window, Minecraft's window is out of sight, and Minecraft is that app: a few seconds after the title screen
 * came up, its frames stopped completing ("5s timeout reached when waiting for VK semaphore"). An activity started with NSProcessInfo, as games and players do,
 * keeps it awake. Render thread only; nothing on other systems.
 */
public final class MacActivity {
    /** NSActivityUserInitiatedAllowingIdleSystemSleep | NSActivityLatencyCritical. */
    private static final long OPTIONS = 0x00EFFFFFL | 0xFF00000000L;
    private static long activity;

    private MacActivity() {
    }

    static void begin() {
        if (Platform.current() != Platform.MAC || activity != 0) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
            long processInfo = JNI.invokePPP(ObjCRuntime.objc_getClass("NSProcessInfo"), ObjCRuntime.sel_getUid("processInfo"), send);
            long reason = JNI.invokePPPP(ObjCRuntime.objc_getClass("NSString"), ObjCRuntime.sel_getUid("stringWithUTF8String:"),
                org.lwjgl.system.MemoryUtil.memAddress(stack.UTF8("Minecraft draws the interface of the TMCGI renderer's window")), send);
            long started = JNI.invokePPJPP(processInfo, ObjCRuntime.sel_getUid("beginActivityWithOptions:reason:"), OPTIONS, reason, send);
            if (started != 0) {
                activity = JNI.invokePPP(started, ObjCRuntime.sel_getUid("retain"), send);
                TmcgiUeBridgeClient.LOGGER.info("macOS App Nap is held off while the renderer's window is used");
            }
        } catch (RuntimeException | LinkageError e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot hold off macOS App Nap: {}", e.toString());
        }
    }

    /**
     * 1.21.11 borderless fullscreen (BorderlessWindowMixin): the menu bar and the Dock hide while Minecraft is in front and come back when the pointer goes to them
     * ([NSApp setPresentationOptions:], NSApplicationPresentationAutoHideDock | AutoHideMenuBar); hide false puts the default back. Only for Minecraft's app.
     */
    public static void autoHideMenuBar(boolean hide) {
        if (Platform.current() != Platform.MAC) {
            return;
        }
        try {
            long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
            long app = JNI.invokePPP(ObjCRuntime.objc_getClass("NSApplication"), ObjCRuntime.sel_getUid("sharedApplication"), send);
            JNI.invokePPPV(app, ObjCRuntime.sel_getUid("setPresentationOptions:"), hide ? (1L | 4L) : 0L, send);
        } catch (RuntimeException | LinkageError e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot hide the menu bar for the borderless fullscreen: {}", e.toString());
        }
    }

    /** Brings Minecraft in front of the other apps, with the keyboard ([NSApp activateIgnoringOtherApps:YES]). */
    static void activateApp() {
        if (Platform.current() != Platform.MAC) {
            return;
        }
        try {
            long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
            long app = JNI.invokePPP(ObjCRuntime.objc_getClass("NSApplication"), ObjCRuntime.sel_getUid("sharedApplication"), send);
            JNI.invokePPPV(app, ObjCRuntime.sel_getUid("activateIgnoringOtherApps:"), 1L, send);
        } catch (RuntimeException | LinkageError e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot bring Minecraft to the front: {}", e.toString());
        }
    }

    /** The window number of an NSWindow ([window windowNumber]), which other processes know it by; 0 when there is none. */
    static long windowNumber(long nsWindow) {
        if (Platform.current() != Platform.MAC || nsWindow == 0) {
            return 0;
        }
        try {
            long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
            return JNI.invokePPP(nsWindow, ObjCRuntime.sel_getUid("windowNumber"), send);
        } catch (RuntimeException | LinkageError e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot read the window number: {}", e.toString());
            return 0;
        }
    }

    static void end() {
        if (activity == 0) {
            return;
        }
        try {
            long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
            long processInfo = JNI.invokePPP(ObjCRuntime.objc_getClass("NSProcessInfo"), ObjCRuntime.sel_getUid("processInfo"), send);
            JNI.invokePPPV(processInfo, ObjCRuntime.sel_getUid("endActivity:"), activity, send);
            JNI.invokePPV(activity, ObjCRuntime.sel_getUid("release"), send);
        } catch (RuntimeException | LinkageError e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot end the macOS activity: {}", e.toString());
        }
        activity = 0;
    }
}
