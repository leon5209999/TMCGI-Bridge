package dev.leon.tmcgiue.ui;

/** A picture that a view draws itself (UiCanvas.image): opaque or transparent pixels, ARGB, top row first. */
public final class UiImage {
    private final int width;
    private final int height;
    private final int[] argb;
    private int version;

    /** The picture uses argb itself (width * height), not a copy: change it and call changed(). */
    public UiImage(int width, int height, int[] argb) {
        if (width <= 0 || height <= 0 || argb.length < width * height) {
            throw new IllegalArgumentException("image " + width + " x " + height + " with " + argb.length + " pixels");
        }
        this.width = width;
        this.height = height;
        this.argb = argb;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int[] argb() {
        return argb;
    }

    /** The pixels are others now. */
    public void changed() {
        version++;
    }

    /** Counts the changes: the adapter sends the pixels again when it is not the one it sent. */
    public int version() {
        return version;
    }
}
