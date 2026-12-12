package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.AttachmentRulesV2;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.ModelV2;
import dev.leon.tmcgiue.api.RigInstance;
import dev.leon.tmcgiue.api.RigInstanceV2;
import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.ScreenBuffer;
import dev.leon.tmcgiue.api.ScreenBufferV2;
import dev.leon.tmcgiue.api.TransformV2;
import dev.leon.tmcgiue.api.View;
import dev.leon.tmcgiue.api.ViewFilter;
import dev.leon.tmcgiue.api.ViewV2;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * The translators' extra views (version free). Translators change them from any thread; the platform calls frame once per frame, which writes the VIEWS frame
 * (BridgeProtocol) when something changed, and hands the pictures the renderer sends back (through shared memory, see the platform's ExtraViews) to the views.
 */
public final class ViewStore {
    public static final ViewStore INSTANCE = new ViewStore();

    private final Map<String, ViewImpl> views = new ConcurrentHashMap<>();
    private final Map<Integer, ViewImpl> byId = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private volatile boolean dirty;
    private int sentEpoch = -1;
    private String sentActive = "";

    private ViewStore() {
    }

    /** The old handle of a key's view. One made by it looks south at first (Minecraft's yaw 0), one made by viewV2 as TransformV2.IDENTITY does. */
    public View view(String translator, String key) {
        return impl(translator, key, RotatorV2.of(0, 90, 0));
    }

    /** The same view's V2 handle. */
    public ViewV2 viewV2(String translator, String key) {
        return impl(translator, key, RotatorV2.ZERO).v2;
    }

    private ViewImpl impl(String translator, String key, RotatorV2 start) {
        return views.computeIfAbsent(translator + "\u0000" + key, k -> {
            ViewImpl view = new ViewImpl(translator, key, nextId.getAndIncrement(), start);
            byId.put(view.id, view);
            dirty = true;
            return view;
        });
    }

    /** Sources of a view's picture: its own camera, or a buffer of the main picture (api.ScreenBuffer.Kind's ordinal + 1). */
    public static final int SOURCE_CAMERA = 0, SOURCE_DEPTH = 1, SOURCE_DEPTH_GRAY = 2, SOURCE_MASK = 3;

    /**
     * The screen buffer of a key (API v2): a view whose picture is read from the main picture instead of a camera of its own. Its keys are apart from the views'.
     */
    public ScreenBuffer screenBuffer(String translator, String key, ScreenBuffer.Kind kind) {
        return screen(translator, key, kind);
    }

    /** The same buffer's V2 handle. */
    public ScreenBufferV2 screenBufferV2(String translator, String key, ScreenBuffer.Kind kind) {
        return screen(translator, key, kind).v2;
    }

    private ScreenImpl screen(String translator, String key, ScreenBuffer.Kind kind) {
        if (key == null || kind == null) {
            throw new IllegalArgumentException("A screen buffer needs a key and a kind");
        }
        ViewImpl view = views.computeIfAbsent(translator + "\u0000\u0000screen\u0000" + key, k -> {
            ViewImpl made = new ViewImpl(translator, key, nextId.getAndIncrement(), RotatorV2.ZERO);
            made.width = 256;
            made.height = 144;
            made.rate = 30.0f;
            made.source = kind.ordinal() + 1;
            made.mapKey = k;
            byId.put(made.id, made);
            dirty = true;
            return made;
        });
        if (view.source != kind.ordinal() + 1) {
            view.source = kind.ordinal() + 1;
            dirty = true;
        }
        return view.screen;
    }

    /** A view as the platform sees it. */
    public record Snapshot(int id, String translator, int width, int height) {
    }

    /** The views (any translator, active or not). */
    public List<Snapshot> views() {
        List<Snapshot> list = new ArrayList<>();
        for (ViewImpl view : views.values()) {
            list.add(new Snapshot(view.id, view.translator, view.width, view.height));
        }
        return list;
    }

    /** How many views a translator has. */
    public int count(String translator) {
        int count = 0;
        for (ViewImpl view : views.values()) {
            count += view.translator.equals(translator) ? 1 : 0;
        }
        return count;
    }

    /** The platform got a new picture of a view. */
    public void pictureArrived(int id) {
        ViewImpl view = byId.get(id);
        if (view != null) {
            view.pictures++;
        }
    }

    /** The texture id a view's picture is known under in Minecraft. */
    public static String textureId(int id) {
        return "tmcgi:view/" + id;
    }

    /**
     * The VIEWS frame, or null when nothing changed since the last one on this connection. Views of inactive translators are left out (removed in the renderer); one
     * whose attach point is not shown keeps its last picture (rate 0). entityPose: an entity's interpolated x, y, z and body yaw (degrees) by its id, or null when it
     * is not loaded. Render thread.
     */
    public byte[] frame(IntFunction<double[]> entityPose, Predicate<String> active, int epoch) {
        StringBuilder activeKey = new StringBuilder();
        List<ViewImpl> sent = new ArrayList<>();
        for (ViewImpl view : views.values()) {
            if (active.test(view.translator)) {
                sent.add(view);
                activeKey.append(view.id).append(',');
                if (view.source == SOURCE_CAMERA) {
                    // An attached camera moves without a call on the view.
                    Xf world = view.spatial.world(entityPose, false);
                    boolean there = world != null;
                    if (there != view.there || (there && !world.equals(view.world))) {
                        view.there = there;
                        view.world = there ? world : view.world;
                        dirty = true;
                    }
                }
            }
        }
        // A translator paused or switched back on changes the list without a call on a view.
        if (!dirty && epoch == sentEpoch && activeKey.toString().equals(sentActive)) {
            return null;
        }
        dirty = false;
        sentEpoch = epoch;
        sentActive = activeKey.toString();
        int size = 2;
        List<byte[][]> names = new ArrayList<>();
        for (ViewImpl view : sent) {
            Map<String, Boolean> features;
            synchronized (view.features) {
                features = new LinkedHashMap<>(view.features);
            }
            byte[][] encoded = new byte[features.size()][];
            int i = 0;
            for (Map.Entry<String, Boolean> feature : features.entrySet()) {
                byte[] name = feature.getKey().getBytes(StandardCharsets.UTF_8);
                encoded[i++] = feature.getValue() ? name : negate(name);
                size += 2 + name.length + 1;
            }
            names.add(encoded);
            size += 4 + 2 + 2 + 4 + 24 + 20 + 2;
        }
        for (ViewImpl view : sent) {
            size += 1 + 4 + 4 + 4 * view.filterIds.length;
        }
        List<int[]> marks = new ArrayList<>();
        for (ViewImpl view : sent) {
            int[] pairs;
            synchronized (view.marks) {
                pairs = new int[view.marks.size() * 2];
                int i = 0;
                for (Map.Entry<Integer, Integer> mark : view.marks.entrySet()) {
                    pairs[i++] = mark.getKey();
                    pairs[i++] = mark.getValue();
                }
            }
            marks.add(pairs);
            size += 1 + 4 + 1 + 4 + pairs.length / 2 * 5;
        }
        ByteBuffer buffer = BridgeProtocol.frame(BridgeProtocol.VIEWS, size);
        buffer.putShort((short) sent.size());
        for (int v = 0; v < sent.size(); v++) {
            ViewImpl view = sent.get(v);
            buffer.putInt(view.id).putShort((short) view.width).putShort((short) view.height).putFloat(view.paused || !view.there ? 0.0f : view.rate);
            Xf at = view.world;
            buffer.putDouble(at.mcX()).putDouble(at.mcY()).putDouble(at.mcZ());
            buffer.putFloat((float) at.qx()).putFloat((float) at.qy()).putFloat((float) at.qz()).putFloat((float) at.qw()).putFloat(view.fov);
            byte[][] encoded = names.get(v);
            buffer.putShort((short) encoded.length);
            for (byte[] name : encoded) {
                boolean off = name.length > 0 && name[0] == 0;
                int from = off ? 1 : 0;
                buffer.putShort((short) (name.length - from)).put(name, from, name.length - from).put((byte) (off ? 0 : 1));
            }
        }
        // 0.3.0, after all views (an older renderer reads no further): per view in the same order, its filter.
        for (ViewImpl view : sent) {
            int[] ids = view.filterIds;
            buffer.put((byte) view.filterMode).putInt(view.filterLayers).putInt(ids.length);
            for (int id : ids) {
                buffer.putInt(id);
            }
        }
        // API v2, after the filters: per view in the same order, its source (SOURCE_*), the depth's far distance (blocks), whether the mask goes through walls,
        // and the marks of a mask (record id, value 1 to 255).
        for (int v = 0; v < sent.size(); v++) {
            ViewImpl view = sent.get(v);
            int[] pairs = marks.get(v);
            buffer.put((byte) view.source).putFloat(view.far).put((byte) (view.throughWalls ? 1 : 0)).putInt(pairs.length / 2);
            for (int i = 0; i < pairs.length; i += 2) {
                buffer.putInt(pairs[i]).put((byte) pairs[i + 1]);
            }
        }
        return buffer.array();
    }

    /** A name marked off: a zero byte in front (names have none). */
    private static byte[] negate(byte[] name) {
        byte[] marked = new byte[name.length + 1];
        System.arraycopy(name, 0, marked, 1, name.length);
        return marked;
    }

    private final class ViewImpl implements View {
        final String translator;
        final String key;
        final int id;
        /** The camera's transform and attachment (there are no old attachments of views). */
        final Spatial spatial;
        final V2 v2 = new V2();
        // Render thread: the camera as last sent, and whether its attach point is shown.
        Xf world = Xf.IDENTITY;
        boolean there = true;
        volatile float fov = 70.0f;
        volatile int width = 256;
        volatile int height = 256;
        volatile float rate = 10.0f;
        volatile boolean paused;
        volatile long pictures;
        final Map<String, Boolean> features = new LinkedHashMap<>();
        /** The filter: 0 everything, 1 hide the listed, 2 only the listed; layer bits (ViewFilter.Layer ordinals); entity ids (Minecraft's and stand-ins). */
        volatile int filterMode;
        volatile int filterLayers;
        volatile int[] filterIds = new int[0];
        /** SOURCE_*; a screen buffer's far distance, through walls, and marks (record id to value). */
        volatile int source = SOURCE_CAMERA;
        volatile float far = 256.0f;
        volatile boolean throughWalls;
        final Map<Integer, Integer> marks = new LinkedHashMap<>();
        /** The key in views (a screen buffer's is apart from the views'). */
        String mapKey;
        final ScreenImpl screen = new ScreenImpl(this);

        ViewImpl(String translator, String key, int id, RotatorV2 start) {
            this.translator = translator;
            this.key = key;
            this.id = id;
            this.mapKey = translator + "\u0000" + key;
            this.spatial = new Spatial("view of translator " + translator + ": " + key, start, (state, poses) -> null);
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public View camera(double x, double y, double z, float yaw, float pitch, float roll) {
            spatial.at(x, y, z);
            // Minecraft's yaw and pitch, and a roll about where the camera looks.
            spatial.turn(Xf.at(0, 0, 0, RotatorV2.of(Float.isFinite(pitch) ? -pitch : 0, Float.isFinite(yaw) ? yaw + 90.0 : 90.0, Float.isFinite(roll) ? roll : 0)));
            dirty = true;
            return this;
        }

        @Override
        public View fov(float degrees) {
            this.fov = Float.isNaN(degrees) ? 70.0f : Math.max(5.0f, Math.min(170.0f, degrees));
            dirty = true;
            return this;
        }

        @Override
        public View size(int width, int height) {
            this.width = Math.max(16, Math.min(2048, width));
            this.height = Math.max(16, Math.min(2048, height));
            dirty = true;
            return this;
        }

        @Override
        public View rate(float perSecond) {
            this.rate = Float.isNaN(perSecond) ? 10.0f : Math.max(0.1f, Math.min(60.0f, perSecond));
            dirty = true;
            return this;
        }

        @Override
        public View paused(boolean paused) {
            this.paused = paused;
            dirty = true;
            return this;
        }

        @Override
        public View feature(String name, boolean on) {
            if (name != null && !name.isEmpty()) {
                synchronized (features) {
                    features.put(name, on);
                }
                dirty = true;
            }
            return this;
        }

        @Override
        public View filter(dev.leon.tmcgiue.api.ViewFilter filter) {
            if (filter == null) {
                filterMode = 0;
                filterLayers = 0;
                filterIds = new int[0];
                dirty = true;
                return this;
            }
            java.util.LinkedHashSet<Integer> ids = new java.util.LinkedHashSet<>(filter.entities());
            for (dev.leon.tmcgiue.api.Model model : filter.models()) {
                ids.add(ModelStore.objectId(translator, model));
            }
            for (dev.leon.tmcgiue.api.RigInstance instance : filter.rigs()) {
                ids.add(RigStore.objectId(translator, instance));
            }
            if (ids.size() > 65536) {
                throw new IllegalArgumentException("A view filter lists at most 65536 objects");
            }
            int layers = 0;
            for (dev.leon.tmcgiue.api.ViewFilter.Layer layer : filter.layers()) {
                layers |= 1 << layer.ordinal();
            }
            filterIds = ids.stream().mapToInt(Integer::intValue).toArray();
            filterLayers = layers;
            filterMode = filter.isOnly() ? 2 : 1;
            dirty = true;
            return this;
        }

        @Override
        public String textureId() {
            return ViewStore.textureId(id);
        }

        @Override
        public long pictures() {
            return pictures;
        }

        @Override
        public void remove() {
            if (views.remove(mapKey, this)) {
                byId.remove(id);
                dirty = true;
            }
        }

        /** The same view in Unreal's axes and centimetres. Where the camera is, is looked at by every frame. */
        final class V2 implements ViewV2 {
            @Override
            public String key() {
                return key;
            }

            @Override
            public ViewV2 camera(TransformV2 camera) {
                spatial.transform(camera, false);
                return this;
            }

            @Override
            public ViewV2 camera(double x, double y, double z, RotatorV2 rotation) {
                return camera(TransformV2.of(x, y, z, rotation));
            }

            @Override
            public ViewV2 attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToEntity(entityId, rules, relative, false);
                return this;
            }

            @Override
            public ViewV2 attachToModel(ModelV2 model, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToModel(ModelStore.housing(translator, model), rules, relative, false);
                return this;
            }

            @Override
            public ViewV2 attachToRig(RigInstanceV2 instance, String socketOrBone, AttachmentRulesV2 rules, TransformV2 relative) {
                spatial.attachToRig(RigStore.attach(translator, instance, socketOrBone), rules, relative, false);
                return this;
            }

            @Override
            public ViewV2 detach() {
                spatial.detach();
                return this;
            }

            @Override
            public ViewV2 feature(String name, boolean on) {
                ViewImpl.this.feature(name, on);
                return this;
            }

            @Override
            public ViewV2 filter(ViewFilter filter) {
                ViewImpl.this.filter(filter);
                return this;
            }

            @Override
            public ViewV2 fov(float degrees) {
                ViewImpl.this.fov(degrees);
                return this;
            }

            @Override
            public ViewV2 size(int width, int height) {
                ViewImpl.this.size(width, height);
                return this;
            }

            @Override
            public ViewV2 rate(float perSecond) {
                ViewImpl.this.rate(perSecond);
                return this;
            }

            @Override
            public ViewV2 paused(boolean paused) {
                ViewImpl.this.paused(paused);
                return this;
            }

            @Override
            public String textureId() {
                return ViewImpl.this.textureId();
            }

            @Override
            public long pictures() {
                return pictures;
            }

            @Override
            public void remove() {
                ViewImpl.this.remove();
            }
        }
    }

    /** A screen buffer: the API side of a view whose source is the main picture. */
    private final class ScreenImpl implements dev.leon.tmcgiue.api.ScreenBuffer {
        private final ViewImpl view;
        final V2 v2 = new V2();

        ScreenImpl(ViewImpl view) {
            this.view = view;
        }

        @Override
        public String key() {
            return view.key;
        }

        @Override
        public Kind kind() {
            int source = view.source;
            return source >= SOURCE_DEPTH && source <= SOURCE_MASK ? Kind.values()[source - 1] : Kind.DEPTH;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer size(int width, int height) {
            view.size(width, height);
            return this;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer rate(float perSecond) {
            view.rate(perSecond);
            return this;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer paused(boolean paused) {
            view.paused(paused);
            return this;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer far(float blocks) {
            view.far = Float.isNaN(blocks) ? 256.0f : Math.max(1.0f, Math.min(100000.0f, blocks));
            dirty = true;
            return this;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer throughWalls(boolean through) {
            view.throughWalls = through;
            dirty = true;
            return this;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer mark(int entityId, int value) {
            setMark(entityId, value);
            return this;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer mark(dev.leon.tmcgiue.api.Model model, int value) {
            setMark(ModelStore.objectId(view.translator, model), value);
            return this;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer mark(dev.leon.tmcgiue.api.RigInstance instance, int value) {
            setMark(RigStore.objectId(view.translator, instance), value);
            return this;
        }

        private void setMark(int id, int value) {
            int clamped = Math.max(0, Math.min(255, value));
            synchronized (view.marks) {
                Integer old = clamped == 0 ? view.marks.remove(id) : view.marks.put(id, clamped);
                if (old == null ? clamped == 0 : old == clamped) {
                    return;
                }
            }
            dirty = true;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer clearMarks() {
            synchronized (view.marks) {
                if (view.marks.isEmpty()) {
                    return this;
                }
                view.marks.clear();
            }
            dirty = true;
            return this;
        }

        @Override
        public String textureId() {
            return view.textureId();
        }

        @Override
        public long pictures() {
            return view.pictures;
        }

        @Override
        public void remove() {
            view.remove();
        }

        /** The same buffer with its far distance in centimetres. */
        final class V2 implements ScreenBufferV2 {
            @Override
            public String key() {
                return view.key;
            }

            @Override
            public ScreenBuffer.Kind kind() {
                return ScreenImpl.this.kind();
            }

            @Override
            public ScreenBufferV2 size(int width, int height) {
                ScreenImpl.this.size(width, height);
                return this;
            }

            @Override
            public ScreenBufferV2 rate(float perSecond) {
                ScreenImpl.this.rate(perSecond);
                return this;
            }

            @Override
            public ScreenBufferV2 paused(boolean paused) {
                ScreenImpl.this.paused(paused);
                return this;
            }

            @Override
            public ScreenBufferV2 far(float centimetres) {
                ScreenImpl.this.far(centimetres / 100.0f);
                return this;
            }

            @Override
            public ScreenBufferV2 throughWalls(boolean through) {
                ScreenImpl.this.throughWalls(through);
                return this;
            }

            @Override
            public ScreenBufferV2 mark(int entityId, int value) {
                ScreenImpl.this.mark(entityId, value);
                return this;
            }

            @Override
            public ScreenBufferV2 mark(Model model, int value) {
                ScreenImpl.this.mark(model, value);
                return this;
            }

            @Override
            public ScreenBufferV2 mark(RigInstance instance, int value) {
                ScreenImpl.this.mark(instance, value);
                return this;
            }

            @Override
            public ScreenBufferV2 clearMarks() {
                ScreenImpl.this.clearMarks();
                return this;
            }

            @Override
            public String textureId() {
                return view.textureId();
            }

            @Override
            public long pictures() {
                return view.pictures;
            }

            @Override
            public void remove() {
                view.remove();
            }
        }
    }
}
