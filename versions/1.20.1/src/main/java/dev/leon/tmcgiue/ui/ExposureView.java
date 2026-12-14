package dev.leon.tmcgiue.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * The exposure of the picture: a half transparent bar on the left with the sliders, and to the right of it nothing but the renderer's picture (the game's HUD is left
 * out while this is open, hidesHud), so each change is seen as it is made. Under the sliders is what the one under the mouse does.
 */
public final class ExposureView extends UiView {
    private static final int BAR_WIDTH = 160;
    private static final int MARGIN = 10;
    private static final int FIRST_ROW = 26;
    private static final int ROW_HEIGHT = 28;
    /** The track's middle, from the row's top. */
    private static final int TRACK = 16;
    private static final int BUTTON_HEIGHT = 16;

    private static final int BAR = 0x90000000;
    private static final int BORDER = 0xFF4A4A4A;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFA8A8A8;
    private static final int DIM = 0xFF6A6A6A;
    private static final int ACCENT = 0xFF3FA9F5;
    private static final int HOVER = 0x20FFFFFF;

    private final ExposureModel model;

    /** The slider the keys change (and the last one the mouse was on). */
    private int selected;
    /** The slider held with the mouse, -1 for none, and its value. */
    private int dragging = -1;
    private int dragValue;

    // The layout of the last frame, for the mouse.
    private int barX1;
    private int resetY0;
    private int doneY0;

    public ExposureView(ExposureModel model) {
        this.model = model;
    }

    @Override
    public String title() {
        return text("exposure.title");
    }

    @Override
    public boolean hidesHud() {
        return true;
    }

    private int rowAt(double x, double y) {
        if (!inside(x, y, 0, FIRST_ROW, barX1, FIRST_ROW + model.settings().size() * ROW_HEIGHT)) {
            return -1;
        }
        return (int) ((y - FIRST_ROW) / ROW_HEIGHT);
    }

    /** The value under x on the slider's track, on its steps. */
    private int valueAt(ExposureModel.Setting setting, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - MARGIN) / Math.max(1.0, barX1 - 2.0 * MARGIN)));
        return setting.min() + (int) Math.round(t * (setting.max() - setting.min()) / setting.step()) * setting.step();
    }

    private void step(int row, int steps) {
        ExposureModel.Setting setting = model.settings().get(row);
        int value = Math.max(setting.min(), Math.min(setting.max(), model.value(setting) + steps * setting.step()));
        if (value != model.value(setting)) {
            model.choose(setting, value);
        }
    }

    @Override
    public void render(UiCanvas canvas, int mouseX, int mouseY) {
        int height = canvas.height();
        barX1 = Math.min(BAR_WIDTH, canvas.width() / 2);
        int x1 = barX1 - MARGIN;
        doneY0 = height - MARGIN - BUTTON_HEIGHT;
        resetY0 = doneY0 - 4 - BUTTON_HEIGHT;

        canvas.fill(0, 0, barX1, height, BAR);
        canvas.text(canvas.ellipsize(title(), x1 - MARGIN), MARGIN, 10, WHITE, true);

        List<ExposureModel.Setting> settings = model.settings();
        int over = dragging >= 0 ? dragging : rowAt(mouseX, mouseY);
        if (over >= 0) {
            selected = over;
        }
        for (int i = 0; i < settings.size(); i++) {
            ExposureModel.Setting setting = settings.get(i);
            int y = FIRST_ROW + i * ROW_HEIGHT;
            int value = dragging == i ? dragValue : model.value(setting);
            if (i == selected) {
                canvas.fill(0, y, barX1, y + ROW_HEIGHT - 2, HOVER);
            }
            String label = model.label(setting, value);
            canvas.text(canvas.ellipsize(text("exposure." + setting.key()), x1 - MARGIN - canvas.textWidth(label) - 4), MARGIN, y + 3, WHITE, true);
            canvas.text(label, x1 - canvas.textWidth(label), y + 3, WHITE, true);
            int trackY = y + TRACK + 2;
            int knob = MARGIN + Math.round((x1 - MARGIN) * (value - setting.min()) / (float) (setting.max() - setting.min()));
            canvas.fill(MARGIN, trackY - 1, x1, trackY + 1, 0xFF808080);
            // From the middle where the range has both signs: to the left is less, to the right more.
            int from = setting.min() < 0 ? MARGIN + Math.round((x1 - MARGIN) * -setting.min() / (float) (setting.max() - setting.min())) : MARGIN;
            canvas.fill(Math.min(from, knob), trackY - 1, Math.max(from, knob), trackY + 1, ACCENT);
            canvas.fill(knob - 2, trackY - 4, knob + 2, trackY + 4, over == i ? WHITE : 0xFFD0D0D0);
        }

        int y = FIRST_ROW + settings.size() * ROW_HEIGHT + 4;
        for (String line : wrap(canvas, text("exposure." + settings.get(selected).key() + ".hint"), x1 - MARGIN)) {
            if (y + canvas.lineHeight() > resetY0 - 2) {
                break;
            }
            canvas.text(line, MARGIN, y, GREY, true);
            y += canvas.lineHeight() + 1;
        }

        button(canvas, text("exposure.reset"), resetY0, !model.isDefault(), mouseX, mouseY);
        button(canvas, text("exposure.done"), doneY0, true, mouseX, mouseY);
    }

    private void button(UiCanvas canvas, String label, int y0, boolean enabled, int mouseX, int mouseY) {
        int x1 = barX1 - MARGIN;
        boolean over = enabled && dragging < 0 && inside(mouseX, mouseY, MARGIN, y0, x1, y0 + BUTTON_HEIGHT);
        canvas.fill(MARGIN, y0, x1, y0 + BUTTON_HEIGHT, over ? 0xC05A5A5A : 0xA03A3A3A);
        canvas.outline(MARGIN, y0, x1, y0 + BUTTON_HEIGHT, over ? WHITE : BORDER);
        String shown = canvas.ellipsize(label, x1 - MARGIN - 4);
        canvas.text(shown, (MARGIN + x1 - canvas.textWidth(shown)) / 2, y0 + (BUTTON_HEIGHT - canvas.lineHeight()) / 2 + 1, enabled ? WHITE : DIM, false);
    }

    /** The text in lines of at most width, broken after a space where the line has one (Chinese has none and is broken anywhere). */
    private static List<String> wrap(UiCanvas canvas, String text, int width) {
        List<String> lines = new ArrayList<>();
        String rest = text;
        while (!rest.isEmpty()) {
            String line = canvas.fit(rest, width);
            if (line.isEmpty()) {
                break;
            }
            if (line.length() < rest.length() && rest.charAt(line.length()) != ' ') {
                int space = line.lastIndexOf(' ');
                if (space > 0) {
                    line = line.substring(0, space);
                }
            }
            lines.add(line);
            rest = rest.substring(line.length()).stripLeading();
        }
        return lines;
    }

    @Override
    public boolean mousePressed(double x, double y, int button) {
        if (button != 0) {
            return false;
        }
        int row = rowAt(x, y);
        if (row >= 0) {
            ExposureModel.Setting setting = model.settings().get(row);
            dragging = row;
            dragValue = valueAt(setting, x);
            model.preview(setting, dragValue);
            return true;
        }
        if (inside(x, y, MARGIN, resetY0, barX1 - MARGIN, resetY0 + BUTTON_HEIGHT)) {
            if (!model.isDefault()) {
                model.reset();
            }
            return true;
        }
        if (inside(x, y, MARGIN, doneY0, barX1 - MARGIN, doneY0 + BUTTON_HEIGHT)) {
            host.back();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button) {
        if (dragging < 0) {
            return false;
        }
        ExposureModel.Setting setting = model.settings().get(dragging);
        int value = valueAt(setting, x);
        if (value != dragValue) {
            dragValue = value;
            model.preview(setting, value);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (dragging < 0 || button != 0) {
            return false;
        }
        endDrag();
        return true;
    }

    private void endDrag() {
        ExposureModel.Setting setting = model.settings().get(dragging);
        dragging = -1;
        model.choose(setting, dragValue);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        int row = rowAt(x, y);
        if (row < 0 || dragging >= 0 || amount == 0.0) {
            return false;
        }
        step(row, amount > 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean key(UiKey key) {
        if (dragging >= 0) {
            return false;
        }
        int count = model.settings().size();
        switch (key) {
            case UP -> selected = Math.floorMod(selected - 1, count);
            case DOWN, TAB -> selected = Math.floorMod(selected + 1, count);
            case LEFT -> step(selected, -1);
            case RIGHT -> step(selected, 1);
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void closed() {
        if (dragging >= 0) {
            endDrag();
        }
    }
}
