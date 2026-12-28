package dev.leon.tmcgiue.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The picture filter picker. A bar at the top with the filter's name, arrows on both sides to go through the filters, and a small triangle under the name that opens
 * the full list, searchable by name. The picture of the world fills the rest, so each filter is seen as it is chosen; the mouse over the list shows its filters
 * before one is clicked. A bar at the bottom has the filter's intensity and Done. Original, the first in the list, is the renderer's own picture.
 */
public final class LutPickerView extends UiView {
    private static final int BAR_HEIGHT = 36;
    private static final int BOTTOM_HEIGHT = 24;
    private static final int NAME_WIDTH = 200;
    private static final int ARROW_SIZE = 16;
    private static final int PANEL_WIDTH = 240;
    private static final int SEARCH_HEIGHT = 14;
    private static final int ROW_HEIGHT = 12;
    private static final int SLIDER_WIDTH = 120;

    private static final int BAR = 0xB0000000;
    private static final int PANEL = 0xF0141414;
    private static final int BORDER = 0xFF4A4A4A;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFA8A8A8;
    private static final int DIM = 0xFF6A6A6A;
    private static final int ACCENT = 0xFF3FA9F5;
    private static final int HOVER = 0x30FFFFFF;
    private static final int CHOSEN = 0x803FA9F5;

    private final LutPickerModel model;
    private final UiTextField search = new UiTextField(64);

    /** A line of the list: a group's heading, or a filter (Original's id is empty). */
    private record Row(boolean heading, String id, String label) {
    }

    private List<Row> rows = List.of();
    private List<LutPickerModel.Entry> rowsFor;
    private String rowsQuery;

    private boolean open;
    private int scroll;
    /** The highlighted line of the list (the mouse's, or the arrow keys'), -1 for none. */
    private int cursor = -1;
    private boolean keyboard;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;
    /** What the renderer shows now: the chosen filter, or one tried out from the list. */
    private String showing;
    private boolean dragging;
    private int dragValue;

    // The layout of the last frame, for the mouse.
    private int width;
    private int height;
    private int panelX0;
    private int panelX1;
    private int panelY0;
    private int panelY1;
    private int listY0;
    private int listY1;
    private int sliderX0;
    private int sliderX1;
    private int doneX0;
    private int doneX1;

    public LutPickerView(LutPickerModel model) {
        this.model = model;
        this.showing = model.chosen();
    }

    // Texts.

    @Override
    public String title() {
        return text("lut.title");
    }

    private String originalName() {
        return text("lut.original");
    }

    /** The group's name in the game's language (lutGroup.<folders with dots>), or its folders. */
    private String groupName(String group) {
        String name = UiText.find(host == null ? null : host.language(), "lutGroup." + group.replace('/', '.'));
        return name != null ? name : group.replace("/", " · ");
    }

    private LutPickerModel.Entry entry(String id) {
        for (LutPickerModel.Entry entry : model.entries()) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    /** All the choices in order, Original first: what the arrows go through. */
    private List<String> ids() {
        List<String> ids = new ArrayList<>();
        ids.add("");
        for (LutPickerModel.Entry entry : model.entries()) {
            ids.add(entry.id());
        }
        return ids;
    }

    /** The list's lines for the search text, made again only when it or the renderer's filters changed. */
    private List<Row> rows() {
        List<LutPickerModel.Entry> entries = model.entries();
        String query = search.text().trim().toLowerCase(Locale.ROOT);
        if (entries == rowsFor && query.equals(rowsQuery)) {
            return rows;
        }
        List<Row> out = new ArrayList<>();
        String original = originalName();
        String originalHint = text("lut.originalHint");
        if (query.isEmpty() || matches(original, query) || matches(originalHint, query) || matches("original", query)) {
            out.add(new Row(false, "", original));
        }
        String group = null;
        for (LutPickerModel.Entry entry : entries) {
            String groupLabel = groupName(entry.group());
            if (!query.isEmpty() && !matches(entry.name(), query) && !matches(groupLabel, query) && !matches(entry.group(), query)) {
                continue;
            }
            if (!entry.group().equals(group)) {
                group = entry.group();
                out.add(new Row(true, null, groupLabel));
            }
            out.add(new Row(false, entry.id(), entry.name()));
        }
        rows = out;
        rowsFor = entries;
        rowsQuery = query;
        return rows;
    }

    private static boolean matches(String text, String query) {
        return text.toLowerCase(Locale.ROOT).contains(query);
    }

    // Choosing.

    private void choose(String id) {
        model.choose(id);
        showing = id;
    }

    private void show(String id) {
        if (!id.equals(showing)) {
            model.preview(id);
            showing = id;
        }
    }

    private void step(int direction) {
        List<String> ids = ids();
        int index = Math.max(0, ids.indexOf(model.chosen()));
        choose(ids.get(Math.floorMod(index + direction, ids.size())));
    }

    private void openList() {
        open = true;
        search.clear();
        keyboard = false;
        List<Row> lines = rows();
        cursor = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).heading() && lines.get(i).id().equals(model.chosen())) {
                cursor = i;
            }
        }
        // The chosen filter in the middle of the list.
        scroll = cursor < 0 ? 0 : cursor * ROW_HEIGHT - 4 * ROW_HEIGHT;
        // The search field takes typing from now on; where it is, renderList tells each frame.
    }

    private void closeList() {
        open = false;
        cursor = -1;
        search.clear();
        show(model.chosen());
        if (host != null) {
            host.textInput(false, 0, 0, 0, 0);
        }
    }

    /** The next filter line from the cursor in the direction (headings are passed over), or the cursor itself at an end. */
    private int moveCursor(int from, int direction, int steps) {
        List<Row> lines = rows();
        int at = from;
        int index = from < 0 ? (direction > 0 ? -1 : lines.size()) : from;
        while (steps > 0) {
            index += direction;
            if (index < 0 || index >= lines.size()) {
                break;
            }
            if (!lines.get(index).heading()) {
                at = index;
                steps--;
            }
        }
        return at;
    }

    private void scrollTo(int line) {
        int view = listY1 - listY0;
        if (line * ROW_HEIGHT < scroll) {
            scroll = line * ROW_HEIGHT;
        } else if ((line + 1) * ROW_HEIGHT > scroll + view) {
            scroll = (line + 1) * ROW_HEIGHT - view;
        }
    }

    private int intensityAt(double x) {
        double t = (x - sliderX0) / Math.max(1.0, sliderX1 - sliderX0);
        return (int) Math.round(Math.max(0.0, Math.min(1.0, t)) * 100.0);
    }

    // Drawing.

    @Override
    public void render(UiCanvas canvas, int mouseX, int mouseY) {
        width = canvas.width();
        height = canvas.height();
        int cx = width / 2;

        // The top bar: the arrows, the name and its group, the triangle.
        canvas.fill(0, 0, width, BAR_HEIGHT, BAR);
        String chosenName;
        String chosenGroup;
        if (showing.isEmpty()) {
            chosenName = originalName();
            chosenGroup = text("lut.originalHint");
        } else {
            LutPickerModel.Entry entry = entry(showing);
            chosenName = entry != null ? entry.name() : showing.substring(showing.lastIndexOf('/') + 1);
            chosenGroup = entry != null ? groupName(entry.group()) : "";
        }
        String name = canvas.ellipsize(chosenName, NAME_WIDTH);
        canvas.text(name, cx - canvas.textWidth(name) / 2, 6, WHITE, true);
        String group = canvas.ellipsize(chosenGroup, NAME_WIDTH);
        canvas.text(group, cx - canvas.textWidth(group) / 2, 17, GREY, true);
        int leftX0 = cx - NAME_WIDTH / 2 - ARROW_SIZE - 6;
        int rightX0 = cx + NAME_WIDTH / 2 + 6;
        drawArrow(canvas, leftX0, UiCanvas.POINT_LEFT, mouseX, mouseY);
        drawArrow(canvas, rightX0, UiCanvas.POINT_RIGHT, mouseX, mouseY);
        boolean overTriangle = inside(mouseX, mouseY, cx - 10, 26, cx + 10, BAR_HEIGHT);
        if (overTriangle || open) {
            canvas.fill(cx - 8, 26, cx + 9, BAR_HEIGHT - 1, HOVER);
        }
        canvas.triangle(cx, 31, 7, UiCanvas.POINT_DOWN, open || overTriangle ? WHITE : GREY);

        // The bottom bar: the intensity, the keys, Done.
        int barY = height - BOTTOM_HEIGHT;
        canvas.fill(0, barY, width, height, BAR);
        boolean original = model.chosen().isEmpty();
        int textY = barY + (BOTTOM_HEIGHT - canvas.lineHeight()) / 2 + 1;
        String label = text("lut.intensity");
        canvas.text(label, 8, textY, original ? DIM : WHITE, true);
        sliderX0 = 8 + canvas.textWidth(label) + 8;
        sliderX1 = sliderX0 + SLIDER_WIDTH;
        int value = dragging ? dragValue : model.intensity();
        int trackY = barY + BOTTOM_HEIGHT / 2;
        canvas.fill(sliderX0, trackY - 1, sliderX1, trackY + 1, original ? DIM : 0xFF808080);
        int knob = sliderX0 + Math.round((sliderX1 - sliderX0) * value / 100.0f);
        if (!original) {
            canvas.fill(sliderX0, trackY - 1, knob, trackY + 1, ACCENT);
        }
        boolean overSlider = !original && inside(mouseX, mouseY, sliderX0 - 4, barY, sliderX1 + 4, height);
        canvas.fill(knob - 2, trackY - 5, knob + 2, trackY + 5, original ? DIM : overSlider || dragging ? WHITE : 0xFFD0D0D0);
        canvas.text(value + "%", sliderX1 + 8, textY, original ? DIM : WHITE, true);
        String done = text("lut.done");
        int doneWidth = canvas.textWidth(done) + 20;
        doneX1 = width - 8;
        doneX0 = doneX1 - doneWidth;
        boolean overDone = inside(mouseX, mouseY, doneX0, barY + 4, doneX1, height - 4);
        canvas.fill(doneX0, barY + 4, doneX1, height - 4, overDone ? 0xFF5A5A5A : 0xFF3A3A3A);
        canvas.outline(doneX0, barY + 4, doneX1, height - 4, overDone ? WHITE : BORDER);
        canvas.text(done, doneX0 + (doneWidth - canvas.textWidth(done)) / 2, textY, WHITE, false);
        String hint = text("lut.hint");
        int hintX = doneX0 - 10 - canvas.textWidth(hint);
        if (hintX > sliderX1 + 40) {
            canvas.text(hint, hintX, textY, GREY, true);
        }

        if (open) {
            renderList(canvas, mouseX, mouseY);
        }
        lastMouseX = mouseX;
        lastMouseY = mouseY;
    }

    private void drawArrow(UiCanvas canvas, int x0, int direction, int mouseX, int mouseY) {
        int y0 = 6;
        boolean over = inside(mouseX, mouseY, x0, y0, x0 + ARROW_SIZE, y0 + ARROW_SIZE + 4);
        canvas.fill(x0, y0, x0 + ARROW_SIZE, y0 + ARROW_SIZE + 4, over ? 0x60FFFFFF : 0x30FFFFFF);
        canvas.triangle(x0 + ARROW_SIZE / 2, y0 + (ARROW_SIZE + 4) / 2, 9, direction, over ? WHITE : GREY);
    }

    private void renderList(UiCanvas canvas, int mouseX, int mouseY) {
        int cx = width / 2;
        panelX0 = Math.max(4, cx - PANEL_WIDTH / 2);
        panelX1 = Math.min(width - 4, cx + PANEL_WIDTH / 2);
        panelY0 = BAR_HEIGHT + 2;
        listY0 = panelY0 + SEARCH_HEIGHT + 8;
        List<Row> lines = rows();
        int bottom = height - BOTTOM_HEIGHT - 4;
        int wanted = Math.max(1, lines.size()) * ROW_HEIGHT;
        listY1 = Math.min(listY0 + wanted, Math.max(listY0 + ROW_HEIGHT, bottom - 3));
        panelY1 = listY1 + 3;
        int view = listY1 - listY0;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, lines.size() * ROW_HEIGHT - view)));

        canvas.fill(panelX0, panelY0, panelX1, panelY1, PANEL);
        canvas.outline(panelX0, panelY0, panelX1, panelY1, BORDER);
        search.render(canvas, panelX0 + 4, panelY0 + 4, panelX1 - 4, panelY0 + 4 + SEARCH_HEIGHT, text("lut.search"), true);
        if (host != null) {
            host.textInput(true, panelX0 + 4, panelY0 + 4, panelX1 - 4, panelY0 + 4 + SEARCH_HEIGHT);
        }

        // The mouse over a filter shows it; leaving the list shows the chosen one again (unless the arrow keys lead).
        boolean moved = mouseX != lastMouseX || mouseY != lastMouseY;
        if (moved) {
            keyboard = false;
        }
        boolean overList = inside(mouseX, mouseY, panelX0, listY0, panelX1, listY1);
        if (!keyboard) {
            int line = overList ? (mouseY - listY0 + scroll) / ROW_HEIGHT : -1;
            cursor = line >= 0 && line < lines.size() && !lines.get(line).heading() ? line : -1;
        }
        if (cursor >= 0 && cursor < lines.size()) {
            show(lines.get(cursor).id());
        } else if (!keyboard) {
            show(model.chosen());
        }

        boolean scrollbar = lines.size() * ROW_HEIGHT > view;
        int rowX1 = panelX1 - (scrollbar ? 6 : 2);
        canvas.pushClip(panelX0 + 1, listY0, panelX1 - 1, listY1);
        if (lines.isEmpty()) {
            canvas.text(text("lut.noMatch"), panelX0 + 8, listY0 + 2, GREY, false);
        }
        int first = scroll / ROW_HEIGHT;
        for (int i = first; i < lines.size(); i++) {
            int y = listY0 + i * ROW_HEIGHT - scroll;
            if (y >= listY1) {
                break;
            }
            Row row = lines.get(i);
            if (row.heading()) {
                canvas.text(canvas.ellipsize(row.label(), rowX1 - panelX0 - 10), panelX0 + 5, y + 2, ACCENT, false);
                continue;
            }
            if (row.id().equals(model.chosen())) {
                canvas.fill(panelX0 + 2, y, rowX1, y + ROW_HEIGHT, CHOSEN);
            }
            if (i == cursor) {
                canvas.fill(panelX0 + 2, y, rowX1, y + ROW_HEIGHT, HOVER);
            }
            canvas.text(canvas.ellipsize(row.label(), rowX1 - panelX0 - 16), panelX0 + 12, y + 2, row.id().isEmpty() ? 0xFFFFE080 : WHITE, false);
        }
        if (model.entries().isEmpty() && search.text().isEmpty()) {
            int y = listY0 + lines.size() * ROW_HEIGHT - scroll;
            if (y < listY1) {
                canvas.text(text("lut.waiting"), panelX0 + 8, y + 2, GREY, false);
            }
        }
        canvas.popClip();
        if (scrollbar) {
            int total = lines.size() * ROW_HEIGHT;
            int thumb = Math.max(10, view * view / total);
            int thumbY = listY0 + (view - thumb) * scroll / Math.max(1, total - view);
            canvas.fill(panelX1 - 5, listY0, panelX1 - 2, listY1, 0x40FFFFFF);
            canvas.fill(panelX1 - 5, thumbY, panelX1 - 2, thumbY + thumb, 0xFFB0B0B0);
        }
    }

    // Input.

    @Override
    public boolean mousePressed(double x, double y, int button) {
        if (button != 0) {
            return false;
        }
        int cx = width / 2;
        boolean onTriangle = inside(x, y, cx - 10, 26, cx + 10, BAR_HEIGHT);
        if (open) {
            if (inside(x, y, panelX0, listY0, panelX1, listY1)) {
                List<Row> lines = rows();
                int line = (int) ((y - listY0 + scroll) / ROW_HEIGHT);
                if (line >= 0 && line < lines.size() && !lines.get(line).heading()) {
                    choose(lines.get(line).id());
                    closeList();
                }
                return true;
            }
            if (inside(x, y, panelX0, panelY0, panelX1, panelY1)) {
                return true;
            }
            closeList();
            return true;
        }
        if (onTriangle || inside(x, y, cx - NAME_WIDTH / 2, 4, cx + NAME_WIDTH / 2, 26)) {
            openList();
            return true;
        }
        int leftX0 = cx - NAME_WIDTH / 2 - ARROW_SIZE - 6;
        int rightX0 = cx + NAME_WIDTH / 2 + 6;
        if (inside(x, y, leftX0, 6, leftX0 + ARROW_SIZE, 6 + ARROW_SIZE + 4)) {
            step(-1);
            return true;
        }
        if (inside(x, y, rightX0, 6, rightX0 + ARROW_SIZE, 6 + ARROW_SIZE + 4)) {
            step(1);
            return true;
        }
        int barY = height - BOTTOM_HEIGHT;
        if (!model.chosen().isEmpty() && inside(x, y, sliderX0 - 4, barY, sliderX1 + 4, height)) {
            dragging = true;
            dragValue = intensityAt(x);
            model.previewIntensity(dragValue);
            return true;
        }
        if (inside(x, y, doneX0, barY + 4, doneX1, height - 4)) {
            host.back();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button) {
        if (dragging) {
            int value = intensityAt(x);
            if (value != dragValue) {
                dragValue = value;
                model.previewIntensity(value);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (dragging) {
            dragging = false;
            model.chooseIntensity(dragValue);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (open && inside(x, y, panelX0, panelY0, panelX1, panelY1)) {
            scroll -= (int) Math.round(amount * ROW_HEIGHT * 3);
            // The list moves under the mouse: the line under it is found again on the next frame.
            keyboard = false;
            return true;
        }
        if (!open && y < BAR_HEIGHT) {
            step(amount > 0 ? -1 : 1);
            return true;
        }
        int barY = height - BOTTOM_HEIGHT;
        if (!open && !model.chosen().isEmpty() && inside(x, y, sliderX0 - 4, barY, sliderX1 + 4, height)) {
            model.chooseIntensity(Math.max(0, Math.min(100, model.intensity() + (amount > 0 ? 5 : -5))));
            return true;
        }
        return false;
    }

    @Override
    public boolean key(UiKey key) {
        if (!open) {
            switch (key) {
                case LEFT -> step(-1);
                case RIGHT -> step(1);
                case ENTER, DOWN -> openList();
                default -> {
                    return false;
                }
            }
            return true;
        }
        List<Row> lines = rows();
        switch (key) {
            case UP, DOWN, PAGE_UP, PAGE_DOWN -> {
                int direction = key == UiKey.UP || key == UiKey.PAGE_UP ? -1 : 1;
                int steps = key == UiKey.PAGE_UP || key == UiKey.PAGE_DOWN ? 10 : 1;
                cursor = moveCursor(cursor, direction, steps);
                keyboard = true;
                if (cursor >= 0) {
                    scrollTo(cursor);
                }
                return true;
            }
            case ENTER -> {
                int line = cursor >= 0 ? cursor : moveCursor(-1, 1, 1);
                if (line >= 0 && line < lines.size() && !lines.get(line).heading()) {
                    choose(lines.get(line).id());
                }
                closeList();
                return true;
            }
            default -> {
                String before = search.text();
                boolean used = search.key(key, host);
                if (!before.equals(search.text())) {
                    searchChanged();
                }
                return used;
            }
        }
    }

    @Override
    public boolean character(int codePoint) {
        if (!open) {
            // Typing opens the list with the search.
            openList();
        }
        if (search.character(codePoint)) {
            searchChanged();
        }
        return true;
    }

    private void searchChanged() {
        scroll = 0;
        keyboard = true;
        cursor = moveCursor(-1, 1, 1);
    }

    @Override
    public boolean escape() {
        if (open) {
            closeList();
            return true;
        }
        return false;
    }

    @Override
    public void closed() {
        if (dragging) {
            dragging = false;
            model.chooseIntensity(dragValue);
        }
        if (open) {
            closeList();
        }
        show(model.chosen());
    }
}
