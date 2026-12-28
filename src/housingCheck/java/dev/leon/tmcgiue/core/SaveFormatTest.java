package dev.leon.tmcgiue.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** SAVE_FORMAT as the renderer reads it, and the rules it checks the table by (it ignores one that breaks them). */
public final class SaveFormatTest {
    public static void main(String[] args) {
        check(SaveFormat.LAYOUTS.get(0).fromDataVersion() == 0, "the first layout starts at 0");
        int before = -1;
        for (SaveFormat.Layout layout : SaveFormat.LAYOUTS) {
            check(layout.fromDataVersion() > before, "layouts go up");
            check(layout.biomeBits() >= 0 && layout.biomeBits() <= 4, "biome bits 0 to 4");
            before = layout.fromDataVersion();
        }
        read(SaveFormat.LAYOUTS, SaveFormat.NAMES);
        read(List.of(new SaveFormat.Layout(0, 2, true), new SaveFormat.Layout(6000, 3, false)), Map.of("biome_cells", "biomes"));
        System.out.println("SaveFormatTest passed");
    }

    private static void read(List<SaveFormat.Layout> layouts, Map<String, String> names) {
        byte[] frame = BridgeProtocol.saveFormat(layouts, names);
        ByteBuffer in = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        check(in.getInt() == frame.length - 4, "length");
        check((in.get() & 0xFF) == BridgeProtocol.SAVE_FORMAT, "type");
        check((in.get() & 0xFF) == layouts.size(), "layout count");
        for (SaveFormat.Layout layout : layouts) {
            check(in.getInt() == layout.fromDataVersion(), "data version");
            check(in.get() == layout.biomeBits(), "biome bits");
            check((in.get() & 1) == (layout.spanning() ? 1 : 0), "spanning");
        }
        int count = in.getShort() & 0xFFFF;
        check(count == names.size(), "name count");
        for (int i = 0; i < count; i++) {
            String name = text(in);
            check(text(in).equals(names.get(name)), "name " + name);
        }
        check(!in.hasRemaining(), "nothing left");
    }

    private static String text(ByteBuffer in) {
        byte[] bytes = new byte[in.getShort() & 0xFFFF];
        in.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
