package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.TextInputManager;
import com.mojang.blaze3d.platform.Window;
import dev.leon.tmcgiue.TextInputArea;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.2 PORT: Minecraft hands the place of its text field on to GLFW and forgets it; it is kept here (26.3 keeps it itself). */
@Mixin(TextInputManager.class)
public abstract class TextInputManagerMixin implements TextInputArea {
    @Shadow
    @Final
    private Window window;
    @Shadow
    private boolean textInputEnabled;
    @Unique
    private float[] tmcgiue$area;

    @Inject(method = "setTextInputArea(IIII)V", at = @At("HEAD"))
    private void tmcgiue$keepArea(int x0, int y0, int x1, int y1, CallbackInfo ci) {
        float scale = window.getGuiScale();
        tmcgiue$area = new float[]{x0 * scale, y0 * scale, (x1 - x0) * scale, (y1 - y0) * scale};
    }

    @Inject(method = "stopTextInput()V", at = @At("HEAD"))
    private void tmcgiue$dropArea(CallbackInfo ci) {
        tmcgiue$area = null;
    }

    @Override
    public boolean tmcgiue$textInputEnabled() {
        return textInputEnabled;
    }

    @Override
    public float[] tmcgiue$textInputArea() {
        return tmcgiue$area;
    }
}
