package dev.leon.tmcgiue;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Weather settings: the quality of the volumetric clouds, the volumetric fog, and fog weather (FogWeather). */
final class TmcgiWeatherScreen extends OptionsSubScreen {
    TmcgiWeatherScreen(Screen lastScreen) {
        super(lastScreen, Minecraft.getInstance().options, TmcgiSettingsScreen.t("screen.weather"));
    }

    /** Back to the TMCGI page, made again so that it shows the settings as they are now (the Global Preset button says Custom after a change). */
    @Override
    public void onClose() {
        if (lastScreen instanceof TmcgiSettingsScreen main) {
            minecraft.gui.setScreen(main.fresh());
        } else {
            super.onClose();
        }
    }

    @Override
    protected void addOptions() {
        list.addBig(TmcgiSettingsScreen.levels("option.clouds", TmcgiSettingsScreen.texts(TmcgiSettings.CLOUD_NAMES), TmcgiSettings.CLOUD_MODES, TmcgiSettings.cloudMode,
            v -> TmcgiSettings.cloudMode = v));
        list.addBig(TmcgiSettingsScreen.toggle("option.volumetricFog", TmcgiSettings.volumetricFog, v -> TmcgiSettings.volumetricFog = v));
        // Fog weather is decided in Minecraft (FogWeather), so these are only kept: no restart of the renderer.
        net.minecraft.network.chat.Component[] modeNames = TmcgiSettingsScreen.texts(TmcgiSettings.FOG_MODE_NAMES);
        list.addSmall(
            net.minecraft.client.gui.components.CycleButton.<Integer>builder(v -> modeNames[v], TmcgiSettings.fogMode)
                .withValues(java.util.Arrays.stream(TmcgiSettings.FOG_MODES).boxed().toList())
                .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t(TmcgiSettings.FOG_MODE_NAMES[v] + ".tooltip")))
                .create(0, 0, 150, 20, TmcgiSettingsScreen.t("option.fogWeather"), (button, value) -> {
                    TmcgiSettings.fogMode = value;
                    TmcgiSettings.changedLocal();
                }),
            net.minecraft.client.gui.components.CycleButton.<Integer>builder(v -> net.minecraft.network.chat.Component.literal(v + "%"), TmcgiSettings.fogChance)
                .withValues(java.util.Arrays.stream(TmcgiSettings.FOG_CHANCES).boxed().toList())
                .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.fogChance.tooltip")))
                .create(0, 0, 150, 20, TmcgiSettingsScreen.t("option.fogChance"), (button, value) -> {
                    TmcgiSettings.fogChance = value;
                    TmcgiSettings.changedLocal();
                }));
    }
}
