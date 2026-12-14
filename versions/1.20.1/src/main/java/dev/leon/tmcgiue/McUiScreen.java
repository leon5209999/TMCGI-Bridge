package dev.leon.tmcgiue;

import dev.leon.tmcgiue.ui.UiCanvas;
import dev.leon.tmcgiue.ui.UiHost;
import dev.leon.tmcgiue.ui.UiKey;
import dev.leon.tmcgiue.ui.UiView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The one adapter between Minecraft and the mod's own interface (the ui package, and the views built on it such as LutPickerView): a single Minecraft screen
 * that shows a stack of UiViews, draws them through Minecraft's GUI drawing and hands them the mouse, the keys and the typed characters. Everything of that interface
 * that depends on the game's version is in this file: a new Minecraft needs changes here only. Nothing is drawn under the views by the game (no blur, no darkening):
 * a view that wants the world darkened draws that itself.
 *
 * 1.20.1: GuiGraphics with render/renderBackground (26.3: GuiGraphicsExtractor with extractRenderState), plain arguments for the mouse and the keys (26.3: event
 * records), GLFW's button numbers, one scroll amount (1.20.2 added the horizontal one), and no text input area for the system's input method.
 */
final class McUiScreen extends Screen implements UiHost {
    private final Screen parent;
    private final Deque<UiView> views = new ArrayDeque<>();
    private boolean textInput;

    private McUiScreen(Screen parent, UiView root) {
        super(Component.empty());
        this.parent = parent;
        push(root);
    }

    /** The screen that shows root, going back to parent when it is left. */
    static Screen open(Screen parent, UiView root) {
        return new McUiScreen(parent, root);
    }

    private void push(UiView view) {
        view.attach(this);
        views.push(view);
    }

    private UiView view() {
        return views.peek();
    }

    /** Whether screen is one of these with a view that wants the game's HUD left out (the HUD's mixin asks each frame). */
    static boolean hidesHud(Screen screen) {
        return screen instanceof McUiScreen own && own.view() != null && own.view().hidesHud();
    }

    @Override
    public Component getTitle() {
        UiView view = view();
        return Component.literal(view == null ? "" : view.title());
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        // The world shows through.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        UiView view = view();
        if (view != null) {
            view.render(new Canvas(graphics, font), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return view() != null && view().mousePressed(x, y, button(button));
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return view() != null && view().mouseReleased(x, y, button(button));
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dragX, double dragY) {
        return view() != null && view().mouseDragged(x, y, button(button));
    }

    /**
     * The button in the views' numbering (0 left, 1 right, 2 middle). Minecraft's own changed with the game's move to SDL (26.x: 1 left, 2 middle, 3 right; GLFW
     * before it: 0 left, 1 right, 2 middle), so it is read from its constants, not assumed.
     */
    private static int button(int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            return 0;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            return 1;
        }
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
            return 2;
        }
        // The extra buttons after them, in the same order.
        return 3 + Math.max(0, button - Math.max(InputConstants.MOUSE_BUTTON_LEFT, Math.max(InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.MOUSE_BUTTON_MIDDLE)) - 1);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double vertical) {
        return view() != null && view().mouseScrolled(x, y, vertical);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        UiView view = view();
        if (view == null) {
            return false;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            if (!view.escape()) {
                back();
            }
            return true;
        }
        UiKey key = key(keyCode);
        return key != UiKey.OTHER && view.key(key);
    }

    private static UiKey key(int code) {
        if (Screen.isSelectAll(code)) {
            return UiKey.SELECT_ALL;
        }
        if (Screen.isCopy(code)) {
            return UiKey.COPY;
        }
        if (Screen.isCut(code)) {
            return UiKey.CUT;
        }
        if (Screen.isPaste(code)) {
            return UiKey.PASTE;
        }
        // Minecraft's own key codes (InputConstants), compared one by one: they are not compile time constants in every version.
        int[] codes = {InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT, InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_HOME, InputConstants.KEY_END,
            InputConstants.KEY_PAGEUP, InputConstants.KEY_PAGEDOWN, InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_BACKSPACE,
            InputConstants.KEY_DELETE, InputConstants.KEY_TAB};
        UiKey[] keys = {UiKey.LEFT, UiKey.RIGHT, UiKey.UP, UiKey.DOWN, UiKey.HOME, UiKey.END, UiKey.PAGE_UP, UiKey.PAGE_DOWN, UiKey.ENTER, UiKey.ENTER, UiKey.BACKSPACE,
            UiKey.DELETE, UiKey.TAB};
        for (int i = 0; i < codes.length; i++) {
            if (codes[i] == code) {
                return keys[i];
            }
        }
        return UiKey.OTHER;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return view() != null && view().character(character);
    }

    /** The game's own way out (Escape is handled in keyPressed): every view is left. */
    @Override
    public void onClose() {
        close();
    }

    @Override
    public void removed() {
        // Also when the game replaces the screen (a disconnect): the input method is not left on.
        textInput(false, 0, 0, 0, 0);
        super.removed();
    }

    // UiHost.

    @Override
    public void open(UiView view) {
        // The view under it no longer takes typing.
        textInput(false, 0, 0, 0, 0);
        push(view);
    }

    @Override
    public void back() {
        UiView top = views.poll();
        if (top != null) {
            top.closed();
        }
        textInput(false, 0, 0, 0, 0);
        if (views.isEmpty()) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void close() {
        while (!views.isEmpty()) {
            views.poll().closed();
        }
        textInput(false, 0, 0, 0, 0);
        minecraft.setScreen(parent);
    }

    @Override
    public String language() {
        return minecraft.getLanguageManager().getSelected();
    }

    @Override
    public String clipboard() {
        return minecraft.keyboardHandler.getClipboard();
    }

    @Override
    public void setClipboard(String text) {
        minecraft.keyboardHandler.setClipboard(text);
    }

    @Override
    public void textInput(boolean on, int x0, int y0, int x1, int y1) {
        // 1.20.1 has no way to tell the system's input method where the text field is: GLFW passes typed characters on its own.
        textInput = on;
    }

    /** UiCanvas over Minecraft's GUI drawing of this frame. */
    private record Canvas(GuiGraphics graphics, Font font) implements UiCanvas {
        @Override
        public int width() {
            return graphics.guiWidth();
        }

        @Override
        public int height() {
            return graphics.guiHeight();
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            graphics.fill(x0, y0, x1, y1, argb);
        }

        @Override
        public void text(String text, int x, int y, int argb, boolean shadow) {
            graphics.drawString(font, text, x, y, argb, shadow);
        }

        @Override
        public int textWidth(String text) {
            return font.width(text);
        }

        @Override
        public int lineHeight() {
            return font.lineHeight;
        }

        @Override
        public String fit(String text, int width) {
            return font.plainSubstrByWidth(text, width);
        }

        @Override
        public void pushClip(int x0, int y0, int x1, int y1) {
            graphics.enableScissor(x0, y0, x1, y1);
        }

        @Override
        public void popClip() {
            graphics.disableScissor();
        }
    }
}
