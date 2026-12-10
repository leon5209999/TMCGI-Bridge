package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.HiddenParticles;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes no particle of the types in the config (particles.hidden), and gives the ones it makes their type id (ParticleTypes, for the translators' hooks). */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    /** The census (EntityCensus): Minecraft's drawing of the particles, once per frame (26.3 counts its quad particle groups). */
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F)V",
        at = @At("HEAD"))
    private void tmcgiue$census(com.mojang.blaze3d.vertex.PoseStack stack, net.minecraft.client.renderer.MultiBufferSource.BufferSource source,
                                net.minecraft.client.renderer.LightTexture light, net.minecraft.client.Camera camera, float partialTick, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.call("particles", source);
    }

    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$hide(ParticleOptions options, double x, double y, double z, double vx, double vy, double vz, CallbackInfoReturnable<Particle> cir) {
        if (HiddenParticles.isHidden(options)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "createParticle", at = @At("RETURN"), require = 0)
    private void tmcgiue$type(ParticleOptions options, double x, double y, double z, double vx, double vy, double vz, CallbackInfoReturnable<Particle> cir) {
        Particle particle = cir.getReturnValue();
        if (particle != null && options != null && dev.leon.tmcgiue.ParticleTypes.recording) {
            var key = net.minecraft.core.registries.BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
            ((dev.leon.tmcgiue.ParticleTypes.Holder) particle).tmcgiue$setType(key == null ? null : key.toString());
        }
    }
}
