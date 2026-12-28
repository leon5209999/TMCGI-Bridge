package dev.leon.tmcgiue;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.leon.tmcgiue.core.SharedMemory;
import dev.leon.tmcgiue.core.ViewStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Platform: the pictures of the translators' extra views (api.View, core.ViewStore). The renderer draws each view into shared memory of its own and says its name in
 * a VIEW_MEMORY frame; every frame this copies a new complete picture into the view's texture, which Minecraft knows under ViewStore.textureId.
 *
 * <p>Layout of a view's memory (written by the renderer), little endian: uint32 magic 'TMVW', uint32 version 1, int32 width, int32 height, uint64
 * sequence (odd while a picture is written, even when complete), padding up to byte 64, then width * height * 4 bytes of RGBA, top row first.
 */
final class ExtraViews {
    private static final int MAGIC = 0x57564D54;
    private static final int HEADER = 64;

    private record Announced(int id, String name, long size) {
    }

    private static final ConcurrentLinkedQueue<Announced> ANNOUNCED = new ConcurrentLinkedQueue<>();
    private static final Map<Integer, Shown> SHOWN = new HashMap<>();

    private static final class Shown {
        SharedMemory memory;
        String name;
        /** The picture in memory, and its texture on the graphics card. */
        NativeImage pixels;
        TextureResources texture;
        int width;
        int height;
        long sequence = -1;
    }

    private ExtraViews() {
    }

    /** VIEW_MEMORY from the renderer (its connection thread). */
    static void onMemory(ByteBuffer buffer) {
        if (buffer.remaining() < 16) {
            return;
        }
        int id = buffer.getInt();
        long size = buffer.getLong();
        int length = Math.max(0, Math.min(buffer.getInt(), buffer.remaining()));
        byte[] name = new byte[length];
        buffer.get(name);
        ANNOUNCED.add(new Announced(id, new String(name, StandardCharsets.UTF_8), size));
    }

    /** Render thread, every frame: opens the memory of new views, copies new pictures, lets go of views that are gone. */
    static void poll(Minecraft minecraft) {
        for (Announced announced; (announced = ANNOUNCED.poll()) != null; ) {
            Shown shown = SHOWN.computeIfAbsent(announced.id, k -> new Shown());
            if (announced.name.equals(shown.name)) {
                continue;
            }
            closeMemory(shown);
            if (announced.name.isEmpty()) {
                TmcgiUeBridgeClient.LOGGER.warn("[TMCGI API] event=view_memory_failed view={} (the renderer could not make its shared memory)", announced.id);
                continue;
            }
            try {
                shown.memory = SharedMemory.open(announced.name, announced.size);
                shown.name = announced.name;
                shown.sequence = -1;
            } catch (Throwable e) {
                TmcgiUeBridgeClient.LOGGER.warn("[TMCGI API] event=view_memory_failed view={} name={}", announced.id, announced.name, e);
            }
        }
        if (SHOWN.isEmpty()) {
            return;
        }
        java.util.Set<Integer> live = new java.util.HashSet<>();
        for (ViewStore.Snapshot view : ViewStore.INSTANCE.views()) {
            live.add(view.id());
        }
        var iterator = SHOWN.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!live.contains(entry.getKey())) {
                release(minecraft, entry.getKey(), entry.getValue());
                iterator.remove();
                continue;
            }
            copy(minecraft, entry.getKey(), entry.getValue());
        }
    }

    /** A new connection: the renderer makes new memory for every view. */
    static void reset(Minecraft minecraft) {
        for (var entry : SHOWN.entrySet()) {
            closeMemory(entry.getValue());
        }
    }

    private static void copy(Minecraft minecraft, int id, Shown shown) {
        SharedMemory memory = shown.memory;
        if (memory == null) {
            return;
        }
        ByteBuffer map = memory.buffer;
        if (map.capacity() < HEADER || map.getInt(0) != MAGIC) {
            return;
        }
        long before = map.getLong(16);
        if ((before & 1) != 0 || before == shown.sequence) {
            return;
        }
        int width = map.getInt(8);
        int height = map.getInt(12);
        if (width <= 0 || height <= 0 || (long) width * height * 4 > map.capacity() - HEADER) {
            return;
        }
        if (shown.texture == null || width != shown.width || height != shown.height) {
            closeTexture(minecraft, id, shown);
            shown.pixels = new NativeImage(NativeImage.Format.RGBA, width, height, true);
            shown.texture = TextureResources.from2dImage(() -> "TMCGI view " + id, shown.pixels);
            shown.width = width;
            shown.height = height;
            minecraft.getTextureManager().registerProvider(Identifier.parse(ViewStore.textureId(id)), new ExternalTextureProvider(shown.texture));
        }
        int size = width * height * 4;
        MemoryUtil.memByteBuffer(shown.pixels.getPointer(), size).put(0, map, HEADER, size);
        // Overwritten while it was copied: the next frame tries again.
        if (map.getLong(16) != before) {
            return;
        }
        shown.sequence = before;
        shown.pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), shown.texture.texture());
        ViewStore.INSTANCE.pictureArrived(id);
    }

    private static void release(Minecraft minecraft, int id, Shown shown) {
        closeMemory(shown);
        closeTexture(minecraft, id, shown);
    }

    /** The texture manager does not close a texture that was made outside it. */
    private static void closeTexture(Minecraft minecraft, int id, Shown shown) {
        if (shown.texture != null) {
            minecraft.getTextureManager().release(Identifier.parse(ViewStore.textureId(id)));
            shown.texture.close();
            shown.texture = null;
        }
        if (shown.pixels != null) {
            shown.pixels.close();
            shown.pixels = null;
        }
    }

    private static void closeMemory(Shown shown) {
        if (shown.memory != null) {
            shown.memory.close();
            shown.memory = null;
        }
        shown.name = null;
    }
}
