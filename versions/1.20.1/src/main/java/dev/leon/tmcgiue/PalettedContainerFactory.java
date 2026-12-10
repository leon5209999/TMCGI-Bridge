package dev.leon.tmcgiue;

import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/**
 * 1.20.1 PORT: the codecs of a chunk section's blocks and biomes, as 26.3's PalettedContainerFactory (Level.palettedContainerFactory) gives them. 1.20.1 makes them
 * in ChunkSerializer, privately: the same codecs are made here from public parts.
 */
record PalettedContainerFactory(Codec<PalettedContainer<BlockState>> blockStatesContainerCodec, Codec<PalettedContainerRO<Holder<Biome>>> biomeContainerCodec) {
    private static final Codec<PalettedContainer<BlockState>> BLOCK_STATES = PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, BlockState.CODEC,
        PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());
    private static RegistryAccess cachedFor;
    private static PalettedContainerFactory cached;

    /** Client thread. */
    static synchronized PalettedContainerFactory of(RegistryAccess access) {
        if (access != cachedFor) {
            Registry<Biome> biomes = access.registryOrThrow(Registries.BIOME);
            cached = new PalettedContainerFactory(BLOCK_STATES, PalettedContainer.codecRO(biomes.asHolderIdMap(), biomes.holderByNameCodec(),
                PalettedContainer.Strategy.SECTION_BIOMES, biomes.getHolderOrThrow(Biomes.PLAINS)));
            cachedFor = access;
        }
        return cached;
    }
}
