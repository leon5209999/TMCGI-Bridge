package dev.leon.tmcgiue;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import dev.leon.tmcgiue.core.BridgeProtocol;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The block states of the far terrain and how each is drawn: the colour it has from far away, and the sprites (with their tints) of its top and its sides for the near part
 * of the terrain. A state gets an id when it is first seen, and the renderer is told the entries (LOD_PALETTE, LOD_TEXTURES) before the first tile that uses them. The ids
 * stay the same for as long as the game runs; after a new connection all entries are sent again.
 */
final class LodPalette {
    static final int FLAG_WATER = 1;

    record Entry(int id, String name, int rgb, int flags, TextureAtlasSprite top, int topTint, TextureAtlasSprite side, int sideTint) {
    }

    private final Map<String, Integer> ids = new HashMap<>();
    private final List<Entry> entries = new ArrayList<>();
    /** How many entries the renderer has been told about. */
    private int sent;
    /** Entries already told whose look changed since: told again with the next unsent ones. */
    private final java.util.Set<Integer> resendIds = new java.util.LinkedHashSet<>();

    /** The id of a block state (its serial string), or -1 when it has none yet. */
    synchronized int idOf(String serial) {
        Integer id = ids.get(serial);
        return id == null ? -1 : id;
    }

    synchronized Entry add(String serial, LodColors.Look look) {
        Integer existing = ids.get(serial);
        if (existing != null) {
            Entry known = entries.get(existing);
            if (known.rgb() == look.rgb() && known.flags() == look.flags() && known.top() == look.top() && known.topTint() == look.topTint()
                && known.side() == look.side() && known.sideTint() == look.sideTint()) {
                return known;
            }
            // The look changed (a translator's block or fluid look: water made plain is no longer water). Same id, told to the renderer again, which replaces it.
            Entry changed = new Entry(known.id(), serial, look.rgb(), look.flags(), look.top(), look.topTint(), look.side(), look.sideTint());
            entries.set(known.id(), changed);
            if (known.id() < sent) {
                resendIds.add(known.id());
            }
            return changed;
        }
        Entry entry = new Entry(entries.size(), serial, look.rgb(), look.flags(), look.top(), look.topTint(), look.side(), look.sideTint());
        if (entries.size() < 120) {
            TmcgiUeBridgeClient.LOGGER.info("Far terrain colour of {}: #{}{}", serial, String.format("%06X", look.rgb()), (look.flags() & FLAG_WATER) != 0 ? " (water)" : "");
        }
        ids.put(serial, entry.id());
        entries.add(entry);
        return entry;
    }

    /** The entries that the renderer has not been told yet (they count as told after this). */
    synchronized List<Entry> takeUnsent() {
        List<Entry> fresh = new ArrayList<>();
        for (int id : resendIds) {
            fresh.add(entries.get(id));
        }
        resendIds.clear();
        fresh.addAll(entries.subList(sent, entries.size()));
        sent = entries.size();
        return fresh;
    }

    /** After a new connection (or lost frames): everything is told again. */
    synchronized void resend() {
        sent = 0;
        resendIds.clear();
    }

    synchronized int size() {
        return entries.size();
    }

    /** LOD_PALETTE 24 (see BridgeProtocol). */
    static byte[] paletteFrame(List<Entry> entries) {
        ByteBuffer buffer = BridgeProtocol.frame(BridgeProtocol.LOD_PALETTE, 2 + entries.size() * 6);
        buffer.putShort((short) entries.size());
        for (Entry entry : entries) {
            buffer.putShort((short) entry.id()).put((byte) entry.flags()).put((byte) (entry.rgb() >> 16)).put((byte) (entry.rgb() >> 8)).put((byte) entry.rgb());
        }
        return buffer.array();
    }

    /** LOD_TEXTURES 27 (see BridgeProtocol). */
    static byte[] texturesFrame(List<String[]> names, List<Entry> entries) {
        int size = 2;
        List<byte[][]> encoded = new ArrayList<>();
        for (String[] pair : names) {
            byte[] top = pair[0] == null ? new byte[0] : pair[0].getBytes(StandardCharsets.UTF_8);
            byte[] side = pair[1] == null ? new byte[0] : pair[1].getBytes(StandardCharsets.UTF_8);
            encoded.add(new byte[][] {top, side});
            size += 2 + 6 + 2 + top.length + 2 + side.length;
        }
        ByteBuffer buffer = BridgeProtocol.frame(BridgeProtocol.LOD_TEXTURES, size);
        buffer.putShort((short) entries.size());
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            byte[][] pair = encoded.get(i);
            buffer.putShort((short) entry.id());
            buffer.put((byte) (entry.topTint() >> 16)).put((byte) (entry.topTint() >> 8)).put((byte) entry.topTint());
            buffer.put((byte) (entry.sideTint() >> 16)).put((byte) (entry.sideTint() >> 8)).put((byte) entry.sideTint());
            buffer.putShort((short) pair[0].length).put(pair[0]);
            buffer.putShort((short) pair[1].length).put(pair[1]);
        }
        return buffer.array();
    }
}
