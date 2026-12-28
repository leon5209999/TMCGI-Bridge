package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.leon.tmcgiue.EntityCapture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.1 PORT: a name tag drawn while EntityCapture draws its entity becomes the label quad of 26.3's submitNameTag, not letters of the font. */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "renderNameTag", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$nameTag(Entity entity, Component text, PoseStack stack, MultiBufferSource source, int light, float partialTick, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.call("name tag", source);
        if (EntityCapture.nameTag(entity, text, stack, source, partialTick)) {
            ci.cancel();
        }
    }

    /** The census counts the leashes Minecraft draws (26.3: SubmitNodeStorageMixin, submitLeash). 1.21.1: any entity can be leashed (1.20.1: MobRenderer). See EntityCensus. */
    @Inject(method = "renderLeash", at = @At("HEAD"))
    private void tmcgiue$leash(Entity entity, float partialTick, PoseStack stack, MultiBufferSource source, Entity holder, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.call("leash", source);
    }
}
