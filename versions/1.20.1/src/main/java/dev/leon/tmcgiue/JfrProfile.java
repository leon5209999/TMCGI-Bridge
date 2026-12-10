package dev.leon.tmcgiue;

import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Minecraft's side of the performance recording's CPU part (PerfRecording): a Java Flight Recorder recording, the JDK's own sampling profiler (Minecraft's /jfr uses it
 * too), and a report of which mods the time went to. Every 10 ms or so JFR takes the stack of each thread that runs Java code; each frame is given to its owner: the
 * mod whose jar holds the class, or the mod whose mixin put the method there (Fabric names a mixin's methods with the mod's id, handler$zza000$modid$name),
 * Minecraft, or the JDK and the libraries.
 *
 * Direct: the samples in which the frame nearest the top that belongs to Minecraft or a mod is the mod's (the mod's own code ran, or the JDK on its behalf).
 * Inclusive: the samples with the mod anywhere in the stack (the time of what it called is counted too). Sampling sees Java code only: time in native code (the
 * graphics driver) shows on the Java method that called it.
 */
final class JfrProfile {
    /** Fabric's and MixinExtras' names of the methods a mixin adds: kind$hash$modid$name. */
    private static final Pattern MIXIN_METHOD = Pattern.compile("^[a-zA-Z]+\\$[a-z]{3}\\d{3}\\$([^$]+)\\$");
    private static final String MINECRAFT = "minecraft";
    private static final String JAVA = "(JDK and libraries)";
    /** Roughly how often JFR's profile settings sample a thread that runs Java code. */
    private static final int SAMPLE_MS = 10;

    private static Recording recording;

    private JfrProfile() {
    }

    /** Starts the recording; false (with the reason in the log) when this Java has no JFR. */
    static synchronized boolean start() {
        stopQuietly();
        try {
            Recording started = new Recording(Configuration.getConfiguration("profile"));
            started.setName("TMCGI performance recording");
            started.setToDisk(true);
            started.start();
            recording = started;
            return true;
        } catch (Throwable e) {
            TmcgiUeBridgeClient.LOGGER.warn("Java Flight Recorder could not be started for the performance recording", e);
            recording = null;
            return false;
        }
    }

    /** Ends the recording and writes it to the file; false when there was none or it could not be written. */
    static synchronized boolean stop(Path file) {
        Recording running = recording;
        recording = null;
        if (running == null) {
            return false;
        }
        try {
            running.stop();
            running.dump(file);
            return true;
        } catch (Throwable e) {
            TmcgiUeBridgeClient.LOGGER.warn("The Java Flight Recorder recording could not be written", e);
            return false;
        } finally {
            running.close();
        }
    }

    /** Ends a recording that is still running, without a file (the performance recording was stopped). */
    static synchronized void stopQuietly() {
        if (recording != null) {
            try {
                recording.close();
            } catch (Throwable e) {
                // Nothing to keep.
            }
            recording = null;
        }
    }

    // ---- The report ----

    private static final class Counts {
        long samples;
        final Map<String, Long> direct = new HashMap<>();
        final Map<String, Long> inclusive = new HashMap<>();
    }

    /** Reads the recording and writes the report. On a thread of its own (it takes a second or two). */
    static void analyze(Path jfr, Path report, int seconds) {
        StringBuilder text = new StringBuilder();
        text.append("Minecraft CPU profile of the performance recording's CPU part (Java Flight Recorder, about one sample per ").append(SAMPLE_MS)
            .append(" ms of each running thread)\n\n");
        try {
            Owners owners = new Owners();
            Counts all = new Counts();
            Map<String, Counts> byThread = new HashMap<>();
            // Per mod: the methods of its own that were at the top of its direct samples.
            Map<String, Map<String, Long>> methods = new HashMap<>();
            try (RecordingFile file = new RecordingFile(jfr)) {
                while (file.hasMoreEvents()) {
                    RecordedEvent event = file.readEvent();
                    if (!"jdk.ExecutionSample".equals(event.getEventType().getName())) {
                        continue;
                    }
                    RecordedStackTrace stack = event.getStackTrace();
                    if (stack == null) {
                        continue;
                    }
                    String thread = threadName(event.getThread("sampledThread"));
                    String direct = null;
                    String directMethod = null;
                    Set<String> seen = new LinkedHashSet<>();
                    for (RecordedFrame frame : stack.getFrames()) {
                        if (!frame.isJavaFrame() || frame.getMethod() == null || frame.getMethod().getType() == null) {
                            continue;
                        }
                        String type = frame.getMethod().getType().getName();
                        String method = frame.getMethod().getName();
                        String owner = owners.of(type, method);
                        if (direct == null && !JAVA.equals(owner)) {
                            direct = owner;
                            directMethod = shortType(type) + "." + method;
                        }
                        if (!JAVA.equals(owner) && !MINECRAFT.equals(owner)) {
                            seen.add(owner);
                        }
                    }
                    if (direct == null) {
                        direct = JAVA;
                    }
                    Counts counts = byThread.computeIfAbsent(thread, t -> new Counts());
                    for (Counts c : new Counts[] {all, counts}) {
                        c.samples++;
                        c.direct.merge(direct, 1L, Long::sum);
                        for (String mod : seen) {
                            c.inclusive.merge(mod, 1L, Long::sum);
                        }
                    }
                    if (directMethod != null) {
                        methods.computeIfAbsent(direct, m -> new HashMap<>()).merge(directMethod, 1L, Long::sum);
                    }
                }
            }
            if (all.samples == 0) {
                text.append("No samples: Java Flight Recorder took none.\n");
            } else {
                text.append("Direct: the mod's own code was running (or the JDK on its behalf). Inclusive: the mod was anywhere in the stack, so what it called counts too.\n");
                text.append("Time is about samples x ").append(SAMPLE_MS).append(" ms, over the ").append(seconds).append(" s of the CPU part, summed over all threads.\n\n");
                text.append("[All threads]\n");
                text.append(table(all, owners));
                List<Map.Entry<String, Counts>> threads = new ArrayList<>(byThread.entrySet());
                threads.sort(Comparator.comparingLong((Map.Entry<String, Counts> e) -> e.getValue().samples).reversed());
                text.append("\n[Threads] samples (about ms), the three owners with the most direct time\n");
                for (int i = 0; i < Math.min(30, threads.size()); i++) {
                    Counts counts = threads.get(i).getValue();
                    text.append(String.format("  %-44s %7d (%7d ms)  %s%n", threads.get(i).getKey(), counts.samples, counts.samples * SAMPLE_MS,
                        topOwners(counts, owners, 3)));
                }
                // The threads that set the frame rate: Minecraft's render thread, and in single player the server's.
                for (Map.Entry<String, Counts> entry : threads) {
                    if (entry.getKey().equals("Render thread") || entry.getKey().equals("Server thread")) {
                        text.append("\n[").append(entry.getKey()).append("]\n").append(table(entry.getValue(), owners));
                    }
                }
                text.append("\n[Busiest methods of the mods with the most direct time]\n");
                List<Map.Entry<String, Long>> mods = sorted(all.direct);
                int shown = 0;
                for (Map.Entry<String, Long> mod : mods) {
                    if (JAVA.equals(mod.getKey()) || shown >= 8) {
                        continue;
                    }
                    shown++;
                    text.append("  ").append(owners.label(mod.getKey())).append(":\n");
                    List<Map.Entry<String, Long>> top = sorted(methods.getOrDefault(mod.getKey(), Map.of()));
                    for (int i = 0; i < Math.min(8, top.size()); i++) {
                        text.append(String.format("    %6d  %s%n", top.get(i).getValue(), top.get(i).getKey()));
                    }
                }
            }
        } catch (Throwable e) {
            TmcgiUeBridgeClient.LOGGER.warn("The Java Flight Recorder recording could not be read", e);
            text.append("The recording could not be read: ").append(e).append('\n');
        }
        try {
            Files.writeString(report, text.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The CPU profile report could not be written", e);
        }
    }

    private static String table(Counts counts, Owners owners) {
        StringBuilder text = new StringBuilder(String.format("  %-42s %9s %7s %9s %7s%n", "", "direct", "%", "inclusive", "%"));
        Set<String> names = new HashSet<>(counts.direct.keySet());
        names.addAll(counts.inclusive.keySet());
        List<String> order = new ArrayList<>(names);
        order.sort(Comparator.comparingLong((String n) -> Math.max(counts.direct.getOrDefault(n, 0L), counts.inclusive.getOrDefault(n, 0L))).reversed());
        for (int i = 0; i < Math.min(25, order.size()); i++) {
            String name = order.get(i);
            long direct = counts.direct.getOrDefault(name, 0L);
            Long inclusive = counts.inclusive.get(name);
            text.append(String.format("  %-42s %9d %6.1f%% %9s %7s%n", owners.label(name), direct, 100.0 * direct / counts.samples,
                inclusive == null ? "-" : Long.toString(inclusive), inclusive == null ? "-" : String.format("%.1f%%", 100.0 * inclusive / counts.samples)));
        }
        return text.toString();
    }

    private static String topOwners(Counts counts, Owners owners, int count) {
        List<Map.Entry<String, Long>> top = sorted(counts.direct);
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < Math.min(count, top.size()); i++) {
            parts.add(String.format("%s %.0f%%", owners.label(top.get(i).getKey()), 100.0 * top.get(i).getValue() / counts.samples));
        }
        return String.join(", ", parts);
    }

    private static List<Map.Entry<String, Long>> sorted(Map<String, Long> map) {
        List<Map.Entry<String, Long>> list = new ArrayList<>(map.entrySet());
        list.sort(Map.Entry.<String, Long>comparingByValue().reversed());
        return list;
    }

    private static String threadName(RecordedThread thread) {
        if (thread == null) {
            return "?";
        }
        String name = thread.getJavaName() != null ? thread.getJavaName() : thread.getOSName();
        // Numbered pools of the same work count as one ("Worker-Main-3", "TMCGI-Export-2").
        return name == null ? "?" : name.replaceAll("[-#]?\\d+$", "-N");
    }

    private static String shortType(String type) {
        int dot = type.lastIndexOf('.');
        return dot >= 0 ? type.substring(dot + 1) : type;
    }

    /** Who a frame belongs to: the mods' packages, read from their jars once per report. */
    private static final class Owners {
        private final Map<String, String> byPackage = new HashMap<>();
        private final Map<String, String> names = new HashMap<>();
        private final Map<String, String> cache = new HashMap<>();

        Owners() {
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                ModContainer top = mod;
                while (top.getContainingMod().isPresent()) {
                    top = top.getContainingMod().get();
                }
                String id = top.getMetadata().getId();
                names.put(mod.getMetadata().getId(), id);
                names.putIfAbsent(id, id);
                // Fabric Loader's launcher (Knot) is at the bottom of every stack: counted as a mod, it had all the time inclusive. Its classes go with the libraries.
                if (id.equals(MINECRAFT) || id.equals("java") || id.equals("fabricloader")) {
                    continue;
                }
                for (Path root : mod.getRootPaths()) {
                    try (Stream<Path> files = Files.walk(root)) {
                        files.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                            Path parent = root.relativize(p).getParent();
                            if (parent != null) {
                                byPackage.putIfAbsent(parent.toString().replace('/', '.').replace('\\', '.'), id);
                            }
                        });
                    } catch (IOException | RuntimeException e) {
                        // A root that cannot be read: its classes count as libraries.
                    }
                }
            }
        }

        String of(String type, String method) {
            Matcher mixin = MIXIN_METHOD.matcher(method);
            if (mixin.find()) {
                String id = mixin.group(1);
                return names.getOrDefault(id, id);
            }
            return cache.computeIfAbsent(type, this::ofType);
        }

        private String ofType(String type) {
            int dot = type.lastIndexOf('.');
            String owner = dot > 0 ? byPackage.get(type.substring(0, dot)) : null;
            if (owner != null) {
                return owner;
            }
            if (type.startsWith("net.minecraft.") || type.startsWith("com.mojang.")) {
                return MINECRAFT;
            }
            return JAVA;
        }

        String label(String owner) {
            if (owner.equals(MINECRAFT) || owner.equals(JAVA)) {
                return owner.equals(MINECRAFT) ? "Minecraft itself" : owner;
            }
            return FabricLoader.getInstance().getModContainer(owner).map(m -> m.getMetadata().getName() + " (" + owner + ")").orElse(owner);
        }
    }
}
