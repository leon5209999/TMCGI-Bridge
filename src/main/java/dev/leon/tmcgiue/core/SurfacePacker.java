package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Surface;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.function.Function;

/**
 * Packs a translator's {@link Surface} into the three images of the renderer's PBR pipeline (base, _n, _s; labPBR 1.3 layout, which the renderer decodes for every
 * texture), so a translator's material needs nothing new in the renderer. Version free (javax.imageio only); worker thread.
 *
 * <p>_n: red, green the normal's x, y (green runs down the image, as the renderer's decoder reads it), blue the ambient occlusion, alpha the height (255: none).
 * _s: red the perceptual smoothness (the decoder's roughness is (1 - s)^2), green F0 0..229 or 255 for metal, blue 0 (no porosity / subsurface), alpha the emission
 * 0..254 (255: none). A map whose channels are all constant is one pixel.
 */
public final class SurfacePacker {
    private SurfacePacker() {
    }

    /** The base, _n and _s PNG bytes; read turns a source's name into PNG bytes (empty when there is none). The base is passed on as it is. */
    public static byte[][] pack(Surface surface, Function<String, byte[]> read) throws IOException {
        byte[] basePng = bytes(surface.base(), read);
        if (basePng.length == 0) {
            throw new IOException("the base image could not be read: " + surface.base().name());
        }
        BufferedImage baseImage = decode(basePng, "base");
        int width = baseImage.getWidth(), height = baseImage.getHeight();

        Surface.Source normal = surface.normalSource();
        Surface.Source occlusion = surface.occlusionSource();
        boolean nConstant = normal == null && occlusion.isConstant();
        BufferedImage normalImage = normal == null ? null : channelImage(normal, read, "normal");
        BufferedImage occlusionImage = occlusion.isConstant() ? null : channelImage(occlusion, read, "occlusion");
        int nw = nConstant ? 1 : width, nh = nConstant ? 1 : height;
        BufferedImage n = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        boolean flip = !surface.normalGreenUpValue();
        for (int y = 0; y < nh; y++) {
            for (int x = 0; x < nw; x++) {
                int r = 128, g = 128;
                if (normalImage != null) {
                    int argb = normalImage.getRGB(sx(normalImage, x, width), sy(normalImage, y, height));
                    r = (argb >> 16) & 0xFF;
                    g = (argb >> 8) & 0xFF;
                    // The source's green points down unless it said otherwise; the decoder reads green down the image, so an up map is turned over.
                    if (!flip) {
                        g = 255 - g;
                    }
                }
                int ao = occlusionImage != null ? grey(occlusionImage, sx(occlusionImage, x, width), sy(occlusionImage, y, height)) : toByte(occlusion.value());
                n.setRGB(x, y, (255 << 24) | (r << 16) | (g << 8) | ao);
            }
        }

        Surface.Source rough = surface.roughnessSource(), metal = surface.metallicSource(), spec = surface.specularSource(), emit = surface.emissionSource();
        boolean sConstant = rough.isConstant() && metal.isConstant() && spec.isConstant() && emit.isConstant();
        BufferedImage roughImage = rough.isConstant() ? null : channelImage(rough, read, "roughness");
        BufferedImage metalImage = metal.isConstant() ? null : channelImage(metal, read, "metallic");
        BufferedImage specImage = spec.isConstant() ? null : channelImage(spec, read, "specular");
        BufferedImage emitImage = emit.isConstant() ? null : channelImage(emit, read, "emission");
        int sw = sConstant ? 1 : width, sh = sConstant ? 1 : height;
        BufferedImage s = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                float roughness = roughImage != null ? grey(roughImage, sx(roughImage, x, width), sy(roughImage, y, height)) / 255.0f : rough.value();
                float metallic = metalImage != null ? grey(metalImage, sx(metalImage, x, width), sy(metalImage, y, height)) / 255.0f : metal.value();
                float f0 = specImage != null ? grey(specImage, sx(specImage, x, width), sy(specImage, y, height)) / 255.0f : spec.value();
                float emission = emitImage != null ? grey(emitImage, sx(emitImage, x, width), sy(emitImage, y, height)) / 255.0f : emit.value();
                int smooth = toByte(1.0f - (float) Math.sqrt(Math.max(0.0f, Math.min(1.0f, roughness))));
                int green = metallic >= 0.5f ? 255 : Math.min(229, toByte(f0));
                int alpha = emission <= 0.0f ? 255 : Math.min(254, Math.round(Math.min(1.0f, emission) * 254.0f));
                s.setRGB(x, y, (alpha << 24) | (smooth << 16) | (green << 8));
            }
        }
        return new byte[][] {basePng, encode(n), encode(s)};
    }

    private static byte[] bytes(Surface.Source source, Function<String, byte[]> read) {
        if (source.png() != null) {
            return source.png();
        }
        byte[] bytes = read.apply(source.name());
        return bytes == null ? new byte[0] : bytes;
    }

    /** A channel's image as it is; it is read at the base's pixels by nearest pixel (see sx, sy). */
    private static BufferedImage channelImage(Surface.Source source, Function<String, byte[]> read, String what) throws IOException {
        byte[] png = bytes(source, read);
        if (png.length == 0) {
            throw new IOException("the " + what + " image could not be read: " + source.name());
        }
        return decode(png, what);
    }

    /** The pixel of the image at x of a picture width wide (nearest). */
    private static int sx(BufferedImage image, int x, int width) {
        return (int) ((long) x * image.getWidth() / width);
    }

    private static int sy(BufferedImage image, int y, int height) {
        return (int) ((long) y * image.getHeight() / height);
    }

    private static BufferedImage decode(byte[] png, String what) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
            throw new IOException("the " + what + " image is not a PNG that can be read");
        }
        return image;
    }

    /**
     * The stored value of the first channel (red, or a grey image's grey), 0..255. Not getRGB for grey images: Java takes their grey as linear and converts it to
     * sRGB (a stored 128 would come out about 186); a map's value is meant as stored. A palette image's index means nothing, so its colour's red is used.
     */
    private static int grey(BufferedImage image, int x, int y) {
        if (image.getColorModel() instanceof java.awt.image.IndexColorModel) {
            return (image.getRGB(x, y) >> 16) & 0xFF;
        }
        int bits = image.getSampleModel().getSampleSize(0);
        int sample = image.getRaster().getSample(x, y, 0);
        return bits == 8 ? sample : bits > 8 ? sample >> (bits - 8) : sample * 255 / ((1 << bits) - 1);
    }

    private static int toByte(float value) {
        return Math.round(Math.max(0.0f, Math.min(1.0f, value)) * 255.0f);
    }

    private static byte[] encode(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(16 * 1024);
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
