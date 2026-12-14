package dev.leon.tmcgiue.ui;

import java.util.List;

/**
 * What the exposure view (ExposureView) shows and changes: a few whole numbers, each with its range. Previews go to the renderer at once and are not kept; choices
 * are kept.
 */
public interface ExposureModel {
    /** key names its texts: exposure.&lt;key&gt; and exposure.&lt;key&gt;.hint (UiText). */
    record Setting(String key, int min, int max, int step) {
    }

    List<Setting> settings();

    int value(Setting setting);

    /** The value as it is shown, such as +0.5. */
    String label(Setting setting, int value);

    /** Shows the value now without keeping it (while its slider is dragged). */
    void preview(Setting setting, int value);

    /** Keeps the value and shows it. */
    void choose(Setting setting, int value);

    /** Whether every value is its default. */
    boolean isDefault();

    void reset();
}
