package dev.leon.tmcgiue.api;

/**
 * The material a model is drawn with. The renderer cannot compile new materials once it is packaged, so a model picks one of TMCGI's masters and sets its parameters
 * (colour, emission, lighting).
 */
public enum Material {
    /**
     * Opaque and lit by the scene: alpha tested (pixels under half the texture's alpha are cut), two sided, casts shadows, uses the texture's PBR maps: those of a
     * {@link Surface}, or a resource pack's labPBR _n and _s images next to a texture file. The colour's alpha is ignored.
     */
    OPAQUE,
    /**
     * Translucent, simple: opacity is the texture's alpha times the colour's alpha; one sided (a face is seen from its front only, as Minecraft draws blocks);
     * casts no shadow; no PBR maps and no specular highlight. How much the scene lights it is the model's {@link Model#lighting}: 0 (the default) is not lit at
     * all, each face keeps a fixed shade by its direction as Minecraft shades block faces, so it looks the same by day, by night and in caves; 1 is lit by the scene
     * like other translucent surfaces; between mixes both. It does not colour the light that passes through it.
     */
    GUIDE,
    /**
     * Glass, as TMCGI draws glass blocks: thin and translucent, lit by the scene with a glassy reflection; the light that passes through takes the texture's colour
     * (stained glass), and what is seen through it is shifted by refraction as through a slab of {@link Model#glassThickness} (the default: 2/16 of a block, a pane).
     * Opacity: the texture's alpha times the colour's; texels with an alpha of 0.75 and more are solid (the frame of a pane), those under 0.4 nearly clear. One sided,
     * casts a shadow where the texture is solid enough (as glass blocks do; {@link Model#castShadow}). No PBR maps.
     *
     * @since API v3 (declare "v3+": on a TMCGI with API v1 or v2 this constant does not exist)
     */
    GLASS
}
