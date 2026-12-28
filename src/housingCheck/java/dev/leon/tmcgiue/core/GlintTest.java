package dev.leon.tmcgiue.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.function.Consumer;

/** EntityRecords.markModel: a glint that Minecraft draws as the same model again is a flag of the parts it lies on, and of no others. */
public final class GlintTest {
    private static final int ARMOR = 0x800;
    private static final int ENTITY = 0xC00;
    private static final int UNLESS = 0xC00 | 0x1000 | ModelStore.FLAG_GLASS;
    private static final Object A = new Object();
    private static final Object B = new Object();
    private static final float[] HERE = new float[16];
    private static final float[] THERE = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    public static void main(String[] args) {
        frame("a second layer after the glint", out -> {
            model(out, A, HERE, 0);
            glint(out, A, HERE, ARMOR);
            model(out, A, HERE, 1);
        }, ARMOR, 1);
        frame("layers before the glint, a body under them", out -> {
            model(out, B, HERE, 0);
            model(out, A, HERE, 0, 1);
            model(out, A, HERE, 1);
            glint(out, A, HERE, ARMOR);
        }, 0, ARMOR, ARMOR | 1, ARMOR | 1);
        frame("two of the same model, the second enchanted", out -> {
            model(out, A, HERE, 0);
            model(out, A, THERE, 0);
            glint(out, A, THERE.clone(), ENTITY);
        }, 0, ENTITY);
        frame("the model is not there", out -> {
            model(out, A, HERE, 0);
            glint(out, B, HERE, ENTITY);
        }, 0);
        frame("a part that is no model, a guide, a glass and a glint part stay", out -> {
            out.part(1, 9, 9, 1, 0, -1, 0, new float[16]);
            model(out, A, HERE, 0x1001, ModelStore.FLAG_GLASS, 0x400, 0x200);
            glint(out, A, HERE, ENTITY);
        }, 0, 0x1001, ModelStore.FLAG_GLASS, 0x400, ENTITY | 0x200);
        frame("another entity with the same model", out -> {
            model(out, A, HERE, 0);
            out.endEntity(0, 0, 0, false);
            out.beginEntity(8);
            glint(out, A, HERE, ENTITY);
            model(out, A, HERE, 0);
        }, 0, 0);
        againTest();
        System.out.println("GlintTest passed");
    }

    /** A far entity is written again from its last records: with the glint. */
    private static void againTest() {
        EntityRecords out = new EntityRecords();
        out.beginFrame(0, 0, 0, -1);
        out.beginEntity(8);
        model(out, A, HERE, 0);
        glint(out, A, HERE, ARMOR);
        out.endEntity(0, 0, 0, false);
        out.finish(12, 0, 0, 0);
        // Id 8 is not due in frame 2 (one frame in three at this distance).
        out.beginFrame(0, 0, 0, -1);
        check(out.sendAgain(8, 30, 0, 0, 0, 0, 0), "a far entity that is not due is sent again");
        check(Arrays.equals(flags(out.finish(12, 0, 0, 0)), new int[]{ARMOR}), "sent again with the glint");
    }

    private static void model(EntityRecords out, Object model, float[] pose, int... flags) {
        out.beginModel(model, pose);
        for (int flag : flags) {
            out.part(1, flag, 1, 1, flag, -1, 0, new float[16]);
        }
        out.endModel();
    }

    private static void glint(EntityRecords out, Object model, float[] pose, int flag) {
        out.markModel(model, pose, flag, UNLESS);
    }

    private static void frame(String name, Consumer<EntityRecords> draw, int... want) {
        EntityRecords out = new EntityRecords();
        out.beginFrame(0, 0, 0, -1);
        out.beginEntity(7);
        draw.accept(out);
        out.endEntity(0, 0, 0, false);
        int[] got = flags(out.finish(12, 0, 0, 0));
        check(Arrays.equals(got, want), name + ": " + Arrays.toString(got));
    }

    private static int[] flags(byte[] frame) {
        ByteBuffer in = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        int[] flags = new int[in.getInt(29)];
        for (int i = 0; i < flags.length; i++) {
            flags[i] = in.getInt(33 + i * EntityRecords.RECORD_BYTES + 16);
        }
        return flags;
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
