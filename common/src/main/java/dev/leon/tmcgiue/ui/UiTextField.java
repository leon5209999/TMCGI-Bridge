package dev.leon.tmcgiue.ui;

/**
 * A one line text field of the mod's own interface: typing, the caret (Left, Right, Home, End), Backspace and Delete, and the shortcuts to select all, copy, cut
 * and paste (select all only selects the whole text; the next key replaces or removes it). The owner draws it with render and gives it the keys and characters.
 */
public final class UiTextField {
    private final StringBuilder text = new StringBuilder();
    private final int maxLength;
    /** The caret, as an index into text (in chars; a code point outside the BMP is stepped over whole). */
    private int caret;
    private boolean allSelected;
    private long lastChange = System.currentTimeMillis();

    public UiTextField(int maxLength) {
        this.maxLength = maxLength;
    }

    public String text() {
        return text.toString();
    }

    public void clear() {
        text.setLength(0);
        caret = 0;
        allSelected = false;
        lastChange = System.currentTimeMillis();
    }

    /** True when the text changed. */
    public boolean character(int codePoint) {
        if (Character.isISOControl(codePoint) || !Character.isValidCodePoint(codePoint)) {
            return false;
        }
        return insert(new String(Character.toChars(codePoint)));
    }

    /** True when the key was the field's (the text may not have changed); changed() says whether it did. */
    public boolean key(UiKey key, UiHost host) {
        String before = text.toString();
        switch (key) {
            case LEFT -> {
                caret = allSelected ? 0 : Math.max(0, text.offsetByCodePoints(caret, caret > 0 ? -1 : 0));
                allSelected = false;
            }
            case RIGHT -> {
                caret = allSelected ? text.length() : Math.min(text.length(), caret < text.length() ? text.offsetByCodePoints(caret, 1) : caret);
                allSelected = false;
            }
            case HOME -> {
                caret = 0;
                allSelected = false;
            }
            case END -> {
                caret = text.length();
                allSelected = false;
            }
            case BACKSPACE -> {
                if (allSelected) {
                    clear();
                } else if (caret > 0) {
                    int from = text.offsetByCodePoints(caret, -1);
                    text.delete(from, caret);
                    caret = from;
                }
            }
            case DELETE -> {
                if (allSelected) {
                    clear();
                } else if (caret < text.length()) {
                    text.delete(caret, text.offsetByCodePoints(caret, 1));
                }
            }
            case SELECT_ALL -> allSelected = text.length() > 0;
            case COPY -> {
                if (host != null && text.length() > 0) {
                    host.setClipboard(text.toString());
                }
            }
            case CUT -> {
                if (host != null && text.length() > 0) {
                    host.setClipboard(text.toString());
                    clear();
                }
            }
            case PASTE -> {
                if (host != null) {
                    String pasted = host.clipboard();
                    if (pasted != null) {
                        // One line: the first line of what was copied.
                        int end = pasted.indexOf('\n');
                        insert((end >= 0 ? pasted.substring(0, end) : pasted).replace("\r", ""));
                    }
                }
            }
            default -> {
                return false;
            }
        }
        if (!before.contentEquals(text)) {
            lastChange = System.currentTimeMillis();
        }
        return true;
    }

    private boolean insert(String typed) {
        if (allSelected) {
            text.setLength(0);
            caret = 0;
            allSelected = false;
        }
        int room = maxLength - text.length();
        if (room <= 0 || typed.isEmpty()) {
            return false;
        }
        String added = typed.length() > room ? typed.substring(0, room) : typed;
        text.insert(caret, added);
        caret += added.length();
        lastChange = System.currentTimeMillis();
        return true;
    }

    /**
     * Draws the field in the box from (x0, y0) to (x1, y1): its text, or the placeholder in grey when empty, and while focused the caret (blinking, steady for a
     * moment after a change) or the selection.
     */
    public void render(UiCanvas canvas, int x0, int y0, int x1, int y1, String placeholder, boolean focused) {
        canvas.fill(x0, y0, x1, y1, 0xFF0C0C0C);
        canvas.outline(x0, y0, x1, y1, focused ? 0xFFB0B0B0 : 0xFF505050);
        int textX = x0 + 4;
        int textY = y0 + (y1 - y0 - canvas.lineHeight()) / 2 + 1;
        int room = x1 - x0 - 8;
        String shown = text.toString();
        canvas.pushClip(x0 + 1, y0 + 1, x1 - 1, y1 - 1);
        if (shown.isEmpty() && placeholder != null) {
            canvas.text(canvas.ellipsize(placeholder == null ? "" : placeholder, room), textX, textY, 0xFF707070, false);
        }
        // Long text scrolls so that the caret stays in view.
        int caretPixels = canvas.textWidth(shown.substring(0, caret));
        int scroll = Math.max(0, caretPixels - room + 2);
        if (!shown.isEmpty()) {
            if (allSelected && focused) {
                canvas.fill(textX - scroll - 1, textY - 1, textX - scroll + canvas.textWidth(shown) + 1, textY + canvas.lineHeight() - 1, 0xFF3366CC);
            }
            canvas.text(shown, textX - scroll, textY, 0xFFFFFFFF, false);
        }
        if (focused && !allSelected && ((System.currentTimeMillis() - lastChange) / 500) % 2 == 0) {
            int x = textX - scroll + caretPixels;
            canvas.fill(x, textY - 1, x + 1, textY + canvas.lineHeight() - 1, 0xFFFFFFFF);
        }
        canvas.popClip();
    }
}
