package dev.leon.tmcgiue;

import dev.leon.tmcgiue.ui.ExposureModel;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

/**
 * The exposure view's link to the settings (TmcgiSettings.exposureCompensation, highlightContrast, shadowContrast, sunIntensity) and the renderer: a choice is kept
 * and told to the running renderer at once, a preview is only told to it (the setting is put back right after the frame is made). Nothing of Minecraft here: see
 * McUiScreen.
 */
final class TmcgiExposure implements ExposureModel {
    private record Link(Setting setting, int defaultValue, IntSupplier get, IntConsumer set, IntFunction<String> label) {
    }

    private static final List<Link> LINKS = List.of(
        new Link(new Setting("compensation", TmcgiSettings.EXPOSURE_MIN, TmcgiSettings.EXPOSURE_MAX, 1), TmcgiSettings.EXPOSURE_DEFAULT,
            () -> TmcgiSettings.exposureCompensation, v -> TmcgiSettings.exposureCompensation = v, TmcgiSettings::signedTenths),
        new Link(new Setting("highlightContrast", TmcgiSettings.CONTRAST_MIN, TmcgiSettings.CONTRAST_MAX, TmcgiSettings.CONTRAST_STEP), TmcgiSettings.HIGHLIGHT_CONTRAST_DEFAULT,
            () -> TmcgiSettings.highlightContrast, v -> TmcgiSettings.highlightContrast = v, TmcgiSettings::hundredths),
        new Link(new Setting("shadowContrast", TmcgiSettings.CONTRAST_MIN, TmcgiSettings.CONTRAST_MAX, TmcgiSettings.CONTRAST_STEP), TmcgiSettings.SHADOW_CONTRAST_DEFAULT,
            () -> TmcgiSettings.shadowContrast, v -> TmcgiSettings.shadowContrast = v, TmcgiSettings::hundredths),
        new Link(new Setting("sun", TmcgiSettings.SUN_MIN, TmcgiSettings.SUN_MAX, TmcgiSettings.SUN_STEP), TmcgiSettings.SUN_DEFAULT,
            () -> TmcgiSettings.sunIntensity, v -> TmcgiSettings.sunIntensity = v, v -> v + " lux"));
    private static final List<Setting> SETTINGS = LINKS.stream().map(Link::setting).toList();

    private static Link link(Setting setting) {
        return LINKS.get(SETTINGS.indexOf(setting));
    }

    @Override
    public List<Setting> settings() {
        return SETTINGS;
    }

    @Override
    public int value(Setting setting) {
        return link(setting).get().getAsInt();
    }

    @Override
    public String label(Setting setting, int value) {
        return link(setting).label().apply(value);
    }

    @Override
    public void preview(Setting setting, int value) {
        Link link = link(setting);
        int kept = link.get().getAsInt();
        link.set().accept(value);
        TmcgiSettings.previewLive();
        link.set().accept(kept);
    }

    @Override
    public void choose(Setting setting, int value) {
        link(setting).set().accept(value);
        TmcgiSettings.changedLive();
    }

    @Override
    public boolean isDefault() {
        return LINKS.stream().allMatch(link -> link.get().getAsInt() == link.defaultValue());
    }

    @Override
    public void reset() {
        LINKS.forEach(link -> link.set().accept(link.defaultValue()));
        TmcgiSettings.changedLive();
    }
}
