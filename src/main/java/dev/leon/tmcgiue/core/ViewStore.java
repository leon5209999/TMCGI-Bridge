package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.View;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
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

    public View view(String translator, String key) {
        return views.computeIfAbsent(translator + "\u0000" + key, k -> {
            ViewImpl view = new ViewImpl(translator, key, nextId.getAndIncrement());
            byId.put(view.id, view);
            dirty = true;
            return view;
        });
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

    /** The VIEWS frame, or null when nothing changed since the last one on this connection. Views of inactive translators are left out (removed in the renderer). */
    public byte[] frame(Predicate<String> active, int epoch) {
        StringBuilder activeKey = new StringBuilder();
        List<ViewImpl> sent = new ArrayList<>();
        for (ViewImpl view : views.values()) {
            if (active.test(view.translator)) {
                sent.add(view);
                activeKey.append(view.id).append(',');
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
            size += 4 + 2 + 2 + 4 + 24 + 16 + 2;
        }
        for (ViewImpl view : sent) {
            size += 1 + 4 + 4 + 4 * view.filterIds.length;
        }
        ByteBuffer buffer = BridgeProtocol.frame(BridgeProtocol.VIEWS, size);
        buffer.putShort((short) sent.size());
        for (int v = 0; v < sent.size(); v++) {
            ViewImpl view = sent.get(v);
            buffer.putInt(view.id).putShort((short) view.width).putShort((short) view.height).putFloat(view.paused ? 0.0f : view.rate);
            buffer.putDouble(view.x).putDouble(view.y).putDouble(view.z).putFloat(view.yaw).putFloat(view.pitch).putFloat(view.roll).putFloat(view.fov);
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
        volatile double x;
        volatile double y;
        volatile double z;
        volatile float yaw;
        volatile float pitch;
        volatile float roll;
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

        ViewImpl(String translator, String key, int id) {
            this.translator = translator;
            this.key = key;
            this.id = id;
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public View camera(double x, double y, double z, float yaw, float pitch, float roll) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.roll = roll;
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
            if (views.remove(translator + "\u0000" + key, this)) {
                byId.remove(id);
                dirty = true;
            }
        }
    }
}
