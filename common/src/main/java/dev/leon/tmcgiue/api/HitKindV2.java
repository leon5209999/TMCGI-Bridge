package dev.leon.tmcgiue.api;

/**
 * What a ray of a scene query hit (API v4). {@link TraceMethodV2#SOFTWARE} gives only NONE, BLOCK and OTHER. New constants may be added in later versions.
 *
 * @since API v4 (declare "v4+")
 */
public enum HitKindV2 {
    /** Nothing within the distance. */
    NONE,
    /** A block: its coordinates are given. Glass, ice and the like are blocks as any other. */
    BLOCK,
    /** The surface of water, lava or another fluid: its block coordinates are given. */
    FLUID,
    /** An entity: its id is given. */
    ENTITY,
    /** A block entity drawn as an entity is (a chest, a sign): its block coordinates are given. */
    BLOCK_ENTITY,
    /** The terrain beyond Minecraft's own chunks. No block coordinates. */
    FAR_TERRAIN,
    /** Something else the renderer shows (a translator's model, for example), or something the block at the place is not known of. */
    OTHER
}
