package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.textures.GpuTexture;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Reads the finished frame of the main render target back (the world is not drawn then, so it holds only the interface on a transparent
 * background) and hands it to the connection. A frame identical to the last one is not sent again: most of the time the interface does not change.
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
    private final ArrayDeque<GpuBuffer> freeBuffers = new ArrayDeque<>();
    private long readbackSize;

    UiCapture(BridgeConnection connection) {
        this.connection = connection;
    }

    /** Render thread, after the interface has been drawn. */
    void capture(RenderTarget target) {
        if (inFlight.get() >= MAX_IN_FLIGHT) {
            return;
        }
        GpuTexture texture = target.getColorTexture();
        if (texture == null || texture.isClosed()) {
            return;
        }
        int width = texture.getWidth(0);
        int height = texture.getHeight(0);
        int pixelSize = texture.getFormat().pixelSize();
        if (pixelSize != 4 || width <= 0 || height <= 0) {
            return;
        }
        long size = (long) width * height * pixelSize;
        GpuDevice device = RenderSystem.getDevice();
        if (size != readbackSize) {
            closeFreeBuffers();
            readbackSize = size;
        }
        GpuBuffer buffer = freeBuffers.poll();
        if (buffer == null || buffer.isClosed()) {
            buffer = device.createBuffer(() -> "TMCGI interface readback",
                GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_HINT_CLIENT_STORAGE | GpuBuffer.USAGE_COPY_DST, size);
        }
        GpuBuffer readback = buffer;
        inFlight.incrementAndGet();
        device.createCommandEncoder().copyTextureToBuffer(texture, readback, 0L, () -> finish(readback, width, height, size), 0);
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
    private void finish(GpuBuffer buffer, int width, int height, long size) {
        // 1.21.11 PORT: the command encoder maps a buffer (26.2: the buffer itself).
        try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, true, false)) {
            ByteBuffer data = view.data();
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
            if (size == readbackSize) {
                freeBuffers.add(buffer);
            } else {
                buffer.close();
            }
            inFlight.decrementAndGet();
        }
    }

    private void closeFreeBuffers() {
        for (GpuBuffer buffer : freeBuffers) {
            buffer.close();
        }
        freeBuffers.clear();
    }
}
