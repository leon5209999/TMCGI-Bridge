package dev.leon.tmcgiue;

import dev.leon.tmcgiue.ui.LutPickerView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;

/**
 * Post Processing & Effects: a page of Minecraft's options like the render and weather pages. Its picture filter button opens the mod's own interface (LutPickerView,
 * shown by McUiScreen), which comes back here. The filter takes effect at once, so leaving this page restarts nothing.
 */
final class TmcgiPostProcessScreen extends OptionsSubScreen {
    TmcgiPostProcessScreen(Screen lastScreen) {
        super(lastScreen, Minecraft.getInstance().options, TmcgiSettingsScreen.t("screen.postProcess"));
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

    @Override
    protected void addOptions() {
        list.addBig(Button.builder(TmcgiSettingsScreen.t("button.lut"),
            b -> minecraft.gui.setScreen(McUiScreen.open(this, new LutPickerView(new TmcgiLutPicker())))).build());
    }
}
