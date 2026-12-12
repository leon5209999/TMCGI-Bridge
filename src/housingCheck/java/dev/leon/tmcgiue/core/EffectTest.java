package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Effect;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Particle effects (API v2): the EFFECTS frame's layout, the modules in call order, and that a definition is sent only when needed. */
public final class EffectTest {
    public static void main(String[] args) {
        EffectStore store = EffectStore.INSTANCE;
        Effect effect = store.effect("fixture", "sparks").at(10, 64, -5);
        int texture = ModelStore.INSTANCE.texture("minecraft:block/stone");
        Effect.Emitter sparks = effect.emitter("sparks").rate(30).burst(5).sprite(texture).blend(Effect.Blend.ADDITIVE)
            .sphere(0.25f, false).velocityCone(0, 1, 0, 30, 2, 4).acceleration(0, -20, 0).colorOverLife(4, 2, 0.5f, 1, 1, 0.1f, 0, 0);

        ByteBuffer frame = read(store.frame(0, 0, 0, id -> null, name -> name.equals("minecraft:block/stone") ? 7 : -1, name -> true, 1));
        check(frame.getShort() == 1, "one effect");
        frame.getInt();
        int flags = frame.get();
        check(flags == (EffectStore.FLAG_ACTIVE | EffectStore.FLAG_DEFINITION), "active with definition");
        check(frame.getShort() == 0, "no trigger yet");
        check(frame.getDouble() == 10 && frame.getDouble() == 64 && frame.getDouble() == -5, "position");
        check(frame.getFloat() == 0 && frame.getFloat() == 0 && frame.getFloat() == 0 && frame.getFloat() == 1, "not turned");
        check(frame.getFloat() == 1 && frame.getFloat() == 1 && frame.getFloat() == 1, "not scaled");
        check(frame.get() == 1, "one emitter");
        frame.getInt();
        check(frame.get() == 1, "additive");
        check(frame.get() == EffectStore.RENDER_SPRITE, "sprites");
        check(frame.get() == 0, "local space");
        check(frame.getInt() == 7, "texture resolved");
        check(frame.get() == 1 && frame.get() == 1, "one picture");
        check(frame.getFloat() == 30 && frame.getInt() == 5, "rate and burst");
        check(frame.getFloat() == 0, "no soft edge");
        int float4s = frame.getShort();
        // sphere 1 + 1, cone 1 + 2, acceleration 1 + 1, colour over life 1 + 2
        check(float4s == 10, "float4 count " + float4s);
        float[] ops = new float[float4s * 4];
        for (int i = 0; i < ops.length; i++) {
            ops[i] = frame.getFloat();
        }
        check(ops[0] == EffectStore.OP_SPHERE && ops[1] == 0 && ops[2] == 1, "sphere first, init stage");
        check(ops[8] == EffectStore.OP_VELOCITY_CONE && ops[10] == 2, "cone second, two parameters");
        check(ops[20] == EffectStore.OP_ACCELERATION && ops[21] == 1 && ops[25] == -20, "acceleration, update stage");
        check(ops[28] == EffectStore.OP_COLOR_OVER_LIFE && ops[32] == 4, "colour over life last");
        check(frame.get() == 0, "no light");
        check(frame.getFloat() == Effect.REACH, "default reach");
        check(!frame.hasRemaining(), "nothing left");

        ByteBuffer same = read(store.frame(0, 0, 0, id -> null, name -> 7, name -> true, 1));
        same.getShort();
        same.getInt();
        check(same.get() == EffectStore.FLAG_ACTIVE, "unchanged: no definition");

        sparks.spin(90);
        effect.trigger();
        ByteBuffer changed = read(store.frame(0, 0, 0, id -> null, name -> 7, name -> true, 1));
        changed.getShort();
        changed.getInt();
        check((changed.get() & EffectStore.FLAG_DEFINITION) != 0, "changed: definition again");
        check(changed.getShort() == 1, "triggered once");

        ByteBuffer reconnected = read(store.frame(0, 0, 0, id -> null, name -> 7, name -> true, 2));
        reconnected.getShort();
        reconnected.getInt();
        check((reconnected.get() & EffectStore.FLAG_DEFINITION) != 0, "new connection: definition again");

        // Reach: a change sends the definition again, ending with the clamped reach; the same value again does not.
        effect.reach(9999);
        ByteBuffer far = read(store.frame(0, 0, 0, id -> null, name -> 7, name -> true, 2));
        far.getShort();
        far.getInt();
        check((far.get() & EffectStore.FLAG_DEFINITION) != 0, "reach changed: definition again");
        check(far.getFloat(far.limit() - 4) == Effect.MAX_REACH, "reach clamped to " + Effect.MAX_REACH);
        effect.reach(Effect.MAX_REACH);
        ByteBuffer sameReach = read(store.frame(0, 0, 0, id -> null, name -> 7, name -> true, 2));
        sameReach.getShort();
        sameReach.getInt();
        check(sameReach.get() == EffectStore.FLAG_ACTIVE, "same reach: no definition");

        // Second version: flipbook, curves, collision, ribbon, world space, light.
        Effect trail = store.effect("fixture", "trail").at(0, 70, 0).light(1, 0.5f, 0.25f, 2, 8).lightFlash(0.2f).reach(150);
        trail.emitter("flame").sprite(texture).subUv(4, 2).worldSpace(true).subUvFrame(0, 3).subUvOverLife()
            .colorCurve(new float[] {0, 0.5f, 1}, new float[] {1, 1, 1, 1, 1, 0.5f, 0, 1, 0, 0, 0, 0}).sizeCurve(new float[] {0, 1}, new float[] {0.2f, 1}, 1)
            .collide(0.5f, 0.2f, false);
        trail.emitter("streak").ribbon(-1).rate(60);
        trail.emitter("smoke").sprite(Effect.SMOKE).softEdge(1.5f).rate(20);
        ByteBuffer second = read(store.frame(0, 0, 0, id -> null, name -> 7, name -> true, 2));
        check(second.getShort() == 2, "two effects");
        boolean seen = false;
        for (int e = 0; e < 2; e++) {
            second.getInt();
            int f = second.get();
            second.getShort();
            second.getDouble();
            double y = second.getDouble();
            second.getDouble();
            second.position(second.position() + 7 * 4);
            if (y != 70) {
                check((f & EffectStore.FLAG_DEFINITION) == 0, "the old effect: no definition");
                continue;
            }
            check((f & EffectStore.FLAG_DEFINITION) != 0, "definition on the new effect");
            int emitters = second.get();
            for (int i = 0; i < emitters; i++) {
                second.getInt();
                second.get();
                int render = second.get();
                int emitterFlags = second.get();
                int emitterTexture = second.getInt();
                int columns = second.get(), rows = second.get();
                second.getFloat();
                second.getInt();
                float soft = second.getFloat();
                int n = second.getShort();
                float[] o = new float[n * 4];
                for (int k = 0; k < o.length; k++) {
                    o[k] = second.getFloat();
                }
                if (y == 70 && i == 0) {
                    check(render == EffectStore.RENDER_SPRITE && emitterFlags == EffectStore.EMITTER_WORLD_SPACE && columns == 4 && rows == 2, "flipbook sprite");
                    check(o[0] == EffectStore.OP_SUBUV_FRAME && o[1] == 0 && o[5] == 3, "first frame");
                    check(o[8] == EffectStore.OP_SUBUV_PLAY && o[9] == 1 && o[13] == EffectStore.SUBUV_OVER_LIFE, "play over life");
                    check(o[16] == EffectStore.OP_COLOR_CURVE && o[18] == 5 && o[21] == 0.5f && o[23] == 2, "colour curve: 2 + 3 float4s, padded times");
                    check(o[40] == EffectStore.OP_SIZE_CURVE && o[42] == 5 && o[44 + 16] == 2, "size curve: 5 float4s, point count");
                    check(o[64] == EffectStore.OP_COLLIDE && o[65] == 1 && o[68] == 0.5f, "collide, update stage");
                    check(o.length == 72, "length " + o.length);
                }
                if (y == 70 && i == 1) {
                    check(render == EffectStore.RENDER_RIBBON && n == 0, "ribbon");
                }
                if (y == 70 && i == 2) {
                    check(emitterTexture == EffectStore.TEXTURE_SMOKE && columns == 8 && rows == 8 && soft == 1.5f, "smoke: the renderer's flipbook, 8 x 8, soft edge");
                }
            }
            seen = true;
            check(second.get() == 1 && second.getFloat() == 1 && second.getFloat() == 0.5f && second.getFloat() == 0.25f, "light colour");
            check(second.getFloat() == 2 && second.getFloat() == 8 && second.getFloat() == 0.2f && second.getFloat() == 0 && second.get() == 0, "light");
            check(second.getFloat() == 150, "trail reach");
        }
        check(seen && !second.hasRemaining(), "both read");
        try {
            trail.emitter("flame").colorCurve(new float[] {0, 1}, new float[] {1, 1, 1});
            check(false, "a bad curve throws");
        } catch (IllegalArgumentException expected) {
        }
        trail.remove();

        effect.remove();
        ByteBuffer empty = read(store.frame(0, 0, 0, id -> null, name -> 7, name -> true, 2));
        check(empty.getShort() == 0, "removed: an empty frame once");
        check(store.frame(0, 0, 0, id -> null, name -> 7, name -> true, 2) == null, "then nothing");
        System.out.println("EffectTest passed");
    }

    /** The payload of a frame (after the length and the type). */
    private static ByteBuffer read(byte[] frame) {
        check(frame != null, "a frame");
        ByteBuffer buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        buffer.getInt();
        check(buffer.get() == BridgeProtocol.EFFECTS, "EFFECTS frame");
        return buffer;
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
