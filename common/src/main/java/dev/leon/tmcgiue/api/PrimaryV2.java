package dev.leon.tmcgiue.api;

/**
 * What the primary ray of a scene query does when it hits something (API v4, {@link TraceV2#primary}).
 *
 * @since API v4 (declare "v4+")
 */
public enum PrimaryV2 {
    /** Stops at the first hit. */
    FIRST_HIT,
    /** Goes on straight through: every entry into and every exit from an object is a hit of its own. */
    PENETRATE
}
