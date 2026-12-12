package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.AttachmentRulesV2;
import dev.leon.tmcgiue.api.Material;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.MeshV2;
import dev.leon.tmcgiue.api.ModelV2;
import dev.leon.tmcgiue.api.Rig;
import dev.leon.tmcgiue.api.RigInstance;
import dev.leon.tmcgiue.api.RigInstanceV2;
import dev.leon.tmcgiue.api.RigV2;
import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.TransformV2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Predicate;

/**
 * The translators' rigs and rig instances (version free; see api.Rig). Translators change them from any thread; once per frame, on the render thread, the platform
 * calls emit: it defines the shapes of the bones' meshes when a rig changed (or the capture is a new one), and writes one entity record per shape of every shown
 * bone of every shown instance, under a stand-in entity id of the instance's own, with the bone's matrix. The renderer moves those parts; their meshes are sent once.
 *
 * <p>Part keys are (bone, layer, shape of the layer), so a bone that is hidden or shown does not move the other bones' parts.
 */
public final class RigStore {
    public static final RigStore INSTANCE = new RigStore();

    /** What the platform does for the store, besides what ModelStore needs. */
    public interface Host extends ModelStore.Host {
        /**
         * The interpolated world position (x, y, z) of an entity that TMCGI shows this frame, or null: not loaded, removed, beyond the entity range, or hidden in the
         * renderer.
         */
        double[] entityPosition(int entityId);

        /**
         * As entityPosition, with the way its body faces as a fourth value: a living entity's interpolated body yaw, otherwise its yaw (Minecraft's degrees). For
         * what is attached by the V2 rules.
         */
        double[] entityPose(int entityId);

        /** True for the camera's own entity seen from first person: its parts only cast their shadow. */
        boolean firstPersonBody(int entityId);

        /** One part with Minecraft's packed overlay (see RigInstance.overlay). */
        void part(long source, int shape, int texture, int flags, int color, int overlay, float[] matrix);
    }

    public static final int MAX_RIGS = 1024;
    public static final int MAX_INSTANCES = 4096;
    /** Record flags (see EntityCapture): translucent, emissive, shadow only, no shadow, the guide master. */
    private static final int FLAG_EMISSIVE = 2, FLAG_SHADOW_ONLY = 0x100, FLAG_NO_SHADOW = 0x200;
    /** Minecraft's packed overlay of nothing: u 0 (no white), v 10 (not hurt). */
    static final int NO_OVERLAY = 10 << 16;

    private final Map<String, RigImpl> rigs = new ConcurrentHashMap<>();
    private final Map<String, InstanceImpl> instances = new ConcurrentHashMap<>();
    private final Map<String, Integer> rigCounts = new ConcurrentHashMap<>();
    private final Map<String, Integer> instanceCounts = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<RigImpl> removedRigs = new ConcurrentLinkedQueue<>();
    private int nextObject = Integer.MIN_VALUE + 0x40000000;

    // Render thread.
    private Object token;
    private final Map<Integer, Integer> resolved = new HashMap<>();
    private final ArrayDeque<Integer> freeShapes = new ArrayDeque<>();
    private final float[] record = new float[16];
    private long frame;
    /** This frame's, for what is placed out of turn (ensurePlaced). */
    private Host frameHost;
    private Predicate<String> frameActive = t -> false;
    private final double[] camera = new double[3];
    private final Map<String, int[]> stats = new ConcurrentHashMap<>();

    private RigStore() {
    }

    /** Per translator, as of the last frame: rigs, instances, shown instances, parts written. */
    public record Stats(int rigs, int instances, int shown, int parts) {
    }

    public Stats stats(String translator) {
        int[] count = stats.get(translator);
        return new Stats(rigCounts.getOrDefault(translator, 0), instanceCounts.getOrDefault(translator, 0), count == null ? 0 : count[0], count == null ? 0 : count[1]);
    }

    public synchronized Rig rig(String translator, String key) {
        String full = translator + "\u0000" + key;
        RigImpl rig = rigs.get(full);
        if (rig == null) {
            if (rigCounts.merge(translator, 1, Integer::sum) > MAX_RIGS) {
                rigCounts.merge(translator, -1, Integer::sum);
                throw new IllegalStateException("TMCGI: translator " + translator + " has more than " + MAX_RIGS + " rigs");
            }
            rig = new RigImpl(translator, key);
            rigs.put(full, rig);
        }
        return rig;
    }

    public RigV2 rigV2(String translator, String key) {
        return ((RigImpl) rig(translator, key)).v2;
    }

    public RigInstanceV2 instanceV2(String translator, String key, RigV2 rig) {
        if (!(rig instanceof RigImpl.V2 v2)) {
            throw new IllegalArgumentException("Rig must belong to translator " + translator);
        }
        return ((InstanceImpl) instance(translator, key, v2.rig())).v2;
    }

    public synchronized RigInstance instance(String translator, String key, Rig rig) {
        if (!(rig instanceof RigImpl impl) || !impl.translator.equals(translator)) {
            throw new IllegalArgumentException("Rig must belong to translator " + translator);
        }
        if (impl.removed) {
            throw new IllegalArgumentException("Rig " + impl.key + " was removed");
        }
        String full = translator + "\u0000" + key;
        InstanceImpl instance = instances.get(full);
        if (instance == null) {
            if (instanceCounts.merge(translator, 1, Integer::sum) > MAX_INSTANCES) {
                instanceCounts.merge(translator, -1, Integer::sum);
                throw new IllegalStateException("TMCGI: translator " + translator + " has more than " + MAX_INSTANCES + " rig instances");
            }
            instance = new InstanceImpl(translator, key, impl, nextObject++);
            instances.put(full, instance);
        }
        return instance;
    }

    /**
     * What is attached to a rig instance is at: the instance, a bone, a point in the bone's space, and the socket's own matrix there (RigV2.socket; null for none:
     * it counts only for the V2 attachments, the old ones have the point alone).
     */
    record Attach(InstanceImpl instance, int bone, float x, float y, float z, float[] linear) {
    }

    /** A socket: a point in a bone's space, with its turning and scale there (a matrix without a shift, null for none). */
    private record Socket(int bone, float x, float y, float z, float[] linear) {
    }

    /** Render thread: this frame's number (goes up with every emit). */
    long frame() {
        return frame;
    }

    /** Render thread: this frame's camera (Minecraft's x, y, z). */
    double[] camera() {
        return camera;
    }

    /** Render thread: an entity's pose as this frame's records have it (see Host.entityPose), or null. */
    double[] entityPose(int entityId) {
        return frameHost == null ? null : frameHost.entityPose(entityId);
    }

    boolean firstPersonBody(int entityId) {
        return frameHost != null && frameHost.firstPersonBody(entityId);
    }

    /** The stand-in entity id of a translator's rig instance in the renderer. */
    static int objectId(String translator, RigInstance instance) {
        if (!(instance instanceof InstanceImpl impl) || !impl.translator.equals(translator)) {
            throw new IllegalArgumentException("Rig instance must belong to translator " + translator);
        }
        return impl.object;
    }

    /** A light's attachment to a socket or bone of a translator's instance. */
    static Attach attach(String translator, RigInstance instance, String socketOrBone, double dx, double dy, double dz) {
        if (!(instance instanceof InstanceImpl impl) || !impl.translator.equals(translator)) {
            throw new IllegalArgumentException("Rig instance must belong to translator " + translator);
        }
        Socket socket = impl.rig.socket(socketOrBone);
        if (socket == null) {
            throw new IllegalArgumentException("Rig " + impl.rig.key + " has no socket or bone named " + socketOrBone);
        }
        return new Attach(impl, socket.bone, (float) (socket.x + dx), (float) (socket.y + dy), (float) (socket.z + dz), socket.linear);
    }

    /** An attachment to a socket or bone through the V2 handles. */
    static Attach attach(String translator, RigInstanceV2 instance, String socketOrBone) {
        if (!(instance instanceof InstanceImpl.V2 v2)) {
            throw new IllegalArgumentException("Rig instance must belong to translator " + translator);
        }
        return attach(translator, v2.instance(), socketOrBone, 0, 0, 0);
    }

    /**
     * Render thread, from emit on: the whole world transform of an attachment's bone (and socket) in this frame, or null when the instance is not shown. A hidden
     * bone still has one.
     */
    Xf bone(Attach attach) {
        InstanceImpl instance = attach.instance;
        if (!ensurePlaced(instance) || attach.bone >= instance.finalCount) {
            return null;
        }
        float[] at = attach.linear == null ? new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1} : attach.linear.clone();
        at[12] = attach.x;
        at[13] = attach.y;
        at[14] = attach.z;
        float[] out = new float[16];
        multiply(instance.finals, attach.bone * 16, at, 0, out, 0);
        return Xf.fromMatrix(out, 0, instance.anchorX, instance.anchorY, instance.anchorZ);
    }

    /**
     * Render thread, from emit on: places the instance for this frame if it is not yet (another one or a model that it carries may be asked for first); false when it
     * is not shown.
     */
    private boolean ensurePlaced(InstanceImpl instance) {
        if (instance.triedFrame == frame) {
            return instance.shownFrame == frame;
        }
        RigImpl rig = instance.rig;
        if (frameHost == null || instance.removed || rig.removed || !instance.visible || !frameActive.test(instance.translator)) {
            return false;
        }
        Spatial.State at = instance.spatial.state;
        double ax = at.x(), ay = at.y(), az = at.z();
        float[] root = at.matrix();
        int entity = at.binding().entity();
        boolean body = false;
        if (at.late()) {
            Xf world = instance.spatial.world(this::entityPose, true);
            if (world == null) {
                instance.triedFrame = frame;
                return false;
            }
            ax = world.mcX();
            ay = world.mcY();
            az = world.mcZ();
            root = world.linear();
            body = instance.spatial.shadowOnly();
        } else if (entity != -1) {
            double[] pose = frameHost.entityPosition(entity);
            if (pose == null) {
                instance.triedFrame = frame;
                return false;
            }
            ax += pose[0];
            ay += pose[1];
            az += pose[2];
            body = frameHost.firstPersonBody(entity);
        }
        instance.triedFrame = frame;
        if (rig.built == null || rig.builtVersion != rig.version) {
            build(frameHost, rig);
        }
        instance.shadowOnly = body;
        instance.place(rig.built.parents, root, ax, ay, az);
        instance.shownFrame = frame;
        return true;
    }

    /**
     * Render thread, after emit: the matrix of an attachment's point in this frame (the bone's final matrix moved to the point, times offset; column major,
     * relative to the camera) into out. False when the instance is not shown in this frame or the bone is hidden.
     */
    boolean placement(Attach attach, float[] offset, double cameraX, double cameraY, double cameraZ, float[] out) {
        InstanceImpl instance = attach.instance;
        int bone = attach.bone;
        ensurePlaced(instance);
        if (instance.removed || instance.shownFrame != frame || instance.finals == null || bone >= instance.finalCount) {
            return false;
        }
        Pose pose = instance.placedPose;
        if (instance.hiddenByChain[bone] || (bone < pose.bones && pose.hidden[bone])) {
            return false;
        }
        float[] at = new float[16];
        at[0] = at[5] = at[10] = at[15] = 1.0f;
        at[12] = attach.x;
        at[13] = attach.y;
        at[14] = attach.z;
        float[] point = new float[16];
        multiply(instance.finals, bone * 16, at, 0, point, 0);
        if (offset != null) {
            multiply(point, 0, offset, 0, out, 0);
        } else {
            System.arraycopy(point, 0, out, 0, 16);
        }
        out[12] += (float) (instance.anchorX - cameraX);
        out[13] += (float) (instance.anchorY - cameraY);
        out[14] += (float) (instance.anchorZ - cameraZ);
        return true;
    }

    /** Render thread, after emit: whether the attachment's instance is the camera's own entity in first person this frame (it casts only its shadow). */
    boolean shadowOnly(Attach attach) {
        return attach.instance.shadowOnly;
    }

    /** Render thread, after emit: the world position of an attachment's point in this frame, or null when its instance is not shown. */
    double[] point(Attach attach) {
        InstanceImpl instance = attach.instance;
        if (instance.shownFrame != frame || instance.finals == null || attach.bone >= instance.finalCount) {
            return null;
        }
        float[] m = instance.finals;
        int o = attach.bone * 16;
        double x = m[o] * attach.x + m[o + 4] * attach.y + m[o + 8] * attach.z + m[o + 12];
        double y = m[o + 1] * attach.x + m[o + 5] * attach.y + m[o + 9] * attach.z + m[o + 13];
        double z = m[o + 2] * attach.x + m[o + 6] * attach.y + m[o + 10] * attach.z + m[o + 14];
        return new double[]{instance.anchorX + x, instance.anchorY + y, instance.anchorZ + z};
    }

    /**
     * Render thread, once per frame: brings the renderer up to date and writes the records of the shown instances whose translator is active. captureToken: the
     * platform's capture; when it is a new one, every shape is defined again.
     */
    public void emit(Host host, Object captureToken, double cameraX, double cameraY, double cameraZ, Predicate<String> active) {
        frame++;
        frameHost = host;
        frameActive = active;
        camera[0] = cameraX;
        camera[1] = cameraY;
        camera[2] = cameraZ;
        boolean newCapture = captureToken != token;
        if (newCapture) {
            token = captureToken;
            resolved.clear();
            freeShapes.clear();
            for (RigImpl rig : rigs.values()) {
                rig.built = null;
            }
        }
        for (RigImpl gone; (gone = removedRigs.poll()) != null; ) {
            if (!newCapture) {
                release(gone.built);
            }
            gone.built = null;
        }
        Map<String, int[]> counting = new HashMap<>();
        if (instances.isEmpty()) {
            stats.clear();
            return;
        }
        for (InstanceImpl instance : instances.values()) {
            RigImpl rig = instance.rig;
            if (!ensurePlaced(instance)) {
                continue;
            }
            Built built = rig.built;
            boolean body = instance.shadowOnly;
            int[] count = counting.computeIfAbsent(instance.translator, k -> new int[2]);
            count[0]++;
            Pose pose = instance.placedPose;
            int[] textures = instance.textures;
            Boolean shadowOverride = instance.shadowOverride;
            float tx = (float) (instance.anchorX - cameraX), ty = (float) (instance.anchorY - cameraY), tz = (float) (instance.anchorZ - cameraZ);
            host.beginObject(instance.object);
            for (int bone = 0; bone < Math.min(built.boneCount, instance.finalCount); bone++) {
                if (instance.hiddenByChain[bone] || (bone < pose.bones && pose.hidden[bone])) {
                    continue;
                }
                System.arraycopy(instance.finals, bone * 16, record, 0, 16);
                record[12] += tx;
                record[13] += ty;
                record[14] += tz;
                boolean shadow = shadowOverride != null ? shadowOverride : instance.lightsOn(bone) == 0;
                for (int layer = 0; layer < Rig.MAX_LAYERS; layer++) {
                    MeshShapes.Built shapes = built.shapes[bone][layer];
                    if (shapes == null) {
                        continue;
                    }
                    int flags = rig.layerFlags(layer, shadow) | (body ? FLAG_SHADOW_ONLY : 0);
                    int override = textures[layer] >= 0 ? resolve(host, textures[layer]) : -1;
                    for (int i = 0; i < shapes.shapes().length; i++) {
                        boolean line = shapes.lines()[i];
                        int texture = line || shapes.untextured()[i] ? -1 : override >= 0 ? override : shapes.textures()[i];
                        if (texture < 0 && !line && !shapes.untextured()[i]) {
                            continue;
                        }
                        // Lines: translucent, no shadow, the line master, 2 pixels wide.
                        int partFlags = line ? 1 | FLAG_NO_SHADOW | ModelStore.FLAG_LINE | (8 << 16) : flags;
                        long source = ((long) bone << 24) | ((long) layer << 20) | i;
                        host.part(source, shapes.shapes()[i], texture, partFlags, instance.color, instance.overlay, record);
                        count[1]++;
                    }
                }
            }
        }
        stats.clear();
        stats.putAll(counting);
    }

    private int resolve(ModelStore.Host host, int handle) {
        Integer id = resolved.get(handle);
        if (id == null) {
            String name = ModelStore.INSTANCE.textureName(handle);
            id = name == null ? -1 : host.texture(name);
            resolved.put(handle, id);
        }
        return id;
    }

    private void release(Built built) {
        if (built == null) {
            return;
        }
        for (MeshShapes.Built[] layers : built.shapes) {
            for (MeshShapes.Built shapes : layers) {
                if (shapes != null) {
                    for (int shape : shapes.shapes()) {
                        freeShapes.add(shape);
                    }
                }
            }
        }
    }

    /** Defines the shapes of every bone's meshes of a rig again (its old shape ids first). */
    private void build(ModelStore.Host host, RigImpl rig) {
        RigImpl.Snapshot snapshot = rig.snapshot();
        ArrayDeque<Integer> reuse = new ArrayDeque<>();
        if (rig.built != null) {
            for (MeshShapes.Built[] layers : rig.built.shapes) {
                for (MeshShapes.Built shapes : layers) {
                    if (shapes != null) {
                        for (int shape : shapes.shapes()) {
                            reuse.add(shape);
                        }
                    }
                }
            }
        }
        int bones = snapshot.parents.length;
        MeshShapes.Built[][] shapes = new MeshShapes.Built[bones][Rig.MAX_LAYERS];
        for (int bone = 0; bone < bones; bone++) {
            for (int layer = 0; layer < Rig.MAX_LAYERS; layer++) {
                Mesh mesh = snapshot.meshes[bone][layer];
                if (mesh != null && (mesh.quadCount() > 0 || mesh.lineCount() > 0)) {
                    shapes[bone][layer] = MeshShapes.build(host, mesh, handle -> resolve(host, handle), () -> {
                        Integer existing = reuse.poll();
                        if (existing == null) {
                            existing = freeShapes.poll();
                        }
                        return existing == null ? -1 : existing;
                    });
                }
            }
        }
        freeShapes.addAll(reuse);
        rig.built = new Built(bones, snapshot.parents, snapshot.pivots, shapes);
        rig.builtVersion = snapshot.version;
    }

    /** A rig's shapes as the renderer has them (render thread). */
    private record Built(int boneCount, int[] parents, float[] pivots, MeshShapes.Built[][] shapes) {
    }

    /** A committed pose: per bone a mode (0 rest, 1 local, 2 model space), a matrix, hidden, children hidden. */
    static final class Pose {
        static final Pose EMPTY = new Pose(0);
        final int bones;
        final byte[] mode;
        final float[] matrices;
        final boolean[] hidden;
        final boolean[] childrenHidden;

        Pose(int bones) {
            this.bones = bones;
            this.mode = new byte[bones];
            this.matrices = new float[bones * 16];
            this.hidden = new boolean[bones];
            this.childrenHidden = new boolean[bones];
        }

        Pose copy(int size) {
            Pose copy = new Pose(Math.max(size, bones));
            System.arraycopy(mode, 0, copy.mode, 0, bones);
            System.arraycopy(matrices, 0, copy.matrices, 0, bones * 16);
            System.arraycopy(hidden, 0, copy.hidden, 0, bones);
            System.arraycopy(childrenHidden, 0, copy.childrenHidden, 0, bones);
            return copy;
        }
    }

    final class RigImpl implements Rig {
        final String translator;
        final String key;
        volatile boolean removed;
        volatile int version;
        private final List<String> names = new ArrayList<>();
        private final List<Integer> parents = new ArrayList<>();
        private final List<float[]> pivots = new ArrayList<>();
        private final List<Mesh[]> meshes = new ArrayList<>();
        private final Map<String, Socket> sockets = new HashMap<>();
        final V2 v2 = new V2();
        private final Material[] materials = {Material.OPAQUE, Material.OPAQUE, Material.OPAQUE, Material.OPAQUE};
        private final boolean[] emissive = new boolean[MAX_LAYERS];
        // Render thread.
        Built built;
        int builtVersion = -1;

        RigImpl(String translator, String key) {
            this.translator = translator;
            this.key = key;
        }

        record Snapshot(int version, int[] parents, float[] pivots, Mesh[][] meshes) {
        }

        synchronized Snapshot snapshot() {
            int bones = parents.size();
            int[] parentArray = new int[bones];
            float[] pivotArray = new float[bones * 3];
            Mesh[][] meshArray = new Mesh[bones][];
            for (int i = 0; i < bones; i++) {
                parentArray[i] = parents.get(i);
                System.arraycopy(pivots.get(i), 0, pivotArray, i * 3, 3);
                meshArray[i] = meshes.get(i).clone();
            }
            return new Snapshot(version, parentArray, pivotArray, meshArray);
        }

        /** The record flags of a layer: the guide master or opaque (with or without a shadow), emissive. */
        synchronized int layerFlags(int layer, boolean shadow) {
            int flags = materials[layer] == Material.GUIDE ? 1 | FLAG_NO_SHADOW | 0x1000
                : materials[layer] == Material.GLASS ? 1 | ModelStore.FLAG_GLASS | ModelStore.glassBits(ModelStore.GLASS_THICKNESS) | (shadow ? 0 : FLAG_NO_SHADOW)
                : shadow ? 0 : FLAG_NO_SHADOW;
            return emissive[layer] ? flags | FLAG_EMISSIVE : flags;
        }

        /** A socket, else a bone's origin; null when there is neither. */
        synchronized Socket socket(String name) {
            Socket socket = sockets.get(name);
            if (socket != null) {
                return socket;
            }
            int bone = names.indexOf(name);
            return bone < 0 ? null : new Socket(bone, 0, 0, 0, null);
        }

        synchronized float[] snapshotPivot(int bone) {
            return pivots.get(bone).clone();
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public synchronized int bone(String name, int parent) {
            int existing = names.indexOf(name);
            if (existing >= 0) {
                return existing;
            }
            if (parent != -1 && (parent < 0 || parent >= names.size())) {
                throw new IllegalArgumentException("Rig " + key + ": no bone " + parent + " to be the parent of " + name);
            }
            if (names.size() >= MAX_BONES) {
                throw new IllegalStateException("Rig " + key + " has more than " + MAX_BONES + " bones");
            }
            names.add(name);
            parents.add(parent);
            pivots.add(new float[3]);
            meshes.add(new Mesh[MAX_LAYERS]);
            version++;
            return names.size() - 1;
        }

        @Override
        public synchronized int boneIndex(String name) {
            return names.indexOf(name);
        }

        @Override
        public synchronized int boneCount() {
            return names.size();
        }

        private void checkBone(int bone) {
            if (bone < 0 || bone >= names.size()) {
                throw new IllegalArgumentException("Rig " + key + " has no bone " + bone);
            }
        }

        private static void checkLayer(int layer) {
            if (layer < 0 || layer >= MAX_LAYERS) {
                throw new IllegalArgumentException("A layer is 0 to " + (MAX_LAYERS - 1) + ", not " + layer);
            }
        }

        @Override
        public synchronized Rig pivot(int bone, float x, float y, float z) {
            checkBone(bone);
            pivots.set(bone, new float[]{x, y, z});
            version++;
            return this;
        }

        @Override
        public synchronized Rig mesh(int bone, int layer, Mesh mesh) {
            checkBone(bone);
            checkLayer(layer);
            meshes.get(bone)[layer] = mesh;
            version++;
            return this;
        }

        @Override
        public synchronized Rig layer(int layer, Material material, boolean emissive) {
            checkLayer(layer);
            materials[layer] = material == null ? Material.OPAQUE : material;
            this.emissive[layer] = emissive;
            return this;
        }

        @Override
        public synchronized Rig socket(String name, int bone, float x, float y, float z) {
            checkBone(bone);
            sockets.put(name, new Socket(bone, x, y, z, null));
            return this;
        }

        @Override
        public void remove() {
            synchronized (RigStore.this) {
                if (removed) {
                    return;
                }
                removed = true;
                rigs.remove(translator + "\u0000" + key, this);
                rigCounts.merge(translator, -1, Integer::sum);
                for (InstanceImpl instance : List.copyOf(instances.values())) {
                    if (instance.rig == this) {
                        instance.remove();
                    }
                }
                removedRigs.add(this);
            }
        }

        /** The same rig in Unreal's axes and centimetres. */
        final class V2 implements RigV2 {
            RigImpl rig() {
                return RigImpl.this;
            }

            @Override
            public String key() {
                return key;
            }

            @Override
            public int bone(String name, int parent) {
                return RigImpl.this.bone(name, parent);
            }

            @Override
            public int boneIndex(String name) {
                return RigImpl.this.boneIndex(name);
            }

            @Override
            public int boneCount() {
                return RigImpl.this.boneCount();
            }

            @Override
            public RigV2 pivot(int bone, float x, float y, float z) {
                RigImpl.this.pivot(bone, x / 100.0f, z / 100.0f, y / 100.0f);
                return this;
            }

            @Override
            public RigV2 mesh(int bone, int layer, MeshV2 mesh) {
                RigImpl.this.mesh(bone, layer, MeshShapes.fromV2(mesh));
                return this;
            }

            @Override
            public RigV2 layer(int layer, Material material, boolean emissive) {
                RigImpl.this.layer(layer, material, emissive);
                return this;
            }

            @Override
            public RigV2 socket(String name, int bone, TransformV2 transform) {
                Xf at = transform == null ? Xf.IDENTITY : Xf.of(transform);
                synchronized (RigImpl.this) {
                    checkBone(bone);
                    sockets.put(name, new Socket(bone, (float) at.mcX(), (float) at.mcY(), (float) at.mcZ(), at.linear()));
                }
                return this;
            }

            @Override
            public void remove() {
                RigImpl.this.remove();
            }
        }
    }

    final class InstanceImpl implements RigInstance {
        final String translator;
        final String key;
        final RigImpl rig;
        final int object;
        volatile boolean removed;
        final V2 v2 = new V2();
        /** Its place, matrix and attachment. The old rules (an entity only) are in ensurePlaced. */
        final Spatial spatial;
        volatile int[] textures = {-1, -1, -1, -1};
        volatile int color = 0xFFFFFFFF;
        volatile int overlay = NO_OVERLAY;
        volatile Boolean shadowOverride;
        volatile boolean visible = true;
        volatile Pose committed = Pose.EMPTY;
        private Pose staged = new Pose(0);
        private int[] lights = new int[0];
        private boolean warned;
        // Render thread.
        long shownFrame = -1;
        /** The frame it was last placed in, or found not to be shown. */
        long triedFrame = -1;
        double anchorX;
        double anchorY;
        double anchorZ;
        float[] finals;
        int finalCount;
        boolean[] hiddenByChain = new boolean[0];
        Pose placedPose = Pose.EMPTY;
        boolean shadowOnly;

        InstanceImpl(String translator, String key, RigImpl rig, int object) {
            this.translator = translator;
            this.key = key;
            this.rig = rig;
            this.object = object;
            this.spatial = new Spatial("rig instance of translator " + translator + ": " + key, RotatorV2.ZERO, (state, poses) -> {
                // The old attachment: the entity's place, the offset, then the matrix.
                double[] pose = poses.apply(state.binding().entity());
                if (pose == null) {
                    return null;
                }
                Xf local = state.local();
                return local.withLocation(pose[0] + local.x(), pose[2] + local.y(), pose[1] + local.z());
            });
        }

        /** Render thread: every bone's final matrix relative to the anchor (into finals), and which bones a hidden ancestor hides. */
        void place(int[] parents, float[] root, double ax, double ay, double az) {
            anchorX = ax;
            anchorY = ay;
            anchorZ = az;
            int bones = parents.length;
            if (finals == null || finals.length < bones * 16) {
                finals = new float[bones * 16];
                hiddenByChain = new boolean[bones];
            }
            finalCount = bones;
            Pose pose = committed;
            placedPose = pose;
            for (int bone = 0; bone < bones; bone++) {
                int parent = parents[bone];
                byte mode = bone < pose.bones ? pose.mode[bone] : 0;
                hiddenByChain[bone] = parent >= 0 && (hiddenByChain[parent] || (parent < pose.bones && pose.childrenHidden[parent]));
                float[] base;
                int baseOffset;
                if (mode == 2 || parent < 0) {
                    base = root;
                    baseOffset = 0;
                } else {
                    base = finals;
                    baseOffset = parent * 16;
                }
                if (mode == 0) {
                    copyOrIdentity(base, baseOffset, finals, bone * 16);
                } else {
                    multiply(base, baseOffset, pose.matrices, bone * 16, finals, bone * 16);
                }
            }
        }

        synchronized int lightsOn(int bone) {
            return bone < lights.length ? lights[bone] : 0;
        }

        synchronized void changeLights(int bone, int delta) {
            if (bone >= lights.length) {
                lights = Arrays.copyOf(lights, bone + 1);
            }
            lights[bone] += delta;
            warnIfTrapped();
        }

        private void warnIfTrapped() {
            if (!warned && Boolean.TRUE.equals(shadowOverride) && Arrays.stream(lights).anyMatch(n -> n > 0)) {
                warned = true;
                Log.LOGGER.warn("[TMCGI API] event=light_housing_shadow translator={} rig_instance={} (a bone that casts shadows can trap its light)", translator, key);
            }
        }

        private void stage(int bone) {
            if (bone < 0 || bone >= rig.boneCount()) {
                throw new IllegalArgumentException("Rig " + rig.key + " has no bone " + bone);
            }
            if (bone >= staged.bones) {
                staged = staged.copy(rig.boneCount());
            }
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public Rig rig() {
            return rig;
        }

        @Override
        public RigInstance attachToEntity(int entityId) {
            spatial.bind(Spatial.Binding.entity(entityId, 0, 0, 0));
            return this;
        }

        @Override
        public RigInstance at(double x, double y, double z) {
            spatial.at(x, y, z);
            return this;
        }

        @Override
        public RigInstance transform(float[] matrix) {
            if (matrix != null && matrix.length < 16) {
                throw new IllegalArgumentException("A matrix is 16 floats (column major)");
            }
            spatial.matrix(matrix == null ? null : matrix.clone());
            return this;
        }

        @Override
        public RigInstance texture(int layer, int texture) {
            RigImpl.checkLayer(layer);
            int[] next = textures.clone();
            next[layer] = texture;
            textures = next;
            return this;
        }

        @Override
        public RigInstance color(int argb) {
            color = argb;
            return this;
        }

        @Override
        public RigInstance overlay(float whiteFlash, boolean hurt) {
            float white = Float.isNaN(whiteFlash) ? 0.0f : Math.max(0.0f, Math.min(1.0f, whiteFlash));
            overlay = (int) (white * 15.0f) | ((hurt ? 3 : 10) << 16);
            return this;
        }

        @Override
        public synchronized RigInstance castShadow(boolean castShadow) {
            shadowOverride = castShadow;
            warnIfTrapped();
            return this;
        }

        @Override
        public RigInstance visible(boolean visible) {
            this.visible = visible;
            return this;
        }

        @Override
        public synchronized RigInstance pose(int bone, float[] matrix) {
            if (matrix == null || matrix.length < 16) {
                throw new IllegalArgumentException("A matrix is 16 floats (column major)");
            }
            stage(bone);
            staged.mode[bone] = 1;
            System.arraycopy(matrix, 0, staged.matrices, bone * 16, 16);
            return this;
        }

        @Override
        public synchronized RigInstance pose(int bone, float tx, float ty, float tz, float rx, float ry, float rz, float sx, float sy, float sz) {
            stage(bone);
            float[] pivot = rig.snapshotPivot(bone);
            staged.mode[bone] = 1;
            trs(pivot, tx, ty, tz, rx, ry, rz, sx, sy, sz, staged.matrices, bone * 16);
            return this;
        }

        @Override
        public synchronized RigInstance poseModel(int bone, float[] matrix) {
            if (matrix == null || matrix.length < 16) {
                throw new IllegalArgumentException("A matrix is 16 floats (column major)");
            }
            stage(bone);
            staged.mode[bone] = 2;
            System.arraycopy(matrix, 0, staged.matrices, bone * 16, 16);
            return this;
        }

        @Override
        public synchronized RigInstance hidden(int bone, boolean hidden) {
            stage(bone);
            staged.hidden[bone] = hidden;
            return this;
        }

        @Override
        public synchronized RigInstance childrenHidden(int bone, boolean hidden) {
            stage(bone);
            staged.childrenHidden[bone] = hidden;
            return this;
        }

        @Override
        public synchronized RigInstance commit() {
            committed = staged.copy(staged.bones);
            return this;
        }

        @Override
        public void remove() {
            synchronized (RigStore.this) {
                if (removed) {
                    return;
                }
                removed = true;
                if (instances.remove(translator + "\u0000" + key, this)) {
                    instanceCounts.merge(translator, -1, Integer::sum);
                }
            }
        }

        /** The same instance in Unreal's axes and centimetres. */
        final class V2 implements RigInstanceV2 {
            InstanceImpl instance() {
                return InstanceImpl.this;
            }

            @Override
            public String key() {
                return key;
            }

            @Override
            public RigV2 rig() {
                return rig.v2;
            }

            @Override
            public RigInstanceV2 transform(TransformV2 transform) {
                spatial.transform(transform, true);
                return this;
            }

            @Override
            public RigInstanceV2 at(double x, double y, double z) {
                spatial.location(x, y, z, true);
                return this;
            }

            @Override
            public RigInstanceV2 rotation(RotatorV2 rotation) {
                spatial.rotation(rotation, true);
                return this;
            }

            @Override
            public RigInstanceV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToEntity(entityId, rules, relative, true);
                return this;
            }

            @Override
            public RigInstanceV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToModel(ModelStore.housing(translator, model), rules, relative, true);
                return this;
            }

            @Override
            public RigInstanceV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToRig(attach(translator, instance, socketOrBone), rules, relative, true);
                return this;
            }

            @Override
            public RigInstanceV2 detach() {
                spatial.detach();
                return this;
            }

            @Override
            public RigInstanceV2 texture(int layer, int texture) {
                InstanceImpl.this.texture(layer, texture);
                return this;
            }

            @Override
            public RigInstanceV2 color(int argb) {
                InstanceImpl.this.color(argb);
                return this;
            }

            @Override
            public RigInstanceV2 overlay(float whiteFlash, boolean hurt) {
                InstanceImpl.this.overlay(whiteFlash, hurt);
                return this;
            }

            @Override
            public RigInstanceV2 castShadow(boolean castShadow) {
                InstanceImpl.this.castShadow(castShadow);
                return this;
            }

            @Override
            public RigInstanceV2 visible(boolean visible) {
                InstanceImpl.this.visible(visible);
                return this;
            }

            @Override
            public RigInstanceV2 pose(int bone, TransformV2 pose) {
                Xf at = Xf.of(pose);
                synchronized (InstanceImpl.this) {
                    stage(bone);
                    // T(pivot + t) · R · S · T(-pivot): about the bone's pivot, as the old handle's.
                    float[] p = rig.snapshotPivot(bone);
                    float[] m = at.toMatrix(0, 0, 0);
                    for (int row = 0; row < 3; row++) {
                        m[12 + row] += p[row] - (m[row] * p[0] + m[4 + row] * p[1] + m[8 + row] * p[2]);
                    }
                    InstanceImpl.this.pose(bone, m);
                }
                return this;
            }

            @Override
            public RigInstanceV2 poseModel(int bone, TransformV2 pose) {
                InstanceImpl.this.poseModel(bone, Xf.of(pose).toMatrix(0, 0, 0));
                return this;
            }

            @Override
            public RigInstanceV2 hidden(int bone, boolean hidden) {
                InstanceImpl.this.hidden(bone, hidden);
                return this;
            }

            @Override
            public RigInstanceV2 childrenHidden(int bone, boolean hidden) {
                InstanceImpl.this.childrenHidden(bone, hidden);
                return this;
            }

            @Override
            public RigInstanceV2 commit() {
                InstanceImpl.this.commit();
                return this;
            }

            @Override
            public void remove() {
                InstanceImpl.this.remove();
            }
        }
    }

    // Matrices: column major float[16], affine (the last row is 0 0 0 1).

    private static void copyOrIdentity(float[] from, int fromOffset, float[] to, int toOffset) {
        if (from == null) {
            Arrays.fill(to, toOffset, toOffset + 16, 0.0f);
            to[toOffset] = to[toOffset + 5] = to[toOffset + 10] = to[toOffset + 15] = 1.0f;
        } else {
            System.arraycopy(from, fromOffset, to, toOffset, 16);
            to[toOffset + 3] = to[toOffset + 7] = to[toOffset + 11] = 0.0f;
            to[toOffset + 15] = 1.0f;
        }
    }

    /** out = a × b (a null: the identity). out may not overlap b; it may be a's own place only when a is null. */
    static void multiply(float[] a, int ao, float[] b, int bo, float[] out, int oo) {
        if (a == null) {
            copyOrIdentity(b, bo, out, oo);
            return;
        }
        for (int col = 0; col < 4; col++) {
            float b0 = b[bo + col * 4], b1 = b[bo + col * 4 + 1], b2 = b[bo + col * 4 + 2], b3 = col == 3 ? 1.0f : 0.0f;
            for (int row = 0; row < 3; row++) {
                out[oo + col * 4 + row] = a[ao + row] * b0 + a[ao + 4 + row] * b1 + a[ao + 8 + row] * b2 + a[ao + 12 + row] * b3;
            }
            out[oo + col * 4 + 3] = col == 3 ? 1.0f : 0.0f;
        }
    }

    /** T(pivot + t) · Rz · Ry · Rx · S · T(-pivot), into out at offset. */
    static void trs(float[] pivot, float tx, float ty, float tz, float rx, float ry, float rz, float sx, float sy, float sz, float[] out, int o) {
        double cx = Math.cos(rx), snx = Math.sin(rx), cy = Math.cos(ry), sny = Math.sin(ry), cz = Math.cos(rz), snz = Math.sin(rz);
        // R = Rz · Ry · Rx, row r column c.
        double r00 = cz * cy, r01 = cz * sny * snx - snz * cx, r02 = cz * sny * cx + snz * snx;
        double r10 = snz * cy, r11 = snz * sny * snx + cz * cx, r12 = snz * sny * cx - cz * snx;
        double r20 = -sny, r21 = cy * snx, r22 = cy * cx;
        double[][] m = {{r00 * sx, r01 * sy, r02 * sz}, {r10 * sx, r11 * sy, r12 * sz}, {r20 * sx, r21 * sy, r22 * sz}};
        float px = pivot[0], py = pivot[1], pz = pivot[2];
        for (int col = 0; col < 3; col++) {
            for (int row = 0; row < 3; row++) {
                out[o + col * 4 + row] = (float) m[row][col];
            }
            out[o + col * 4 + 3] = 0.0f;
        }
        for (int row = 0; row < 3; row++) {
            double moved = m[row][0] * px + m[row][1] * py + m[row][2] * pz;
            double p = row == 0 ? px + tx : row == 1 ? py + ty : pz + tz;
            out[o + 12 + row] = (float) (p - moved);
        }
        out[o + 15] = 1.0f;
    }
}
