package dev.leon.tmcgiue.ui;

/**
 * What the views need from the game, given by the one adapter (McUiScreen). The views form a stack in one screen of the game: open puts a view on top, back goes to
 * the one under it, close leaves them all.
 */
public interface UiHost {
    /** Shows view over the current one; back returns to the current one. */
    void open(UiView view);

    /** Leaves the view on top (the screen, when it was the last). */
    void back();

    /** Leaves every view, back to where the game was before. */
    void close();

    /** The game's language code, such as en_us or zh_cn (for UiText). */
    String language();

    String clipboard();

    void setClipboard(String text);

    /** Opens a web page in the player's browser. */
    void openLink(String url);

    /** Shows a folder in the system's file manager. */
    void openFolder(java.nio.file.Path folder);

    /**
     * A text field takes typing (true, with its box in GUI units, for the input method's window) or no longer does: the game turns the input method on only while one
     * does.
     */
    void textInput(boolean on, int x0, int y0, int x1, int y1);
}
