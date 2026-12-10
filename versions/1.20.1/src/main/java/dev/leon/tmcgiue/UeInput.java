package dev.leon.tmcgiue;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

import java.nio.ByteBuffer;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Keyboard and mouse input that the renderer's window collected. It is queued by the connection thread and handed to Minecraft's own
 * input handlers on the render thread, once per frame, as if the window had received it. Key codes are Minecraft's (SDL scancodes).
 *
 * KEY 0x81: int32 scancode (the key's place), int32 keycode (its character in the layout, which text fields check Ctrl+C against), int32 action (1 press, 0 release,
 * -1 repeat), int32 modifiers.
 * CHAR 0x82: int32 code point.
 * BUTTON 0x83: int32 button (1 left, 2 middle, 3 right), int32 action (1 press, 0 release), int32 modifiers.
 * MOVE 0x84: int32 mode (0 absolute: two doubles in 0..1 of the window, 1 relative: two doubles in pixels, y down).
 * SCROLL 0x85: double x, double y.
 * TEXT 0x86: int32 length, UTF-8 text the input method committed.
 * PREEDIT 0x87: int32 length, UTF-8 text the input method is composing (empty when it ended), int32 caret (code points), int32 selection length.
 */
public final class UeInput {
    static final int KEY = 0x81;
    static final int CHAR = 0x82;
    static final int BUTTON = 0x83;
    static final int MOVE = 0x84;
    static final int SCROLL = 0x85;
    static final int TEXT = 0x86;
    static final int PREEDIT = 0x87;

    private static final ConcurrentLinkedQueue<Runnable> QUEUE = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<Long> QUEUED_AT = new ConcurrentLinkedQueue<>();
    private static int eventsInWindow;
    private static long maxWaitNanos;
    private static int framesInWindow;
    private static long maxFrameNanos;
    private static long lastFrame;
    private static long windowStart = System.nanoTime();
    /** Which keys the renderer's window holds down, by scancode: Minecraft asks for this where it does not wait for key events. */
    private static final boolean[] KEY_DOWN = new boolean[512];
    private static double cursorX;
    private static double cursorY;

    private UeInput() {
    }

    private static void enqueue(Runnable task) {
        QUEUED_AT.add(System.nanoTime());
        QUEUE.add(task);
    }

    public static boolean isKeyDown(int scancode) {
        return scancode >= 0 && scancode < KEY_DOWN.length && KEY_DOWN[scancode];
    }

    /** Connection thread: the payload of one frame, after the type byte. */
    static void queue(int type, ByteBuffer in) {
        switch (type) {
            case KEY -> {
                int scancode = in.getInt();
                int keycode = in.getInt();
                int action = in.getInt();
                int modifiers = in.getInt();
                if (scancode >= 0 && scancode < KEY_DOWN.length) {
                    KEY_DOWN[scancode] = action != 0;
                }
                // 1.20.1 PORT NOTE: Minecraft 1.20.1 takes GLFW key codes; the renderer's window sends the values 26.3 takes (keycode, scancode). The UE window
                // mode is not offered on 1.20.1 (RendererWindow), so this path does not run there.
                enqueue(() -> Minecraft.getInstance().keyboardHandler.keyPress(handle(), keycode, scancode, action, modifiers));
            }
            case TEXT -> {
                String text = string(in);
                // 1.20.1 has no committed-text event of its own (26.3: textInput): its code points go through charTyped.
                enqueue(() -> text.codePoints().forEach(codePoint -> ((dev.leon.tmcgiue.mixin.KeyboardHandlerInvoker) Minecraft.getInstance().keyboardHandler)
                    .tmcgiue$charTyped(handle(), codePoint, 0)));
            }
            case PREEDIT -> {
                String text = string(in);
                int caret = in.getInt();
                int selection = in.getInt();
                // 1.20.1 has no preedit (input method composition) event: nothing to pass it to.
            }
            case CHAR -> {
                int codePoint = in.getInt();
                enqueue(() -> ((dev.leon.tmcgiue.mixin.KeyboardHandlerInvoker) Minecraft.getInstance().keyboardHandler).tmcgiue$charTyped(handle(), codePoint, 0));
            }
            case BUTTON -> {
                int button = in.getInt();
                int action = in.getInt();
                int modifiers = in.getInt();
                enqueue(() -> ((dev.leon.tmcgiue.mixin.MouseHandlerInvoker) Minecraft.getInstance().mouseHandler).tmcgiue$onPress(handle(), button, action, modifiers));
            }
            case MOVE -> {
                int mode = in.getInt();
                double a = in.getDouble();
                double b = in.getDouble();
                enqueue(() -> move(mode, a, b));
            }
            case SCROLL -> {
                double x = in.getDouble();
                double y = in.getDouble();
                enqueue(() -> ((dev.leon.tmcgiue.mixin.MouseHandlerInvoker) Minecraft.getInstance().mouseHandler).tmcgiue$onScroll(handle(), x, y));
            }
            default -> {
            }
        }
    }

    private static String string(ByteBuffer in) {
        int length = in.getInt();
        if (length < 0 || length > in.remaining()) {
            throw new java.nio.BufferUnderflowException();
        }
        byte[] bytes = new byte[length];
        in.get(bytes);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Render thread. */
    static void drain() {
        long now = System.nanoTime();
        if (lastFrame != 0) {
            maxFrameNanos = Math.max(maxFrameNanos, now - lastFrame);
        }
        lastFrame = now;
        framesInWindow++;
        Runnable task;
        while ((task = QUEUE.poll()) != null) {
            Long queuedAt = QUEUED_AT.poll();
            if (queuedAt != null) {
                maxWaitNanos = Math.max(maxWaitNanos, now - queuedAt);
            }
            eventsInWindow++;
            try {
                task.run();
            } catch (RuntimeException e) {
                TmcgiUeBridgeClient.LOGGER.warn("Forwarding input failed", e);
            }
        }
        logWindow(now);
    }

    /** One line every two seconds: how many input events came, how long the oldest waited, the frame rate and the keys held down. */
    private static void logWindow(long now) {
        if (now - windowStart < 2_000_000_000L) {
            return;
        }
        StringBuilder keys = new StringBuilder();
        for (int i = 0; i < KEY_DOWN.length; i++) {
            if (KEY_DOWN[i]) {
                keys.append(i).append(' ');
            }
        }
        TmcgiUeBridgeClient.LOGGER.info("Input: {} events, longest wait {} ms, {} frames, longest frame {} ms, keys down [{}]",
            eventsInWindow, maxWaitNanos / 1_000_000L, framesInWindow, maxFrameNanos / 1_000_000L, keys.toString().trim());
        eventsInWindow = 0;
        maxWaitNanos = 0;
        framesInWindow = 0;
        maxFrameNanos = 0;
        windowStart = now;
    }

    private static long handle() {
        return Minecraft.getInstance().getWindow().getWindow();
    }

    private static void move(int mode, double a, double b) {
        Minecraft minecraft = Minecraft.getInstance();
        Window window = minecraft.getWindow();
        double x;
        double y;
        double dx;
        double dy;
        if (mode == 0) {
            x = a * window.getScreenWidth();
            y = b * window.getScreenHeight();
            dx = x - cursorX;
            dy = y - cursorY;
        } else {
            dx = a;
            dy = b;
            x = cursorX + dx;
            y = cursorY + dy;
        }
        cursorX = x;
        cursorY = y;
        // 1.20.1's onMove works the movement out from the last position itself (26.3: given dx and dy).
        ((dev.leon.tmcgiue.mixin.MouseHandlerInvoker) minecraft.mouseHandler).tmcgiue$onMove(window.getWindow(), x, y);
    }
}
