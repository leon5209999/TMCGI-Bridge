package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.EntityCapture;
import dev.leon.tmcgiue.core.VisibilityStore;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A block entity a translator hid in Minecraft (Visibility.HIDDEN_IN_MINECRAFT or HIDDEN) gives Minecraft no render state, so Minecraft does not draw it. TMCGI's
 * own capture calls the same method: while it does (EntityCapture.capturingBlockEntities) the block entity is let through.
 * 1.21.11 PORT: tryExtractRenderState has three arguments (26.2: a fourth, whether the block entity is drawn from everywhere).
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true, require = 0)
    private void tmcgiue$hidden(BlockEntity blockEntity, float partialTicks, ModelFeatureRenderer.CrumblingOverlay breakProgress,
                                CallbackInfoReturnable<Object> cir) {
        if (!VisibilityStore.INSTANCE.isEmpty() && !EntityCapture.capturingBlockEntities) {
            var pos = blockEntity.getBlockPos();
            if (VisibilityStore.INSTANCE.blockEntityHiddenInMinecraft(pos.getX(), pos.getY(), pos.getZ())) {
                cir.setReturnValue(null);
            }
        }
    }
}
