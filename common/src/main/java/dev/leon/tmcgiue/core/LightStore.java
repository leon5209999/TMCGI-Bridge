package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.AttachmentRulesV2;
import dev.leon.tmcgiue.api.Light;
import dev.leon.tmcgiue.api.LightV2;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.ModelV2;
import dev.leon.tmcgiue.api.RigInstance;
import dev.leon.tmcgiue.api.RigInstanceV2;
import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.TransformV2;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * The translators' lights (version free). Translators change them from any thread; once per frame the platform calls frame, which places the lights that follow
 * something and writes the API_LIGHTS frame (BridgeProtocol), the nearest first. All are sent (since API v4; at most what the frame can count):
 * the renderer shares the player's light limit among them and the block lights, and needs them in this order.
 */
public final class LightStore {
    public static final LightStore INSTANCE = new LightStore();

    private static final int STRIDE = 4 + 1 + 1 + 24 + 16 + 3 + 7 * 4;
    /** The most lights a frame can hold (it counts them in 16 bits). */
    private static final int MAX_LIGHTS = 65535;

    private final Map<String, LightImpl> lights = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<String, Integer> shown = new ConcurrentHashMap<>();
    private int sentCount;
    private int sentEpoch = -1;
    private boolean loggedLimit;

    private LightStore() {
    }

    public Light light(String translator, String key) {
        return impl(translator, key);
    }

    /** The same light's V2 handle. */
    public LightV2 lightV2(String translator, String key) {
        return impl(translator, key).v2;
    }

    private LightImpl impl(String translator, String key) {
        return lights.computeIfAbsent(translator + "\u0000" + key, k -> new LightImpl(translator, key, nextId.getAndIncrement()));
    }

    /** How many of a translator's lights were sent in the last frame. */
    public int shown(String translator) {
        return shown.getOrDefault(translator, 0);
    }

    /**
     * The API_LIGHTS frame for this frame, or null when nothing has to be sent (no lights now, none last time, same connection). entityPose: an entity's
     * interpolated position (x, y, z) and body yaw (degrees; for what is attached by the V2 rules) by its id, or null when it is not loaded.
     */
    public byte[] frame(double cameraX, double cameraY, double cameraZ, IntFunction<double[]> entityPose, Predicate<String> active, int epoch) {
        List<LightImpl> placed = new ArrayList<>();
        for (LightImpl light : lights.values()) {
            if (!light.visible || !active.test(light.translator)) {
                continue;
            }
            Xf world = light.spatial.world(entityPose, false);
            if (world == null) {
                continue;
            }
            light.world = world;
            double dx = world.mcX() - cameraX, dy = world.mcY() - cameraY, dz = world.mcZ() - cameraZ;
            light.distance = dx * dx + dy * dy + dz * dz;
            placed.add(light);
        }
        placed.sort(Comparator.comparingDouble(l -> l.distance));
        List<LightImpl> sent = placed;
        if (placed.size() > MAX_LIGHTS) {
            // The frame counts them in 16 bits: the farthest are left out.
            sent = placed.subList(0, MAX_LIGHTS);
            if (!loggedLimit) {
                loggedLimit = true;
                Log.LOGGER.warn("[TMCGI API] event=lights_full lights={} (at most {} can be sent in a frame: the farthest are left out)", placed.size(), MAX_LIGHTS);
            }
        }
        shown.clear();
        for (LightImpl light : sent) {
            shown.merge(light.translator, 1, Integer::sum);
        }
        if (sent.isEmpty() && sentCount == 0 && epoch == sentEpoch) {
            return null;
        }
        sentCount = sent.size();
        sentEpoch = epoch;
        ByteBuffer buffer = BridgeProtocol.frame(BridgeProtocol.API_LIGHTS, 2 + sent.size() * STRIDE);
        buffer.putShort((short) sent.size());
        for (LightImpl light : sent) {
            buffer.putInt(light.id).put((byte) light.kind.ordinal()).put((byte) (light.shadows ? 1 : 0));
            Xf at = light.world;
            buffer.putDouble(at.mcX()).putDouble(at.mcY()).putDouble(at.mcZ());
            buffer.putFloat((float) at.qx()).putFloat((float) at.qy()).putFloat((float) at.qz()).putFloat((float) at.qw());
            int rgb = light.rgb;
            buffer.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb);
            buffer.putFloat(light.brightness).putFloat(light.radius).putFloat(light.inner).putFloat(light.outer).putFloat(light.width).putFloat(light.height)
                .putFloat(light.flicker);
        }
        return buffer.array();
    }

    private final class LightImpl implements Light {
        final String translator;
        final String key;
        final int id;
        volatile Kind kind = Kind.POINT;
        /** Its place, turning (down at first) and attachment. */
        final Spatial spatial;
        final V2 v2 = new V2();
        private boolean removed;
        volatile int rgb = 0xFFFFFF;
        volatile float brightness = 1.0f;
        volatile float radius = 15.0f;
        volatile float inner = 20.0f;
        volatile float outer = 35.0f;
        volatile float width;
        volatile float height;
        volatile boolean shadows;
        volatile float flicker;
        volatile boolean visible = true;
        // Render thread (frame).
        Xf world;
        double distance;

        LightImpl(String translator, String key, int id) {
            this.translator = translator;
            this.key = key;
            this.id = id;
            this.spatial = new Spatial("light of translator " + translator + ": " + key, RotatorV2.of(-90, 0, 0), Spatial.placeOnly(true));
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public Light kind(Kind kind) {
            this.kind = kind == null ? Kind.POINT : kind;
            return this;
        }

        @Override
        public Light at(double x, double y, double z) {
            spatial.at(x, y, z);
            return this;
        }

        @Override
        public Light attachToEntity(int entityId) {
            attach(() -> spatial.bind(Spatial.Binding.entity(entityId, 0, 0, 0)));
            return this;
        }

        /** Changes what the light follows, and tells the models and bones that a light came or went (lamp housings cast no shadow). Nothing once it is removed. */
        private synchronized void attach(Runnable change) {
            if (removed) return;
            Spatial.Binding before = spatial.state.binding();
            change.run();
            Spatial.Binding next = spatial.state.binding();
            if (before.housing() != next.housing()) {
                if (before.housing() != null) before.housing().changeLights(-1);
                if (next.housing() != null) next.housing().changeLights(1);
            }
            if (before.rig() != null) before.rig().instance().changeLights(before.rig().bone(), -1);
            if (next.rig() != null) next.rig().instance().changeLights(next.rig().bone(), 1);
        }

        @Override
        public Light attachToModel(Model model, double dx, double dy, double dz) {
            Spatial.Binding next = model == null ? Spatial.Binding.FREE : Spatial.Binding.model(ModelStore.housing(translator, model), dx, dy, dz);
            attach(() -> spatial.bind(next));
            return this;
        }

        @Override
        public Light attachToRig(RigInstance instance, String socketOrBone, double dx, double dy, double dz) {
            Spatial.Binding next = instance == null ? Spatial.Binding.FREE : Spatial.Binding.rig(RigStore.attach(translator, instance, socketOrBone, dx, dy, dz), null);
            attach(() -> spatial.bind(next));
            return this;
        }

        @Override
        public Light direction(double dx, double dy, double dz) {
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length > 1.0e-9 && !Double.isNaN(length)) {
                // Minecraft's axes to Unreal's; no roll.
                spatial.turn(Xf.at(0, 0, 0, RotatorV2.fromDirection(dx / length, dz / length, dy / length)));
            }
            return this;
        }

        @Override
        public Light color(int rgb) {
            this.rgb = rgb & 0xFFFFFF;
            return this;
        }

        @Override
        public Light brightness(float brightness) {
            this.brightness = clamp(brightness, 0.0f, 1000.0f, 1.0f);
            return this;
        }

        @Override
        public Light radius(float blocks) {
            this.radius = clamp(blocks, 0.1f, 512.0f, 15.0f);
            return this;
        }

        @Override
        public Light cone(float innerDegrees, float outerDegrees) {
            this.outer = clamp(outerDegrees, 1.0f, 80.0f, 35.0f);
            this.inner = clamp(innerDegrees, 0.0f, this.outer, 20.0f);
            return this;
        }

        @Override
        public Light size(float width, float height) {
            this.width = clamp(width, 0.0f, 64.0f, 0.0f);
            this.height = clamp(height, 0.0f, 64.0f, 0.0f);
            return this;
        }

        @Override
        public Light shadows(boolean shadows) {
            this.shadows = shadows;
            return this;
        }

        @Override
        public Light flicker(float amount) {
            this.flicker = clamp(amount, 0.0f, 1.0f, 0.0f);
            return this;
        }

        @Override
        public Light visible(boolean visible) {
            this.visible = visible;
            return this;
        }

        @Override
        public synchronized void remove() {
            attach(() -> spatial.bind(Spatial.Binding.FREE));
            removed = true;
            lights.remove(translator + "\u0000" + key, this);
        }

        /** The same light in Unreal's axes and centimetres. */
        final class V2 implements LightV2 {
            @Override
            public String key() {
                return key;
            }

            @Override
            public LightV2 transform(TransformV2 transform) {
                spatial.transform(transform, false);
                return this;
            }

            @Override
            public LightV2 at(double x, double y, double z) {
                spatial.location(x, y, z, false);
                return this;
            }

            @Override
            public LightV2 rotation(RotatorV2 rotation) {
                spatial.rotation(rotation, false);
                return this;
            }

            @Override
            public LightV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative) {
                attach(() -> spatial.attachToEntity(entityId, rules, relative, false));
                return this;
            }

            @Override
            public LightV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative) {
                attach(() -> spatial.attachToModel(ModelStore.housing(translator, model), rules, relative, false));
                return this;
            }

            @Override
            public LightV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative) {
                attach(() -> spatial.attachToRig(RigStore.attach(translator, instance, socketOrBone), rules, relative, false));
                return this;
            }

            @Override
            public LightV2 detach() {
                attach(spatial::detach);
                return this;
            }

            @Override
            public LightV2 kind(Kind kind) {
                LightImpl.this.kind(kind);
                return this;
            }

            @Override
            public LightV2 color(int rgb) {
                LightImpl.this.color(rgb);
                return this;
            }

            @Override
            public LightV2 brightness(float brightness) {
                LightImpl.this.brightness(brightness);
                return this;
            }

            @Override
            public LightV2 radius(float centimetres) {
                LightImpl.this.radius(centimetres / 100.0f);
                return this;
            }

            @Override
            public LightV2 cone(float innerDegrees, float outerDegrees) {
                LightImpl.this.cone(innerDegrees, outerDegrees);
                return this;
            }

            @Override
            public LightV2 size(float width, float height) {
                LightImpl.this.size(width / 100.0f, height / 100.0f);
                return this;
            }

            @Override
            public LightV2 shadows(boolean shadows) {
                LightImpl.this.shadows(shadows);
                return this;
            }

            @Override
            public LightV2 flicker(float amount) {
                LightImpl.this.flicker(amount);
                return this;
            }

            @Override
            public LightV2 visible(boolean visible) {
                LightImpl.this.visible(visible);
                return this;
            }

            @Override
            public void remove() {
                LightImpl.this.remove();
            }
        }
    }

    private static float clamp(float value, float min, float max, float fallback) {
        return Float.isNaN(value) ? fallback : Math.max(min, Math.min(max, value));
    }
}
