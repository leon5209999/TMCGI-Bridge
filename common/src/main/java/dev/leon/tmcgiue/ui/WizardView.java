package dev.leon.tmcgiue.ui;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleConsumer;

/**
 * The setup wizard: nine pages the player goes through one after the other before the game (docs/wizard-mockup.html is the design). It draws whole pages into a
 * picture of its own (UiPainter) in a stage of 1280 by 720 units, which is scaled to the window, and shows that picture: nothing of it is Minecraft's. The picture is
 * made again only when something on it changes. Nothing is kept until the last page (WizardModel.finish).
 */
public final class WizardView extends UiView {
    private static final int STAGE_W = 1280, STAGE_H = 720;
    /** The page's area of the stage. */
    private static final double X = 48, Y = 84, W = 1184, BOTTOM = 636;
    private static final int PAGES = 9;
    private static final int PAGE_UPSCALING = 4, PAGE_LAST = 8;

    private static final int NIGHT = 0xFF0D1115, PANEL = 0xFF161C22, RAISE = 0xFF1E262E, LINE = 0xFF303A44, TEXT = 0xFFE9EDF0, MUTE = 0xFF9AA7B2, LAMP = 0xFFFFB649,
        LAMP_DIM = 0xFF3A2D17, GOOD = 0xFF7FD694, WARN = 0xFFEFC45A, BAD = 0xFFF07C66, OFF = 0xFF6D7984, ON_LAMP = 0xFF1B1304, LIT_NOTE = 0xFFD9CDB8;
    /** Sizes of the text. */
    private static final double H1 = 30, H2 = 18, BODY = 16, NOTE = 14.5, SMALL = 14;

    private static final String TRANSLATORS = "https://github.com/leon5209999/TMCGI-Bridge/discussions/categories/translators";
    private static final String RELEASES = "https://github.com/leon5209999/TMCGI-Bridge/releases";

    private static final String[] IMAGES = {"back.jpg", "logo.png", "light-software.jpg", "light-surface-cache.jpg", "light-reflections.jpg", "light-all.jpg", "translator.jpg"};
    /** The lighting modes in the order they are shown. */
    private static final int[] LIGHTS = {WizardModel.LIGHT_SURFACE_CACHE, WizardModel.LIGHT_REFLECTIONS, WizardModel.LIGHT_ALL};
    private static final String[] LIGHT_KEYS = {"surfaceCache", "all", "reflections"};
    private static final int[] SYNCS = {WizardModel.SYNC_HALF, WizardModel.SYNC_FULL, WizardModel.SYNC_OFF};
    private static final String[] SYNC_KEYS = {"off", "half", "full"};
    private static final String[] FAR_KEYS = {"off", "dh", "tmcgi"};
    private static final String[] PRESET_KEYS = {"low", "medium", "high", "ultra"};

    private enum Overlay { NONE, LICENSE, RESTARTING, MANUAL }

    /** Something on the page that can be used: where it is (stage), and what it does. A slider also has its value. */
    private record Region(String id, double x, double y, double w, double h, Runnable action, Slider slider) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private record Slider(int min, int max, int step, int value, java.util.function.IntConsumer set) {
        int at(double t) {
            int raw = min + (int) Math.round(Math.max(0, Math.min(1, t)) * (max - min));
            return clean(raw);
        }

        /** Whole steps, and min itself when that is not one. */
        int clean(int raw) {
            return Math.max(min, Math.min(max, Math.round(raw / (float) step) * step));
        }
    }

    private final WizardModel model;
    private final WizardModel.Choices c;
    private final int presetAtStart;
    private int page;
    /** The furthest page so far: the ones up to it can be opened from the top. */
    private int seen;
    private Overlay overlay = Overlay.NONE;
    private boolean closed;
    private boolean failed;

    private final Map<String, BufferedImage> images = new ConcurrentHashMap<>();
    private final Map<String, BufferedImage> scaled = new HashMap<>();
    private volatile boolean loaded;

    private BufferedImage picture;
    private UiImage shown;
    private double scale = 1, offsetX, offsetY;
    private final List<Region> regions = new ArrayList<>();
    private String hover = "";
    /** The region the keyboard is on, empty until Tab is pressed. */
    private String focus = "";
    private String held = "";
    private boolean dirty = true;
    private String drawnState = "";
    private UiPainter p;
    private int pixelScale = 1;

    public WizardView(WizardModel model) {
        this.model = model;
        this.c = model.initial();
        this.presetAtStart = c.preset;
        // The pictures and the fonts take a moment the first time: not on the game's own thread.
        Thread loader = new Thread(this::load, "TMCGI-Wizard-Pictures");
        loader.setDaemon(true);
        loader.start();
    }

    private void load() {
        try {
            for (String name : IMAGES) {
                try (InputStream in = WizardView.class.getResourceAsStream("/assets/tmcgi_ue_bridge/ui/wizard/" + name)) {
                    BufferedImage image = in == null ? null : javax.imageio.ImageIO.read(in);
                    if (image != null) {
                        images.put(name, image);
                    }
                } catch (IOException e) {
                    // The page is shown without it.
                }
            }
            UiPainter.width("TMCGI \u8bbe\u7f6e", BODY, true);
            UiPainter.width("TMCGI \u8bbe\u7f6e", BODY, false);
        } catch (RuntimeException | LinkageError | InternalError e) {
            // Said by the first page, which meets the same.
        } finally {
            loaded = true;
        }
    }

    // For the check of the pages outside the game.

    void waitForPictures() throws InterruptedException {
        while (!loaded) {
            Thread.sleep(5);
        }
    }

    void show(int number) {
        seen = Math.max(seen, number);
        go(number);
    }

    WizardModel.Choices choices() {
        return c;
    }

    /** The stage's lowest point that the last page reached, and what can be used on it. */
    private double lowest;
    private double widest;

    double lowest() {
        return lowest;
    }

    double widest() {
        return widest;
    }

    boolean use(String id) {
        for (Region region : regions) {
            if (region.id.equals(id)) {
                region.action.run();
                dirty = true;
                return true;
            }
        }
        return false;
    }

    List<String> usable() {
        return regions.stream().map(Region::id).toList();
    }

    BufferedImage picture() {
        return picture;
    }

    @Override
    public String title() {
        return text("wizard.title");
    }

    @Override
    public boolean hidesHud() {
        return true;
    }

    private String t(String key) {
        return text("wizard." + key);
    }

    /** The text with {0}, {1}... filled in. */
    private String t(String key, Object... arguments) {
        String out = t(key);
        for (int i = 0; i < arguments.length; i++) {
            out = out.replace("{" + i + "}", String.valueOf(arguments[i]));
        }
        return out;
    }

    private String modeName(WizardModel.Mode mode) {
        String known = UiText.find(host.language(), "wizard.mode." + mode.id());
        return known != null ? known : mode.name();
    }

    // What the choices mean together.

    private boolean rayTracing() {
        return c.rayTracing && model.rayTracingSupported();
    }

    private boolean lumen() {
        return c.preset < 0 ? c.customLumen : model.preset(c.preset).lumen();
    }

    private int lighting() {
        return rayTracing() && lumen() ? c.rayLighting : WizardModel.LIGHT_SURFACE_CACHE;
    }

    private WizardModel.Upscaler upscaler() {
        return model.upscalers().stream().filter(u -> u.id().equals(c.upscaler)).findFirst().orElse(null);
    }

    private String frameGeneration() {
        return c.ueWindow && !c.upscaler.isEmpty() ? c.frameGeneration : WizardModel.FRAME_GENERATION_OFF;
    }

    private int farDistance() {
        return Math.max(c.farDistance, c.renderDistance);
    }

    private void chooseUpscaler(WizardModel.Upscaler chosen) {
        c.upscaler = chosen == null ? "" : chosen.id();
        if (chosen == null) {
            return;
        }
        if (chosen.modes().stream().noneMatch(m -> m.id().equals(c.upscalerMode)) && !chosen.modes().isEmpty()) {
            c.upscalerMode = chosen.modes().stream().anyMatch(m -> m.id().equals("Quality")) ? "Quality" : chosen.modes().get(0).id();
        }
        if (!chosen.denoiserSupported()) {
            c.denoiser = false;
        }
        if (chosen.frameGeneration().stream().noneMatch(m -> m.id().equals(c.frameGeneration))) {
            c.frameGeneration = WizardModel.FRAME_GENERATION_OFF;
        }
    }

    private void go(int number) {
        page = Math.max(0, Math.min(PAGE_LAST, number));
        seen = Math.max(seen, page);
        dirty = true;
    }

    private boolean mayGoOn() {
        return page != PAGE_UPSCALING || model.link() != WizardModel.LINK_WAITING;
    }

    private void finish() {
        if (!model.rayTracingSupported()) {
            c.rayTracing = false;
        }
        switch (model.finish(c)) {
            case DONE -> leave();
            case RESTARTING -> overlay = Overlay.RESTARTING;
            case MANUAL -> overlay = Overlay.MANUAL;
        }
        dirty = true;
    }

    private void leave() {
        if (!closed) {
            closed = true;
            host.back();
        }
    }

    // Input.

    private double stageX(double x) {
        return (x * pixelScale - offsetX) / scale;
    }

    private double stageY(double y) {
        return (y * pixelScale - offsetY) / scale;
    }

    private Region at(double x, double y) {
        // The last one is on top.
        for (int i = regions.size() - 1; i >= 0; i--) {
            if (regions.get(i).contains(x, y)) {
                return regions.get(i);
            }
        }
        return null;
    }

    private Region region(String id) {
        return regions.stream().filter(r -> r.id.equals(id)).findFirst().orElse(null);
    }

    @Override
    public boolean mousePressed(double x, double y, int button) {
        if (button != 0) {
            return true;
        }
        Region region = at(stageX(x), stageY(y));
        focus = "";
        dirty = true;
        if (region == null) {
            return true;
        }
        if (region.slider != null) {
            held = region.id;
            slide(region, stageX(x));
        } else {
            region.action.run();
        }
        return true;
    }

    private void slide(Region region, double x) {
        // The knob's middle goes from half its width inside the left end to half its width inside the right one.
        int value = region.slider.at((x - region.x - 7) / (region.w - 14));
        if (value != region.slider.value) {
            region.slider.set.accept(value);
            dirty = true;
        }
    }

    @Override
    public boolean mouseDragged(double x, double y, int button) {
        Region region = held.isEmpty() ? null : region(held);
        if (region != null) {
            slide(region, stageX(x));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (!held.isEmpty()) {
            held = "";
            dirty = true;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        Region region = at(stageX(x), stageY(y));
        if (region != null && region.slider != null && held.isEmpty() && amount != 0) {
            step(region, amount > 0 ? 1 : -1);
        }
        return true;
    }

    private void step(Region region, int steps) {
        Slider slider = region.slider;
        int value = slider.clean(slider.value + steps * slider.step);
        if (value != slider.value) {
            slider.set.accept(value);
            dirty = true;
        }
    }

    @Override
    public boolean key(UiKey key) {
        Region region = region(focus);
        switch (key) {
            case TAB, DOWN -> move(1);
            case UP -> move(-1);
            case LEFT, RIGHT -> {
                if (region != null && region.slider != null) {
                    step(region, key == UiKey.RIGHT ? 1 : -1);
                } else {
                    move(key == UiKey.RIGHT ? 1 : -1);
                }
            }
            case ENTER -> {
                if (region != null && region.action != null) {
                    region.action.run();
                    dirty = true;
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void move(int by) {
        if (regions.isEmpty()) {
            return;
        }
        int now = -1;
        for (int i = 0; i < regions.size(); i++) {
            if (regions.get(i).id.equals(focus)) {
                now = i;
            }
        }
        focus = regions.get(now < 0 ? (by > 0 ? 0 : regions.size() - 1) : Math.floorMod(now + by, regions.size())).id;
        dirty = true;
    }

    /** Escape closes the wizard only when the player opened it: the first time it has to be gone through. */
    @Override
    public boolean escape() {
        if (overlay == Overlay.LICENSE) {
            overlay = Overlay.NONE;
            dirty = true;
            return true;
        }
        return model.required() || overlay != Overlay.NONE;
    }

    @Override
    public void tick() {
        // Not while a frame is drawn, which may still use the picture.
        if (failed || overlay == Overlay.RESTARTING && model.restarted()) {
            leave();
        }
    }

    // Drawing.

    @Override
    public void render(UiCanvas canvas, int mouseX, int mouseY) {
        if (failed) {
            canvas.fill(0, 0, canvas.width(), canvas.height(), NIGHT);
            return;
        }
        try {
            show(canvas, mouseX, mouseY);
        } catch (RuntimeException | LinkageError | InternalError e) {
            // Java's drawing or the system's fonts are not usable here.
            failed = true;
            model.failed(e);
        }
    }

    private void show(UiCanvas canvas, int mouseX, int mouseY) {
        pixelScale = Math.max(1, canvas.pixelScale());
        int width = canvas.width() * pixelScale, height = canvas.height() * pixelScale;
        if (!loaded) {
            canvas.fill(0, 0, canvas.width(), canvas.height(), NIGHT);
            return;
        }
        if (picture == null || picture.getWidth() != width || picture.getHeight() != height) {
            picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            shown = new UiImage(width, height, ((DataBufferInt) picture.getRaster().getDataBuffer()).getData());
            scaled.clear();
            scale = Math.min(width / (double) STAGE_W, height / (double) STAGE_H);
            offsetX = Math.round((width - STAGE_W * scale) / 2);
            offsetY = Math.round((height - STAGE_H * scale) / 2);
            dirty = true;
        }
        Region under = held.isEmpty() ? at(stageX(mouseX + 0.5), stageY(mouseY + 0.5)) : null;
        String over = under == null ? held : under.id;
        if (!over.equals(hover)) {
            hover = over;
            dirty = true;
        }
        // What the renderer has said since.
        String state = model.link() + "/" + model.rayTracingSupported() + "/" + model.rendererVersion() + "/" + model.upscalers().size() + "/" + host.language();
        if (!state.equals(drawnState)) {
            drawnState = state;
            dirty = true;
        }
        if (dirty) {
            dirty = false;
            draw(width, height);
            shown.changed();
        }
        canvas.image(shown, 0, 0, canvas.width(), canvas.height());
    }

    private void draw(int width, int height) {
        if (model.link() == WizardModel.LINK_READY && !c.upscaler.isEmpty() && upscaler() == null) {
            // Chosen on another machine, or with another renderer: it does not work here.
            chooseUpscaler(null);
        }
        regions.clear();
        lowest = 0;
        widest = 0;
        Graphics2D g = picture.createGraphics();
        try {
            g.drawImage(background(width, height, page == 0), 0, 0, null);
            UiPainter.quality(g);
            g.translate(offsetX, offsetY);
            g.scale(scale, scale);
            p = new UiPainter(g, false);
            top();
            switch (page) {
                case 0 -> welcome();
                case 1 -> window();
                case 2 -> preset();
                case 3 -> light();
                case PAGE_UPSCALING -> upscaling();
                case 5 -> terrain();
                case 6 -> translators();
                case 7 -> performance();
                default -> confirm();
            }
            if (page > 0) {
                foot();
            }
            if (overlay != Overlay.NONE) {
                overlay(g, width, height);
            }
            Region focused = region(focus);
            if (focused != null) {
                p.border(focused.x - 4, focused.y - 4, focused.w + 8, focused.h + 8, 2, TEXT);
            }
        } finally {
            g.dispose();
        }
    }

    /** The street, over the whole window whatever its shape, darkened for the text. */
    private BufferedImage background(int width, int height, boolean welcome) {
        return scaled.computeIfAbsent(welcome ? "welcome" : "page", key -> {
            BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setColor(new Color(NIGHT, true));
            g.fillRect(0, 0, width, height);
            BufferedImage back = images.get("back.jpg");
            if (back != null) {
                double k = Math.max(width / (double) back.getWidth(), height / (double) back.getHeight());
                int w = (int) Math.ceil(back.getWidth() * k), h = (int) Math.ceil(back.getHeight() * k);
                g.drawImage(UiPainter.scaled(back, w, h), (width - w) / 2, (height - h) / 2, null);
            }
            if (!welcome) {
                g.setColor(new Color(11, 15, 18, 230));
                g.fillRect(0, 0, width, height);
            } else {
                double left = offsetX, unit = scale;
                // Dark on the left under the text, and at the top under the pages' names.
                shade(g, 0, 0, (int) (left + 461 * unit), height, true, 237, 219);
                shade(g, (int) (left + 461 * unit), 0, (int) (left + 845 * unit), height, true, 219, 31);
                shade(g, (int) (left + 845 * unit), 0, width, height, true, 31, 13);
                shade(g, 0, 0, width, (int) (offsetY + 64 * unit), false, 224, 178);
                shade(g, 0, (int) (offsetY + 64 * unit), width, (int) (offsetY + 130 * unit), false, 178, 0);
            }
            g.dispose();
            return out;
        });
    }

    private static void shade(Graphics2D g, int x0, int y0, int x1, int y1, boolean across, int from, int to) {
        if (x1 > x0 && y1 > y0) {
            g.setPaint(new GradientPaint(x0, y0, new Color(11, 15, 18, from), across ? x1 : x0, across ? y0 : y1, new Color(11, 15, 18, to)));
            g.fillRect(x0, y0, x1 - x0, y1 - y0);
        }
    }

    private BufferedImage image(String name, double w, double h) {
        BufferedImage image = images.get(name);
        if (image == null) {
            return null;
        }
        int width = (int) Math.round(w * scale), height = (int) Math.round(h * scale);
        return scaled.computeIfAbsent(name + width + "x" + height, key -> UiPainter.scaled(image, width, height));
    }

    // The parts of a page.

    private void reach(double right, double bottom) {
        if (overlay == Overlay.NONE) {
            widest = Math.max(widest, right);
            lowest = Math.max(lowest, bottom);
        }
    }

    private void region(String id, double x, double y, double w, double h, Runnable action, Slider slider) {
        if (!p.dry) {
            regions.add(new Region(id, x, y, w, h, action, slider));
        }
    }

    private void top() {
        double w = (W - 6 * (PAGES - 1)) / PAGES;
        for (int i = 0; i < PAGES; i++) {
            double x = X + i * (w + 6);
            boolean now = i == page, open = i <= seen;
            p.fill(x, 22, w, 3, now ? LAMP : open ? 0xFF8A6630 : page == 0 ? 0xFF55616C : LINE);
            String name = t("page." + i);
            double size = UiPainter.fitted(name, w, SMALL, false);
            p.text(name, x, 35 + (SMALL - size) * 0.8, size, false, now ? TEXT : open || page == 0 ? 0xFFC9D2D9 : MUTE);
            if (open && !now) {
                int target = i;
                region("page" + i, x, 18, w, 42, () -> go(target), null);
            }
        }
    }

    /** One of the buttons at the bottom of a page and in it; returns its width. */
    private double button(String id, String label, double x, double y, boolean main, boolean small, boolean enabled, Runnable action) {
        double size = small ? SMALL : BODY, h = small ? 32 : 44;
        double w = UiPainter.width(label, size, main) + (small ? 28 : 48);
        boolean over = enabled && hover.equals(id);
        p.alpha(enabled ? 1 : 0.45);
        p.fill(x, y, w, h, main ? over ? 0xFFFFC56E : LAMP : RAISE);
        if (!main) {
            p.border(x, y, w, h, 1, over ? MUTE : LINE);
        }
        p.centered(label, x + w / 2, y + (h - size * UiPainter.LINE) / 2, size, main, main ? ON_LAMP : TEXT);
        p.opaque();
        if (enabled) {
            region(id, x, y, w, h, action, null);
        }
        reach(x + w, y + h);
        return w;
    }

    private void foot() {
        double y = 648, content = lowest;
        button("prev", t("prev"), X, y, false, false, true, () -> go(page - 1));
        String next = page == PAGE_LAST ? t("done") : t("next");
        double w = UiPainter.width(next, BODY, true) + 48;
        double x = X + W - w;
        if (page < PAGE_LAST && seen == PAGE_LAST) {
            String back = t("backToConfirm");
            button("confirm", back, x - 12 - UiPainter.width(back, BODY, false) - 48, y, false, false, mayGoOn(), () -> go(PAGE_LAST));
        }
        button("next", next, x, y, true, false, mayGoOn(), page == PAGE_LAST ? this::finish : () -> go(page + 1));
        // Only what is above the buttons counts for whether a page fits.
        lowest = content;
    }

    private void heading(String text) {
        p.text(text, X, Y - 4.5, H1, true, TEXT);
    }

    /** The text under the heading; returns where it ends. */
    private double lead(String text, double y) {
        double end = y + p.paragraph(text, X, y, W, BODY, MUTE);
        reach(X, end);
        return end;
    }

    private double note(String text, double x, double y, double w, int color) {
        double h = p.paragraph(text, x, y, w, NOTE, color);
        reach(x, y + h);
        return h;
    }

    private void box(double x, double y, double w, double h) {
        p.fill(x, y, w, h, PANEL);
        p.border(x, y, w, h, 1, LINE);
        reach(x + w, y + h);
    }

    /** The frame of something that can be chosen, lit when it is. What is in it is drawn after, with p.alpha for one that cannot be chosen, and closed with p.opaque. */
    private void option(String id, double x, double y, double w, double h, boolean on, boolean enabled, Runnable action) {
        p.alpha(enabled ? 1 : 0.42);
        p.fill(x, y, w, h, on ? LAMP_DIM : PANEL);
        p.border(x, y, w, h, 1, on ? LAMP : enabled && hover.equals(id) ? MUTE : LINE);
        if (on) {
            p.fill(x, y, w, 3, LAMP);
        }
        if (enabled) {
            region(id, x, y, w, h, action, null);
        }
        reach(x + w, y + h);
    }

    /** A name with a word such as "recommended" after it. */
    private void name(String name, String tag, double x, double y, double size, double room) {
        double tagWidth = tag == null ? 0 : UiPainter.width(tag, SMALL, false) + 10;
        double fitted = UiPainter.fitted(name, room - tagWidth, size, true);
        double w = p.text(name, x, y + (size - fitted) * 0.8, fitted, true, TEXT);
        if (tag != null) {
            p.text(tag, x + w + 10, y + (size - SMALL) * 0.95, SMALL, false, LAMP);
        }
    }

    private record Choice(String id, String label, boolean on, boolean enabled, Runnable action) {
    }

    private void segments(List<Choice> choices, double x, double y, double w) {
        double one = (w + choices.size() - 1) / choices.size();
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < choices.size(); i++) {
                Choice choice = choices.get(i);
                // The lit one last: its edges lie over its neighbours'.
                if (choice.on != (pass == 1)) {
                    continue;
                }
                double cx = x + i * (one - 1);
                p.alpha(choice.enabled ? 1 : 0.42);
                p.fill(cx, y, one, 40, choice.on ? LAMP_DIM : choice.enabled && hover.equals(choice.id) ? RAISE : PANEL);
                p.border(cx, y, one, 40, 1, choice.on ? LAMP : LINE);
                double size = UiPainter.fitted(choice.label, one - 12, BODY, false);
                p.centered(choice.label, cx + one / 2, y + (40 - size * UiPainter.LINE) / 2, size, false, TEXT);
                p.opaque();
            }
        }
        for (int i = 0; i < choices.size(); i++) {
            Choice choice = choices.get(i);
            if (choice.enabled) {
                region(choice.id, x + i * (one - 1), y, one, 40, choice.action, null);
            }
        }
        reach(x + w, y + 40);
    }

    private void slider(String id, double x, double y, double w, int min, int max, int step, int value, java.util.function.IntConsumer set, DoubleConsumer track) {
        if (track == null) {
            p.fill(x, y + 11, w, 6, LINE);
        } else {
            track.accept(y + 11);
        }
        double t = max > min ? (value - min) / (double) (max - min) : 0;
        p.fill(x + t * (w - 14), y + 1, 14, 26, hover.equals(id) ? 0xFFFFFFFF : TEXT);
        region(id, x, y, w, 28, null, new Slider(min, max, step, value, set));
        reach(x + w, y + 28);
    }

    // The pages.

    private void welcome() {
        double y = Y + 56;
        p.image(image("logo.png", 540, 179), X - 22, y);
        y += 197;
        p.text(t("welcome.line"), X, y, 20, false, TEXT);
        y += 49;
        y += p.paragraph(t(model.upgraded() ? "welcome.upgraded" : "welcome.new"), X, y, 540, BODY, MUTE);
        button("next", t("welcome.start"), X, y + 28, true, false, true, () -> go(1));
        double w = 390, inner = w - 40;
        String license = t("welcome.license");
        double licenseHeight = UiPainter.wrap(license, inner, NOTE).size() * NOTE * UiPainter.LINE;
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {t("welcome.author"), "Leon Li"});
        if (!PortCredit.author().isEmpty()) {
            rows.add(new String[] {t("welcome.port"), PortCredit.author()});
        }
        rows.add(new String[] {t("welcome.api"), "v" + model.apiVersion()});
        rows.add(new String[] {"Bridge", t("welcome.bridge", model.bridgeVersion(), model.minecraftVersion())});
        rows.add(new String[] {t("welcome.renderer"), model.rendererVersion() != null ? model.rendererVersion() : t(model.link() == WizardModel.LINK_FAILED ? "welcome.notConnected" : "welcome.connecting")});
        double line = NOTE * UiPainter.LINE + 4;
        double h = 16 + rows.size() * line + 6 + licenseHeight + 10 + 32 + 16;
        double x = X + W - w, top = BOTTOM - h;
        p.fill(x, top, w, h, 0xEB0D1115);
        p.border(x, top, w, h, 1, LINE);
        double at = top + 16;
        for (String[] row : rows) {
            p.text(row[0], x + 20, at, NOTE, false, MUTE);
            p.text(row[1], x + 124, at, UiPainter.fitted(row[1], inner - 104, NOTE, false), false, TEXT);
            at += line;
        }
        at += 6;
        at += p.paragraph(license, x + 20, at, inner, NOTE, MUTE) + 10;
        button("license", t("welcome.showLicense"), x + 20, at, false, true, true, () -> overlay = Overlay.LICENSE);
        reach(X + W, BOTTOM);
    }

    private void window() {
        heading(t("window.title"));
        double w = (W - 20) / 2, y = Y + 48, inner = w - 36;
        double texts = Math.max(UiPainter.wrap(t("window.mc.text"), inner, NOTE).size(), UiPainter.wrap(t("window.ue.text"), inner, NOTE).size()) * NOTE * UiPainter.LINE;
        double h = 14 + 150 + 4 + 28 + 2 + texts + 14;
        for (int i = 0; i < 2; i++) {
            boolean ue = i == 1;
            double x = X + i * (w + 20);
            option(ue ? "window.ue" : "window.mc", x, y, w, h, c.ueWindow == ue, !ue || model.ueWindowAvailable(), () -> c.ueWindow = ue);
            windowArt(x + (w - 520) / 2, y + 14, ue);
            name(t(ue ? "window.ue" : "window.mc"), t(ue ? "experimental" : "recommended"), x + 18, y + 168, H2, inner);
            p.paragraph(t(ue ? "window.ue.text" : "window.mc.text"), x + 18, y + 198, inner, NOTE, c.ueWindow == ue ? LIT_NOTE : MUTE);
            p.opaque();
        }
        y += h + 8;
        if (!model.ueWindowAvailable()) {
            p.text(t("window.exclusive"), X, y, NOTE, false, WARN);
        } else if (c.ueWindow) {
            p.text(t(model.automaticBorderless() ? "window.fullscreenOnJoin" : "window.fullscreenOnDone"), X, y, NOTE, false, WARN);
        }
        y += 28;
        double left = W - 40 - 540 - 28;
        double rows = 0;
        for (String key : SYNC_KEYS) {
            rows = Math.max(rows, UiPainter.wrap(t("sync." + key + ".text"), left, NOTE).size());
        }
        double textHeight = rows * NOTE * UiPainter.LINE;
        h = 16 + 28 + 8 + 40 + 8 + textHeight + 14;
        box(X, y, W, h);
        p.text(t("sync.title"), X + 20, y + 16, H2, true, TEXT);
        List<Choice> choices = new ArrayList<>();
        for (int sync : SYNCS) {
            String label = t("sync." + SYNC_KEYS[sync]);
            choices.add(new Choice("sync" + sync, sync == WizardModel.SYNC_HALF ? t("withRecommended", label) : label, c.frameSync == sync, true, () -> c.frameSync = sync));
        }
        segments(choices, X + 20, y + 52, left);
        p.paragraph(t("sync." + SYNC_KEYS[c.frameSync] + ".text"), X + 20, y + 100, left, NOTE, MUTE);
        double art = X + 20 + left + 28;
        syncArt(art, y + 26);
        note(t("sync.art"), art, y + 94, 540, MUTE);
    }

    /** Which window the picture is in, and what goes from one to the other. */
    private void windowArt(double x, double y, boolean ue) {
        frame(x + 12, y + 22, 176, 112, t(ue ? "art.mcCovered" : "art.rendererHidden"), false);
        if (ue) {
            hud(x + 14, y + 44, 172, 88);
        } else {
            scene(x + 14, y + 44, 172, 88);
        }
        p.arrow(x + 202, x + 286, y + 84, LAMP);
        p.centered(t(ue ? "art.sendsInterface" : "art.sendsPicture"), x + 244, y + 54, 13, false, TEXT);
        frame(x + 302, y + 8, 206, 134, t(ue ? "window.ue" : "window.mc"), true);
        scene(x + 304, y + 30, 202, 110);
        hud(x + 304, y + 30, 202, 110);
    }

    private void frame(double x, double y, double w, double h, String title, boolean lit) {
        p.fill(x, y, w, h, 0xFF10161B);
        if (lit) {
            p.border(x - 1, y - 1, w + 2, h + 2, 2, LAMP);
        } else {
            p.dashed(x, y, w, h, 2, 0xFF5D6A75);
        }
        p.text(title, x + 8, y + 1.5, UiPainter.fitted(title, w - 16, 12, false), false, lit ? 0xFFFFFFFF : 0xFFA9B5BE);
    }

    private void scene(double x, double y, double w, double h) {
        p.fill(x, y, w, h, 0xFF22303A);
        p.fill(x, y + h * 0.62, w, h * 0.38, 0xFF35523D);
        p.fill(x + w * 0.62, y + h * 0.36, w * 0.16, h * 0.26, 0xFF6B5138);
        p.fill(x + w * 0.67, y + h * 0.44, w * 0.06, h * 0.1, LAMP);
    }

    private void hud(double x, double y, double w, double h) {
        p.border(x + w * 0.3, y + h - 13, w * 0.4, 8, 1.5, 0xFFFFFFFF);
        p.fill(x + w / 2 - 6, y + h / 2 - 0.75, 12, 1.5, 0xFFFFFFFF);
        p.fill(x + w / 2 - 0.75, y + h / 2 - 6, 1.5, 12, 0xFFFFFFFF);
    }

    /** Two rows of frames: who works when. */
    private void syncArt(double x, double y) {
        int mc = 0xFF8FB7D6;
        p.text("Minecraft", x, y + 5, 13, false, MUTE);
        p.text(t("welcome.renderer"), x, y + 31, 13, false, MUTE);
        int count = c.frameSync == WizardModel.SYNC_FULL ? 4 : 6;
        for (int i = 0; i < count; i++) {
            switch (c.frameSync) {
                case WizardModel.SYNC_FULL -> {
                    p.fill(x + 92 + i * 100, y + 8, 44, 16, mc);
                    p.fill(x + 140 + i * 100, y + 34, 48, 16, LAMP);
                }
                case WizardModel.SYNC_HALF -> {
                    p.fill(x + 92 + i * 66, y + 8, 44, 16, mc);
                    p.fill(x + 118 + i * 66, y + 34, 58, 16, LAMP);
                }
                default -> p.fill(x + 98 + i * 66, y + 34, 58, 16, LAMP);
            }
        }
        for (int i = 0; c.frameSync == WizardModel.SYNC_OFF && i < 11; i++) {
            p.fill(x + 92 + i * 36, y + 8, 28, 16, mc);
        }
    }

    private void preset() {
        heading(t("preset.title"));
        double y = lead(t(presetAtStart < 0 ? "preset.leadCustom" : "preset.lead"), Y + 42) + 18;
        double w = (W - 42) / 4, inner = w - 36;
        double rows = 2;
        for (String key : PRESET_KEYS) {
            rows = Math.max(rows, UiPainter.wrap(t("preset." + key + ".text"), inner, NOTE).size());
        }
        double texts = rows * NOTE * UiPainter.LINE;
        double h = 16 + 28 + 4 + texts + 16 + 5 * 37 + 40;
        for (int i = 0; i < PRESET_KEYS.length; i++) {
            int index = i;
            double x = X + i * (w + 14);
            boolean on = c.preset == i;
            // Settings of the player's own can be gone back to: the lit preset is let go of by another click.
            option("preset" + i, x, y, w, h, on, true, () -> c.preset = c.preset == index && presetAtStart < 0 ? -1 : index);
            name(t("preset." + PRESET_KEYS[i]), i == 2 ? t("recommended") : null, x + 18, y + 16, H2, inner);
            p.paragraph(t("preset." + PRESET_KEYS[i] + ".text"), x + 18, y + 48, inner, NOTE, on ? LIT_NOTE : MUTE);
            WizardModel.Preset preset = model.preset(i);
            String[][] table = {
                {t("preset.lumen"), t(preset.lumen() ? "on" : "off")},
                {"MegaLights", t(preset.megaLights() ? "on" : "off")},
                {t("preset.clouds"), t("clouds." + preset.clouds())},
                {t("preset.fog"), t(preset.fog() ? "on" : "off")},
                {t("preset.translucent"), t("translucent." + preset.translucentLight())}};
            boolean[] off = {!preset.lumen(), !preset.megaLights(), false, !preset.fog(), preset.translucentLight() == 0};
            double at = y + 48 + texts + 16;
            p.fill(x + 18, at, inner, 1, LINE);
            for (int r = 0; r < table.length; r++) {
                double value = UiPainter.width(table[r][1], NOTE, false);
                double size = UiPainter.fitted(table[r][0], inner - value - 8, NOTE, false);
                p.text(table[r][0], x + 18, at + 8 + (NOTE - size) * 0.8, size, false, MUTE);
                p.right(table[r][1], x + 18 + inner, at + 8, NOTE, false, off[r] ? OFF : TEXT);
                at += 37;
                p.fill(x + 18, at, inner, 1, LINE);
            }
        }
        note(t("preset.note"), X, y + h + 14, W, MUTE);
    }

    private void light() {
        heading(t("light.title"));
        double left = W - 604 - 28, y = Y + 50;
        p.text(t("light.rayTracing"), X, y, H2, true, TEXT);
        boolean supported = model.rayTracingSupported(), on = rayTracing();
        segments(List.of(
            new Choice("rt.on", t("withRecommended", t("on")), on, supported, () -> c.rayTracing = true),
            new Choice("rt.off", t("off"), !on, true, () -> c.rayTracing = false)), X, y + 34, left);
        String why = !supported ? "light.unsupported" : !lumen() ? c.preset == 0 ? "light.noLumenLow" : "light.noLumen" : !on ? "light.off" : "light.on";
        double notes = 2;
        for (String key : new String[] {"light.unsupported", "light.noLumenLow", "light.noLumen", "light.off", "light.on"}) {
            notes = Math.max(notes, UiPainter.wrap(t(key), left, NOTE).size());
        }
        note(t(why), X, y + 80, left, !supported || !lumen() ? WARN : MUTE);
        y += 80 + notes * NOTE * UiPainter.LINE + 8;
        p.text(t("light.mode"), X, y, H2, true, TEXT);
        y += 34;
        boolean choosable = on && lumen();
        for (int mode : LIGHTS) {
            String key = "light." + LIGHT_KEYS[mode];
            boolean lit = lighting() == mode;
            double texts = UiPainter.wrap(t(key + ".text"), left - 36, NOTE).size() * NOTE * UiPainter.LINE;
            double h = 12 + 25 + 2 + texts + 11;
            option("light" + mode, X, y, left, h, lit, choosable, () -> c.rayLighting = mode);
            String cost = t(key + ".cost");
            name(t(key), mode == WizardModel.LIGHT_SURFACE_CACHE ? t("recommended") : null, X + 18, y + 12, BODY, left - 36 - UiPainter.width(cost, NOTE, false) - 12);
            p.right(cost, X + left - 18, y + 13, NOTE, false, mode == WizardModel.LIGHT_SURFACE_CACHE ? GOOD : mode == WizardModel.LIGHT_ALL ? BAD : WARN);
            p.paragraph(t(key + ".text"), X + 18, y + 39, left - 36, NOTE, lit ? LIT_NOTE : MUTE);
            p.opaque();
            y += h + 8;
        }
        String picture = !on ? "light-software.jpg" : switch (lighting()) {
            case WizardModel.LIGHT_ALL -> "light-all.jpg";
            case WizardModel.LIGHT_REFLECTIONS -> "light-reflections.jpg";
            default -> "light-surface-cache.jpg";
        };
        double x = X + W - 604, top = Y + 52;
        p.image(image(picture, 602, 380), x + 1, top + 1);
        p.border(x, top, 604, 382, 1, LINE);
    }

    private void upscaling() {
        heading(t("up.title"));
        int link = model.link();
        if (link != WizardModel.LINK_READY) {
            boolean waiting = link == WizardModel.LINK_WAITING;
            String text = t(waiting ? "up.waiting.text" : "up.failed.text");
            double h = 18 + 28 + 4 + UiPainter.wrap(text, 680, BODY).size() * BODY * UiPainter.LINE + (waiting ? 14 + 22 : 0) + 18;
            box(X, Y + 58, 720, h);
            p.text(t(waiting ? "up.waiting" : "up.failed"), X + 20, Y + 76, H2, true, TEXT);
            double end = Y + 108 + p.paragraph(text, X + 20, Y + 108, 680, BODY, MUTE);
            if (waiting) {
                p.text(t("up.waiting.next"), X + 20, end + 14, NOTE, false, MUTE);
            }
            return;
        }
        double top = lead(t("up.lead"), Y + 42) + 16, y = top;
        String recommended = model.recommendedUpscaler();
        for (WizardModel.Upscaler upscaler : model.upscalers()) {
            String about = UiText.find(host.language(), "wizard.up." + upscaler.id() + ".text");
            y = upscalerOption("up." + upscaler.id(), upscaler.name(), upscaler.id().equals(recommended), about == null ? "" : about, y, c.upscaler.equals(upscaler.id()),
                () -> chooseUpscaler(upscaler));
        }
        upscalerOption("up.none", t("up.none"), false, t("up.none.text"), y, c.upscaler.isEmpty(), () -> chooseUpscaler(null));

        WizardModel.Upscaler chosen = upscaler();
        double x = X + 408, w = W - 408, inner = w - 40;
        if (chosen == null) {
            box(x, top, w, 18 + 28 + 4 + UiPainter.wrap(t("up.choose.text"), inner, BODY).size() * BODY * UiPainter.LINE + 18);
            p.text(t("up.choose"), x + 20, top + 18, H2, true, TEXT);
            p.paragraph(t("up.choose.text"), x + 20, top + 50, inner, BODY, MUTE);
            return;
        }
        // Measured first, for the box under it.
        UiPainter real = p;
        p = new UiPainter(null, true);
        double h = upscalerDetails(chosen, x + 20, top + 18, inner) - top + 18;
        p = real;
        box(x, top, w, h);
        upscalerDetails(chosen, x + 20, top + 18, inner);
    }

    private double upscalerOption(String id, String name, boolean recommended, String about, double y, boolean on, Runnable action) {
        double h = 14 + 28 + 2 + UiPainter.wrap(about, 344, NOTE).size() * NOTE * UiPainter.LINE + 14;
        option(id, X, y, 380, h, on, true, action);
        name(name, recommended ? t("recommended") : null, X + 18, y + 14, H2, 344);
        p.paragraph(about, X + 18, y + 44, 344, NOTE, on ? LIT_NOTE : MUTE);
        return y + h + 10;
    }

    /** The quality, the denoiser and the frame generation of an upscaler; returns where they end. */
    private double upscalerDetails(WizardModel.Upscaler chosen, double x, double y, double w) {
        p.text(t("up.quality", chosen.name()), x, y, H2, true, TEXT);
        List<Choice> modes = new ArrayList<>();
        for (WizardModel.Mode mode : chosen.modes()) {
            modes.add(new Choice("mode." + mode.id(), modeName(mode), mode.id().equals(c.upscalerMode), true, () -> c.upscalerMode = mode.id()));
        }
        if (!modes.isEmpty()) {
            segments(modes, x, y + 36, w);
        }
        y += 84;
        y += p.paragraph(t("up.quality.text"), x, y, w, NOTE, MUTE) + 20;
        if (chosen.hasDenoiser()) {
            boolean usable = chosen.denoiserSupported(), on = usable && c.denoiser;
            p.text(t("up." + chosen.id() + ".denoiser"), x, y, H2, true, TEXT);
            segments(List.of(new Choice("dn.on", t("on"), on, usable, () -> c.denoiser = true), new Choice("dn.off", t("off"), !on, usable, () -> c.denoiser = false)), x, y + 36, 240);
            y += 84;
            y += p.paragraph(t("up." + chosen.id() + (usable ? ".denoiser.text" : ".denoiser.unsupported")), x, y, w, NOTE, usable ? MUTE : WARN) + 20;
        }
        List<WizardModel.Mode> frames = chosen.frameGeneration().stream().filter(f -> !f.id().equals(WizardModel.FRAME_GENERATION_OFF)).toList();
        p.text(t("up.frames"), x, y, H2, true, TEXT);
        if (frames.isEmpty()) {
            return y + 32 + p.paragraph(t("up.frames.none"), x, y + 32, w, NOTE, MUTE);
        }
        String used = frameGeneration();
        List<Choice> choices = new ArrayList<>();
        choices.add(new Choice("fg.Off", t("off"), used.equals(WizardModel.FRAME_GENERATION_OFF), c.ueWindow, () -> c.frameGeneration = WizardModel.FRAME_GENERATION_OFF));
        for (WizardModel.Mode frame : frames) {
            choices.add(new Choice("fg." + frame.id(), modeName(frame), used.equals(frame.id()), c.ueWindow, () -> c.frameGeneration = frame.id()));
        }
        segments(choices, x, y + 36, Math.min(w, 120 * choices.size()));
        y += 84;
        y += p.paragraph(t(c.ueWindow ? "up.frames.text" : "up.frames.needsWindow"), x, y, w, NOTE, c.ueWindow ? MUTE : WARN);
        if (!c.ueWindow) {
            button("fg.window", t("up.frames.switch"), x, y + 10, false, true, model.ueWindowAvailable(), () -> c.ueWindow = true);
            y += 42;
        }
        return y;
    }

    /** How the render distance is judged: 0 to 4, each up to the distance in TIERS. */
    private static final int[] TIERS = {3, 5, 12, 16, Integer.MAX_VALUE};
    private static final int[] TIER_COLORS = {BAD, WARN, GOOD, WARN, BAD};

    private static int tier(int renderDistance) {
        int i = 0;
        while (renderDistance > TIERS[i]) {
            i++;
        }
        return i;
    }

    private void terrain() {
        heading(t("terrain.title"));
        double w = W - 330 - 32, y = Y + 46;
        double a = (w - 32) * 1.35 / 2.35, b = w - 32 - a;
        int max = Math.max(3, model.maxRenderDistance());
        p.text(t("terrain.renderDistance"), X, y, H2, true, TEXT);
        p.right(t("chunks", c.renderDistance), X + a, y, H2, true, TEXT);
        slider("rd", X, y + 28, a, 2, max, 1, c.renderDistance, v -> c.renderDistance = v, trackY -> {
            double from = X;
            for (int i = 0; i < TIERS.length && from < X + a; i++) {
                double to = TIERS[i] >= max ? X + a : X + 7 + (TIERS[i] + 0.5 - 2) / (max - 2) * (a - 14);
                p.fill(from, trackY, to - from, 6, TIER_COLORS[i]);
                from = to;
            }
        });
        int tier = tier(c.renderDistance);
        String judged = t("tier." + tier);
        double tagWidth = p.text(judged, X, y + 56, NOTE, true, TIER_COLORS[tier]) + 12;
        p.paragraph(t("tier." + tier + ".text"), X + tagWidth, y + 56, a - tagWidth, NOTE, TIER_COLORS[tier]);
        double bx = X + a + 32;
        p.text(t("terrain.bakeThreads"), bx, y, H2, true, TEXT);
        p.right(Integer.toString(c.bakeThreads), bx + b, y, H2, true, TEXT);
        slider("bake", bx, y + 28, b, model.minBakeThreads(), model.maxBakeThreads(), 1, c.bakeThreads, v -> c.bakeThreads = v, null);
        double rows = UiPainter.wrap(t("terrain.bakeThreads.text"), b, NOTE).size();
        for (int i = 0; i < TIERS.length; i++) {
            rows = Math.max(rows, UiPainter.wrap(t("tier." + i + ".text"), a - UiPainter.width(t("tier." + i), NOTE, true) - 12, NOTE).size());
        }
        note(t("terrain.bakeThreads.text"), bx, y + 56, b, MUTE);
        y += 56 + rows * NOTE * UiPainter.LINE + 10;
        double noteHeight = note(t("terrain.note"), X + 15, y, w - 15, MUTE);
        p.fill(X, y, 3, noteHeight, LAMP);
        y += noteHeight + 14;
        p.text(t("terrain.far"), X, y, H2, true, TEXT);
        y += 36;
        double[] share = {1.25, 1, 0.6};
        int[] modes = {WizardModel.FAR_TMCGI, WizardModel.FAR_DH, WizardModel.FAR_OFF};
        double unit = (w - 20) / (share[0] + share[1] + share[2]);
        double texts = 0;
        for (int i = 0; i < modes.length; i++) {
            texts = Math.max(texts, UiPainter.wrap(farText(modes[i]), unit * share[i] - 36, NOTE).size() * NOTE * UiPainter.LINE);
        }
        double h = 12 + 25 + 2 + texts + 12, x = X;
        for (int i = 0; i < modes.length; i++) {
            int mode = modes[i];
            double ow = unit * share[i];
            boolean on = c.farMode == mode;
            option("far" + mode, x, y, ow, h, on, mode != WizardModel.FAR_DH || model.distantHorizons(), () -> c.farMode = mode);
            name(t("far." + FAR_KEYS[mode]), mode == WizardModel.FAR_TMCGI ? t("recommended") : null, x + 18, y + 12, BODY, ow - 36);
            p.paragraph(farText(mode), x + 18, y + 39, ow - 36, NOTE, on ? LIT_NOTE : MUTE);
            p.opaque();
            x += ow + 10;
        }
        y += h + 12;
        if (c.farMode == WizardModel.FAR_TMCGI) {
            box(X, y, w, 74);
            double half = (w - 40 - 32) / 2;
            p.text(t("far.distance"), X + 20, y + 11, BODY, false, TEXT);
            p.right(t("chunks", farDistance()), X + 20 + half, y + 9, H2, true, TEXT);
            slider("farDistance", X + 20, y + 37, half, c.renderDistance, model.maxFarDistance(), 16, farDistance(), v -> c.farDistance = v, null);
            double fx = X + 20 + half + 32;
            p.text(t("far.threads"), fx, y + 11, BODY, false, TEXT);
            p.right(Integer.toString(c.farThreads), fx + half, y + 9, H2, true, TEXT);
            slider("farThreads", fx, y + 37, half, 1, model.maxFarThreads(), 1, c.farThreads, v -> c.farThreads = v, null);
        }
        map(X + W - 330, Y + 46);
    }

    private String farText(int mode) {
        return t(mode == WizardModel.FAR_DH && !model.distantHorizons() ? "far.dh.missing" : "far." + FAR_KEYS[mode] + ".text");
    }

    /** The world seen from above: the full blocks inside the circle, the far terrain around it. Not to scale. */
    private void map(double x, double y) {
        double size = 330, middle = size / 2;
        p.fill(x, y, size, size, 0xFF10161B);
        double near = radius(c.renderDistance, middle);
        double far = c.farMode == WizardModel.FAR_OFF ? 0 : radius(c.farMode == WizardModel.FAR_TMCGI ? farDistance() : 128, middle);
        for (int j = 0; j < 330; j += 10) {
            for (int i = 0; i < 330; i += 10) {
                double d = Math.hypot(i + 5 - middle, j + 5 - middle);
                double height = Math.sin(i * 0.031 + 1) + Math.sin(j * 0.027) + Math.sin((i + j) * 0.019);
                int kind = height > 0.6 ? 0 : height < -1 ? 1 : 2;
                int color = d < near ? new int[] {0xFFB98A45, 0xFF5FA0CC, 0xFF83B465}[kind] : d < far ? new int[] {0xFF5D4C33, 0xFF34526A, 0xFF435C3A}[kind] : 0xFF161D23;
                p.fill(x + i, y + j, 9, 9, color);
            }
        }
        p.draw(new Ellipse2D.Double(x + middle - near, y + middle - near, near * 2, near * 2), 2, LAMP);
        p.border(x, y, size, size, 1, LINE);
        reach(x + size, y + size);
    }

    private double radius(int chunks, double middle) {
        return Math.sqrt(Math.min(1, chunks / (double) model.maxFarDistance())) * (middle - 8);
    }

    private void translators() {
        heading(t("translators.title"));
        double y = lead(t("translators.lead"), Y + 42) + 16;
        String[] keys = {"mods", "translator", "renderer"};
        for (int i = 0; i < 3; i++) {
            double x = X + i * 412;
            p.fill(x, y, 360, 82, PANEL);
            p.border(x, y, 360, 82, 2, i == 1 ? LAMP : 0xFF5D6A75);
            String name = t("translators." + keys[i]), about = t("translators." + keys[i] + ".text", model.apiVersion());
            p.centered(name, x + 180, y + 12, UiPainter.fitted(name, 340, 20, true), true, TEXT);
            p.centered(about, x + 180, y + 45, UiPainter.fitted(about, 340, 15, false), false, MUTE);
            if (i > 0) {
                p.arrow(x - 46, x - 6, y + 41, LAMP);
            }
        }
        y += 98;
        p.image(image("translator.jpg", 558, 279), X + 1, y + 1);
        p.border(X, y, 560, 281, 1, LINE);
        double x = X + 584, w = W - 584, h = (281 - 14) / 2.0;
        String[] boxes = {"download", "write"};
        String[] links = {TRANSLATORS, RELEASES};
        for (int i = 0; i < 2; i++) {
            String link = links[i];
            double top = y + i * (h + 14);
            String text = t("translators." + boxes[i] + ".text");
            box(x, top, w, h);
            p.text(t("translators." + boxes[i]), x + 20, top + 13, H2, true, TEXT);
            // Two lines at most, smaller in a language that needs more.
            double size = BODY;
            while (size > 12 && UiPainter.wrap(text, w - 40, size).size() > (size > NOTE ? 1 : 2)) {
                size -= 0.5;
            }
            p.paragraph(text, x + 20, top + 43, w - 40, size, MUTE);
            button("link" + i, t("translators." + boxes[i] + ".open"), x + 20, top + h - 14 - 32, false, true, true, () -> host.openLink(link));
        }
        note(t("translators.warning"), X, y + 281 + 14, W, WARN);
    }

    private void performance() {
        heading(t("perf.title"));
        double y = lead(t("perf.lead"), Y + 42) + 22;
        double w = (W - 28) / 3;
        double rows = 0;
        for (int i = 1; i <= 3; i++) {
            rows = Math.max(rows, UiPainter.wrap(t("perf.step" + i + ".text"), w - 40, BODY).size());
        }
        double h = Math.max(170, 16 + 40 + 4 + 28 + 4 + rows * BODY * UiPainter.LINE + 18);
        for (int i = 1; i <= 3; i++) {
            double x = X + (i - 1) * (w + 14);
            box(x, y, w, h);
            p.text(Integer.toString(i), x + 20, y + 14, 26, true, LAMP);
            p.text(t("perf.step" + i), x + 20, y + 58, H2, true, TEXT);
            p.paragraph(t("perf.step" + i + ".text"), x + 20, y + 90, w - 40, BODY, MUTE);
        }
        y += h + 20;
        box(X, y, W, 84);
        p.text(t("perf.where"), X + 20, y + 16, NOTE, false, MUTE);
        p.text(t("perf.path"), X + 20, y + 39, 17, false, TEXT);
        String open = t("perf.open");
        button("folder", open, X + W - 20 - UiPainter.width(open, BODY, false) - 48, y + 20, false, false, true, () -> {
            java.nio.file.Path folder = model.recordings();
            if (folder != null) {
                host.openFolder(folder);
            }
        });
        note(t("perf.warning"), X, y + 84 + 18, W, WARN);
    }

    private void confirm() {
        heading(t("confirm.title"));
        double y = lead(t("confirm.lead"), Y + 42) + 20;
        WizardModel.Upscaler chosen = upscaler();
        String up = t("up.none");
        if (chosen != null) {
            up = t("list", chosen.name(), chosen.modes().stream().filter(m -> m.id().equals(c.upscalerMode)).findFirst().map(this::modeName).orElse(c.upscalerMode));
            if (chosen.hasDenoiser() && chosen.denoiserSupported() && c.denoiser) {
                up = t("list", up, t("up." + chosen.id() + ".denoiser"));
            }
        } else if (!c.upscaler.isEmpty()) {
            // The renderer did not come: the choice from before stays.
            up = c.upscaler.toUpperCase(java.util.Locale.ROOT);
        }
        String used = frameGeneration();
        String frames = used.equals(WizardModel.FRAME_GENERATION_OFF) ? t("off")
            : chosen == null ? used : chosen.frameGeneration().stream().filter(f -> f.id().equals(used)).findFirst().map(this::modeName).orElse(used);
        String far = t("far." + FAR_KEYS[c.farMode]);
        if (c.farMode == WizardModel.FAR_TMCGI) {
            far = t("list", t("list", far, t("chunks", farDistance())), t("threads", c.farThreads));
        }
        String[][] rows = {
            {"1", t("confirm.window"), c.ueWindow ? t("withNote", t("window.ue"), t("experimental")) : t("window.mc")},
            {"1", t("sync.title"), t("sync." + SYNC_KEYS[c.frameSync])},
            {"2", t("confirm.preset"), c.preset < 0 ? t("preset.custom") : t("preset." + PRESET_KEYS[c.preset])},
            {"3", t("light.rayTracing"), t(rayTracing() ? "on" : "off")},
            {"3", t("light.mode"), t("light." + LIGHT_KEYS[lighting()])},
            {"4", t("confirm.upscaler"), up},
            {"4", t("up.frames"), frames},
            {"5", t("confirm.renderDistance"), t("withNote", t("chunks", c.renderDistance), t("tier." + tier(c.renderDistance)))},
            {"5", t("terrain.bakeThreads"), Integer.toString(c.bakeThreads)},
            {"5", t("terrain.far"), far}};
        double w = (W - 40) / 2, h = 61;
        p.fill(X, y, W, 1, LINE);
        String change = t("confirm.change");
        double changeWidth = UiPainter.width(change, SMALL, false) + 28;
        for (int i = 0; i < rows.length; i++) {
            double x = X + (i % 2) * (w + 40), top = y + 1 + (i / 2) * h;
            int target = Integer.parseInt(rows[i][0]);
            double label = UiPainter.fitted(rows[i][1], 160, NOTE, false);
            p.text(rows[i][1], x, top + 19 + (NOTE - label) * 0.8, label, false, MUTE);
            double size = UiPainter.fitted(rows[i][2], w - 172 - changeWidth - 12, 17, false);
            p.text(rows[i][2], x + 172, top + 17 + (17 - size) * 0.8, size, false, TEXT);
            button("change" + i, change, x + w - changeWidth, top + 14, false, true, true, () -> go(target));
            p.fill(x, top + h - 1, w, 1, LINE);
        }
    }

    private void overlay(Graphics2D g, int width, int height) {
        // Over the whole window, not only the stage; nothing under it can be used.
        java.awt.geom.AffineTransform stage = g.getTransform();
        g.setTransform(new java.awt.geom.AffineTransform());
        g.setColor(new Color(7, 9, 11, 204));
        g.fillRect(0, 0, width, height);
        g.setTransform(stage);
        regions.clear();
        UiPainter real = p;
        p = new UiPainter(null, true);
        double h = overlayContent(0, 0);
        p = real;
        double w = overlayWidth() + 64, x = (STAGE_W - w) / 2, y = (STAGE_H - h - 56) / 2;
        box(x, y, w, h + 56);
        overlayContent(x + 32, y + 28);
    }

    private double overlayWidth() {
        return overlay == Overlay.LICENSE ? 960 : 696;
    }

    private double overlayContent(double x, double y) {
        double start = y, w = overlayWidth();
        switch (overlay) {
            case LICENSE -> {
                p.text(t("license.title"), x, y - 4.5, H1, true, TEXT);
                y += 50;
                for (String part : LicensesView.SUMMARY) {
                    p.text(t("license." + part), x, y, BODY, true, TEXT);
                    y += 26;
                    for (String line : t("license." + part + ".text").split("\n")) {
                        y += p.paragraph(line, x, y, w, NOTE, MUTE);
                    }
                    y += 10;
                }
                y += 8;
                double close = button("close", t("license.close"), x, y, true, false, true, () -> overlay = Overlay.NONE);
                button("fullText", t("license.fullText"), x + close + 12, y, false, false, true, () -> host.open(new LicensesView()));
                y += 44;
            }
            case RESTARTING -> {
                p.text(t("restart.title"), x, y - 4.5, H1, true, TEXT);
                y += 42;
                y += p.paragraph(t(model.required() ? "restart.text" : "restart.textReopened"), x, y, w, BODY, MUTE) + 14;
                y += p.paragraph(t("restart.again"), x, y, w, NOTE, MUTE);
            }
            default -> {
                p.text(t("manual.title"), x, y - 4.5, H1, true, TEXT);
                y += 42;
                y += p.paragraph(t("manual.text"), x, y, w, BODY, MUTE) + 14;
                y += p.paragraph(t("restart.again"), x, y, w, NOTE, MUTE) + 24;
                button("leave", t("done"), x, y, true, false, true, this::leave);
                y += 44;
            }
        }
        return y - start;
    }
}
