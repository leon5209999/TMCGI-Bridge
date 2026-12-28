package dev.leon.tmcgiue;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Iterator;

/**
 * Makes the images of a resource pack small enough to send before they are sent. A pack of very large textures (2048 or 4096 pixels a side, with labPBR maps) gave
 * tens of gigabytes to pass to the renderer, keep and decode there, and textures of hundreds of megabytes on the graphics card for every entity: the renderer
 * stalled for seconds, and on a card with its own memory the frame rate collapsed once that memory was full.
 *
 * An image within the limits is passed on as it is (only its header is read). A larger one is read with every n-th pixel (n a power of two): the reader decodes
 * row by row and keeps only those, so even a long animation strip is never held whole. Every pixel kept is a pixel of the image, not an average: Minecraft's
 * textures are drawn nearest-neighbour, and the labPBR maps pack values into channels (an alpha of 255 means no emission) that an average would break. A strip
 * of square frames keeps its frame count, so the .mcmeta still fits.
 */
final class TextureScaler {
    /** Block textures: the renderer's atlas cells are at most 512 pixels (tmcgi.Atlas.MaxCellSize, 128 by default). */
    static final int BLOCK_SIZE = 512;
    /** Entity and item textures, which the renderer keeps as textures of their own: 1024 is a 64x pack's skin. */
    static final int ENTITY_SIZE = 1024;
    /** The longest side of any image sent (an animation strip of many frames): the renderer's largest texture is 16384. */
    static final int MAX_SIDE = 16384;

    private TextureScaler() {
    }

    /** The width and height of a png from its header, or null when it is not one. */
    static int[] size(byte[] png) {
        if (png.length < 24 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') {
            return null;
        }
        ByteBuffer header = ByteBuffer.wrap(png);
        return new int[] {header.getInt(16), header.getInt(20)};
    }

    /** The width and height of a png that is read from a stream, from its first 24 bytes; null when it is not one. */
    static int[] size(InputStream in) throws IOException {
        byte[] header = in.readNBytes(24);
        return header.length == 24 ? size(header) : null;
    }

    /**
     * The png with its frame width at most limit (the frame: the width, as Minecraft's strips are square frames one under the other) and no side over MAX_SIDE; the
     * same bytes when it already is, or when it cannot be read (the renderer then gets what it got before).
     */
    static byte[] limit(byte[] png, int limit, String what) {
        int[] size = size(png);
        if (size == null || size[0] <= 0 || size[1] <= 0) {
            return png;
        }
        int step = 1;
        while (size[0] / step > limit || size[1] / step > MAX_SIDE) {
            step *= 2;
        }
        if (step == 1) {
            return png;
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(png))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return png;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                ImageReadParam param = reader.getDefaultReadParam();
                // The pixel in the middle of each step x step block, as the renderer's atlas samples.
                int offset = step / 2;
                param.setSourceSubsampling(step, step, offset, offset);
                BufferedImage image = reader.read(0, param);
                ByteArrayOutputStream out = new ByteArrayOutputStream(image.getWidth() * image.getHeight());
                if (!ImageIO.write(image, "png", out)) {
                    return png;
                }
                byte[] smaller = out.toByteArray();
                if (REPORTED.add(what)) {
                    TmcgiUeBridgeClient.LOGGER.info("The image {} was made smaller to send: {} x {} to {} x {} ({} KB to {} KB)", what, size[0], size[1], image.getWidth(),
                        image.getHeight(), png.length / 1024, smaller.length / 1024);
                }
                return smaller;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The image {} ({} x {}) could not be made smaller: it is sent as it is", what, size[0], size[1], e);
            return png;
        }
    }

    /** One log line per image is plenty: an image is made smaller again on every connection. */
    private static final java.util.Set<String> REPORTED = java.util.concurrent.ConcurrentHashMap.newKeySet();
}
