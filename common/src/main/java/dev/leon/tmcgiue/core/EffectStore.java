package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.AttachmentRulesV2;
import dev.leon.tmcgiue.api.Effect;
import dev.leon.tmcgiue.api.EffectV2;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.ModelV2;
import dev.leon.tmcgiue.api.RigInstance;
import dev.leon.tmcgiue.api.RigInstanceV2;
import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.TransformV2;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * The translators' particle effects (API v2, version free). Translators change them from any thread; once per frame the platform calls frame, which places the
 * effects that follow something and writes the EFFECTS frame (BridgeProtocol), at most Effect.MAX_PER_TRANSLATOR per translator, the nearest first.
 *
 * <p>An emitter's init and update modules are kept as the renderer's interpreter reads them (NMS_TMCGIEffectOps, TMCGIEffectOps.hlsl in the renderer's plugin):
 * float4s, per module a header (opcode, stage, parameter count, 0) and its parameters, in call order; here in Minecraft's units and axes, the renderer converts.
 */
public final class EffectStore {
    public static final EffectStore INSTANCE = new EffectStore();

    /** Opcodes: the interpreter's, only added, never renumbered. Init (stage 0) below 20, update (stage 1) from 20. */
    public static final int OP_SPHERE = 1, OP_BOX = 2, OP_LIFETIME = 3, OP_VELOCITY_CONE = 4, OP_VELOCITY_OUTWARD = 5, OP_SIZE = 6, OP_COLOR = 7,
        OP_ROTATION = 8, OP_SUBUV_FRAME = 9, OP_ACCELERATION = 20, OP_DRAG = 21, OP_COLOR_OVER_LIFE = 22, OP_SIZE_OVER_LIFE = 23, OP_SPIN = 24, OP_VORTEX = 25,
        OP_ATTRACTOR = 26, OP_SUBUV_PLAY = 27, OP_COLOR_CURVE = 28, OP_SIZE_CURVE = 29, OP_COLLIDE = 30;
    /** SUBUV_PLAY modes. */
    public static final int SUBUV_LOOP = 0, SUBUV_ONCE = 1, SUBUV_OVER_LIFE = 2;
    /** At most this many points in a curve. */
    public static final int MAX_CURVE_POINTS = 8;
    /** Emitter render types and flags in the definition. */
    public static final int RENDER_SPRITE = 0, RENDER_RIBBON = 1, EMITTER_WORLD_SPACE = 1;
    /** The interpreter reads at most this many float4s per emitter. */
    public static final int MAX_FLOAT4S = 128;
    /** Record flags. */
    public static final int FLAG_ACTIVE = 1, FLAG_DEFINITION = 2;
    /** The emitter's texture in the definition: the renderer's smoke flipbook (Effect.SMOKE); -1 is the soft dot, others the renderer's entity textures. */
    public static final int TEXTURE_SMOKE = -2;

    private final Map<String, EffectImpl> effects = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final AtomicInteger nextEmitterId = new AtomicInteger(1);
    private final Map<String, Integer> shown = new ConcurrentHashMap<>();
    private int sentCount;
    private int sentEpoch = -1;
    private long frames;

    private EffectStore() {
    }

    public Effect effect(String translator, String key) {
        return impl(translator, key);
    }

    /** The same effect's V2 handle. */
    public EffectV2 effectV2(String translator, String key) {
        return impl(translator, key).v2;
    }

    private EffectImpl impl(String translator, String key) {
        return effects.computeIfAbsent(translator + "\u0000" + key, k -> new EffectImpl(translator, key, nextId.getAndIncrement()));
    }

    /** How many of a translator's effects were sent in the last frame. */
    public int shown(String translator) {
        return shown.getOrDefault(translator, 0);
    }

    /**
     * The EFFECTS frame for this frame, or null when nothing has to be sent (no effects now, none last time, same connection). entityPose: an entity's
     * interpolated position and body yaw (degrees; for what is attached by the V2 rules) by its id, or null when it is not loaded. texture: the renderer's texture id of a texture name (ModelStore's names), -1 when there is none
     * (yet). Render thread.
     */
    public byte[] frame(double cameraX, double cameraY, double cameraZ, IntFunction<double[]> entityPose, ToIntFunction<String> texture,
                        Predicate<String> active, int epoch) {
        frames++;
        boolean newConnection = epoch != sentEpoch;
        List<EffectImpl> placed = new ArrayList<>();
        for (EffectImpl effect : effects.values()) {
            if (!active.test(effect.translator) || (effect.world = effect.spatial.world(entityPose, false)) == null) {
                continue;
            }
            double dx = effect.world.mcX() - cameraX, dy = effect.world.mcY() - cameraY, dz = effect.world.mcZ() - cameraZ;
            effect.distance = dx * dx + dy * dy + dz * dz;
            placed.add(effect);
        }
        placed.sort(Comparator.comparingDouble(e -> e.distance));
        Map<String, Integer> counts = new HashMap<>();
        List<EffectImpl> sent = new ArrayList<>();
        for (EffectImpl effect : placed) {
            if (counts.merge(effect.translator, 1, Integer::sum) <= Effect.MAX_PER_TRANSLATOR) {
                sent.add(effect);
            }
        }
        shown.clear();
        counts.forEach((translator, count) -> shown.put(translator, Math.min(count, Effect.MAX_PER_TRANSLATOR)));
        if (sent.isEmpty() && sentCount == 0 && !newConnection) {
            return null;
        }
        List<byte[]> definitions = new ArrayList<>(sent.size());
        int size = 2;
        for (EffectImpl effect : sent) {
            // An effect that was left out (or not sent on this connection) gets its definition again: the renderer dropped it.
            byte[] definition = effect.definition(texture, newConnection || !effect.sentLastFrame, frames);
            definitions.add(definition);
            size += 4 + 1 + 2 + 24 + 7 * 4 + (definition == null ? 0 : definition.length);
        }
        for (EffectImpl effect : effects.values()) {
            effect.sentLastFrame = false;
        }
        for (EffectImpl effect : sent) {
            effect.sentLastFrame = true;
        }
        sentCount = sent.size();
        sentEpoch = epoch;
        ByteBuffer buffer = BridgeProtocol.frame(BridgeProtocol.EFFECTS, size);
        buffer.putShort((short) sent.size());
        for (int i = 0; i < sent.size(); i++) {
            EffectImpl effect = sent.get(i);
            byte[] definition = definitions.get(i);
            buffer.putInt(effect.id).put((byte) ((effect.active ? FLAG_ACTIVE : 0) | (definition != null ? FLAG_DEFINITION : 0)))
                .putShort((short) effect.triggers.get());
            Xf at = effect.world;
            buffer.putDouble(at.mcX()).putDouble(at.mcY()).putDouble(at.mcZ());
            buffer.putFloat((float) at.qx()).putFloat((float) at.qy()).putFloat((float) at.qz()).putFloat((float) at.qw());
            buffer.putFloat((float) at.sx()).putFloat((float) at.sy()).putFloat((float) at.sz());
            if (definition != null) {
                buffer.put(definition);
            }
        }
        return buffer.array();
    }

    /** An effect's light; replaced whole on a change. */
    private record LightSetting(float r, float g, float b, float brightness, float radius, float flash, float flicker, boolean shadows) {
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(value, max)) : min;
    }

    private final class EffectImpl implements Effect {
        final String translator;
        final String key;
        final int id;
        /** Its transform and attachment. */
        final Spatial spatial;
        final V2 v2 = new V2();
        volatile boolean active = true;
        volatile LightSetting light;
        /** The culling box, blocks each way (Effect.reach). */
        volatile float reach = Effect.REACH;
        /** Kept when the light is removed, for a light set again. */
        float flash;
        float flicker;
        boolean shadows;
        final AtomicInteger triggers = new AtomicInteger();
        /** Goes up with every change of an emitter (or of the list of them). */
        final AtomicInteger version = new AtomicInteger(1);
        private final Map<String, EmitterImpl> emitters = new LinkedHashMap<>();
        // Render thread (frame).
        Xf world;
        double distance;
        boolean sentLastFrame;
        int sentVersion;
        /** Some emitter's texture had no renderer id yet: its definition is built again now and then until it has. */
        boolean texturesPending;
        long texturesTried;

        EffectImpl(String translator, String key, int id) {
            this.translator = translator;
            this.key = key;
            this.id = id;
            this.spatial = new Spatial("effect of translator " + translator + ": " + key, RotatorV2.ZERO, Spatial.placeOnly(false));
        }

        /**
         * The definition (its emitters and light) when it has to be sent: it changed, force, or a texture may have arrived; else null. uint8 emitter count, per
         * emitter int32 id, uint8 blend, uint8 render type, uint8 flags, int32 texture, uint8 flipbook columns, uint8 rows, float32 rate, int32 burst, float32
         * soft edge (blocks), uint16 float4
         * count, the float4s; then uint8 1 when there is a light: float32 r, g, b, brightness, radius, flash seconds, flicker, uint8 shadows; else uint8 0;
         * then float32 the reach (blocks each way of the culling box).
         */
        byte[] definition(ToIntFunction<String> texture, boolean force, long frame) {
            int current = version.get();
            boolean retry = texturesPending && frame - texturesTried >= 30;
            if (!force && current == sentVersion && !retry) {
                return null;
            }
            List<EmitterImpl> list;
            synchronized (this) {
                list = new ArrayList<>(emitters.values());
            }
            int size = 1;
            List<float[]> ops = new ArrayList<>(list.size());
            for (EmitterImpl emitter : list) {
                float[] floats = emitter.snapshot();
                ops.add(floats);
                size += 4 + 1 + 1 + 1 + 4 + 1 + 1 + 4 + 4 + 4 + 2 + floats.length * 4;
            }
            LightSetting light = this.light;
            size += 1 + (light == null ? 0 : 7 * 4 + 1) + 4;
            ByteBuffer buffer = ByteBuffer.allocate(size).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            buffer.put((byte) list.size());
            boolean pending = false;
            for (int i = 0; i < list.size(); i++) {
                EmitterImpl emitter = list.get(i);
                int textureId = -1;
                if (emitter.texture == Effect.SMOKE) {
                    textureId = TEXTURE_SMOKE;
                } else if (emitter.texture >= 0) {
                    String name = ModelStore.INSTANCE.textureName(emitter.texture);
                    textureId = name == null ? -1 : texture.applyAsInt(name);
                    pending |= textureId < 0 && name != null;
                }
                float[] floats = ops.get(i);
                buffer.putInt(emitter.id).put((byte) emitter.blend.ordinal()).put((byte) emitter.render)
                    .put((byte) (emitter.worldSpace ? EMITTER_WORLD_SPACE : 0)).putInt(textureId).put((byte) emitter.subUvColumns).put((byte) emitter.subUvRows)
                    .putFloat(emitter.rate).putInt(emitter.burst).putFloat(emitter.softEdge).putShort((short) (floats.length / 4));
                for (float value : floats) {
                    buffer.putFloat(value);
                }
            }
            if (light == null) {
                buffer.put((byte) 0);
            } else {
                buffer.put((byte) 1).putFloat(light.r).putFloat(light.g).putFloat(light.b).putFloat(light.brightness).putFloat(light.radius).putFloat(light.flash)
                    .putFloat(light.flicker).put((byte) (light.shadows ? 1 : 0));
            }
            buffer.putFloat(reach);
            texturesPending = pending;
            texturesTried = frame;
            sentVersion = current;
            return buffer.array();
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public Effect at(double x, double y, double z) {
            spatial.at(x, y, z);
            return this;
        }

        @Override
        public Effect attachToEntity(int entityId, double dx, double dy, double dz) {
            spatial.bind(Spatial.Binding.entity(entityId, dx, dy, dz));
            return this;
        }

        @Override
        public Effect attachToModel(Model model, double dx, double dy, double dz) {
            spatial.bind(model == null ? Spatial.Binding.FREE : Spatial.Binding.model(ModelStore.housing(translator, model), dx, dy, dz));
            return this;
        }

        @Override
        public Effect attachToRig(RigInstance instance, String socketOrBone, double dx, double dy, double dz) {
            spatial.bind(instance == null ? Spatial.Binding.FREE : Spatial.Binding.rig(RigStore.attach(translator, instance, socketOrBone, dx, dy, dz), null));
            return this;
        }

        @Override
        public Emitter emitter(String name) {
            return emitterImpl(name);
        }

        synchronized EmitterImpl emitterImpl(String name) {
            if (name == null) {
                throw new IllegalArgumentException("An emitter needs a name");
            }
            EmitterImpl emitter = emitters.get(name);
            if (emitter == null) {
                if (emitters.size() >= Effect.MAX_EMITTERS) {
                    throw new IllegalStateException("TMCGI: an effect has at most " + Effect.MAX_EMITTERS + " emitters (" + key + ")");
                }
                emitter = new EmitterImpl(this, name, nextEmitterId.getAndIncrement());
                emitters.put(name, emitter);
                version.incrementAndGet();
            }
            return emitter;
        }

        @Override
        public synchronized Effect removeEmitter(String name) {
            if (emitters.remove(name) != null) {
                version.incrementAndGet();
            }
            return this;
        }

        @Override
        public Effect active(boolean active) {
            this.active = active;
            return this;
        }

        @Override
        public Effect trigger() {
            triggers.incrementAndGet();
            return this;
        }

        @Override
        public synchronized Effect reach(float blocks) {
            float next = clamp(Float.isNaN(blocks) ? Effect.REACH : blocks, 1, Effect.MAX_REACH);
            if (next != reach) {
                reach = next;
                version.incrementAndGet();
            }
            return this;
        }

        @Override
        public void remove() {
            effects.remove(translator + "\u0000" + key, this);
        }

        private synchronized Effect setLight(LightSetting next) {
            if (!java.util.Objects.equals(next, light)) {
                light = next;
                version.incrementAndGet();
            }
            return this;
        }

        @Override
        public synchronized Effect light(float r, float g, float b, float brightness, float radius) {
            return setLight(new LightSetting(clamp(r, 0, 1), clamp(g, 0, 1), clamp(b, 0, 1), clamp(brightness, 0, 100), clamp(radius, 0, 64), flash, flicker,
                shadows));
        }

        @Override
        public synchronized Effect lightFlash(float seconds) {
            flash = clamp(seconds, 0, 60);
            LightSetting l = light;
            return l == null ? this : setLight(new LightSetting(l.r, l.g, l.b, l.brightness, l.radius, flash, flicker, shadows));
        }

        @Override
        public synchronized Effect lightFlicker(float amount) {
            flicker = clamp(amount, 0, 1);
            LightSetting l = light;
            return l == null ? this : setLight(new LightSetting(l.r, l.g, l.b, l.brightness, l.radius, flash, flicker, shadows));
        }

        @Override
        public synchronized Effect lightShadows(boolean shadows) {
            this.shadows = shadows;
            LightSetting l = light;
            return l == null ? this : setLight(new LightSetting(l.r, l.g, l.b, l.brightness, l.radius, flash, flicker, shadows));
        }

        @Override
        public Effect removeLight() {
            return setLight(null);
        }

        /** The same effect in Unreal's axes and centimetres. */
        final class V2 implements EffectV2 {
            @Override
            public String key() {
                return key;
            }

            @Override
            public EffectV2 transform(TransformV2 transform) {
                spatial.transform(transform, false);
                return this;
            }

            @Override
            public EffectV2 at(double x, double y, double z) {
                spatial.location(x, y, z, false);
                return this;
            }

            @Override
            public EffectV2 rotation(RotatorV2 rotation) {
                spatial.rotation(rotation, false);
                return this;
            }

            @Override
            public EffectV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToEntity(entityId, rules, relative, false);
                return this;
            }

            @Override
            public EffectV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToModel(ModelStore.housing(translator, model), rules, relative, false);
                return this;
            }

            @Override
            public EffectV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToRig(RigStore.attach(translator, instance, socketOrBone), rules, relative, false);
                return this;
            }

            @Override
            public EffectV2 detach() {
                spatial.detach();
                return this;
            }

            @Override
            public EmitterV2 emitter(String name) {
                return emitterImpl(name).v2;
            }

            @Override
            public EffectV2 removeEmitter(String name) {
                EffectImpl.this.removeEmitter(name);
                return this;
            }

            @Override
            public EffectV2 active(boolean active) {
                EffectImpl.this.active(active);
                return this;
            }

            @Override
            public EffectV2 trigger() {
                EffectImpl.this.trigger();
                return this;
            }

            @Override
            public EffectV2 reach(float centimetres) {
                EffectImpl.this.reach(centimetres / 100.0f);
                return this;
            }

            @Override
            public EffectV2 light(float r, float g, float b, float brightness, float radius) {
                EffectImpl.this.light(r, g, b, brightness, radius / 100.0f);
                return this;
            }

            @Override
            public EffectV2 lightFlash(float seconds) {
                EffectImpl.this.lightFlash(seconds);
                return this;
            }

            @Override
            public EffectV2 lightFlicker(float amount) {
                EffectImpl.this.lightFlicker(amount);
                return this;
            }

            @Override
            public EffectV2 lightShadows(boolean shadows) {
                EffectImpl.this.lightShadows(shadows);
                return this;
            }

            @Override
            public EffectV2 removeLight() {
                EffectImpl.this.removeLight();
                return this;
            }

            @Override
            public void remove() {
                EffectImpl.this.remove();
            }
        }
    }

    /** One emitter; its modules as float4s (see the class comment). */
    private static final class EmitterImpl implements Effect.Emitter {
        final EffectImpl effect;
        final String name;
        final int id;
        volatile float rate;
        volatile int burst;
        volatile int texture = -1;
        volatile Effect.Blend blend = Effect.Blend.TRANSLUCENT;
        volatile int render = RENDER_SPRITE;
        volatile boolean worldSpace;
        volatile int subUvColumns = 1;
        volatile int subUvRows = 1;
        volatile float softEdge;
        private float[] ops = new float[64];
        private int length;
        private int modules;
        private boolean full;
        final V2 v2 = new V2();

        EmitterImpl(EffectImpl effect, String name, int id) {
            this.effect = effect;
            this.name = name;
            this.id = id;
        }

        synchronized float[] snapshot() {
            return java.util.Arrays.copyOf(ops, length);
        }

        private void changed() {
            effect.version.incrementAndGet();
        }

        /** Adds a module: header and parameters (each four floats). Past the limits it is left out, once logged. */
        private synchronized Effect.Emitter add(int opcode, float... parameters) {
            int count = parameters.length / 4;
            if (modules >= MAX_MODULES || length / 4 + 1 + count > MAX_FLOAT4S) {
                if (!full) {
                    full = true;
                    Log.LOGGER.warn("[TMCGI API] event=effect_modules_full translator=" + effect.translator + " effect=" + effect.key + " emitter=" + name
                        + " (at most " + MAX_MODULES + " modules and " + MAX_FLOAT4S + " float4s: the rest are left out)");
                }
                return this;
            }
            if (length + 4 + parameters.length > ops.length) {
                ops = java.util.Arrays.copyOf(ops, Math.max(ops.length * 2, length + 4 + parameters.length));
            }
            ops[length++] = opcode;
            ops[length++] = opcode >= 20 ? 1 : 0;
            ops[length++] = count;
            ops[length++] = 0;
            for (float parameter : parameters) {
                ops[length++] = Float.isFinite(parameter) ? parameter : 0.0f;
            }
            modules++;
            changed();
            return this;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public Effect.Emitter rate(float perSecond) {
            float next = Float.isFinite(perSecond) ? Math.max(0.0f, Math.min(perSecond, 100000.0f)) : 0.0f;
            if (next != rate) {
                rate = next;
                changed();
            }
            return this;
        }

        @Override
        public Effect.Emitter burst(int count) {
            int next = Math.max(0, Math.min(count, 100000));
            if (next != burst) {
                burst = next;
                changed();
            }
            return this;
        }

        @Override
        public Effect.Emitter lifetime(float min, float max) {
            return add(OP_LIFETIME, Math.max(0.01f, min), Math.max(0.01f, max), 0, 0);
        }

        @Override
        public Effect.Emitter sphere(float radius, boolean surfaceOnly) {
            return add(OP_SPHERE, Math.max(0.0f, radius), surfaceOnly ? 1 : 0, 0, 0);
        }

        @Override
        public Effect.Emitter box(float halfX, float halfY, float halfZ) {
            return add(OP_BOX, Math.abs(halfX), Math.abs(halfY), Math.abs(halfZ), 0);
        }

        @Override
        public Effect.Emitter velocityCone(float axisX, float axisY, float axisZ, float halfAngleDegrees, float minSpeed, float maxSpeed) {
            return add(OP_VELOCITY_CONE, axisX, axisY, axisZ, Math.max(0.0f, Math.min(halfAngleDegrees, 180.0f)), minSpeed, maxSpeed, 0, 0);
        }

        @Override
        public Effect.Emitter velocityOutward(float minSpeed, float maxSpeed) {
            return add(OP_VELOCITY_OUTWARD, minSpeed, maxSpeed, 0, 0);
        }

        @Override
        public Effect.Emitter size(float min, float max, float aspect) {
            return add(OP_SIZE, Math.max(0.0f, min), Math.max(0.0f, max), aspect > 0.0f ? aspect : 1.0f, 0);
        }

        @Override
        public Effect.Emitter color(float r, float g, float b, float a) {
            return add(OP_COLOR, r, g, b, a);
        }

        @Override
        public Effect.Emitter color(float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2) {
            return add(OP_COLOR, r1, g1, b1, a1, r2, g2, b2, a2);
        }

        @Override
        public Effect.Emitter rotation(float minDegrees, float maxDegrees) {
            return add(OP_ROTATION, minDegrees, maxDegrees, 0, 0);
        }

        @Override
        public Effect.Emitter subUvFrame(int min, int max) {
            return add(OP_SUBUV_FRAME, Math.max(0, Math.min(min, 255)), Math.max(0, Math.min(max, 255)), 0, 0);
        }

        @Override
        public Effect.Emitter acceleration(float x, float y, float z) {
            return add(OP_ACCELERATION, x, y, z, 0);
        }

        @Override
        public Effect.Emitter drag(float perSecond) {
            return add(OP_DRAG, Math.max(0.0f, perSecond), 0, 0, 0);
        }

        @Override
        public Effect.Emitter colorOverLife(float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2) {
            return add(OP_COLOR_OVER_LIFE, r1, g1, b1, a1, r2, g2, b2, a2);
        }

        @Override
        public Effect.Emitter sizeOverLife(float atBirth, float atDeath, float aspect) {
            return add(OP_SIZE_OVER_LIFE, Math.max(0.0f, atBirth), Math.max(0.0f, atDeath), aspect > 0.0f ? aspect : 1.0f, 0);
        }

        @Override
        public Effect.Emitter spin(float degreesPerSecond) {
            return add(OP_SPIN, degreesPerSecond, 0, 0, 0);
        }

        @Override
        public Effect.Emitter vortex(float axisX, float axisY, float axisZ, float strength) {
            return add(OP_VORTEX, axisX, axisY, axisZ, strength);
        }

        @Override
        public Effect.Emitter attractor(float x, float y, float z, float strength, float radius) {
            return add(OP_ATTRACTOR, x, y, z, strength, Math.max(0.0f, radius), 0, 0, 0);
        }

        /** The times of a curve as two float4s (unused points far after the end), or an exception. */
        private static float[] curveTimes(float[] times, int valuesPerPoint, float[] values) {
            if (times == null || values == null || times.length == 0 || times.length > MAX_CURVE_POINTS) {
                throw new IllegalArgumentException("A curve has 1 to " + MAX_CURVE_POINTS + " points");
            }
            if (values.length != times.length * valuesPerPoint) {
                throw new IllegalArgumentException("A curve needs " + valuesPerPoint + " value(s) per time");
            }
            float[] out = new float[8];
            float last = 0.0f;
            for (int i = 0; i < 8; i++) {
                if (i < times.length) {
                    last = Math.max(last, clamp(times[i], 0, 1));
                    out[i] = last;
                } else {
                    out[i] = 2.0f;
                }
            }
            return out;
        }

        @Override
        public Effect.Emitter colorCurve(float[] times, float[] rgba) {
            float[] t = curveTimes(times, 4, rgba);
            float[] parameters = new float[8 + rgba.length];
            System.arraycopy(t, 0, parameters, 0, 8);
            System.arraycopy(rgba, 0, parameters, 8, rgba.length);
            return add(OP_COLOR_CURVE, parameters);
        }

        @Override
        public Effect.Emitter sizeCurve(float[] times, float[] sizes, float aspect) {
            float[] t = curveTimes(times, 1, sizes);
            float[] parameters = new float[20];
            System.arraycopy(t, 0, parameters, 0, 8);
            for (int i = 0; i < sizes.length; i++) {
                parameters[8 + i] = Math.max(0.0f, sizes[i]);
            }
            parameters[16] = times.length;
            parameters[17] = aspect > 0.0f ? aspect : 1.0f;
            return add(OP_SIZE_CURVE, parameters);
        }

        @Override
        public Effect.Emitter subUvPlay(float framesPerSecond, boolean loop) {
            // P0.z: the frame count, filled in by the renderer from the grid.
            return add(OP_SUBUV_PLAY, clamp(framesPerSecond, 0, 240), loop ? SUBUV_LOOP : SUBUV_ONCE, 0, 0);
        }

        @Override
        public Effect.Emitter subUvOverLife() {
            return add(OP_SUBUV_PLAY, 0, SUBUV_OVER_LIFE, 0, 0);
        }

        @Override
        public Effect.Emitter collide(float bounce, float friction, boolean killOnHit) {
            return add(OP_COLLIDE, clamp(bounce, 0, 1), clamp(friction, 0, 1), killOnHit ? 1 : 0, 0);
        }

        @Override
        public Effect.Emitter sprite(int texture) {
            if (texture != this.texture || render != RENDER_SPRITE) {
                this.texture = texture;
                render = RENDER_SPRITE;
                changed();
            }
            return texture == Effect.SMOKE ? subUv(8, 8) : this;
        }

        @Override
        public Effect.Emitter ribbon(int texture) {
            if (texture != this.texture || render != RENDER_RIBBON) {
                this.texture = texture;
                render = RENDER_RIBBON;
                changed();
            }
            return this;
        }

        @Override
        public Effect.Emitter subUv(int columns, int rows) {
            int c = Math.max(1, Math.min(columns, 16)), r = Math.max(1, Math.min(rows, 16));
            if (c != subUvColumns || r != subUvRows) {
                subUvColumns = c;
                subUvRows = r;
                changed();
            }
            return this;
        }

        @Override
        public Effect.Emitter worldSpace(boolean worldSpace) {
            if (worldSpace != this.worldSpace) {
                this.worldSpace = worldSpace;
                changed();
            }
            return this;
        }

        @Override
        public Effect.Emitter blend(Effect.Blend blend) {
            Effect.Blend next = blend == null ? Effect.Blend.TRANSLUCENT : blend;
            if (next != this.blend) {
                this.blend = next;
                changed();
            }
            return this;
        }

        @Override
        public Effect.Emitter softEdge(float blocks) {
            float next = Float.isNaN(blocks) ? 0 : clamp(blocks, 0, 16);
            if (next != softEdge) {
                softEdge = next;
                changed();
            }
            return this;
        }

        @Override
        public synchronized Effect.Emitter clear() {
            full = false;
            if (length > 0 || modules > 0) {
                length = 0;
                modules = 0;
                changed();
            }
            return this;
        }

        private static float[] blocks(float[] centimetres) {
            if (centimetres == null) {
                return null;
            }
            float[] out = new float[centimetres.length];
            for (int i = 0; i < out.length; i++) {
                out[i] = centimetres[i] / 100.0f;
            }
            return out;
        }

        /**
         * The same emitter in Unreal's axes and centimetres. The modules are kept in blocks and Minecraft's axes: y and z change places, and a vortex keeps its
         * strength (the same turning seen from its axis's tip).
         */
        final class V2 implements EffectV2.EmitterV2 {
            @Override
            public String name() {
                return name;
            }

            @Override
            public EffectV2.EmitterV2 rate(float perSecond) {
                EmitterImpl.this.rate(perSecond);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 burst(int count) {
                EmitterImpl.this.burst(count);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 lifetime(float min, float max) {
                EmitterImpl.this.lifetime(min, max);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 sphere(float radius, boolean surfaceOnly) {
                EmitterImpl.this.sphere(radius / 100.0f, surfaceOnly);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 box(float halfX, float halfY, float halfZ) {
                EmitterImpl.this.box(halfX / 100.0f, halfZ / 100.0f, halfY / 100.0f);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 velocityCone(float axisX, float axisY, float axisZ, float halfAngleDegrees, float minSpeed, float maxSpeed) {
                EmitterImpl.this.velocityCone(axisX, axisZ, axisY, halfAngleDegrees, minSpeed / 100.0f, maxSpeed / 100.0f);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 velocityOutward(float minSpeed, float maxSpeed) {
                EmitterImpl.this.velocityOutward(minSpeed / 100.0f, maxSpeed / 100.0f);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 size(float min, float max, float aspect) {
                EmitterImpl.this.size(min / 100.0f, max / 100.0f, aspect);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 color(float r, float g, float b, float a) {
                EmitterImpl.this.color(r, g, b, a);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 color(float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2) {
                EmitterImpl.this.color(r1, g1, b1, a1, r2, g2, b2, a2);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 rotation(float minDegrees, float maxDegrees) {
                EmitterImpl.this.rotation(minDegrees, maxDegrees);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 subUvFrame(int min, int max) {
                EmitterImpl.this.subUvFrame(min, max);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 acceleration(float x, float y, float z) {
                EmitterImpl.this.acceleration(x / 100.0f, z / 100.0f, y / 100.0f);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 drag(float perSecond) {
                EmitterImpl.this.drag(perSecond);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 colorOverLife(float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2) {
                EmitterImpl.this.colorOverLife(r1, g1, b1, a1, r2, g2, b2, a2);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 sizeOverLife(float atBirth, float atDeath, float aspect) {
                EmitterImpl.this.sizeOverLife(atBirth / 100.0f, atDeath / 100.0f, aspect);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 spin(float degreesPerSecond) {
                EmitterImpl.this.spin(degreesPerSecond);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 vortex(float axisX, float axisY, float axisZ, float strength) {
                EmitterImpl.this.vortex(axisX, axisZ, axisY, strength);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 attractor(float x, float y, float z, float strength, float radius) {
                EmitterImpl.this.attractor(x / 100.0f, z / 100.0f, y / 100.0f, strength / 100.0f, radius / 100.0f);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 colorCurve(float[] times, float[] rgba) {
                EmitterImpl.this.colorCurve(times, rgba);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 sizeCurve(float[] times, float[] sizes, float aspect) {
                EmitterImpl.this.sizeCurve(times, blocks(sizes), aspect);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 subUvPlay(float framesPerSecond, boolean loop) {
                EmitterImpl.this.subUvPlay(framesPerSecond, loop);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 subUvOverLife() {
                EmitterImpl.this.subUvOverLife();
                return this;
            }

            @Override
            public EffectV2.EmitterV2 collide(float bounce, float friction, boolean killOnHit) {
                EmitterImpl.this.collide(bounce, friction, killOnHit);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 sprite(int texture) {
                EmitterImpl.this.sprite(texture);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 ribbon(int texture) {
                EmitterImpl.this.ribbon(texture);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 subUv(int columns, int rows) {
                EmitterImpl.this.subUv(columns, rows);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 worldSpace(boolean worldSpace) {
                EmitterImpl.this.worldSpace(worldSpace);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 blend(Effect.Blend blend) {
                EmitterImpl.this.blend(blend);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 softEdge(float centimetres) {
                EmitterImpl.this.softEdge(centimetres / 100.0f);
                return this;
            }

            @Override
            public EffectV2.EmitterV2 clear() {
                EmitterImpl.this.clear();
                return this;
            }
        }
    }
}
