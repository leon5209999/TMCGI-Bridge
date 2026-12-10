package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.SharedMemory;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import net.minecraft.client.Minecraft;

import java.nio.ByteBuffer;

/**
 * The frames the renderer draws, from the shared memory it names in a FRAME_MEMORY frame: a 64 byte header with the size, a
 * sequence number, the number of the pose the picture was drawn with and how long the renderer took for it, then RGBA, bottom row first. They replace the world in Minecraft's frame: the picture is written into the main render
 * target, and the interface is drawn over it as usual.
 *
 * The pictures go to the graphics card through upload buffers that stay mapped (SLOTS of them, in turn): each new picture is copied out of the shared memory straight into one,
 * and the card copies it into the texture itself. Writing the picture into the texture from the computer's memory (writeToTexture) was a glTexSubImage2D in Minecraft's
 * OpenGL backend: the driver has to take all of the picture (many megabytes) before it returns, into a texture the card was still using, and Minecraft's frame waited
 * for it. With frame sync, that time went into the frames of both Minecraft and the renderer (Intel Arc, OpenGL: both at about 34 frames a second, the renderer's
 * graphics card idle a third of the time; Vulkan stages the write itself). Render thread only.
 *
 * 1.20.1: Minecraft draws with OpenGL only and has no GPU device layer (26.3: GpuBuffer, CommandEncoder, GpuFence), so the slots are pixel buffer objects written
 * through glMapBufferRange, the card's copy is glTexSubImage2D from the bound one, and each slot waits for its copy with a fence sync. Scaling is a framebuffer blit.
 */
final class FrameShare {
    private static final int HEADER = 64;
    /**
     * How long the last frame is kept when the renderer delivers no new one. The renderer can stall for a second or more (a burst of new
     * sections, a resize, shader compiles); showing Minecraft's own world for that time is a jarring flash, so the last frame stays up and
     * only a renderer that has really gone (closed, crashed) lets Minecraft draw the world itself again.
     */
    private static final long STALE_NANOS = 10_000_000_000L;

    /** What the renderer said last (FRAME_MEMORY): another thread sets it. An empty name: it has none. */
    private record Announced(String name, long size) {
    }

    private static volatile Announced announced;

    static void announce(String name, long size) {
        TmcgiUeBridgeClient.LOGGER.info("The renderer's frames are in the shared memory '{}', {} bytes", name, size);
        announced = new Announced(name, size);
    }

    /** The renderer has ended: its shared memory's name goes too, if it could not see to that itself. */
    static void forgetName() {
        Announced last = announced;
        if (last != null) {
            SharedMemory.unlink(last.name());
        }
    }

    private SharedMemory memory;
    private Announced opened;
    private boolean failureShown;
    private ByteBuffer map;
    /** The width and height of the picture in pictureSlot. */
    private int width;
    private int height;
    private static final int SLOTS = 3;
    /** The pixel buffer objects, 0 where none is made yet. */
    private final int[] slots = new int[SLOTS];
    /** When the card is done with each slot (the last copy out of it), 0 when nothing is waiting: the slot is written unsynchronized, so it waits for this first. */
    private final long[] slotFences = new long[SLOTS];
    private long slotSize;
    /** The slot that holds the newest complete picture, -1 while there is none. */
    private int pictureSlot = -1;
    private long lastSequence = -1;
    /** The frame number of the pose the current picture was drawn with, -1 when the renderer does not say; and how many pictures came so far. */
    private int pictureFrame = -1;
    /** The milliseconds the renderer took from the arrival of that pose to writing the picture, negative when it does not say. */
    private float rendererMillis = -1;
    private long pictures;
    private boolean newPicture;
    private long lastChange;
    /** The time between the renderer's new pictures, averaged over the last few. */
    private long pictureInterval;

    FrameShare() {
    }

    /** The shared memory the renderer named last: a new name is a new renderer. Tried once for each name. */
    private boolean open() {
        Announced current = announced;
        if (current == opened) {
            return map != null;
        }
        opened = current;
        if (memory != null) {
            map = null;
            memory.close();
            memory = null;
        }
        // The new renderer counts from the start again.
        lastSequence = -1;
        if (current == null) {
            return false;
        }
        if (current.name().isEmpty()) {
            TmcgiUeBridgeClient.LOGGER.warn("The renderer could not make the shared memory for its frames");
            showFailure();
            return false;
        }
        try {
            memory = SharedMemory.open(current.name(), current.size());
            map = memory.buffer;
            return true;
        } catch (Throwable e) {
            TmcgiUeBridgeClient.LOGGER.warn("The renderer's shared memory '{}' could not be opened", current.name(), e);
            showFailure();
            return false;
        }
    }

    /** The world stays blank without pictures: the player is told what to do. */
    private void showFailure() {
        if (failureShown) {
            return;
        }
        failureShown = true;
        Minecraft.getInstance().gui.getChat().addMessage(TmcgiSettingsScreen.t("chat.frameMemoryFailed"));
    }

    /** Copies the newest complete frame out of the file, if there is a new one. */
    private void poll() {
        if (!open()) {
            return;
        }
        if (map.getInt(0) != 0x474D4654) {
            return;
        }
        long before = map.getLong(16);
        if ((before & 1) != 0) {
            return;
        }
        if (before == lastSequence) {
            return;
        }
        int w = map.getInt(8);
        int h = map.getInt(12);
        if (w <= 0 || h <= 0) {
            return;
        }
        if ((long) w * h * 4 > map.capacity() - HEADER) {
            return;
        }
        int size = w * h * 4;
        if (size != slotSize) {
            closeSlots();
            slotSize = size;
        }
        // Never the slot of the picture shown now: a copy that is thrown away below (the renderer overwrote the picture while it was read, or changed size, as it does
        // once it knows the window) leaves that one as it is, with its own width and height.
        int slot = (pictureSlot + 1) % SLOTS;
        if (slots[slot] == 0) {
            slots[slot] = GL15.glGenBuffers();
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, slots[slot]);
            GL15.glBufferData(GL21.GL_PIXEL_UNPACK_BUFFER, size, GL15.GL_STREAM_DRAW);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        }
        long copyStart = System.nanoTime();
        awaitSlot(slot);
        long fenceDone = System.nanoTime();
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, slots[slot]);
        try {
            ByteBuffer mapped = GL30.glMapBufferRange(GL21.GL_PIXEL_UNPACK_BUFFER, 0, size, GL30.GL_MAP_WRITE_BIT | GL30.GL_MAP_UNSYNCHRONIZED_BIT);
            if (mapped == null) {
                return;
            }
            mapped.put(0, map, HEADER, size);
            GL15.glUnmapBuffer(GL21.GL_PIXEL_UNPACK_BUFFER);
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        }
        // The renderer overwrote it while we copied: try again next frame.
        boolean overwritten = map.getLong(16) != before;
        LatencyProbe.copied(fenceDone - copyStart, System.nanoTime() - fenceDone, overwritten);
        if (overwritten) {
            return;
        }
        pictureSlot = slot;
        width = w;
        height = h;
        lastSequence = before;
        long now = System.nanoTime();
        if (lastChange != 0) {
            // A stall (sections loading) counts as at most 100 ms, so that the pace comes back soon after it.
            long interval = Math.min(now - lastChange, 100_000_000L);
            pictureInterval = pictureInterval == 0 ? interval : pictureInterval + (interval - pictureInterval) / 8;
        }
        lastChange = now;
        pictureFrame = map.getInt(24) - 1;
        rendererMillis = map.getFloat(28);
        pictures++;
        newPicture = true;
    }

    /** The time between the renderer's new pictures lately, in nanoseconds; 0 when it has delivered none for a while. */
    long pictureIntervalNanos() {
        return lastChange != 0 && System.nanoTime() - lastChange < 500_000_000L ? pictureInterval : 0;
    }

    /** True while the renderer keeps delivering frames. */
    boolean isLive() {
        poll();
        return pictureSlot >= 0 && System.nanoTime() - lastChange < STALE_NANOS;
    }

    /**
     * The longest a frame waits for the picture of its pose. Past it the newest picture is shown, and frames do not wait again until a new picture comes:
     * a renderer that stalls (sections loading, shaders compiling) or has gone must not hold Minecraft at this pace.
     */
    private static final long WAIT_NANOS = 100_000_000L;
    private boolean waitTimedOut;
    private long picturesAtTimeout;

    /**
     * Waits until the picture drawn with pose number frame (or a later one) is there, at most WAIT_NANOS. Does not wait for a renderer that does not say which
     * pose its pictures have (an older one).
     */
    private void waitFor(int frame) {
        if (waitTimedOut) {
            if (pictures == picturesAtTimeout) {
                return;
            }
            waitTimedOut = false;
        }
        long waitStart = System.nanoTime();
        long deadline = waitStart + WAIT_NANOS;
        while (true) {
            poll();
            if (map == null || pictures > 0 && pictureFrame < 0) {
                return;
            }
            if (pictureFrame - frame >= 0) {
                LatencyProbe.waited(System.nanoTime() - waitStart, false, frame, pictureFrame, map.getInt(24) - 1);
                return;
            }
            if (System.nanoTime() - deadline >= 0) {
                waitTimedOut = true;
                picturesAtTimeout = pictures;
                // What the shared memory has now, next to what was copied out of it: a newer picture there that never made it out points at the copy.
                LatencyProbe.waited(System.nanoTime() - waitStart, true, frame, pictureFrame, map.getInt(24) - 1);
                return;
            }
            // The renderer writes the picture within a few milliseconds of its frame: look again soon, without keeping a core busy.
            java.util.concurrent.locks.LockSupport.parkNanos(50_000L);
        }
    }

    /**
     * Draws the newest frame into the target, if it has the target's size. With waitFrame 0 or more, first waits for the picture of that pose (waitFor);
     * -1 shows the newest one there is. Render thread.
     */
    boolean draw(RenderTarget target, int waitFrame) {
        if (waitFrame >= 0) {
            waitFor(waitFrame);
        }
        if (!isLive()) {
            return false;
        }
        int texture = target.getColorTextureId();
        if (texture <= 0) {
            return false;
        }
        try {
            boolean drawn = upload(target, texture);
            if (drawn) {
                LatencyProbe.shown(TmcgiUeBridgeClient.poseFrame(), pictureFrame, pictures, newPicture, newPicture ? rendererMillis : -1);
                newPicture = false;
            }
            return drawn;
        } catch (RuntimeException e) {
            // A picture that cannot be written (its size changed under us) is skipped; the next frame is drawn again. It must not end the game.
            if (!uploadFailed) {
                uploadFailed = true;
                TmcgiUeBridgeClient.LOGGER.warn("The renderer's frame ({} x {}) could not be drawn into the {} x {} target", width, height, target.width, target.height, e);
            }
            return false;
        }
    }

    private boolean uploadFailed;

    private boolean upload(RenderTarget target, int texture) {
        if (width == target.width && height == target.height) {
            copyPicture(texture);
            return true;
        }
        // The renderer has not caught up with the size of the window yet (or cannot): scale its frame to fit, on the GPU.
        if (scaleTarget == null || scaleTarget.width != width || scaleTarget.height != height) {
            if (scaleTarget != null) {
                scaleTarget.destroyBuffers();
            }
            scaleTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        }
        copyPicture(scaleTarget.getColorTextureId());
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scaleTarget.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, target.width, target.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        target.bindWrite(false);
        return true;
    }

    /** The card copies the picture out of its slot into the texture; the slot is written again only once that copy is done (awaitSlot). */
    private void copyPicture(int texture) {
        GlStateManager._bindTexture(texture);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, slots[pictureSlot]);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        if (slotFences[pictureSlot] != 0) {
            GL32.glDeleteSync(slotFences[pictureSlot]);
        }
        slotFences[pictureSlot] = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
    }

    private void awaitSlot(int slot) {
        long fence = slotFences[slot];
        if (fence != 0) {
            GL32.glClientWaitSync(fence, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, GL32.GL_TIMEOUT_IGNORED);
            GL32.glDeleteSync(fence);
            slotFences[slot] = 0;
        }
    }

    /** The picture changed size: the slots are made again at the new size, once the card is done with them. */
    private void closeSlots() {
        for (int slot = 0; slot < SLOTS; slot++) {
            awaitSlot(slot);
            if (slots[slot] != 0) {
                GL15.glDeleteBuffers(slots[slot]);
                slots[slot] = 0;
            }
        }
        pictureSlot = -1;
    }

    private TextureTarget scaleTarget;
}
