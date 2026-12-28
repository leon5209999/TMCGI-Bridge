package dev.leon.tmcgiue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.FocusableTextWidget;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The options list of the TMCGI pages that have section titles. Minecraft 26.2 draws a title at the left edge of the options, 26.3 and later in the middle: this one draws
 * and spaces it as 26.3 does, so the pages look the same in all versions. Minecraft's own option screens keep theirs.
 */
final class TmcgiOptionsList extends OptionsList {
    private static final int LINE_HEIGHT = 9;
    private final OptionsSubScreen page;

    TmcgiOptionsList(Minecraft minecraft, int width, OptionsSubScreen page) {
        super(minecraft, width, page);
        this.page = page;
    }

    @Override
    public void addHeader(Component text) {
        int paddingTop = children().isEmpty() ? 0 : LINE_HEIGHT * 2;
        addEntry(new Title(page, text, paddingTop), paddingTop + LINE_HEIGHT * 2);
    }

    private static final class Title extends OptionsList.AbstractEntry {
        private final Screen page;
        private final int paddingTop;
        private final FocusableTextWidget widget;

        Title(Screen page, Component text, int paddingTop) {
            this.page = page;
            this.paddingTop = paddingTop;
            widget = FocusableTextWidget.builder(text, page.getFont()).alwaysShowBorder(false).backgroundFill(FocusableTextWidget.BackgroundFill.ON_FOCUS).build();
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
            widget.setPosition(page.width / 2 - widget.getWidth() / 2, getContentY() + paddingTop);
            widget.extractRenderState(graphics, mouseX, mouseY, a);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(widget);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(widget);
        }
    }
}
