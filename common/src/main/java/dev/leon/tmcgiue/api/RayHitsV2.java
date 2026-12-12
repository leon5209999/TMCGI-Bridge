package dev.leon.tmcgiue.api;

/**
 * What the rays of a scene query hit (API v4). Each ray i (its index in the batch) has {@link #segmentCount} segments s: straight pieces, each from where it starts
 * to its hit, or to nothing ({@link HitKindV2#NONE}). The first one starts at the ray's origin; {@link #parent} and {@link #via} say where the others come from.
 * Kept by the caller it stays as it is.
 *
 * <p>The methods without s are those of segment 0: all there is with {@link PrimaryV2#FIRST_HIT} and {@link ReflectionV2#NONE}. For a ray without any segment (see
 * {@link QueryStatusV2}) they say that nothing was hit. The methods with s throw IndexOutOfBoundsException for a segment that is not there.
 *
 * <p>Places, normals and directions in the V2 space ({@link SpaceV2}); block coordinates are Minecraft's. Where nothing was hit, distance, place and normal are NaN.
 *
 * @since API v4 (declare "v4+")
 */
public interface RayHitsV2 {
    QueryStatusV2 status();

    /** The renderer's frame the rays were traced in (a running number; equal for results of the same picture), -1 when nothing was traced. */
    int frame();

    /** The options of the batch that did not count with these methods (for example {@link RayBatchV2#HIT_ENTITIES} with SOFTWARE). */
    int ignoredOptions();

    /** How many rays the batch had. */
    int size();

    int segmentCount(int i);

    /** True when the ray was stopped by {@link RayBatchV2#maxSegments} or the budget (not by its own counts of hits and reflections, or its distance). */
    boolean truncated(int i);

    /** The segment whose hit this one starts at, -1 for the ray's origin. */
    int parent(int i, int s);

    SegmentViaV2 via(int i, int s);

    /** The method this segment was traced with. */
    TraceMethodV2 method(int i, int s);

    double dirX(int i, int s);

    double dirY(int i, int s);

    double dirZ(int i, int s);

    /** From the segment's start to its hit (centimetres), NaN when nothing was hit. */
    double distance(int i, int s);

    double x(int i, int s);

    double y(int i, int s);

    double z(int i, int s);

    /** The surface's normal at the hit (unit length), on the side the ray came from. */
    double nx(int i, int s);

    double ny(int i, int s);

    double nz(int i, int s);

    /** True where the ray enters an object, false where it leaves it (or hit nothing). */
    boolean entering(int i, int s);

    /** SOFTWARE with {@link TraceV2#snapEntry}: the entry was moved onto a block's face. Always false with HARDWARE (its hits are exact). */
    boolean snapped(int i, int s);

    HitKindV2 kind(int i, int s);

    /** The block hit, in Minecraft's block coordinates (BLOCK, FLUID, BLOCK_ENTITY; else 0). */
    int blockX(int i, int s);

    int blockY(int i, int s);

    int blockZ(int i, int s);

    /** Minecraft's id of the entity hit (ENTITY; else -1). */
    int entityId(int i, int s);

    double distance(int i);

    double x(int i);

    double y(int i);

    double z(int i);

    double nx(int i);

    double ny(int i);

    double nz(int i);

    HitKindV2 kind(int i);

    int blockX(int i);

    int blockY(int i);

    int blockZ(int i);

    int entityId(int i);
}
