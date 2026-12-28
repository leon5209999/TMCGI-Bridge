package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The performance recording that the player starts in the Unreal Engine page of the settings: a five second countdown in the chat, then twenty seconds of the CPU part
 * (the renderer records an Unreal Insights trace) and twenty seconds of the GPU part (the renderer records the GPU's passes and the parts of the render thread with the
 * CSV profiler), while the player walks about and looks around. Meanwhile this side samples the game: the JVM's memory and garbage collection, Minecraft's frame rate
 * and frame times, the threads' CPU time, and during the CPU part which mods Minecraft's CPU time goes to (JfrProfile). At the end both sides write their diagnostics, and everything goes into a zip in .minecraft/tmcgi/perf, whose path the chat
 * shows.
 *
 * The renderer's part: each step is a PERF frame, answered by a PERF_STATE frame (STEP_* below, the same numbers). Runs on the client thread
 * (tick), the answers come from the connection's reader thread (onState) and wait in a queue; the zip is made on a thread of its own.
 */
final class PerfRecording {
    static final int STEP_ABORT = 0;
    static final int STEP_CPU = 1;
    static final int STEP_GPU = 2;
    static final int STEP_FINISH = 3;
    /** Bits of the renderer's answer. */
    private static final int FLAG_TRACE = 1;
    private static final int FLAG_CSV = 2;
    private static final int FLAG_GPU_STATS = 4;
    private static final int FLAG_FAILED = 0x80;

    private static final long COUNTDOWN_SECONDS = 5;
    private static final long CPU_SECONDS = 20;
    private static final long GPU_SECONDS = 20;
    /** How long the renderer may take to write its files after the last step. */
    private static final long FINISH_WAIT_SECONDS = 90;

    private enum Phase { IDLE, COUNTDOWN, CPU, GPU, WAITING, PACKING }

    private record State(int step, int flags, String text) {}

    private static final ConcurrentLinkedQueue<State> STATES = new ConcurrentLinkedQueue<>();
    private static Phase phase = Phase.IDLE;
    private static long phaseStart;
    private static long lastCountdown;
    private static Path folder;
    private static String stamp;
    private static int rendererFlags;
    private static String rendererFiles = "";
    private static Object connectionAtStart;

    // The samples of this side, per client tick.
    private static final List<float[]> CPU_TICKS = new ArrayList<>();
    private static final List<float[]> GPU_TICKS = new ArrayList<>();
    private static int inactiveTicks;
    private static int screenTicks;
    private static final StringBuilder NOTES = new StringBuilder();
    private static Map<Long, Long> threadCpuAtStart = new HashMap<>();
    private static Map<String, long[]> gcAtStart = new HashMap<>();
    private static long processCpuAtStart;
    private static String gameAtStart = "";
    /** Minecraft's CPU profile (JfrProfile): whether it started, and the thread that writes its file at the end of the CPU part. */
    private static boolean jfrStarted;
    private static Thread jfrWriter;

    private PerfRecording() {
    }

    static boolean isRunning() {
        return phase != Phase.IDLE;
    }

    /** The button: back to the game, and the countdown begins. */
    static void start(Minecraft minecraft) {
        minecraft.setScreen(null);
        if (phase != Phase.IDLE) {
            say(minecraft, "perf.busy", ChatFormatting.YELLOW);
            return;
        }
        BridgeConnection connection = TmcgiUeBridgeClient.connection();
        if (minecraft.level == null || connection == null || !connection.isConnected()) {
            say(minecraft, "perf.noRenderer", ChatFormatting.RED);
            return;
        }
        stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        folder = minecraft.gameDirectory.toPath().resolve("tmcgi").resolve("perf").resolve(stamp).toAbsolutePath();
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The folder of the performance recording could not be made", e);
            say(minecraft, TmcgiSettingsScreen.t("perf.failed", e.getMessage()), ChatFormatting.RED);
            return;
        }
        STATES.clear();
        CPU_TICKS.clear();
        GPU_TICKS.clear();
        NOTES.setLength(0);
        inactiveTicks = 0;
        screenTicks = 0;
        rendererFlags = 0;
        rendererFiles = "";
        connectionAtStart = minecraft.getConnection();
        phase = Phase.COUNTDOWN;
        phaseStart = System.nanoTime();
        lastCountdown = -1;
        say(minecraft, TmcgiSettingsScreen.t("perf.start", CPU_SECONDS + GPU_SECONDS), ChatFormatting.GOLD);
    }

    /** A PERF_STATE frame, on the connection's reader thread. */
    static void onState(int step, int flags, String text) {
        STATES.add(new State(step, flags, text));
    }

    static void tick(Minecraft minecraft) {
        if (phase == Phase.IDLE || phase == Phase.PACKING) {
            return;
        }
        BridgeConnection connection = TmcgiUeBridgeClient.connection();
        if (minecraft.level == null || minecraft.getConnection() != connectionAtStart || connection == null || !connection.isConnected()) {
            abort(minecraft, minecraft.level == null || minecraft.getConnection() != connectionAtStart ? "perf.reason.leftWorld" : "perf.reason.noRenderer");
            return;
        }
        long seconds = (System.nanoTime() - phaseStart) / 1_000_000_000L;
        State state;
        while ((state = STATES.poll()) != null) {
            onStateOnClient(minecraft, state);
            if (phase == Phase.IDLE || phase == Phase.PACKING) {
                return;
            }
        }
        switch (phase) {
            case COUNTDOWN -> {
                long left = COUNTDOWN_SECONDS - seconds;
                if (left > 0 && left != lastCountdown) {
                    lastCountdown = left;
                    say(minecraft, TmcgiSettingsScreen.t("perf.countdown", left), ChatFormatting.GOLD);
                }
                if (left <= 0) {
                    beginSampling();
                    connection.sendUrgent(BridgeProtocol.perf(STEP_CPU, folder.toString()));
                    phase = Phase.CPU;
                    phaseStart = System.nanoTime();
                    say(minecraft, TmcgiSettingsScreen.t("perf.cpu", CPU_SECONDS), ChatFormatting.GOLD);
                }
            }
            case CPU -> {
                sample(minecraft, CPU_TICKS);
                if (seconds >= CPU_SECONDS) {
                    connection.sendUrgent(BridgeProtocol.perf(STEP_GPU, folder.toString()));
                    if (jfrStarted) {
                        // Written on a thread of its own, so that the GPU part does not begin with a hitch.
                        Path jfr = folder.resolve("mc_cpu.jfr");
                        jfrWriter = new Thread(() -> JfrProfile.stop(jfr), "TMCGI-Perf-JFR");
                        jfrWriter.setDaemon(true);
                        jfrWriter.start();
                    }
                    phase = Phase.GPU;
                    phaseStart = System.nanoTime();
                    say(minecraft, TmcgiSettingsScreen.t("perf.gpu", GPU_SECONDS), ChatFormatting.GOLD);
                }
            }
            case GPU -> {
                sample(minecraft, GPU_TICKS);
                if (seconds >= GPU_SECONDS) {
                    connection.sendUrgent(BridgeProtocol.perf(STEP_FINISH, folder.toString()));
                    phase = Phase.WAITING;
                    phaseStart = System.nanoTime();
                    say(minecraft, "perf.writing", ChatFormatting.GOLD);
                    writeGameDiagnostics(minecraft, connection);
                }
            }
            case WAITING -> {
                if (seconds >= FINISH_WAIT_SECONDS) {
                    NOTES.append("The renderer did not say that its files were written within ").append(FINISH_WAIT_SECONDS).append(" s.\n");
                    pack(minecraft);
                }
            }
            default -> {
            }
        }
    }

    private static void onStateOnClient(Minecraft minecraft, State state) {
        if ((state.flags() & FLAG_FAILED) != 0) {
            NOTES.append("The renderer could not do step ").append(state.step()).append(".\n");
        }
        switch (state.step()) {
            case STEP_CPU -> {
                rendererFlags |= state.flags() & ~FLAG_FAILED;
                if ((state.flags() & FLAG_FAILED) != 0) {
                    abort(minecraft, "perf.reason.rendererFolder");
                } else if ((state.flags() & FLAG_TRACE) == 0) {
                    say(minecraft, "perf.noTrace", ChatFormatting.YELLOW);
                }
            }
            case STEP_GPU -> {
                rendererFlags |= state.flags() & ~FLAG_FAILED;
                if ((state.flags() & (FLAG_CSV | FLAG_GPU_STATS)) != (FLAG_CSV | FLAG_GPU_STATS)) {
                    say(minecraft, "perf.noGpuStats", ChatFormatting.YELLOW);
                }
            }
            case STEP_FINISH -> {
                rendererFlags = (rendererFlags & ~FLAG_CSV) | (state.flags() & ~FLAG_FAILED);
                rendererFiles = state.text();
                if (phase == Phase.WAITING) {
                    pack(minecraft);
                }
            }
            default -> {
            }
        }
    }

    private static void abort(Minecraft minecraft, String reason) {
        BridgeConnection connection = TmcgiUeBridgeClient.connection();
        if (connection != null && connection.isConnected()) {
            connection.sendUrgent(BridgeProtocol.perf(STEP_ABORT, ""));
        }
        phase = Phase.IDLE;
        JfrProfile.stopQuietly();
        TmcgiUeBridgeClient.LOGGER.warn("The performance recording stopped: {}", reason);
        say(minecraft, TmcgiSettingsScreen.t("perf.aborted", TmcgiSettingsScreen.t(reason)), ChatFormatting.RED);
    }

    // ---- What this side records ----

    private static void beginSampling() {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        threadCpuAtStart = new HashMap<>();
        if (threads.isThreadCpuTimeSupported()) {
            for (long id : threads.getAllThreadIds()) {
                long cpu = threads.getThreadCpuTime(id);
                if (cpu >= 0) {
                    threadCpuAtStart.put(id, cpu);
                }
            }
        }
        gcAtStart = new HashMap<>();
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            gcAtStart.put(gc.getName(), new long[] {gc.getCollectionCount(), gc.getCollectionTime()});
        }
        processCpuAtStart = processCpuTime();
        gameAtStart = describeGameNow(Minecraft.getInstance());
        jfrWriter = null;
        jfrStarted = JfrProfile.start();
        if (!jfrStarted) {
            NOTES.append("Java Flight Recorder could not be started (see the log): there is no CPU profile of Minecraft by mod.\n");
        }
    }

    /** Per tick: heap used (MB), Minecraft's frame rate, the last frame's time (ms), the renderer's frame rate, the process's CPU load (0..1, -1 unknown). */
    private static void sample(Minecraft minecraft, List<float[]> into) {
        Runtime runtime = Runtime.getRuntime();
        float usedMb = (runtime.totalMemory() - runtime.freeMemory()) / 1048576.0f;
        into.add(new float[] {usedMb, minecraft.getFps(), minecraft.getFrameTimeNs() / 1_000_000.0f, FrameRateHud.rates()[0], (float) processCpuLoad()});
        if (!minecraft.isWindowActive()) {
            inactiveTicks++;
        }
        if (minecraft.screen != null) {
            screenTicks++;
        }
    }

    private static double processCpuLoad() {
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            return os.getProcessCpuLoad();
        }
        return -1.0;
    }

    private static long processCpuTime() {
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            return os.getProcessCpuTime();
        }
        return -1L;
    }

    private static String describeGameNow(Minecraft minecraft) {
        StringBuilder text = new StringBuilder();
        if (minecraft.level != null) {
            text.append("entities ").append(minecraft.level.getEntityCount())
                .append(", loaded chunks ").append(minecraft.level.getChunkSource().getLoadedChunksCount())
                .append(" (").append(minecraft.level.getChunkSource().gatherStats()).append(")");
        }
        BridgeConnection connection = TmcgiUeBridgeClient.connection();
        if (connection != null) {
            text.append("; bridge: ").append(connection.describe());
        }
        return text.toString();
    }

    private static void writeGameDiagnostics(Minecraft minecraft, BridgeConnection connection) {
        StringBuilder text = new StringBuilder();
        text.append("TMCGI bridge performance recording, ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append("\n\n");

        text.append("[Recording]\n");
        text.append("Countdown ").append(COUNTDOWN_SECONDS).append(" s, CPU part ").append(CPU_SECONDS).append(" s (Unreal Insights trace), GPU part ")
            .append(GPU_SECONDS).append(" s (CSV profiler with GPU timings)\n");
        text.append("Renderer recorded: trace ").append((rendererFlags & FLAG_TRACE) != 0).append(", CSV ").append((rendererFlags & FLAG_CSV) != 0)
            .append(", GPU timings ").append((rendererFlags & FLAG_GPU_STATS) != 0).append(" (as said at the start of each part)\n");
        text.append("Minecraft CPU profile by mod (Java Flight Recorder, CPU part): ").append(jfrStarted ? "mc_cpu_profile.txt, mc_cpu.jfr" : "not recorded").append("\n");
        text.append("Ticks with Minecraft's window in the background: ").append(inactiveTicks).append(", with a screen open (menu, chat, inventory): ").append(screenTicks)
            .append(" of ").append(CPU_TICKS.size() + GPU_TICKS.size()).append("\n\n");

        text.append("[Game]\n");
        text.append("Minecraft ").append(SharedConstants.getCurrentVersion().getName()).append(" (launched as ").append(minecraft.getLaunchedVersion()).append(")\n");
        text.append("Java ").append(System.getProperty("java.version")).append(" (").append(System.getProperty("java.vendor")).append("), VM ")
            .append(System.getProperty("java.vm.name")).append("\n");
        text.append("OS ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.version")).append(' ').append(System.getProperty("os.arch"))
            .append(", ").append(Runtime.getRuntime().availableProcessors()).append(" processors\n");
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            text.append(String.format("System memory: %.1f GB, free %.1f GB now%n", os.getTotalMemorySize() / 1073741824.0, os.getFreeMemorySize() / 1073741824.0));
        }
        text.append("JVM arguments: ").append(String.join(" ", ManagementFactory.getRuntimeMXBean().getInputArguments())).append("\n");
        text.append("Window ").append(minecraft.getWindow().getWidth()).append(" x ").append(minecraft.getWindow().getHeight())
            .append(", render distance ").append(minecraft.options.renderDistance().get()).append(", simulation distance ")
            .append(minecraft.options.simulationDistance().get()).append(", GPU utilization (Minecraft's own) ")
            .append(String.format("%.0f %%", minecraft.getGpuUtilization())).append("\n");
        text.append("Resource packs: ").append(minecraft.options.resourcePacks).append("\n");
        text.append("At the start: ").append(gameAtStart).append("\n");
        text.append("At the end: ").append(describeGameNow(minecraft)).append("\n\n");

        text.append("[JVM memory]\n");
        Runtime runtime = Runtime.getRuntime();
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        MemoryUsage nonHeap = ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage();
        text.append(String.format("Heap: max %.0f MB, committed %.0f MB, used %.0f MB now%n", runtime.maxMemory() / 1048576.0, heap.getCommitted() / 1048576.0,
            heap.getUsed() / 1048576.0));
        text.append(String.format("Non-heap: committed %.0f MB, used %.0f MB%n", nonHeap.getCommitted() / 1048576.0, nonHeap.getUsed() / 1048576.0));
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            long[] before = gcAtStart.getOrDefault(gc.getName(), new long[] {0, 0});
            text.append("GC ").append(gc.getName()).append(": ").append(gc.getCollectionCount() - before[0]).append(" collections, ")
                .append(gc.getCollectionTime() - before[1]).append(" ms during the recording\n");
        }
        text.append('\n');

        text.append("[Frames]\n");
        text.append("Columns: heap used (MB), Minecraft fps, Minecraft frame time (ms), renderer fps, process CPU load (%, all cores = 100)\n");
        text.append(describeTicks("CPU part", CPU_TICKS));
        text.append(describeTicks("GPU part", GPU_TICKS));
        long processCpu = processCpuTime();
        if (processCpu >= 0 && processCpuAtStart >= 0) {
            text.append(String.format("Minecraft's process used %.1f s of CPU time during the %d s (%.1f cores on average)%n%n", (processCpu - processCpuAtStart) / 1e9,
                CPU_SECONDS + GPU_SECONDS, (processCpu - processCpuAtStart) / 1e9 / (CPU_SECONDS + GPU_SECONDS)));
        }

        text.append("[Threads]\nThe threads of Minecraft that used the most CPU time during the recording:\n");
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        if (threads.isThreadCpuTimeSupported()) {
            List<long[]> used = new ArrayList<>();
            for (long id : threads.getAllThreadIds()) {
                long cpu = threads.getThreadCpuTime(id);
                if (cpu >= 0) {
                    used.add(new long[] {id, cpu - threadCpuAtStart.getOrDefault(id, 0L)});
                }
            }
            used.sort(Comparator.comparingLong((long[] u) -> u[1]).reversed());
            for (int i = 0; i < Math.min(25, used.size()); i++) {
                ThreadInfo info = threads.getThreadInfo(used.get(i)[0]);
                String name = info != null ? info.getThreadName() : "#" + used.get(i)[0];
                text.append(String.format("  %-40s %8.2f s (%.0f %% of one core)%n", name, used.get(i)[1] / 1e9, used.get(i)[1] / 1e9 / (CPU_SECONDS + GPU_SECONDS) * 100.0));
            }
        } else {
            text.append("  (the JVM does not measure the CPU time of threads)\n");
        }
        text.append('\n');

        text.append("[Bridge]\n");
        text.append("Mod ").append(FabricLoader.getInstance().getModContainer("tmcgi_ue_bridge").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?"))
            .append("\n");
        text.append("Connection: ").append(connection.describe()).append("\n");
        float[] rates = FrameRateHud.rates();
        text.append(String.format("Renderer frame rate (last said): %.1f, with frame generation %.1f%n", rates[0], rates[1]));
        text.append("Settings:\n");
        TmcgiSettings.describe().forEach((key, value) -> text.append("  ").append(key).append(" = ").append(value).append('\n'));
        text.append('\n');

        text.append("[Mods]\n");
        FabricLoader.getInstance().getAllMods().stream()
            .map(ModContainer::getMetadata)
            .sorted(Comparator.comparing(m -> m.getId()))
            .forEach(m -> text.append("  ").append(m.getId()).append(' ').append(m.getVersion().getFriendlyString()).append('\n'));
        text.append('\n');

        if (!NOTES.isEmpty()) {
            text.append("[Notes]\n").append(NOTES).append('\n');
        }
        try {
            Files.writeString(folder.resolve("mc_diagnostics.txt"), text.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The diagnostics of the performance recording could not be written", e);
        }
    }

    private static String describeTicks(String name, List<float[]> ticks) {
        StringBuilder text = new StringBuilder(name).append(": ").append(ticks.size()).append(" ticks\n");
        if (ticks.isEmpty()) {
            return text.toString();
        }
        String[] labels = {"Heap MB", "MC fps", "MC frame ms", "Renderer fps", "Process CPU %"};
        text.append("                     min     mean      p50      p95      max\n");
        for (int column = 0; column < labels.length; column++) {
            List<Float> values = new ArrayList<>();
            for (float[] tick : ticks) {
                float value = column == 4 ? tick[column] * 100.0f : tick[column];
                if (column != 4 || tick[column] >= 0) {
                    values.add(value);
                }
            }
            if (values.isEmpty()) {
                continue;
            }
            values.sort(Float::compare);
            double sum = 0;
            for (float value : values) {
                sum += value;
            }
            text.append(String.format("  %-14s %8.1f %8.1f %8.1f %8.1f %8.1f%n", labels[column], values.get(0), sum / values.size(), values.get(values.size() / 2),
                values.get(Math.min(values.size() - 1, (int) (values.size() * 0.95))), values.get(values.size() - 1)));
        }
        return text.toString();
    }

    // ---- The zip ----

    private static void pack(Minecraft minecraft) {
        phase = Phase.PACKING;
        Path source = folder;
        Path zip = source.resolveSibling("TMCGI-perf-" + stamp + ".zip");
        String[] rendererPaths = rendererFiles.split("\n");
        Path minecraftLog = minecraft.gameDirectory.toPath().resolve("logs").resolve("latest.log");
        Thread writer = jfrWriter;
        Thread thread = new Thread(() -> {
            // Minecraft's CPU profile by mod, from the recording of the CPU part.
            if (writer != null) {
                try {
                    writer.join(60_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            Path jfr = source.resolve("mc_cpu.jfr");
            if (Files.isRegularFile(jfr)) {
                JfrProfile.analyze(jfr, source.resolve("mc_cpu_profile.txt"), (int) CPU_SECONDS);
            }
            String error = null;
            try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream zipOut = new ZipOutputStream(out)) {
                try (Stream<Path> files = Files.list(source)) {
                    for (Path file : files.sorted().toList()) {
                        addToZip(zipOut, file, file.getFileName().toString());
                    }
                }
                // The renderer's log (the second line of its answer) and Minecraft's: both are still being written to, and are copied as they are now.
                if (rendererPaths.length >= 2 && !rendererPaths[1].isBlank()) {
                    addToZip(zipOut, Path.of(rendererPaths[1].trim()), "ue.log");
                }
                addToZip(zipOut, minecraftLog, "minecraft_latest.log");
            } catch (IOException e) {
                TmcgiUeBridgeClient.LOGGER.warn("The zip of the performance recording could not be written", e);
                error = e.getMessage();
            }
            if (error == null) {
                // The zip has everything: the folder it was made from goes (the trace is large).
                try (Stream<Path> files = Files.list(source)) {
                    for (Path file : files.toList()) {
                        Files.deleteIfExists(file);
                    }
                    Files.deleteIfExists(source);
                } catch (IOException e) {
                    TmcgiUeBridgeClient.LOGGER.warn("The folder of the performance recording could not be emptied", e);
                }
            }
            String failure = error;
            minecraft.execute(() -> {
                phase = Phase.IDLE;
                if (failure != null) {
                    say(minecraft, TmcgiSettingsScreen.t("perf.failed", failure), ChatFormatting.RED);
                    return;
                }
                MutableComponent path = Component.literal(zip.toString()).withStyle(style -> style.withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, zip.getParent().toString())));
                say(minecraft, TmcgiSettingsScreen.t("perf.done", path), ChatFormatting.GREEN);
                TmcgiUeBridgeClient.LOGGER.info("The performance recording is in {}", zip);
            });
        }, "TMCGI-Perf-Zip");
        thread.setDaemon(true);
        thread.start();
    }

    private static void addToZip(ZipOutputStream zipOut, Path file, String name) throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        zipOut.putNextEntry(new ZipEntry(name));
        // Read through a stream that allows others to write: the logs are open in their programs.
        try (var in = Files.newInputStream(file)) {
            in.transferTo(zipOut);
        }
        zipOut.closeEntry();
    }

    // ---- The chat ----

    private static void say(Minecraft minecraft, String key, ChatFormatting colour) {
        say(minecraft, TmcgiSettingsScreen.t(key), colour);
    }

    private static void say(Minecraft minecraft, MutableComponent message, ChatFormatting colour) {
        if (minecraft.gui != null) {
            minecraft.gui.getChat().addMessage(Component.literal("[TMCGI] ").append(message).withStyle(colour));
        }
    }
}
