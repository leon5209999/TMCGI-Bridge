package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.20.1: setBlockState(BlockPos, BlockState, boolean moved) (26.3: an int of flags). */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
    /** The return value is the previous state, or null when nothing changed. */
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void tmcgiue$onSetBlockState(BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> cir) {
        if (cir.getReturnValue() == null) {
            return;
        }
        if (((LevelChunk) (Object) this).getLevel().isClientSide()) {
            TmcgiUeBridgeClient.onBlockChanged(pos);
        }
    }
}
