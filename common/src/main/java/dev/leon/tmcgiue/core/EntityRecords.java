package dev.leon.tmcgiue.core;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The entity frame (ENTITIES 12) as it is written: one record per part of an entity, and what makes a part keep its place in the renderer from frame to frame.
 * Version free: it takes ids, shapes and matrices, never a Minecraft class. The platform calls beginEntity for each entity, then part for each piece it draws.
 *
 * <p><b>Part keys.</b> The renderer keeps one component per (entity, part key). The key comes from what the part is (its source, see the SOURCE_* kinds) and how many
 * parts of the same source the entity drew before it in this frame. A part that appears or disappears (armour put on, an item taken in hand) only adds or removes its own
 * slot; the others keep theirs. (Before the key, the slot was the part's place in the entity's list, so every part after it moved to another slot.)
 *
 * <p><b>Distance tiers.</b> An entity past NEAR blocks is recorded again only every few frames (see due); in the other frames its records of the last time are written
 * again, moved by as much as the camera moved.
 */
public final class EntityRecords {
    /** Record layout: int32 entity, part key, shape, texture, flags, ARGB colour, overlay, then 12 floats (3 x 4 column major, translation last). */
    public static final int RECORD_BYTES = 76;
    private static final int FLAGS_OFFSET = 16;
    private static final int TRANSLATION_OFFSET = 64;
    private static final int[] COLUMN_MAJOR_4X3 = {0, 1, 2, 4, 5, 6, 8, 9, 10, 12, 13, 14};

    /** A part drawn from a shape id that stands for one thing of the entity (a model cube, an item's quads, a label quad): the source is the shape id. */
    public static final int SOURCE_SHAPE = 1;
    /** A mesh of custom geometry: the source is the mesh cache's key of its drawing. */
    public static final int SOURCE_MESH = 2;
    /** A quad of the burning flame: the source is its place in the stack, the shape changes with the animation frame. */
    public static final int SOURCE_FLAME = 3;
    /** Kinds from 16 on are for translators (not used yet). */
    public static final int SOURCE_FIRST_FREE = 16;

    public static final double NEAR = 16.0;
    public static final double MID = 48.0;

    private static final class Records extends ByteArrayOutputStream {
        Records(int size) {
            super(size);
        }

        byte[] since(int from) {
            return Arrays.copyOfRange(buf, from, count);
        }

        /** Sets flags of the records from one byte to another, but for those that have one of the flags in unless. */
        void mark(int from, int to, int flags, int unless) {
            ByteBuffer patch = ByteBuffer.wrap(buf, 0, count).order(ByteOrder.LITTLE_ENDIAN);
            for (int at = from + FLAGS_OFFSET; at < to; at += RECORD_BYTES) {
                int now = patch.getInt(at);
                if ((now & unless) == 0) {
                    patch.putInt(at, now | flags);
                }
            }
        }
    }

    /** The records (bytes from, to) that a model of the current entity made, drawn at this pose. */
    private record Drawn(Object model, float[] pose, int from, int to) {
    }

    private static final class Recorded {
        byte[] bytes;
        int count;
        double cameraX;
        double cameraY;
        double cameraZ;
        boolean custom;
        long seen;
    }

    private final ByteBuffer scratch = ByteBuffer.allocate(RECORD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
    private final Map<Long, Integer> occurrences = new HashMap<>();
    private final Map<Integer, Recorded> recorded = new HashMap<>();
    private Records records;
    private int count;
    private int entity;
    private long frame;
    private byte[] again = new byte[RECORD_BYTES * 64];
    /** The models of the current entity so far, for a second drawing of one of them (markModel). */
    private final List<Drawn> drawn = new ArrayList<>();
    private Object model;
    private float[] modelPose;
    private int modelBytes;
    private int entityBytes;
    private int entityCount;

    private double viewX;
    private double viewY;
    private double viewZ;
    private double viewCos = -1.0;

    private long statsRecorded;
    private long statsAgain;

    /** Starts a frame. The view (unit forward vector, cosine of half its diagonal angle plus a margin; -1 for no view test) picks the tier of far entities. */
    public void beginFrame(double viewX, double viewY, double viewZ, double viewCos) {
        records = new Records(64 * 1024);
        count = 0;
        frame++;
        this.viewX = viewX;
        this.viewY = viewY;
        this.viewZ = viewZ;
        this.viewCos = viewCos;
    }

    /** True between beginFrame and finish. */
    public boolean recording() {
        return records != null;
    }

    /** The parts that follow belong to this entity (an entity id, or any other int that stays the same for the thing from frame to frame). */
    public void beginEntity(int id) {
        entity = id;
        occurrences.clear();
        drawn.clear();
        model = null;
        entityBytes = records == null ? 0 : records.size();
        entityCount = count;
    }

    /** The parts until endModel are this model's (compared by identity), drawn at this pose (any numbers that are the same when it is drawn there again). */
    public void beginModel(Object model, float[] pose) {
        this.model = model;
        modelPose = pose;
        modelBytes = records == null ? 0 : records.size();
    }

    public void endModel() {
        if (records != null && model != null && records.size() > modelBytes) {
            drawn.add(new Drawn(model, modelPose, modelBytes, records.size()));
        }
        model = null;
    }

    /**
     * The enchantment glint, where Minecraft draws it as the same model a second time: a flag of the parts that the current entity already has of this model at this pose
     * (a shield's patterns included). As parts of its own the renderer would show an opaque shell of the glint's picture. unless: parts with one of these flags stay as
     * they are. Nothing happens when the model is not there (a translator hid it).
     */
    public void markModel(Object model, float[] pose, int flags, int unless) {
        if (records == null) {
            return;
        }
        for (Drawn one : drawn) {
            if (one.model == model && Arrays.equals(one.pose, pose)) {
                records.mark(one.from, one.to, flags, unless);
            }
        }
    }

    /** The current entity's id. */
    public int entity() {
        return entity;
    }

    /**
     * One part of the current entity. matrix is a 4 x 4 column major matrix (JOML's get(float[])) relative to the camera; only its first three rows are sent.
     */
    public void part(int kind, long source, int shape, int texture, int flags, int color, int overlay, float[] matrix) {
        if (records == null) {
            return;
        }
        long what = ((long) kind << 56) ^ source;
        int occurrence = occurrences.merge(what, 1, Integer::sum) - 1;
        scratch.clear();
        scratch.putInt(entity).putInt(partKey(what, occurrence)).putInt(shape).putInt(texture).putInt(flags).putInt(color).putInt(overlay);
        for (int index : COLUMN_MAJOR_4X3) {
            scratch.putFloat(matrix[index]);
        }
        records.write(scratch.array(), 0, RECORD_BYTES);
        count++;
    }

    /** A 32 bit key from a source and its occurrence (a 64 bit mix, folded). Two parts of one entity get the same key only by a 1 in 2^32 chance. */
    static int partKey(long what, int occurrence) {
        long z = what * 0x9E3779B97F4A7C15L + occurrence * 0xC2B2AE3D27D4EB4FL;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (int) (z ^ (z >>> 32));
    }

    /**
     * True when the entity is not due (see the class): its records of the last time are written again, moved by the camera's move since, and the caller skips it.
     * (dx, dy, dz) is the entity relative to the camera.
     */
    public boolean sendAgain(int id, double dx, double dy, double dz, double cameraX, double cameraY, double cameraZ) {
        Recorded last = recorded.get(id);
        double distanceSquared = dx * dx + dy * dy + dz * dz;
        if (records == null || last == null || last.custom || distanceSquared <= NEAR * NEAR) {
            return false;
        }
        double distance = Math.sqrt(distanceSquared);
        boolean inView = dx * viewX + dy * viewY + dz * viewZ >= distance * viewCos;
        int interval = !inView ? 30 : distance > MID ? 8 : 3;
        if (Math.floorMod(frame + id, interval) == 0) {
            return false;
        }
        int size = last.bytes.length;
        if (again.length < size) {
            again = new byte[Math.max(size, again.length * 2)];
        }
        System.arraycopy(last.bytes, 0, again, 0, size);
        ByteBuffer patch = ByteBuffer.wrap(again, 0, size).order(ByteOrder.LITTLE_ENDIAN);
        float mx = (float) (last.cameraX - cameraX);
        float my = (float) (last.cameraY - cameraY);
        float mz = (float) (last.cameraZ - cameraZ);
        for (int at = TRANSLATION_OFFSET; at + 12 <= size; at += RECORD_BYTES) {
            patch.putFloat(at, patch.getFloat(at) + mx);
            patch.putFloat(at + 4, patch.getFloat(at + 4) + my);
            patch.putFloat(at + 8, patch.getFloat(at + 8) + mz);
        }
        records.write(again, 0, size);
        count += last.count;
        last.seen = frame;
        statsAgain++;
        return true;
    }

    /**
     * The current entity (since beginEntity) is recorded; its records are kept for the frames in which it is not due. custom: it drew custom geometry, which is
     * recorded in every frame (the mesh cache gives up the shapes of sources that are not drawn).
     */
    public void endEntity(double cameraX, double cameraY, double cameraZ, boolean custom) {
        if (records == null) {
            return;
        }
        Recorded entry = recorded.computeIfAbsent(entity, key -> new Recorded());
        entry.bytes = records.since(entityBytes);
        entry.count = count - entityCount;
        entry.cameraX = cameraX;
        entry.cameraY = cameraY;
        entry.cameraZ = cameraZ;
        entry.custom = custom;
        entry.seen = frame;
        statsRecorded++;
    }

    /** Records written for the current entity so far. */
    public int entityParts() {
        return count - entityCount;
    }

    /** Ends the frame: the whole message (length, type, camera, count, records). Entities not seen in this frame are forgotten. */
    public byte[] finish(int messageType, double cameraX, double cameraY, double cameraZ) {
        recorded.values().removeIf(entry -> entry.seen != frame);
        byte[] body = records.toByteArray();
        ByteBuffer message = ByteBuffer.allocate(5 + 24 + 4 + body.length).order(ByteOrder.LITTLE_ENDIAN);
        message.putInt(1 + 24 + 4 + body.length).put((byte) messageType);
        message.putDouble(cameraX).putDouble(cameraY).putDouble(cameraZ);
        message.putInt(count);
        message.put(body);
        records = null;
        return message.array();
    }

    /** Entities recorded, and sent again from the last time, since the last call; the counters start again. */
    public long[] takeStats() {
        long[] stats = {statsRecorded, statsAgain};
        statsRecorded = statsAgain = 0;
        return stats;
    }
}
