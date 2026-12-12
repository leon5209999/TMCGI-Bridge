package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.AttachmentRulesV2;
import dev.leon.tmcgiue.api.Material;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.MeshV2;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.ModelV2;
import dev.leon.tmcgiue.api.RigInstance;
import dev.leon.tmcgiue.api.RigInstanceV2;
import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.TransformV2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * The translators' models and texture names (version free). Translators change them from any thread; once per frame, on the render thread, the platform calls emit,
 * which defines the shapes that changed and writes one entity record per texture group of every shown model (into the entity frame, as parts of a stand-in entity).
 *
 * <p>Texture handles are stable for the whole session; what they stand for in the renderer (a texture id of the platform's capture) is looked up again whenever the
 * capture is a new one (a new connection), as are the shapes.
 */
public final class ModelStore {
    public static final ModelStore INSTANCE = new ModelStore();

    /** What the platform does for the store. */
    public interface Host {
        /** The renderer's texture id of a texture name (a sprite or a texture file), or -1 when there is none. Render thread. */
        int texture(String name);

        /** How many frames the texture's image holds one above the other (its uv are of the first). */
        int frames(int texture);

        /**
         * Defines a shape (see MeshCache.Host): a new id when existing is negative, else that shape is replaced. colors: four ARGB per quad when shapeFlags has
         * SHAPE_COLORS, else null. shapeFlags: SHAPE_COLORS, SHAPE_LINES (each quad is a line segment, see ModelStore.build).
         */
        int defineShape(int existing, int quads, float[] data, int[] colors, int shapeFlags, float cx, float cy, float cz);

        /** The parts that follow belong to this stand-in entity. */
        void beginObject(int id);

        /** One part: shape, texture, flags, ARGB colour, matrix (column major 4 x 4, camera relative). */
        void part(long source, int shape, int texture, int flags, int color, float[] matrix);
    }

    /** Shape flags (the CUBE frame's extension byte): the quads have a colour per corner; the quads are line segments. */
    public static final int SHAPE_COLORS = 1, SHAPE_LINES = 2;
    /** Record flags of a line part: the line master, seen through everything; the width in quarter pixels is in bits 16 to 23. */
    public static final int FLAG_LINE = 0x2000, FLAG_THROUGH = 0x4000;
    /** Record flag: the glass master (API v3 Material.GLASS), the thickness in sixteenths of a block in bits 16 to 23 (see glassBits). */
    public static final int FLAG_GLASS = 0x8000;
    /** A pane's thickness, the default of Material.GLASS. */
    public static final float GLASS_THICKNESS = 2.0f / 16.0f;

    /** The thickness (blocks) of the glass's slab in the record flags' bits 16 to 23 (sixteenths, 0 to 255). */
    public static int glassBits(float blocks) {
        float clamped = Float.isFinite(blocks) ? Math.max(0.0f, Math.min(blocks, 255.0f / 16.0f)) : GLASS_THICKNESS;
        return Math.round(clamped * 16.0f) << 16;
    }
    /** Per translator, refreshed by every emit: shown models, parts (components in the renderer), quads and lines in them. */
    public record Stats(int models, int shown, int parts, long quads) {
    }

    private final Map<String, int[]> stats = new ConcurrentHashMap<>();

    /** At most this many models per translator. */
    public static final int MAX_MODELS = 65536;

    private final List<String> textureNames = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> textureHandles = new ConcurrentHashMap<>();
    private final Map<String, ModelImpl> models = new ConcurrentHashMap<>();
    private final Map<String, Integer> modelCounts = new ConcurrentHashMap<>();
    private int nextObject = Integer.MIN_VALUE + 1024;

    private Object token;
    private final Map<Integer, Integer> resolved = new HashMap<>();
    private final ArrayDeque<Integer> freeShapes = new ArrayDeque<>();
    private final float[] matrix = new float[16];
    private final float[] placedMatrix = new float[16];

    /** out = a * b, column major 4 x 4 (b is applied first). */
    static void multiply(float[] a, float[] b, float[] out) {
        for (int column = 0; column < 4; column++) {
            for (int row = 0; row < 4; row++) {
                out[column * 4 + row] = a[row] * b[column * 4] + a[4 + row] * b[column * 4 + 1] + a[8 + row] * b[column * 4 + 2] + a[12 + row] * b[column * 4 + 3];
            }
        }
    }

    private ModelStore() {
    }

    /** A stable handle for a texture name. */
    public int texture(String name) {
        return textureHandles.computeIfAbsent(name, n -> {
            textureNames.add(n);
            return textureNames.size() - 1;
        });
    }

    /** Translators' surfaces (Translator.texture(key, Surface)) by their texture name; replaced ones are queued for the platform to pack again. */
    private final Map<String, dev.leon.tmcgiue.api.Surface> surfaces = new ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentLinkedQueue<String> changedSurfaces = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** A stable handle for a translator's surface under its key; a surface given again under the same key replaces it (the handle stays). */
    public int surface(String translator, String key, dev.leon.tmcgiue.api.Surface surface) {
        if (key == null || surface == null) {
            throw new IllegalArgumentException("A surface needs a key and a surface");
        }
        String name = SURFACE_PREFIX + translator + "/" + key;
        surfaces.put(name, surface.copy());
        changedSurfaces.add(name);
        return texture(name);
    }

    /** Texture names of translators' surfaces start with this (not a resource name: it has no colon before the slash). */
    public static final String SURFACE_PREFIX = "tmcgi-surface\u0000";

    /** The surface a texture name stands for, or null when it is a resource name. */
    public dev.leon.tmcgiue.api.Surface surfaceOf(String name) {
        return name.startsWith(SURFACE_PREFIX) ? surfaces.get(name) : null;
    }

    /** A surface given again since the last call (its texture is to be packed again), or null. Render thread. */
    public String pollChangedSurface() {
        return changedSurfaces.poll();
    }

    /** The same model's V2 handle. */
    public ModelV2 modelV2(String translator, String key) {
        return ((ModelImpl) model(translator, key)).v2;
    }

    /** The model of a translator's key, made when new. */
    public synchronized Model model(String translator, String key) {
        String full = translator + "\u0000" + key;
        ModelImpl model = models.get(full);
        if (model == null) {
            int count = modelCounts.merge(translator, 1, Integer::sum);
            if (count > MAX_MODELS) {
                modelCounts.merge(translator, -1, Integer::sum);
                throw new IllegalStateException("TMCGI: translator " + translator + " has more than " + MAX_MODELS + " models");
            }
            model = new ModelImpl(translator, key, nextObject++);
            models.put(full, model);
        }
        return model;
    }

    /** How many models a translator has (inspect, settings). */
    public int modelCount(String translator) {
        return modelCounts.getOrDefault(translator, 0);
    }

    /**
     * Render thread, once per frame: brings the renderer up to date and writes the records of the shown models whose translator is active. captureToken: the
     * platform's capture; when it is a new one, every texture and shape is defined again.
     */
    public void emit(Host host, Object captureToken, double cameraX, double cameraY, double cameraZ, Predicate<String> active) {
        for (ModelImpl gone; (gone = removedQueue.poll()) != null; ) {
            if (captureToken == token) {
                release(gone);
            }
            modelCounts.merge(gone.translator, -1, Integer::sum);
        }
        if (models.isEmpty()) {
            return;
        }
        if (captureToken != token) {
            token = captureToken;
            resolved.clear();
            freeShapes.clear();
            for (ModelImpl model : models.values()) {
                model.shapes = null;
            }
        }
        Map<String, int[]> counting = new HashMap<>();
        for (ModelImpl model : models.values()) {
            if (model.housing.removed) {
                continue;
            }
            int[] count = counting.computeIfAbsent(model.translator, k -> new int[4]);
            count[0]++;
            Mesh pending = model.takePending();
            if (pending != null) {
                build(host, model, pending);
            } else if (model.shapes == null && model.mesh != null) {
                build(host, model, model.mesh);
            }
            if (!model.housing.visible || model.shapes == null || !active.test(model.translator)) {
                continue;
            }
            Spatial.State at = model.housing.spatial.state;
            if (at.binding().rig() != null || at.late()) {
                // Placed after the rig instances (emitAttached), with this frame's pose.
                continue;
            }
            Position position = new Position(at.x(), at.y(), at.z());
            if (model.maxDistance > 0.0) {
                double dx = position.x - cameraX, dy = position.y - cameraY, dz = position.z - cameraZ;
                if (dx * dx + dy * dy + dz * dz > model.maxDistance * model.maxDistance) {
                    continue;
                }
            }
            java.util.Arrays.fill(matrix, 0.0f);
            matrix[0] = matrix[5] = matrix[10] = matrix[15] = 1.0f;
            matrix[12] = (float) (position.x - cameraX);
            matrix[13] = (float) (position.y - cameraY);
            matrix[14] = (float) (position.z - cameraZ);
            float[] transform = at.matrix();
            if (transform != null) {
                multiply(matrix, transform, placedMatrix);
                write(host, model, placedMatrix, false, count);
            } else {
                write(host, model, matrix, false, count);
            }
        }
        stats.clear();
        stats.putAll(counting);
    }

    /**
     * Render thread, once per frame after RigStore.emit: the shown models attached to a rig instance, and those attached to anything by the V2 rules, placed with
     * this frame's pose. Their lights follow (the housing's position is the model's origin in this frame).
     */
    public void emitAttached(Host host, double cameraX, double cameraY, double cameraZ, Predicate<String> active) {
        for (ModelImpl model : models.values()) {
            Spatial.State at = model.housing.spatial.state;
            if (at.late()) {
                emitLate(host, model, cameraX, cameraY, cameraZ, active);
                continue;
            }
            RigStore.Attach link = at.binding().rig();
            if (link != null) {
                // Not placed in this frame unless it is below (its lights are off meanwhile).
                model.housing.placed = null;
            }
            if (link == null || model.housing.removed || !model.housing.visible || model.shapes == null || !active.test(model.translator)) {
                continue;
            }
            if (!RigStore.INSTANCE.placement(link, at.binding().offset(), cameraX, cameraY, cameraZ, matrix)) {
                continue;
            }
            model.housing.placed = new Position(cameraX + matrix[12], cameraY + matrix[13], cameraZ + matrix[14]);
            if (model.maxDistance > 0.0) {
                double dx = matrix[12], dy = matrix[13], dz = matrix[14];
                if (dx * dx + dy * dy + dz * dz > model.maxDistance * model.maxDistance) {
                    continue;
                }
            }
            int[] count = stats.computeIfAbsent(model.translator, k -> new int[4]);
            float[] transform = at.matrix();
            if (transform != null) {
                multiply(matrix, transform, placedMatrix);
                write(host, model, placedMatrix, RigStore.INSTANCE.shadowOnly(link), count);
            } else {
                write(host, model, matrix, RigStore.INSTANCE.shadowOnly(link), count);
            }
        }
    }

    /** A model attached by the V2 rules (or just detached from them): at its whole world transform. */
    private void emitLate(Host host, ModelImpl model, double cameraX, double cameraY, double cameraZ, Predicate<String> active) {
        if (model.housing.removed || !model.housing.visible || model.shapes == null || !active.test(model.translator)) {
            return;
        }
        Xf world = model.housing.world();
        if (world == null) {
            return;
        }
        double dx = world.mcX() - cameraX, dy = world.mcY() - cameraY, dz = world.mcZ() - cameraZ;
        if (model.maxDistance > 0.0 && dx * dx + dy * dy + dz * dz > model.maxDistance * model.maxDistance) {
            return;
        }
        write(host, model, world.toMatrix(cameraX, cameraY, cameraZ), model.housing.spatial.shadowOnly(), stats.computeIfAbsent(model.translator, k -> new int[4]));
    }

    /** One shown model's records at matrix (camera relative). shadowOnly: the camera's own entity in first person. */
    private static void write(Host host, ModelImpl model, float[] matrix, boolean shadowOnly, int[] count) {
        count[1]++;
        // GUIDE: translucent (1), no shadow (0x200), the guide master (0x1000), the lighting share in bits 16 to 23. GLASS: translucent, the glass master (0x8000), the
        // thickness in sixteenths in bits 16 to 23.
        int shadow = model.housing.castsShadow ? 0 : 0x200;
        int flags = model.material == Material.GUIDE ? 1 | 0x200 | 0x1000 | (Math.round(model.lighting * 255.0f) << 16)
            : model.material == Material.GLASS ? 1 | FLAG_GLASS | glassBits(model.glassThickness) | shadow : shadow;
        // Lines: translucent, no shadow, the line master (seen through everything or not), the width in quarter pixels in bits 16 to 23.
        int lineFlags = 1 | 0x200 | FLAG_LINE | (model.through ? FLAG_THROUGH : 0) | (Math.round(model.lineWidth * 4.0f) << 16);
        if (model.emissive) {
            flags |= 2;
        }
        if (shadowOnly) {
            // Not drawn for the camera, its shadow only (the guide master and lines cast none, so they are left out).
            if ((flags & 0x200) != 0) {
                return;
            }
            flags |= 0x100;
        }
        host.beginObject(model.object);
        for (int i = 0; i < model.shapes.length; i++) {
            boolean line = model.lines[i];
            if (line && shadowOnly) {
                continue;
            }
            if (model.textures[i] >= 0 || line || model.untextured[i]) {
                host.part(i, model.shapes[i], model.textures[i], line ? lineFlags : flags, model.color, matrix);
                count[2]++;
                count[3] += model.quads[i];
            }
        }
    }

    /** What a translator's models are now (as of the last frame). */
    public Stats stats(String translator) {
        int[] count = stats.get(translator);
        return count == null ? new Stats(0, 0, 0, 0) : new Stats(count[0], count[1], count[2], count[3]);
    }

    /** The texture name of a handle, or null. */
    String textureName(int handle) {
        return handle >= 0 && handle < textureNames.size() ? textureNames.get(handle) : null;
    }

    private int resolve(Host host, int handle) {
        Integer id = resolved.get(handle);
        if (id == null) {
            id = handle >= 0 && handle < textureNames.size() ? host.texture(textureNames.get(handle)) : -1;
            resolved.put(handle, id);
        }
        return id;
    }

    private void release(ModelImpl model) {
        if (model.shapes != null) {
            for (int shape : model.shapes) {
                freeShapes.add(shape);
            }
            model.shapes = null;
        }
    }

    /** Defines the model's shapes from a mesh (see MeshShapes); the model's old shape ids are used again first. */
    private void build(Host host, ModelImpl model, Mesh mesh) {
        model.mesh = mesh;
        ArrayDeque<Integer> reuse = new ArrayDeque<>();
        if (model.shapes != null) {
            for (int shape : model.shapes) {
                reuse.add(shape);
            }
        }
        MeshShapes.Built built = MeshShapes.build(host, mesh, handle -> resolve(host, handle), () -> next(reuse));
        // Shapes the model no longer needs go to the others.
        freeShapes.addAll(reuse);
        model.shapes = built.shapes();
        model.textures = built.textures();
        model.lines = built.lines();
        model.quads = built.quads();
        model.untextured = built.untextured();
    }

    /** A shape id to define again: one of the model's own, else a free one, else -1 (a new one). */
    private int next(ArrayDeque<Integer> reuse) {
        Integer existing = reuse.poll();
        if (existing == null) {
            existing = freeShapes.poll();
        }
        return existing == null ? -1 : existing;
    }

    record Position(double x, double y, double z) {}

    /** Where a model is in this frame as the old attachments see it: its origin, and its matrix about that (null: none). */
    record Place(double x, double y, double z, float[] transform) {
        /** A point of the model's space in the world (Minecraft's axes, blocks), through its matrix (translation included). */
        double[] point(double ox, double oy, double oz) {
            float[] t = transform;
            if (t == null) {
                return new double[] {x + ox, y + oy, z + oz};
            }
            return new double[] {
                x + t[0] * ox + t[4] * oy + t[8] * oz + t[12],
                y + t[1] * ox + t[5] * oy + t[9] * oz + t[13],
                z + t[2] * ox + t[6] * oy + t[10] * oz + t[14]
            };
        }
    }

    /** Shared with attached lights without keeping the model's mesh alive after removal. */
    static final class Housing {
        final String translator;
        final String key;
        /** The model's place, matrix and attachment. */
        final Spatial spatial;
        volatile boolean visible = true;
        volatile boolean removed;
        /** Where the model's origin was placed in the last frame while it is attached to a rig instance (null: it stands at position). */
        volatile Position placed;
        // Render thread: the world transform of the frame worldFrame.
        private long worldFrame = -1;
        private Xf world;
        private int lights;
        private Boolean shadowOverride;
        private boolean warned;
        volatile boolean castsShadow = true;

        Housing(String translator, String key) {
            this.translator = translator;
            this.key = key;
            this.spatial = new Spatial("model of translator " + translator + ": " + key, RotatorV2.ZERO, (state, poses) -> {
                // The old attachment to a rig instance: the bone's point, then the matrix given there, then the model's own.
                RigStore rigs = RigStore.INSTANCE;
                float[] at = new float[16];
                double[] camera = rigs.camera();
                if (!rigs.placement(state.binding().rig(), state.binding().offset(), camera[0], camera[1], camera[2], at)) {
                    return null;
                }
                float[] matrix = state.matrix();
                if (matrix != null) {
                    float[] out = new float[16];
                    multiply(at, matrix, out);
                    at = out;
                }
                return Xf.fromMatrix(at, 0, camera[0], camera[1], camera[2]);
            });
        }

        /** Render thread: the model's whole world transform in this frame, or null when it is hidden, removed, or what it follows is not shown. */
        Xf world() {
            if (removed || !visible) {
                return null;
            }
            long frame = RigStore.INSTANCE.frame();
            Spatial.State state = spatial.state;
            if (worldFrame != frame || (!state.late() && state.binding().free())) {
                // In this order: a cycle asks for this one again meanwhile and gets null, which must not stay.
                Xf now = spatial.world(RigStore.INSTANCE::entityPose, true);
                world = now;
                worldFrame = frame;
            }
            return world;
        }

        /** Render thread: where what is attached to the model by the old rules finds it, or null when it is not shown. */
        Place place() {
            if (removed || !visible) {
                return null;
            }
            Spatial.State state = spatial.state;
            if (state.late()) {
                Xf now = world();
                return now == null ? null : new Place(now.mcX(), now.mcY(), now.mcZ(), now.linear());
            }
            if (state.binding().rig() != null) {
                Position at = placed;
                return at == null ? null : new Place(at.x, at.y, at.z, state.matrix());
            }
            return new Place(state.x(), state.y(), state.z(), state.matrix());
        }

        synchronized void changeLights(int delta) {
            lights += delta;
            updateShadows();
        }

        synchronized void setShadows(boolean value) {
            shadowOverride = value;
            updateShadows();
        }

        private void updateShadows() {
            castsShadow = shadowOverride != null ? shadowOverride : lights == 0;
            if (lights > 0 && castsShadow && !warned && !removed) {
                warned = true;
                Log.LOGGER.warn("[TMCGI API] event=light_housing_shadow translator={} model={} (opaque housing can trap a shadow-casting light inside)", translator, key);
            }
        }
    }

    /** The stand-in entity id of a translator's model in the renderer (its records' entity). */
    static int objectId(String translator, Model model) {
        if (model instanceof ModelImpl impl && impl.translator.equals(translator)) {
            return impl.object;
        }
        throw new IllegalArgumentException("Model must belong to translator " + translator);
    }

    static Housing housing(String translator, Model model) {
        if (model instanceof ModelImpl impl && impl.translator.equals(translator)) {
            return impl.housing;
        }
        throw new IllegalArgumentException("Model must belong to translator " + translator);
    }

    static Housing housing(String translator, ModelV2 model) {
        if (model instanceof ModelImpl.V2 v2 && v2.model().translator.equals(translator)) {
            return v2.model().housing;
        }
        throw new IllegalArgumentException("Model must belong to translator " + translator);
    }

    private static final class ModelImpl implements Model {
        final String translator;
        final String key;
        final int object;
        final Housing housing;
        volatile Material material = Material.OPAQUE;
        volatile int color = 0xFFFFFFFF;
        volatile float lighting;
        volatile float glassThickness = GLASS_THICKNESS;
        volatile boolean emissive;

        volatile float lineWidth = 2.0f;
        volatile boolean through;
        volatile double maxDistance;
        final V2 v2 = new V2();
        private Mesh pending;
        // Render thread only.
        Mesh mesh;
        int[] shapes;
        int[] textures;
        boolean[] lines;
        int[] quads;
        boolean[] untextured;

        ModelImpl(String translator, String key, int object) {
            this.translator = translator;
            this.key = key;
            this.object = object;
            this.housing = new Housing(translator, key);
        }

        synchronized Mesh takePending() {
            Mesh mesh = pending;
            pending = null;
            return mesh;
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public synchronized Model mesh(Mesh mesh) {
            pending = mesh;
            return this;
        }

        @Override
        public Model at(double x, double y, double z) {
            housing.spatial.at(x, y, z);
            return this;
        }

        @Override
        public Model material(Material material) {
            this.material = material == null ? Material.OPAQUE : material;
            return this;
        }

        @Override
        public Model color(int argb) {
            this.color = argb;
            return this;
        }

        @Override
        public Model lighting(float lighting) {
            this.lighting = Float.isNaN(lighting) ? 0.0f : Math.max(0.0f, Math.min(1.0f, lighting));
            return this;
        }

        @Override
        public Model glassThickness(float blocks) {
            this.glassThickness = Float.isFinite(blocks) ? Math.max(0.0f, Math.min(blocks, 255.0f / 16.0f)) : GLASS_THICKNESS;
            return this;
        }

        @Override
        public Model emissive(boolean emissive) {
            this.emissive = emissive;
            return this;
        }

        @Override
        public Model visible(boolean visible) {
            housing.visible = visible;
            return this;
        }

        @Override
        public Model castShadow(boolean castShadow) {
            housing.setShadows(castShadow);
            return this;
        }

        @Override
        public Model lineWidth(float pixels) {
            this.lineWidth = Float.isNaN(pixels) ? 2.0f : Math.max(0.25f, Math.min(63.75f, pixels));
            return this;
        }

        @Override
        public Model throughBlocks(boolean through) {
            this.through = through;
            return this;
        }

        @Override
        public Model attachToRig(RigInstance instance, String socketOrBone, float[] matrix) {
            if (instance == null) {
                housing.spatial.bind(Spatial.Binding.FREE);
                housing.placed = null;
                return this;
            }
            if (matrix != null && matrix.length < 16) {
                throw new IllegalArgumentException("A matrix is float[16]");
            }
            RigStore.Attach attach = RigStore.attach(translator, instance, socketOrBone, 0.0, 0.0, 0.0);
            housing.spatial.bind(Spatial.Binding.rig(attach, matrix == null ? null : java.util.Arrays.copyOf(matrix, 16)));
            return this;
        }

        @Override
        public Model transform(float[] matrix) {
            if (matrix == null) {
                housing.spatial.matrix(null);
                return this;
            }
            if (matrix.length < 16) {
                throw new IllegalArgumentException("A matrix is float[16]");
            }
            for (int i = 0; i < 16; i++) {
                if (!Float.isFinite(matrix[i])) {
                    throw new IllegalArgumentException("The matrix has a value that is not finite at " + i);
                }
            }
            housing.spatial.matrix(java.util.Arrays.copyOf(matrix, 16));
            return this;
        }

        @Override
        public Model maxDistance(double blocks) {
            this.maxDistance = Double.isNaN(blocks) ? 0.0 : Math.max(0.0, blocks);
            return this;
        }

        @Override
        public void remove() {
            synchronized (INSTANCE) {
                if (housing.removed) return;
                housing.removed = true;
                INSTANCE.models.remove(translator + "\u0000" + key, this);
                INSTANCE.removedQueue.add(this);
            }
        }

        /** The same model in Unreal's axes and centimetres. */
        final class V2 implements ModelV2 {
            ModelImpl model() {
                return ModelImpl.this;
            }

            @Override
            public String key() {
                return key;
            }

            @Override
            public ModelV2 mesh(MeshV2 mesh) {
                ModelImpl.this.mesh(MeshShapes.fromV2(mesh));
                return this;
            }

            @Override
            public ModelV2 transform(TransformV2 transform) {
                housing.spatial.transform(transform, true);
                return this;
            }

            @Override
            public ModelV2 at(double x, double y, double z) {
                housing.spatial.location(x, y, z, true);
                return this;
            }

            @Override
            public ModelV2 rotation(RotatorV2 rotation) {
                housing.spatial.rotation(rotation, true);
                return this;
            }

            @Override
            public ModelV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative) {
                housing.spatial.attachToEntity(entityId, rules, relative, true);
                return this;
            }

            @Override
            public ModelV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative) {
                housing.spatial.attachToModel(ModelStore.housing(translator, model), rules, relative, true);
                return this;
            }

            @Override
            public ModelV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative) {
                housing.spatial.attachToRig(RigStore.attach(translator, instance, socketOrBone), rules, relative, true);
                return this;
            }

            @Override
            public ModelV2 detach() {
                housing.spatial.detach();
                return this;
            }

            @Override
            public ModelV2 material(Material material) {
                ModelImpl.this.material(material);
                return this;
            }

            @Override
            public ModelV2 color(int argb) {
                ModelImpl.this.color(argb);
                return this;
            }

            @Override
            public ModelV2 lighting(float lighting) {
                ModelImpl.this.lighting(lighting);
                return this;
            }

            @Override
            public ModelV2 glassThickness(float centimetres) {
                ModelImpl.this.glassThickness(centimetres / 100.0f);
                return this;
            }

            @Override
            public ModelV2 emissive(boolean emissive) {
                ModelImpl.this.emissive(emissive);
                return this;
            }

            @Override
            public ModelV2 visible(boolean visible) {
                ModelImpl.this.visible(visible);
                return this;
            }

            @Override
            public ModelV2 castShadow(boolean castShadow) {
                ModelImpl.this.castShadow(castShadow);
                return this;
            }

            @Override
            public ModelV2 lineWidth(float pixels) {
                ModelImpl.this.lineWidth(pixels);
                return this;
            }

            @Override
            public ModelV2 throughBlocks(boolean through) {
                ModelImpl.this.throughBlocks(through);
                return this;
            }

            @Override
            public ModelV2 maxDistance(double centimetres) {
                ModelImpl.this.maxDistance(centimetres / 100.0);
                return this;
            }

            @Override
            public void remove() {
                ModelImpl.this.remove();
            }
        }
    }

    /** Removed models whose shapes are given back on the render thread. */
    private final java.util.concurrent.ConcurrentLinkedQueue<ModelImpl> removedQueue = new java.util.concurrent.ConcurrentLinkedQueue<>();
}
