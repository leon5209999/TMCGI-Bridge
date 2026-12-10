package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.screens.OptionsScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The TMCGI page opens from Minecraft's Options screen, one level above the video settings: a button across both columns under the grid of the other pages' buttons.
 * 1.20.1: OptionsScreen is in gui.screens (26.3: gui.screens.options), and Done is the grid's last row (26.3: the layout's footer), so the button goes in just before
 * it: the only addChild with cell settings in init is Done's.
 */
@Mixin(OptionsScreen.class)
public abstract class OptionsScreenMixin {
    @Redirect(method = "init()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/layouts/GridLayout$RowHelper;addChild(Lnet/minecraft/client/gui/layouts/LayoutElement;ILnet/minecraft/client/gui/layouts/LayoutSettings;)Lnet/minecraft/client/gui/layouts/LayoutElement;"))
    private LayoutElement tmcgiue$addPage(GridLayout.RowHelper rows, LayoutElement done, int columns, LayoutSettings settings) {
        Screen self = (Screen) (Object) this;
        // Two buttons of 150 with the grid's spacing: 310 fills the row as the two columns do.
        rows.addChild(Button.builder(TmcgiSettingsScreen.t("button.open"), b -> Minecraft.getInstance().setScreen(new TmcgiSettingsScreen(self))).width(310).build(), 2);
        return rows.addChild(done, columns, settings);
    }
}
