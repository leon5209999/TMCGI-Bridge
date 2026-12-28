package dev.leon.tmcgiue.ui;

import java.nio.file.Path;
import java.util.List;

/** What the setup wizard (WizardView) knows of the game, the settings and the renderer, and what it does with the player's choices in the end. */
public interface WizardModel {
    /** The renderer has not said yet what it can do here. */
    int LINK_WAITING = 0;
    int LINK_READY = 1;
    /** It is not there, or did not answer: the wizard goes on without it. */
    int LINK_FAILED = 2;

    int SYNC_OFF = 0, SYNC_HALF = 1, SYNC_FULL = 2;
    int LIGHT_SURFACE_CACHE = 0, LIGHT_ALL = 1, LIGHT_REFLECTIONS = 2;
    int FAR_OFF = 0, FAR_DH = 1, FAR_TMCGI = 2;
    String FRAME_GENERATION_OFF = "Off";

    /** A quality mode or a frame generation multiplier: its id, and the renderer's name for one the wizard has no text for. */
    record Mode(String id, String name) {
    }

    record Upscaler(String id, String name, List<Mode> modes, List<Mode> frameGeneration, boolean hasDenoiser, boolean denoiserSupported) {
    }

    /** What the table of the presets shows. clouds: 0 background, 1 performance, 2 quality; translucentLight: 0 off, 1 half, 2 full resolution. */
    record Preset(boolean lumen, boolean megaLights, int clouds, boolean fog, int translucentLight) {
    }

    /** What the player chose. The view changes it, the model reads it in finish. */
    final class Choices {
        public boolean ueWindow;
        public int frameSync;
        /** 0 to 3, or -1: the settings are not any of the presets, and stay as they are. */
        public int preset;
        /** Lumen with preset -1. */
        public boolean customLumen;
        public boolean rayTracing;
        public int rayLighting;
        /** Empty for none. */
        public String upscaler = "";
        public String upscalerMode = "Quality";
        public boolean denoiser;
        public String frameGeneration = FRAME_GENERATION_OFF;
        public int renderDistance;
        public int bakeThreads;
        public int farMode;
        public int farDistance;
        public int farThreads;
    }

    /** What finish did. */
    enum Finish {
        /** Everything is kept, nothing to wait for. */
        DONE,
        /** The renderer starts again with the settings (see restarted). */
        RESTARTING,
        /** The settings are kept, but the renderer was not started by the mod (or is not there): they count when it starts the next time. */
        MANUAL
    }

    /** What the wizard starts with: the settings as they are, or for a new player the recommended ones. */
    Choices initial();

    /** The wizard came by itself and has to be gone through; false when the player opened it again. */
    boolean required();

    /** The player has settings from before the wizard. */
    boolean upgraded();

    int link();

    /** False once the renderer has said that the graphics card cannot trace rays in hardware. */
    boolean rayTracingSupported();

    /** The upscalers that work here, in the renderer's order. */
    List<Upscaler> upscalers();

    /** The upscaler to recommend (the one made for the graphics card, where there is one), empty for none. */
    String recommendedUpscaler();

    Preset preset(int index);

    boolean distantHorizons();

    /** Minecraft goes into borderless fullscreen by itself for the renderer's window (the ports for 1.20 and 1.21); otherwise finish turns it on. */
    boolean automaticBorderless();

    /** False when the renderer's window cannot be used in this run of the game: Minecraft started in exclusive fullscreen and cannot leave it (26.2). */
    boolean ueWindowAvailable();

    int maxRenderDistance();

    int maxFarDistance();

    int maxFarThreads();

    int minBakeThreads();

    int maxBakeThreads();

    String bridgeVersion();

    String minecraftVersion();

    /** Null while it is not known. */
    String rendererVersion();

    int apiVersion();

    /** The folder of the performance recordings, made when there is none yet. */
    Path recordings();

    Finish finish(Choices choices);

    /** After RESTARTING: the new renderer is connected, or did not come. */
    boolean restarted();

    /** The pages cannot be drawn on this machine: the wizard closes itself after this, so that the player is not kept from the game. */
    void failed(Throwable error);
}
