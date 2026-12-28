package dev.leon.tmcgiue;

import dev.leon.tmcgiue.ui.ExposureView;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Weather settings: the quality of the volumetric clouds, the volumetric fog, the sun and the exposure (ExposureView), and fog weather (FogWeather). */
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
        // The sun and the picture's exposure have the mod's own interface (ExposureView), over the renderer's bare picture.
        list.addBig(Button.builder(TmcgiSettingsScreen.t("button.exposure"),
            b -> minecraft.gui.setScreen(McUiScreen.open(this, new ExposureView(new TmcgiExposure())))).tooltip(TmcgiSettingsScreen.tip("button.exposure")).build());
        // Fog weather is decided in Minecraft (FogWeather), so these are only kept: no restart of the renderer.
        net.minecraft.network.chat.Component[] modeNames = TmcgiSettingsScreen.texts(TmcgiSettings.FOG_MODE_NAMES);
        list.addSmall(
            CycleButtons.<Integer>of(v -> modeNames[v], java.util.Arrays.stream(TmcgiSettings.FOG_MODES).boxed().toList(), TmcgiSettings.fogMode)
                .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t(TmcgiSettings.FOG_MODE_NAMES[v] + ".tooltip")))
                .create(0, 0, 150, 20, TmcgiSettingsScreen.t("option.fogWeather"), (button, value) -> {
                    TmcgiSettings.fogMode = value;
                    TmcgiSettings.changedLocal();
                }),
            CycleButtons.<Integer>of(v -> net.minecraft.network.chat.Component.literal(v + "%"), java.util.Arrays.stream(TmcgiSettings.FOG_CHANCES).boxed().toList(), TmcgiSettings.fogChance)
                .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.fogChance.tooltip")))
                .create(0, 0, 150, 20, TmcgiSettingsScreen.t("option.fogChance"), (button, value) -> {
                    TmcgiSettings.fogChance = value;
                    TmcgiSettings.changedLocal();
                }));
    }
}
