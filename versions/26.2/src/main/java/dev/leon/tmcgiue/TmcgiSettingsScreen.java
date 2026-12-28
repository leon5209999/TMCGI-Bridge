package dev.leon.tmcgiue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** The TMCGI page (opened from Minecraft's Options screen, OptionsScreenMixin): the preset, and the menus below it. */
public class TmcgiSettingsScreen extends OptionsSubScreen {
    public TmcgiSettingsScreen(Screen lastScreen) {
        super(lastScreen, Minecraft.getInstance().options, t("screen.main"));
    }

    /**
     * A text of the mod's own, in Minecraft's language (assets/tmcgi_ue_bridge/lang: en_us and zh_cn; the others fall back to English). The key is without the
     * mod's namespace.
     */
    public static net.minecraft.network.chat.MutableComponent t(String key, Object... args) {
        return Component.translatable("tmcgi_ue_bridge." + key, args);
    }

    /**
     * The explanation of a button, from the language file (its name's key with .tooltip), or none when the language file has no such text. Every button made by levels
     * and toggle gets one this way, so an explanation is added in the language files alone.
     */
    static net.minecraft.client.gui.components.Tooltip tip(String name) {
        String key = "tmcgi_ue_bridge." + name + ".tooltip";
        return net.minecraft.locale.Language.getInstance().has(key) ? net.minecraft.client.gui.components.Tooltip.create(Component.translatable(key)) : null;
    }

    /** t of every key. */
    static Component[] texts(String... keys) {
        Component[] out = new Component[keys.length];
        for (int i = 0; i < keys.length; i++) {
            out[i] = t(keys[i]);
        }
        return out;
    }

    /** Names that are the same in every language (FXAA, 50%). */
    static Component[] literals(String... names) {
        Component[] out = new Component[names.length];
        for (int i = 0; i < names.length; i++) {
            out[i] = Component.literal(names[i]);
        }
        return out;
    }

    /** Minecraft's own On and Off, in its language. */
    static Component onOff(boolean value) {
        return value ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
    }

    /**
     * The same page, made again: a page that is shown again after a sub page keeps the buttons it was made with, and so the Global Preset button would still show the preset
     * that was chosen before the sub page changed things (and pressing it again would then undo them).
     */
    TmcgiSettingsScreen fresh() {
        return new TmcgiSettingsScreen(lastScreen);
    }

    /** Leaving the TMCGI page (Done, or Escape): the changes go to the renderer now. */
    @Override
    public void onClose() {
        TmcgiSettings.apply();
        super.onClose();
    }

    @Override
    protected void addOptions() {
        // -1 is "custom": the settings are not any of the presets.
        List<Integer> presets = new ArrayList<>();
        presets.add(-1);
        for (int i = 0; i < TmcgiSettings.PRESET_NAMES.length; i++) {
            presets.add(i);
        }
        list.addBig(CycleButtons.<Integer>of(v -> v < 0 ? t("preset.custom") : t(TmcgiSettings.PRESET_NAMES[v]), presets, TmcgiSettings.currentPreset())
            .withTooltip(v -> tip("option.preset"))
            .create(0, 0, 310, 20, t("option.preset"), (button, value) -> {
                if (value >= 0) {
                    TmcgiSettings.applyPreset(value);
                }
            }));
        list.addSmall(
            Button.builder(t("button.weather"), b -> minecraft.gui.setScreen(new TmcgiWeatherScreen(this))).width(150).build(),
            Button.builder(t("button.render"), b -> minecraft.gui.setScreen(new TmcgiRenderScreen(this))).width(150).build());
        list.addBig(Button.builder(t("button.terrain"), b -> minecraft.gui.setScreen(new TmcgiTerrainScreen(this))).build());
        list.addBig(Button.builder(t("button.postProcess"), b -> minecraft.gui.setScreen(new TmcgiPostProcessScreen(this))).build());
        list.addBig(Button.builder(t("button.unreal"), b -> minecraft.gui.setScreen(new TmcgiUnrealEngineScreen(this))).build());
        list.addBig(Button.builder(t("button.translators"), b -> minecraft.gui.setScreen(new TmcgiTranslatorsScreen(this))).build());
        list.addBig(Button.builder(t("button.wizard"), b -> minecraft.gui.setScreen(TmcgiWizard.screen(fresh(), false))).tooltip(tip("button.wizard")).build());
        list.addBig(Button.builder(t("button.reset"), b -> {
            TmcgiSettings.resetToDefaults();
            // The preset button shows the settings: open the page again.
            minecraft.gui.setScreen(new TmcgiSettingsScreen(lastScreen));
        }).tooltip(tip("button.reset")).build());
        list.addBig(Button.builder(t("button.licenses"), b -> minecraft.gui.setScreen(McUiScreen.open(fresh(), new dev.leon.tmcgiue.ui.LicensesView()))).tooltip(tip("button.licenses")).build());
    }

    /** A button that cycles through the levels (their values and names are parallel arrays) and reports the new value. name is a key of t. */
    static CycleButton<Integer> levels(String name, Component[] names, int[] values, int current, IntConsumer set) {
        List<Integer> all = new ArrayList<>();
        for (int value : values) {
            all.add(value);
        }
        if (!all.contains(current)) {
            all.add(current);
        }
        return CycleButtons.<Integer>of(v -> {
            for (int i = 0; i < values.length; i++) {
                if (values[i] == v) {
                    return names[i];
                }
            }
            return Component.literal(Integer.toString(v));
        }, all, current).withTooltip(v -> tip(name)).create(0, 0, 150, 20, t(name), (button, value) -> {
            set.accept(value);
            TmcgiSettings.changed();
        });
    }

    static CycleButton<Boolean> toggle(String name, boolean current, java.util.function.Consumer<Boolean> set) {
        return toggle(name, current, TmcgiSettingsScreen::onOff, set, false);
    }

    static CycleButton<Boolean> toggle(String name, boolean current, java.util.function.Consumer<Boolean> set, boolean live) {
        return toggle(name, current, TmcgiSettingsScreen::onOff, set, live);
    }

    /** With live, the change goes to the running renderer at once instead of with the restart when the page is left. name is a key of t. */
    static CycleButton<Boolean> toggle(String name, boolean current, java.util.function.Function<Boolean, Component> label, java.util.function.Consumer<Boolean> set, boolean live) {
        return CycleButtons.<Boolean>of(label::apply, List.of(Boolean.TRUE, Boolean.FALSE), current)
            .withTooltip(v -> tip(name))
            .create(0, 0, 150, 20, t(name), (button, value) -> {
                set.accept(value);
                if (live) {
                    TmcgiSettings.changedLive();
                } else {
                    TmcgiSettings.changed();
                }
            });
    }
}
