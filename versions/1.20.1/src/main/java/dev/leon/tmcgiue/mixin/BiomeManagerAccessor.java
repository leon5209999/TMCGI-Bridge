package dev.leon.tmcgiue.mixin;

import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The hashed seed of a level (what the server sends when the player joins or changes world; not the seed itself): ChunkCache keeps the chunks of each world of a
 * server apart by it, as the worlds behind one address of a proxy network (a lobby, a survival world) all have the same dimension names.
 */
@Mixin(BiomeManager.class)
public interface BiomeManagerAccessor {
    @Accessor("biomeZoomSeed")
    long tmcgiue$biomeZoomSeed();
}
