package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.EntityCapture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.20.1 PORT: text drawn into EntityCapture's buffers (the lines of a sign, a mod's text in the world) becomes 26.3's submitText: an image of the line, not the
 * font's glyphs. The Component overload goes through the FormattedCharSequence one; the String ones end in the eleven argument one. The census counts the
 * text Minecraft draws in the world (EntityCensus).
 */
@Mixin(Font.class)
public abstract class FontMixin {
    @Shadow
    public abstract int width(FormattedCharSequence text);

    @Inject(method = "drawInBatch(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I",
        at = @At("HEAD"), cancellable = true)
    private void tmcgiue$sequence(FormattedCharSequence text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource source,
                                  Font.DisplayMode mode, int background, int light, CallbackInfoReturnable<Integer> cir) {
        dev.leon.tmcgiue.EntityCensus.call("text", source);
        if (EntityCapture.text(pose, x, y, text, color, 0, source)) {
            cir.setReturnValue((int) x + width(text) + (shadow ? 1 : 0));
        }
    }

    @Inject(method = "drawInBatch(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;IIZ)I",
        at = @At("HEAD"), cancellable = true)
    private void tmcgiue$string(String text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource source, Font.DisplayMode mode,
                                int background, int light, boolean bidirectional, CallbackInfoReturnable<Integer> cir) {
        dev.leon.tmcgiue.EntityCensus.call("text", source);
        FormattedCharSequence sequence = FormattedCharSequence.forward(text, Style.EMPTY);
        if (EntityCapture.text(pose, x, y, sequence, color, 0, source)) {
            cir.setReturnValue((int) x + width(sequence) + (shadow ? 1 : 0));
        }
    }

    /** A sign whose text glows: the outline colour makes the text shine (as 26.3's submitText with an outline). */
    @Inject(method = "drawInBatch8xOutline", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$outline(FormattedCharSequence text, float x, float y, int color, int outline, Matrix4f pose, MultiBufferSource source, int light,
                                 CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.call("text", source);
        if (EntityCapture.text(pose, x, y, text, color, outline, source)) {
            ci.cancel();
        }
    }
}
