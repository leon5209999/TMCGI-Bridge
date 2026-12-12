package dev.leon.tmcgi.lamp;

import dev.leon.tmcgiue.api.*;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Checks the scene queries (API v4) against geometry that is known: rays all around the player, traced by the renderer and by Minecraft. Where Minecraft hits a whole
 * block, the distance, the block and the face must agree. {@code /tmcgiquery check hardware|software|snap}, {@code /tmcgiquery through hardware|software},
 * {@code /tmcgiquery distance}, {@code /tmcgiquery limits}.
 * <p>
 * {@code /tmcgiquery bench [heavy] hardware|software|mixed}: what a load like a sound engine's costs the renderer (see {@link Bench}).
 */
final class QueryTest {
    private static final int RAYS = 2000;
    private static final double REACH = 48;
    private static final double BENCH_REACH = 32;
    /** Rays a query, hits through, diffuse bounces from each entry, segments a ray at most: the normal load and the heavy one. */
    private static final int[] BENCH_NORMAL = {4096, 2, 3, 16};
    private static final int[] BENCH_HEAVY = {SceneQueryV2.MAX_RAYS, 4, 15, RayBatchV2.MAX_SEGMENTS};
    private static final int BENCH_IN_FLIGHT = SceneQueryV2.MAX_IN_FLIGHT;
    private static final long BENCH_IDLE = 3_000_000_000L;
    private static final long BENCH_WARM = 1_000_000_000L;
    private static final long BENCH_LOAD = 6_000_000_000L;

    private final Translator translator;

    QueryTest(Translator translator) {
        this.translator = translator;
    }

    void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("tmcgiquery")
                .then(ClientCommands.literal("check")
                        .then(ClientCommands.literal("hardware").executes(c -> check(TraceV2.of(TraceMethodV2.HARDWARE), 2)))
                        .then(ClientCommands.literal("software").executes(c -> check(TraceV2.of(TraceMethodV2.SOFTWARE), 50)))
                        .then(ClientCommands.literal("snap").executes(c -> check(TraceV2.of(TraceMethodV2.SOFTWARE).snapEntry(true), 2))))
                .then(ClientCommands.literal("through")
                        .then(ClientCommands.literal("hardware").executes(c -> through(TraceMethodV2.HARDWARE)))
                        .then(ClientCommands.literal("software").executes(c -> through(TraceMethodV2.SOFTWARE))))
                .then(ClientCommands.literal("distance").executes(c -> distance()))
                .then(ClientCommands.literal("limits").executes(c -> limits()))
                .then(ClientCommands.literal("bench")
                        .then(ClientCommands.literal("hardware").executes(c -> bench(TraceV2.of(TraceMethodV2.HARDWARE), false)))
                        .then(ClientCommands.literal("software").executes(c -> bench(TraceV2.of(TraceMethodV2.SOFTWARE), false)))
                        .then(ClientCommands.literal("mixed").executes(c -> bench(TraceV2.of(TraceMethodV2.HARDWARE).reflectionMethod(TraceMethodV2.SOFTWARE), false)))
                        .then(ClientCommands.literal("heavy")
                                .then(ClientCommands.literal("hardware").executes(c -> bench(TraceV2.of(TraceMethodV2.HARDWARE), true)))
                                .then(ClientCommands.literal("software").executes(c -> bench(TraceV2.of(TraceMethodV2.SOFTWARE), true)))
                                .then(ClientCommands.literal("mixed").executes(c -> bench(TraceV2.of(TraceMethodV2.HARDWARE).reflectionMethod(TraceMethodV2.SOFTWARE), true)))))));
    }

    /** The i-th of n directions spread evenly over the sphere, in Minecraft's axes. */
    private static Vec3 direction(int i, int n) {
        double y = 1 - 2 * (i + 0.5) / n, r = Math.sqrt(1 - y * y), a = Math.PI * (1 + Math.sqrt(5)) * i;
        return new Vec3(r * Math.cos(a), y, r * Math.sin(a));
    }

    private RayBatchV2 sphere(SceneQueryV2 query, Vec3 eye) {
        return sphere(query, eye, RAYS, REACH);
    }

    private static RayBatchV2 sphere(SceneQueryV2 query, Vec3 eye, int count, double reach) {
        RayBatchV2 rays = query.rays(count);
        double[] from = SpaceV2.fromMinecraft(eye.x, eye.y, eye.z);
        for (int i = 0; i < count; i++) {
            Vec3 d = direction(i, count);
            double[] to = SpaceV2.directionFromMinecraft(d.x, d.y, d.z);
            rays.add(from[0], from[1], from[2], to[0], to[1], to[2], reach * SpaceV2.CM_PER_BLOCK);
        }
        return rays;
    }

    /** tolerance: centimetres. */
    private int check(TraceV2 trace, double tolerance) {
        Minecraft mc = Minecraft.getInstance();
        SceneQueryV2 query = ready(trace.method());
        if (query == null) {
            return 0;
        }
        Vec3 eye = mc.player.getEyePosition();
        BlockHitResult[] expected = new BlockHitResult[RAYS];
        for (int i = 0; i < RAYS; i++) {
            expected[i] = mc.level.clip(new ClipContext(eye, eye.add(direction(i, RAYS).scale(REACH)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        }
        query.submit(sphere(query, eye), trace, hits -> {
            int compared = 0, good = 0, missed = 0, wrongBlock = 0, wrongFace = 0, shown = 0;
            double sum = 0, worst = 0;
            for (int i = 0; i < hits.size(); i++) {
                BlockHitResult e = expected[i];
                if (hits.segmentCount(i) == 0 || e.getType() != HitResult.Type.BLOCK || mc.level == null || !mc.level.getBlockState(e.getBlockPos()).isCollisionShapeFullBlock(mc.level, e.getBlockPos())) {
                    continue;
                }
                compared++;
                BlockPos at = e.getBlockPos();
                double length = e.getLocation().distanceTo(eye) * SpaceV2.CM_PER_BLOCK;
                if (hits.kind(i) == HitKindV2.NONE) {
                    missed++;
                } else {
                    double off = Math.abs(hits.distance(i) - length);
                    sum += off;
                    worst = Math.max(worst, off);
                    boolean block = hits.blockX(i) == at.getX() && hits.blockY(i) == at.getY() && hits.blockZ(i) == at.getZ();
                    double[] n = SpaceV2.directionFromMinecraft(e.getDirection().getStepX(), e.getDirection().getStepY(), e.getDirection().getStepZ());
                    boolean face = hits.nx(i) * n[0] + hits.ny(i) * n[1] + hits.nz(i) * n[2] > 0.9;
                    wrongBlock += block ? 0 : 1;
                    wrongFace += face ? 0 : 1;
                    if (off <= tolerance && block && face) {
                        good++;
                        continue;
                    }
                }
                if (shown++ < 3) {
                    say(String.format(Locale.ROOT, "  ray %d: expected %.1f cm at %s %s, got %s %.1f cm at %d %d %d", i, length, at.toShortString(), e.getDirection(), hits.kind(i),
                            hits.distance(i), hits.blockX(i), hits.blockY(i), hits.blockZ(i)));
                }
            }
            say(String.format(Locale.ROOT, "%s%s %s: %d of %d rays on whole blocks agree within %.0f cm (missed %d, other block %d, other face %d; off by %.2f cm on average, %.2f at most)",
                    trace.method(), trace.snapEntry() ? " snapped" : "", hits.status(), good, compared, tolerance, missed, wrongBlock, wrongFace, compared > missed ? sum / (compared - missed) : 0, worst));
        });
        return 1;
    }

    /** Through everything: along each ray, entering and leaving must take turns (from the open air), each part must begin at the hit before. */
    private int through(TraceMethodV2 method) {
        SceneQueryV2 query = ready(method);
        if (query == null) {
            return 0;
        }
        Vec3 eye = Minecraft.getInstance().player.getEyePosition();
        query.submit(sphere(query, eye).maxSegments(16), TraceV2.of(method).primary(PrimaryV2.PENETRATE, 16), hits -> {
            int turns = 0, broken = 0, parents = 0, segments = 0, truncated = 0;
            for (int i = 0; i < hits.size(); i++) {
                truncated += hits.truncated(i) ? 1 : 0;
                for (int s = 0; s < hits.segmentCount(i); s++) {
                    segments++;
                    parents += hits.parent(i, s) == s - 1 ? 0 : 1;
                    if (s > 0 && hits.kind(i, s) != HitKindV2.NONE) {
                        if (hits.entering(i, s) != hits.entering(i, s - 1)) {
                            turns++;
                        } else {
                            broken++;
                        }
                    }
                }
            }
            say(String.format(Locale.ROOT, "%s %s: %d segments, in and out take turns %d times, not %d times (one-sided or crossing models), wrong parents %d (must be 0), truncated %d",
                    method, hits.status(), segments, turns, broken, parents, truncated));
        });
        return 1;
    }

    private int distance() {
        SceneQueryV2 query = ready(TraceMethodV2.SOFTWARE);
        if (query == null) {
            return 0;
        }
        Vec3 eye = Minecraft.getInstance().player.getEyePosition();
        double[] at = SpaceV2.fromMinecraft(eye.x, eye.y, eye.z);
        // From near the ground (1.5 blocks below the eyes) to 2 blocks above them; "true" is Minecraft's own distance to the nearest block shape, for comparing.
        // Within 1 block of a surface the two agree; farther the renderer says at least that much (somewhat less than the truth).
        double[] offsets = {-150, -125, -100, -75, -50, -25, 0, 50, 100, 150, 200};
        PointBatchV2 points = query.points(offsets.length);
        for (double offset : offsets) {
            points.add(at[0], at[1], at[2] + offset);
        }
        Level level = Minecraft.getInstance().level;
        double[] truth = new double[offsets.length];
        for (int i = 0; i < offsets.length; i++) {
            truth[i] = trueDistance(level, eye.add(0, offsets[i] / 100.0, 0), 4.0) * 100.0;
        }
        query.sampleDistance(points, samples -> {
            StringBuilder text = new StringBuilder("Distance from 1.5 blocks below the eyes to 2 above, " + samples.status() + " (renderer / true):");
            for (int i = 0; i < samples.size(); i++) {
                text.append(String.format(Locale.ROOT, " [%+.0f]", offsets[i]));
                text.append(samples.valid(i) ? String.format(Locale.ROOT, " %.0f/%.0f cm (%.1f %.1f %.1f)", samples.distance(i), truth[i], samples.gradX(i), samples.gradY(i), samples.gradZ(i))
                        : String.format(Locale.ROOT, " -/%.0f", truth[i]));
            }
            say(text + ". True: to the nearest block shape, up to 400 cm.");
        });
        return 1;
    }

    /** In blocks, to the nearest block outline shape within reach (reach when none); 0 inside one. */
    private static double trueDistance(Level level, Vec3 point, double reach) {
        double best = reach;
        int r = (int) Math.ceil(reach);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int cx = (int) Math.floor(point.x), cy = (int) Math.floor(point.y), cz = (int) Math.floor(point.z);
        for (int x = cx - r; x <= cx + r; x++) {
            for (int y = cy - r; y <= cy + r; y++) {
                for (int z = cz - r; z <= cz + r; z++) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) {
                        continue;
                    }
                    for (AABB box : state.getShape(level, pos).toAabbs()) {
                        AABB at = box.move(pos);
                        double dx = Math.max(Math.max(at.minX - point.x, point.x - at.maxX), 0);
                        double dy = Math.max(Math.max(at.minY - point.y, point.y - at.maxY), 0);
                        double dz = Math.max(Math.max(at.minZ - point.z, point.z - at.maxZ), 0);
                        best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz));
                    }
                }
            }
        }
        return best;
    }

    /** One query more than may be under way: the last must be DROPPED, each callback must come once. */
    private int limits() {
        SceneQueryV2 query = ready(null);
        if (query == null) {
            return 0;
        }
        TraceMethodV2 method = query.supports(TraceMethodV2.HARDWARE) ? TraceMethodV2.HARDWARE : TraceMethodV2.SOFTWARE;
        StringBuilder answers = new StringBuilder();
        int[] left = {SceneQueryV2.MAX_IN_FLIGHT + 1};
        Vec3 eye = Minecraft.getInstance().player.getEyePosition();
        for (int i = 0; i <= SceneQueryV2.MAX_IN_FLIGHT; i++) {
            int n = i;
            query.submit(sphere(query, eye), TraceV2.of(method), hits -> {
                answers.append(' ').append(n).append(':').append(hits.status());
                if (--left[0] == 0) {
                    say("Answers (the last one DROPPED, the others OK):" + answers);
                }
            });
        }
        return 1;
    }

    private Bench bench;

    private int bench(TraceV2 trace, boolean heavy) {
        SceneQueryV2 query = ready(trace.method());
        if (query == null) {
            return 0;
        }
        if (!query.supports(trace.reflectionMethod())) {
            say(trace.reflectionMethod() + " is not available now.");
            return 0;
        }
        if (bench != null) {
            say("A bench is still running.");
            return 0;
        }
        bench = new Bench(query, trace, Minecraft.getInstance().player.getEyePosition(), heavy ? BENCH_HEAVY : BENCH_NORMAL);
        bench.start();
        return 1;
    }

    /**
     * A load like a sound engine's ({@link #BENCH_NORMAL}): 4096 rays all around the eyes, each through up to 2 hits (walls between the source and the ear) with 3
     * diffuse bounces from every entry (the reverberation), within 2 chunks, at most 16 segments a ray. Heavy ({@link #BENCH_HEAVY}): 8192 rays, through 4 hits, 15
     * bounces, 64 segments a ray: every ray counts 64 against the budget and uses far more of it, so it fills a budget raised to the most (256k) too. First a few seconds of 1-ray queries, which cost nothing, to see the
     * renderer's frame rate without the load (from the frame numbers of the results); then {@link #BENCH_IN_FLIGHT} such queries kept under way, enough to fill the
     * default budget every frame (32k segments, counted as the most a ray can use: 8 here, so 4096 rays a frame; an answer takes some frames, and 3 queries of 2048
     * rays, the first version, filled only about a fifth of it). The difference in the renderer's frame time is what the rays cost on the graphics card, as long as the renderer
     * is held up by the graphics card and not limited by the frame rate cap or by its CPU. The player should keep still: run it in a cave and in the open.
     */
    private final class Bench {
        private final SceneQueryV2 query;
        private final TraceV2 trace;
        private final RayBatchV2 one;
        private final RayBatchV2 load;
        private final int rays;
        private final int cost;
        private final int maxSegments;
        private final Span idle = new Span();
        private final Span loaded = new Span();
        private final Map<QueryStatusV2, Integer> statuses = new EnumMap<>(QueryStatusV2.class);
        private long begin;
        private long loadBegin;
        private int inFlight;
        private boolean stopping;
        private String problem;
        private long queries;
        private long segments;
        private long truncated;
        private long latency;

        Bench(SceneQueryV2 query, TraceV2 trace, Vec3 eye, int[] spec) {
            this.query = query;
            rays = spec[0];
            maxSegments = spec[3];
            cost = Math.min(spec[3], spec[1] * (1 + spec[2]));
            this.trace = TraceV2.of(trace.method()).primary(PrimaryV2.PENETRATE, spec[1]).reflection(ReflectionV2.DIFFUSE, spec[2]).reflectionMethod(trace.reflectionMethod());
            one = query.rays(1);
            double[] from = SpaceV2.fromMinecraft(eye.x, eye.y, eye.z);
            one.add(from[0], from[1], from[2], 0, 0, 1, SpaceV2.CM_PER_BLOCK);
            load = sphere(query, eye, rays, BENCH_REACH).maxSegments(spec[3]);
        }

        void start() {
            say(String.format(Locale.ROOT, "Bench %s: %d rays, through %d hits, %d diffuse bounces, %.0f blocks, %d segments at most (counted %d each); %d s without, then %d s with the load. Keep still.",
                    describe(), rays, trace.maxHits(), trace.reflectionCount(), BENCH_REACH, maxSegments, cost, BENCH_IDLE / 1_000_000_000L, (BENCH_WARM + BENCH_LOAD) / 1_000_000_000L));
            begin = System.nanoTime();
            idle();
        }

        private String describe() {
            return trace.method() == trace.reflectionMethod() ? trace.method().toString() : trace.method() + " with " + trace.reflectionMethod() + " bounces";
        }

        private void idle() {
            query.submit(one, trace, hits -> {
                if (!check(hits.status())) {
                    finish();
                    return;
                }
                idle.add(hits.frame());
                if (System.nanoTime() - begin < BENCH_IDLE) {
                    idle();
                    return;
                }
                loadBegin = System.nanoTime();
                for (int k = 0; k < BENCH_IN_FLIGHT; k++) {
                    loadOne();
                }
            });
        }

        private void loadOne() {
            inFlight++;
            long sent = System.nanoTime();
            query.submit(load, trace, hits -> {
                inFlight--;
                long now = System.nanoTime();
                stopping |= !check(hits.status()) || now - loadBegin >= BENCH_WARM + BENCH_LOAD;
                if (now - loadBegin >= BENCH_WARM && hits.status() == QueryStatusV2.OK) {
                    loaded.add(hits.frame());
                    queries++;
                    latency += now - sent;
                    for (int i = 0; i < hits.size(); i++) {
                        segments += hits.segmentCount(i);
                        truncated += hits.truncated(i) ? 1 : 0;
                    }
                }
                if (!stopping) {
                    loadOne();
                } else if (inFlight == 0) {
                    finish();
                }
            });
        }

        private boolean check(QueryStatusV2 status) {
            statuses.merge(status, 1, Integer::sum);
            if (Minecraft.getInstance().level == null || !translator.active()) {
                problem = "the world or the renderer went away";
            } else if (status != QueryStatusV2.OK) {
                problem = "a query came back " + status;
            }
            return problem == null;
        }

        private void finish() {
            bench = null;
            if (problem != null) {
                say("Bench " + describe() + " stopped: " + problem + ". Answers: " + statuses);
                return;
            }
            double idleFps = idle.rate(), loadedFps = loaded.rate();
            double seconds = loaded.seconds();
            long frames = loaded.frames();
            say(String.format(Locale.ROOT, "Bench %s: renderer %.1f fps (%.2f ms) without, %.1f fps (%.2f ms) with the load: %+.2f ms a frame.", describe(), idleFps,
                    1000 / idleFps, loadedFps, 1000 / loadedFps, 1000 / loadedFps - 1000 / idleFps));
            double perFrame = frames > 0 ? (double) queries * rays / frames : 0;
            say(String.format(Locale.ROOT, "  %d queries in %.1f s: %.0f rays/s, %.0f a frame (counted %.0fk segments a frame: the budget, when it is about the setting), %.0f segments/s, %.0f traced a frame (%.1f a ray), %.1f%% of rays cut short; %.0f ms from submit to answer.",
                    queries, seconds, queries * rays / seconds, perFrame, perFrame * cost / 1024, segments / seconds, frames > 0 ? (double) segments / frames : 0,
                    queries > 0 ? (double) segments / ((double) queries * rays) : 0, queries > 0 ? 100.0 * truncated / ((double) queries * rays) : 0,
                    queries > 0 ? latency / 1e6 / queries : 0));
            say(String.format(Locale.ROOT, "  Minecraft %d fps. A difference within about 0.3 ms is noise; none at all can mean the renderer waits for its frame rate cap.",
                    Minecraft.getInstance().getFps()));
        }
    }

    /** The renderer's frames seen in results over time. */
    private static final class Span {
        private int firstFrame = -1;
        private int lastFrame = -1;
        private long firstTime;
        private long lastTime;

        void add(int frame) {
            if (frame < 0) {
                return;
            }
            long now = System.nanoTime();
            if (firstFrame < 0) {
                firstFrame = frame;
                firstTime = now;
            }
            lastFrame = frame;
            lastTime = now;
        }

        long frames() {
            return firstFrame < 0 ? 0 : lastFrame - firstFrame;
        }

        double seconds() {
            return (lastTime - firstTime) / 1e9;
        }

        double rate() {
            return seconds() > 0 ? frames() / seconds() : 0;
        }
    }

    private SceneQueryV2 ready(TraceMethodV2 method) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !translator.active()) {
            say("Join a world first, with TMCGI API v4.");
            return null;
        }
        SceneQueryV2 query = translator.sceneQueryV2();
        if (!query.available() || method != null && !query.supports(method)) {
            say((method == null ? "Scene queries are" : method + " is") + " not available now.");
            return null;
        }
        return query;
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[query] " + text));
        }
    }
}
