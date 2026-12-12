package dev.leon.tmcgiue.api;

/**
 * How a segment of a traced ray came to be (API v4, {@link RayHitsV2#via}).
 *
 * @since API v4 (declare "v4+")
 */
public enum SegmentViaV2 {
    /** From the ray's origin. */
    ORIGIN,
    /** The primary ray going on through its parent's hit ({@link PrimaryV2#PENETRATE}). */
    THROUGH,
    /** Mirrored at its parent's hit. */
    SPECULAR,
    /** Scattered at its parent's hit. */
    DIFFUSE
}
