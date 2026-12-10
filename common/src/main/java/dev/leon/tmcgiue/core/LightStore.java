package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Light;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.RigInstance;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * The translators' lights (version free). Translators change them from any thread; once per frame the platform calls frame, which places the lights that follow an
 * entity and writes the API_LIGHTS frame (BridgeProtocol), at most Light.MAX_PER_TRANSLATOR per translator, the nearest first.
 */
public final class LightStore {
    public static final LightStore INSTANCE = new LightStore();

    private static final int STRIDE = 4 + 1 + 1 + 24 + 12 + 3 + 7 * 4;

    private final Map<String, LightImpl> lights = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<String, Integer> shown = new ConcurrentHashMap<>();
    private int sentCount;
    private int sentEpoch = -1;

    private LightStore() {
    }

    public Light light(String translator, String key) {
        return lights.computeIfAbsent(translator + "\u0000" + key, k -> new LightImpl(translator, key, nextId.getAndIncrement()));
    }

    /** How many of a translator's lights were sent in the last frame. */
    public int shown(String translator) {
        return shown.getOrDefault(translator, 0);
    }

    /**
     * The API_LIGHTS frame for this frame, or null when nothing has to be sent (no lights now, none last time, same connection). entityPosition: an entity's
     * interpolated position (x, y, z) by its id, or null when it is not loaded.
     */
    public byte[] frame(double cameraX, double cameraY, double cameraZ, IntFunction<double[]> entityPosition, Predicate<String> active, int epoch) {
        List<LightImpl> placed = new ArrayList<>();
        for (LightImpl light : lights.values()) {
            if (!light.visible || !active.test(light.translator)) {
                continue;
            }
            double x = light.x, y = light.y, z = light.z;
            Attachment attachment = light.attachment;
            if (attachment.rig != null) {
                double[] at = RigStore.INSTANCE.point(attachment.rig);
                if (at == null) {
                    continue;
                }
                x = at[0];
                y = at[1];
                z = at[2];
            } else if (attachment.housing != null) {
                ModelStore.Housing housing = attachment.housing;
                if (housing.removed || !housing.visible) continue;
                ModelStore.Position position = housing.onRig ? housing.placed : housing.position;
                if (position == null) continue;
                float[] t = housing.transform;
                if (t != null) {
                    // The offset is in the model's space: through its transform (translation included), then from its origin.
                    double ox = attachment.dx, oy = attachment.dy, oz = attachment.dz;
                    x = position.x() + t[0] * ox + t[4] * oy + t[8] * oz + t[12];
                    y = position.y() + t[1] * ox + t[5] * oy + t[9] * oz + t[13];
                    z = position.z() + t[2] * ox + t[6] * oy + t[10] * oz + t[14];
                } else {
                    x = position.x() + attachment.dx;
                    y = position.y() + attachment.dy;
                    z = position.z() + attachment.dz;
                }
            } else if (attachment.entity != -1) {
                double[] at = entityPosition.apply(attachment.entity);
                if (at == null) {
                    continue;
                }
                x += at[0];
                y += at[1];
                z += at[2];
            }
            light.px = x;
            light.py = y;
            light.pz = z;
            double dx = x - cameraX, dy = y - cameraY, dz = z - cameraZ;
            light.distance = dx * dx + dy * dy + dz * dz;
            placed.add(light);
        }
        placed.sort(Comparator.comparingDouble(l -> l.distance));
        Map<String, Integer> counts = new HashMap<>();
        List<LightImpl> sent = new ArrayList<>();
        for (LightImpl light : placed) {
            int count = counts.merge(light.translator, 1, Integer::sum);
            if (count <= Light.MAX_PER_TRANSLATOR) {
                sent.add(light);
            }
        }
        shown.clear();
        counts.forEach((translator, count) -> shown.put(translator, Math.min(count, Light.MAX_PER_TRANSLATOR)));
        if (sent.isEmpty() && sentCount == 0 && epoch == sentEpoch) {
            return null;
        }
        sentCount = sent.size();
        sentEpoch = epoch;
        ByteBuffer buffer = BridgeProtocol.frame(BridgeProtocol.API_LIGHTS, 2 + sent.size() * STRIDE);
        buffer.putShort((short) sent.size());
        for (LightImpl light : sent) {
            buffer.putInt(light.id).put((byte) light.kind.ordinal()).put((byte) (light.shadows ? 1 : 0));
            buffer.putDouble(light.px).putDouble(light.py).putDouble(light.pz);
            buffer.putFloat(light.dx).putFloat(light.dy).putFloat(light.dz);
            int rgb = light.rgb;
            buffer.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb);
            buffer.putFloat(light.brightness).putFloat(light.radius).putFloat(light.inner).putFloat(light.outer).putFloat(light.width).putFloat(light.height)
                .putFloat(light.flicker);
        }
        return buffer.array();
    }

    private record Attachment(int entity, ModelStore.Housing housing, RigStore.Attach rig, double dx, double dy, double dz) {
        static final Attachment NONE = new Attachment(-1, null, null, 0, 0, 0);
    }

    private final class LightImpl implements Light {
        final String translator;
        final String key;
        final int id;
        volatile Kind kind = Kind.POINT;
        volatile double x;
        volatile double y;
        volatile double z;
        volatile Attachment attachment = Attachment.NONE;
        private boolean removed;
        volatile float dx;
        volatile float dy = -1.0f;
        volatile float dz;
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
        double px;
        double py;
        double pz;
        double distance;

        LightImpl(String translator, String key, int id) {
            this.translator = translator;
            this.key = key;
            this.id = id;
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
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override
        public Light attachToEntity(int entityId) {
            setAttachment(entityId == -1 ? Attachment.NONE : new Attachment(entityId, null, null, 0, 0, 0));
            return this;
        }

        private synchronized void setAttachment(Attachment next) {
            if (removed) return;
            if (attachment.housing != next.housing) {
                if (attachment.housing != null) attachment.housing.changeLights(-1);
                if (next.housing != null) next.housing.changeLights(1);
            }
            if (attachment.rig != null) attachment.rig.instance().changeLights(attachment.rig.bone(), -1);
            if (next.rig != null) next.rig.instance().changeLights(next.rig.bone(), 1);
            attachment = next;
        }

        @Override
        public Light attachToModel(Model model, double dx, double dy, double dz) {
            setAttachment(model == null ? Attachment.NONE : new Attachment(-1, ModelStore.housing(translator, model), null, dx, dy, dz));
            return this;
        }

        @Override
        public Light attachToRig(RigInstance instance, String socketOrBone, double dx, double dy, double dz) {
            setAttachment(instance == null ? Attachment.NONE : new Attachment(-1, null, RigStore.attach(translator, instance, socketOrBone, dx, dy, dz), 0, 0, 0));
            return this;
        }

        @Override
        public Light direction(double dx, double dy, double dz) {
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length > 1.0e-9 && !Double.isNaN(length)) {
                this.dx = (float) (dx / length);
                this.dy = (float) (dy / length);
                this.dz = (float) (dz / length);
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
            setAttachment(Attachment.NONE);
            removed = true;
            lights.remove(translator + "\u0000" + key, this);
        }
    }

    private static float clamp(float value, float min, float max, float fallback) {
        return Float.isNaN(value) ? fallback : Math.max(min, Math.min(max, value));
    }
}
