package dev.leon.tmcgiue.api;

/**
 * Rays to trace in one scene query (API v4), from {@link SceneQueryV2#rays}. Fill it on one thread and submit it; {@link SceneQueryV2#submit} copies it, so it can
 * be cleared and filled again at once.
 *
 * @since API v4 (declare "v4+")
 */
public interface RayBatchV2 {
    /**
     * Option: entities are hit too (without it rays go through them). HARDWARE only: with SOFTWARE it is ignored ({@link RayHitsV2#ignoredOptions}).
     * The player counts as one, also in first person: a ray from the player's eyes starts inside the player's own model and hits that first. Start such
     * rays outside of it (about a block along the direction), or penetrate and skip the hits with the player's id ({@link RayHitsV2#entityId}).
     */
    int HIT_ENTITIES = 1;

    /** The most {@link #maxSegments}. */
    int MAX_SEGMENTS = 64;

    /**
     * Adds a ray and returns its index. Origin in the V2 space ({@link SpaceV2}: Unreal's axes, centimetres, Minecraft's world origin), direction in Unreal's axes
     * (any length, not zero), maxDistance in centimetres (above 0; more than {@link SceneQueryV2#MAX_DISTANCE} counts as that). maxDistance is each segment's: a
     * reflection starts with the whole distance again, the parts of a penetrating ray share it.
     *
     * @throws IllegalArgumentException for a value that is not finite, a zero direction or a distance not above 0
     * @throws IllegalStateException    when the batch is full ({@link #capacity})
     */
    int add(double ox, double oy, double oz, double dx, double dy, double dz, double maxDistance);

    /** The options of all rays of the batch: {@link #HIT_ENTITIES} or 0 (the default). */
    RayBatchV2 options(int options);

    /** The most segments each ray returns, 1 to {@link #MAX_SEGMENTS}. Default 16. A ray stopped by it is {@link RayHitsV2#truncated}. */
    RayBatchV2 maxSegments(int segments);

    int size();

    int capacity();

    /** Takes all rays out (options and maxSegments stay). */
    RayBatchV2 clear();
}
