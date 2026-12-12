package dev.leon.tmcgiue.api;

/**
 * What is traced from the points where the primary ray of a scene query enters something (API v4, {@link TraceV2#reflection}). Geometry only: no material or energy.
 *
 * @since API v4 (declare "v4+")
 */
public enum ReflectionV2 {
    NONE,
    /** Mirrored at the surface's normal. */
    SPECULAR,
    /** A random direction around the normal (cosine distributed), the same for the same {@link TraceV2#seed}, ray and bounce. */
    DIFFUSE
}
