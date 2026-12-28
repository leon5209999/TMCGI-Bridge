package dev.leon.tmcgiue.ui;

/**
 * A full screen view of the mod's own interface: it draws itself on a UiCanvas and gets the input as plain numbers and UiKeys, so it does not depend on Minecraft's
 * widgets. The adapter (McUiScreen) shows it as a Minecraft screen. Positions are in GUI units, mouse buttons 0 left, 1 right.
 */
public abstract class UiView {
    protected UiHost host;

    public final void attach(UiHost host) {
        this.host = host;
    }

    /** Each frame. Nothing is drawn under the view by the adapter: what it leaves empty shows the picture of the world. */
    public abstract void render(UiCanvas canvas, int mouseX, int mouseY);

    /** Each tick of the game (20 a second), outside of drawing: where a view that leaves by itself does so. */
    public void tick() {
    }

    public boolean mousePressed(double x, double y, int button) {
        return false;
    }

    public boolean mouseReleased(double x, double y, int button) {
        return false;
    }

    /** The mouse moved with a button held. */
    public boolean mouseDragged(double x, double y, int button) {
        return false;
    }

    /** amount is positive when the wheel turns away from the player (up). */
    public boolean mouseScrolled(double x, double y, double amount) {
        return false;
    }

    public boolean key(UiKey key) {
        return false;
    }

    /** A typed character (a Unicode code point), after the input method. */
    public boolean character(int codePoint) {
        return false;
    }

    /** Escape was pressed: true when the view used it (to close a menu of its own); false goes back to the view under it. */
    public boolean escape() {
        return false;
    }

    /** The view goes away (Escape, its own Done button, or the game closing the screen). Not called when another view is opened over it. */
    public void closed() {
    }

    /** Whether the game's HUD (hotbar, crosshair, chat, boss bars) is left out while this view is shown, for a bare picture beside it. */
    public boolean hidesHud() {
        return false;
    }

    /** A text of the interface in the game's language (UiText). */
    protected String text(String key) {
        return UiText.get(host == null ? null : host.language(), key);
    }

    /** The title, for the game's screen reader. */
    public String title() {
        return "";
    }

    /** Whether (x, y) is inside the rectangle from (x0, y0) to (x1, y1). */
    protected static boolean inside(double x, double y, int x0, int y0, int x1, int y1) {
        return x >= x0 && x < x1 && y >= y0 && y < y1;
    }
}
