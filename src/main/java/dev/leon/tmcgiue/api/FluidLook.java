package dev.leon.tmcgiue.api;

/**
 * How TMCGI draws a fluid (its still and flowing forms, and where it fills a waterlogged block), set by a translator with {@link Translator#fluidLook}. For a mod
 * whose fluid has a look of its own: TMCGI's water material and its underwater effects can be switched off for it, or the fluid left to the translator.
 *
 * <p>Without a look: a fluid with the tag minecraft:water is drawn as TMCGI's water, one with minecraft:lava as glowing lava, any other with its own textures as
 * Minecraft draws it (translucent or solid by its render layer, tinted as Minecraft tints it, glowing when it gives light). Immutable: the methods return a new look.
 */
public final class FluidLook {
    /** What TMCGI does with the fluid. */
    public enum Kind {
        /** By its tags, as above (the default). */
        AUTO,
        /** TMCGI's water material (its colour, waves, refraction) and the underwater effects when the camera is in it. Minecraft's textures and tint are not used. */
        WATER,
        /** Its own textures (still and flowing, animated), glowing. */
        LAVA,
        /** Its own textures, tint and render layer, as Minecraft draws it, without TMCGI's water material or underwater effects. Glows when it gives light. */
        PLAIN,
        /** Not drawn by TMCGI at all, for a fluid the translator shows itself. */
        HIDDEN
    }

    private static final FluidLook AUTO_LOOK = new FluidLook(Kind.AUTO, -1);

    private final Kind kind;
    private final int glow;

    private FluidLook(Kind kind, int glow) {
        this.kind = kind;
        this.glow = glow;
    }

    public static FluidLook auto() {
        return AUTO_LOOK;
    }

    /** See {@link Kind#WATER}. */
    public static FluidLook water() {
        return new FluidLook(Kind.WATER, -1);
    }

    /** See {@link Kind#LAVA}. */
    public static FluidLook lava() {
        return new FluidLook(Kind.LAVA, -1);
    }

    /** See {@link Kind#PLAIN}. */
    public static FluidLook plain() {
        return new FluidLook(Kind.PLAIN, -1);
    }

    /** See {@link Kind#HIDDEN}. */
    public static FluidLook hidden() {
        return new FluidLook(Kind.HIDDEN, -1);
    }

    /**
     * How strongly it glows (0 to 15), for LAVA and PLAIN: as a block giving light of this level. Without it lava glows at 15 and the others at the light their
     * block gives. Only the picture, not the light around it.
     *
     * @throws IllegalArgumentException outside 0 to 15
     */
    public FluidLook glow(int level) {
        if (level < 0 || level > 15) {
            throw new IllegalArgumentException("TMCGI: a glow level is 0 to 15");
        }
        return new FluidLook(kind, level);
    }

    public Kind kind() {
        return kind;
    }

    /** The glow level, or -1 for the default. */
    public int glowLevel() {
        return glow;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FluidLook look && look.kind == kind && look.glow == glow;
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
