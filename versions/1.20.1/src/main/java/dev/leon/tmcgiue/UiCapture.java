package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Reads the finished frame of the main render target back (the world is not drawn then, so it holds only the interface on a transparent
 * background) and hands it to the connection. A frame identical to the last one is not sent again: most of the time the interface does not change.
 *
 * 1.20.1: OpenGL only (26.3: GpuDevice.copyTextureToBuffer with a callback). The picture is read into a pixel pack buffer with glReadPixels and a fence sync is set
 * behind it; each later call finishes the readbacks whose fence has passed, so the render thread never waits for the card.
 */
final class UiCapture {
    private static final int MAX_IN_FLIGHT = 2;

    private final BridgeConnection connection;
    private final AtomicInteger inFlight = new AtomicInteger();
    private byte[] previous;
    private int previousGeneration = -1;
    /**
     * Readback buffers that are free again, all of readbackSize. They are kept rather than made for each frame (a picture of the window is many megabytes), and are
     * in the computer's memory (USAGE_HINT_CLIENT_STORAGE): Minecraft's OpenGL backend otherwise lets the driver put a buffer that is mapped for reading in the
     * graphics card's memory, where reading a frame of the interface took most of each frame (Intel Arc: about 10 frames a second). Render thread only.
     */
    private final ArrayDeque<Integer> freeBuffers = new ArrayDeque<>();
    private long readbackSize;

    /** A readback on its way: its pack buffer, the fence behind its glReadPixels, and the picture's size. */
    private record Pending(int buffer, long fence, int width, int height, long size) {
    }

    private final ArrayDeque<Pending> pending = new ArrayDeque<>();

    UiCapture(BridgeConnection connection) {
        this.connection = connection;
    }

    /** Render thread, after the interface has been drawn. */
    void capture(RenderTarget target) {
        finishReady();
        if (inFlight.get() >= MAX_IN_FLIGHT) {
            return;
        }
        int width = target.width;
        int height = target.height;
        if (width <= 0 || height <= 0 || target.frameBufferId <= 0) {
            return;
        }
        long size = (long) width * height * 4;
        if (size != readbackSize) {
            closeFreeBuffers();
            readbackSize = size;
        }
        Integer free = freeBuffers.poll();
        int buffer;
        if (free != null) {
            buffer = free;
        } else {
            buffer = GL15.glGenBuffers();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, size, GL15.GL_STREAM_READ);
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        target.bindWrite(false);
        inFlight.incrementAndGet();
        pending.add(new Pending(buffer, GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0), width, height, size));
    }

    /** The readbacks whose fence the card has passed, oldest first. */
    private void finishReady() {
        while (!pending.isEmpty()) {
            Pending next = pending.peek();
            int status = GL32.glClientWaitSync(next.fence(), 0, 0L);
            if (status != GL32.GL_ALREADY_SIGNALED && status != GL32.GL_CONDITION_SATISFIED) {
                return;
            }
            pending.poll();
            GL32.glDeleteSync(next.fence());
            finish(next.buffer(), next.width(), next.height(), next.size());
        }
    }

    private int captured;
    private int sent;
    private long windowStart = System.nanoTime();

    /**
     * Render thread. The texture's first row is the bottom of the picture, so the picture sent starts with its last row. Each row is compared straight from the
     * mapped buffer with the same row of the last picture sent, and only rows from the first that differs on are copied: most frames the interface is unchanged
     * and this reads the window's picture once, where copying it out, turning it over and comparing the copy went through it three times (measured:
     * about 15% of Minecraft's render thread at a high window resolution).
     */
    private void finish(int buffer, int width, int height, long size) {
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        try {
            ByteBuffer data = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, size, GL30.GL_MAP_READ_BIT);
            if (data == null) {
                return;
            }
            int generation = connection.generation();
            boolean changed = generation != previousGeneration;
            if (previous == null || previous.length != size) {
                previous = new byte[(int) size];
                changed = true;
            }
            int rowBytes = width * 4;
            int y = 0;
            if (!changed) {
                for (; y < height; y++) {
                    int source = (height - 1 - y) * rowBytes;
                    if (data.slice(source, rowBytes).mismatch(ByteBuffer.wrap(previous, y * rowBytes, rowBytes)) >= 0) {
                        changed = true;
                        break;
                    }
                }
            }
            captured++;
            if (changed) {
                for (; y < height; y++) {
                    data.get((height - 1 - y) * rowBytes, previous, y * rowBytes, rowBytes);
                }
                previousGeneration = generation;
                connection.sendUi(BridgeProtocol.ui(width, height, previous));
                sent++;
            }
            long now = System.nanoTime();
            if (now - windowStart > 2_000_000_000L) {
                TmcgiUeBridgeClient.LOGGER.info("Interface: {} frames read back, {} sent in the last two seconds", captured, sent);
                captured = 0;
                sent = 0;
                windowStart = now;
            }
        } catch (RuntimeException e) {
            TmcgiUeBridgeClient.LOGGER.warn("Reading back the interface failed", e);
        } finally {
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            if (size == readbackSize) {
                freeBuffers.add(buffer);
            } else {
                GL15.glDeleteBuffers(buffer);
            }
            inFlight.decrementAndGet();
        }
    }

    private void closeFreeBuffers() {
        for (int buffer : freeBuffers) {
            GL15.glDeleteBuffers(buffer);
        }
        freeBuffers.clear();
    }
}
