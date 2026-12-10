package dev.leon.tmcgiue.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The TCP connection to the renderer, which listens. A thread keeps trying to connect, and writes the queued frames. Only the
 * newest pose is kept, older ones are not worth sending. While there is no connection nothing is queued: when it comes up the
 * game side is asked to send everything again (consumeResync).
 */
public final class BridgeConnection {
    /** What the platform does with what the renderer sends. */
    public interface Receiver {
        /**
         * A frame from the renderer, on the reader thread: its type and the payload after the type byte (little endian). WINDOW and SECTIONS_HANDLED are kept by the
         * connection and do not come here. A frame that is cut short may throw BufferUnderflowException or IllegalArgumentException: it is ignored.
         */
        void received(int type, ByteBuffer payload);

        /** A connection was made, on the writer thread: returns the first frame to send (the settings), or null. */
        byte[] connected();
    }

    private final String host;
    private final int port;
    private final Receiver receiver;
    private final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>(50000);
    private final AtomicReference<byte[]> latestPose = new AtomicReference<>();
    /** Released for each new pose: the writer, waiting for something to write, writes it at once instead of at its next look (see run). */
    private final java.util.concurrent.Semaphore wake = new java.util.concurrent.Semaphore(0);
    private final AtomicBoolean resync = new AtomicBoolean();
    private final AtomicReference<byte[]> latestUi = new AtomicReference<>();
    private final AtomicReference<byte[]> latestEntities = new AtomicReference<>();
    private final AtomicReference<byte[]> latestParticles = new AtomicReference<>();
    /** Small frames that must all arrive, in order, but not wait behind the sections: weather, lightning. */
    private final java.util.concurrent.ConcurrentLinkedQueue<byte[]> urgent = new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** The bytes that wait in both queues. A renderer that stops reading must not make them grow without end: past the limit what waits is dropped and sent again. */
    private final java.util.concurrent.atomic.AtomicLong queuedBytes = new java.util.concurrent.atomic.AtomicLong();
    /** On this connection: the section frames queued (less the dropped ones), and how many of them the renderer says it has taken in (SECTIONS_HANDLED). */
    private final java.util.concurrent.atomic.AtomicLong sectionsQueued = new java.util.concurrent.atomic.AtomicLong();
    private volatile long sectionsHandled;
    private volatile boolean handledSaid;
    private static final long MAX_QUEUED_BYTES = 512L << 20;
    /** The size of the renderer's window in pixels, once it has told us. Zero while it has not. */
    private volatile int rendererWidth;
    private volatile int rendererHeight;
    /** Counts connections, so that state tied to one connection can notice a new one. */
    private volatile int generation;
    /** How many times the game side told the renderer to forget everything (CLEAR): what the renderer keeps of the far terrain (the world, the names) goes with it. */
    private volatile int clears;
    /** Counts the times that the queue was emptied because the renderer fell behind: what was queued is lost, state that is sent once has to be sent again. */
    private volatile int overflows;
    /** Counts both: a new connection and an emptied queue. State that is sent once (and kept by the renderer) is sent again when this changes. */
    private volatile int epoch;
    /**
     * Set when the queues were emptied, until the writer has written what was left (the renderer reads again). Meanwhile nothing is queued: sending it all again
     * while the renderer is stuck would only fill the queues once more, over and over.
     */
    private volatile boolean behind;
    private volatile boolean connected;
    private volatile boolean stopping;
    private Thread thread;

    public BridgeConnection(String host, int port, Receiver receiver) {
        this.host = host;
        this.port = port;
        this.receiver = receiver;
    }

    public void start() {
        thread = new Thread(this::run, "TMCGI-UE-Bridge");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        stopping = true;
        if (thread != null) {
            thread.interrupt();
        }
    }

    public boolean isConnected() {
        return connected;
    }

    /** True once after each new connection: everything has to be sent again. */
    public boolean consumeResync() {
        return resync.getAndSet(false);
    }

    /** The renderer's largest frame: it drops the connection on a larger one, and everything would be sent again, and again. */
    private static final int MAX_FRAME_BYTES = 192 * 1024 * 1024;

    /** True, with a warning, for a frame the renderer would not take: it is not sent. */
    private static boolean tooLarge(byte[] frame) {
        if (frame.length - 4 <= MAX_FRAME_BYTES) {
            return false;
        }
        Log.LOGGER.warn("A frame of type {} is {} MB, more than the renderer takes: it is not sent", frame.length > 4 ? frame[4] : -1, frame.length >> 20);
        return true;
    }

    public void send(byte[] frame) {
        if (!connected || behind || tooLarge(frame)) {
            return;
        }
        if (!queue.offer(frame)) {
            // The renderer cannot keep up. Start over once it has caught up.
            overflow();
            return;
        }
        if (isSection(frame)) {
            sectionsQueued.incrementAndGet();
        }
        if (queuedBytes.addAndGet(frame.length) > MAX_QUEUED_BYTES) {
            overflow();
        }
    }

    private static boolean isSection(byte[] frame) {
        return frame.length > 4 && frame[4] == BridgeProtocol.SECTION;
    }

    /**
     * Whether more sections may be queued: fewer than maxUnhandled of those sent wait for the renderer to take them in, or, for a renderer that does not say how many
     * it has, fewer than maxQueuedBytes wait in the queue.
     */
    public boolean maySendSections(long maxUnhandled, long maxQueuedBytes) {
        if (!connected) {
            return true;
        }
        if (handledSaid) {
            return sectionsQueued.get() - sectionsHandled < maxUnhandled;
        }
        return queuedBytes.get() < maxQueuedBytes;
    }

    /** The renderer fell behind: what waits is dropped, and nothing more is queued until the writer has caught up (see caughtUp). */
    private synchronized void overflow() {
        dropQueued();
        if (!behind) {
            behind = true;
            Log.LOGGER.warn("The renderer fell behind: the queued frames were dropped, everything is sent again once it reads again");
        }
    }

    /** The writer has written all that was left after an overflow: everything is sent again, once. */
    private synchronized void caughtUp() {
        behind = false;
        overflows++;
        epoch++;
        resync.set(true);
        Log.LOGGER.info("The renderer reads again ({} overflows so far): everything is sent again", overflows);
    }

    /** Empties both queues, keeping the count of the bytes right. */
    private void dropQueued() {
        byte[] dropped;
        while ((dropped = queue.poll()) != null) {
            queuedBytes.addAndGet(-dropped.length);
            if (isSection(dropped)) {
                sectionsQueued.decrementAndGet();
            }
        }
        while ((dropped = urgent.poll()) != null) {
            queuedBytes.addAndGet(-dropped.length);
        }
    }

    private byte[] pollUrgent() {
        byte[] frame = urgent.poll();
        if (frame != null) {
            queuedBytes.addAndGet(-frame.length);
        }
        return frame;
    }

    private byte[] pollQueue() {
        byte[] frame = queue.poll();
        if (frame != null) {
            queuedBytes.addAndGet(-frame.length);
        }
        return frame;
    }

    /** Only the newest interface image is kept. */
    public void sendUi(byte[] frame) {
        if (connected) {
            latestUi.set(frame);
        }
    }

    /** The state of the connection in one line, for the performance recording's diagnostics. */
    public String describe() {
        return "connected " + isConnected() + ", renderer window " + rendererWidth + " x " + rendererHeight + ", queued frames " + queue.size()
            + " (" + (queuedBytes.get() >> 10) + " KB), urgent " + urgent.size() + ", sections queued " + sectionsQueued.get() + ", handled by the renderer " + sectionsHandled
            + ", overflows " + overflows + ", epoch " + epoch;
    }

    public int rendererWidth() {
        return connected ? rendererWidth : 0;
    }

    public int rendererHeight() {
        return connected ? rendererHeight : 0;
    }

    /** Called after a CLEAR frame was queued: whoever sent something the renderer drops with it (the far terrain) sends it again, behind the CLEAR. */
    public void noteClear() {
        clears++;
    }

    public int clears() {
        return clears;
    }

    public int generation() {
        return generation;
    }

    public int overflows() {
        return overflows;
    }

    /** Changes with every new connection and every time the queue was emptied: what was sent once has to be sent again. */
    public int epoch() {
        return epoch;
    }

    /** Reads what the renderer sends: the size of its window and the sections it has taken in are kept here, the rest goes to the receiver. */
    private void readLoop(Socket socket) {
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), 1 << 14));
            byte[] head = new byte[4];
            while (!stopping && !socket.isClosed()) {
                in.readFully(head);
                int length = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt();
                if (length < 1 || length > (1 << 20)) {
                    return;
                }
                byte[] payload = new byte[length];
                in.readFully(payload);
                ByteBuffer buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
                int type = buffer.get() & 0xFF;
                if (type == BridgeProtocol.WINDOW && buffer.remaining() >= 8) {
                    rendererHeight = 0;
                    rendererWidth = buffer.getInt();
                    rendererHeight = buffer.getInt();
                    Log.LOGGER.info("The renderer window is {} x {}", rendererWidth, rendererHeight);
                } else if (type == BridgeProtocol.SECTIONS_HANDLED && buffer.remaining() >= 8) {
                    sectionsHandled = buffer.getLong();
                    handledSaid = true;
                } else {
                    try {
                        receiver.received(type, buffer);
                    } catch (java.nio.BufferUnderflowException | IllegalArgumentException e) {
                        // A cut short frame is ignored.
                    }
                }
            }
        } catch (IOException e) {
            // The writer notices the closed connection as well.
        }
    }

    /** Written before the next pose, ahead of whatever is queued. For small frames only. */
    public void sendUrgent(byte[] frame) {
        if (connected && !behind && !tooLarge(frame)) {
            urgent.add(frame);
            if (queuedBytes.addAndGet(frame.length) > MAX_QUEUED_BYTES) {
                overflow();
            }
        }
    }

    /** The newest entity frame replaces one that has not been written yet. */
    public void sendEntities(byte[] frame) {
        if (connected) {
            latestEntities.set(frame);
        }
    }

    /** The newest particle frame replaces one that has not been written yet. */
    public void sendParticles(byte[] frame) {
        if (connected) {
            latestParticles.set(frame);
        }
    }

    public void sendPose(byte[] frame) {
        if (connected) {
            latestPose.set(frame);
            wake.release();
        }
    }

    /** Writes the newest pose and interface image, if there are any, and sends them on right away. */
    private void writeLatest(OutputStream out) throws IOException {
        byte[] pose = latestPose.getAndSet(null);
        byte[] ui = latestUi.getAndSet(null);
        byte[] entities = latestEntities.getAndSet(null);
        byte[] particles = latestParticles.getAndSet(null);
        byte[] small = urgent.peek();
        if (pose != null || ui != null || entities != null || particles != null || small != null) {
            while ((small = pollUrgent()) != null) {
                out.write(small);
            }
            if (entities != null) {
                out.write(entities);
            }
            if (particles != null) {
                out.write(particles);
            }
            if (pose != null) {
                out.write(pose);
            }
            if (ui != null) {
                out.write(ui);
            }
            out.flush();
        }
    }

    private void run() {
        while (!stopping) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, port), 1000);
                socket.setTcpNoDelay(true);
                OutputStream out = new BufferedOutputStream(socket.getOutputStream(), 1 << 16);
                out.write(BridgeProtocol.hello("minecraft 26.3"));
                out.flush();
                dropQueued();
                // A new connection is sent everything anyway.
                behind = false;
                latestPose.set(null);
                latestUi.set(null);
                latestEntities.set(null);
                latestParticles.set(null);
                rendererWidth = 0;
                rendererHeight = 0;
                sectionsQueued.set(0);
                sectionsHandled = 0;
                handledSaid = false;
                generation++;
                epoch++;
                Thread reader = new Thread(() -> readLoop(socket), "TMCGI-UE-Bridge-Read");
                reader.setDaemon(true);
                reader.start();
                connected = true;
                // The renderer is told the settings first; it answers with what it can do.
                byte[] first = receiver.connected();
                if (first != null) {
                    sendUrgent(first);
                }
                resync.set(true);
                Log.LOGGER.info("Connected to the TMCGI renderer at {}:{}", host, port);
                while (!stopping) {
                    byte[] frame = pollQueue();
                    if (frame == null) {
                        // Nothing queued: look again in a moment, or as soon as a pose comes. The renderer takes the newest pose when it starts a frame: the sooner it is there, the newer the picture.
                        wake.tryAcquire(2, TimeUnit.MILLISECONDS);
                        wake.drainPermits();
                        frame = pollQueue();
                    }
                    while (frame != null) {
                        // An urgent frame queued before this one goes first: a block texture must be there before the model that uses it.
                        byte[] ahead;
                        while ((ahead = pollUrgent()) != null) {
                            out.write(ahead);
                        }
                        out.write(frame);
                        // The camera and the interface must not wait behind thousands of queued sections: look after every frame.
                        writeLatest(out);
                        frame = pollQueue();
                    }
                    writeLatest(out);
                    out.flush();
                    if (behind && queue.isEmpty() && urgent.isEmpty()) {
                        caughtUp();
                    }
                }
            } catch (IOException e) {
                if (connected) {
                    Log.LOGGER.info("The TMCGI renderer connection ended: {}", e.toString());
                }
            } catch (InterruptedException e) {
                return;
            } finally {
                connected = false;
            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }
}
