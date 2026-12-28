package dev.leon.tmcgiue.ui;

/**
 * What the mod's own interface draws with. The ui package draws only through this and knows nothing of Minecraft, so a new Minecraft version needs a new adapter
 * (McUiScreen) and nothing here. Coordinates are Minecraft's GUI units (window pixels over the GUI scale), colours are ARGB.
 */
public interface UiCanvas {
    int width();

    int height();

    /** A rectangle from (x0, y0) to (x1, y1), the far edges left out. */
    void fill(int x0, int y0, int x1, int y1, int argb);

    /** One line of text, its top left at (x, y); with shadow, a dark shadow under it (readable over the picture). */
    void text(String text, int x, int y, int argb, boolean shadow);

    int textWidth(String text);

    int lineHeight();

    /** The text cut to fit in width (no marker added). */
    String fit(String text, int width);

    /** Window pixels per GUI unit: an image of width() * pixelScale() by height() * pixelScale() pixels fills the canvas pixel for pixel. */
    int pixelScale();

    /**
     * The picture over the rectangle from (x0, y0) to (x1, y1). The adapter keeps it on the graphics card and sends it again when UiImage.changed was called; it is let go of
     * when the screen goes away.
     */
    void image(UiImage image, int x0, int y0, int x1, int y1);

    /** Later drawing stays inside the rectangle, until popClip. Clips nest. */
    void pushClip(int x0, int y0, int x1, int y1);

    void popClip();

    /** The four edges of a rectangle, one unit wide. */
    default void outline(int x0, int y0, int x1, int y1, int argb) {
        fill(x0, y0, x1, y0 + 1, argb);
        fill(x0, y1 - 1, x1, y1, argb);
        fill(x0, y0 + 1, x0 + 1, y1 - 1, argb);
        fill(x1 - 1, y0 + 1, x1, y1 - 1, argb);
    }

    /** The text cut to width, with "..." at the end when it was cut. */
    default String ellipsize(String text, int width) {
        if (textWidth(text) <= width) {
            return text;
        }
        String dots = "...";
        return fit(text, Math.max(0, width - textWidth(dots))) + dots;
    }

    int POINT_DOWN = 0, POINT_LEFT = 1, POINT_RIGHT = 2;

    /** A small solid triangle size units across, pointing POINT_DOWN, POINT_LEFT or POINT_RIGHT, centred on (cx, cy). */
    default void triangle(int cx, int cy, int size, int direction, int argb) {
        int rows = (size + 1) / 2;
        for (int i = 0; i < rows; i++) {
            int half = rows - 1 - i;
            switch (direction) {
                case POINT_DOWN -> fill(cx - half, cy - rows / 2 + i, cx + half + 1, cy - rows / 2 + i + 1, argb);
                case POINT_LEFT -> fill(cx - rows / 2 + i, cy - i, cx - rows / 2 + i + 1, cy + i + 1, argb);
                default -> fill(cx + rows / 2 - i, cy - i, cx + rows / 2 - i + 1, cy + i + 1, argb);
            }
        }
    }
}
