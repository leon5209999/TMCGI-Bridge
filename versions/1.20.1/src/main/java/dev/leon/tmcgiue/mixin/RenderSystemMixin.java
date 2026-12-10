package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.leon.tmcgiue.ParticleCapture;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.20.1 PORT: while ParticleCapture asks a mod's particle render type for its texture (it runs its begin once), the texture it binds is caught, not bound. */
@Mixin(value = RenderSystem.class, remap = false)
public abstract class RenderSystemMixin {
    @Inject(method = "setShaderTexture(ILnet/minecraft/resources/ResourceLocation;)V", at = @At("HEAD"), cancellable = true)
    private static void tmcgiue$byName(int unit, ResourceLocation location, CallbackInfo ci) {
        if (ParticleCapture.probing) {
            ParticleCapture.probed(unit, location);
            ci.cancel();
        }
    }

    @Inject(method = "setShaderTexture(II)V", at = @At("HEAD"), cancellable = true)
    private static void tmcgiue$byId(int unit, int id, CallbackInfo ci) {
        if (ParticleCapture.probing) {
            ParticleCapture.probed(unit, id);
            ci.cancel();
        }
    }
}
