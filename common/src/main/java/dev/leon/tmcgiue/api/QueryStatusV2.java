package dev.leon.tmcgiue.api;

/**
 * How a scene query ended (API v4). New constants may be added in later versions.
 *
 * @since API v4 (declare "v4+")
 */
public enum QueryStatusV2 {
    /** Every ray or point has its result. */
    OK,
    /** No renderer is showing, it went away, or the translator was switched off or paused while the query was under way. Use Minecraft's own ray cast instead. */
    UNAVAILABLE,
    /** A trace method of the query is not available on this machine now ({@link SceneQueryV2#supports}). Nothing is traced with another method instead. */
    UNSUPPORTED,
    /** Over a limit (see {@link SceneQueryV2}): nothing was traced. */
    DROPPED,
    /** Cancelled, or over the budget on the way: only some of the rays have results; the others have {@link RayHitsV2#segmentCount} 0 (points: not valid). */
    PARTIAL
}
