package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.TextInputManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether one of Minecraft's text fields takes text, and where it is (in window points). */
@Mixin(TextInputManager.class)
public interface TextInputManagerAccessor {
    @Accessor("textInputEnabled")
    boolean tmcgiue$textInputEnabled();

    @Accessor("hasTextInputArea")
    boolean tmcgiue$hasTextInputArea();

    @Accessor("areaX")
    int tmcgiue$areaX();

    @Accessor("areaY")
    int tmcgiue$areaY();

    @Accessor("areaWidth")
    int tmcgiue$areaWidth();

    @Accessor("areaHeight")
    int tmcgiue$areaHeight();
}
