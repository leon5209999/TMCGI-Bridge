package dev.leon.tmcgiue.api;

/**
 * A translator's own PBR material for model meshes: a base image and, per channel, an image or a constant. It is given to {@link Translator#texture(String, Surface)},
 * which gives back a texture id as {@link Translator#texture(String)} does; the meshes use it like any other texture. TMCGI packs the channels into the maps of its
 * own PBR pipeline, so the translator needs no naming convention of a resource pack (no _n, _s files, no labPBR encoding): it says what each channel is.
 *
 * <p>Each image is either a resource name ("mymod:textures/entity/thing_rough.png", or a sprite name of the block atlas for the base) or the bytes of a PNG file.
 * Channel images are scaled (nearest pixel) to the base image's size. A grey channel image is read from its red channel. A channel left out takes its default.
 *
 * <p>Works with {@link Material#OPAQUE}; {@link Material#GUIDE} uses only the base image. The renderer's PBR settings (which maps are on) apply as to any texture.
 * Not thread bound; the images are read and packed on a worker thread, and the model shows the plain base until they are ready.
 */
public final class Surface {
    /** One channel: a resource name, PNG bytes, or a constant (when both are null). */
    public record Source(String name, byte[] png, float value) {
        public boolean isConstant() {
            return name == null && png == null;
        }
    }

    private final Source base;
    private Source normal;
    private boolean normalGreenUp;
    private Source roughness = new Source(null, null, 1.0f);
    private Source metallic = new Source(null, null, 0.0f);
    private Source specular = new Source(null, null, 0.04f);
    private Source emission = new Source(null, null, 0.0f);
    private Source occlusion = new Source(null, null, 1.0f);

    private Surface(Source base) {
        this.base = base;
    }

    /** The base colour (and alpha) from a resource: a sprite of the block atlas by its name, or a texture file, as {@link Translator#texture(String)}. */
    public static Surface of(String baseTexture) {
        if (baseTexture == null) {
            throw new IllegalArgumentException("A surface needs a base texture");
        }
        return new Surface(new Source(baseTexture, null, 0.0f));
    }

    /** The base colour (and alpha) from the bytes of a PNG file (sRGB). */
    public static Surface ofPng(byte[] png) {
        if (png == null || png.length == 0) {
            throw new IllegalArgumentException("A surface needs a base image");
        }
        return new Surface(new Source(null, png.clone(), 0.0f));
    }

    private static Source image(String name) {
        if (name == null) {
            throw new IllegalArgumentException("null image name");
        }
        return new Source(name, null, 0.0f);
    }

    private static Source png(byte[] png) {
        if (png == null || png.length == 0) {
            throw new IllegalArgumentException("empty png");
        }
        return new Source(null, png.clone(), 0.0f);
    }

    private static Source constant(float value) {
        return new Source(null, null, Float.isNaN(value) ? 0.0f : Math.max(0.0f, Math.min(1.0f, value)));
    }

    /**
     * Tangent space normal map: red is x (towards the texture's +u), green y, blue z (only red and green are used). By default green points down the image (towards
     * +v, "DirectX" maps); call {@link #normalGreenUp} for maps whose green points up ("OpenGL" maps, Blender's). Default: flat.
     */
    public Surface normal(String name) {
        normal = image(name);
        return this;
    }

    public Surface normalPng(byte[] png) {
        normal = png(png);
        return this;
    }

    /** The normal map's green points up the image ("OpenGL" convention). Default false. */
    public Surface normalGreenUp(boolean up) {
        normalGreenUp = up;
        return this;
    }

    /** Roughness as Unreal's material input: 0 a mirror, 1 fully matte (default 1, as Minecraft's surfaces). */
    public Surface roughness(float value) {
        roughness = constant(value);
        return this;
    }

    public Surface roughness(String name) {
        roughness = image(name);
        return this;
    }

    public Surface roughnessPng(byte[] png) {
        roughness = png(png);
        return this;
    }

    /**
     * Metal (1) or not (0), default 0. The pipeline knows metal or not per pixel, no mixture: a value of 0.5 or more is metal, its reflection coloured by the base.
     */
    public Surface metallic(float value) {
        metallic = constant(value);
        return this;
    }

    public Surface metallic(String name) {
        metallic = image(name);
        return this;
    }

    public Surface metallicPng(byte[] png) {
        metallic = png(png);
        return this;
    }

    /** Reflectance at normal incidence (F0) of the parts that are not metal, 0 to 0.9 (default 0.04, most non-metals). */
    public Surface specular(float f0) {
        specular = constant(Math.min(f0, 0.9f));
        return this;
    }

    public Surface specular(String name) {
        specular = image(name);
        return this;
    }

    public Surface specularPng(byte[] png) {
        specular = png(png);
        return this;
    }

    /** How much the base colour glows by itself, 0 (default) to 1 (as bright as the brightest block textures' emission). */
    public Surface emission(float value) {
        emission = constant(value);
        return this;
    }

    public Surface emission(String name) {
        emission = image(name);
        return this;
    }

    public Surface emissionPng(byte[] png) {
        emission = png(png);
        return this;
    }

    /** Ambient occlusion baked into the texture: 1 (default) none, 0 fully occluded. */
    public Surface occlusion(float value) {
        occlusion = constant(value);
        return this;
    }

    public Surface occlusion(String name) {
        occlusion = image(name);
        return this;
    }

    public Surface occlusionPng(byte[] png) {
        occlusion = png(png);
        return this;
    }

    public Source base() {
        return base;
    }

    /** null: flat. */
    public Source normalSource() {
        return normal;
    }

    public boolean normalGreenUpValue() {
        return normalGreenUp;
    }

    public Source roughnessSource() {
        return roughness;
    }

    public Source metallicSource() {
        return metallic;
    }

    public Source specularSource() {
        return specular;
    }

    public Source emissionSource() {
        return emission;
    }

    public Source occlusionSource() {
        return occlusion;
    }

    /** A copy (the translator may keep changing its builder after handing it over). */
    public Surface copy() {
        Surface copy = new Surface(base);
        copy.normal = normal;
        copy.normalGreenUp = normalGreenUp;
        copy.roughness = roughness;
        copy.metallic = metallic;
        copy.specular = specular;
        copy.emission = emission;
        copy.occlusion = occlusion;
        return copy;
    }
}
