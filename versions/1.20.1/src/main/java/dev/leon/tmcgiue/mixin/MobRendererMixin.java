package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.leon.tmcgiue.EntityCensus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.20.1 PORT: the census counts the leashes Minecraft draws (26.3: SubmitNodeStorageMixin, submitLeash). See EntityCensus. */
@Mixin(MobRenderer.class)
public abstract class MobRendererMixin {
    @Inject(method = "renderLeash", at = @At("HEAD"))
    private void tmcgiue$census(Mob mob, float partialTick, PoseStack stack, MultiBufferSource source, Entity holder, CallbackInfo ci) {
        EntityCensus.call("leash", source);
    }
}
