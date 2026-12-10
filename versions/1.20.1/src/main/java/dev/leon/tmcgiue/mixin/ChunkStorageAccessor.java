package dev.leon.tmcgiue.mixin;

import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 1.20.1 PORT: the chunk storage's writer, whose synchronize gives a future (26.3: ChunkStorage.synchronize is public). The public flushWorker of 1.20.1 waits for it
 * on the calling thread, which the preloading must not do.
 */
@Mixin(ChunkStorage.class)
public interface ChunkStorageAccessor {
    @Accessor("worker")
    IOWorker tmcgiue$worker();
}
