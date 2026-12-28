package dev.leon.tmcgiue.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The licenses and copyright notices: a list of everything the Bridge and the renderer are made with, and the full text of the chosen one. The first entry is TMCGI's own
 * summary, in the game's language; the others are the files of assets/tmcgi_ue_bridge/licenses as they are (tools/build-licenses.py makes them). Drawn as the setup
 * wizard is: into a picture of its own, in a stage of 1280 by 720 units.
 */
public final class LicensesView extends UiView {
    private static final int STAGE_W = 1280, STAGE_H = 720;
    private static final double X = 48, W = 1184, TOP = 92, BOTTOM = 632, LIST_W = 380, TEXT_X = X + LIST_W + 20, TEXT_W = W - LIST_W - 20;
    private static final double ROW = 30, PAD = 24, BAR = 10;
    private static final int NIGHT = 0xFF0D1115, PANEL = 0xFF161C22, RAISE = 0xFF1E262E, LINE = 0xFF303A44, TEXT = 0xFFE9EDF0, MUTE = 0xFF9AA7B2, LAMP = 0xFFFFB649,
        LAMP_DIM = 0xFF3A2D17, THUMB = 0xFF4A5661;
    private static final double H1 = 30, H2 = 18, BODY = 16, NOTE = 14.5, SMALL = 13;
    private static final String FOLDER = "/assets/tmcgi_ue_bridge/licenses/";
    /** The parts of the summary; the setup wizard shows the same. */
    static final String[] SUMMARY = {"bridge", "renderer", "unreal", "noWarranty", "thirdParty"};

    /** A line of the list: an entry, or with file null the name of the group of those under it. */
    private record Row(String name, String kind, String file) {
    }

    /** A line of the text. */
    private record Line(String text, double size, boolean bold, int color, double height) {
    }

    private final List<Row> rows = new ArrayList<>();
    private String language;
    private int chosen;
    private List<Line> lines = List.of();
    private double linesHeight;
    /** How far the list and the text are scrolled, in units of the stage. */
    private double listAt, textAt;
    /** The scroll bar that is held with the mouse: 0 none, 1 the list's, 2 the text's; and where on its thumb. */
    private int held;
    private double heldAt;

    private BufferedImage picture;
    private UiImage shown;
    private double scale = 1, offsetX, offsetY;
    private int pixelScale = 1;
    private boolean dirty = true;
    private boolean failed;
    private int hover = -1;
    private boolean overClose;

    @Override
    public String title() {
        return t("title");
    }

    @Override
    public boolean hidesHud() {
        return true;
    }

    private String t(String key) {
        return text("licenses." + key);
    }

    // What is shown.

    private void load() {
        language = host.language();
        rows.clear();
        rows.add(new Row(t("summary"), "", ""));
        String group = "";
        for (String line : read("index.txt").split("\n")) {
            String[] parts = line.split("\t", -1);
            if (parts.length < 4) {
                continue;
            }
            if (!parts[0].equals(group)) {
                group = parts[0];
                rows.add(new Row(t("group." + group), "", null));
            }
            rows.add(new Row(parts[1], parts[2], parts[3]));
        }
        choose(Math.min(chosen, rows.size() - 1));
    }

    private static String read(String file) {
        try (InputStream in = LicensesView.class.getResourceAsStream(FOLDER + file)) {
            return in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "");
        } catch (IOException e) {
            return "";
        }
    }

    private void choose(int row) {
        chosen = row;
        textAt = 0;
        lines = new ArrayList<>();
        double width = TEXT_W - 2 * PAD - BAR;
        if (rows.get(row).file.isEmpty()) {
            for (String part : SUMMARY) {
                add(text("wizard.license." + part), width, H2, true, TEXT);
                add("", width, 4, false, TEXT);
                add(text("wizard.license." + part + ".text"), width, BODY, false, MUTE);
                add("", width, 14, false, TEXT);
            }
            add(t("where"), width, BODY, false, MUTE);
        } else {
            add(read(rows.get(row).file).stripTrailing(), width, NOTE, false, 0xFFC9D2D9);
        }
        linesHeight = lines.stream().mapToDouble(Line::height).sum();
        // Kept in sight when it was chosen with the keyboard.
        listAt = clamp(Math.min(Math.max(listAt, (row + 1) * ROW - listRoom()), row * ROW), listMost());
        dirty = true;
    }

    private void add(String text, double width, double size, boolean bold, int color) {
        for (String line : text.split("\n", -1)) {
            // Most lines fit as they are: only the long ones are broken.
            List<String> parts = line.isEmpty() || UiPainter.width(line, size, bold) <= width ? List.of(line) : UiPainter.wrap(line, width, size);
            for (String part : parts) {
                lines.add(new Line(part, size, bold, color, size * UiPainter.LINE));
            }
        }
    }

    // Scrolling.

    private static double clamp(double value, double most) {
        return Math.max(0, Math.min(value, most));
    }

    private static double listRoom() {
        return BOTTOM - TOP - 16;
    }

    private static double textRoom() {
        return BOTTOM - TOP - 2 * PAD - 32;
    }

    private double listMost() {
        return Math.max(0, rows.size() * ROW - listRoom());
    }

    private double textMost() {
        return Math.max(0, linesHeight - textRoom());
    }

    private void scrollList(double to) {
        listAt = clamp(to, listMost());
        dirty = true;
    }

    private void scrollText(double to) {
        textAt = clamp(to, textMost());
        dirty = true;
    }

    /** The scroll bars: 1 the list's, 2 the text's. */
    private static double barX(int bar) {
        return bar == 1 ? X + LIST_W - BAR - 4 : TEXT_X + TEXT_W - BAR - 4;
    }

    private static double barTop(int bar) {
        return bar == 1 ? TOP + 8 : TOP + PAD + 32;
    }

    private static double room(int bar) {
        return bar == 1 ? listRoom() : textRoom();
    }

    private double most(int bar) {
        return bar == 1 ? listMost() : textMost();
    }

    private double thumbHeight(int bar) {
        return Math.max(36, room(bar) * room(bar) / (room(bar) + most(bar)));
    }

    private double thumbY(int bar) {
        return barTop(bar) + (room(bar) - thumbHeight(bar)) * (most(bar) == 0 ? 0 : (bar == 1 ? listAt : textAt) / most(bar));
    }

    private void drag(double y) {
        double way = room(held) - thumbHeight(held);
        double to = way <= 0 ? 0 : (y - heldAt - barTop(held)) / way * most(held);
        if (held == 1) {
            scrollList(to);
        } else {
            scrollText(to);
        }
    }

    // Input.

    private double stageX(double x) {
        return (x * pixelScale - offsetX) / scale;
    }

    private double stageY(double y) {
        return (y * pixelScale - offsetY) / scale;
    }

    private int rowAt(double x, double y) {
        if (x < X || x >= X + LIST_W - BAR - 6 || y < TOP + 8 || y >= TOP + 8 + listRoom()) {
            return -1;
        }
        int row = (int) ((y - TOP - 8 + listAt) / ROW);
        return row < rows.size() && rows.get(row).file != null ? row : -1;
    }

    private double closeWidth() {
        return UiPainter.width(t("close"), BODY, true) + 48;
    }

    private boolean onClose(double x, double y) {
        return x >= X + W - closeWidth() && x < X + W && y >= 648 && y < 692;
    }

    @Override
    public boolean mousePressed(double mouseX, double mouseY, int button) {
        if (button != 0 || failed || language == null) {
            return true;
        }
        double x = stageX(mouseX), y = stageY(mouseY);
        if (onClose(x, y)) {
            host.back();
            return true;
        }
        for (int bar = 1; bar <= 2; bar++) {
            if (most(bar) > 0 && x >= barX(bar) - 4 && x < barX(bar) + BAR + 4 && y >= barTop(bar) && y < barTop(bar) + room(bar)) {
                held = bar;
                double thumb = thumbY(bar), height = thumbHeight(bar);
                heldAt = y >= thumb && y < thumb + height ? y - thumb : height / 2;
                drag(y);
                return true;
            }
        }
        int row = rowAt(x, y);
        if (row >= 0) {
            choose(row);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button) {
        if (held != 0) {
            drag(stageY(y));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (held != 0) {
            held = 0;
            dirty = true;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (stageX(x) < TEXT_X) {
            scrollList(listAt - amount * 3 * ROW);
        } else {
            scrollText(textAt - amount * 3 * NOTE * UiPainter.LINE);
        }
        return true;
    }

    @Override
    public boolean key(UiKey key) {
        if (failed || language == null) {
            return false;
        }
        double line = NOTE * UiPainter.LINE;
        switch (key) {
            case UP -> next(-1);
            case DOWN, TAB -> next(1);
            case PAGE_UP -> scrollText(textAt - textRoom() + line);
            case PAGE_DOWN -> scrollText(textAt + textRoom() - line);
            case HOME -> scrollText(0);
            case END -> scrollText(textMost());
            default -> {
                return false;
            }
        }
        return true;
    }

    /** The next entry in the list, over the names of the groups. */
    private void next(int by) {
        for (int row = chosen + by; row >= 0 && row < rows.size(); row += by) {
            if (rows.get(row).file != null) {
                choose(row);
                return;
            }
        }
    }

    // Drawing.

    @Override
    public void render(UiCanvas canvas, int mouseX, int mouseY) {
        if (!failed) {
            try {
                show(canvas, mouseX, mouseY);
                return;
            } catch (RuntimeException | LinkageError | InternalError e) {
                // Java's drawing or the system's fonts are not usable here: the texts are still in the mod's file.
                failed = true;
            }
        }
        canvas.fill(0, 0, canvas.width(), canvas.height(), NIGHT);
        canvas.text(canvas.ellipsize(t("failed"), canvas.width() - 20), 10, 10, TEXT, false);
        canvas.text(canvas.ellipsize(FOLDER, canvas.width() - 20), 10, 24, MUTE, false);
    }

    private void show(UiCanvas canvas, int mouseX, int mouseY) {
        pixelScale = Math.max(1, canvas.pixelScale());
        int width = canvas.width() * pixelScale, height = canvas.height() * pixelScale;
        if (picture == null || picture.getWidth() != width || picture.getHeight() != height) {
            picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            shown = new UiImage(width, height, ((DataBufferInt) picture.getRaster().getDataBuffer()).getData());
            scale = Math.min(width / (double) STAGE_W, height / (double) STAGE_H);
            offsetX = Math.round((width - STAGE_W * scale) / 2);
            offsetY = Math.round((height - STAGE_H * scale) / 2);
            dirty = true;
        }
        if (language == null || !language.equals(host.language())) {
            load();
        }
        double x = stageX(mouseX + 0.5), y = stageY(mouseY + 0.5);
        int over = held == 0 ? rowAt(x, y) : -1;
        boolean close = held == 0 && onClose(x, y);
        if (over != hover || close != overClose) {
            hover = over;
            overClose = close;
            dirty = true;
        }
        if (dirty) {
            dirty = false;
            Graphics2D g = picture.createGraphics();
            try {
                draw(g, width, height);
            } finally {
                g.dispose();
            }
            shown.changed();
        }
        canvas.image(shown, 0, 0, canvas.width(), canvas.height());
    }

    private void draw(Graphics2D g, int width, int height) {
        g.setColor(new Color(NIGHT, true));
        g.fillRect(0, 0, width, height);
        UiPainter.quality(g);
        g.translate(offsetX, offsetY);
        g.scale(scale, scale);
        UiPainter p = new UiPainter(g, false);
        p.text(t("title"), X, 28, H1, true, TEXT);
        Shape all = g.getClip();

        p.fill(X, TOP, LIST_W, BOTTOM - TOP, PANEL);
        g.clip(new Rectangle2D.Double(X, TOP + 8, LIST_W, listRoom()));
        for (int i = (int) (listAt / ROW); i < rows.size() && i * ROW - listAt < listRoom(); i++) {
            Row row = rows.get(i);
            double y = TOP + 8 + i * ROW - listAt;
            if (row.file == null) {
                p.text(row.name, X + 16, y + 6, SMALL, true, LAMP);
                continue;
            }
            if (i == chosen || i == hover) {
                p.fill(X + 1, y, LIST_W - BAR - 8, ROW, i == chosen ? LAMP_DIM : RAISE);
            }
            if (i == chosen) {
                p.fill(X + 1, y, 3, ROW, LAMP);
            }
            double kind = UiPainter.width(row.kind, SMALL, false), room = LIST_W - BAR - 16 - 16 - 8;
            double size = UiPainter.fitted(row.name, room - (kind == 0 ? 0 : kind + 12), NOTE, false);
            p.text(row.name, X + 16, y + (ROW - size * UiPainter.LINE) / 2, size, false, i == chosen ? TEXT : 0xFFC9D2D9);
            p.right(row.kind, X + 16 + room, y + (ROW - SMALL * UiPainter.LINE) / 2, SMALL, false, MUTE);
        }
        g.setClip(all);
        p.border(X, TOP, LIST_W, BOTTOM - TOP, 1, LINE);
        bar(p, 1);

        p.fill(TEXT_X, TOP, TEXT_W, BOTTOM - TOP, PANEL);
        p.text(rows.get(chosen).name, TEXT_X + PAD, TOP + PAD - 8, H2, true, TEXT);
        p.right(rows.get(chosen).kind, TEXT_X + TEXT_W - PAD, TOP + PAD - 5, NOTE, false, MUTE);
        double top = TOP + PAD + 32, y = top - textAt;
        g.clip(new Rectangle2D.Double(TEXT_X, top, TEXT_W, textRoom()));
        for (Line line : lines) {
            if (y >= top + textRoom()) {
                break;
            }
            if (y + line.height > top) {
                p.text(line.text, TEXT_X + PAD, y, line.size, line.bold, line.color);
            }
            y += line.height;
        }
        g.setClip(all);
        p.border(TEXT_X, TOP, TEXT_W, BOTTOM - TOP, 1, LINE);
        bar(p, 2);

        double w = closeWidth(), x = X + W - w;
        p.fill(x, 648, w, 44, overClose ? 0xFFFFC56E : LAMP);
        p.centered(t("close"), x + w / 2, 648 + (44 - BODY * UiPainter.LINE) / 2, BODY, true, 0xFF1B1304);
    }

    private void bar(UiPainter p, int bar) {
        if (most(bar) > 0) {
            p.fill(barX(bar), barTop(bar), BAR, room(bar), RAISE);
            p.fill(barX(bar), thumbY(bar), BAR, thumbHeight(bar), held == bar ? MUTE : THUMB);
        }
    }

    // For the check of the page outside the game.

    BufferedImage picture() {
        return picture;
    }

    int entries() {
        return rows.size();
    }

    /** Shows an entry, scrolled to its end; false for the name of a group. */
    boolean show(int row, boolean end) {
        if (rows.get(row).file == null) {
            return false;
        }
        choose(row);
        if (end) {
            scrollText(textMost());
        }
        return true;
    }

    int shownLines() {
        return lines.size();
    }

    double scrolled() {
        return textAt;
    }
}
