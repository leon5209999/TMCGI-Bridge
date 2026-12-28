package dev.leon.tmcgiue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.21.1 PORT: what 26.3's OptionsSubScreen gives the TMCGI pages, so that their option code stays the same on every version: a scrolling list of widgets with
 * addBig (one 310 wide), addSmall (two 150 wide side by side) and addHeader (a centred title row), the page's title, and Done at the bottom. 1.21.1's own
 * OptionsSubScreen takes no header rows and no plain widget across the row (its OptionsList.addBig takes an OptionInstance). The list goes from 32 pixels under the
 * top to 32 above the bottom, rows 25 high.
 */
abstract class TmcgiOptionsScreen extends Screen {
    private static final int TOP = 32;
    private static final int BOTTOM = 32;
    private static final int ROW_HEIGHT = 25;

    protected final Screen lastScreen;
    protected final Options options;
    protected WidgetList list;

    protected TmcgiOptionsScreen(Screen lastScreen, Options options, Component title) {
        super(title);
        this.lastScreen = lastScreen;
        this.options = options;
    }

    /** The page's rows, added to list (26.3: OptionsSubScreen.addOptions). */
    protected abstract void addOptions();

    @Override
    protected void init() {
        list = new WidgetList(minecraft, width, height - TOP - BOTTOM, TOP, ROW_HEIGHT);
        addOptions();
        addRenderableWidget(list);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).bounds(width / 2 - 100, height - 27, 200, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 1.21.1: Screen.render draws the background (which blurs what is already there) and then the widgets: nothing may be drawn before it.
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, (TOP - font.lineHeight) / 2, 0xFFFFFF);
    }

    @Override
    public void removed() {
        minecraft.options.save();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(lastScreen);
    }

    /** The rows of a TMCGI page. */
    static final class WidgetList extends ContainerObjectSelectionList<WidgetList.Row> {
        WidgetList(Minecraft minecraft, int width, int height, int top, int rowHeight) {
            super(minecraft, width, height, top, rowHeight);
        }

        /** One widget across the row. */
        void addBig(AbstractWidget widget) {
            widget.setX(width / 2 - 155);
            widget.setWidth(310);
            addEntry(new Row(List.of(widget), null));
        }

        /** Two widgets side by side; second may be null. */
        void addSmall(AbstractWidget first, AbstractWidget second) {
            List<AbstractWidget> widgets = new ArrayList<>();
            first.setX(width / 2 - 155);
            first.setWidth(150);
            widgets.add(first);
            if (second != null) {
                second.setX(width / 2 + 5);
                second.setWidth(150);
                widgets.add(second);
            }
            addEntry(new Row(widgets, null));
        }

        /** A title over the rows that follow. */
        void addHeader(Component text) {
            addEntry(new Row(List.of(), text));
        }

        double scrollAmount() {
            return getScrollAmount();
        }

        @Override
        public int getRowWidth() {
            return 400;
        }

        @Override
        protected int getScrollbarPosition() {
            return width / 2 + 165;
        }

        static final class Row extends ContainerObjectSelectionList.Entry<Row> {
            private final List<AbstractWidget> widgets;
            private final Component header;

            Row(List<AbstractWidget> widgets, Component header) {
                this.widgets = widgets;
                this.header = header;
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean hovered, float partialTick) {
                if (header != null) {
                    Minecraft minecraft = Minecraft.getInstance();
                    graphics.drawCenteredString(minecraft.font, header, left + width / 2, top + (height - minecraft.font.lineHeight) / 2, 0xFFFFFF);
                }
                for (AbstractWidget widget : widgets) {
                    widget.setY(top);
                    widget.render(graphics, mouseX, mouseY, partialTick);
                }
            }

            @Override
            public List<? extends GuiEventListener> children() {
                return widgets;
            }

            @Override
            public List<? extends NarratableEntry> narratables() {
                return widgets;
            }
        }
    }
}
