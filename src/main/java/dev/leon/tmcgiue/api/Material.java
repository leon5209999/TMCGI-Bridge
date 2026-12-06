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
    GUIDE
}
