package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.DynamicTexture;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Dynamic textures (API v2): define then pixels, the changed rectangle only, BGRA order, the frame budget, a new connection, size changes and remove. */
public final class DynamicTextureTest {
    public static void main(String[] args) {
        DynamicTextureStore store = DynamicTextureStore.INSTANCE;
        DynamicTexture screen = store.texture("fixture", "screen", 16, 8);
        check(screen.id() == ModelStore.INSTANCE.texture(DynamicTextureStore.PREFIX + "fixture\u0000screen"), "id is the ModelStore handle");
        check(store.texture("fixture", "screen", 16, 8) == screen, "same key and size: same texture");
        Map<String, Integer> ids = new LinkedHashMap<>();
        ids.put(DynamicTextureStore.PREFIX + "fixture\u0000screen", 5);

        // New: a define and nothing else (nothing written).
        List<byte[]> out = send(store, ids, 1);
        check(out.size() == 1, "define only, got " + out.size());
        ByteBuffer define = read(out.get(0), BridgeProtocol.DYN_DEFINE, 5);
        check(define.getShort() == 16 && define.getShort() == 8 && define.get() == 0, "define 16 x 8, nearest");

        // Two writes in one frame: one rectangle around both, newest pixels.
        screen.pixel(2, 1, 0xFF112233).fill(4, 3, 2, 2, 0x80FF0000).pixel(2, 1, 0xFFAABBCC);
        out = send(store, ids, 1);
        check(out.size() == 1, "one pixels frame");
        ByteBuffer pixels = read(out.get(0), BridgeProtocol.DYN_PIXELS, 5);
        check(pixels.getShort() == 2 && pixels.getShort() == 1 && pixels.getShort() == 4 && pixels.getShort() == 4, "rectangle 2,1 4 x 4");
        check((pixels.get() & 0xFF) == 0xCC && (pixels.get() & 0xFF) == 0xBB && (pixels.get() & 0xFF) == 0xAA && (pixels.get() & 0xFF) == 0xFF, "BGRA, the newest pixel");
        check(send(store, ids, 1).isEmpty(), "nothing changed, nothing sent");
        screen.pixel(3, 3, 0xFF000000).pixel(3, 3, 0xFF000000);
        check(send(store, ids, 1).size() == 1, "a change is sent");
        screen.pixel(3, 3, 0xFF000000);
        check(send(store, ids, 1).isEmpty(), "the same colour again is no change");

        // A new connection: define again, then all pixels.
        out = send(store, ids, 2);
        check(out.size() == 2, "define and all pixels on a new connection");
        read(out.get(0), BridgeProtocol.DYN_DEFINE, 5);
        ByteBuffer all = read(out.get(1), BridgeProtocol.DYN_PIXELS, 5);
        check(all.getShort() == 0 && all.getShort() == 0 && all.getShort() == 16 && all.getShort() == 8, "the whole texture");

        // Another size: defined anew, transparent black, nothing written yet.
        store.texture("fixture", "screen", 32, 32);
        out = send(store, ids, 2);
        check(out.size() == 1, "a new size is a define only");
        ByteBuffer resized = read(out.get(0), BridgeProtocol.DYN_DEFINE, 5);
        check(resized.getShort() == 32 && resized.getShort() == 32, "32 x 32");
        int[] back = new int[32 * 32];
        screen.read(back);
        check(back[0] == 0, "starts transparent black");

        // The budget: a second large texture waits for the next frame, and then is sent.
        DynamicTexture big = store.texture("fixture", "big", 1024, 1024);
        ids.put(DynamicTextureStore.PREFIX + "fixture\u0000big", 6);
        send(store, ids, 2);
        screen.fill(0, 0, 32, 32, 0xFFFFFFFF);
        big.fill(0, 0, 1024, 1024, 0xFF00FF00);
        int frames = 0;
        int pixelFrames = 0;
        while (frames < 4) {
            frames++;
            for (byte[] frame : send(store, ids, 2)) {
                pixelFrames++;
                check(frame.length < DynamicTexture.FRAME_BUDGET_BYTES + 64, "one texture at most the budget");
            }
            if (pixelFrames == 2) {
                break;
            }
        }
        check(pixelFrames == 2 && frames == 2, "both sent, over two frames (" + pixelFrames + " in " + frames + ")");

        // Remove: one remove frame; asking again makes it anew under the same id.
        screen.remove();
        out = send(store, ids, 2);
        check(out.size() == 1, "one remove");
        read(out.get(0), BridgeProtocol.DYN_REMOVE, 5);
        check(send(store, ids, 2).isEmpty(), "removed once");
        DynamicTexture again = store.texture("fixture", "screen", 8, 8);
        check(again.id() == screen.id(), "same id after making it again");
        out = send(store, ids, 2);
        check(out.size() == 1, "defined again");
        read(out.get(0), BridgeProtocol.DYN_DEFINE, 5);

        // Bad arguments.
        boolean threw = false;
        try {
            store.texture("fixture", "huge", DynamicTexture.MAX_SIZE + 1, 4);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "a size above MAX_SIZE is refused");
        threw = false;
        try {
            again.pixels(0, 0, 4, 4, new int[10], 0, 4);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "a short array is refused");
        System.out.println("DynamicTextureTest passed");
    }

    private static List<byte[]> send(DynamicTextureStore store, Map<String, Integer> ids, int epoch) {
        List<byte[]> out = new ArrayList<>();
        store.send(ids, epoch, out::add);
        return out;
    }

    private static ByteBuffer read(byte[] frame, int kind, int id) {
        ByteBuffer buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        check(buffer.getInt() == frame.length - 4, "length");
        check(buffer.get() == BridgeProtocol.DYNAMIC_TEXTURE, "DYNAMIC_TEXTURE frame");
        check(buffer.get() == kind, "kind " + kind);
        check(buffer.getInt() == id, "id " + id);
        return buffer;
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
