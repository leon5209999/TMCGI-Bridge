package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.ParticleTypes;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes a particle's type id current while it extracts its quads (ParticleTypes). Both ways in: extract, and the quad method that a particle overriding extract
 * usually still calls. Not required: without it particles have no type for the hooks.
 */
@Mixin(SingleQuadParticle.class)
public abstract class SingleQuadParticleMixin {
    @Inject(method = "extract", at = @At("HEAD"), require = 0)
    private void tmcgiue$begin(QuadParticleRenderState state, Camera camera, float partialTick, CallbackInfo ci) {
        if (ParticleTypes.recording) {
            ParticleTypes.current = ((ParticleTypes.Holder) this).tmcgiue$type();
        }
    }

    @Inject(method = "extract", at = @At("RETURN"), require = 0)
    private void tmcgiue$end(QuadParticleRenderState state, Camera camera, float partialTick, CallbackInfo ci) {
        ParticleTypes.current = null;
    }

    @Inject(method = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V", at = @At("HEAD"), require = 0)
    private void tmcgiue$beginQuad(QuadParticleRenderState state, Quaternionf rotation, float x, float y, float z, float partialTick, CallbackInfo ci) {
        if (ParticleTypes.recording) {
            ParticleTypes.current = ((ParticleTypes.Holder) this).tmcgiue$type();
        }
    }
}
