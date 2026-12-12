package dev.leon.tmcgiue.api;

/**
 * How the rays of a scene query are traced (API v4). It is chosen by the caller and never replaced: when it is not available, the query comes back as
 * {@link QueryStatusV2#UNSUPPORTED}. See {@link SceneQueryV2} for what each one sees.
 *
 * @since API v4 (declare "v4+")
 */
public enum TraceMethodV2 {
    /** Hardware ray tracing: exact to the triangle; blocks near and far, fluids, entities ({@link RayBatchV2#HIT_ENTITIES}). */
    HARDWARE,
    /** Distance fields, and half block voxels inside solid blocks: the near chunks' blocks only (no fluids, entities, block entities or far terrain). */
    SOFTWARE
}
