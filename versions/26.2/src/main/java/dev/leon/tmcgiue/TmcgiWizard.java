package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeConnection;
import dev.leon.tmcgiue.ui.WizardModel;
import dev.leon.tmcgiue.ui.WizardView;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The setup wizard (ui.WizardView) in the game: it comes by itself over the title screen until it was gone through once (TmcgiSettings.wizardVersion), and again from the
 * TMCGI page. This class tells it the settings and what the renderer can do, and keeps the player's choices at its end, with one restart of the renderer.
 */
final class TmcgiWizard implements WizardModel {
    /** How long the wizard waits for a renderer that says nothing, before it goes on without it. */
    private static final long LINK_WAIT_NANOS = 90_000_000_000L;
    /** How long the wizard stays open at its end for the renderer to come back. */
    private static final long RESTART_WAIT_NANOS = 60_000_000_000L;

    private static final Pattern ARC = Pattern.compile("\\bintel\\b.*\\barc\\b", Pattern.CASE_INSENSITIVE);

    /** The wizard came by itself in this run of the game: not again, however it was left. */
    private static boolean shown;

    private final boolean required;
    private final long opened = System.nanoTime();
    private int epochBefore;
    private long restarted;

    private TmcgiWizard(boolean required) {
        this.required = required;
    }

    /** End of each client tick: opens the wizard over the title screen when it was not gone through yet. */
    static void tick(Minecraft client) {
        if (shown) {
            return;
        }
        if (TmcgiSettings.wizardDone()) {
            shown = true;
            return;
        }
        if (client.gui == null || client.gui.overlay() != null || !(client.gui.screen() instanceof TitleScreen)) {
            return;
        }
        shown = true;
        client.gui.setScreen(screen(client.gui.screen(), true));
    }

    /** The wizard's screen, going back to parent. */
    static Screen screen(Screen parent, boolean required) {
        return McUiScreen.open(parent, new WizardView(new TmcgiWizard(required)));
    }

    @Override
    public Choices initial() {
        Choices c = TmcgiSettings.wizardChoices();
        c.renderDistance = Minecraft.getInstance().options.renderDistance().get();
        if (TmcgiSettings.wizardNew()) {
            // A new player: the settings are the defaults, and these are what the wizard recommends beside them.
            c.farMode = FAR_TMCGI;
            c.renderDistance = 8;
        }
        return c;
    }

    @Override
    public boolean required() {
        return required;
    }

    @Override
    public boolean upgraded() {
        return required && !TmcgiSettings.wizardNew();
    }

    @Override
    public int link() {
        if (TmcgiSettings.capabilitiesKnown()) {
            return LINK_READY;
        }
        return RendererLauncher.hasProblem() || VersionNotice.mismatch || System.nanoTime() - opened > LINK_WAIT_NANOS ? LINK_FAILED : LINK_WAITING;
    }

    @Override
    public boolean rayTracingSupported() {
        // Without ray tracing asked for at its start the renderer says "not supported" on every card: that says nothing.
        int status = TmcgiSettings.status();
        return status < 0 || !TmcgiSettings.launchedWithRayTracing || (status & TmcgiSettings.STATUS_RAY_TRACING_SUPPORTED) != 0;
    }

    @Override
    public List<Upscaler> upscalers() {
        List<Upscaler> out = new ArrayList<>();
        for (TmcgiSettings.Upscaler upscaler : TmcgiSettings.upscalers()) {
            out.add(new Upscaler(upscaler.id(), upscaler.name(), modes(upscaler.modes()), modes(upscaler.frameGeneration()), !upscaler.denoised().isEmpty(), upscaler.denoiserSupported()));
        }
        return out;
    }

    private static List<Mode> modes(List<TmcgiSettings.Choice> choices) {
        return choices.stream().map(choice -> new Mode(choice.id(), choice.name())).toList();
    }

    @Override
    public String recommendedUpscaler() {
        // The renderer names the ones that only work on their maker's cards first (DLSS, MetalFX), then FSR and XeSS, which work on most: XeSS is made for Intel's Arc.
        List<TmcgiSettings.Upscaler> upscalers = TmcgiSettings.upscalers();
        if (upscalers.isEmpty()) {
            return "";
        }
        String first = upscalers.get(0).id();
        return first.equals("fsr") && upscalers.stream().anyMatch(upscaler -> upscaler.id().equals("xess")) && intelArc() ? "xess" : first;
    }

    /** Whether Minecraft draws on an Intel Arc graphics card, such as "Intel(R) Arc(TM) A770 Graphics". Render thread. */
    private static boolean intelArc() {
        String name = com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().name();
        return name != null && ARC.matcher(name).find();
    }

    @Override
    public Preset preset(int index) {
        return TmcgiSettings.wizardPreset(index);
    }

    @Override
    public boolean distantHorizons() {
        return FabricLoader.getInstance().isModLoaded("distanthorizons");
    }

    @Override
    public boolean automaticBorderless() {
        return false;
    }

    @Override
    public boolean ueWindowAvailable() {
        // 26.2 PORT: whether the fullscreen is exclusive is decided when the game starts (later versions change it at once).
        return !((dev.leon.tmcgiue.mixin.WindowAccessor) (Object) Minecraft.getInstance().getWindow()).tmcgiue$exclusiveFullscreen();
    }

    @Override
    public int maxRenderDistance() {
        // Minecraft's own limit (Options): 16 for a game with less than a gigabyte of memory.
        int limit = Runtime.getRuntime().maxMemory() >= 1_000_000_000L ? 32 : 16;
        return Math.max(limit, Minecraft.getInstance().options.renderDistance().get());
    }

    @Override
    public int maxFarDistance() {
        return TmcgiSettings.FAR_DISTANCE_MAX;
    }

    @Override
    public int maxFarThreads() {
        return TmcgiSettings.FAR_THREADS_MAX;
    }

    @Override
    public int minBakeThreads() {
        return TmcgiSettings.BAKE_THREADS_MIN;
    }

    @Override
    public int maxBakeThreads() {
        return TmcgiSettings.BAKE_THREADS_MAX;
    }

    private static String versionOf(String mod) {
        return FabricLoader.getInstance().getModContainer(mod).map(found -> found.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    @Override
    public String bridgeVersion() {
        return versionOf("tmcgi_ue_bridge");
    }

    @Override
    public String minecraftVersion() {
        return versionOf("minecraft");
    }

    @Override
    public String rendererVersion() {
        return VersionNotice.renderer;
    }

    @Override
    public int apiVersion() {
        return dev.leon.tmcgiue.api.TmcgiApi.VERSION;
    }

    @Override
    public Path recordings() {
        Path folder = Minecraft.getInstance().gameDirectory.toPath().resolve("tmcgi").resolve("perf").toAbsolutePath().normalize();
        try {
            return Files.createDirectories(folder);
        } catch (IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The folder of the performance recordings could not be made", e);
            return null;
        }
    }

    @Override
    public Finish finish(Choices c) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.renderDistance().get() != c.renderDistance) {
            minecraft.options.renderDistance().set(c.renderDistance);
        }
        if (c.ueWindow) {
            borderless(minecraft);
        }
        minecraft.options.save();
        if (!TmcgiSettings.finishWizard(c, link() == LINK_READY)) {
            return Finish.DONE;
        }
        BridgeConnection connection = TmcgiUeBridgeClient.connection();
        epochBefore = connection == null ? 0 : connection.epoch();
        restarted = System.nanoTime();
        return RendererLauncher.restart() ? Finish.RESTARTING : Finish.MANUAL;
    }

    /** The renderer's window lies over Minecraft's borderless fullscreen only (RendererWindow.borderlessFullscreen): the player chose it, so Minecraft goes there. */
    private static void borderless(Minecraft minecraft) {
        if (minecraft.options.exclusiveFullscreen().get()) {
            minecraft.options.exclusiveFullscreen().set(false);
        }
        if (!minecraft.options.fullscreen().get()) {
            minecraft.options.fullscreen().set(true);
        }
    }

    @Override
    public boolean restarted() {
        long waited = System.nanoTime() - restarted;
        BridgeConnection connection = TmcgiUeBridgeClient.connection();
        if (connection != null && connection.isConnected() && connection.epoch() != epochBefore && TmcgiSettings.status() >= 0) {
            return true;
        }
        // Not a problem from before the restart, which goes away when the new one starts.
        return waited > RESTART_WAIT_NANOS || waited > 5_000_000_000L && RendererLauncher.hasProblem();
    }

    @Override
    public void failed(Throwable error) {
        TmcgiUeBridgeClient.LOGGER.error("The setup wizard could not be shown; the settings stay as they are", error);
    }
}
