package dev.leon.tmcgiue.api;

/**
 * How TMCGI draws the states of a block, set by a translator with {@link Translator#blockLook}: to switch TMCGI's own treatment of a block off (a mod that draws
 * it its own way, or that TMCGI takes for something it is not), to ask for one it would not give, or to leave the block to the translator altogether.
 *
 * <p>Without a look TMCGI decides from what Minecraft says about the block (its render layer, whether it occludes, its tags, the light it gives), not from its name.
 * Immutable: the methods return a new look.
 */
public final class BlockLook {
    /** What TMCGI does with the block. */
    public enum Kind {
        /** TMCGI's own rules (the default). */
        AUTO,
        /**
         * Drawn as Minecraft's quads with the plain block materials, without TMCGI's own effects: not glass (no refraction, no coloured light or shadow through it,
         * no glass distance field), translucent faces only as translucent.
         */
        PLAIN,
        /** Drawn as glass even when TMCGI would not take it for glass: refraction, coloured light and shadow through it (its translucent faces). */
        GLASS,
        /**
         * Not drawn by TMCGI at all: no faces, no shadow, it hides no neighbour's face and stops no ray. For a block the translator shows itself (a model, a mesh).
         * The light it gives still counts, and a fluid in it (waterlogged) is still drawn by its own look.
         */
        HIDDEN
    }

    private static final BlockLook AUTO_LOOK = new BlockLook(Kind.AUTO, -1);

    private final Kind kind;
    private final int glow;

    private BlockLook(Kind kind, int glow) {
        this.kind = kind;
        this.glow = glow;
    }

    /** TMCGI's own rules; with {@link #glow} only the glow is changed. */
    public static BlockLook auto() {
        return AUTO_LOOK;
    }

    /** See {@link Kind#PLAIN}. */
    public static BlockLook plain() {
        return new BlockLook(Kind.PLAIN, -1);
    }

    /** See {@link Kind#GLASS}. */
    public static BlockLook glass() {
        return new BlockLook(Kind.GLASS, -1);
    }

    /** See {@link Kind#HIDDEN}. */
    public static BlockLook hidden() {
        return new BlockLook(Kind.HIDDEN, -1);
    }

    /**
     * How strongly its faces glow, as a block giving light of this level would (0 to 15; 0: not at all, even when the block gives light). Only the picture: the light
     * the block gives around it is Minecraft's. Without it the faces glow by the block's own light level.
     *
     * @throws IllegalArgumentException outside 0 to 15
     */
    public BlockLook glow(int level) {
        if (level < 0 || level > 15) {
            throw new IllegalArgumentException("TMCGI: a glow level is 0 to 15");
        }
        return new BlockLook(kind, level);
    }

    public Kind kind() {
        return kind;
    }

    /** The glow level, or -1 when it is the block's own. */
    public int glowLevel() {
        return glow;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BlockLook look && look.kind == kind && look.glow == glow;
    }

    @Override
    public int hashCode() {
        return kind.hashCode() * 31 + glow;
    }

    @Override
    public String toString() {
        return kind.name().toLowerCase(java.util.Locale.ROOT) + (glow >= 0 ? " glow=" + glow : "");
    }
}
