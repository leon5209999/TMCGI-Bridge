package dev.leon.tmcgiue.api;

import java.util.Objects;

/**
 * How the rays of a scene query are traced (API v4): the method, what the primary ray does at a hit, and what is reflected there. Immutable: each method gives a
 * new one.
 *
 * <pre>{@code
 * TraceV2.of(TraceMethodV2.HARDWARE)                 // first hit, no reflections
 * TraceV2.of(TraceMethodV2.HARDWARE)
 *     .primary(PrimaryV2.PENETRATE, 8)               // through everything, at most 8 hits
 *     .reflection(ReflectionV2.SPECULAR, 4)          // from every entry, a mirrored chain of at most 4 bounces
 *     .reflectionMethod(TraceMethodV2.SOFTWARE)      // traced the cheaper way
 * }</pre>
 *
 * @since API v4 (declare "v4+")
 */
public final class TraceV2 {
    /** The most {@link #primary(PrimaryV2, int)} hits and {@link #reflection} bounces that can be asked for ({@link RayBatchV2#MAX_SEGMENTS} limits the sum). */
    public static final int MAX_HITS = 64;

    private final TraceMethodV2 method;
    private final PrimaryV2 primary;
    private final int maxHits;
    private final ReflectionV2 reflection;
    private final int bounces;
    private final TraceMethodV2 reflectionMethod;
    private final long seed;
    private final boolean snapEntry;

    private TraceV2(TraceMethodV2 method, PrimaryV2 primary, int maxHits, ReflectionV2 reflection, int bounces, TraceMethodV2 reflectionMethod, long seed, boolean snapEntry) {
        this.method = method;
        this.primary = primary;
        this.maxHits = maxHits;
        this.reflection = reflection;
        this.bounces = bounces;
        this.reflectionMethod = reflectionMethod;
        this.seed = seed;
        this.snapEntry = snapEntry;
    }

    /** Traced with this method: the first hit, no reflections, seed 0. */
    public static TraceV2 of(TraceMethodV2 method) {
        return new TraceV2(Objects.requireNonNull(method, "method"), PrimaryV2.FIRST_HIT, 1, ReflectionV2.NONE, 0, null, 0L, false);
    }

    /** What the primary ray does at a hit; PENETRATE goes on until the distance or {@link RayBatchV2#maxSegments} ends it. */
    public TraceV2 primary(PrimaryV2 kind) {
        return primary(kind, 0);
    }

    /**
     * As {@link #primary(PrimaryV2)}, with the most hits of the primary ray, 1 to {@link #MAX_HITS} (0: not limited). Entering an object and leaving it are one hit
     * each: 2 stops behind the first object. FIRST_HIT always has 1.
     */
    public TraceV2 primary(PrimaryV2 kind, int maxHits) {
        Objects.requireNonNull(kind, "kind");
        if (maxHits < 0 || maxHits > MAX_HITS) {
            throw new IllegalArgumentException("TMCGI: maxHits " + maxHits + " is not 0 to " + MAX_HITS);
        }
        return new TraceV2(method, kind, kind == PrimaryV2.FIRST_HIT ? 1 : maxHits, reflection, bounces, reflectionMethod, seed, snapEntry);
    }

    /**
     * What is reflected where the primary ray enters something: a chain of at most count bounces (1 to {@link #MAX_HITS}) from each such point. A chain never goes
     * through anything. NONE ignores count.
     */
    public TraceV2 reflection(ReflectionV2 kind, int count) {
        Objects.requireNonNull(kind, "kind");
        if (kind != ReflectionV2.NONE && (count < 1 || count > MAX_HITS)) {
            throw new IllegalArgumentException("TMCGI: reflection count " + count + " is not 1 to " + MAX_HITS);
        }
        return new TraceV2(method, primary, maxHits, kind, kind == ReflectionV2.NONE ? 0 : count, reflectionMethod, seed, snapEntry);
    }

    /** The reflections' method when it is not the primary ray's; null (the default) for the same one. */
    public TraceV2 reflectionMethod(TraceMethodV2 method) {
        return new TraceV2(this.method, primary, maxHits, reflection, bounces, method, seed, snapEntry);
    }

    /** The seed of the DIFFUSE directions: the same seed gives the same directions for the same surfaces. Default 0. */
    public TraceV2 seed(long seed) {
        return new TraceV2(method, primary, maxHits, reflection, bounces, reflectionMethod, seed, snapEntry);
    }

    /**
     * SOFTWARE only: moves the point where a ray enters something from where the distance field has it (off by up to the field's cell) onto the face of the first
     * solid half block along the ray, with that face's normal. Default off. Where there is no solid half block nearby the point stays ({@link RayHitsV2#snapped}).
     */
    public TraceV2 snapEntry(boolean snap) {
        return new TraceV2(method, primary, maxHits, reflection, bounces, reflectionMethod, seed, snap);
    }

    public TraceMethodV2 method() {
        return method;
    }

    public PrimaryV2 primary() {
        return primary;
    }

    /** The most hits of the primary ray; 0 when not limited. */
    public int maxHits() {
        return maxHits;
    }

    public ReflectionV2 reflection() {
        return reflection;
    }

    /** The most bounces of a reflection chain; 0 with NONE. */
    public int reflectionCount() {
        return bounces;
    }

    /** The method the reflections are traced with (the primary ray's when none was given). */
    public TraceMethodV2 reflectionMethod() {
        return reflectionMethod == null ? method : reflectionMethod;
    }

    public long seed() {
        return seed;
    }

    public boolean snapEntry() {
        return snapEntry;
    }
}
