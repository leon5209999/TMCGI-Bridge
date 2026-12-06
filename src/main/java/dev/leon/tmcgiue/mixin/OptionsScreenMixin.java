package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The TMCGI page opens from Minecraft's Options screen, one level above the video settings:
 * a button across both columns under the grid of the other pages' buttons (Skin Customization ... Credits & Attribution, five rows of two).
 */
@Mixin(OptionsScreen.class)
public abstract class OptionsScreenMixin {
    /** The grid of buttons, as init gives it to the layout's contents: a row is added under it. */
    @ModifyArg(method = "init()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/layouts/HeaderAndFooterLayout;addToContents(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;"))
    private LayoutElement tmcgiue$addPage(LayoutElement contents) {
        if (contents instanceof GridLayout grid) {
            Screen self = (Screen) (Object) this;
            // Two buttons of 150 with the grid's padding of 4 on each side: 308 fills the row as the two columns do.
            grid.addChild(Button.builder(TmcgiSettingsScreen.t("button.open"), b -> Minecraft.getInstance().gui.setScreen(new TmcgiSettingsScreen(self))).width(308).build(),
                5, 0, 1, 2);
        }
        return contents;
    }
}
