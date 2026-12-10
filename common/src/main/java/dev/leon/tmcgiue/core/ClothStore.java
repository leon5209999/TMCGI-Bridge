package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Cloth;
import dev.leon.tmcgiue.api.ClothMesh;
import dev.leon.tmcgiue.api.Material;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Model;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * The translators' cloths (API v3, version free). Translators change them from any thread; once per frame the platform calls frame, which places the cloths
 * (position and axes, from what they are attached to) and writes the CLOTH frame (BridgeProtocol), at most Cloth.MAX_PER_TRANSLATOR per translator, the
 * nearest first.
 */
public final class ClothStore {
    public static final ClothStore INSTANCE = new ClothStore();

    /** Record flags. */
    public static final int FLAG_VISIBLE = 1, FLAG_SHADOW = 2, FLAG_DEFINITION = 4, FLAG_RESET = 8;
    /** Materials in the definition. */
    public static final int MATERIAL_OPAQUE = 0, MATERIAL_GUIDE = 1, MATERIAL_GLASS = 2;
    /** Colliders in the definition. */
    public static final int COLLIDER_SPHERE = 0, COLLIDER_CAPSULE = 1;

    private final Map<String, ClothImpl> cloths = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<String, Integer> shown = new ConcurrentHashMap<>();
    private int sentCount;
    private int sentEpoch = -1;
    private long frames;

    private ClothStore() {
    }

    public Cloth cloth(String translator, String key) {
        return cloths.computeIfAbsent(translator + "\u0000" + key, k -> new ClothImpl(translator, key, nextId.getAndIncrement()));
    }

    /** How many of a translator's cloths were sent in the last frame. */
    public int shown(String translator) {
        return shown.getOrDefault(translator, 0);
    }

    /**
     * The CLOTH frame for this frame, or null when nothing has to be sent. entityPose: an entity's interpolated x, y, z and body yaw (degrees) by its id, or null
     * when it is not loaded. texture: the renderer's texture id of a texture name, -1 when there is none (yet). Render thread.
     */
    public byte[] frame(double cameraX, double cameraY, double cameraZ, IntFunction<double[]> entityPose, ToIntFunction<String> texture,
                        Predicate<String> active, int epoch) {
        frames++;
        boolean newConnection = epoch != sentEpoch;
        List<ClothImpl> placed = new ArrayList<>();
        for (ClothImpl cloth : cloths.values()) {
            if (!active.test(cloth.translator) || cloth.mesh == null || !cloth.place(entityPose)) {
                continue;
            }
            double dx = cloth.px - cameraX, dy = cloth.py - cameraY, dz = cloth.pz - cameraZ;
            cloth.distance = dx * dx + dy * dy + dz * dz;
            placed.add(cloth);
        }
        placed.sort(Comparator.comparingDouble(c -> c.distance));
        Map<String, Integer> counts = new HashMap<>();
        List<ClothImpl> sent = new ArrayList<>();
        for (ClothImpl cloth : placed) {
            if (counts.merge(cloth.translator, 1, Integer::sum) <= Cloth.MAX_PER_TRANSLATOR) {
                sent.add(cloth);
            }
        }
        shown.clear();
        counts.forEach((translator, count) -> shown.put(translator, Math.min(count, Cloth.MAX_PER_TRANSLATOR)));
        if (sent.isEmpty() && sentCount == 0 && !newConnection) {
            return null;
        }
        List<byte[]> definitions = new ArrayList<>(sent.size());
        int size = 2;
        for (ClothImpl cloth : sent) {
            // One that was left out (or not sent on this connection) gets its definition again: the renderer dropped it.
            byte[] definition = cloth.definition(texture, newConnection || !cloth.sentLastFrame, frames);
            definitions.add(definition);
            size += RECORD_SIZE + (definition == null ? 0 : definition.length);
        }
        for (ClothImpl cloth : cloths.values()) {
            cloth.sentLastFrame = false;
        }
        for (ClothImpl cloth : sent) {
            cloth.sentLastFrame = true;
        }
        sentCount = sent.size();
        sentEpoch = epoch;
        ByteBuffer buffer = BridgeProtocol.frame(BridgeProtocol.CLOTH, size);
        buffer.putShort((short) sent.size());
        for (int i = 0; i < sent.size(); i++) {
            ClothImpl cloth = sent.get(i);
            byte[] definition = definitions.get(i);
            int resets = cloth.resets.get();
            boolean reset = resets != cloth.sentResets;
            cloth.sentResets = resets;
            buffer.putInt(cloth.id).put((byte) ((cloth.visible ? FLAG_VISIBLE : 0) | (cloth.castShadow ? FLAG_SHADOW : 0)
                | (definition != null ? FLAG_DEFINITION : 0) | (reset ? FLAG_RESET : 0)));
            buffer.putDouble(cloth.px).putDouble(cloth.py).putDouble(cloth.pz);
            for (float axis : cloth.axes) {
                buffer.putFloat(axis);
            }
            Wind wind = cloth.wind;
            buffer.putFloat(wind.x).putFloat(wind.y).putFloat(wind.z).putFloat(cloth.weatherWind);
            if (definition != null) {
                buffer.put(definition);
            }
        }
        return buffer.array();
    }

    /** int32 id, uint8 flags, 3 doubles, 9 + 4 floats. */
    private static final int RECORD_SIZE = 4 + 1 + 24 + 13 * 4;

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(value, max)) : min;
    }

    private record Attachment(int entity, ModelStore.Housing housing, double dx, double dy, double dz) {
        static final Attachment NONE = new Attachment(-1, null, 0, 0, 0);
    }

    private record Wind(float x, float y, float z) {
        static final Wind NONE = new Wind(0, 0, 0);
    }

    /** The look and physics, replaced whole on a change. */
    private record Look(int texture, Material material, int color, float glassThickness, float density, float stretch, float bend, float damping, float drag,
                        float gravity) {
        static final Look DEFAULT = new Look(Mesh.NO_TEXTURE, Material.OPAQUE, 0xFFFFFFFF, ModelStore.GLASS_THICKNESS, Cloth.Fabric.CLOTH.density,
            Cloth.Fabric.CLOTH.stretch, Cloth.Fabric.CLOTH.bend, Cloth.Fabric.CLOTH.damping, Cloth.Fabric.CLOTH.drag, 1.0f);
    }

    /** Rotation (row-major 3x3, columns the turned x, y and z axes) of yaw, then pitch, then roll in Minecraft's sense (see Cloth.rotation). */
    static float[] turn(double yawDegrees, double pitchDegrees, double rollDegrees) {
        double y = Math.toRadians(yawDegrees), p = Math.toRadians(pitchDegrees), r = Math.toRadians(rollDegrees);
        double cy = Math.cos(y), sy = Math.sin(y), cp = Math.cos(p), sp = Math.sin(p), cr = Math.cos(r), sr = Math.sin(r);
        // Yaw about up: x' = x cy - z sy, z' = x sy + z cy (forward +z turns to -x at 90). Pitch about x: y' = y cp - z sp, z' = y sp + z cp (forward tips down).
        // Roll about z: x' = x cr - y sr, y' = x sr + y cr (the left side, +x, goes up).
        double[][] yaw = {{cy, 0, -sy}, {0, 1, 0}, {sy, 0, cy}};
        double[][] pitch = {{1, 0, 0}, {0, cp, -sp}, {0, sp, cp}};
        double[][] roll = {{cr, -sr, 0}, {sr, cr, 0}, {0, 0, 1}};
        double[][] m = multiply(multiply(yaw, pitch), roll);
        float[] out = new float[9];
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                out[row * 3 + column] = (float) m[row][column];
            }
        }
        return out;
    }

    private static double[][] multiply(double[][] a, double[][] b) {
        double[][] out = new double[3][3];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                out[i][j] = a[i][0] * b[0][j] + a[i][1] * b[1][j] + a[i][2] * b[2][j];
            }
        }
        return out;
    }

    /** a (row-major 3x3) times b (row-major 3x3). */
    private static float[] multiply(float[] a, float[] b) {
        float[] out = new float[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                out[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
            }
        }
        return out;
    }

    final class ClothImpl implements Cloth {
        final String translator;
        final String key;
        final int id;
        volatile double x;
        volatile double y;
        volatile double z;
        volatile float[] localRotation = turn(0, 0, 0);
        volatile Attachment attachment = Attachment.NONE;
        volatile boolean visible = true;
        volatile boolean castShadow = true;
        volatile Look look = Look.DEFAULT;
        volatile Wind wind = Wind.NONE;
        volatile float weatherWind = 1.0f;
        /** Vertices and triangles as sent (null: none yet). */
        volatile byte[] mesh;
        private final List<float[]> colliders = new ArrayList<>();
        final AtomicInteger resets = new AtomicInteger();
        /** Goes up with every change of the definition. */
        final AtomicInteger version = new AtomicInteger(1);
        // Render thread (frame).
        double px;
        double py;
        double pz;
        /** Row-major 3x3 in world (Minecraft) axes: the cloth's x, y and z axes are its columns. */
        final float[] axes = new float[9];
        double distance;
        boolean sentLastFrame;
        int sentVersion;
        int sentResets;
        boolean texturePending;
        long textureTried;

        ClothImpl(String translator, String key, int id) {
            this.translator = translator;
            this.key = key;
            this.id = id;
        }

        /** Where the cloth is this frame (px, py, pz and axes); false when it is off (its entity or model not shown). */
        boolean place(IntFunction<double[]> entityPose) {
            Attachment attachment = this.attachment;
            float[] base;
            if (attachment.housing != null) {
                ModelStore.Housing housing = attachment.housing;
                if (housing.removed || !housing.visible) {
                    return false;
                }
                ModelStore.Position position = housing.onRig ? housing.placed : housing.position;
                if (position == null) {
                    return false;
                }
                float[] t = housing.transform;
                double ox = attachment.dx, oy = attachment.dy, oz = attachment.dz;
                if (t != null) {
                    px = position.x() + t[0] * ox + t[4] * oy + t[8] * oz + t[12];
                    py = position.y() + t[1] * ox + t[5] * oy + t[9] * oz + t[13];
                    pz = position.z() + t[2] * ox + t[6] * oy + t[10] * oz + t[14];
                    base = modelAxes(t);
                } else {
                    px = position.x() + ox;
                    py = position.y() + oy;
                    pz = position.z() + oz;
                    base = null;
                }
            } else if (attachment.entity != -1) {
                double[] pose = entityPose.apply(attachment.entity);
                if (pose == null) {
                    return false;
                }
                base = turn(pose[3], 0, 0);
                double ox = attachment.dx, oy = attachment.dy, oz = attachment.dz;
                px = pose[0] + base[0] * ox + base[1] * oy + base[2] * oz;
                py = pose[1] + base[3] * ox + base[4] * oy + base[5] * oz;
                pz = pose[2] + base[6] * ox + base[7] * oy + base[8] * oz;
            } else {
                px = x;
                py = y;
                pz = z;
                base = null;
            }
            float[] turned = base == null ? localRotation : multiply(base, localRotation);
            System.arraycopy(turned, 0, axes, 0, 9);
            return true;
        }

        /** The rotation of a model's transform (column-major 4x4), its columns made unit length. */
        private static float[] modelAxes(float[] t) {
            float[] out = new float[9];
            for (int column = 0; column < 3; column++) {
                float ax = t[column * 4], ay = t[column * 4 + 1], az = t[column * 4 + 2];
                float length = (float) Math.sqrt(ax * ax + ay * ay + az * az);
                if (length < 1.0e-6f) {
                    return turn(0, 0, 0);
                }
                out[column] = ax / length;
                out[3 + column] = ay / length;
                out[6 + column] = az / length;
            }
            return out;
        }

        /**
         * The definition when it has to be sent (it changed, force, or its texture may have arrived), else null: int32 texture (the renderer's id, -1 none),
         * uint8 material, int32 ARGB, float32 glass thickness (blocks), density (kg a square block), stretch, bend, damping, drag, gravity; uint16 vertex count,
         * per vertex float32 x, y, z (blocks, cloth axes), u, v, freedom (blocks); int32 triangle count, per triangle uint16 three vertex indices
         * (counter-clockwise seen from the front); uint8 collider count, per collider uint8 kind (0 sphere, 1 capsule), float32 x1, y1, z1, x2, y2, z2, radius
         * (a sphere's second point is its first).
         */
        byte[] definition(ToIntFunction<String> texture, boolean force, long frame) {
            int current = version.get();
            boolean retry = texturePending && frame - textureTried >= 30;
            if (!force && current == sentVersion && !retry) {
                return null;
            }
            Look look = this.look;
            byte[] mesh = this.mesh;
            List<float[]> colliderList;
            synchronized (this) {
                colliderList = new ArrayList<>(colliders);
            }
            int textureId = -1;
            boolean pending = false;
            if (look.texture >= 0) {
                String name = ModelStore.INSTANCE.textureName(look.texture);
                textureId = name == null ? -1 : texture.applyAsInt(name);
                pending = textureId < 0 && name != null;
            }
            int size = 4 + 1 + 4 + 7 * 4 + mesh.length + 1 + colliderList.size() * (1 + 7 * 4);
            ByteBuffer buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
            int material = look.material == Material.GUIDE ? MATERIAL_GUIDE : look.material == Material.GLASS ? MATERIAL_GLASS : MATERIAL_OPAQUE;
            buffer.putInt(textureId).put((byte) material).putInt(look.color).putFloat(look.glassThickness).putFloat(look.density).putFloat(look.stretch)
                .putFloat(look.bend).putFloat(look.damping).putFloat(look.drag).putFloat(look.gravity);
            buffer.put(mesh);
            buffer.put((byte) colliderList.size());
            for (float[] collider : colliderList) {
                buffer.put((byte) collider[0]);
                for (int i = 1; i < 8; i++) {
                    buffer.putFloat(collider[i]);
                }
            }
            texturePending = pending;
            textureTried = frame;
            sentVersion = current;
            return buffer.array();
        }

        private Cloth changed() {
            version.incrementAndGet();
            return this;
        }

        private void look(java.util.function.UnaryOperator<Look> change) {
            synchronized (this) {
                look = change.apply(look);
            }
            changed();
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public Cloth mesh(ClothMesh mesh) {
            if (mesh == null || mesh.vertexCount() < 3 || mesh.triangleCount() < 1) {
                throw new IllegalArgumentException("TMCGI: a cloth mesh needs at least one triangle (" + key + ")");
            }
            float[] vertices = mesh.vertexData();
            int[] triangles = mesh.triangleData();
            ByteBuffer buffer = ByteBuffer.allocate(2 + vertices.length * 4 + 4 + triangles.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            buffer.putShort((short) mesh.vertexCount());
            for (float value : vertices) {
                buffer.putFloat(value);
            }
            buffer.putInt(mesh.triangleCount());
            for (int index : triangles) {
                buffer.putShort((short) index);
            }
            this.mesh = buffer.array();
            return changed();
        }

        @Override
        public Cloth texture(int texture) {
            look(l -> new Look(texture, l.material, l.color, l.glassThickness, l.density, l.stretch, l.bend, l.damping, l.drag, l.gravity));
            return this;
        }

        @Override
        public Cloth material(Material material) {
            Material m = material == null ? Material.OPAQUE : material;
            look(l -> new Look(l.texture, m, l.color, l.glassThickness, l.density, l.stretch, l.bend, l.damping, l.drag, l.gravity));
            return this;
        }

        @Override
        public Cloth color(int argb) {
            look(l -> new Look(l.texture, l.material, argb, l.glassThickness, l.density, l.stretch, l.bend, l.damping, l.drag, l.gravity));
            return this;
        }

        @Override
        public Cloth glassThickness(float blocks) {
            float t = Float.isFinite(blocks) ? Math.max(0.0f, Math.min(blocks, 255.0f / 16.0f)) : ModelStore.GLASS_THICKNESS;
            look(l -> new Look(l.texture, l.material, l.color, t, l.density, l.stretch, l.bend, l.damping, l.drag, l.gravity));
            return this;
        }

        @Override
        public Cloth fabric(Fabric fabric) {
            Fabric f = fabric == null ? Fabric.CLOTH : fabric;
            look(l -> new Look(l.texture, l.material, l.color, l.glassThickness, f.density, f.stretch, f.bend, f.damping, f.drag, l.gravity));
            return this;
        }

        @Override
        public Cloth density(float kgPerSquareBlock) {
            float d = clamp(kgPerSquareBlock, 0.01f, 10.0f);
            look(l -> new Look(l.texture, l.material, l.color, l.glassThickness, d, l.stretch, l.bend, l.damping, l.drag, l.gravity));
            return this;
        }

        @Override
        public Cloth stiffness(float stretch, float bend) {
            float s = clamp(stretch, 0.0f, 1.0f), b = clamp(bend, 0.0f, 1.0f);
            look(l -> new Look(l.texture, l.material, l.color, l.glassThickness, l.density, s, b, l.damping, l.drag, l.gravity));
            return this;
        }

        @Override
        public Cloth damping(float damping) {
            float d = clamp(damping, 0.0f, 1.0f);
            look(l -> new Look(l.texture, l.material, l.color, l.glassThickness, l.density, l.stretch, l.bend, d, l.drag, l.gravity));
            return this;
        }

        @Override
        public Cloth drag(float drag) {
            float d = clamp(drag, 0.0f, 1.0f);
            look(l -> new Look(l.texture, l.material, l.color, l.glassThickness, l.density, l.stretch, l.bend, l.damping, d, l.gravity));
            return this;
        }

        @Override
        public Cloth gravity(float scale) {
            float g = clamp(scale, -4.0f, 4.0f);
            look(l -> new Look(l.texture, l.material, l.color, l.glassThickness, l.density, l.stretch, l.bend, l.damping, l.drag, g));
            return this;
        }

        @Override
        public Cloth wind(float x, float y, float z) {
            wind = new Wind(clamp(x, -100, 100), clamp(y, -100, 100), clamp(z, -100, 100));
            return this;
        }

        @Override
        public Cloth weatherWind(float scale) {
            weatherWind = clamp(scale, 0.0f, 10.0f);
            return this;
        }

        @Override
        public Cloth at(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
            attachment = Attachment.NONE;
            return this;
        }

        @Override
        public Cloth rotation(float yaw, float pitch, float roll) {
            localRotation = turn(Float.isFinite(yaw) ? yaw : 0, Float.isFinite(pitch) ? pitch : 0, Float.isFinite(roll) ? roll : 0);
            return this;
        }

        @Override
        public Cloth attachToEntity(int entityId, double dx, double dy, double dz) {
            attachment = entityId == -1 ? Attachment.NONE : new Attachment(entityId, null, dx, dy, dz);
            return this;
        }

        @Override
        public Cloth attachToModel(Model model, double dx, double dy, double dz) {
            attachment = model == null ? Attachment.NONE : new Attachment(-1, ModelStore.housing(translator, model), dx, dy, dz);
            return this;
        }

        @Override
        public Cloth sphere(float x, float y, float z, float radius) {
            return collider(new float[] {COLLIDER_SPHERE, x, y, z, x, y, z, clamp(radius, 0.01f, 16.0f)});
        }

        @Override
        public Cloth capsule(float x1, float y1, float z1, float x2, float y2, float z2, float radius) {
            return collider(new float[] {COLLIDER_CAPSULE, x1, y1, z1, x2, y2, z2, clamp(radius, 0.01f, 16.0f)});
        }

        private Cloth collider(float[] collider) {
            for (int i = 1; i < 7; i++) {
                if (!Float.isFinite(collider[i])) {
                    throw new IllegalArgumentException("TMCGI: a cloth collider needs finite coordinates (" + key + ")");
                }
            }
            synchronized (this) {
                if (colliders.size() >= MAX_COLLIDERS) {
                    throw new IllegalStateException("TMCGI: a cloth has at most " + MAX_COLLIDERS + " colliders (" + key + ")");
                }
                colliders.add(collider);
            }
            return changed();
        }

        @Override
        public Cloth clearColliders() {
            synchronized (this) {
                if (colliders.isEmpty()) {
                    return this;
                }
                colliders.clear();
            }
            return changed();
        }

        @Override
        public Cloth visible(boolean visible) {
            this.visible = visible;
            return this;
        }

        @Override
        public Cloth castShadow(boolean castShadow) {
            this.castShadow = castShadow;
            return this;
        }

        @Override
        public Cloth reset() {
            resets.incrementAndGet();
            return this;
        }

        @Override
        public void remove() {
            cloths.remove(translator + "\u0000" + key, this);
        }
    }
}
