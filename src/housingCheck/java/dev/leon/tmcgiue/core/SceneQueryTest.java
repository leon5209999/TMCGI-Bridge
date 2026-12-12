package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.DistanceSamplesV2;
import dev.leon.tmcgiue.api.HitKindV2;
import dev.leon.tmcgiue.api.PointBatchV2;
import dev.leon.tmcgiue.api.PrimaryV2;
import dev.leon.tmcgiue.api.QueryStatusV2;
import dev.leon.tmcgiue.api.QueryTicketV2;
import dev.leon.tmcgiue.api.RayBatchV2;
import dev.leon.tmcgiue.api.RayHitsV2;
import dev.leon.tmcgiue.api.ReflectionV2;
import dev.leon.tmcgiue.api.SceneQueryV2;
import dev.leon.tmcgiue.api.SegmentViaV2;
import dev.leon.tmcgiue.api.TraceMethodV2;
import dev.leon.tmcgiue.api.TraceV2;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** Scene queries (API v4): the SCENE_QUERY and SCENE_RESULT frames, the limits, and that every query gets its callback exactly once. */
public final class SceneQueryTest implements SceneQueryStore.Link, SceneQueryStore.Owner {
    private final long[] clock = {1};
    private final SceneQueryStore store = new SceneQueryStore(() -> clock[0]);
    private final SceneQueryV2 query = store.query(this);
    private final List<byte[]> sent = new ArrayList<>();
    private boolean showing = true;
    private boolean active = true;
    private int epoch = 1;
    private int errors;
    private RayHitsV2 hits;
    private DistanceSamplesV2 samples;
    private int calls;

    public static void main(String[] args) {
        new SceneQueryTest().run();
    }

    private void run() {
        // The frames' numbers are the enums' order.
        check(HitKindV2.OTHER.ordinal() == 6 && HitKindV2.FAR_TERRAIN.ordinal() == 5 && HitKindV2.BLOCK_ENTITY.ordinal() == 4 && HitKindV2.ENTITY.ordinal() == 3, "kinds");
        check(SegmentViaV2.DIFFUSE.ordinal() == 3 && SegmentViaV2.SPECULAR.ordinal() == 2 && SegmentViaV2.THROUGH.ordinal() == 1, "vias");
        check(TraceMethodV2.SOFTWARE.ordinal() == 1 && PrimaryV2.PENETRATE.ordinal() == 1 && ReflectionV2.DIFFUSE.ordinal() == 2, "trace");

        RayBatchV2 rays = query.rays(4);
        rays.add(0, 0, 0, 1, 0, 0, 100);
        check(!query.available(), "nothing said: not available");
        submit(rays, TraceV2.of(TraceMethodV2.HARDWARE));
        check(calls == 0, "not before dispatch");
        ended(QueryStatusV2.UNAVAILABLE);
        store.link = this;
        capabilities(SceneQueryStore.CAN_SOFTWARE);
        check(query.available() && query.supports(TraceMethodV2.SOFTWARE) && !query.supports(TraceMethodV2.HARDWARE), "software only");
        submit(rays, TraceV2.of(TraceMethodV2.SOFTWARE).reflection(ReflectionV2.SPECULAR, 2).reflectionMethod(TraceMethodV2.HARDWARE));
        ended(QueryStatusV2.UNSUPPORTED);
        capabilities(SceneQueryStore.CAN_SOFTWARE | SceneQueryStore.CAN_HARDWARE);

        // A whole query: places far from the world's origin, normalised directions, the trace.
        rays = query.rays(4).options(RayBatchV2.HIT_ENTITIES).maxSegments(5);
        check(rays.add(3.0e9, -2.0e9, 6400, 0, 0, -10, 1.0e9) == 0 && rays.add(3.0e9 + 50, -2.0e9, 6400, 3, 4, 0, 500) == 1, "indices");
        QueryTicketV2 ticket = submit(rays, TraceV2.of(TraceMethodV2.HARDWARE).primary(PrimaryV2.PENETRATE, 8).reflection(ReflectionV2.DIFFUSE, 3)
            .reflectionMethod(TraceMethodV2.SOFTWARE).seed(-5).snapEntry(true));
        rays.clear();
        ByteBuffer f = take();
        int id = f.getInt();
        check(f.get() == SceneQueryStore.KIND_RAYS && f.getInt() == 1, "rays, entities");
        check(f.get() == 0 && f.get() == 1 && f.get() == 8 && f.get() == 2 && f.get() == 3 && f.get() == 1 && f.get() == 1 && f.get() == 5 && f.getLong() == -5, "trace");
        check(f.getDouble() == 3.0e9 && f.getDouble() == -2.0e9 && f.getDouble() == 6400 && f.getInt() == 2, "origin and count");
        check(f.getFloat() == 0 && f.getFloat() == 0 && f.getFloat() == 0 && f.getFloat() == 0 && f.getFloat() == 0 && f.getFloat() == -1 && f.getFloat() == 25600, "first ray");
        check(f.getFloat() == 50 && f.getFloat() == 0 && f.getFloat() == 0 && f.getFloat() == 0.6f && f.getFloat() == 0.8f && f.getFloat() == 0 && f.getFloat() == 500, "second ray");
        check(!f.hasRemaining(), "nothing after");

        // The answer in two parts: ray 0 a block, then through it nothing more; ray 1 an entity, truncated.
        ByteBuffer r = result(id, SceneQueryStore.STATE_MORE, 77, 0, 1);
        r.put((byte) 2);
        segment(r, 0, false, true, 1, -1, 0, 0, -1).putFloat(120).putFloat(0).putFloat(0).putFloat(-120);
        normal(r, 0, 0, 1).putInt(30000000).putInt(62).putInt(-20000000);
        segment(r, 1, false, false, 0, 0, 0, 0, -1);
        receive(r);
        store.dispatch();
        check(calls == 0 && !ticket.done(), "more to come");
        r = result(id, SceneQueryStore.STATE_OK, 78, 1, 1);
        r.put((byte) (1 | 0x80));
        segment(r, 0, true, true, 3, -1, 0.6f, 0.8f, 0).putFloat(10).putFloat(56).putFloat(8).putFloat(0);
        normal(r, -1, 0, 0).putInt(4711);
        receive(r);
        ended(QueryStatusV2.OK);
        check(ticket.done() && hits.size() == 2 && hits.frame() == 78 && hits.ignoredOptions() == 0, "whole");
        check(hits.segmentCount(0) == 2 && !hits.truncated(0) && hits.segmentCount(1) == 1 && hits.truncated(1), "segments");
        check(hits.kind(0) == HitKindV2.BLOCK && hits.blockX(0) == 30000000 && hits.blockY(0) == 62 && hits.blockZ(0) == -20000000 && hits.entityId(0) == -1, "block");
        check(hits.distance(0) == 120 && hits.x(0) == 3.0e9 && hits.z(0) == 6280 && Math.abs(hits.nz(0) - 1) < 1e-6 && hits.entering(0, 0), "place");
        check(hits.parent(0, 0) == -1 && hits.parent(0, 1) == 0 && hits.via(0, 1) == SegmentViaV2.THROUGH && hits.kind(0, 1) == HitKindV2.NONE, "second segment");
        check(Double.isNaN(hits.distance(0, 1)) && Double.isNaN(hits.x(0, 1)) && hits.dirZ(0, 1) == -1 && hits.blockX(0, 1) == 0, "it hit nothing");
        check(hits.kind(1) == HitKindV2.ENTITY && hits.entityId(1) == 4711 && hits.blockX(1) == 0 && hits.method(1, 0) == TraceMethodV2.SOFTWARE, "entity");
        try {
            hits.distance(1, 1);
            throw new AssertionError("a segment that is not there");
        } catch (IndexOutOfBoundsException expected) {
        }
        receive(result(id, SceneQueryStore.STATE_OK, 79, 0, 0));
        store.dispatch();
        check(calls == 0, "once only");

        // Software only: the entities option does not count.
        submit(one().options(RayBatchV2.HIT_ENTITIES), TraceV2.of(TraceMethodV2.SOFTWARE));
        f = take();
        receive(result(f.getInt(), SceneQueryStore.STATE_PARTIAL, 5, 0, 0));
        ended(QueryStatusV2.PARTIAL);
        check(hits.ignoredOptions() == RayBatchV2.HIT_ENTITIES && hits.segmentCount(0) == 0 && hits.kind(0) == HitKindV2.NONE && Double.isNaN(hits.distance(0)), "no result");

        // Points.
        PointBatchV2 points = query.points(100);
        for (int i = 0; i < 100; i++) {
            points.add(i, 2 * i, 3 * i);
        }
        query.sampleDistance(points, s -> {
            samples = s;
            calls++;
        });
        f = take();
        id = f.getInt();
        check(f.get() == SceneQueryStore.KIND_POINTS && f.getInt() == 0 && f.getDouble() == 0 && f.getDouble() == 0 && f.getDouble() == 0 && f.getInt() == 100 && f.remaining() == 1200, "points");
        r = result(id, SceneQueryStore.STATE_OK, 9, 0, 100);
        for (int i = 0; i < 100; i++) {
            if (i % 2 == 0) {
                normal(r.put((byte) 1).putFloat(i), 0, 0, -1);
            } else {
                r.put((byte) 0);
            }
        }
        receive(r);
        ended(QueryStatusV2.OK);
        check(samples.valid(98) && samples.distance(98) == 98 && samples.gradZ(98) == -1 && !samples.valid(99) && Double.isNaN(samples.distance(99)), "distances");

        // Limits, and empty batches.
        submit(query.rays(1), TraceV2.of(TraceMethodV2.HARDWARE));
        ended(QueryStatusV2.OK);
        RayBatchV2 big = query.rays(SceneQueryV2.MAX_RAYS + 1);
        for (int i = 0; i <= SceneQueryV2.MAX_RAYS; i++) {
            big.add(0, 0, 0, 1, 0, 0, 1);
        }
        submit(big, TraceV2.of(TraceMethodV2.HARDWARE));
        ended(QueryStatusV2.DROPPED);
        check(sent.isEmpty(), "nothing sent");
        QueryTicketV2 last = null;
        for (int i = 0; i < SceneQueryV2.MAX_IN_FLIGHT; i++) {
            last = submit(one(), TraceV2.of(TraceMethodV2.HARDWARE));
        }
        submit(one(), TraceV2.of(TraceMethodV2.HARDWARE));
        ended(QueryStatusV2.DROPPED);
        sent.clear();
        last.cancel();
        last.cancel();
        f = take();
        f.getInt();
        check(f.get() == SceneQueryStore.KIND_CANCEL && !f.hasRemaining(), "the renderer is told");
        ended(QueryStatusV2.PARTIAL);

        // The rest is lost with the connection, each once.
        epoch++;
        calls = 0;
        store.dispatch();
        check(calls == SceneQueryV2.MAX_IN_FLIGHT - 1 && hits.status() == QueryStatusV2.UNAVAILABLE, "lost: " + calls);
        check(!query.available(), "a new connection says what it can itself");
        capabilities(3);

        // The translator is paused, the renderer falls silent, the answer is broken, the player switches it off.
        submit(one(), TraceV2.of(TraceMethodV2.HARDWARE));
        active = false;
        ended(QueryStatusV2.UNAVAILABLE);
        active = true;
        submit(one(), TraceV2.of(TraceMethodV2.HARDWARE));
        clock[0] += 5_000_000_000L;
        calls = 0;
        store.dispatch();
        check(calls == 0, "five seconds are not silence");
        clock[0] += 6_000_000_000L;
        ended(QueryStatusV2.PARTIAL);
        sent.clear();
        submit(one(), TraceV2.of(TraceMethodV2.HARDWARE));
        receive(result(take().getInt(), SceneQueryStore.STATE_OK, 1, 0, 1).put((byte) 3));
        ended(QueryStatusV2.PARTIAL);
        submit(one(), TraceV2.of(TraceMethodV2.HARDWARE));
        store.enabled = false;
        ended(QueryStatusV2.UNAVAILABLE);
        submit(one(), TraceV2.of(TraceMethodV2.HARDWARE));
        ended(QueryStatusV2.UNAVAILABLE);
        store.enabled = true;

        // An exception is the translator's, and the next callbacks still run.
        sent.clear();
        query.submit(one(), TraceV2.of(TraceMethodV2.HARDWARE), h -> {
            throw new IllegalStateException("translator");
        });
        receive(result(take().getInt(), SceneQueryStore.STATE_UNSUPPORTED, 0, 0, 0));
        submit(one(), TraceV2.of(TraceMethodV2.HARDWARE));
        receive(result(take().getInt(), SceneQueryStore.STATE_UNAVAILABLE, 0, 0, 0));
        ended(QueryStatusV2.UNAVAILABLE);
        check(errors == 1, "one error");
        // A callback that asks again at once, with nothing there to answer: one a dispatch, no endless loop.
        showing = false;
        int[] again = {0};
        ask(again);
        store.dispatch();
        store.dispatch();
        check(again[0] == 2, "again with the next dispatch: " + again[0]);
        System.out.println("SceneQueryTest passed");
    }

    private void ask(int[] count) {
        query.submit(one(), TraceV2.of(TraceMethodV2.HARDWARE), h -> {
            count[0]++;
            ask(count);
        });
    }

    private RayBatchV2 one() {
        RayBatchV2 rays = query.rays(1);
        rays.add(0, 0, 0, 1, 0, 0, 100);
        return rays;
    }

    private QueryTicketV2 submit(RayBatchV2 rays, TraceV2 trace) {
        return query.submit(rays, trace, h -> {
            hits = h;
            calls++;
        });
    }

    /** Dispatches: exactly one callback, with this status. */
    private void ended(QueryStatusV2 status) {
        calls = 0;
        hits = null;
        samples = null;
        store.dispatch();
        check(calls == 1, "one callback, got " + calls);
        QueryStatusV2 got = hits != null ? hits.status() : samples.status();
        check(got == status, "status " + got + ", expected " + status);
        calls = 0;
    }

    private void capabilities(int flags) {
        store.capabilities(ByteBuffer.wrap(new byte[] {(byte) flags}));
    }

    private ByteBuffer take() {
        check(sent.size() == 1, "one frame sent, got " + sent.size());
        byte[] frame = sent.remove(0);
        ByteBuffer b = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        check(b.getInt() == frame.length - 4 && b.get() == BridgeProtocol.SCENE_QUERY, "SCENE_QUERY");
        return b;
    }

    private static ByteBuffer result(int id, int state, int frame, int first, int count) {
        return ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN).putInt(id).put((byte) state).putInt(frame).putInt(first).putInt(count);
    }

    private static ByteBuffer segment(ByteBuffer b, int via, boolean software, boolean entering, int kind, int parent, float x, float y, float z) {
        return b.put((byte) (via | (software ? 4 : 0) | (entering ? 8 : 0) | kind << 5)).put((byte) (parent + 1)).putFloat(x).putFloat(y).putFloat(z);
    }

    private static ByteBuffer normal(ByteBuffer b, int x, int y, int z) {
        return b.putShort((short) (x * 32767)).putShort((short) (y * 32767)).putShort((short) (z * 32767));
    }

    private void receive(ByteBuffer b) {
        store.received(b.flip());
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    @Override
    public boolean showing() {
        return showing;
    }

    @Override
    public int generation() {
        return epoch;
    }

    @Override
    public int epoch() {
        return epoch;
    }

    @Override
    public void send(byte[] frame) {
        sent.add(frame);
    }

    @Override
    public boolean active() {
        return active;
    }

    @Override
    public void run(Runnable callback) {
        try {
            callback.run();
        } catch (RuntimeException e) {
            errors++;
        }
    }
}
