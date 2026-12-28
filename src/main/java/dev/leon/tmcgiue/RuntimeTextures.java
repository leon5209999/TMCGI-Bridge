package dev.leon.tmcgiue;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Platform: what the texture manager no longer says since 26.4. It holds only handles of textures on the graphics card: not the atlas behind a name, and no pixels of a
 * texture that was made at run time (a downloaded skin or cape, a map, a mod's picture). The atlases are noted as they are uploaded (TextureAtlasMixin), and
 * the pixels are read back from the card, which takes a frame or two (FrontendGpuDeviceMixin lets those textures be read).
 */
public final class RuntimeTextures {
    /** The atlases that have their sprites, by the name their texture is registered under. */
    private static final Map<Identifier, TextureAtlas> ATLASES = new ConcurrentHashMap<>();
    /** The textures being read back, or read and not yet asked for again. Render thread. */
    private static final Map<Identifier, Read> READS = new HashMap<>();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private static final byte[] NOTHING = new byte[0];
    /** A result that nobody took for this long is not given out any more: the texture may have other pixels by now. */
    private static final long KEPT_NANOS = 2_000_000_000L;

    private static final class Read {
        final GpuTexture texture;
        boolean done;
        long doneAt;
        byte[] png = NOTHING;

        Read(GpuTexture texture) {
            this.texture = texture;
        }
    }

    private RuntimeTextures() {
    }

    /** TextureAtlasMixin: the atlas has its sprites now. */
    public static void atlasUploaded(TextureAtlas atlas) {
        ATLASES.put(atlas.location(), atlas);
    }

    /** TextureAtlasMixin: its sprites are gone (closed, or about to be made again). */
    public static void atlasCleared(TextureAtlas atlas) {
        ATLASES.remove(atlas.location(), atlas);
    }

    /** The atlas whose texture is registered under the name, null when it is none. */
    static TextureAtlas atlas(Identifier location) {
        return ATLASES.get(location);
    }

    /** Whether the texture is being read back: its pixels come in a frame or two. Render thread. */
    static boolean reading(Identifier location) {
        Read read = READS.get(location);
        return read != null && !read.done;
    }

    /** Whether a read back has ended and read(location) has its result. Render thread. */
    static boolean arrived(Identifier location) {
        Read read = READS.get(location);
        return read != null && read.done;
    }

    /**
     * The pixels of the texture (its largest mip) as a png. Empty the first time, when the reading back starts, until it has ended (see reading and arrived), and when the
     * texture cannot be read. A result is handed out once: the next call reads the texture as it is then. Render thread.
     */
    static byte[] read(Identifier location, TextureHandle handle) {
        GpuTexture texture = handle == null || handle.textureView() == null ? null : handle.textureView().texture();
        Read read = READS.get(location);
        if (read != null) {
            if (!read.done) {
                return NOTHING;
            }
            READS.remove(location);
            if (read.texture == texture && System.nanoTime() - read.doneAt < KEPT_NANOS) {
                return read.png;
            }
            // Another texture has the name by now, or the result is old: the texture is read as it is now.
        }
        if (texture == null || texture.isClosed()) {
            return NOTHING;
        }
        if (texture.getFormat() != GpuFormat.RGBA8_UNORM || texture.getDepthOrLayers() != 1 || (texture.usage() & GpuTexture.USAGE_COPY_SRC) == 0) {
            if (REPORTED.add(location.toString())) {
                TmcgiUeBridgeClient.LOGGER.warn("The run-time texture {} is of a kind that cannot be read back (format {}, usage {})", location, texture.getFormat(), texture.usage());
            }
            return NOTHING;
        }
        start(location, texture);
        return NOTHING;
    }

    private static void start(Identifier location, GpuTexture texture) {
        int width = texture.getWidth(0);
        int height = texture.getHeight(0);
        Read read = new Read(texture);
        GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "TMCGI texture readback", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) width * height * 4);
        try {
            RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, 0);
        } catch (RuntimeException e) {
            buffer.close();
            throw e;
        }
        READS.put(location, read);
        RenderSystem.queueFencedTask(() -> finish(location, read, buffer, width, height));
    }

    /** Render thread, once the card has made the copy. An image's first row is the texture's first row. */
    private static void finish(Identifier location, Read read, GpuBuffer buffer, int width, int height) {
        try (GpuBufferSlice.MappedView view = buffer.map(true, false); NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, false)) {
            ByteBuffer data = view.data();
            int size = width * height * 4;
            MemoryUtil.memByteBuffer(image.getPointer(), size).put(0, data, data.position(), size);
            read.png = EntityCapture.encodePng(image);
        } catch (Exception e) {
            if (REPORTED.add(location.toString())) {
                TmcgiUeBridgeClient.LOGGER.warn("The run-time texture {} could not be read back", location, e);
            }
        } finally {
            read.done = true;
            read.doneAt = System.nanoTime();
            buffer.close();
        }
    }
}
