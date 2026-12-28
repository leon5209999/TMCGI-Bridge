package dev.leon.tmcgiue;

/**
 * How far behind the picture on screen is: each of Minecraft's frames that shows the renderer's picture compares its own frame number with the one of the pose
 * the picture was drawn with (the renderer writes it into the shared frame, see FrameShare), and the time since that frame started to draw its world.
 * Logged every few seconds. Render thread only.
 */
public final class LatencyProbe {
    private static final long LOG_NANOS = 5_000_000_000L;
    private static final int HISTORY = 256;

    /** When each of the last frames started to draw its world, by frame number. */
    private static final long[] started = new long[HISTORY];
    private static final int[] startedFrame = new int[HISTORY];

    private static long windowStart;
    private static int frames;
    private static int measured;
    private static long lagSum;
    private static int lagMin = Integer.MAX_VALUE;
    private static int lagMax;
    private static int timed;
    private static long nanosSum;
    private static long nanosMax;
    private static long picturesAtStart = -1;
    private static long staleFrames;
    private static int rendererTimed;
    private static double rendererSum;
    private static double rendererMax;

    /**
     * Steadiness while the camera moves: for each new picture shown, the step from the one before, against the time between the two frames' camera samples and against
     * the time between their showing. Even motion has the same speed step after step on both clocks; a step that goes against the one before is the camera going back.
     */
    private static final long[] begun = new long[HISTORY];
    private static final int[] begunFrame = new int[HISTORY];
    private static final double[] posed = new double[HISTORY * 3];
    private static final int[] posedFrame = new int[HISTORY];
    private static int lastPicture = -1;
    private static long lastShownAt;
    private static double lastStepX, lastStepY, lastStepZ;
    private static int steps;
    private static int reversals;
    private static double sampleSpeedSum, sampleSpeedSquares, displaySpeedSum, displaySpeedSquares;

    /** Frame sync: the waits for the picture of a pose (FrameShare.waitFor), and the copies of new pictures out of the shared file (FrameShare.poll). */
    private static int waits;
    private static long waitNanosSum;
    private static long waitNanosMax;
    private static int waitTimeouts;
    private static String lastTimeout = "none";
    private static int copies;
    private static int copiesOverwritten;
    private static long fenceNanosSum;
    private static long fenceNanosMax;
    private static long copyNanosSum;
    private static long copyNanosMax;

    /**
     * Where a frame's time goes: each mark ends the phase of that name, which started at the mark before it. In a frame's order, from runTick (PHASE_LIMIT is the
     * frame limit of a Minecraft without frame sync, at the very start).
     */
    public static final int PHASE_TICK = 0;
    public static final int PHASE_ACQUIRE = 1;
    public static final int PHASE_BEFORE_WORLD = 2;
    public static final int PHASE_WORLD = 3;
    public static final int PHASE_POSE = 4;
    public static final int PHASE_PICTURE = 5;
    public static final int PHASE_INTERFACE = 6;
    public static final int PHASE_PRESENT = 7;
    public static final int PHASE_LIMIT = 8;
    private static final String[] PHASE_NAMES = {"tick", "acquire window image", "before the world", "world", "entities and pose", "wait and picture", "interface",
        "present and frame end", "frame limit"};
    private static final long[] phaseNanos = new long[PHASE_NAMES.length];
    private static final long[] phaseMax = new long[PHASE_NAMES.length];
    private static final int[] phaseCount = new int[PHASE_NAMES.length];
    private static long lastMark;

    /** The phase ends now. */
    public static void mark(int phase) {
        long now = System.nanoTime();
        if (lastMark != 0) {
            long nanos = now - lastMark;
            phaseNanos[phase] += nanos;
            phaseMax[phase] = Math.max(phaseMax[phase], nanos);
            phaseCount[phase]++;
        }
        lastMark = now;
    }

    private LatencyProbe() {
    }

    /**
     * A frame waited nanos for the picture of pose wanted; it had the one of pose have when it stopped (timedOut: at WAIT_NANOS), and the shared file one of pose
     * inFile.
     */
    static void waited(long nanos, boolean timedOut, int wanted, int have, int inFile) {
        waits++;
        waitNanosSum += nanos;
        waitNanosMax = Math.max(waitNanosMax, nanos);
        if (timedOut) {
            waitTimeouts++;
            lastTimeout = "wanted " + wanted + ", had " + have + ", file had " + inFile;
        }
    }

    /** A new picture was copied out of the shared file: fenceNanos waiting for the card to be done with the slot, copyNanos copying; overwritten: thrown away. */
    static void copied(long fenceNanos, long copyNanos, boolean overwritten) {
        copies++;
        if (overwritten) {
            copiesOverwritten++;
        }
        fenceNanosSum += fenceNanos;
        fenceNanosMax = Math.max(fenceNanosMax, fenceNanos);
        copyNanosSum += copyNanos;
        copyNanosMax = Math.max(copyNanosMax, copyNanos);
    }

    private static String millis(long sum, int count) {
        return String.format("%.1f", count > 0 ? sum / (double) count / 1.0e6 : 0.0);
    }

    /** Minecraft starts the frame that will send pose number frame, and works out its time (and so the camera) now. */
    static void frameBegins(int frame) {
        begun[frame & (HISTORY - 1)] = System.nanoTime();
        begunFrame[frame & (HISTORY - 1)] = frame;
    }

    /** Pose number frame has its camera at x, y, z. */
    static void posed(int frame, double x, double y, double z) {
        int slot = frame & (HISTORY - 1);
        posed[slot * 3] = x;
        posed[slot * 3 + 1] = y;
        posed[slot * 3 + 2] = z;
        posedFrame[slot] = frame;
    }

    private static void step(int picture, long now) {
        int slot = picture & (HISTORY - 1);
        if (posedFrame[slot] != picture || begunFrame[slot] != picture) {
            lastPicture = -1;
            return;
        }
        int before = lastPicture & (HISTORY - 1);
        if (lastPicture >= 0 && posedFrame[before] == lastPicture && begunFrame[before] == lastPicture && picture - lastPicture > 0) {
            double dx = posed[slot * 3] - posed[before * 3];
            double dy = posed[slot * 3 + 1] - posed[before * 3 + 1];
            double dz = posed[slot * 3 + 2] - posed[before * 3 + 2];
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            long sampleNanos = begun[slot] - begun[before];
            long displayNanos = now - lastShownAt;
            // Moving: at least 2 blocks a second by the camera's clock.
            if (sampleNanos > 0 && displayNanos > 0 && distance / (sampleNanos / 1.0e9) > 2.0) {
                double sampleSpeed = distance / (sampleNanos / 1.0e9);
                double displaySpeed = distance / (displayNanos / 1.0e9);
                steps++;
                sampleSpeedSum += sampleSpeed;
                sampleSpeedSquares += sampleSpeed * sampleSpeed;
                displaySpeedSum += displaySpeed;
                displaySpeedSquares += displaySpeed * displaySpeed;
                if (dx * lastStepX + dy * lastStepY + dz * lastStepZ < 0) {
                    reversals++;
                }
            }
            lastStepX = dx;
            lastStepY = dy;
            lastStepZ = dz;
        }
        lastPicture = picture;
        lastShownAt = now;
    }

    private static String variation(double sum, double squares) {
        double mean = sum / steps;
        double deviation = Math.sqrt(Math.max(0.0, squares / steps - mean * mean));
        return String.format("%.0f%%", mean > 0 ? deviation / mean * 100.0 : 0.0);
    }

    /** The frame that will send pose number frame starts to draw its world. */
    static void frameStarted(int frame) {
        started[frame & (HISTORY - 1)] = System.nanoTime();
        startedFrame[frame & (HISTORY - 1)] = frame;
    }

    /**
     * Frame number frame has just put the renderer's picture on screen: the one drawn with pose pictureFrame (-1 when the renderer does not say), and pictures
     * new pictures have come from the renderer so far; rendererMillis is how long the renderer took for a new picture, from its pose's arrival to writing it
     * (negative when not known).
     */
    static void shown(int frame, int pictureFrame, long pictures, boolean newPicture, float rendererMillis) {
        record(frame, pictureFrame, pictures, newPicture, rendererMillis, System.nanoTime(), false);
    }

    /** The renderer's own window: the frames its GPU is done with (PRESENTED), from the connection's thread, taken in on the render thread (drainPresented). */
    private static final java.util.concurrent.ConcurrentLinkedQueue<long[]> PRESENTED = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static long presentedCount;

    /** Connection thread: the renderer's GPU was done with a frame drawn with pose pictureFrame, rendererMillis after that pose arrived; it was heard of at nanos. */
    static void presented(int pictureFrame, float rendererMillis, long nanos) {
        // A render thread that stopped taking them in (a long pause) must not let them pile up.
        if (PRESENTED.size() < 4096) {
            PRESENTED.add(new long[] {pictureFrame, Float.floatToRawIntBits(rendererMillis), nanos});
        }
    }

    /**
     * Render thread, once per frame: the renderer's window's frames heard of since, counted as shown when they were heard of (the GPU is done with a frame a moment
     * before the system shows it). frame: the number of Minecraft's frame now.
     */
    static void drainPresented(int frame) {
        long[] entry;
        while ((entry = PRESENTED.poll()) != null) {
            presentedCount++;
            record(frame, (int) entry[0], presentedCount, true, Float.intBitsToFloat((int) entry[1]), entry[2], true);
        }
    }

    /** ownWindow: a frame of the renderer's own window (drainPresented), not a picture shown in Minecraft's. */
    private static void record(int frame, int pictureFrame, long pictures, boolean newPicture, float rendererMillis, long now, boolean ownWindow) {
        if (windowStart == 0) {
            windowStart = now;
            picturesAtStart = pictures;
        }
        frames++;
        if (!newPicture) {
            staleFrames++;
        } else if (pictureFrame >= 0) {
            step(pictureFrame, now);
        }
        if (pictureFrame >= 0 && rendererMillis >= 0) {
            rendererTimed++;
            rendererSum += rendererMillis;
            rendererMax = Math.max(rendererMax, rendererMillis);
        }
        if (pictureFrame >= 0) {
            int lag = frame - pictureFrame;
            if (lag >= 0 && lag < HISTORY) {
                measured++;
                lagSum += lag;
                lagMin = Math.min(lagMin, lag);
                lagMax = Math.max(lagMax, lag);
                int slot = pictureFrame & (HISTORY - 1);
                if (startedFrame[slot] == pictureFrame && started[slot] != 0) {
                    long nanos = now - started[slot];
                    timed++;
                    nanosSum += nanos;
                    nanosMax = Math.max(nanosMax, nanos);
                }
            }
        }
        long elapsed = now - windowStart;
        if (elapsed < LOG_NANOS) {
            return;
        }
        double seconds = elapsed / 1.0e9;
        if (measured > 0 && ownWindow) {
            TmcgiUeBridgeClient.LOGGER.info(
                "Latency over {} s (the renderer's own window): its frames show the pose of {} frames before Minecraft's latest (min {}, max {}), the GPU was done with them {} ms after "
                    + "Minecraft's frame started to draw (max {}); of that the renderer {} ms from the pose's arrival to the GPU done (max {}); renderer {} frames/s",
                String.format("%.1f", seconds), String.format("%.2f", lagSum / (double) measured), lagMin, lagMax,
                String.format("%.1f", timed > 0 ? nanosSum / (double) timed / 1.0e6 : 0.0), String.format("%.1f", nanosMax / 1.0e6),
                rendererTimed > 0 ? String.format("%.1f", rendererSum / rendererTimed) : "?", String.format("%.1f", rendererMax),
                String.format("%.1f", frames / seconds));
        } else if (measured > 0) {
            TmcgiUeBridgeClient.LOGGER.info(
                "Latency over {} s: the picture shown is {} frames behind (min {}, max {}), {} ms after its frame started to draw (max {}); "
                    + "of that the renderer {} ms from the pose's arrival to the picture written (max {}); "
                    + "Minecraft {} fps, renderer {} new pictures/s, {} of {} frames showed an old picture again",
                String.format("%.1f", seconds), String.format("%.2f", lagSum / (double) measured), lagMin, lagMax,
                String.format("%.1f", timed > 0 ? nanosSum / (double) timed / 1.0e6 : 0.0), String.format("%.1f", nanosMax / 1.0e6),
                rendererTimed > 0 ? String.format("%.1f", rendererSum / rendererTimed) : "?", String.format("%.1f", rendererMax),
                String.format("%.1f", frames / seconds), String.format("%.1f", (pictures - picturesAtStart) / seconds), staleFrames, frames);
        } else {
            TmcgiUeBridgeClient.LOGGER.info("Latency over {} s: the renderer does not say which pose its pictures have (an older renderer)", String.format("%.1f", seconds));
        }
        if (waits > 0 || copies > 0) {
            TmcgiUeBridgeClient.LOGGER.info(
                "Frame sync over {} s: {} waits for the picture, {} ms each (max {}), {} ms a frame, {} timed out (last: {}); "
                    + "{} pictures copied out, waiting {} ms for the slot (max {}) and copying {} ms (max {}), {} thrown away (overwritten while copied)",
                String.format("%.1f", seconds), waits, millis(waitNanosSum, waits), String.format("%.1f", waitNanosMax / 1.0e6), millis(waitNanosSum, frames),
                waitTimeouts, lastTimeout, copies, millis(fenceNanosSum, copies), String.format("%.1f", fenceNanosMax / 1.0e6), millis(copyNanosSum, copies),
                String.format("%.1f", copyNanosMax / 1.0e6), copiesOverwritten);
        }
        StringBuilder phases = new StringBuilder();
        for (int phase = 0; phase < PHASE_NAMES.length; phase++) {
            if (phaseCount[phase] > 0) {
                phases.append(phases.length() > 0 ? ", " : "").append(PHASE_NAMES[phase]).append(' ')
                    .append(millis(phaseNanos[phase], phaseCount[phase])).append(" (max ").append(String.format("%.1f", phaseMax[phase] / 1.0e6)).append(')');
            }
            phaseNanos[phase] = 0;
            phaseMax[phase] = 0;
            phaseCount[phase] = 0;
        }
        if (phases.length() > 0) {
            TmcgiUeBridgeClient.LOGGER.info("Frame phases over {} s, ms each: {}", String.format("%.1f", seconds), phases);
        }
        waits = 0;
        waitNanosSum = waitNanosMax = 0;
        waitTimeouts = 0;
        lastTimeout = "none";
        copies = copiesOverwritten = 0;
        fenceNanosSum = fenceNanosMax = copyNanosSum = copyNanosMax = 0;
        if (steps > 0) {
            TmcgiUeBridgeClient.LOGGER.info(
                "Movement over {} s, {} steps: {} blocks/s; the speed varies by {} by the camera's clock and by {} by the time the pictures were shown; {} steps went back",
                String.format("%.1f", seconds), steps, String.format("%.1f", sampleSpeedSum / steps), variation(sampleSpeedSum, sampleSpeedSquares),
                variation(displaySpeedSum, displaySpeedSquares), reversals);
        }
        steps = 0;
        reversals = 0;
        sampleSpeedSum = sampleSpeedSquares = displaySpeedSum = displaySpeedSquares = 0;
        windowStart = now;
        picturesAtStart = pictures;
        frames = 0;
        measured = 0;
        lagSum = 0;
        lagMin = Integer.MAX_VALUE;
        lagMax = 0;
        timed = 0;
        nanosSum = 0;
        nanosMax = 0;
        staleFrames = 0;
        rendererTimed = 0;
        rendererSum = 0;
        rendererMax = 0;
    }
}
