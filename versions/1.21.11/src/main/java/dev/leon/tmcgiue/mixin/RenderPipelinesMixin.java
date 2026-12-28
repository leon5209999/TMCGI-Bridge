package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import net.minecraft.client.renderer.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 1.21.11 PORT: Minecraft's vignette (over the world with Fancy graphics, over the end poem and the credits) darkens what is under it with ZERO, ONE_MINUS_SRC_COLOR, and
 * does the same to the alpha. Its texture is opaque, so the whole screen got an alpha of 0. Where the renderer's window shows the interface (UiCapture) what was under it
 * would be gone and the world would show through. The colours are darkened as before and the alpha is kept, as 26.2's own vignette pipeline does. Without the renderer's
 * window nothing reads the alpha.
 */
@Mixin(RenderPipelines.class)
public abstract class RenderPipelinesMixin {
    @ModifyArg(method = "<clinit>", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;withBlend(Lcom/mojang/blaze3d/pipeline/BlendFunction;)Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;"))
    private static BlendFunction tmcgiue$vignetteKeepsAlpha(BlendFunction blend) {
        return new BlendFunction(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_COLOR).equals(blend)
            ? new BlendFunction(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_COLOR, SourceFactor.ZERO, DestFactor.ONE) : blend;
    }
}
