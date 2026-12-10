package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.leon.tmcgiue.EntityCapture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1 PORT: an item model drawn into EntityCapture's buffers is recorded as cube parts of its quads (26.3: submitItem). Models that Fabric's renderer draws itself
 * (not vanilla) do not come here: their vertices are recorded as a mesh. The census counts the items Minecraft draws in the world (EntityCensus).
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Inject(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
        at = @At("HEAD"))
    private void tmcgiue$census(ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack pose, MultiBufferSource source, int light, int overlay,
                                BakedModel model, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.call("item", source);
    }

    @Inject(method = "renderModelLists", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$capture(BakedModel model, ItemStack stack, int light, int overlay, PoseStack pose, VertexConsumer consumer, CallbackInfo ci) {
        if (EntityCapture.item(model, stack, overlay, pose, consumer)) {
            ci.cancel();
        }
    }
}
