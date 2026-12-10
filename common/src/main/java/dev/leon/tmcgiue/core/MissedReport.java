package dev.leon.tmcgiue.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * What Minecraft drew that TMCGI did not get (version free): the first clue for a translator. The platform notes each distinct thing the first time it happens,
 * and every time while a report window is open (so the counts are those of the window, plus one); the direct draws (a mod that draws to the GPU itself, past the submit system) are only counted while a report window is open (/tmcgi missed), since
 * finding the drawing class walks the stack.
 */
public final class MissedReport {
    public static final MissedReport INSTANCE = new MissedReport();

    /** At most this many distinct entries per kind, so that a mod that makes a new name every frame cannot fill the memory. */
    private static final int MAX_ENTRIES = 2000;

    private final Map<String, LongAdder> unhandledCalls = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> emptyEntities = new ConcurrentHashMap<>();
    private final Map<String, String> failures = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> directDraws = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> droppedParticles = new ConcurrentHashMap<>();
    private volatile long windowEnd;
    private volatile long windowStart;

    private MissedReport() {
    }

    /** A drawing call that the capture does not handle: method (with its argument count), and the type of the entity or block entity that made it. */
    public void unhandledCall(String method, String drawnBy) {
        count(unhandledCalls, method + " | " + drawnBy);
    }

    /** An entity or block entity type whose drawing made no record at all in a frame (it is drawn some other way, or not at all). */
    public void emptyDrawing(String type) {
        count(emptyEntities, type);
    }

    /**
     * Particles that were left out: their texture, why (texture_missing, texture_not_ready, over_limit, drew_nothing), their particle type ids ("?" when not known)
     * and the call that drew them (submitQuadParticleGroup, or the class of a particle group that is not quads).
     */
    public void particlesDropped(String texture, String reason, String particleTypes, String call) {
        count(droppedParticles, texture + " | " + reason + " | " + particleTypes + " | " + call);
    }

    /** Something that failed to be captured (the first failure of each kind is kept). */
    public void failure(String what, String detail) {
        if (failures.size() < MAX_ENTRIES) {
            failures.putIfAbsent(what, detail);
        }
    }

    /** True while a window is open: the platform should report direct draws. */
    public boolean collectingDraws() {
        return System.nanoTime() - windowEnd < 0;
    }

    /** A draw that reached the GPU during the world pass: its pipeline, and the first class outside Minecraft and TMCGI that called it (null: Minecraft's own). */
    public void directDraw(String pipeline, String callerClass, String callerMod) {
        if (callerClass == null) {
            count(directDraws, pipeline + " | minecraft");
        } else {
            count(directDraws, pipeline + " | " + (callerMod == null ? "?" : callerMod) + " | " + callerClass);
        }
    }

    /** Opens a window of this many seconds for the direct draws (the counts of a window before are dropped). */
    public void openWindow(int seconds) {
        directDraws.clear();
        windowStart = System.nanoTime();
        windowEnd = windowStart + seconds * 1_000_000_000L;
    }

    /** True once a window was opened and has ended. */
    public boolean windowEnded() {
        return windowStart != 0 && !collectingDraws();
    }

    public void closeWindow() {
        windowStart = 0;
    }

    /** The report as a JSON tree: each list is sorted by count, most first. */
    public Map<String, Object> toTree() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("about", "What Minecraft drew that TMCGI did not capture. direct_draws: GPU draws in the world pass during the window; an entry with a mod and a class "
            + "is a mod that draws past the submit system (TMCGI never sees it: a translator has to take it over). Entries marked minecraft are Minecraft's own and expected. "
            + "A mod that draws with OpenGL or Vulkan itself (not through Minecraft's render passes) is not seen here. unhandled_calls: submit calls TMCGI does not "
            + "record. drew_nothing: types whose drawing made no record in a frame. particles_dropped: particles left out (texture_missing: no such texture; "
            + "texture_not_ready: its texture could not be read for 2 s; over_limit: more quads than one frame carries; drew_nothing: a group that is not quads made no "
            + "record), by texture, particle types (? unless recorded while a window was open) and call. failures: first error of each kind.");
        double seconds = windowStart == 0 ? 0 : (Math.min(System.nanoTime(), windowEnd) - windowStart) / 1.0e9;
        tree.put("window_seconds", Math.round(seconds * 10.0) / 10.0);
        List<Object> draws = new ArrayList<>();
        for (Map.Entry<String, Long> entry : sorted(directDraws)) {
            String[] parts = entry.getKey().split(" \\| ");
            Map<String, Object> draw = new LinkedHashMap<>();
            draw.put("pipeline", parts[0]);
            draw.put("mod", parts.length > 2 ? parts[1] : "minecraft");
            if (parts.length > 2) {
                draw.put("class", parts[2]);
            }
            draw.put("suspect", parts.length > 2 || !parts[0].startsWith("minecraft:"));
            draw.put("per_second", seconds > 0 ? Math.round(entry.getValue() / seconds * 10.0) / 10.0 : entry.getValue());
            draws.add(draw);
        }
        // Suspects first (each list was by count already; the sort is stable).
        draws.sort((a, b) -> Boolean.compare((Boolean) ((Map<?, ?>) b).get("suspect"), (Boolean) ((Map<?, ?>) a).get("suspect")));
        tree.put("direct_draws", draws);
        List<Object> calls = new ArrayList<>();
        for (Map.Entry<String, Long> entry : sorted(unhandledCalls)) {
            String[] parts = entry.getKey().split(" \\| ");
            Map<String, Object> call = new LinkedHashMap<>();
            call.put("call", parts[0]);
            call.put("drawn_by", parts.length > 1 ? parts[1] : "?");
            call.put("count", entry.getValue());
            calls.add(call);
        }
        tree.put("unhandled_calls", calls);
        List<Object> empty = new ArrayList<>();
        for (Map.Entry<String, Long> entry : sorted(emptyEntities)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", entry.getKey());
            item.put("frames", entry.getValue());
            empty.add(item);
        }
        tree.put("drew_nothing", empty);
        List<Object> particles = new ArrayList<>();
        for (Map.Entry<String, Long> entry : sorted(droppedParticles)) {
            String[] parts = entry.getKey().split(" \\| ");
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("texture", parts[0]);
            item.put("reason", parts.length > 1 ? parts[1] : "?");
            item.put("particle_types", parts.length > 2 ? parts[2] : "?");
            item.put("call", parts.length > 3 ? parts[3] : "?");
            item.put("count", entry.getValue());
            particles.add(item);
        }
        tree.put("particles_dropped", particles);
        Map<String, Object> failed = new LinkedHashMap<>(new java.util.TreeMap<>(failures));
        tree.put("failures", failed);
        return tree;
    }

    private static List<Map.Entry<String, Long>> sorted(Map<String, LongAdder> map) {
        List<Map.Entry<String, Long>> list = new ArrayList<>();
        for (Map.Entry<String, LongAdder> entry : map.entrySet()) {
            list.add(Map.entry(entry.getKey(), entry.getValue().sum()));
        }
        list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        return list;
    }

    private static void count(Map<String, LongAdder> map, String key) {
        LongAdder adder = map.get(key);
        if (adder == null) {
            if (map.size() >= MAX_ENTRIES) {
                return;
            }
            adder = map.computeIfAbsent(key, k -> new LongAdder());
        }
        adder.increment();
    }
}
