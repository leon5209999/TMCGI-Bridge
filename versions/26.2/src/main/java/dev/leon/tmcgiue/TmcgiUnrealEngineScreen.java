package dev.leon.tmcgiue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** What Unreal Engine writes on the screen. They take effect at once, without restarting the renderer (for recording videos). */
final class TmcgiUnrealEngineScreen extends OptionsSubScreen {
    TmcgiUnrealEngineScreen(Screen lastScreen) {
        super(lastScreen, Minecraft.getInstance().options, TmcgiSettingsScreen.t("screen.unreal"));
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

    /** With the section titles in the middle (TmcgiOptionsList). */
    @Override
    protected void addContents() {
        list = layout.addToContents(new TmcgiOptionsList(minecraft, width, this));
        addOptions();
    }

    @Override
    protected void addOptions() {
        list.addHeader(TmcgiSettingsScreen.t("header.onScreen"));
        list.addSmall(
            TmcgiSettingsScreen.toggle("option.statUnit", TmcgiSettings.statUnit, v -> TmcgiSettings.statUnit = v, true),
            TmcgiSettingsScreen.toggle("option.engineWarnings", TmcgiSettings.engineWarnings, v -> TmcgiSettings.engineWarnings = v, true));
        list.addSmall(
            TmcgiSettingsScreen.toggle("option.bakingDebug", TmcgiSettings.bakingDebug, v -> TmcgiSettings.bakingDebug = v, true),
            net.minecraft.client.gui.components.Button.builder(TmcgiSettingsScreen.t("button.hideAll"), b -> {
                TmcgiSettings.statUnit = false;
                TmcgiSettings.engineWarnings = false;
                TmcgiSettings.bakingDebug = false;
                TmcgiSettings.showFrameRate = false;
                TmcgiSettings.changedLive();
                minecraft.gui.setScreen(new TmcgiUnrealEngineScreen(lastScreen));
            }).width(150).tooltip(TmcgiSettingsScreen.tip("button.hideAll")).build());
        list.addSmall(
            TmcgiSettingsScreen.toggle("option.showFrameRate", TmcgiSettings.showFrameRate, v -> TmcgiSettings.showFrameRate = v, true),
            null);
        // The performance recording (PerfRecording): back to the game at once, the chat counts down and says what to do.
        list.addHeader(TmcgiSettingsScreen.t("header.diagnostics"));
        list.addBig(net.minecraft.client.gui.components.Button.builder(TmcgiSettingsScreen.t("button.perfRecord"), b -> PerfRecording.start(minecraft))
            .tooltip(net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("button.perfRecord.tooltip"))).build());
    }
}
