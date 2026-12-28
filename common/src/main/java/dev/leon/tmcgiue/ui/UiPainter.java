package dev.leon.tmcgiue.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Draws a page of the mod's own interface with Java's 2D graphics and the system's fonts into a picture (the setup wizard), so that it looks the same in every
 * Minecraft version and at every GUI scale. Positions are in the page's own units (the stage), which the caller scales to the picture. Text is placed as in a web
 * page: y is the top of the line, whose height is 1.55 times the size.
 */
final class UiPainter {
    static final double LINE = 1.55;

    private static final Map<String, Font> FONTS = new HashMap<>();
    /** Without hinting to the pixels: the measures are the same at every scale, so the lines break in the same places. */
    private static final FontRenderContext MEASURE = new FontRenderContext(new AffineTransform(), true, true);
    private static final Map<String, List<String>> WRAPPED = new HashMap<>();

    private final Graphics2D g;
    /** Only measured: nothing is drawn. */
    final boolean dry;

    UiPainter(Graphics2D g, boolean dry) {
        this.g = g;
        this.dry = dry;
    }

    static void quality(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    /** The system's interface font with Chinese in it, or Java's own choice when none of the known ones is there. */
    static synchronized Font font(boolean bold) {
        return FONTS.computeIfAbsent(bold ? "bold" : "plain", key -> {
            int style = bold ? Font.BOLD : Font.PLAIN;
            for (String name : new String[] {"PingFang SC", "Microsoft YaHei UI", "Microsoft YaHei", "Noto Sans CJK SC", "Source Han Sans SC", "Hiragino Sans GB"}) {
                Font font = new Font(name, style, 16);
                if (font.getFamily(Locale.ENGLISH).equalsIgnoreCase(name) && font.canDisplay('\u8bbe')) {
                    return font;
                }
            }
            return new Font(Font.SANS_SERIF, style, 16);
        });
    }

    private static Font font(double size, boolean bold) {
        return font(bold).deriveFont((float) size);
    }

    static double width(String text, double size, boolean bold) {
        return text.isEmpty() ? 0 : font(size, bold).getStringBounds(text, MEASURE).getWidth();
    }

    /** One line, its left at x; returns its width. */
    double text(String text, double x, double y, double size, boolean bold, int argb) {
        if (!dry && !text.isEmpty()) {
            Font font = font(size, bold);
            LineMetrics metrics = font.getLineMetrics("Ag\u8bbe", MEASURE);
            g.setFont(font);
            g.setColor(color(argb));
            g.drawString(text, (float) x, (float) (y + (size * LINE - metrics.getAscent() - metrics.getDescent()) / 2 + metrics.getAscent()));
        }
        return width(text, size, bold);
    }

    void centered(String text, double cx, double y, double size, boolean bold, int argb) {
        text(text, cx - width(text, size, bold) / 2, y, size, bold, argb);
    }

    /** One line that ends at right. */
    void right(String text, double right, double y, double size, boolean bold, int argb) {
        text(text, right - width(text, size, bold), y, size, bold, argb);
    }

    /** Text in lines of at most width; returns the height of them. */
    double paragraph(String text, double x, double y, double width, double size, int argb) {
        double line = size * LINE;
        List<String> lines = wrap(text, width, size);
        for (int i = 0; i < lines.size(); i++) {
            text(lines.get(i), x, y + i * line, size, false, argb);
        }
        return lines.size() * line;
    }

    /** The size, made smaller where the text would be wider than width. */
    static double fitted(String text, double width, double size, boolean bold) {
        double needed = width(text, size, bold);
        return needed <= width ? size : Math.max(8, size * width / needed);
    }

    static synchronized List<String> wrap(String text, double width, double size) {
        String key = Math.round(width * 8) + "/" + size + "/" + text;
        List<String> known = WRAPPED.get(key);
        if (known != null) {
            return known;
        }
        List<String> lines = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = start;
            int lastBreak = -1;
            while (end < text.length()) {
                if (end > start && breaksBefore(text, end)) {
                    lastBreak = end;
                }
                // A space at the end of a line does not count.
                if (text.charAt(end) != ' ' && width(text.substring(start, end + 1), size, false) > width && end > start) {
                    break;
                }
                end++;
            }
            if (end < text.length() && lastBreak > start) {
                end = lastBreak;
            }
            lines.add(text.substring(start, end).stripTrailing());
            start = end;
            while (start < text.length() && text.charAt(start) == ' ') {
                start++;
            }
        }
        if (WRAPPED.size() > 2000) {
            WRAPPED.clear();
        }
        WRAPPED.put(key, List.copyOf(lines));
        return lines;
    }

    private static boolean wide(char c) {
        return c >= 0x2E80;
    }

    /** Whether a line may end before the character at i: after a space, and around Chinese characters, but not before a closing mark or after an opening one. */
    private static boolean breaksBefore(String text, int i) {
        char before = text.charAt(i - 1), at = text.charAt(i);
        if (before == ' ') {
            return true;
        }
        if (at == ' ' || "\uff0c\u3002\u3001\uff1b\uff1a\uff01\uff1f\u201d\u2019\uff09\u300b\u3011,.;:!?)\u2026%".indexOf(at) >= 0 || "\u201c\u2018\uff08\u300a\u3010(".indexOf(before) >= 0) {
            return false;
        }
        // A curly quote is not in the range of the Chinese characters.
        return wide(before) || wide(at) || before == '\u201d' || at == '\u201c';
    }

    static Color color(int argb) {
        return new Color(argb, true);
    }

    void fill(double x, double y, double w, double h, int argb) {
        if (!dry) {
            g.setColor(color(argb));
            g.fill(new Rectangle2D.Double(x, y, w, h));
        }
    }

    /** The edges of a rectangle, inside it. */
    void border(double x, double y, double w, double h, double thick, int argb) {
        fill(x, y, w, thick, argb);
        fill(x, y + h - thick, w, thick, argb);
        fill(x, y + thick, thick, h - 2 * thick, argb);
        fill(x + w - thick, y + thick, thick, h - 2 * thick, argb);
    }

    void dashed(double x, double y, double w, double h, double thick, int argb) {
        if (!dry) {
            g.setColor(color(argb));
            g.setStroke(new BasicStroke((float) thick, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {5f, 4f}, 0f));
            g.draw(new Rectangle2D.Double(x, y, w, h));
        }
    }

    void draw(Shape shape, double thick, int argb) {
        if (!dry) {
            g.setColor(color(argb));
            g.setStroke(new BasicStroke((float) thick));
            g.draw(shape);
        }
    }

    /** A line to the right with an arrow's head at its end. */
    void arrow(double x0, double x1, double y, int argb) {
        Path2D path = new Path2D.Double();
        path.moveTo(x0, y);
        path.lineTo(x1, y);
        path.moveTo(x1 - 9, y - 7);
        path.lineTo(x1, y);
        path.lineTo(x1 - 9, y + 7);
        draw(path, 2.5, argb);
    }

    /** A picture already scaled to the pixels it covers (see scaled), its corner at (x, y). */
    void image(BufferedImage scaled, double x, double y) {
        if (!dry && scaled != null) {
            AffineTransform old = g.getTransform();
            double px = Math.round(old.getScaleX() * x + old.getTranslateX()), py = Math.round(old.getScaleY() * y + old.getTranslateY());
            g.setTransform(new AffineTransform());
            g.drawImage(scaled, (int) px, (int) py, null);
            g.setTransform(old);
        }
    }

    /** Everything drawn after this is as opaque as alpha says, until opaque(). */
    void alpha(double alpha) {
        if (!dry) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        }
    }

    void opaque() {
        alpha(1);
    }

    /** The picture at width by height pixels: halved while it is more than twice as large, so that nothing is skipped. */
    static BufferedImage scaled(BufferedImage image, int width, int height) {
        BufferedImage from = image;
        while (from.getWidth() >= width * 2 && from.getHeight() >= height * 2) {
            from = resize(from, from.getWidth() / 2, from.getHeight() / 2, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
        return resize(from, Math.max(1, width), Math.max(1, height), RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }

    private static BufferedImage resize(BufferedImage image, int width, int height, Object how) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, how);
        g.drawImage(image, 0, 0, width, height, null);
        g.dispose();
        return out;
    }
}
