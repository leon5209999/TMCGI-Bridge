package dev.leon.tmcgiue.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Terrain preloading writes a chunk it generated at once (ChunkPreloader), with the method the game's unloading writes chunks with. Waiting for the game to unload
 * it does not work: a chunk stays loaded while a ticket within about 8 chunks keeps it (the chunk levels around a FEATURES ticket), and the preloading's next chunks are its neighbours.
 */
@Mixin(ChunkMap.class)
public interface ChunkMapInvoker {
    /** Server thread only, and only when no worldgen thread can be writing into the chunk (ChunkPreloader.canWrite). Writes the chunk to the storage (in the region file at the next flush) when it has changes; false when there was nothing to write. */
    @Invoker("save")
    boolean tmcgiue$save(ChunkAccess chunk);

    /** Server thread only. The game's state of a loaded chunk; null when it is not loaded or about to be unloaded. */
    @Invoker("getUpdatingChunkIfPresent")
    ChunkHolder tmcgiue$updatingHolder(long pos);

    /** Server thread only. The chunks that were let go of and are not written yet. */
    @Accessor("pendingUnloads")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> tmcgiue$pendingUnloads();
}
