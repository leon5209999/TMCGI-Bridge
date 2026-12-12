package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.DistanceSamplesV2;
import dev.leon.tmcgiue.api.HitKindV2;
import dev.leon.tmcgiue.api.PointBatchV2;
import dev.leon.tmcgiue.api.QueryStatusV2;
import dev.leon.tmcgiue.api.QueryTicketV2;
import dev.leon.tmcgiue.api.RayBatchV2;
import dev.leon.tmcgiue.api.RayHitsV2;
import dev.leon.tmcgiue.api.ReflectionV2;
import dev.leon.tmcgiue.api.SceneQueryV2;
import dev.leon.tmcgiue.api.SegmentViaV2;
import dev.leon.tmcgiue.api.TraceMethodV2;
import dev.leon.tmcgiue.api.TraceV2;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * The translators' scene queries (API v4, version free): checks them, sends them (SCENE_QUERY), puts the renderer's answers together (SCENE_RESULT, in parts) and
 * calls back. Queries come from any thread and answers on the connection's reader thread; the callbacks run in dispatch, on the client's main thread. Every query
 * gets its callback once: whatever ends it first (settle) counts.
 */
public final class SceneQueryStore {
    public static final SceneQueryStore INSTANCE = new SceneQueryStore(System::nanoTime);

    /** SCENE_QUERY kinds. */
    static final int KIND_RAYS = 0, KIND_POINTS = 1, KIND_CANCEL = 2;
    /** SCENE_RESULT states: more parts follow, or how the query ended. */
    static final int STATE_MORE = 0, STATE_OK = 1, STATE_PARTIAL = 2, STATE_UNAVAILABLE = 3, STATE_UNSUPPORTED = 4, STATE_DROPPED = 5;
    /** CAPABILITIES: what scene queries can use. */
    static final int CAN_HARDWARE = 1, CAN_SOFTWARE = 2;
    /** A query that nothing is heard of for this long (nor of any other) is given up: a renderer that draws no frames traces none. */
    private static final long SILENCE_NANOS = 10_000_000_000L;

    private static final HitKindV2[] KINDS = HitKindV2.values();
    private static final SegmentViaV2[] VIAS = SegmentViaV2.values();

    /** The way to the renderer (the platform's). */
    public interface Link {
        /** True while the renderer is connected and showing. */
        boolean showing();

        /** The connection's number (BridgeConnection.generation): what a renderer can do is said once on each. */
        int generation();

        /** Changes when what was sent may be lost (BridgeConnection.epoch). */
        int epoch();

        void send(byte[] frame);
    }

    /** A translator as its queries need it. */
    interface Owner {
        boolean active();

        /** Runs a callback: its time and its exceptions are the translator's. */
        void run(Runnable callback);
    }

    private record Abilities(int generation, int flags) {
    }

    /** Set by the platform; null before. */
    public volatile Link link;
    /** The player's switch. */
    public volatile boolean enabled = true;

    private final LongSupplier clock;
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<Integer, Pending> pending = new ConcurrentHashMap<>();
    private final Queue<Pending> settled = new ConcurrentLinkedQueue<>();
    private volatile Abilities abilities = new Abilities(-1, 0);
    private volatile long lastHeard;

    SceneQueryStore(LongSupplier clock) {
        this.clock = clock;
        this.lastHeard = clock.getAsLong();
    }

    SceneQueryV2 query(Owner owner) {
        return new Queries(owner);
    }

    /** Reader thread: the scene query part of a CAPABILITIES frame (its end; nothing left: the renderer has none). */
    public void capabilities(ByteBuffer rest) {
        Link link = this.link;
        abilities = new Abilities(link == null ? -1 : link.generation(), rest.hasRemaining() ? rest.get() & 0xFF : 0);
    }

    private int abilities() {
        Link link = this.link;
        Abilities abilities = this.abilities;
        return link != null && enabled && link.showing() && abilities.generation == link.generation() ? abilities.flags : 0;
    }

    private static int flag(TraceMethodV2 method) {
        return method == TraceMethodV2.HARDWARE ? CAN_HARDWARE : CAN_SOFTWARE;
    }

    /** Reader thread: a SCENE_RESULT frame (see BridgeProtocol.SCENE_RESULT). */
    public void received(ByteBuffer in) {
        lastHeard = clock.getAsLong();
        Pending query = pending.get(in.getInt());
        if (query == null) {
            // Cancelled or given up meanwhile.
            return;
        }
        int state = in.get() & 0xFF;
        int frame = in.getInt();
        try {
            query.part(in, frame);
        } catch (BufferUnderflowException | IllegalArgumentException | IndexOutOfBoundsException e) {
            Log.LOGGER.warn("[TMCGI API] event=scene_result_bad query={} error={}", query.id, e.toString());
            query.settle(QueryStatusV2.PARTIAL, true);
            return;
        }
        switch (state) {
            case STATE_MORE -> {
            }
            case STATE_OK -> query.settle(query.complete() ? QueryStatusV2.OK : QueryStatusV2.PARTIAL, true);
            case STATE_UNAVAILABLE -> query.settle(QueryStatusV2.UNAVAILABLE, false);
            case STATE_UNSUPPORTED -> query.settle(QueryStatusV2.UNSUPPORTED, false);
            case STATE_DROPPED -> query.settle(QueryStatusV2.DROPPED, false);
            default -> query.settle(QueryStatusV2.PARTIAL, true);
        }
    }

    /** The client's main thread, at the start of each frame and in each tick: gives up what cannot come any more, and runs the callbacks of what is done. */
    public void dispatch() {
        if (!pending.isEmpty()) {
            Link link = this.link;
            boolean showing = link != null && link.showing() && enabled;
            long now = clock.getAsLong();
            for (Pending query : pending.values()) {
                if (!showing || query.epoch != link.epoch()) {
                    query.settle(QueryStatusV2.UNAVAILABLE, false);
                } else if (!query.owner.active()) {
                    query.giveUp(QueryStatusV2.UNAVAILABLE);
                } else if (now - Math.max(query.since, lastHeard) > SILENCE_NANOS) {
                    Log.LOGGER.warn("[TMCGI API] event=scene_query_silent query={} (no answer from the renderer: given up)", query.id);
                    query.giveUp(QueryStatusV2.PARTIAL);
                }
            }
        }
        // Not those that a callback ends right away again: they wait for the next time.
        for (int left = settled.size(); left > 0; left--) {
            Pending query = settled.poll();
            if (query == null) {
                return;
            }
            try {
                query.owner.run(query::callBack);
            } finally {
                query.done = true;
            }
        }
    }

    private final class Queries implements SceneQueryV2 {
        private final Owner owner;
        private final AtomicInteger underWay = new AtomicInteger();

        Queries(Owner owner) {
            this.owner = owner;
        }

        @Override
        public boolean available() {
            return abilities() != 0 && owner.active();
        }

        @Override
        public boolean supports(TraceMethodV2 method) {
            return method != null && (abilities() & flag(method)) != 0;
        }

        @Override
        public RayBatchV2 rays(int capacity) {
            return new Rays(capacity);
        }

        @Override
        public PointBatchV2 points(int capacity) {
            return new Points(capacity);
        }

        @Override
        public QueryTicketV2 submit(RayBatchV2 rays, TraceV2 trace, Consumer<RayHitsV2> callback) {
            if (!(rays instanceof Rays batch) || trace == null || callback == null) {
                throw new IllegalArgumentException("TMCGI: a scene query needs a batch from rays(), a trace and a callback");
            }
            int needs = flag(trace.method()) | (trace.reflection() == ReflectionV2.NONE ? 0 : flag(trace.reflectionMethod()));
            Hits hits = new Hits(batch, (needs & CAN_HARDWARE) == 0 ? batch.options & RayBatchV2.HIT_ENTITIES : 0);
            return start(new Pending(owner, underWay, hits, () -> callback.accept(hits)), batch.size, MAX_RAYS, needs, id -> batch.frame(id, trace));
        }

        @Override
        public QueryTicketV2 sampleDistance(PointBatchV2 points, Consumer<DistanceSamplesV2> callback) {
            if (!(points instanceof Points batch) || callback == null) {
                throw new IllegalArgumentException("TMCGI: sampleDistance needs a batch from points() and a callback");
            }
            Samples samples = new Samples(batch.size);
            return start(new Pending(owner, underWay, samples, () -> callback.accept(samples)), batch.size, MAX_POINTS, CAN_SOFTWARE, batch::frame);
        }

        private QueryTicketV2 start(Pending query, int size, int most, int needs, java.util.function.IntFunction<byte[]> frame) {
            Link link = SceneQueryStore.this.link;
            if (underWay.incrementAndGet() > MAX_IN_FLIGHT || size > most) {
                query.settle(QueryStatusV2.DROPPED, false);
            } else if (link == null || !enabled || !link.showing() || !owner.active()) {
                query.settle(QueryStatusV2.UNAVAILABLE, false);
            } else if ((abilities() & needs) != needs) {
                query.settle(QueryStatusV2.UNSUPPORTED, false);
            } else if (size == 0) {
                query.settle(QueryStatusV2.OK, false);
            } else {
                // The epoch first: when the connection changes after this, the query is found to be lost (dispatch).
                query.epoch = link.epoch();
                query.since = clock.getAsLong();
                pending.put(query.id, query);
                link.send(frame.apply(query.id));
            }
            return query;
        }
    }

    /** One query: the ticket the translator gets. */
    private final class Pending implements QueryTicketV2 {
        final int id = nextId.getAndIncrement();
        final Owner owner;
        private final AtomicInteger underWay;
        private final Results results;
        private final Runnable callback;
        private final AtomicBoolean over = new AtomicBoolean();
        volatile int epoch;
        volatile long since;
        volatile boolean done;

        Pending(Owner owner, AtomicInteger underWay, Results results, Runnable callback) {
            this.owner = owner;
            this.underWay = underWay;
            this.results = results;
            this.callback = callback;
        }

        /** Reader thread. */
        synchronized void part(ByteBuffer in, int frame) {
            if (!over.get()) {
                int first = in.getInt(), count = in.getInt();
                if (first != results.filled || count < 0 || count > results.size - first) {
                    throw new IllegalArgumentException("results " + first + " + " + count + " of " + results.size + ", " + results.filled + " are there");
                }
                for (int i = 0; i < count; i++) {
                    results.read(in);
                    results.filled++;
                }
                if (count > 0) {
                    results.frame = frame;
                }
            }
        }

        synchronized boolean complete() {
            return results.filled == results.size;
        }

        /** Ends it, once; keep: the results that are there count. */
        synchronized void settle(QueryStatusV2 status, boolean keep) {
            if (over.compareAndSet(false, true)) {
                pending.remove(id);
                underWay.decrementAndGet();
                results.status = status;
                if (!keep) {
                    results.filled = 0;
                    results.frame = -1;
                }
                settled.add(this);
            }
        }

        /** Ends it without results and tells the renderer to let it go. */
        void giveUp(QueryStatusV2 status) {
            if (!over.get()) {
                boolean sent = pending.containsKey(id);
                settle(status, false);
                Link link = SceneQueryStore.this.link;
                if (sent && link != null && link.epoch() == epoch) {
                    link.send(BridgeProtocol.sceneQueryCancel(id));
                }
            }
        }

        void callBack() {
            callback.run();
        }

        @Override
        public void cancel() {
            giveUp(QueryStatusV2.PARTIAL);
        }

        @Override
        public boolean done() {
            return done;
        }
    }

    private static final class Rays implements RayBatchV2 {
        private final int capacity;
        /** Per ray: origin, direction (unit length), distance. */
        private double[] values;
        private int size;
        private int options;
        private int maxSegments = 16;

        Rays(int capacity) {
            this.capacity = checkCapacity(capacity);
            this.values = new double[Math.min(this.capacity, 64) * 7];
        }

        @Override
        public int add(double ox, double oy, double oz, double dx, double dy, double dz, double maxDistance) {
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (!Double.isFinite(ox + oy + oz) || !(length > 1.0e-12) || !Double.isFinite(length) || !(maxDistance > 0) || !Double.isFinite(maxDistance)) {
                throw new IllegalArgumentException("TMCGI: a ray needs a finite origin, a direction that is not zero and a distance above 0");
            }
            if (size >= capacity) {
                throw new IllegalStateException("TMCGI: the batch has its " + capacity + " rays");
            }
            int at = size * 7;
            if (at == values.length) {
                values = Arrays.copyOf(values, (int) Math.min(capacity * 7L, values.length * 2L));
            }
            values[at] = ox;
            values[at + 1] = oy;
            values[at + 2] = oz;
            values[at + 3] = dx / length;
            values[at + 4] = dy / length;
            values[at + 5] = dz / length;
            values[at + 6] = Math.min(maxDistance, SceneQueryV2.MAX_DISTANCE);
            return size++;
        }

        @Override
        public RayBatchV2 options(int options) {
            this.options = options & HIT_ENTITIES;
            return this;
        }

        @Override
        public RayBatchV2 maxSegments(int segments) {
            if (segments < 1 || segments > MAX_SEGMENTS) {
                throw new IllegalArgumentException("TMCGI: maxSegments " + segments + " is not 1 to " + MAX_SEGMENTS);
            }
            maxSegments = segments;
            return this;
        }

        @Override
        public int size() {
            return size;
        }

        @Override
        public int capacity() {
            return capacity;
        }

        @Override
        public RayBatchV2 clear() {
            size = 0;
            return this;
        }

        byte[] frame(int id, TraceV2 trace) {
            ByteBuffer buffer = BridgeProtocol.sceneQuery(id, KIND_RAYS, 4 + 8 + 8 + 24 + 4 + size * 28);
            buffer.putInt(options);
            buffer.put((byte) trace.method().ordinal()).put((byte) trace.primary().ordinal()).put((byte) trace.maxHits());
            buffer.put((byte) trace.reflection().ordinal()).put((byte) trace.reflectionCount()).put((byte) trace.reflectionMethod().ordinal());
            buffer.put((byte) (trace.snapEntry() ? 1 : 0)).put((byte) maxSegments).putLong(trace.seed());
            double x = values[0], y = values[1], z = values[2];
            buffer.putDouble(x).putDouble(y).putDouble(z).putInt(size);
            for (int at = 0; at < size * 7; at += 7) {
                buffer.putFloat((float) (values[at] - x)).putFloat((float) (values[at + 1] - y)).putFloat((float) (values[at + 2] - z));
                buffer.putFloat((float) values[at + 3]).putFloat((float) values[at + 4]).putFloat((float) values[at + 5]).putFloat((float) values[at + 6]);
            }
            return buffer.array();
        }
    }

    private static final class Points implements PointBatchV2 {
        private final int capacity;
        private double[] values;
        private int size;

        Points(int capacity) {
            this.capacity = checkCapacity(capacity);
            this.values = new double[Math.min(this.capacity, 64) * 3];
        }

        @Override
        public int add(double x, double y, double z) {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("TMCGI: a point needs finite coordinates");
            }
            if (size >= capacity) {
                throw new IllegalStateException("TMCGI: the batch has its " + capacity + " points");
            }
            int at = size * 3;
            if (at == values.length) {
                values = Arrays.copyOf(values, (int) Math.min(capacity * 3L, values.length * 2L));
            }
            values[at] = x;
            values[at + 1] = y;
            values[at + 2] = z;
            return size++;
        }

        @Override
        public int size() {
            return size;
        }

        @Override
        public int capacity() {
            return capacity;
        }

        @Override
        public PointBatchV2 clear() {
            size = 0;
            return this;
        }

        byte[] frame(int id) {
            ByteBuffer buffer = BridgeProtocol.sceneQuery(id, KIND_POINTS, 4 + 24 + 4 + size * 12);
            double x = values[0], y = values[1], z = values[2];
            buffer.putInt(0).putDouble(x).putDouble(y).putDouble(z).putInt(size);
            for (int at = 0; at < size * 3; at += 3) {
                buffer.putFloat((float) (values[at] - x)).putFloat((float) (values[at + 1] - y)).putFloat((float) (values[at + 2] - z));
            }
            return buffer.array();
        }
    }

    /** Far more than a batch may have is an error of the caller; a little more is dropped when it is submitted, as the API says. */
    private static int checkCapacity(int capacity) {
        if (capacity < 1 || capacity > 1 << 20) {
            throw new IllegalArgumentException("TMCGI: batch capacity " + capacity);
        }
        return capacity;
    }

    /** The results of a query while they come in, and then as the callback has them. */
    private abstract static class Results {
        final int size;
        /** How many rays or points have their result (the first ones). */
        int filled;
        int frame = -1;
        QueryStatusV2 status = QueryStatusV2.UNAVAILABLE;

        Results(int size) {
            this.size = size;
        }

        abstract void read(ByteBuffer in);

        final void check(int i) {
            if (i < 0 || i >= size) {
                throw new IndexOutOfBoundsException("TMCGI: " + i + " of " + size);
            }
        }
    }

    private static double unpack(short value) {
        return Math.max(-1.0, value / 32767.0);
    }

    private static final class Hits extends Results implements RayHitsV2 {
        /** Per segment: direction, distance, place, normal. */
        private static final int VALUES = 10;

        private final int ignored;
        /** What the results' places are relative to: the first ray's origin. */
        private final double originX;
        private final double originY;
        private final double originZ;
        /** The first segment of each ray, and one past the last ray's. */
        private final int[] first;
        private final boolean[] truncated;
        /** Per segment: via (2 bits), software (1), entering (1), snapped (1), kind (3). */
        private byte[] bits = new byte[16];
        private byte[] parent = new byte[16];
        private double[] values = new double[16 * VALUES];
        /** The block's coordinates, or the entity's id in the first one. */
        private int[] what = new int[16 * 3];

        Hits(Rays rays, int ignored) {
            super(rays.size);
            this.ignored = ignored;
            originX = rays.size == 0 ? 0 : rays.values[0];
            originY = rays.size == 0 ? 0 : rays.values[1];
            originZ = rays.size == 0 ? 0 : rays.values[2];
            first = new int[size + 1];
            truncated = new boolean[size];
        }

        @Override
        void read(ByteBuffer in) {
            int head = in.get() & 0xFF;
            int count = head & 0x7F;
            if (count > RayBatchV2.MAX_SEGMENTS) {
                throw new IllegalArgumentException("segments " + count);
            }
            int at = first[filled];
            if (at + count > bits.length) {
                int room = Math.max(at + count, bits.length * 2);
                bits = Arrays.copyOf(bits, room);
                parent = Arrays.copyOf(parent, room);
                values = Arrays.copyOf(values, room * VALUES);
                what = Arrays.copyOf(what, room * 3);
            }
            for (int s = 0; s < count; s++, at++) {
                bits[at] = in.get();
                int from = (in.get() & 0xFF) - 1;
                if (from >= s) {
                    throw new IllegalArgumentException("segment " + s + " starts at " + from);
                }
                parent[at] = (byte) from;
                int v = at * VALUES;
                values[v] = in.getFloat();
                values[v + 1] = in.getFloat();
                values[v + 2] = in.getFloat();
                HitKindV2 kind = kind(bits[at]);
                if (kind == HitKindV2.NONE) {
                    Arrays.fill(values, v + 3, v + VALUES, Double.NaN);
                    Arrays.fill(what, at * 3, at * 3 + 3, 0);
                    continue;
                }
                values[v + 3] = in.getFloat();
                values[v + 4] = originX + in.getFloat();
                values[v + 5] = originY + in.getFloat();
                values[v + 6] = originZ + in.getFloat();
                double nx = unpack(in.getShort()), ny = unpack(in.getShort()), nz = unpack(in.getShort());
                double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
                values[v + 7] = length > 0 ? nx / length : 0;
                values[v + 8] = length > 0 ? ny / length : 0;
                values[v + 9] = length > 0 ? nz / length : 0;
                boolean block = kind == HitKindV2.BLOCK || kind == HitKindV2.FLUID || kind == HitKindV2.BLOCK_ENTITY;
                what[at * 3] = block || kind == HitKindV2.ENTITY ? in.getInt() : 0;
                what[at * 3 + 1] = block ? in.getInt() : 0;
                what[at * 3 + 2] = block ? in.getInt() : 0;
            }
            truncated[filled] = (head & 0x80) != 0;
            first[filled + 1] = at;
        }

        private static HitKindV2 kind(byte bits) {
            int kind = (bits & 0xFF) >> 5;
            return kind < KINDS.length ? KINDS[kind] : HitKindV2.OTHER;
        }

        private int at(int i, int s) {
            if (s < 0 || s >= segmentCount(i)) {
                throw new IndexOutOfBoundsException("TMCGI: segment " + s + " of ray " + i + ", which has " + segmentCount(i));
            }
            return first[i] + s;
        }

        private double value(int i, int s, int which) {
            return values[at(i, s) * VALUES + which];
        }

        private double value(int i, int which) {
            return segmentCount(i) == 0 ? Double.NaN : value(i, 0, which);
        }

        private int block(int i, int s, int axis) {
            HitKindV2 kind = kind(i, s);
            return kind == HitKindV2.ENTITY ? 0 : what[at(i, s) * 3 + axis];
        }

        @Override
        public QueryStatusV2 status() {
            return status;
        }

        @Override
        public int frame() {
            return frame;
        }

        @Override
        public int ignoredOptions() {
            return ignored;
        }

        @Override
        public int size() {
            return size;
        }

        @Override
        public int segmentCount(int i) {
            check(i);
            return i < filled ? first[i + 1] - first[i] : 0;
        }

        @Override
        public boolean truncated(int i) {
            check(i);
            return i < filled && truncated[i];
        }

        @Override
        public int parent(int i, int s) {
            return parent[at(i, s)];
        }

        @Override
        public SegmentViaV2 via(int i, int s) {
            return VIAS[bits[at(i, s)] & 3];
        }

        @Override
        public TraceMethodV2 method(int i, int s) {
            return (bits[at(i, s)] & 4) != 0 ? TraceMethodV2.SOFTWARE : TraceMethodV2.HARDWARE;
        }

        @Override
        public double dirX(int i, int s) {
            return value(i, s, 0);
        }

        @Override
        public double dirY(int i, int s) {
            return value(i, s, 1);
        }

        @Override
        public double dirZ(int i, int s) {
            return value(i, s, 2);
        }

        @Override
        public double distance(int i, int s) {
            return value(i, s, 3);
        }

        @Override
        public double x(int i, int s) {
            return value(i, s, 4);
        }

        @Override
        public double y(int i, int s) {
            return value(i, s, 5);
        }

        @Override
        public double z(int i, int s) {
            return value(i, s, 6);
        }

        @Override
        public double nx(int i, int s) {
            return value(i, s, 7);
        }

        @Override
        public double ny(int i, int s) {
            return value(i, s, 8);
        }

        @Override
        public double nz(int i, int s) {
            return value(i, s, 9);
        }

        @Override
        public boolean entering(int i, int s) {
            return (bits[at(i, s)] & 8) != 0;
        }

        @Override
        public boolean snapped(int i, int s) {
            return (bits[at(i, s)] & 16) != 0;
        }

        @Override
        public HitKindV2 kind(int i, int s) {
            return kind(bits[at(i, s)]);
        }

        @Override
        public int blockX(int i, int s) {
            return block(i, s, 0);
        }

        @Override
        public int blockY(int i, int s) {
            return block(i, s, 1);
        }

        @Override
        public int blockZ(int i, int s) {
            return block(i, s, 2);
        }

        @Override
        public int entityId(int i, int s) {
            return kind(i, s) == HitKindV2.ENTITY ? what[at(i, s) * 3] : -1;
        }

        @Override
        public double distance(int i) {
            return value(i, 3);
        }

        @Override
        public double x(int i) {
            return value(i, 4);
        }

        @Override
        public double y(int i) {
            return value(i, 5);
        }

        @Override
        public double z(int i) {
            return value(i, 6);
        }

        @Override
        public double nx(int i) {
            return value(i, 7);
        }

        @Override
        public double ny(int i) {
            return value(i, 8);
        }

        @Override
        public double nz(int i) {
            return value(i, 9);
        }

        @Override
        public HitKindV2 kind(int i) {
            return segmentCount(i) == 0 ? HitKindV2.NONE : kind(i, 0);
        }

        @Override
        public int blockX(int i) {
            return segmentCount(i) == 0 ? 0 : block(i, 0, 0);
        }

        @Override
        public int blockY(int i) {
            return segmentCount(i) == 0 ? 0 : block(i, 0, 1);
        }

        @Override
        public int blockZ(int i) {
            return segmentCount(i) == 0 ? 0 : block(i, 0, 2);
        }

        @Override
        public int entityId(int i) {
            return segmentCount(i) == 0 ? -1 : entityId(i, 0);
        }
    }

    private static final class Samples extends Results implements DistanceSamplesV2 {
        /** Per point: distance, gradient; NaN where there is none. */
        private final float[] values;

        Samples(int size) {
            super(size);
            values = new float[size * 4];
        }

        @Override
        void read(ByteBuffer in) {
            int at = filled * 4;
            if (in.get() == 0) {
                Arrays.fill(values, at, at + 4, Float.NaN);
                return;
            }
            values[at] = in.getFloat();
            values[at + 1] = (float) unpack(in.getShort());
            values[at + 2] = (float) unpack(in.getShort());
            values[at + 3] = (float) unpack(in.getShort());
        }

        private double value(int i, int which) {
            check(i);
            return i < filled ? values[i * 4 + which] : Double.NaN;
        }

        @Override
        public QueryStatusV2 status() {
            return status;
        }

        @Override
        public int frame() {
            return frame;
        }

        @Override
        public int size() {
            return size;
        }

        @Override
        public boolean valid(int i) {
            return !Double.isNaN(value(i, 0));
        }

        @Override
        public double distance(int i) {
            return value(i, 0);
        }

        @Override
        public double gradX(int i) {
            return value(i, 1);
        }

        @Override
        public double gradY(int i) {
            return value(i, 2);
        }

        @Override
        public double gradZ(int i) {
            return value(i, 3);
        }
    }
}
