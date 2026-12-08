package dev.leon.tmcgiue.api;

/**
 * One part of what TMCGI captured from Minecraft's own drawing (a model cube group, a held item, a block entity's model, a mesh of custom geometry), handed to the
 * translators' {@link PartHook}s before it is sent to the renderer. A hook reads what it is and may change how it is shown. The object is reused for the next part:
 * do not keep it.
 */
public interface CapturedPart {
    /** ENTITIES (entities, and the first person hand), BLOCK_ENTITIES or CUSTOM_GEOMETRY. */
    Channel channel();

    /** The entity or block entity type id ("minecraft:zombie", "minecraft:chest"); "minecraft:player" for the first person hand. */
    String typeId();

    /** Minecraft's entity id, or 0 for a block entity. */
    int entityId();

    /** A block entity's position (block coordinates), else 0. */
    int blockX();

    int blockY();

    int blockZ();

    /** What kind of part: "model" (an entity model's cubes), "mesh" (geometry drawn through a vertex consumer: items, blocks, custom geometry), "flame" or "label". */
    String kind();

    /** The name of the render type it was drawn with ("entity_cutout"), or null when not known. */
    String renderType();

    /** The texture's name ("minecraft:textures/entity/zombie/zombie.png", or a sprite's "minecraft:block/stone"), or null when not known. */
    String texture();

    /** The class that drew it (custom geometry), else null. */
    String drawnBy();

    /** ARGB colour it is drawn with (multiplies the texture). */
    int color();

    void color(int argb);

    boolean emissive();

    void emissive(boolean emissive);

    /** Draws it with {@link Material#GUIDE} (translucent by the colour's alpha) and this lighting share (see {@link Model#lighting}). */
    void guide(float lighting);

    /**
     * Draws it with {@link Material#GLASS}, refracting as a slab this thick (blocks, see {@link Model#glassThickness}): a mod's window or bottle that should be
     * glass. Its texture's alpha is the opacity, as for glass blocks.
     *
     * @since API v3
     */
    void glass(float thickness);

    void castShadow(boolean castShadow);

    /** Leaves this part out. */
    void hide();
}
