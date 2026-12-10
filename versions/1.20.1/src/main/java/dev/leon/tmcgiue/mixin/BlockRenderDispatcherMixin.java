package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.leon.tmcgiue.EntityCensus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.20.1 PORT: the census counts the block models Minecraft draws outside the terrain, blocks held or carried by entities (26.3: SubmitNodeStorageMixin, submitBlockModel). See EntityCensus. */
@Mixin(BlockRenderDispatcher.class)
public abstract class BlockRenderDispatcherMixin {
    @Inject(method = "renderSingleBlock", at = @At("HEAD"))
    private void tmcgiue$census(BlockState state, PoseStack stack, MultiBufferSource source, int light, int overlay, CallbackInfo ci) {
        EntityCensus.call("block model", source);
    }
}
