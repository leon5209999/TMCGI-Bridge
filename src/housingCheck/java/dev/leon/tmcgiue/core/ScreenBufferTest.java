package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.ScreenBuffer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Screen buffers (API v2): their part of the VIEWS frame (source, far, through walls, marks), kind changes, and that a mark set again is no change. */
public final class ScreenBufferTest {
    public static void main(String[] args) {
        ViewStore store = ViewStore.INSTANCE;
        ScreenBuffer mask = store.screenBuffer("fixture", "thermal", ScreenBuffer.Kind.MASK).size(320, 180).far(64).throughWalls(true).mark(42, 200).mark(7, 255);
        check(mask.kind() == ScreenBuffer.Kind.MASK, "kind");
        check(store.view("fixture", "thermal") != null && store.views().size() == 2, "apart from a view of the same key");
        store.view("fixture", "thermal").remove();

        ByteBuffer frame = read(store.frame(id -> null, t -> true, 1));
        check(frame.getShort() == 1, "one view");
        frame.getInt();
        check(frame.getShort() == 320 && frame.getShort() == 180, "size");
        check(frame.getFloat() == 30.0f, "rate 30 by default");
        frame.position(frame.position() + 24 + 20);
        check(frame.getShort() == 0, "no show flags");
        check(frame.get() == 0 && frame.getInt() == 0 && frame.getInt() == 0, "no filter");
        check(frame.get() == ViewStore.SOURCE_MASK, "mask source");
        check(frame.getFloat() == 64.0f, "far");
        check(frame.get() == 1, "through walls");
        check(frame.getInt() == 2, "two marks");
        check(frame.getInt() == 42 && (frame.get() & 0xFF) == 200, "first mark");
        check(frame.getInt() == 7 && (frame.get() & 0xFF) == 255, "second mark");
        check(!frame.hasRemaining(), "nothing after");

        check(store.frame(id -> null, t -> true, 1) == null, "nothing changed");
        mask.mark(42, 200);
        check(store.frame(id -> null, t -> true, 1) == null, "the same mark again is no change");
        mask.mark(42, 0);
        ByteBuffer unmarked = read(store.frame(id -> null, t -> true, 1));
        check(unmarked.getInt(unmarked.capacity() - 9) == 1, "one mark left");

        ScreenBuffer depth = store.screenBuffer("fixture", "thermal", ScreenBuffer.Kind.DEPTH);
        check(depth == mask && depth.kind() == ScreenBuffer.Kind.DEPTH, "same buffer, new kind");
        check(store.frame(id -> null, t -> true, 1) != null, "a kind change is sent");
        mask.remove();
        ByteBuffer empty = read(store.frame(id -> null, t -> true, 1));
        check(empty.getShort() == 0, "removed");
        System.out.println("ScreenBufferTest passed");
    }

    private static ByteBuffer read(byte[] frame) {
        check(frame != null, "a frame");
        ByteBuffer buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        check(buffer.getInt() == frame.length - 4, "length");
        check(buffer.get() == BridgeProtocol.VIEWS, "VIEWS frame");
        return buffer.slice().order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
