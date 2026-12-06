package dev.leon.tmcgiue;

import dev.leon.tmcgiue.ui.LutPickerModel;

import java.util.ArrayList;
import java.util.List;

/**
 * The picture filter picker's link to the settings (TmcgiSettings.lut, lutIntensity) and the renderer: a choice is kept and told to the running renderer at once, a
 * preview is only told to it (the setting is put back right after the frame is made). Nothing of Minecraft here: see McUiScreen.
 */
final class TmcgiLutPicker implements LutPickerModel {
    private List<TmcgiSettings.Lut> source;
    private List<Entry> entries = List.of();

    @Override
    public List<Entry> entries() {
        // The same list until the renderer says new ones: the picker builds its lines again only then.
        List<TmcgiSettings.Lut> now = TmcgiSettings.luts();
        if (now != source) {
            List<Entry> out = new ArrayList<>(now.size());
            for (TmcgiSettings.Lut lut : now) {
                out.add(new Entry(lut.id(), lut.group(), lut.name()));
            }
            entries = List.copyOf(out);
            source = now;
        }
        return entries;
    }

    @Override
    public String chosen() {
        return TmcgiSettings.lut;
    }

    @Override
    public void preview(String id) {
        String kept = TmcgiSettings.lut;
        TmcgiSettings.lut = id;
        TmcgiSettings.previewLive();
        TmcgiSettings.lut = kept;
    }

    @Override
    public void choose(String id) {
        TmcgiSettings.lut = id;
        TmcgiSettings.changedLive();
    }

    @Override
    public int intensity() {
        return TmcgiSettings.lutIntensity;
    }

    @Override
    public void previewIntensity(int value) {
        int kept = TmcgiSettings.lutIntensity;
        TmcgiSettings.lutIntensity = Math.max(0, Math.min(100, value));
        TmcgiSettings.previewLive();
        TmcgiSettings.lutIntensity = kept;
    }

    @Override
    public void chooseIntensity(int value) {
        TmcgiSettings.lutIntensity = Math.max(0, Math.min(100, value));
        TmcgiSettings.changedLive();
    }
}
