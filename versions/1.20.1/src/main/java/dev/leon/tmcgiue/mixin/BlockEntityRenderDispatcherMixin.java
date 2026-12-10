package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.leon.tmcgiue.EntityCapture;
import dev.leon.tmcgiue.core.VisibilityStore;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A block entity a translator hid in Minecraft (Visibility.HIDDEN_IN_MINECRAFT or HIDDEN) is not drawn by Minecraft. TMCGI's own capture calls the same method: its
 * buffers are let through. 1.20.1: render (26.3: tryExtractRenderState). The census counts the block entities Minecraft draws (EntityCensus).
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void tmcgiue$hidden(BlockEntity blockEntity, float partialTick, PoseStack stack, MultiBufferSource source, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.blockEntity(source);
        if (!VisibilityStore.INSTANCE.isEmpty() && !EntityCapture.capturing(source)) {
            var pos = blockEntity.getBlockPos();
            if (VisibilityStore.INSTANCE.blockEntityHiddenInMinecraft(pos.getX(), pos.getY(), pos.getZ())) {
                ci.cancel();
            }
        }
    }
}
