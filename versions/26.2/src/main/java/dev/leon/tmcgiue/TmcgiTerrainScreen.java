package dev.leon.tmcgiue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Terrain / Far Terrain settings: the threads that build the near terrain's sections, which far terrain there is (none, Distant Horizons' or TMCGI's own), and,
 * with TMCGI's, its distance, the threads that read the world's region files for it and terrain preloading. All are taken by the running renderer at once (the far
 * distance by the mod's own LOD_VIEW, the mode by LodManager).
 */
final class TmcgiTerrainScreen extends OptionsSubScreen {
    TmcgiTerrainScreen(Screen lastScreen) {
        super(lastScreen, Minecraft.getInstance().options, TmcgiSettingsScreen.t("screen.terrain"));
    }

    /** Back to the TMCGI page, made again so that it shows the settings as they are now. */
    @Override
    public void onClose() {
        if (lastScreen instanceof TmcgiSettingsScreen main) {
            minecraft.gui.setScreen(main.fresh());
        } else {
            super.onClose();
        }
    }

    /** With the section titles in the middle (TmcgiOptionsList). */
    @Override
    protected void addContents() {
        list = layout.addToContents(new TmcgiOptionsList(minecraft, width, this));
        addOptions();
    }

    @Override
    protected void addOptions() {
        list.addHeader(TmcgiSettingsScreen.t("header.nearTerrain"));
        list.addBig(new IntSlider("option.bakeThreads", TmcgiSettings.BAKE_THREADS_MIN, TmcgiSettings.BAKE_THREADS_MAX, 1, () -> TmcgiSettings.bakeThreads,
            v -> TmcgiSettings.bakeThreads = v));
        list.addHeader(TmcgiSettingsScreen.t("header.farTerrain"));
        // Which far terrain: the renderer is restarted for a change (when the TMCGI page is left, as for the other render settings), and the page is made again
        // at once, so that the options of TMCGI's own come and go with it.
        CycleButton<Integer> mode = CycleButtons.<Integer>of(v -> TmcgiSettingsScreen.t(TmcgiSettings.FAR_MODE_NAMES[v]), List.of(TmcgiSettings.FAR_MODE_OFF, TmcgiSettings.FAR_MODE_DH, TmcgiSettings.FAR_MODE_TMCGI), TmcgiSettings.farMode)
            .create(0, 0, 310, 20, TmcgiSettingsScreen.t("option.farMode"), (button, value) -> {
                TmcgiSettings.farMode = value;
                TmcgiSettings.changed();
                minecraft.gui.setScreen(new TmcgiTerrainScreen(lastScreen));
            });
        boolean dhInstalled = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("distanthorizons");
        mode.setTooltip(Tooltip.create(TmcgiSettingsScreen.t(dhInstalled ? "option.farMode.tooltip" : "option.farMode.tooltipNoDh")));
        list.addBig(mode);
        if (TmcgiSettings.farMode != TmcgiSettings.FAR_MODE_TMCGI) {
            return;
        }
        // From Minecraft's render distance up (12 gives 12, 16, 32, ...), in steps of 16.
        list.addBig(new IntSlider("option.farDistance", TmcgiSettings.farDistanceMin(), TmcgiSettings.FAR_DISTANCE_MAX, 16, TmcgiSettings::farDistanceUsed,
            v -> TmcgiSettings.farDistance = v));
        list.addBig(new IntSlider("option.farThreads", TmcgiSettings.FAR_THREADS_MIN, TmcgiSettings.FAR_THREADS_MAX, 1, () -> TmcgiSettings.farThreads,
            v -> TmcgiSettings.farThreads = v));
        list.addBig(new FarLightSlider());
        // Off by default: with it on, Minecraft's chunk generator fills in what the save lacks (single player), and multiplayer chunks are cached.
        CycleButton<Boolean> preload = TmcgiSettingsScreen.toggle("option.farPreload", TmcgiSettings.farPreload, v -> TmcgiSettings.farPreload = v, true);
        preload.setTooltip(Tooltip.create(TmcgiSettingsScreen.t("option.farPreload.tooltip")));
        list.addBig(preload);
    }

    /** The far lights' brightness, 0.0 to 6.0 in steps of 0.1 (kept in tenths). The renderer is told while it moves. */
    private static final class FarLightSlider extends AbstractSliderButton {
        private static final int MIN = TmcgiSettings.FAR_LIGHT_MIN, MAX = TmcgiSettings.FAR_LIGHT_MAX;

        FarLightSlider() {
            super(0, 0, 310, 20, Component.empty(), Math.max(0.0, Math.min(1.0, (TmcgiSettings.farLightIntensity - MIN) / (double) (MAX - MIN))));
            setTooltip(Tooltip.create(TmcgiSettingsScreen.t("option.farLightIntensity.tooltip")));
            updateMessage();
        }

        private int tenths() {
            return MIN + (int) Math.round(value * (MAX - MIN));
        }

        @Override
        protected void updateMessage() {
            setMessage(TmcgiSettingsScreen.t("option.farLightIntensity", String.format(java.util.Locale.ROOT, "%.1f", tenths() / 10.0)));
        }

        @Override
        protected void applyValue() {
            int tenths = tenths();
            if (tenths != TmcgiSettings.farLightIntensity) {
                TmcgiSettings.farLightIntensity = tenths;
                TmcgiSettings.changedLive();
            }
        }
    }

    /** A whole number from min to max in steps, with its text key (option.x shows the number, option.x.tooltip explains it). The renderer is told while it moves, or what changed does. */
    static final class IntSlider extends AbstractSliderButton {
        private final String key;
        private final int min;
        private final int max;
        private final int step;
        private final IntConsumer setter;
        private final Runnable changed;
        private final java.util.function.IntFunction<?> label;
        private int shown;

        IntSlider(String key, int min, int max, int step, IntSupplier getter, IntConsumer setter) {
            this(key, min, max, step, getter, setter, TmcgiSettings::changedLive, v -> v);
        }

        IntSlider(String key, int min, int max, int step, IntSupplier getter, IntConsumer setter, Runnable changed,
                java.util.function.IntFunction<?> label) {
            super(0, 0, 310, 20, Component.empty(), max > min ? Math.max(0.0, Math.min(1.0, (getter.getAsInt() - min) / (double) (max - min))) : 0.0);
            this.key = key;
            this.min = min;
            this.max = max;
            this.step = step;
            this.setter = setter;
            this.changed = changed;
            this.label = label;
            this.shown = Math.max(min, Math.min(max, getter.getAsInt()));
            setTooltip(Tooltip.create(TmcgiSettingsScreen.t(key + ".tooltip")));
            updateMessage();
        }

        /** The slider's number: whole steps (multiples of step), and min itself when that is not one (a render distance of 12 gives 12, 16, 32...). */
        private int current() {
            int raw = min + (int) Math.round(value * (max - min));
            return Math.max(min, Math.min(max, Math.round(raw / (float) step) * step));
        }

        @Override
        protected void updateMessage() {
            setMessage(TmcgiSettingsScreen.t(key, label.apply(current())));
        }

        @Override
        protected void applyValue() {
            int now = current();
            if (now != shown) {
                shown = now;
                setter.accept(now);
                changed.run();
            }
        }
    }
}
