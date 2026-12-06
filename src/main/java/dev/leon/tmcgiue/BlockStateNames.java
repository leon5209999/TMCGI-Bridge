package dev.leon.tmcgiue;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Block states as the renderer's block model library reads them: "minecraft:oak_stairs[facing=east,half=bottom,shape=straight]". Any thread. */
final class BlockStateNames {
    private static final java.util.concurrent.ConcurrentHashMap<BlockState, String> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private BlockStateNames() {
    }

    static String of(BlockState state) {
        String cached = CACHE.get(state);
        if (cached != null) {
            return cached;
        }
        StringBuilder text = new StringBuilder(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        List<Property<?>> properties = new ArrayList<>(state.getProperties());
        if (!properties.isEmpty()) {
            properties.sort(Comparator.comparing(Property::getName));
            text.append('[');
            for (int i = 0; i < properties.size(); i++) {
                if (i > 0) {
                    text.append(',');
                }
                Property<?> property = properties.get(i);
                text.append(property.getName()).append('=').append(valueName(state, property));
            }
            text.append(']');
        }
        String result = text.toString();
        CACHE.put(state, result);
        return result;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String valueName(BlockState state, Property<?> property) {
        return ((Property) property).getName(state.getValue(property));
    }
}
