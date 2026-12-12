package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.CapturedPart;
import dev.leon.tmcgiue.api.CapturedParticle;
import dev.leon.tmcgiue.api.Channel;
import dev.leon.tmcgiue.api.Light;
import dev.leon.tmcgiue.api.PartHook;
import dev.leon.tmcgiue.api.ParticleHook;
import dev.leon.tmcgiue.api.TmcgiApi;
import dev.leon.tmcgiue.api.Translator;
import dev.leon.tmcgiue.api.View;
import dev.leon.tmcgiue.api.Visibility;
import dev.leon.tmcgiue.api.Weather;
import dev.leon.tmcgiue.api.WeatherProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

/**
 * The registered translators and what they claim (version free). The platform asks it, per thing it is about to capture, whether a translator has taken that
 * thing over (claimant); when one has, the platform skips it.
 *
 * <p>Log lines start with "[TMCGI API]" and are key=value, for grep (and for an AI that writes a translator and reads the log).
 */
public final class TranslatorRegistry {
    public static final TranslatorRegistry INSTANCE = new TranslatorRegistry();

    /** Who took a thing over, and by which rule ("channel", "mod", "id", "render_type", "class"). */
    public record Claim(String translator, String rule) {
    }

    private static final Pattern BLOCK_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
    private static final Pattern ID = Pattern.compile("[a-z0-9_.:\\-]+");
    private static final long FIRST_PAUSE_NANOS = 10_000_000_000L;
    private static final long LONGEST_PAUSE_NANOS = 300_000_000_000L;

    /** Above this many milliseconds a frame on average, a translator is logged as slow (once, and again after it was fast for a while). */
    private static final double SLOW_MS = 2.0;

    private final List<Entry> entries = new CopyOnWriteArrayList<>();
    private final java.util.concurrent.atomic.AtomicBoolean colorsChanged = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile Map<String, Integer> blockColors = Map.of();

    /** Immutable effective colours; a new identity means a changed result. */
    public Map<String, Integer> blockColors() {
        return blockColors;
    }

    /** Client tick. A pause may expire without a translator API call. */
    public void refreshBlockColors() {
        boolean changed = colorsChanged.getAndSet(false);
        for (Entry e : entries) {
            boolean eligible = !e.colors.isEmpty() && e.active();
            if (eligible != e.colorEligible) {
                e.colorEligible = eligible;
                changed = true;
            }
        }
        if (!changed) return;
        Map<String, Integer> next = new java.util.HashMap<>();
        Map<String, Integer> priorities = new java.util.HashMap<>();
        for (Entry e : entries) {
            if (!e.colorEligible) continue;
            int priority = e.priority;
            e.colors.forEach((id, rgb) -> {
                Integer previous = priorities.get(id);
                if (previous == null || priority > previous) {
                    priorities.put(id, priority);
                    next.put(id, rgb);
                }
            });
        }
        if (!blockColors.equals(next)) blockColors = Map.copyOf(next);
    }

    /**
     * The translators' block and fluid looks that count now (Translator.blockLook, fluidLook), by id or "#tag". Immutable; a new object means a changed result, which
     * makes the world go to the renderer anew (SectionTracker).
     */
    public record Looks(Map<String, dev.leon.tmcgiue.api.BlockLook> blocks, Map<String, dev.leon.tmcgiue.api.FluidLook> fluids) {
        public static final Looks NONE = new Looks(Map.of(), Map.of());

        public boolean isEmpty() {
            return blocks.isEmpty() && fluids.isEmpty();
        }
    }

    private final java.util.concurrent.atomic.AtomicBoolean looksChanged = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile Looks looks = Looks.NONE;

    public Looks looks() {
        return looks;
    }

    /** Client tick, as refreshBlockColors: a translator switched off, paused or back changes them too. */
    public void refreshLooks() {
        boolean changed = looksChanged.getAndSet(false);
        for (Entry e : entries) {
            boolean eligible = (!e.blockLooks.isEmpty() || !e.fluidLooks.isEmpty()) && e.active();
            if (eligible != e.looksEligible) {
                e.looksEligible = eligible;
                changed = true;
            }
        }
        if (!changed) return;
        Map<String, dev.leon.tmcgiue.api.BlockLook> blocks = new java.util.HashMap<>();
        Map<String, dev.leon.tmcgiue.api.FluidLook> fluids = new java.util.HashMap<>();
        Map<String, Integer> blockPriorities = new java.util.HashMap<>();
        Map<String, Integer> fluidPriorities = new java.util.HashMap<>();
        for (Entry e : entries) {
            if (!e.looksEligible) continue;
            int priority = e.priority;
            e.blockLooks.forEach((id, look) -> {
                Integer previous = blockPriorities.get(id);
                if (previous == null || priority > previous) {
                    blockPriorities.put(id, priority);
                    blocks.put(id, look);
                }
            });
            e.fluidLooks.forEach((id, look) -> {
                Integer previous = fluidPriorities.get(id);
                if (previous == null || priority > previous) {
                    fluidPriorities.put(id, priority);
                    fluids.put(id, look);
                }
            });
        }
        Looks next = new Looks(Map.copyOf(blocks), Map.copyOf(fluids));
        if (!looks.equals(next)) {
            looks = next;
            log("event=looks blocks=" + blocks.size() + " fluids=" + fluids.size());
        }
    }

    private final Set<String> reported = ConcurrentHashMap.newKeySet();

    private record PartHookEntry(Entry owner, Channel channel, String[] ids, PartHook hook) {
    }

    private record ParticleHookEntry(Entry owner, String[] ids, ParticleHook hook) {
    }

    private record FrameTask(Entry owner, Runnable task) {
    }

    private record WeatherEntry(Entry owner, WeatherProvider provider) {
    }

    private final List<PartHookEntry> partHooks = new CopyOnWriteArrayList<>();
    private final List<ParticleHookEntry> particleHooks = new CopyOnWriteArrayList<>();
    private final List<FrameTask> frameTasks = new CopyOnWriteArrayList<>();
    private final List<WeatherEntry> weatherProviders = new CopyOnWriteArrayList<>();
    private final Weather weatherAnswer = new Weather();

    /** Where a translator's lightning goes (the platform sends it to the renderer); null until the platform sets it. */
    public interface LightningSink {
        void strike(double x, double y, double z);
    }

    public volatile LightningSink lightning;

    /** Set by the platform: true while TMCGI's renderer is connected and its picture is what the player sees (Translator.rendererShowing). */
    public volatile java.util.function.BooleanSupplier rendererShowing = () -> false;

    /** The id of the translator whose claim on a thing counts now (Translator.claimant), or null. */
    public String claimantId(Channel channel, String id) {
        if (channel == null || id == null) {
            return null;
        }
        Claim claim;
        if (channel == Channel.CUSTOM_GEOMETRY) {
            // A class name has dots; a mod id has none.
            claim = id.indexOf('.') >= 0 ? geometryClaimant(id, null, null) : geometryClaimant(null, id, null);
        } else {
            int colon = id.indexOf(':');
            claim = claimant(channel, colon < 0 ? null : id.substring(0, colon), id);
        }
        return claim == null ? null : claim.translator();
    }

    private TranslatorRegistry() {
    }

    /** No translator registered: the platform can skip every question. */
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Registers a translator for a mod (see TmcgiRegistrar.translator). */
    /** register with "vMin+" (tests). */
    public Translator register(String ownerMod, String id, int minApiVersion) {
        return register(ownerMod, id, dev.leon.tmcgiue.api.ApiRange.from(minApiVersion));
    }

    public Translator register(String ownerMod, String id, dev.leon.tmcgiue.api.ApiRange apiRange) {
        String clean = id == null ? "" : id.toLowerCase(Locale.ROOT);
        if (!ID.matcher(clean).matches()) {
            throw new IllegalArgumentException("TMCGI translator id must match [a-z0-9_.:-]+, got " + id);
        }
        for (Entry entry : entries) {
            if (entry.id.equals(clean)) {
                log("event=duplicate translator=" + clean + " mod=" + ownerMod + " first_mod=" + entry.ownerMod);
                return entry;
            }
        }
        Entry entry = new Entry(clean, ownerMod, apiRange, entries.size());
        entries.add(entry);
        if (!entry.apiFits) {
            // api_too_old: this TMCGI is older than the translator needs; translator_too_old: this TMCGI no longer provides the versions it was made for.
            String reason = apiRange.min() > TmcgiApi.SUPPORTED.max() ? "api_too_old" : "translator_too_old";
            log("event=inactive translator=" + clean + " mod=" + ownerMod + " reason=" + reason + " needs=" + apiRange + " has=" + TmcgiApi.SUPPORTED);
        } else {
            log("event=registered translator=" + clean + " mod=" + ownerMod + " api=" + apiRange + " has=" + TmcgiApi.SUPPORTED);
        }
        return entry;
    }

    /** Switches a translator on or off (the settings). */
    public void setEnabled(String id, boolean enabled) {
        for (Entry entry : entries) {
            if (entry.id.equals(id)) {
                entry.enabled = enabled;
                log("event=" + (enabled ? "enabled" : "disabled") + " translator=" + id);
            }
        }
    }

    /** The registered translators, for the settings and the inspect output. */
    public List<Translator> translators() {
        return Collections.unmodifiableList(new ArrayList<>(entries));
    }

    /** A translator as the settings page shows it: state is active, off, paused, inactive (TMCGI too old) or outdated (translator too old); line is describe's line. */
    public record Status(String id, String mod, String state, boolean enabled, String line, Health health) {
    }

    /**
     * How a translator is doing: its time on the render thread per frame (hooks and frame tasks; average over about a second, and the most in the last second),
     * hook calls in the last frame, its models (all, shown, the renderer's components for them, quads and lines in them), lights shown, views, errors and the last
     * one (null when none).
     */
    public record Health(double frameMs, double peakMs, int hookCalls, int models, int shownModels, int parts, long quads, int lights, int views, int errors,
                         String lastError, long lastErrorMillis) {
    }

    public List<Status> statuses() {
        List<Status> list = new ArrayList<>();
        for (Entry entry : entries) {
            list.add(new Status(entry.id, entry.ownerMod, entry.state(), entry.enabled, entry.describe(), entry.health()));
        }
        return list;
    }

    /** A translator whose API range does not overlap this TMCGI's: tooNew when it needs a newer TMCGI, otherwise this TMCGI no longer provides its versions. */
    public record ApiMismatch(String id, String mod, dev.leon.tmcgiue.api.ApiRange needs, boolean tooNew) {
    }

    /** The translators that stay inactive because of their API range (switched off ones included: the range is the reason either way). */
    public List<ApiMismatch> apiMismatches() {
        List<ApiMismatch> list = new ArrayList<>();
        for (Entry entry : entries) {
            if (!entry.apiFits) {
                list.add(new ApiMismatch(entry.id, entry.ownerMod, entry.apiRange, entry.apiRange.min() > TmcgiApi.SUPPORTED.max()));
            }
        }
        return list;
    }

    /** One line per translator: id, mod, state, targets, claims. */
    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        for (Entry entry : entries) {
            lines.add(entry.describe());
        }
        return lines;
    }

    /**
     * Who took over a thing of a channel: namespace is its id's namespace (the mod), id its full id ("minecraft:zombie"); either may be null. Null: nobody, TMCGI
     * captures it.
     */
    public Claim claimant(Channel channel, String namespace, String id) {
        Entry best = null;
        String rule = null;
        for (Entry entry : entries) {
            if (!entry.active()) {
                continue;
            }
            String why = entry.disabledChannels.contains(channel) ? "channel"
                : id != null && entry.items.get(channel).contains(id) ? "id"
                : namespace != null && entry.mods.contains(namespace) ? "mod"
                : null;
            if (why != null && (best == null || entry.priority > best.priority)) {
                best = entry;
                rule = why;
            }
        }
        return best == null ? null : new Claim(best.id, rule);
    }

    /** Who took over custom geometry drawn by this class (its name; modId: the mod whose jar it is in, or null) with this render type (its name, or null). */
    public Claim geometryClaimant(String className, String modId, String renderType) {
        Entry best = null;
        String rule = null;
        for (Entry entry : entries) {
            if (!entry.active()) {
                continue;
            }
            String why = entry.disabledChannels.contains(Channel.CUSTOM_GEOMETRY) ? "channel"
                : className != null && startsWithAny(className, entry.items.get(Channel.CUSTOM_GEOMETRY)) ? "class"
                : renderType != null && entry.renderTypes.contains(renderType) ? "render_type"
                : modId != null && entry.mods.contains(modId) ? "mod"
                : null;
            if (why != null && (best == null || entry.priority > best.priority)) {
                best = entry;
                rule = why;
            }
        }
        return best == null ? null : new Claim(best.id, rule);
    }

    /** Who took over what is drawn with a render type of this name (entity models). */
    public Claim renderTypeClaimant(String renderType) {
        if (renderType == null) {
            return null;
        }
        Entry best = null;
        for (Entry entry : entries) {
            if (entry.active() && entry.renderTypes.contains(renderType) && (best == null || entry.priority > best.priority)) {
                best = entry;
            }
        }
        return best == null ? null : new Claim(best.id, "render_type");
    }

    /** True when the translator of this id is registered and active (its models are shown, its claims count). */
    public boolean isActive(String id) {
        for (Entry entry : entries) {
            if (entry.id.equals(id)) {
                return entry.active();
            }
        }
        return false;
    }

    /** A translator's code failed (thrown into TMCGI, or reported by itself): it is paused, longer each time, and its claims stop counting meanwhile. */
    public void fail(String id, Throwable error) {
        for (Entry entry : entries) {
            if (entry.id.equals(id)) {
                entry.reportError(error);
            }
        }
    }

    /** True when an active translator hooks parts of this channel. */
    public boolean hasPartHooks(Channel channel) {
        for (PartHookEntry hook : partHooks) {
            if (hook.channel == channel && hook.owner.active()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Runs the part hooks of the part's channel that match it: by type id, or for custom geometry by the drawing class's name (prefixes). A hook that throws pauses
     * its translator. Stops early when a hook hid the part (hidden says so).
     */
    public void runPartHooks(CapturedPart part, java.util.function.BooleanSupplier hidden) {
        Channel channel = part.channel();
        for (PartHookEntry hook : partHooks) {
            if (hook.channel != channel || !hook.owner.active() || !matches(hook.ids, channel == Channel.CUSTOM_GEOMETRY ? part.drawnBy() : part.typeId(),
                channel == Channel.CUSTOM_GEOMETRY)) {
                continue;
            }
            long start = System.nanoTime();
            try {
                hook.hook.part(part);
            } catch (RuntimeException | LinkageError e) {
                hook.owner.reportError(e);
            }
            hook.owner.frameNanos += System.nanoTime() - start;
            hook.owner.frameCalls++;
            if (hidden.getAsBoolean()) {
                return;
            }
        }
    }

    public boolean hasParticleHooks() {
        for (ParticleHookEntry hook : particleHooks) {
            if (hook.owner.active()) {
                return true;
            }
        }
        return false;
    }

    public void runParticleHooks(CapturedParticle particle) {
        for (ParticleHookEntry hook : particleHooks) {
            if (!hook.owner.active() || !matches(hook.ids, particle.typeId(), false)) {
                continue;
            }
            long start = System.nanoTime();
            try {
                hook.hook.particle(particle);
            } catch (RuntimeException | LinkageError e) {
                hook.owner.reportError(e);
            }
            hook.owner.frameNanos += System.nanoTime() - start;
            hook.owner.frameCalls++;
        }
    }

    /** Render thread, once per frame before the frame is captured: the translators' frame tasks. */
    public void runFrameTasks() {
        for (FrameTask task : frameTasks) {
            if (!task.owner.active()) {
                continue;
            }
            long start = System.nanoTime();
            try {
                task.task.run();
            } catch (RuntimeException | LinkageError e) {
                task.owner.reportError(e);
            }
            task.owner.frameNanos += System.nanoTime() - start;
        }
    }

    public boolean hasWeatherProviders() {
        for (WeatherEntry entry : weatherProviders) {
            if (entry.owner.active()) {
                return true;
            }
        }
        return false;
    }

    /** Mixes the active providers into out (started from Minecraft's weather), lowest priority first. */
    public void blendWeather(double x, double y, double z, String dimension, String biome, WeatherBlend out) {
        List<WeatherEntry> sorted = new ArrayList<>();
        for (WeatherEntry entry : weatherProviders) {
            if (entry.owner.active()) {
                sorted.add(entry);
            }
        }
        sorted.sort(java.util.Comparator.<WeatherEntry>comparingInt(e -> e.owner.priority).thenComparingInt(e -> e.owner.order));
        for (WeatherEntry entry : sorted) {
            weatherAnswer.clear();
            long start = System.nanoTime();
            try {
                entry.provider.weather(x, y, z, dimension, biome, weatherAnswer);
                out.mix(weatherAnswer);
            } catch (RuntimeException | LinkageError e) {
                entry.owner.reportError(e);
            }
            entry.owner.frameNanos += System.nanoTime() - start;
        }
    }

    /** Render thread, at the end of each frame: the translators' times go into their health. */
    public void endFrame() {
        long now = System.nanoTime();
        for (Entry entry : entries) {
            entry.endFrame(now);
        }
    }

    private static boolean matches(String[] ids, String id, boolean prefix) {
        if (ids.length == 0) {
            return true;
        }
        if (id == null) {
            return false;
        }
        for (String candidate : ids) {
            if (prefix ? id.startsWith(candidate) : id.equals(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static boolean startsWithAny(String name, Set<String> prefixes) {
        for (String prefix : prefixes) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private void log(String line) {
        Log.LOGGER.info("[TMCGI API] {}", line);
    }

    /** Logs a conflict once: another active translator already claims the same thing. */
    private void noteConflict(Entry claimer, String what) {
        for (Entry other : entries) {
            if (other != claimer && other.claims(what) && reported.add(what + "|" + other.id + "|" + claimer.id)) {
                Entry winner = claimer.priority > other.priority ? claimer : other;
                log("event=conflict claim=" + what + " translators=" + other.id + "," + claimer.id + " winner=" + winner.id);
            }
        }
    }

    private final class Entry implements Translator {
        final String id;
        final String ownerMod;
        /** The API versions the translator works with, and whether they overlap the ones this TMCGI provides. */
        final dev.leon.tmcgiue.api.ApiRange apiRange;
        final boolean apiFits;
        final int order;
        volatile int priority;
        final Map<String, Integer> colors = new ConcurrentHashMap<>();
        boolean colorEligible; // client tick only
        final Map<String, dev.leon.tmcgiue.api.BlockLook> blockLooks = new ConcurrentHashMap<>();
        final Map<String, dev.leon.tmcgiue.api.FluidLook> fluidLooks = new ConcurrentHashMap<>();
        boolean looksEligible; // client tick only
        volatile boolean enabled = true;
        volatile long pausedUntil;
        volatile long pauseNanos;
        volatile int errors;
        final Set<String> targets = ConcurrentHashMap.newKeySet();
        final Set<Channel> disabledChannels = Collections.synchronizedSet(EnumSet.noneOf(Channel.class));
        final Set<String> mods = ConcurrentHashMap.newKeySet();
        final Map<Channel, Set<String>> items = new java.util.EnumMap<>(Channel.class);
        final Set<String> renderTypes = ConcurrentHashMap.newKeySet();
        // Health (render thread, read by the settings and inspect on the same thread).
        long frameNanos;
        int frameCalls;
        volatile int lastFrameCalls;
        volatile double averageMs;
        volatile double peakMs;
        double windowPeakMs;
        long windowStart;
        boolean slowLogged;
        volatile String lastError;
        volatile long lastErrorMillis;

        Entry(String id, String ownerMod, dev.leon.tmcgiue.api.ApiRange apiRange, int order) {
            this.id = id;
            this.ownerMod = ownerMod;
            this.apiRange = apiRange;
            this.apiFits = apiRange.overlaps(TmcgiApi.SUPPORTED);
            this.order = order;
            for (Channel channel : Channel.values()) {
                items.put(channel, ConcurrentHashMap.newKeySet());
            }
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Translator priority(int priority) {
            this.priority = priority;
            if (!colors.isEmpty()) colorsChanged.set(true);
            return this;
        }

        @Override
        public Translator targets(String... modIds) {
            for (String mod : modIds) {
                targets.add(mod);
            }
            return this;
        }

        @Override
        public Translator disableChannel(Channel channel) {
            disabledChannels.add(channel);
            log("event=claim translator=" + id + " rule=channel channel=" + channel);
            noteConflict(this, "channel:" + channel);
            return this;
        }

        @Override
        public Translator claimMod(String modId) {
            mods.add(modId);
            log("event=claim translator=" + id + " rule=mod mod=" + modId);
            noteConflict(this, "mod:" + modId);
            return this;
        }

        @Override
        public Translator claim(Channel channel, String itemId) {
            items.get(channel).add(itemId);
            log("event=claim translator=" + id + " rule=id channel=" + channel + " id=" + itemId);
            noteConflict(this, channel + ":" + itemId);
            return this;
        }

        @Override
        public Translator claimRenderType(String name) {
            renderTypes.add(name);
            log("event=claim translator=" + id + " rule=render_type render_type=" + name);
            noteConflict(this, "render_type:" + name);
            return this;
        }

        boolean claims(String what) {
            int colon = what.indexOf(':');
            String kind = what.substring(0, colon);
            String value = what.substring(colon + 1);
            return switch (kind) {
                case "channel" -> disabledChannels.contains(Channel.valueOf(value));
                case "mod" -> mods.contains(value);
                case "render_type" -> renderTypes.contains(value);
                default -> items.get(Channel.valueOf(kind)).contains(value);
            };
        }

        @Override
        public int texture(String name) {
            return ModelStore.INSTANCE.texture(name);
        }

        @Override
        public int texture(String key, dev.leon.tmcgiue.api.Surface surface) {
            return ModelStore.INSTANCE.surface(id, key, surface);
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBuffer screenBuffer(String key, dev.leon.tmcgiue.api.ScreenBuffer.Kind kind) {
            return ViewStore.INSTANCE.screenBuffer(id, key, kind);
        }

        @Override
        public dev.leon.tmcgiue.api.DynamicTexture dynamicTexture(String key, int width, int height) {
            return DynamicTextureStore.INSTANCE.texture(id, key, width, height);
        }

        @Override
        public dev.leon.tmcgiue.api.Model model(String key) {
            return ModelStore.INSTANCE.model(id, key);
        }

        @Override
        public Translator blockLightColor(String blockId, int rgb) {
            if (blockId == null || !BLOCK_ID.matcher(blockId).matches() || rgb < -1 || rgb > 0xFFFFFF) {
                throw new IllegalArgumentException("Expected a namespaced block id and -1 or a 24-bit RGB colour");
            }
            Integer old = rgb == -1 ? colors.remove(blockId) : colors.put(blockId, rgb);
            if (rgb == -1 ? old != null : old == null || old != rgb) colorsChanged.set(true);
            return this;
        }

        @Override
        public Translator blockLook(String blockIdOrTag, dev.leon.tmcgiue.api.BlockLook look) {
            setLook(blockLooks, blockIdOrTag, look, "block");
            return this;
        }

        @Override
        public Translator fluidLook(String fluidIdOrTag, dev.leon.tmcgiue.api.FluidLook look) {
            setLook(fluidLooks, fluidIdOrTag, look, "fluid");
            return this;
        }

        private <T> void setLook(Map<String, T> map, String idOrTag, T look, String what) {
            String id = idOrTag == null ? null : idOrTag.startsWith("#") ? idOrTag.substring(1) : idOrTag;
            if (id == null || !BLOCK_ID.matcher(id).matches()) {
                throw new IllegalArgumentException("TMCGI: expected a namespaced " + what + " id or #tag, got " + idOrTag);
            }
            T old = look == null ? map.remove(idOrTag) : map.put(idOrTag, look);
            if (!java.util.Objects.equals(old, look)) {
                looksChanged.set(true);
                log("event=" + what + "_look translator=" + this.id + " id=" + idOrTag + " look=" + (look == null ? "released" : look));
            }
        }

        @Override
        public Light light(String key) {
            return LightStore.INSTANCE.light(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.Effect effect(String key) {
            return EffectStore.INSTANCE.effect(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.Cloth cloth(String key) {
            if (key == null) {
                throw new IllegalArgumentException("TMCGI: a cloth needs a key");
            }
            return ClothStore.INSTANCE.cloth(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.Rig rig(String key) {
            return RigStore.INSTANCE.rig(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.RigInstance rigInstance(String key, dev.leon.tmcgiue.api.Rig rig) {
            return RigStore.INSTANCE.instance(id, key, rig);
        }

        @Override
        public String claimant(Channel channel, String thing) {
            return claimantId(channel, thing);
        }

        @Override
        public boolean owns(Channel channel, String thing) {
            return active() && id.equals(claimantId(channel, thing));
        }

        @Override
        public boolean rendererShowing() {
            try {
                return rendererShowing.getAsBoolean();
            } catch (RuntimeException e) {
                return false;
            }
        }

        @Override
        public View view(String key) {
            View view = ViewStore.INSTANCE.view(id, key);
            log("event=view translator=" + id + " key=" + key);
            return view;
        }

        @Override
        public Translator hookParts(Channel channel, PartHook hook, String... ids) {
            if (channel == Channel.PARTICLES) {
                throw new IllegalArgumentException("TMCGI: particles are hooked with hookParticles");
            }
            partHooks.add(new PartHookEntry(this, channel, ids == null ? new String[0] : ids.clone(), hook));
            log("event=hook translator=" + id + " channel=" + channel + (ids == null || ids.length == 0 ? "" : " ids=" + String.join(",", ids)));
            return this;
        }

        @Override
        public Translator hookParticles(ParticleHook hook, String... typeIds) {
            particleHooks.add(new ParticleHookEntry(this, typeIds == null ? new String[0] : typeIds.clone(), hook));
            log("event=hook translator=" + id + " channel=PARTICLES" + (typeIds == null || typeIds.length == 0 ? "" : " ids=" + String.join(",", typeIds)));
            return this;
        }

        @Override
        public Translator weather(WeatherProvider provider) {
            weatherProviders.add(new WeatherEntry(this, provider));
            log("event=weather_provider translator=" + id);
            return this;
        }

        @Override
        public void lightning(double x, double y, double z) {
            LightningSink sink = lightning;
            if (sink != null && active()) {
                sink.strike(x, y, z);
            }
        }

        @Override
        public dev.leon.tmcgiue.api.LightV2 lightV2(String key) {
            return LightStore.INSTANCE.lightV2(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.EffectV2 effectV2(String key) {
            return EffectStore.INSTANCE.effectV2(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.ClothV2 clothV2(String key) {
            if (key == null) {
                throw new IllegalArgumentException("TMCGI: a cloth needs a key");
            }
            return ClothStore.INSTANCE.clothV2(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.ModelV2 modelV2(String key) {
            return ModelStore.INSTANCE.modelV2(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.RigV2 rigV2(String key) {
            return RigStore.INSTANCE.rigV2(id, key);
        }

        @Override
        public dev.leon.tmcgiue.api.RigInstanceV2 rigInstanceV2(String key, dev.leon.tmcgiue.api.RigV2 rig) {
            return RigStore.INSTANCE.instanceV2(id, key, rig);
        }

        @Override
        public dev.leon.tmcgiue.api.ViewV2 viewV2(String key) {
            dev.leon.tmcgiue.api.ViewV2 view = ViewStore.INSTANCE.viewV2(id, key);
            log("event=view translator=" + id + " key=" + key);
            return view;
        }

        @Override
        public dev.leon.tmcgiue.api.ScreenBufferV2 screenBufferV2(String key, dev.leon.tmcgiue.api.ScreenBuffer.Kind kind) {
            return ViewStore.INSTANCE.screenBufferV2(id, key, kind);
        }

        @Override
        public void lightningV2(double x, double y, double z) {
            lightning(x / 100.0, z / 100.0, y / 100.0);
        }

        private final dev.leon.tmcgiue.api.SceneQueryV2 sceneQuery = SceneQueryStore.INSTANCE.query(new SceneQueryStore.Owner() {
            @Override
            public boolean active() {
                return Entry.this.active();
            }

            @Override
            public void run(Runnable callback) {
                long start = System.nanoTime();
                try {
                    callback.run();
                } catch (RuntimeException | LinkageError e) {
                    reportError(e);
                }
                frameNanos += System.nanoTime() - start;
            }
        });

        @Override
        public dev.leon.tmcgiue.api.SceneQueryV2 sceneQueryV2() {
            return sceneQuery;
        }

        @Override
        public Translator entityVisibility(int entityId, Visibility visibility) {
            VisibilityStore.INSTANCE.entity(id, entityId, visibility);
            return this;
        }

        @Override
        public Translator blockEntityVisibility(int x, int y, int z, Visibility visibility) {
            VisibilityStore.INSTANCE.blockEntity(id, x, y, z, visibility);
            return this;
        }

        @Override
        public Translator onFrame(Runnable task) {
            frameTasks.add(new FrameTask(this, task));
            return this;
        }

        void endFrame(long now) {
            double ms = frameNanos / 1.0e6;
            frameNanos = 0;
            lastFrameCalls = frameCalls;
            frameCalls = 0;
            averageMs = averageMs * 0.95 + ms * 0.05;
            windowPeakMs = Math.max(windowPeakMs, ms);
            if (now - windowStart >= 1_000_000_000L) {
                peakMs = windowPeakMs;
                windowPeakMs = 0.0;
                windowStart = now;
                if (averageMs > SLOW_MS && !slowLogged) {
                    slowLogged = true;
                    Log.LOGGER.warn("[TMCGI API] event=slow translator={} frame_ms={} peak_ms={} (hooks and frame tasks on the render thread)", id,
                        String.format(Locale.ROOT, "%.2f", averageMs), String.format(Locale.ROOT, "%.2f", peakMs));
                } else if (averageMs < SLOW_MS / 2.0) {
                    slowLogged = false;
                }
            }
        }

        Health health() {
            ModelStore.Stats models = ModelStore.INSTANCE.stats(id);
            return new Health(averageMs, peakMs, lastFrameCalls, models.models(), models.shown(), models.parts(), models.quads(), LightStore.INSTANCE.shown(id),
                ViewStore.INSTANCE.count(id), errors, lastError, lastErrorMillis);
        }

        @Override
        public boolean active() {
            return enabled && apiFits && System.nanoTime() - pausedUntil >= 0;
        }

        @Override
        public void reportError(Throwable error) {
            errors++;
            lastError = String.valueOf(error);
            lastErrorMillis = System.currentTimeMillis();
            pauseNanos = pauseNanos == 0 ? FIRST_PAUSE_NANOS : Math.min(pauseNanos * 2, LONGEST_PAUSE_NANOS);
            pausedUntil = System.nanoTime() + pauseNanos;
            Log.LOGGER.warn("[TMCGI API] event=paused translator={} errors={} seconds={} (TMCGI captures what it claims meanwhile)", id, errors, pauseNanos / 1_000_000_000L, error);
        }

        String state() {
            return !enabled ? "off" : !apiFits ? (apiRange.min() > TmcgiApi.SUPPORTED.max() ? "inactive" : "outdated")
                : System.nanoTime() - pausedUntil < 0 ? "paused" : "active";
        }

        String describe() {
            String state = apiFits ? state() : state() + "(api " + apiRange + " not in " + TmcgiApi.SUPPORTED + ")";
            Health health = health();
            StringBuilder line = new StringBuilder("translator=").append(id).append(" mod=").append(ownerMod).append(" state=").append(state).append(" api=").append(apiRange)
                .append(" priority=").append(priority).append(" errors=").append(errors)
                .append(String.format(Locale.ROOT, " frame_ms=%.3f peak_ms=%.3f hook_calls=%d models=%d shown=%d parts=%d quads=%d lights=%d views=%d",
                    health.frameMs(), health.peakMs(), health.hookCalls(), health.models(), health.shownModels(), health.parts(), health.quads(), health.lights(),
                    health.views()));
            // The skeleton API's counts (RigStore): they were kept but never printed, so a translator that only uses rigs (GeckoLib) showed all zeros.
            RigStore.Stats rigs = RigStore.INSTANCE.stats(id);
            line.append(String.format(Locale.ROOT, " rigs=%d rig_instances=%d rig_shown=%d rig_parts=%d", rigs.rigs(), rigs.instances(), rigs.shown(), rigs.parts()));
            if (health.lastError() != null) {
                line.append(" last_error=\"").append(health.lastError().replace('"', '\'')).append('"');
            }
            if (!targets.isEmpty()) {
                line.append(" targets=").append(String.join(",", targets));
            }
            if (!disabledChannels.isEmpty()) {
                line.append(" channels_off=").append(disabledChannels);
            }
            if (!mods.isEmpty()) {
                line.append(" mods=").append(String.join(",", mods));
            }
            for (Map.Entry<Channel, Set<String>> item : items.entrySet()) {
                if (!item.getValue().isEmpty()) {
                    line.append(' ').append(item.getKey().name().toLowerCase(Locale.ROOT)).append('=').append(String.join(",", item.getValue()));
                }
            }
            if (!renderTypes.isEmpty()) {
                line.append(" render_types=").append(String.join(",", renderTypes));
            }
            return line.toString();
        }
    }
}
