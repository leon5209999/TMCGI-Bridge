package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.EntityCapture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.20.1 PORT: while EntityCapture records, Minecraft's own buffer source is its capture buffers. Code that draws there instead of into the buffers it was handed is
 * recorded too: the CUSTOM particles (the elder guardian's ghost, an item being picked up), and renderers of mods that do the same. 26.3 needs none of this: its
 * particle groups and renderers submit to the collector they are given.
 */
@Mixin(RenderBuffers.class)
public abstract class RenderBuffersMixin {
    @Inject(method = "bufferSource", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$capture(CallbackInfoReturnable<MultiBufferSource.BufferSource> cir) {
        MultiBufferSource.BufferSource capture = EntityCapture.captureBuffers();
        if (capture != null) {
            cir.setReturnValue(capture);
        }
    }
}
