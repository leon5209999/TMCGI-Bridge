package dev.leon.tmcgiue.api;

/**
 * The ways TMCGI captures what Minecraft draws by itself. A translator can switch a whole channel off, or claim parts of it (see {@link Translator}); what is
 * switched off or claimed is not captured, so it is not drawn twice once the translator submits it.
 */
public enum Channel {
    /** Entities: their models, the items and blocks they hold or are, name tags, the burning flame. Claim ids: entity type ids ("minecraft:zombie"). */
    ENTITIES,
    /** Block entities (chests, signs, beds, a mod's machines). Claim ids: block entity type ids ("minecraft:chest"). */
    BLOCK_ENTITIES,
    /**
     * Geometry that a renderer draws itself through a vertex consumer (Create's moving parts, beams, many mods' effects). Claim ids: prefixes of the class name
     * of the code that draws it ("com.simibubi.create.content.kinetics."). Claimed by mod: the mod whose jar that class is in. Which class that is depends on the
     * Minecraft version: with a submit system, the code given to submitCustomGeometry; without one (renderers draw into buffers at once), the renderer of the
     * entity or block entity that drew it (geometry drawn with the first-person hand or by a particle has none: claim it by render type).
     */
    CUSTOM_GEOMETRY,
    /**
     * Particles. Claim ids: particle type ids ("minecraft:flame"). A claimed particle type is not created at all (Minecraft would not draw it either: TMCGI shows the
     * renderer's picture), so a translator that needs the particle's own motion has to follow the mod's spawning itself.
     */
    PARTICLES
}
