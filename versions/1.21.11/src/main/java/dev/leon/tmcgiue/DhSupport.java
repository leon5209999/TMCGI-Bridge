package dev.leon.tmcgiue;

import java.lang.reflect.Method;

/**
 * Distant Horizons (an optional mod, reached by reflection only) keeps tasks for the render thread, which it runs in its own drawing of the LODs. The bridge skips Minecraft's
 * drawing of the world, so that never happens, and what waits for those tasks (its distant world generation among them) stands still. Running them here, where the drawing is
 * skipped, lets it go on. Nothing happens when Distant Horizons is not there, or when its internals are not what this expects (it is tried once and then left alone).
 */
public final class DhSupport {
    private static final String HANDLER = "com.seibel.distanthorizons.core.render.RenderThreadTaskHandler";
    private static boolean resolved;
    private static Object handler;
    private static Method run;
    private static boolean logged;
    private static long windowStart = System.currentTimeMillis();
    private static long worst;
    private static int calls;

    private DhSupport() {
    }

    /** Runs the render thread tasks of Distant Horizons, on the render thread. */
    public static void runRenderThreadTasks() {
        if (!resolved) {
            resolved = true;
            try {
                Class<?> type = Class.forName(HANDLER);
                handler = type.getField("INSTANCE").get(null);
                run = type.getMethod("runRenderThreadTasks");
            } catch (ClassNotFoundException e) {
                // Distant Horizons is not installed.
            } catch (ReflectiveOperationException | RuntimeException e) {
                TmcgiUeBridgeClient.LOGGER.warn("Distant Horizons is there, but its render thread tasks cannot be reached", e);
            }
        }
        if (run == null) {
            return;
        }
        try {
            long started = System.nanoTime();
            run.invoke(handler);
            long took = System.nanoTime() - started;
            calls++;
            if (took > worst) {
                worst = took;
            }
            long now = System.currentTimeMillis();
            if (now - windowStart > 5000) {
                if (worst > 20_000_000L) {
                    TmcgiUeBridgeClient.LOGGER.info("Distant Horizons render thread tasks: slowest {} ms in {} calls over the last {} ms", worst / 1_000_000, calls, now - windowStart);
                }
                windowStart = now;
                calls = 0;
                worst = 0;
            }
            if (!logged) {
                logged = true;
                TmcgiUeBridgeClient.LOGGER.info("Distant Horizons: its render thread tasks are run while Minecraft's world drawing is skipped");
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The render thread tasks of Distant Horizons failed, they are not run again", e);
            run = null;
        }
    }
}
