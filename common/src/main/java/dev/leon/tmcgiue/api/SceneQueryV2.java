package dev.leon.tmcgiue.api;

import java.util.function.Consumer;

/**
 * Asks the renderer about the geometry of its scene (API v4): what rays hit ({@link #submit}), and how far points are from the nearest surface
 * ({@link #sampleDistance}). Places and lengths are in the V2 space ({@link SpaceV2}: Unreal's axes, centimetres, Minecraft's world origin); blocks are named by
 * Minecraft's block coordinates: look their state up in your own world.
 *
 * <pre>{@code
 * SceneQueryV2 query = translator.sceneQueryV2();
 * if (query.supports(TraceMethodV2.HARDWARE)) {
 *     RayBatchV2 rays = query.rays(1);
 *     rays.add(x, y, z, 0, 0, -1, 5000);
 *     query.submit(rays, TraceV2.of(TraceMethodV2.HARDWARE), hits -> {
 *         if (hits.kind(0) == HitKindV2.BLOCK) { ... hits.blockX(0) ... }
 *     });
 * }
 * }</pre>
 *
 * <p><b>Results come later</b>: usually 1 to 3 frames, as a callback on the client's main (render) thread. Every submitted query gets its callback exactly once,
 * whatever happens ({@link QueryStatusV2}); one that cannot be traced at all gets it with the next frame, or with the next client tick when no frame is drawn. An
 * exception thrown by the callback counts as an error of the translator.
 *
 * <p><b>What the methods see.</b> {@link TraceMethodV2#HARDWARE} is exact to the triangle and hits blocks near and far, fluid surfaces, what is drawn as an entity,
 * and the far terrain where the renderer traces it. {@link TraceMethodV2#SOFTWARE} sees only the blocks of the near chunks: rays go through entities, block entities,
 * translators' models and everything in the far chunks, and through what is thinner than half a block (fence posts, panes, bars, carpets) once inside its block.
 * Glass, ice and other translucent blocks are ordinary geometry for both.
 *
 * <p><b>Fluids with SOFTWARE</b>: rays go through water, lava and all other fluids; there is never a {@link HitKindV2#FLUID}. When you need them, walk the same ray
 * block by block through your own world (a block DDA in Minecraft's coordinates, {@link SpaceV2#toMinecraft}), intersect it with the fluid's height in each block,
 * and take whichever hit is nearer. Or use HARDWARE.
 *
 * <p><b>Limits.</b> At most {@link #MAX_RAYS} rays and {@link #MAX_POINTS} points a batch, {@link #MAX_IN_FLIGHT} queries under way per translator; more are
 * {@link QueryStatusV2#DROPPED}. All translators share a budget of ray segments a frame: what is over it waits for the next frames.
 *
 * @since API v4 (declare "v4+")
 */
public interface SceneQueryV2 {
    int MAX_RAYS = 8192;
    int MAX_POINTS = 16384;
    int MAX_IN_FLIGHT = 8;
    /** The longest a segment can be, in centimetres. */
    double MAX_DISTANCE = 25600.0;

    /** True while the renderer is showing, scene queries are switched on and it can trace or sample at all. Cheap: ask before each submit. */
    boolean available();

    /**
     * Whether this method can be used now. It can change while the game runs (another renderer, graphics settings). SOFTWARE also says whether
     * {@link #sampleDistance} works. Cheap.
     */
    boolean supports(TraceMethodV2 method);

    /** An empty batch for at most capacity rays. A batch with more than {@link #MAX_RAYS} rays in it is dropped. */
    RayBatchV2 rays(int capacity);

    /** An empty batch for at most capacity points. A batch with more than {@link #MAX_POINTS} points in it is dropped. */
    PointBatchV2 points(int capacity);

    /**
     * Traces the rays. Any thread; the batch is copied.
     *
     * @throws IllegalArgumentException for null, or a batch that is not from {@link #rays}
     */
    QueryTicketV2 submit(RayBatchV2 rays, TraceV2 trace, Consumer<RayHitsV2> callback);

    /**
     * Samples the distance to the nearest surface at the points. The distance field has the blocks of the near chunks only (see {@link TraceMethodV2#SOFTWARE}).
     * Any thread; the batch is copied.
     *
     * @throws IllegalArgumentException for null, or a batch that is not from {@link #points}
     */
    QueryTicketV2 sampleDistance(PointBatchV2 points, Consumer<DistanceSamplesV2> callback);
}
