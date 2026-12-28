package dev.leon.tmcgiue.mixin;

import java.util.List;
import net.minecraft.world.ticks.ProtoChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * ProtoChunkTicks.pack (what a chunk's save puts into its serializable data) returns the chunk's own live list of ticks; the write that follows runs on an IO thread. A chunk
 * that is still being generated gets ticks scheduled into that list by the worldgen threads of its neighbours (their features), so the write threw ConcurrentModificationException
 * in SerializableChunkData.saveTicks and the game crashed ("Exception on worker thread", Windows tester, with terrain preloading on and a fast move). The game
 * only saves such a chunk when it unloads, which is rare for one that is still being generated; terrain preloading (ChunkPreloader) writes each chunk as soon as it reaches
 * FEATURES, while its neighbours are being made. The list is copied here, on the thread that saves (scheduledTicks does the same for the other callers).
 */
@Mixin(ProtoChunkTicks.class)
public abstract class ProtoChunkTicksMixin<T> {
    @Shadow
    public abstract List<SavedTick<T>> scheduledTicks();

    @Inject(method = "pack", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$packCopy(long gameTime, CallbackInfoReturnable<List<SavedTick<T>>> cir) {
        cir.setReturnValue(this.scheduledTicks());
    }
}
