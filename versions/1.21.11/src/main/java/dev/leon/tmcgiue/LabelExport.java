package dev.leon.tmcgiue;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The text of name tags as small images, drawn on a worker thread (never on the render thread): a tag that has no image yet is simply not shown for a
 * few frames. The colours and the bold, italic, underlined and struck out parts of a chat component are kept; the letters come from the system's fonts, which
 * have the glyphs of every language. An image is {@link #SCALE} times the size of Minecraft's text, so that the edges stay smooth.
 */
final class LabelExport {
    static final int SCALE = 4;
    /** Outline and margin around the text, in image pixels. */
    private static final int MARGIN = 3 * SCALE / 2;
    private static final int MAX_LABELS = 1500;

    /** A piece of a text with one style. */
    record Segment(String text, int color, boolean bold, boolean italic, boolean underline, boolean strike) {
    }

    /** A finished image: png file bytes, its size in pixels, the height of the letters' baseline from its top (pixels). */
    record Label(String key, byte[] png, int width, int height, int baseline) {
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "TMCGI-Label");
        thread.setDaemon(true);
        return thread;
    });
    private final Set<String> started = ConcurrentHashMap.newKeySet();
    private final Queue<Label> finished = new ConcurrentLinkedQueue<>();
    private final Map<String, Label> ready = new ConcurrentHashMap<>();

    static {
        // AWT is only used to draw into images: without this, macOS would start its window system next to Minecraft's.
        System.setProperty("java.awt.headless", "true");
    }

    /** Stops the worker thread: for a capture that is replaced. */
    void close() {
        worker.shutdownNow();
    }

    /**
     * The pieces of a component (a name tag), in order, white where it has no colour. It is laid out as Minecraft's font lays it out (getVisualOrderText): the
     * legacy formatting codes in its strings (§7 grey, §l bold, §r back to the component's style...), which servers put in names, become styles and are not
     * shown, and right-to-left text is put in order.
     */
    static List<Segment> segments(Component text) {
        return segments(text.getVisualOrderText(), 0xFFFFFF, false);
    }

    /** The pieces of a text that was already laid out (a line of a sign): a character with no colour of its own has defaultColor (rgb). */
    static List<Segment> segments(net.minecraft.util.FormattedCharSequence text, int defaultColor) {
        return segments(text, defaultColor, true);
    }

    /** dropBlank: pieces of nothing but spaces are left out (a sign's padding); otherwise only empty ones, so the spaces between pieces of a name stay. */
    private static List<Segment> segments(net.minecraft.util.FormattedCharSequence text, int defaultColor, boolean dropBlank) {
        List<Segment> out = new ArrayList<>();
        StringBuilder run = new StringBuilder();
        Style[] runStyle = {null};
        text.accept((index, style, codepoint) -> {
            if (runStyle[0] != null && !runStyle[0].equals(style)) {
                out.add(segment(run.toString(), runStyle[0], defaultColor));
                run.setLength(0);
            }
            runStyle[0] = style;
            run.appendCodePoint(codepoint);
            return true;
        });
        if (run.length() > 0) {
            out.add(segment(run.toString(), runStyle[0], defaultColor));
        }
        out.removeIf(segment -> dropBlank ? segment.text.isBlank() : segment.text.isEmpty());
        return out;
    }

    private static Segment segment(String text, Style style, int defaultColor) {
        TextColor color = style.getColor();
        return new Segment(text, color != null ? color.getValue() : defaultColor & 0xFFFFFF, style.isBold(), style.isItalic(), style.isUnderlined(), style.isStrikethrough());
    }

    static String keyOf(List<Segment> segments) {
        StringBuilder key = new StringBuilder();
        for (Segment segment : segments) {
            key.append(segment.color).append(segment.bold ? 'b' : '-').append(segment.italic ? 'i' : '-').append(segment.underline ? 'u' : '-')
                .append(segment.strike ? 's' : '-').append(segment.text).append('\u0001');
        }
        return key.toString();
    }

    /** The image of a text, or null while it is being drawn (it is started the first time it is asked for). */
    Label get(String key, List<Segment> segments) {
        return get(key, segments, NAME_TAG_OUTLINE);
    }

    /** The outline of name tags: they are read on any background. */
    static final int NAME_TAG_OUTLINE = 0xC8000000;

    /** outline: the colour (argb) around the letters, or 0 for none (the text of a sign that does not glow). It has to be part of the key. */
    Label get(String key, List<Segment> segments, int outline) {
        Label label = ready.get(key);
        if (label != null) {
            return label;
        }
        if (ready.size() + started.size() < MAX_LABELS && started.add(key)) {
            worker.execute(() -> {
                try {
                    Label drawn = draw(key, segments, outline);
                    if (drawn != null) {
                        finished.add(drawn);
                    }
                } catch (Exception | LinkageError e) {
                    TmcgiUeBridgeClient.LOGGER.warn("A name tag could not be drawn", e);
                }
            });
        }
        return null;
    }

    /** Images that were finished since the last call. */
    List<Label> drain() {
        List<Label> out = new ArrayList<>();
        Label label;
        while ((label = finished.poll()) != null) {
            ready.put(label.key, label);
            out.add(label);
        }
        return out;
    }

    Label ready(String key) {
        return ready.get(key);
    }

    private static Label draw(String key, List<Segment> segments, int outline) throws java.io.IOException {
        Font base = new Font(Font.SANS_SERIF, Font.PLAIN, 8 * SCALE);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D measure = probe.createGraphics();
        applyHints(measure);
        int width = 0;
        int ascent = 0;
        int descent = 0;
        List<Font> fonts = new ArrayList<>();
        List<Integer> widths = new ArrayList<>();
        for (Segment segment : segments) {
            Font font = base.deriveFont((segment.bold ? Font.BOLD : 0) | (segment.italic ? Font.ITALIC : 0));
            FontMetrics metrics = measure.getFontMetrics(font);
            fonts.add(font);
            int w = metrics.stringWidth(segment.text);
            widths.add(w);
            width += w;
            ascent = Math.max(ascent, metrics.getAscent());
            descent = Math.max(descent, metrics.getDescent());
        }
        measure.dispose();
        if (width <= 0) {
            return null;
        }
        int imageWidth = width + 2 * MARGIN;
        int imageHeight = ascent + descent + 2 * MARGIN;
        BufferedImage image = new BufferedImage(imageWidth, imageHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        applyHints(g);
        int x = MARGIN;
        int baseline = MARGIN + ascent;
        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            g.setFont(fonts.get(i));
            // The outline keeps the text readable on any background.
            if ((outline >>> 24) != 0) {
                g.setColor(new Color(outline, true));
                int step = Math.max(1, SCALE / 2);
                for (int dx = -step; dx <= step; dx += step) {
                    for (int dy = -step; dy <= step; dy += step) {
                        if (dx != 0 || dy != 0) {
                            g.drawString(segment.text, x + dx, baseline + dy);
                        }
                    }
                }
            }
            g.setColor(new Color(segment.color | 0xFF000000, true));
            g.drawString(segment.text, x, baseline);
            int w = widths.get(i);
            if (segment.underline) {
                g.fillRect(x, baseline + SCALE / 2, w, Math.max(1, SCALE / 2));
            }
            if (segment.strike) {
                g.fillRect(x, baseline - ascent / 3, w, Math.max(1, SCALE / 2));
            }
            x += w;
        }
        g.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream(8192);
        if (!javax.imageio.ImageIO.write(image, "png", png)) {
            return null;
        }
        return new Label(key, png.toByteArray(), imageWidth, imageHeight, baseline);
    }

    private static void applyHints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    }
}
