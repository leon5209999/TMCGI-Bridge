package dev.leon.tmcgiue.ui;

import java.util.List;

/**
 * What the picture filter picker (LutPickerView) shows and changes: the filters the renderer has, the one chosen and its intensity. The empty id is Original, the
 * renderer's own picture. Previews go to the renderer at once and are not kept; choices are kept.
 */
public interface LutPickerModel {
    /** A filter: its id, its group (such as Colorama/Dark) and its name. */
    record Entry(String id, String group, String name) {
    }

    /** In the renderer's order; empty before it said them. */
    List<Entry> entries();

    /** The chosen filter's id, empty for Original. */
    String chosen();

    /** Shows the filter now without keeping it (the picker's list while the mouse is over it). */
    void preview(String id);

    /** Keeps the filter and shows it. */
    void choose(String id);

    /** 0 to 100. */
    int intensity();

    /** Shows the intensity now without keeping it (while its slider is dragged). */
    void previewIntensity(int value);

    void chooseIntensity(int value);
}
