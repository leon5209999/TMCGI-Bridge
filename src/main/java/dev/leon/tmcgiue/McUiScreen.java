package dev.leon.tmcgiue;

import dev.leon.tmcgiue.ui.UiCanvas;
import dev.leon.tmcgiue.ui.UiHost;
import dev.leon.tmcgiue.ui.UiImage;
import dev.leon.tmcgiue.ui.UiKey;
import dev.leon.tmcgiue.ui.UiView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.net.URI;
import java.nio.IntBuffer;
import java.nio.file.Path;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * The one adapter between Minecraft and the mod's own interface (the ui package, and the views built on it such as LutPickerView): a single Minecraft screen
 * that shows a stack of UiViews, draws them through Minecraft's GUI drawing and hands them the mouse, the keys and the typed characters. Everything of that interface
 * that depends on the game's version is in this file: a new Minecraft needs changes here only. Nothing is drawn under the views by the game (no blur, no darkening):
 * a view that wants the world darkened draws that itself.
 */
final class McUiScreen extends Screen implements UiHost {
    private final Screen parent;
    private final Deque<UiView> views = new ArrayDeque<>();
    private boolean textInput;
    /** The pictures the views draw (UiCanvas.image), on the graphics card. */
    private final Map<UiImage, Picture> pictures = new HashMap<>();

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
    public void extractBackground(GuiGraphicsExtractor graphics) {
        // The world shows through.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        UiView view = view();
        if (view != null) {
            view.render(new Canvas(graphics, font, this), graphics.mouseX(), graphics.mouseY());
        }
        releaseUnused();
    }

    @Override
    public void tick() {
        UiView view = view();
        if (view != null) {
            view.tick();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return view() != null && view().mousePressed(event.x(), event.y(), button(event));
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return view() != null && view().mouseReleased(event.x(), event.y(), button(event));
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return view() != null && view().mouseDragged(event.x(), event.y(), button(event));
    }

    /**
     * The button in the views' numbering (0 left, 1 right, 2 middle). Minecraft's own changed with the game's move to SDL (26.x: 1 left, 2 middle, 3 right; GLFW
     * before it: 0 left, 1 right, 2 middle), so it is read from its constants, not assumed.
     */
    private static int button(MouseButtonEvent event) {
        int button = event.button();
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
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return view() != null && view().mouseScrolled(x, y, vertical);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        UiView view = view();
        if (view == null) {
            return false;
        }
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (!view.escape()) {
                back();
            }
            return true;
        }
        UiKey key = key(event);
        return key != UiKey.OTHER && view.key(key);
    }

    private static UiKey key(KeyEvent event) {
        if (event.isSelectAll()) {
            return UiKey.SELECT_ALL;
        }
        if (event.isCopy()) {
            return UiKey.COPY;
        }
        if (event.isCut()) {
            return UiKey.CUT;
        }
        if (event.isPaste()) {
            return UiKey.PASTE;
        }
        // Minecraft's own key codes (InputConstants), compared one by one: they are not compile time constants in every version.
        int code = event.key();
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
    public boolean charTyped(CharacterEvent event) {
        return view() != null && view().character(event.codepoint());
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
        pictures.values().forEach(Picture::release);
        pictures.clear();
        super.removed();
    }

    /** Lets go of the pictures that this frame did not show. */
    private void releaseUnused() {
        pictures.values().removeIf(picture -> {
            boolean unused = !picture.used;
            picture.used = false;
            if (unused) {
                picture.release();
            }
            return unused;
        });
    }

    private Picture picture(UiImage image) {
        Picture picture = pictures.computeIfAbsent(image, Picture::new);
        picture.used = true;
        picture.update();
        return picture;
    }

    /** A UiImage as one of the game's textures. */
    private static final class Picture {
        private static int count;
        private final UiImage image;
        private final Identifier id = Identifier.parse("tmcgi_ue_bridge:ui/picture" + count++);
        private final NativeImage pixels;
        private final TextureResources texture;
        private int version = -1;
        private boolean used;

        Picture(UiImage image) {
            this.image = image;
            pixels = new NativeImage(NativeImage.Format.RGBA, image.width(), image.height(), true);
            texture = TextureResources.from2dImage(() -> "TMCGI interface", pixels);
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
        }

        void update() {
            if (version == image.version()) {
                return;
            }
            version = image.version();
            copy(image, MemoryUtil.memIntBuffer(pixels.getPointer(), image.width() * image.height()));
            pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture());
        }

        void release() {
            Minecraft.getInstance().getTextureManager().release(id);
            texture.close();
            pixels.close();
        }
    }

    /** ARGB to the byte order of the game's images (red first). */
    private static void copy(UiImage image, IntBuffer out) {
        int[] argb = image.argb();
        int count = image.width() * image.height();
        int[] row = new int[image.width()];
        for (int start = 0; start < count; start += row.length) {
            for (int x = 0; x < row.length; x++) {
                int color = argb[start + x];
                row[x] = color & 0xFF00FF00 | (color & 0xFF) << 16 | color >> 16 & 0xFF;
            }
            out.put(start, row);
        }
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
            minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public void close() {
        while (!views.isEmpty()) {
            views.poll().closed();
        }
        textInput(false, 0, 0, 0, 0);
        minecraft.gui.setScreen(parent);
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
    public void openLink(String url) {
        Blaze3D.openUri(URI.create(url));
    }

    @Override
    public void openFolder(Path folder) {
        Blaze3D.openPath(folder);
    }

    @Override
    public void textInput(boolean on, int x0, int y0, int x1, int y1) {
        if (on) {
            if (!textInput) {
                minecraft.onTextInputFocusChange(this, true);
                textInput = true;
            }
            minecraft.textInputManager().setTextInputArea(x0, y0, x1, y1);
        } else if (textInput) {
            minecraft.onTextInputFocusChange(this, false);
            textInput = false;
        }
    }

    /** UiCanvas over Minecraft's GUI drawing of this frame. */
    private record Canvas(GuiGraphicsExtractor graphics, Font font, McUiScreen screen) implements UiCanvas {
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
            graphics.text(font, text, x, y, argb, shadow);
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
        public int pixelScale() {
            return Minecraft.getInstance().getWindow().getGuiScale();
        }

        @Override
        public void image(UiImage image, int x0, int y0, int x1, int y1) {
            graphics.blit(screen.picture(image).id, x0, y0, x1, y1, 0.0f, 1.0f, 0.0f, 1.0f);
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
