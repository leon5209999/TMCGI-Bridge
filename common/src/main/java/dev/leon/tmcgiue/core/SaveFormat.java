package dev.leon.tmcgiue.core;

import java.util.List;
import java.util.Map;

/**
 * How Minecraft writes the chunks of a saved world, for the renderer, which reads the region files itself (SAVE_FORMAT). When a new Minecraft renames a field or keeps biomes in
 * cells of another size, this table is what changes, and not the renderer. A new structure still needs a new renderer.
 *
 * <p>It names every version, not only this game's: chunks that were not saved since a world was upgraded still have the layout of the version that wrote them. The renderer has the
 * same table built in, for Bridges that do not send one.
 */
public final class SaveFormat {
    /**
     * The layout of the chunks from a data version on (the chunk's own DataVersion), up to the next one's.
     *
     * @param biomeBits a section has 2^biomeBits biomes along each axis: 2 is one for each 4 x 4 x 4 blocks, 4 is one for each block
     * @param spanning  a packed block index goes on into the next long; otherwise a long holds whole ones only
     */
    public record Layout(int fromDataVersion, int biomeBits, boolean spanning) {
    }

    /** The oldest first. */
    public static final List<Layout> LAYOUTS = List.of(
        new Layout(0, 2, true),
        // 20w17a (1.16)
        new Layout(2529, 2, false),
        // A snapshot of 26.4: the biomes of each block, with those of the world generation apart (noise_biomes)
        new Layout(5116, 4, false));

    /**
     * Names the renderer does not know, each with the one it knows in its place: fields of a chunk, a section or a palette (sections, block_states, biomes, palette, data, ...) and
     * the status of a chunk that has all its blocks (full). Upper and lower case are the same to the renderer: 26.4's "status" for "Status" needs no entry.
     */
    public static final Map<String, String> NAMES = Map.of();

    private SaveFormat() {
    }
}
