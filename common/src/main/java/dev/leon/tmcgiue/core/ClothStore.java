package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.AttachmentRulesV2;
import dev.leon.tmcgiue.api.Cloth;
import dev.leon.tmcgiue.api.ClothMesh;
import dev.leon.tmcgiue.api.ClothMeshV2;
import dev.leon.tmcgiue.api.ClothV2;
import dev.leon.tmcgiue.api.Material;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.ModelV2;
import dev.leon.tmcgiue.api.RigInstanceV2;
import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.TransformV2;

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
 * (position and turning, from what they are attached to) and writes the CLOTH frame (BridgeProtocol), at most Cloth.MAX_PER_TRANSLATOR per translator, the
 * nearest first.
 *
 * <p>A cloth's own axes are kept and sent as ClothV2 has them: x forward, y right, z up (Unreal's), in blocks. Those of the old handle (x left, y up, z forward) are
 * changed on the way in: its (x, y, z) is (z, -x, y) here.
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

    /** The old handle of a key's cloth. One made by it faces south at first (Cloth.rotation 0, 0, 0), one made by clothV2 as TransformV2.IDENTITY does. */
    public Cloth cloth(String translator, String key) {
        return impl(translator, key, RotatorV2.of(0, 90, 0));
    }

    /** The same cloth's V2 handle. */
    public ClothV2 clothV2(String translator, String key) {
        return impl(translator, key, RotatorV2.ZERO).v2;
    }

    private ClothImpl impl(String translator, String key, RotatorV2 start) {
        return cloths.computeIfAbsent(translator + "\u0000" + key, k -> new ClothImpl(translator, key, nextId.getAndIncrement(), start));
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
            if (!active.test(cloth.translator) || cloth.mesh == null || (cloth.world = cloth.spatial.world(entityPose, false)) == null) {
                continue;
            }
            double dx = cloth.world.mcX() - cameraX, dy = cloth.world.mcY() - cameraY, dz = cloth.world.mcZ() - cameraZ;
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
            Xf at = cloth.world;
            buffer.putDouble(at.mcX()).putDouble(at.mcY()).putDouble(at.mcZ());
            buffer.putFloat((float) at.qx()).putFloat((float) at.qy()).putFloat((float) at.qz()).putFloat((float) at.qw());
            Wind wind = cloth.wind;
            buffer.putFloat(wind.x).putFloat(wind.y).putFloat(wind.z).putFloat(cloth.weatherWind);
            if (definition != null) {
                buffer.put(definition);
            }
        }
        return buffer.array();
    }

    /** int32 id, uint8 flags, 3 doubles, 4 + 4 floats. */
    private static final int RECORD_SIZE = 4 + 1 + 24 + 8 * 4;

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(value, max)) : min;
    }

    /** Vertices (x, y, z in the cloth's axes, u, v, freedom; blocks) and triangles. */
    private record Shape(float[] vertices, int[] triangles) {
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

    /** The turning of a cloth of these angles (Cloth.rotation), in Unreal's axes: where its forward, right and up point. */
    private static Xf turned(double yaw, double pitch, double roll) {
        float[] m = turn(yaw, pitch, roll);
        // Columns left, up, forward in Minecraft's axes; y and z change places.
        return Xf.fromAxes(new double[] {m[2], m[8], m[5], -m[0], -m[6], -m[3], m[1], m[7], m[4]}, 0, 0, 0);
    }

    /** The old attachments: to a model (its place and turning, without its scale) or an entity (its place and body facing), the offset in those axes. */
    private static Xf legacy(Spatial.State state, IntFunction<double[]> entityPose) {
        Spatial.Binding binding = state.binding();
        Xf base;
        double[] at;
        if (binding.housing() != null) {
            ModelStore.Place place = binding.housing().place();
            if (place == null) {
                return null;
            }
            at = place.point(binding.dx(), binding.dy(), binding.dz());
            float[] t = place.transform();
            base = t == null ? Xf.IDENTITY : Xf.fromMatrix(t, 0, 0, 0, 0).withScale(Xf.IDENTITY).withLocation(0, 0, 0);
        } else {
            double[] pose = entityPose.apply(binding.entity());
            if (pose == null) {
                return null;
            }
            base = Xf.at(pose[0], pose[1], pose[2], RotatorV2.of(0, pose[3], 0));
            double[] moved = base.point(binding.dx(), binding.dz(), binding.dy());
            at = new double[] {moved[0], moved[2], moved[1]};
        }
        return state.local().within(base).withLocation(at[0], at[2], at[1]);
    }

    final class ClothImpl implements Cloth {
        final String translator;
        final String key;
        final int id;
        /** Its transform and attachment. */
        final Spatial spatial;
        final V2 v2 = new V2();
        volatile boolean visible = true;
        volatile boolean castShadow = true;
        volatile Look look = Look.DEFAULT;
        volatile Wind wind = Wind.NONE;
        volatile float weatherWind = 1.0f;
        /** The shape (null: none yet). */
        volatile Shape mesh;
        private final List<float[]> colliders = new ArrayList<>();
        final AtomicInteger resets = new AtomicInteger();
        /** Goes up with every change of the definition. */
        final AtomicInteger version = new AtomicInteger(1);
        // Render thread (frame).
        Xf world;
        /** The scale its definition was sent with: the mesh and the colliders are sent scaled (a change starts the simulation again). */
        double sentX = 1;
        double sentY = 1;
        double sentZ = 1;
        double distance;
        boolean sentLastFrame;
        int sentVersion;
        int sentResets;
        boolean texturePending;
        long textureTried;

        ClothImpl(String translator, String key, int id, RotatorV2 start) {
            this.translator = translator;
            this.key = key;
            this.id = id;
            this.spatial = new Spatial("cloth of translator " + translator + ": " + key, start, ClothStore::legacy);
        }

        private static boolean differs(double a, double b) {
            return Math.abs(a - b) > 1.0e-3 * Math.max(Math.abs(b), 1.0e-3);
        }

        /**
         * The definition when it has to be sent (it changed, force, or its texture may have arrived), else null: int32 texture (the renderer's id, -1 none),
         * uint8 material, int32 ARGB, float32 glass thickness (blocks), density (kg a square block), stretch, bend, damping, drag, gravity; uint16 vertex count,
         * per vertex float32 x, y, z (blocks, the cloth's axes: forward, right, up; with its scale), u, v, freedom (blocks); int32 triangle count, per triangle uint16 three vertex indices
         * (counter-clockwise seen from the front); uint8 collider count, per collider uint8 kind (0 sphere, 1 capsule), float32 x1, y1, z1, x2, y2, z2, radius
         * (a sphere's second point is its first).
         */
        byte[] definition(ToIntFunction<String> texture, boolean force, long frame) {
            int current = version.get();
            boolean retry = texturePending && frame - textureTried >= 30;
            // A negative scale would turn the cloth inside out: only its size counts.
            double sx = Math.abs(world.sx()), sy = Math.abs(world.sy()), sz = Math.abs(world.sz());
            boolean scaled = differs(sx, sentX) || differs(sy, sentY) || differs(sz, sentZ);
            if (!force && current == sentVersion && !retry && !scaled) {
                return null;
            }
            Look look = this.look;
            Shape mesh = this.mesh;
            float size1 = (float) Math.cbrt(sx * sy * sz);
            int vertexCount = mesh.vertices.length / 6, triangleCount = mesh.triangles.length / 3;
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
            int size = 4 + 1 + 4 + 7 * 4 + 2 + mesh.vertices.length * 4 + 4 + mesh.triangles.length * 2 + 1 + colliderList.size() * (1 + 7 * 4);
            ByteBuffer buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
            int material = look.material == Material.GUIDE ? MATERIAL_GUIDE : look.material == Material.GLASS ? MATERIAL_GLASS : MATERIAL_OPAQUE;
            buffer.putInt(textureId).put((byte) material).putInt(look.color).putFloat(look.glassThickness).putFloat(look.density).putFloat(look.stretch)
                .putFloat(look.bend).putFloat(look.damping).putFloat(look.drag).putFloat(look.gravity);
            buffer.putShort((short) vertexCount);
            for (int i = 0; i < mesh.vertices.length; i += 6) {
                buffer.putFloat((float) (mesh.vertices[i] * sx)).putFloat((float) (mesh.vertices[i + 1] * sy)).putFloat((float) (mesh.vertices[i + 2] * sz));
                buffer.putFloat(mesh.vertices[i + 3]).putFloat(mesh.vertices[i + 4]);
                buffer.putFloat(mesh.vertices[i + 5] == ClothMesh.FREE ? ClothMesh.FREE : Math.min(mesh.vertices[i + 5] * size1, ClothMesh.FREE));
            }
            buffer.putInt(triangleCount);
            for (int index : mesh.triangles) {
                buffer.putShort((short) index);
            }
            buffer.put((byte) colliderList.size());
            for (float[] collider : colliderList) {
                buffer.put((byte) collider[0]);
                for (int i = 1; i < 7; i += 3) {
                    buffer.putFloat((float) (collider[i] * sx)).putFloat((float) (collider[i + 1] * sy)).putFloat((float) (collider[i + 2] * sz));
                }
                buffer.putFloat(collider[7] * size1);
            }
            sentX = sx;
            sentY = sy;
            sentZ = sz;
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
            for (int i = 0; i < vertices.length; i += 6) {
                float x = vertices[i], y = vertices[i + 1], z = vertices[i + 2];
                vertices[i] = z;
                vertices[i + 1] = -x;
                vertices[i + 2] = y;
            }
            this.mesh = new Shape(vertices, mesh.triangleData());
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
            spatial.bind(Spatial.Binding.FREE);
            spatial.at(x, y, z);
            return this;
        }

        @Override
        public Cloth rotation(float yaw, float pitch, float roll) {
            spatial.turn(turned(Float.isFinite(yaw) ? yaw : 0, Float.isFinite(pitch) ? pitch : 0, Float.isFinite(roll) ? roll : 0));
            return this;
        }

        @Override
        public Cloth attachToEntity(int entityId, double dx, double dy, double dz) {
            spatial.bind(Spatial.Binding.entity(entityId, dx, dy, dz));
            return this;
        }

        @Override
        public Cloth attachToModel(Model model, double dx, double dy, double dz) {
            spatial.bind(model == null ? Spatial.Binding.FREE : Spatial.Binding.model(ModelStore.housing(translator, model), dx, dy, dz));
            return this;
        }

        @Override
        public Cloth sphere(float x, float y, float z, float radius) {
            return collider(new float[] {COLLIDER_SPHERE, z, -x, y, z, -x, y, clamp(radius, 0.01f, 16.0f)});
        }

        @Override
        public Cloth capsule(float x1, float y1, float z1, float x2, float y2, float z2, float radius) {
            return collider(new float[] {COLLIDER_CAPSULE, z1, -x1, y1, z2, -x2, y2, clamp(radius, 0.01f, 16.0f)});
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

        /** The same cloth in Unreal's axes and centimetres. */
        final class V2 implements ClothV2 {
            @Override
            public String key() {
                return key;
            }

            @Override
            public ClothV2 mesh(ClothMeshV2 mesh) {
                if (mesh == null || mesh.vertexCount() < 3 || mesh.triangleCount() < 1) {
                    throw new IllegalArgumentException("TMCGI: a cloth mesh needs at least one triangle (" + key + ")");
                }
                float[] vertices = mesh.vertexData();
                for (int i = 0; i < vertices.length; i += 6) {
                    vertices[i] /= 100.0f;
                    vertices[i + 1] /= 100.0f;
                    vertices[i + 2] /= 100.0f;
                    vertices[i + 5] /= 100.0f;
                }
                ClothImpl.this.mesh = new Shape(vertices, mesh.triangleData());
                changed();
                return this;
            }

            @Override
            public ClothV2 transform(TransformV2 transform) {
                spatial.transform(transform, false);
                return this;
            }

            @Override
            public ClothV2 at(double x, double y, double z) {
                spatial.location(x, y, z, false);
                return this;
            }

            @Override
            public ClothV2 rotation(RotatorV2 rotation) {
                spatial.rotation(rotation, false);
                return this;
            }

            @Override
            public ClothV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToEntity(entityId, rules, relative, false);
                return this;
            }

            @Override
            public ClothV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToModel(ModelStore.housing(translator, model), rules, relative, false);
                return this;
            }

            @Override
            public ClothV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToRig(RigStore.attach(translator, instance, socketOrBone), rules, relative, false);
                return this;
            }

            @Override
            public ClothV2 detach() {
                spatial.detach();
                return this;
            }

            @Override
            public ClothV2 texture(int texture) {
                ClothImpl.this.texture(texture);
                return this;
            }

            @Override
            public ClothV2 material(Material material) {
                ClothImpl.this.material(material);
                return this;
            }

            @Override
            public ClothV2 color(int argb) {
                ClothImpl.this.color(argb);
                return this;
            }

            @Override
            public ClothV2 glassThickness(float centimetres) {
                ClothImpl.this.glassThickness(centimetres / 100.0f);
                return this;
            }

            @Override
            public ClothV2 fabric(Cloth.Fabric fabric) {
                ClothImpl.this.fabric(fabric);
                return this;
            }

            @Override
            public ClothV2 density(float kgPerSquareMetre) {
                ClothImpl.this.density(kgPerSquareMetre);
                return this;
            }

            @Override
            public ClothV2 stiffness(float stretch, float bend) {
                ClothImpl.this.stiffness(stretch, bend);
                return this;
            }

            @Override
            public ClothV2 damping(float damping) {
                ClothImpl.this.damping(damping);
                return this;
            }

            @Override
            public ClothV2 drag(float drag) {
                ClothImpl.this.drag(drag);
                return this;
            }

            @Override
            public ClothV2 gravity(float scale) {
                ClothImpl.this.gravity(scale);
                return this;
            }

            @Override
            public ClothV2 wind(float x, float y, float z) {
                ClothImpl.this.wind(x / 100.0f, z / 100.0f, y / 100.0f);
                return this;
            }

            @Override
            public ClothV2 weatherWind(float scale) {
                ClothImpl.this.weatherWind(scale);
                return this;
            }

            @Override
            public ClothV2 sphere(float x, float y, float z, float radius) {
                ClothImpl.this.collider(new float[] {COLLIDER_SPHERE, x / 100.0f, y / 100.0f, z / 100.0f, x / 100.0f, y / 100.0f, z / 100.0f,
                    clamp(radius / 100.0f, 0.01f, 16.0f)});
                return this;
            }

            @Override
            public ClothV2 capsule(float x1, float y1, float z1, float x2, float y2, float z2, float radius) {
                ClothImpl.this.collider(new float[] {COLLIDER_CAPSULE, x1 / 100.0f, y1 / 100.0f, z1 / 100.0f, x2 / 100.0f, y2 / 100.0f, z2 / 100.0f,
                    clamp(radius / 100.0f, 0.01f, 16.0f)});
                return this;
            }

            @Override
            public ClothV2 clearColliders() {
                ClothImpl.this.clearColliders();
                return this;
            }

            @Override
            public ClothV2 visible(boolean visible) {
                ClothImpl.this.visible(visible);
                return this;
            }

            @Override
            public ClothV2 castShadow(boolean castShadow) {
                ClothImpl.this.castShadow(castShadow);
                return this;
            }

            @Override
            public ClothV2 reset() {
                ClothImpl.this.reset();
                return this;
            }

            @Override
            public void remove() {
                ClothImpl.this.remove();
            }
        }
    }
}
