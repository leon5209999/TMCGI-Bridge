package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.SceneQueryStore;
import dev.leon.tmcgiue.ui.WizardModel;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * The renderer settings of the TMCGI page in the video settings: config/tmcgi-ue-settings.properties. They go to the renderer in a SETTINGS frame when it connects and
 * whenever one changes. The hardware ray tracing switch is the exception, the renderer can only take it at its start (see RendererLauncher).
 */
public final class TmcgiSettings {
    /** Quality levels of Unreal's scalability groups (sg.*Quality). */
    static final int[] QUALITY_LEVELS = {0, 1, 2, 3, 4};
    /** Keys of TmcgiSettingsScreen.t. */
    static final String[] QUALITY_NAMES = {"quality.low", "quality.medium", "quality.high", "quality.epic", "quality.cinematic"};
    static final int[] RESOLUTION_LEVELS = {50, 60, 70, 75, 80, 85, 90, 100};
    /** r.AntiAliasingMethod: 1 FXAA, 2 TAA, 4 TSR. */
    static final int[] ANTI_ALIASING_METHODS = {1, 2, 4};
    static final String[] ANTI_ALIASING_NAMES = {"FXAA", "TAA", "TSR"};
    /** UDS_VolRT_Mode of the volumetric clouds. */
    /** How far (chunks) from the camera the hardware ray tracing sees the blocks, 0 = all of them. The cost of the ray tracing grows with the number of blocks it has. */
    /** The brightness of the block lights, in percent of the renderer's own mapping of the light level (which was too bright). */
    /** The block lights' intensity multiplier in percent: 2 (0.02x) to 200 (2x). */
    static final int BLOCK_LIGHT_MIN = 2, BLOCK_LIGHT_MAX = 200;
    /** The block lights' intensity of every preset and of a first install. */
    private static final int PRESET_BLOCK_LIGHT = 2;
    static final int[] RAY_TRACING_DISTANCES = {2, 3, 4, 6, 8, 12, 0};
    /** How many threads of the renderer build the terrain's sections at the same time (its tmcgi.Bake.Max; block changes the player makes have threads of their own). */
    static final int BAKE_THREADS_MIN = 2, BAKE_THREADS_MAX = 32, BAKE_THREADS_DEFAULT = 4;
    /**
     * How far the far terrain goes, in chunks (LOD_VIEW), and how many region files the renderer reads for it at the same time (its far.threads). The far distance is
     * never less than Minecraft's render distance (farDistanceMin): at it there is no far terrain, only the chunks; FAR_DISTANCE_FLOOR only bounds the saved value.
     */
    static final int FAR_DISTANCE_FLOOR = 2, FAR_DISTANCE_MAX = 512, FAR_DISTANCE_DEFAULT = 256;
    static final int FAR_THREADS_MIN = 1, FAR_THREADS_MAX = 8, FAR_THREADS_DEFAULT = 2;
    /** The far lights' brightness (far.lightIntensity), in tenths: 0 to 6.0, 1.0 by default (the renderer's tmcgi.FarLights.Intensity; 6 until 0.3.0 was too bright). */
    static final int FAR_LIGHT_MIN = 0, FAR_LIGHT_MAX = 60, FAR_LIGHT_DEFAULT = 10;
    /** The sun's brightness in the overworld (weather.sunIntensity), in lux: UDS's "Sun Light Intensity". */
    static final int SUN_MIN = 0, SUN_MAX = 2500, SUN_STEP = 10, SUN_DEFAULT = 240;
    /** The contrast kept in the highlights and in the shadows of the picture (local exposure), in hundredths: 1.00 leaves them as they are. */
    static final int CONTRAST_MIN = 0, CONTRAST_MAX = 100, CONTRAST_STEP = 5, HIGHLIGHT_CONTRAST_DEFAULT = 60, SHADOW_CONTRAST_DEFAULT = 60;
    /** The exposure compensation (weather.exposureCompensation), in tenths of a stop: 1.0 is twice as bright, -1.0 half as bright. */
    static final int EXPOSURE_MIN = -30, EXPOSURE_MAX = 30, EXPOSURE_DEFAULT = 0;
    static final int[] CLOUD_MODES = {0, 1, 2, 3};
    static final String[] CLOUD_NAMES = {"cloud.background", "cloud.performance", "cloud.quality", "cloud.cinematic"};

    static final String[] PRESET_NAMES = {"preset.low", "preset.medium", "preset.high", "preset.ultra"};

    // Weather.
    static int cloudMode;
    static boolean volumetricFog;
    /** SUN_MIN to SUN_MAX. Taken while the game runs; renderers up to 0.3.1 take it only when they start (udsArgument). Not part of the presets. */
    static int sunIntensity = SUN_DEFAULT;
    /** CONTRAST_MIN to CONTRAST_MAX, in every dimension. Taken while the game runs; renderers up to 0.3.1 take them only when they start (exposureArguments). Not part of the presets. */
    static int highlightContrast = HIGHLIGHT_CONTRAST_DEFAULT;
    static int shadowContrast = SHADOW_CONTRAST_DEFAULT;
    /** EXPOSURE_MIN to EXPOSURE_MAX, in every dimension. Taken while the game runs. Not part of the presets. */
    static int exposureCompensation = EXPOSURE_DEFAULT;
    /**
     * Fog weather (FogWeather): its mode (FogWeather.MODE_*, off included), and the chance in percent (FOG_CHANCES) that fog follows when the rain stops. Minecraft
     * decides when there is fog and tells the renderer with the weather, so these never restart the renderer and are not in its SETTINGS frame.
     */
    static int fogMode;
    static int fogChance;
    /** The translators (API) the player switched off: their ids, comma separated. Only Minecraft uses it. */
    static volatile String translatorsOff = "";
    /** The translators' scene queries (whether there are any is SceneQueryStore.enabled): the most ray segments the renderer traces for them in a frame, in 1024s. */
    static final int SCENE_QUERY_BUDGET_MIN = 4, SCENE_QUERY_BUDGET_MAX = 256, SCENE_QUERY_BUDGET_DEFAULT = 32;
    static int sceneQueryBudget = SCENE_QUERY_BUDGET_DEFAULT;
    /** In the order of the button; FOG_MODE_NAMES is indexed by the mode. */
    static final int[] FOG_MODES = {FogWeather.MODE_OFF, FogWeather.MODE_SIMPLE, FogWeather.MODE_REALISTIC, FogWeather.MODE_DEBUG};
    static final String[] FOG_MODE_NAMES = {"fog.off", "fog.simple", "fog.realistic", "fog.debug"};
    static final int[] FOG_CHANCES = {10, 20, 30, 40, 50, 60, 70, 80, 90, 100};

    // Rendering.
    static int resolutionQuality;
    static int viewDistanceQuality;
    static int antiAliasingQuality;
    static int shadowQuality;
    static int globalIlluminationQuality;
    static int reflectionQuality;
    static int postProcessQuality;
    static int textureQuality;
    static int effectsQuality;
    static int shadingQuality;
    static int antiAliasingMethod;
    /**
     * The upscaler (an id of Upscaler: dlss, fsr, xess, metalfx), empty for none: then antiAliasingMethod is the anti aliasing. With one, the renderer uses its quality
     * mode upscalerMode instead of the resolution, and its frame generation multiplier frameGeneration (Off, or one the renderer offers). Frame generation is only
     * on in the renderer's own window (ueWindow): frameGeneration is the player's choice, kept for when they switch to it, effectiveFrameGeneration what is used.
     */
    static String upscaler;
    static String upscalerMode;
    static String frameGeneration;
    /** The upscaler's own denoiser (DLSS ray reconstruction, MetalFX's), for an upscaler that has one (DENOISED). The player's choice: rendererUpscaler is what is used. */
    static boolean denoiser;
    static boolean lumen;
    static boolean megaLights;
    /** Cap the block lights (glowstone, torches...) and the translators' lights, together, that the renderer makes real lights of, and those with shadows, at lightLimitCount / lightShadowCount. Off: no cap, all with shadows. */
    static boolean lightLimit;
    /** While lightLimit is on: how many lights there are (block lights and translators' together), and how many of the nearest cast shadows (the renderer's MegaLights and deferred lights alike). */
    static int lightLimitCount;
    static int lightShadowCount;
    /** While lightLimit is on: lights further than this many blocks cast no shadow; 0 for any distance. */
    static int lightShadowDistance;
    static final int[] LIGHT_SHADOW_DISTANCES = {8, 16, 32, 48, 64, 96, 128, 192, 256, 0};
    static final int LIGHT_SHADOW_DISTANCE_DEFAULT = 48;
    static final int[] LIGHT_LIMIT_COUNTS = {8, 16, 32, 64, 128, 256, 512, 1024, 2048, 4096};
    static final int[] LIGHT_SHADOW_COUNTS = {0, 8, 16, 32, 64, 128, 256, 512, 1024, 2048, 4096};
    static final int LIGHT_LIMIT_COUNT_DEFAULT = 256, LIGHT_SHADOW_COUNT_DEFAULT = 64;
    /**
     * The version of the settings file, written with it. A file with an older one, or none (all files before versions were kept), is brought up to date once when it is
     * read (load); what the player changes after that is kept. Raise it when a new version needs to change what older files hold.
     * 1: the light count limit is on by default (older files have it off, the old default).
     */
    private static final int SETTINGS_VERSION = 1;
    private static final String SETTINGS_VERSION_KEY = "settings.version";
    /**
     * The setup wizard (TmcgiWizard) that was gone through: WIZARD_VERSION once it was, WIZARD_NEW for settings that were new when the mod with the wizard first ran, and
     * WIZARD_UPGRADED for settings from before it. Raise WIZARD_VERSION to show it to everyone again.
     */
    private static final String WIZARD_KEY = "wizard.version";
    private static final int WIZARD_VERSION = 1, WIZARD_NEW = 0, WIZARD_UPGRADED = -1;
    private static int wizardVersion = WIZARD_NEW;
    /** Unreal's motion blur. On is the engine's own default. */
    static boolean motionBlur;
    /** The colour that light takes through glass: not at all (the light goes through as it is), traced at half of the view's resolution, or at all of it. */
    static final int TRANSLUCENT_LIGHT_OFF = 0, TRANSLUCENT_LIGHT_HALF = 1, TRANSLUCENT_LIGHT_FULL = 2;
    static int translucentLight;
    /** Lights that move with what gives them: a torch in a hand, a lantern lying on the ground (DynamicLights). On by default. */
    static boolean dynamicLights;
    /**
     * Frame sync (FRAME_SYNC_*). In Minecraft's window. Full: Minecraft waits for the renderer's picture of its frame before last before it shows a frame, and the renderer
     * waits for Minecraft's next pose before it draws: the picture on screen is one frame behind, and neither side draws frames the other throws away; but only two frames
     * are on their way at once, so the renderer's game thread, render thread and GPU take turns more than they work together. Half: the same, with the picture of the
     * frame three back: one frame more on the way, so they work side by side (more frames a second), the picture two frames behind. Off: both run freely, each showing
     * the newest it has, and Minecraft draws at most twice as many frames a second as the renderer delivers pictures (TmcgiUeBridgeClient.limitFrameRate).
     * In the renderer's own window (ueWindow) there is no picture to wait for: Minecraft's main thread and the renderer's game thread are tied in a pipeline instead
     * (POSE_TAKEN, TmcgiUeBridgeClient.waitForRendererPose). Full: Minecraft starts a frame once the renderer's game thread has taken the pose of the frame before. Half:
     * one pose more may be on its way. The renderer's render thread and GPU stay free of Minecraft. Half by default.
     */
    static int frameSync;
    static final int FRAME_SYNC_OFF = 0;
    static final int FRAME_SYNC_HALF = 1;
    static final int FRAME_SYNC_FULL = 2;
    static int blockLightIntensity;
    static boolean hardwareRayTracing;
    /**
     * Where the player plays. Off: in Minecraft's window, which shows the renderer's pictures under its interface (the renderer draws off screen). On: in the renderer's
     * own window, which shows Minecraft's interface over its picture and sends its input to Minecraft (RendererWindow); the renderer then presents its frames
     * itself, which the frame generation of DLSS and XeSS needs. Taken when the renderer starts. The renderer's window is an overlay over Minecraft's, which keeps the
     * focus and the input, and only in Minecraft's borderless fullscreen (RendererWindow): without it the game falls back to Minecraft's window (fallBackToMinecraftWindow).
     */
    static boolean ueWindow;
    private static boolean loaded;
    static int rayTracingDistance;
    /**
     * Lighting and reflections: what Lumen's hardware ray tracing does at the point a ray hits (r.Lumen.HardwareRayTracing.LightingMode, these are its values): take the light
     * of the surface cache there (RAY_LIGHTING_SURFACE_CACHE, the engine's default and the cheapest), light the hit point fully for reflections only (RAY_LIGHTING_REFLECTIONS),
     * or for reflections and global illumination (RAY_LIGHTING_ALL, the most costly). Only with hardware ray tracing: without it the renderer is told the surface cache
     * (effectiveRayLighting) and the button shows that and cannot be changed. Told to the running renderer at once. Not part of the presets.
     */
    static int rayLighting;
    static final int RAY_LIGHTING_SURFACE_CACHE = 0, RAY_LIGHTING_ALL = 1, RAY_LIGHTING_REFLECTIONS = 2;
    /** In the order of the button. */
    static final int[] RAY_LIGHTING_MODES = {RAY_LIGHTING_SURFACE_CACHE, RAY_LIGHTING_REFLECTIONS, RAY_LIGHTING_ALL};
    /**
     * Terrain build threads (BAKE_THREADS_MIN to BAKE_THREADS_MAX). More build the world faster when flying or loading, and take more of the CPU from Minecraft and the
     * renderer's own threads. The renderer takes it while it runs. Not part of the presets: it is about the machine, not the picture.
     */
    static int bakeThreads;
    /**
     * The far terrain (Terrain / Far Terrain page): how far it goes in chunks (Minecraft's render distance to FAR_DISTANCE_MAX), and the renderer's threads that read the world's region files
     * for it (FAR_THREADS_MIN to MAX; more fill it in sooner on first visit and take more of the CPU). Both are taken while the game runs. Not part of the presets.
     */
    static volatile int farDistance = FAR_DISTANCE_DEFAULT;

    /** The least far distance: Minecraft's render distance (the chunks the player chose to see in full). */
    static int farDistanceMin() {
        int render = FAR_DISTANCE_FLOOR;
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.options != null) {
                render = minecraft.options.renderDistance().get();
            }
        } catch (RuntimeException ignored) {
            // Not there yet (early in the start): the saved value is taken as it is.
        }
        return Math.max(FAR_DISTANCE_FLOOR, Math.min(FAR_DISTANCE_MAX, render));
    }

    /** The far distance that is used: the setting, but never under the render distance (which may have been raised since it was set). */
    static int farDistanceUsed() {
        return Math.max(farDistanceMin(), farDistance);
    }
    static int farThreads = FAR_THREADS_DEFAULT;
    /** How bright the far lights (the lamps of the saved world, TMCGI's far terrain only) are, in tenths (FAR_LIGHT_MIN to MAX). Taken while the game runs. Not part of the presets. */
    static int farLightIntensity = FAR_LIGHT_DEFAULT;
    /**
     * Allow preloading terrain (Terrain / Far Terrain page, off by default): where the far terrain finds no chunks in the world's region files, the renderer asks the mod for
     * them, and the mod has Minecraft's own chunk system generate them (up to the features, not saved over anything that is there); in multiplayer the chunks the player has
     * seen are kept in a cache of their own. Off: the far terrain shows only what the files already hold, and nothing is generated or cached. Taken while the game runs.
     */
    static volatile boolean farPreload = false;
    /**
     * Which far terrain there is (Terrain / Far Terrain page): none, Distant Horizons' (LodManager reads what it stored, when it is installed) or TMCGI's own (the renderer
     * reads the world's region files: farDistance, farThreads and farPreload belong to it, and the page shows them only then). Taken while the game runs.
     */
    static final int FAR_MODE_OFF = 0, FAR_MODE_DH = 1, FAR_MODE_TMCGI = 2;
    static final String[] FAR_MODE_NAMES = {"farMode.off", "farMode.dh", "farMode.tmcgi"};
    /** Off by default: the far terrain is something to switch on. */
    static volatile int farMode = FAR_MODE_OFF;

    /** Preloading as it is used: only TMCGI's own far terrain asks for chunks. */
    static boolean farPreloadUsed() {
        return farPreload && farMode == FAR_MODE_TMCGI;
    }
    /**
     * The Post Processing & Effects page's picture filter: the id of a colour grading LUT the renderer offered (LUTS, its object path), empty for none (Original:
     * Unreal's own picture), and how strongly it is applied, 0 to 100. Told to the running renderer at once (TmcgiLutPicker). Not part of the presets.
     */
    static String lut;
    static int lutIntensity;
    static final int LUT_INTENSITY_DEFAULT = 100;

    /** The Unreal Engine page: what the renderer shows on screen. Told to the running renderer at once. */
    static boolean statUnit;
    static boolean engineWarnings;
    static boolean bakingDebug;
    /** Minecraft writes these itself (FrameRateHud), in either window: the renderer has nothing to do for it. */
    static boolean showFrameRate;

    /** The hardware ray tracing setting the running renderer was started with. */
    static boolean launchedWithRayTracing = true;

    /**
     * The renderer's command line arguments for the chosen frame generation, or for none (see launchArguments), as the renderer said them: the vendors' generation needs
     * their own swap chain, which the renderer takes when it starts. Kept for the next start, when no renderer has said them yet. What is in them is the renderer's
     * business.
     */
    static String rendererLaunch = "";
    /** The renderer's arguments without frame generation (CAPABILITIES), empty before it said them. */
    private static volatile String launchWithoutFrameGeneration = "";

    /** What the renderer last said about itself (STATUS), -1 before it did. */
    private static volatile int status = -1;
    private static String lastWarning = "";

    static final int STATUS_RAY_TRACING_SUPPORTED = 1;
    static final int STATUS_RAY_TRACING_ALLOWED = 2;
    static final int STATUS_RAY_TRACING_ENABLED = 4;
    static final int STATUS_LUMEN = 8;
    static final int STATUS_MEGA_LIGHTS_ALLOWED = 16;

    /** About which share of the window's resolution the renderer draws at before it is scaled up (the upscaler's usual shares, or the resolution setting). */
    static float renderScale() {
        if (upscaler.isEmpty()) {
            return resolutionQuality / 100.0f;
        }
        return switch (upscalerMode) {
            case "UltraQualityPlus" -> 0.83f;
            case "UltraQuality" -> 0.77f;
            case "Quality" -> 0.667f;
            case "Balanced" -> 0.58f;
            case "Performance" -> 0.5f;
            case "UltraPerformance" -> 0.333f;
            default -> 1.0f;
        };
    }

    /** A choice the renderer offers: an id that is kept and translated (upscalerMode.<id>), and the name to show without a translation. */
    record Choice(String id, String name) {
    }

    /**
     * An upscaler the renderer can use here (CAPABILITIES): its quality modes, its frame generation multipliers (none when it cannot generate frames), and the renderer's
     * command line arguments that its frame generation needs. Then the renderer's id of the same upscaler with its own denoiser, empty when it has none, and whether that can be used
     * on this machine (the renderer names it only then).
     */
    record Upscaler(String id, String name, List<Choice> modes, List<Choice> frameGeneration, String frameGenerationLaunch, String denoised, boolean denoiserSupported) {
        Choice mode(String id) {
            return modes.stream().filter(m -> m.id().equals(id)).findFirst().orElse(null);
        }
    }

    /** The upscalers the renderer last said it can use, empty before it did: the menu then offers none. */
    private static volatile List<Upscaler> upscalers = List.of();

    /** A renderer has said what it can do here (upscalers is then its answer, also when it is empty). */
    private static volatile boolean capabilitiesKnown;

    static boolean capabilitiesKnown() {
        return capabilitiesKnown;
    }

    static final String FRAME_GENERATION_OFF = "Off";

    /** The upscalers with a denoiser of their own, and the renderer's id for each with it on: the renderer has two upscalers there, the menu one and a switch. */
    private static final Map<String, String> DENOISED = Map.of("dlss", "dlssrr", "metalfx", "metalfxdenoised");

    static {
        setDefaults();
    }

    private TmcgiSettings() {
    }

    /** A first install has the High preset (PRESETS, which does not exist yet when this runs from the static block). */
    private static void setDefaults() {
        cloudMode = 1;
        volumetricFog = true;
        sunIntensity = SUN_DEFAULT;
        highlightContrast = HIGHLIGHT_CONTRAST_DEFAULT;
        shadowContrast = SHADOW_CONTRAST_DEFAULT;
        exposureCompensation = EXPOSURE_DEFAULT;
        fogMode = FogWeather.MODE_REALISTIC;
        fogChance = 100;
        resolutionQuality = 50;
        viewDistanceQuality = 2;
        antiAliasingQuality = 1;
        shadowQuality = 2;
        globalIlluminationQuality = 2;
        reflectionQuality = 3;
        postProcessQuality = 2;
        textureQuality = 2;
        effectsQuality = 2;
        shadingQuality = 2;
        antiAliasingMethod = 4;
        upscaler = "";
        upscalerMode = "Quality";
        frameGeneration = FRAME_GENERATION_OFF;
        denoiser = false;
        lumen = true;
        megaLights = true;
        lightLimit = true;
        lightLimitCount = LIGHT_LIMIT_COUNT_DEFAULT;
        lightShadowCount = LIGHT_SHADOW_COUNT_DEFAULT;
        lightShadowDistance = LIGHT_SHADOW_DISTANCE_DEFAULT;
        motionBlur = true;
        translucentLight = TRANSLUCENT_LIGHT_HALF;
        dynamicLights = true;
        frameSync = FRAME_SYNC_HALF;
        blockLightIntensity = PRESET_BLOCK_LIGHT;
        hardwareRayTracing = true;
        ueWindow = false;
        rayTracingDistance = 2;
        rayLighting = RAY_LIGHTING_SURFACE_CACHE;
        bakeThreads = BAKE_THREADS_DEFAULT;
        farDistance = FAR_DISTANCE_DEFAULT;
        farThreads = FAR_THREADS_DEFAULT;
        farLightIntensity = FAR_LIGHT_DEFAULT;
        farPreload = false;
        farMode = FAR_MODE_OFF;
        lut = "";
        lutIntensity = LUT_INTENSITY_DEFAULT;
        statUnit = true;
        engineWarnings = true;
        bakingDebug = true;
        showFrameRate = true;
    }

    /** Every setting back to its default (the hardware ray tracing one takes effect when the renderer is restarted). */
    static void resetToDefaults() {
        setDefaults();
        changed();
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("tmcgi-ue-settings.properties");
    }

    static void load() {
        loaded = true;
        Properties p = new Properties();
        Path file = file();
        boolean known = Files.exists(file);
        if (known) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(in);
            } catch (IOException e) {
                TmcgiUeBridgeClient.LOGGER.warn("Cannot read {}: {}", file, e.toString());
            }
        }
        cloudMode = pick(p, "weather.cloudMode", cloudMode, CLOUD_MODES);
        volumetricFog = bool(p, "weather.volumetricFog", volumetricFog);
        sunIntensity = Math.max(SUN_MIN, Math.min(SUN_MAX, integer(p, "weather.sunIntensity", sunIntensity)));
        highlightContrast = Math.max(CONTRAST_MIN, Math.min(CONTRAST_MAX, integer(p, "weather.highlightContrast", highlightContrast)));
        shadowContrast = Math.max(CONTRAST_MIN, Math.min(CONTRAST_MAX, integer(p, "weather.shadowContrast", shadowContrast)));
        exposureCompensation = Math.max(EXPOSURE_MIN, Math.min(EXPOSURE_MAX, integer(p, "weather.exposureCompensation", exposureCompensation)));
        // weather.fogTrigger: the modes of the first fog build (weather.fogWeather, weather.fogMode) were numbered otherwise and are not read.
        fogMode = pick(p, "weather.fogTrigger", fogMode, FOG_MODES);
        fogChance = pick(p, "weather.fogChance", fogChance, FOG_CHANCES);
        translatorsOff = p.getProperty("api.translatorsOff", translatorsOff).trim();
        SceneQueryStore.INSTANCE.enabled = bool(p, "api.sceneQueries", true);
        sceneQueryBudget = Math.max(SCENE_QUERY_BUDGET_MIN, Math.min(SCENE_QUERY_BUDGET_MAX, integer(p, "api.sceneQueryBudget", SCENE_QUERY_BUDGET_DEFAULT)));
        resolutionQuality = Math.max(10, Math.min(100, integer(p, "render.resolutionQuality", resolutionQuality)));
        viewDistanceQuality = pick(p, "render.viewDistanceQuality", viewDistanceQuality, QUALITY_LEVELS);
        antiAliasingQuality = pick(p, "render.antiAliasingQuality", antiAliasingQuality, QUALITY_LEVELS);
        shadowQuality = pick(p, "render.shadowQuality", shadowQuality, QUALITY_LEVELS);
        globalIlluminationQuality = pick(p, "render.globalIlluminationQuality", globalIlluminationQuality, QUALITY_LEVELS);
        reflectionQuality = pick(p, "render.reflectionQuality", reflectionQuality, QUALITY_LEVELS);
        postProcessQuality = pick(p, "render.postProcessQuality", postProcessQuality, QUALITY_LEVELS);
        textureQuality = pick(p, "render.textureQuality", textureQuality, QUALITY_LEVELS);
        effectsQuality = pick(p, "render.effectsQuality", effectsQuality, QUALITY_LEVELS);
        shadingQuality = pick(p, "render.shadingQuality", shadingQuality, QUALITY_LEVELS);
        antiAliasingMethod = pick(p, "render.antiAliasingMethod", antiAliasingMethod, ANTI_ALIASING_METHODS);
        upscaler = p.getProperty("render.upscaler", upscaler).trim();
        upscalerMode = p.getProperty("render.upscalerMode", upscalerMode).trim();
        frameGeneration = p.getProperty("render.frameGeneration", frameGeneration).trim();
        denoiser = bool(p, "render.denoiser", denoiser);
        // Saved before the denoiser was a switch.
        DENOISED.forEach((plain, denoised) -> {
            if (upscaler.equals(denoised)) {
                upscaler = plain;
                denoiser = true;
            }
        });
        lumen = bool(p, "render.lumen", lumen);
        megaLights = bool(p, "render.megaLights", megaLights);
        lightLimit = bool(p, "render.lightLimit", lightLimit);
        lightLimitCount = pick(p, "render.lightLimitCount", lightLimitCount, LIGHT_LIMIT_COUNTS);
        lightShadowCount = Math.min(lightLimitCount, pick(p, "render.lightShadowCount", lightShadowCount, LIGHT_SHADOW_COUNTS));
        lightShadowDistance = pick(p, "render.lightShadowDistance", lightShadowDistance, LIGHT_SHADOW_DISTANCES);
        motionBlur = bool(p, "render.motionBlur", motionBlur);
        translucentLight = pick(p, "render.translucentLight", translucentLight, new int[] {TRANSLUCENT_LIGHT_OFF, TRANSLUCENT_LIGHT_HALF, TRANSLUCENT_LIGHT_FULL});
        dynamicLights = bool(p, "render.dynamicLights", dynamicLights);
        // render.waitForRenderer is what older versions kept (on: full).
        frameSync = Math.max(FRAME_SYNC_OFF, Math.min(FRAME_SYNC_FULL, integer(p, "render.frameSync",
            p.containsKey("render.waitForRenderer") ? (bool(p, "render.waitForRenderer", true) ? FRAME_SYNC_FULL : FRAME_SYNC_OFF) : frameSync)));
        blockLightIntensity = Math.max(BLOCK_LIGHT_MIN, Math.min(BLOCK_LIGHT_MAX, integer(p, "render.blockLightIntensity", blockLightIntensity)));
        hardwareRayTracing = bool(p, "render.hardwareRayTracing", hardwareRayTracing);
        ueWindow = bool(p, "render.ueWindow", ueWindow);
        rendererLaunch = p.getProperty("render.rendererLaunch", rendererLaunch).trim();
        rayTracingDistance = pick(p, "render.rayTracingDistance", rayTracingDistance, RAY_TRACING_DISTANCES);
        rayLighting = pick(p, "render.rayLighting", rayLighting, RAY_LIGHTING_MODES);
        bakeThreads = Math.max(BAKE_THREADS_MIN, Math.min(BAKE_THREADS_MAX, integer(p, "render.bakeThreads", bakeThreads)));
        farDistance = Math.max(FAR_DISTANCE_FLOOR, Math.min(FAR_DISTANCE_MAX, integer(p, "far.distance", farDistance)));
        farThreads = Math.max(FAR_THREADS_MIN, Math.min(FAR_THREADS_MAX, integer(p, "far.threads", farThreads)));
        farLightIntensity = Math.max(FAR_LIGHT_MIN, Math.min(FAR_LIGHT_MAX, integer(p, "far.lightIntensity", farLightIntensity)));
        farPreload = bool(p, "far.preload", farPreload);
        farMode = pick(p, "far.mode", farMode, new int[] {FAR_MODE_OFF, FAR_MODE_DH, FAR_MODE_TMCGI});
        lut =p.getProperty("post.lut", lut).trim();
        lutIntensity = Math.max(0, Math.min(100, integer(p, "post.lutIntensity", lutIntensity)));
        statUnit = bool(p, "ue.statUnit", statUnit);
        engineWarnings = bool(p, "ue.engineWarnings", engineWarnings);
        bakingDebug = bool(p, "ue.bakingDebug", bakingDebug);
        showFrameRate = bool(p, "ue.showFrameRate", showFrameRate);
        // A file of an older version (no version: from before they were kept) is brought up to date; save() below writes the current one, so this happens once.
        int version = integer(p, SETTINGS_VERSION_KEY, 0);
        if (version < 1) {
            // The light count limit became on by default: older files have it off, the old default.
            lightLimit = true;
        }
        wizardVersion = integer(p, WIZARD_KEY, known ? WIZARD_UPGRADED : WIZARD_NEW);
        launchedWithRayTracing = hardwareRayTracing;
        save();
    }

    private static int integer(Properties p, String key, int fallback) {
        try {
            return Integer.parseInt(p.getProperty(key, Integer.toString(fallback)).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int pick(Properties p, String key, int fallback, int[] allowed) {
        int value = integer(p, key, fallback);
        for (int candidate : allowed) {
            if (candidate == value) {
                return value;
            }
        }
        return fallback;
    }

    private static boolean bool(Properties p, String key, boolean fallback) {
        return Boolean.parseBoolean(p.getProperty(key, Boolean.toString(fallback)).trim());
    }

    /** The settings as the renderer gets them, for the performance recording's diagnostics. */
    static Map<String, String> describe() {
        return values();
    }

    private static Map<String, String> values() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("weather.cloudMode", Integer.toString(cloudMode));
        m.put("weather.volumetricFog", Boolean.toString(volumetricFog));
        m.put("weather.sunIntensity", Integer.toString(sunIntensity));
        m.put("weather.highlightContrast", Integer.toString(highlightContrast));
        m.put("weather.shadowContrast", Integer.toString(shadowContrast));
        m.put("weather.exposureCompensation", Integer.toString(exposureCompensation));
        m.put("weather.fogTrigger", Integer.toString(fogMode));
        m.put("weather.fogChance", Integer.toString(fogChance));
        m.put("api.translatorsOff", translatorsOff);
        m.put("api.sceneQueries", Boolean.toString(SceneQueryStore.INSTANCE.enabled));
        m.put("api.sceneQueryBudget", Integer.toString(sceneQueryBudget));
        m.put("render.resolutionQuality", Integer.toString(resolutionQuality));
        m.put("render.viewDistanceQuality", Integer.toString(viewDistanceQuality));
        m.put("render.antiAliasingQuality", Integer.toString(antiAliasingQuality));
        m.put("render.shadowQuality", Integer.toString(shadowQuality));
        m.put("render.globalIlluminationQuality", Integer.toString(globalIlluminationQuality));
        m.put("render.reflectionQuality", Integer.toString(reflectionQuality));
        m.put("render.postProcessQuality", Integer.toString(postProcessQuality));
        m.put("render.textureQuality", Integer.toString(textureQuality));
        m.put("render.effectsQuality", Integer.toString(effectsQuality));
        m.put("render.shadingQuality", Integer.toString(shadingQuality));
        m.put("render.antiAliasingMethod", Integer.toString(antiAliasingMethod));
        m.put("render.upscaler", upscaler);
        m.put("render.upscalerMode", upscalerMode);
        m.put("render.frameGeneration", frameGeneration);
        m.put("render.denoiser", Boolean.toString(denoiser));
        m.put("render.lumen", Boolean.toString(lumen));
        m.put("render.megaLights", Boolean.toString(megaLights));
        m.put("render.lightLimit", Boolean.toString(lightLimit));
        m.put(SETTINGS_VERSION_KEY, Integer.toString(SETTINGS_VERSION));
        m.put(WIZARD_KEY, Integer.toString(wizardVersion));
        m.put("render.lightLimitCount", Integer.toString(lightLimitCount));
        m.put("render.lightShadowCount", Integer.toString(lightShadowCount));
        m.put("render.lightShadowDistance", Integer.toString(lightShadowDistance));
        m.put("render.motionBlur", Boolean.toString(motionBlur));
        m.put("render.translucentLight", Integer.toString(translucentLight));
        m.put("render.dynamicLights", Boolean.toString(dynamicLights));
        m.put("render.frameSync", Integer.toString(frameSync));
        m.put("render.blockLightIntensity", Integer.toString(blockLightIntensity));
        m.put("render.hardwareRayTracing", Boolean.toString(hardwareRayTracing));
        m.put("render.ueWindow", Boolean.toString(ueWindow));
        m.put("render.rendererLaunch", rendererLaunch);
        m.put("render.rayTracingDistance", Integer.toString(rayTracingDistance));
        m.put("render.rayLighting", Integer.toString(rayLighting));
        m.put("render.bakeThreads", Integer.toString(bakeThreads));
        m.put("far.distance", Integer.toString(farDistance));
        m.put("far.threads", Integer.toString(farThreads));
        m.put("far.lightIntensity", Integer.toString(farLightIntensity));
        m.put("far.preload", Boolean.toString(farPreload));
        m.put("far.mode", Integer.toString(farMode));
        m.put("post.lut", lut);
        m.put("post.lutIntensity", Integer.toString(lutIntensity));
        m.put("ue.statUnit", Boolean.toString(statUnit));
        m.put("ue.engineWarnings", Boolean.toString(engineWarnings));
        m.put("ue.bakingDebug", Boolean.toString(bakingDebug));
        m.put("ue.showFrameRate", Boolean.toString(showFrameRate));
        return m;
    }

    private static void save() {
        Properties p = new Properties();
        values().forEach(p::setProperty);
        try (OutputStream out = Files.newOutputStream(file())) {
            p.store(out, "TMCGI renderer settings (the TMCGI page in Minecraft's options)");
        } catch (IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot write {}: {}", file(), e.toString());
        }
    }

    /** The SETTINGS frame with every setting that the renderer applies while it runs (not those it takes when it starts: ray tracing, its window, its command line). */
    static byte[] frame() {
        Map<String, String> m = values();
        m.remove(WIZARD_KEY);
        m.remove("render.hardwareRayTracing");
        m.remove("render.ueWindow");
        m.remove("render.rendererLaunch");
        // Fog weather is Minecraft's business: the renderer gets its result with the weather.
        m.remove("weather.fogTrigger");
        m.remove("weather.fogChance");
        m.remove("api.translatorsOff");
        m.put("render.upscaler", rendererUpscaler());
        m.remove("render.denoiser");
        m.put("render.frameGeneration", effectiveFrameGeneration());
        m.put("render.rayLighting", Integer.toString(effectiveRayLighting()));
        m.put("render.softwareMegaLights", Boolean.toString(usesSoftwareMegaLights()));
        // The renderer waits for each pose in both full and half; how many frames its GPU may be behind follows render.frameSync.
        m.remove("render.frameSync");
        m.put("render.waitForRenderer", Boolean.toString(effectiveFrameSync() != FRAME_SYNC_OFF));
        m.put("render.frameSync", Integer.toString(effectiveFrameSync()));
        return BridgeProtocol.settings(m);
    }

    /**
     * The frame sync used now. The same in both windows (what it ties together differs, see frameSync): in the renderer's window the renderer waits for each of
     * Minecraft's poses and Minecraft for the renderer's game thread, so neither draws frames the other cannot use, and Minecraft does not run at hundreds of frames a
     * second beside a renderer at sixty.
     */
    static int effectiveFrameSync() {
        return frameSync;
    }

    /**
     * The frame generation used now: frameGeneration in the renderer's own window, Off in Minecraft's (the vendors put the generated frames in when the renderer's
     * swap chain presents, and Minecraft's window shows the picture from before that).
     */
    static String effectiveFrameGeneration() {
        return ueWindow ? frameGeneration : FRAME_GENERATION_OFF;
    }

    /** Settings changed in the screens that the renderer has not been told yet. */
    private static boolean pending;

    /** A setting was changed in the screens: keep it. The renderer is told when the TMCGI page is left (see apply), not on every click: switching things quickly crashed it. */
    static void changed() {
        save();
        pending = true;
    }

    /**
     * The renderer's window needs Minecraft in borderless fullscreen (RendererWindow.borderlessFullscreen): without it the game is played in Minecraft's window. Kept,
     * without the restart that leaving the TMCGI page makes (the caller starts the renderer as it needs).
     */
    /**
     * 1.21.11 PORT: whether the game is played in the renderer's window, for Minecraft's window (BorderlessWindowMixin: its fullscreen is borderless then, exclusive
     * otherwise), which is made before the mod's client entrypoint may have read the file.
     */
    public static boolean ueWindowSetting() {
        if (!loaded) {
            load();
        }
        return ueWindow;
    }

    static void fallBackToMinecraftWindow() {
        ueWindow = false;
        save();
    }

    /** A setting that only Minecraft uses (fog weather): kept, nothing to tell the renderer. */
    static void changedLocal() {
        save();
    }

    /** A setting of the Unreal Engine page: kept, and told to the running renderer now (it needs no restart). */
    static void changedLive() {
        save();
        TmcgiUeBridgeClient.sendSettings(frame());
    }

    /** Told to the running renderer now, not kept yet: a picture filter tried out in its picker (the file is written when the choice is made, changedLive). */
    static void previewLive() {
        TmcgiUeBridgeClient.sendSettings(frame());
    }

    /** A picture filter the renderer offers (LUTS): its id (what post.lut holds), its group (the folder it is in, such as Colorama/Dark) and its name. */
    record Lut(String id, String group, String name) {
    }

    /** The picture filters the renderer last said it has, in its order; empty before it did. */
    private static volatile List<Lut> luts = List.of();

    static List<Lut> luts() {
        return luts;
    }

    /** The LUTS frame (see BridgeProtocol.LUTS), on the connection's reader thread. */
    static void onLuts(java.nio.ByteBuffer buffer) {
        int count = buffer.getInt();
        if (count < 0 || count > 4096) {
            throw new IllegalArgumentException("picture filters: " + count);
        }
        List<Lut> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            out.add(new Lut(readString(buffer), readString(buffer), readString(buffer)));
        }
        luts = List.copyOf(out);
    }

    /**
     * The TMCGI page was left. Whatever changed, the renderer is restarted: it takes the settings with its new connection (the frame that goes out first), when nothing is
     * loaded yet. Changing them in a running renderer gave odd results.
     */
    static void apply() {
        if (pending) {
            pending = false;
            Minecraft minecraft = Minecraft.getInstance();
            boolean restarted = RendererLauncher.restart();
            if (minecraft.gui != null) {
                minecraft.gui.getChat().addMessage(TmcgiSettingsScreen.t(restarted ? "chat.settingsRestart" : "chat.settingsManual"));
            }
            if (restarted) {
                // What the old renderer said no longer counts: the new one answers when it is connected.
                return;
            }
        }
        checkWarnings();
    }

    /** The selected resource packs changed: the renderer is restarted to get the new textures (it takes them once per connection). */
    static void resourcePacksChanged() {
        Minecraft minecraft = Minecraft.getInstance();
        boolean restarted = RendererLauncher.restart();
        if (minecraft.gui != null) {
            minecraft.gui.getChat().addMessage(TmcgiSettingsScreen.t(restarted ? "chat.packsRestart" : "chat.packsManual"));
        }
    }

    /** A new connection to the renderer: it has to be told everything again, and may be warned about again. */
    static void onConnected() {
        status = -1;
        lastWarning = "";
        // The frame that goes out with a new connection has everything.
        pending = false;
    }

    static List<Upscaler> upscalers() {
        return upscalers;
    }

    /** The chosen upscaler, when the renderer can use it; null for none. */
    static Upscaler activeUpscaler() {
        return upscalers.stream().filter(u -> u.id().equals(upscaler)).findFirst().orElse(null);
    }

    /** The renderer's id for the chosen upscaler: the one with the denoiser when that is on and can be used (or the renderer has not said yet what it can use). */
    static String rendererUpscaler() {
        Upscaler chosen = activeUpscaler();
        boolean usable = chosen != null ? chosen.denoiserSupported() : upscalers.isEmpty();
        return denoiser && usable ? DENOISED.getOrDefault(upscaler, upscaler) : upscaler;
    }

    /** Chooses an upscaler (null for none: antiAliasingMethod again), keeping its mode and frame generation to ones it has. */
    static void chooseUpscaler(Upscaler chosen) {
        upscaler = chosen == null ? "" : chosen.id();
        if (chosen != null) {
            // The upscalers take the place of the temporal upscaler of TSR.
            antiAliasingMethod = 4;
            if (chosen.mode(upscalerMode) == null) {
                Choice quality = chosen.mode("Quality");
                upscalerMode = (quality != null ? quality : chosen.modes().get(0)).id();
            }
        }
        if (chosen == null || chosen.frameGeneration().stream().noneMatch(f -> f.id().equals(frameGeneration))) {
            frameGeneration = FRAME_GENERATION_OFF;
        }
    }

    /** What the renderer can do here (CAPABILITIES): its upscalers, and its command line arguments without frame generation. */
    record Capabilities(List<Upscaler> upscalers, String launchWithoutFrameGeneration) {
    }

    /** The CAPABILITIES frame (see BridgeProtocol.CAPABILITIES). A renderer that says no command line arguments (an older one) needs none. */
    static Capabilities readCapabilities(java.nio.ByteBuffer buffer) {
        int count = buffer.getInt();
        if (count < 0 || count > 64) {
            throw new IllegalArgumentException("upscalers: " + count);
        }
        List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<List<Choice>> modes = new ArrayList<>();
        List<List<Choice>> frames = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(readString(buffer));
            names.add(readString(buffer));
            modes.add(readChoices(buffer));
            frames.add(readChoices(buffer));
        }
        boolean launch = buffer.hasRemaining();
        String without = launch ? readString(buffer) : "";
        List<Upscaler> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String arguments = launch ? readString(buffer) : "";
            if (DENOISED.containsValue(ids.get(i))) {
                continue; // the switch of the upscaler it belongs to
            }
            String denoised = DENOISED.getOrDefault(ids.get(i), "");
            out.add(new Upscaler(ids.get(i), names.get(i), modes.get(i), frames.get(i), arguments, denoised, ids.contains(denoised)));
        }
        return new Capabilities(List.copyOf(out), without);
    }

    /** The renderer's command line arguments for the choice as it is now: those of the chosen frame generation, or those without. */
    static String launchArguments() {
        Upscaler chosen = activeUpscaler();
        String used = effectiveFrameGeneration();
        if (chosen != null && chosen.frameGeneration().stream().anyMatch(f -> f.id().equals(used) && !f.id().equals(FRAME_GENERATION_OFF))) {
            return chosen.frameGenerationLaunch();
        }
        return launchWithoutFrameGeneration;
    }

    private static final String UDS_SET = "-TMCGIUdsSet=";

    /**
     * The sky's variables for the renderer's command line: the sun's brightness (for the first frames, and for renderers up to 0.3.1, which do not take it while they
     * run). The renderer reads only the first -TMCGIUdsSet there is, so the one of the player's own arguments (renderer.arguments) is put into this one, after the sun:
     * what it sets counts, except for the sun, which a later renderer is told again with the settings.
     */
    static String udsArgument(String ownArguments) {
        StringBuilder out = new StringBuilder(UDS_SET).append("SunLightIntensity=").append(sunIntensity);
        for (String argument : ownArguments.split("\\s+")) {
            if (isUdsArgument(argument)) {
                out.append(';').append(argument.substring(UDS_SET.length()).replace("\"", ""));
            }
        }
        return out.toString();
    }

    /**
     * The contrast of the highlights and the shadows for the command line of renderers up to 0.3.1 (Unreal's local exposure), and for the first frames of later ones, which
     * get it with the settings. Only a Development renderer reads it: a Shipping one ignores -ini on every platform (ALLOW_INI_OVERRIDE_FROM_COMMANDLINE).
     */
    static List<String> exposureArguments() {
        String setting = "-ini:Engine:[SystemSettings]:r.DefaultFeature.LocalExposure.";
        return List.of(setting + "HighlightContrastScale=" + hundredths(highlightContrast), setting + "ShadowContrastScale=" + hundredths(shadowContrast));
    }

    /** 20 as "0.20". */
    static String hundredths(int value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value / 100.0);
    }

    /** 5 as "+0.5", -12 as "-1.2", 0 as "0.0". */
    static String signedTenths(int value) {
        return String.format(java.util.Locale.ROOT, value == 0 ? "%.1f" : "%+.1f", value / 10.0);
    }

    static boolean isUdsArgument(String argument) {
        return argument.regionMatches(true, 0, UDS_SET, 0, UDS_SET.length());
    }

    /** The arguments to start the renderer with: the choice's, or before a renderer said what they are, the ones kept from the last time. Kept for the next time. */
    static String argumentsForLaunch() {
        if (!upscalers.isEmpty()) {
            String arguments = launchArguments();
            if (!arguments.equals(rendererLaunch)) {
                rendererLaunch = arguments;
                save();
            }
        }
        return rendererLaunch;
    }


    private static List<Choice> readChoices(java.nio.ByteBuffer buffer) {
        int count = buffer.getInt();
        if (count < 0 || count > 64) {
            throw new IllegalArgumentException("choices: " + count);
        }
        List<Choice> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add(new Choice(readString(buffer), readString(buffer)));
        }
        return List.copyOf(out);
    }

    private static String readString(java.nio.ByteBuffer buffer) {
        int length = buffer.getInt();
        if (length < 0 || length > buffer.remaining()) {
            throw new IllegalArgumentException("string: " + length);
        }
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * The renderer's CAPABILITIES frame, on the connection's reader thread. A chosen upscaler, mode or frame generation it cannot use (another machine, another graphics
     * card) is let go of: the renderer has already left it off, and the menu shows what it does.
     */
    static void onCapabilities(Capabilities capabilities) {
        Minecraft.getInstance().execute(() -> {
            String told = rendererUpscaler();
            upscalers = capabilities.upscalers();
            capabilitiesKnown = true;
            launchWithoutFrameGeneration = capabilities.launchWithoutFrameGeneration();
            String before = upscaler + "/" + upscalerMode + "/" + frameGeneration;
            if (!upscaler.isEmpty()) {
                Upscaler chosen = activeUpscaler();
                if (chosen == null) {
                    TmcgiUeBridgeClient.LOGGER.info("The upscaler {} cannot be used with this renderer: none is chosen now", upscaler);
                }
                chooseUpscaler(chosen);
            }
            if (!before.equals(upscaler + "/" + upscalerMode + "/" + frameGeneration)) {
                save();
            }
            // Told before it was known that the denoiser cannot be used here: the plain one then.
            if (activeUpscaler() != null && !told.equals(rendererUpscaler())) {
                TmcgiUeBridgeClient.sendSettings(frame());
            }
        });
    }

    static int status() {
        return status;
    }

    /** The renderer's STATUS frame, on the connection's reader thread. */
    static void onStatus(int flags) {
        status = flags;
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(TmcgiSettings::checkWarnings);
    }

    /** The lighting and reflections mode the renderer uses: the player's choice with hardware ray tracing, else the surface cache (hit lighting needs the hardware ray tracing). */
    static int effectiveRayLighting() {
        return hardwareRayTracing && launchedWithRayTracing ? rayLighting : RAY_LIGHTING_SURFACE_CACHE;
    }

    /** MegaLights is on, the player has turned hardware ray tracing off and Lumen is on: MegaLights traces the distance fields too. */
    static boolean usesSoftwareMegaLights() {
        return megaLights && lumen && !hardwareRayTracing;
    }

    /**
     * Red lines in the chat when hardware ray tracing was asked for and is not on in the renderer (the system or the hardware may not support it), and, when MegaLights is
     * switched on, that it cannot work without it. Each text is said once for a connection.
     */
    static void checkWarnings() {
        int flags = status;
        if (flags < 0) {
            return;
        }
        boolean rayTracing = (flags & STATUS_RAY_TRACING_ENABLED) != 0;
        // Keys of TmcgiSettingsScreen.t.
        List<String> lines = new ArrayList<>();
        if (hardwareRayTracing && launchedWithRayTracing && !rayTracing) {
            lines.add("chat.noRayTracing");
        }
        boolean softwareMegaLights = usesSoftwareMegaLights();
        if (softwareMegaLights) {
            lines.add("chat.softwareMegaLights");
        } else if (megaLights && !rayTracing) {
            lines.add("chat.noMegaLights");
        }
        String text = String.join("\n", lines);
        if (text.equals(lastWarning)) {
            return;
        }
        lastWarning = text;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui == null) {
            return;
        }
        for (String line : lines) {
            minecraft.gui.getChat().addMessage(TmcgiSettingsScreen.t(line).withStyle(line.equals("chat.softwareMegaLights") ? ChatFormatting.YELLOW : ChatFormatting.RED));
        }
    }

    // Presets: the quality level of each group, the resolution, the anti aliasing, the clouds, the volumetric fog, Lumen, MegaLights and the colour of light through glass. All of them set the block lights' intensity
    // (PRESET_BLOCK_LIGHT), which the player can then change without leaving the preset. Hardware ray tracing is not part of them: it needs the renderer to be restarted.
    private static final int[][] PRESETS = {
        // view distance, anti aliasing, shadow, global illumination, reflection, post process, texture, effects, shading, resolution, anti aliasing method, cloud mode,
        // volumetric fog, Lumen, MegaLights (1 or 0), translucent light
        {0, 0, 0, 0, 0, 0, 0, 0, 0, 50, 4, 0, 0, 0, 0, TRANSLUCENT_LIGHT_OFF},
        {1, 1, 1, 1, 1, 1, 1, 1, 1, 50, 4, 1, 1, 1, 1, TRANSLUCENT_LIGHT_OFF},
        // High: global illumination High (2), not Epic (3).
        {2, 1, 2, 2, 3, 2, 2, 2, 2, 50, 4, 1, 1, 1, 1, TRANSLUCENT_LIGHT_HALF},
        {3, 3, 3, 3, 3, 3, 3, 3, 3, 50, 4, 2, 1, 1, 1, TRANSLUCENT_LIGHT_FULL},
    };
    private static final int PRESET_HIGH = 2;

    static void applyPreset(int index) {
        int[] preset = PRESETS[index];
        viewDistanceQuality = preset[0];
        antiAliasingQuality = preset[1];
        shadowQuality = preset[2];
        globalIlluminationQuality = preset[3];
        reflectionQuality = preset[4];
        postProcessQuality = preset[5];
        textureQuality = preset[6];
        effectsQuality = preset[7];
        shadingQuality = preset[8];
        resolutionQuality = preset[9];
        antiAliasingMethod = preset[10];
        chooseUpscaler(null);
        cloudMode = preset[11];
        volumetricFog = preset[12] != 0;
        lumen = preset[13] != 0;
        megaLights = preset[14] != 0;
        translucentLight = preset[15];
        blockLightIntensity = PRESET_BLOCK_LIGHT;
        if (index == PRESET_HIGH) {
            frameSync = FRAME_SYNC_HALF;
            lightLimit = true;
            motionBlur = true;
            dynamicLights = true;
            rayTracingDistance = 2;
        }
        changed();
    }

    /** The preset that the settings are exactly, or -1 (custom). */
    static int currentPreset() {
        return upscaler.isEmpty() ? presetBesideUpscaler() : -1;
    }

    /** The preset that the settings are with any upscaler or none, or -1: the setup wizard has a page of its own for the upscaler. */
    private static int presetBesideUpscaler() {
        for (int i = 0; i < PRESETS.length; i++) {
            int[] preset = PRESETS[i];
            if (viewDistanceQuality == preset[0] && antiAliasingQuality == preset[1] && shadowQuality == preset[2] && globalIlluminationQuality == preset[3]
                && reflectionQuality == preset[4] && postProcessQuality == preset[5] && textureQuality == preset[6] && effectsQuality == preset[7]
                && shadingQuality == preset[8] && resolutionQuality == preset[9] && antiAliasingMethod == preset[10] && cloudMode == preset[11]
                && volumetricFog == (preset[12] != 0) && lumen == (preset[13] != 0) && megaLights == (preset[14] != 0) && translucentLight == preset[15]) {
                return i;
            }
        }
        return -1;
    }

    // The setup wizard (TmcgiWizard).

    static boolean wizardDone() {
        return wizardVersion >= WIZARD_VERSION;
    }

    /** The settings are those of a first install, never gone through. */
    static boolean wizardNew() {
        return wizardVersion == WIZARD_NEW;
    }

    static WizardModel.Preset wizardPreset(int index) {
        int[] preset = PRESETS[index];
        return new WizardModel.Preset(preset[13] != 0, preset[14] != 0, preset[11], preset[12] != 0, preset[15]);
    }

    /** The settings as the wizard starts with them, without Minecraft's own (the render distance). */
    static WizardModel.Choices wizardChoices() {
        WizardModel.Choices c = new WizardModel.Choices();
        c.ueWindow = ueWindow;
        c.frameSync = frameSync;
        c.preset = presetBesideUpscaler();
        c.customLumen = lumen;
        c.rayTracing = hardwareRayTracing;
        c.rayLighting = rayLighting;
        c.upscaler = upscaler;
        c.upscalerMode = upscalerMode;
        c.denoiser = denoiser;
        c.frameGeneration = frameGeneration;
        c.bakeThreads = bakeThreads;
        c.farMode = farMode;
        c.farDistance = farDistance;
        c.farThreads = farThreads;
        return c;
    }

    /**
     * Keeps what the player chose in the wizard, which is then done. known: the renderer has said what it can do, so the upscaler was chosen from what works here; without
     * it, the one from before stays. True when the renderer has to be started again (the caller does, once).
     */
    static boolean finishWizard(WizardModel.Choices c, boolean known) {
        Map<String, String> before = values();
        if (c.preset >= 0 && c.preset != presetBesideUpscaler()) {
            applyPreset(c.preset);
        }
        frameSync = c.frameSync;
        ueWindow = c.ueWindow;
        hardwareRayTracing = c.rayTracing;
        rayLighting = c.rayLighting;
        upscaler = c.upscaler;
        upscalerMode = c.upscalerMode;
        denoiser = c.denoiser;
        frameGeneration = c.frameGeneration;
        if (known) {
            // Sets what goes with it, and none for one that does not work here.
            chooseUpscaler(activeUpscaler());
        } else if (!upscaler.isEmpty()) {
            antiAliasingMethod = 4;
        }
        bakeThreads = c.bakeThreads;
        farMode = c.farMode;
        farDistance = c.farDistance;
        farThreads = c.farThreads;
        boolean restart = pending || !before.equals(values());
        pending = false;
        wizardVersion = WIZARD_VERSION;
        save();
        return restart;
    }
}
