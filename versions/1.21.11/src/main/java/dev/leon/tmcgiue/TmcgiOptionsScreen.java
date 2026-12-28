package dev.leon.tmcgiue;

import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/**
 * 1.21.11 PORT: the base of all TMCGI pages. Its list is a TmcgiOptionsList, which takes a plain widget across the row (addBig): 1.21.11's own OptionsList takes only
 * Minecraft's options there (26.2: any widget), so the pages could not call it through OptionsSubScreen's field. The option code of the pages stays the same.
 */
abstract class TmcgiOptionsScreen extends OptionsSubScreen {
    /** The same object as OptionsSubScreen.list, with its own type. */
    protected TmcgiOptionsList list;

    protected TmcgiOptionsScreen(Screen lastScreen, Options options, Component title) {
        super(lastScreen, options, title);
    }

    @Override
    protected void addContents() {
        list = layout.addToContents(new TmcgiOptionsList(minecraft, width, this));
        super.list = list;
        addOptions();
    }
}
