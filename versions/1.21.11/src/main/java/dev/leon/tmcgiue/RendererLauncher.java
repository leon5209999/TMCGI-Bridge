package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.Platform;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Starts a packaged Unreal Engine program that sits next to the mod's jar, and ends it with Minecraft.
 *
 * Install: put the packaged program (the folder or the .app that the Unreal packaging made) in the folder of the jar, or in a folder below it. The first one
 * that looks like a packaged Unreal program for this system is started (macOS: an .app with Contents/UE in it; Windows: an .exe with an Engine folder next to it;
 * one with "tmcgi" in its name first), or the one that renderer.path in the config names. It gets the switches it needs and the id of this process; it ends on
 * its own when that process is gone (so it also follows a Minecraft that is killed), and this ends it when the game stops. Nothing is started when no such
 * program is found, or when launch=false in the config (for the Unreal editor: a packaged renderer opened by hand ends at once, see TMCGIEarly). When the renderer
 * is not found, cannot be started or keeps ending on its own, the chat says so in red each time the player joins a world (tick); Minecraft still draws its world.
 */
final class RendererLauncher {
    private static final int MAX_DEPTH = 3;
    private static Process process;
    private static int restarts;
    private static Path lastExecutable;
    private static BridgeConfig lastConfig;

    /** What went wrong with the renderer, for the chat: a key of TmcgiSettingsScreen.t, or null. */
    private static volatile String problem;
    /** The renderer is not installed, did not start or ended for good. */
    static boolean hasProblem() {
        return problem != null;
    }

    /** The connection to a server (or the integrated one) that the problem was last said for: said again in the next world joined. */
    private static Object toldConnection;
    private static String toldProblem;

    private RendererLauncher() {
    }

    /** The frames went through a file before: what an earlier version left there goes, as far as it can. */
    private static void removeOldFrameFiles() {
        Path old = Platform.frameFile();
        try (Stream<Path> files = Files.list(old.getParent())) {
            files.filter(file -> {
                String name = file.getFileName().toString();
                return name.startsWith("tmcgi_frame") && name.endsWith(".bin");
            }).forEach(file -> {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException | RuntimeException e) {
                    TmcgiUeBridgeClient.LOGGER.info("An old frame file stays: {}", file);
                }
            });
        } catch (IOException | RuntimeException e) {
            TmcgiUeBridgeClient.LOGGER.info("The old frame files could not be listed", e);
        }
    }

    /** The renderer waiting for Minecraft's first resource load to end (startAfterLoading), and for how many client ticks it has been over. */
    private static BridgeConfig pendingStart;
    private static int ticksSinceLoaded;

    /** Client ticks between the end of the first resource load (its loading screen gone) and the start of the renderer. */
    private static final int START_DELAY_TICKS = 20;

    /**
     * Starts the renderer once Minecraft's first resource load is over (startWhenLoaded, each client tick). Started with the game, the renderer's first seconds (its
     * window, its shaders, 100 frames a second of nothing yet) fell on the moment Minecraft sends its texture atlases to the card: Minecraft's Vulkan then waited more
     * than 5 s for the card and ended the game ("5s timeout reached when waiting for VK semaphore", about 18 s after the start).
     */
    static void startAfterLoading(BridgeConfig config) {
        pendingStart = config;
        ticksSinceLoaded = 0;
    }

    static void startWhenLoaded(Minecraft client) {
        BridgeConfig config = pendingStart;
        if (config == null) {
            return;
        }
        if (client.gui == null || client.getOverlay() != null) {
            ticksSinceLoaded = 0;
            return;
        }
        if (++ticksSinceLoaded < START_DELAY_TICKS) {
            return;
        }
        pendingStart = null;
        TmcgiUeBridgeClient.LOGGER.info("Minecraft's resources are loaded: starting the TMCGI renderer");
        start(config);
    }

    static void start(BridgeConfig config) {
        removeOldFrameFiles();
        if (!config.launch) {
            return;
        }
        try {
            Path executable = find(config);
            if (executable == null) {
                TmcgiUeBridgeClient.LOGGER.warn("No packaged Unreal program next to the mod's jar (or at renderer.path): the TMCGI renderer is not installed");
                problem = "chat.rendererNotFound";
                return;
            }
            launch(executable, config);
            Runtime.getRuntime().addShutdownHook(new Thread(RendererLauncher::stop, "TMCGI-Renderer-Stop"));
        } catch (RuntimeException | IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The TMCGI renderer could not be started", e);
            problem = "chat.rendererStartFailed";
        }
    }

    /**
     * End of each client tick: while the renderer is missing or not running for one of the reasons above, says so in the chat, in red, once for each world the player
     * joins (a new connection, not each dimension). In Minecraft's language (the mod has English and Chinese).
     */
    static void tick(Minecraft client) {
        String told = notice;
        if (told != null && client.gui != null && client.level != null) {
            notice = null;
            client.gui.getChat().addMessage(TmcgiSettingsScreen.t(told).withStyle(ChatFormatting.YELLOW));
        }
        Object connection = client.getConnection();
        if (connection == null || client.level == null || client.gui == null) {
            if (connection == null) {
                toldConnection = null;
            }
            return;
        }
        String now = problem;
        if (now == null || (connection == toldConnection && now.equals(toldProblem))) {
            return;
        }
        toldConnection = connection;
        toldProblem = now;
        client.gui.getChat().addMessage(TmcgiSettingsScreen.t(now).withStyle(ChatFormatting.RED));
    }

    /**
     * Ends the renderer and starts it again, with the settings as they are now (the hardware ray tracing one is taken at the start). On a thread of its own, the old one is
     * gone before the new one starts: never two. False when this did not start the renderer.
     */
    static boolean restart() {
        Path executable;
        BridgeConfig config;
        synchronized (RendererLauncher.class) {
            executable = lastExecutable;
            config = lastConfig;
        }
        if (executable == null || config == null) {
            return false;
        }
        Thread thread = new Thread(() -> {
            stop();
            try {
                launch(executable, config);
            } catch (IOException e) {
                TmcgiUeBridgeClient.LOGGER.warn("The TMCGI renderer could not be started again", e);
                problem = "chat.rendererStartFailed";
            }
        }, "TMCGI-Renderer-Restart");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    /** Ends the renderer: asks it to, and after a few seconds makes it. */
    static synchronized void stop() {
        Process running = process;
        process = null;
        if (running == null || !running.isAlive()) {
            return;
        }
        running.destroy();
        try {
            if (!running.waitFor(4, TimeUnit.SECONDS)) {
                running.destroyForcibly();
            }
        } catch (InterruptedException e) {
            running.destroyForcibly();
            Thread.currentThread().interrupt();
        }
        FrameShare.forgetName();
        TmcgiUeBridgeClient.LOGGER.info("The TMCGI renderer was ended");
    }

    /** The renderer running now was started in its own window, an overlay over Minecraft's (TmcgiSettings.ueWindow when it started). */
    private static volatile boolean launchedOverlay;
    /** Said once in the chat when there is a world (tick): why the game went back to Minecraft's window. */
    static volatile String notice;

    static boolean launchedOverlay() {
        return launchedOverlay;
    }

    private static synchronized void launch(Path executable, BridgeConfig config) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(executable.toString());
        launchedOverlay = false;
        // 1.21.11 PORT: the window follows the mode (borderless fullscreen for the renderer's window, RendererWindow.applyWindowMode); 26.3 falls back to Minecraft's
        // window here when the player has not set borderless fullscreen up. A restart runs on its own thread: the window changes on the render thread, at once after.
        if (com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) {
            RendererWindow.applyWindowMode();
        } else {
            net.minecraft.client.Minecraft.getInstance().execute(RendererWindow::applyWindowMode);
        }
        if (TmcgiSettings.ueWindow) {
            // The renderer's own window, at the size of Minecraft's when it has one (the renderer starts with Minecraft, before its window is made): it says its
            // size (WINDOW), Minecraft's window follows it, and it goes fullscreen when Minecraft is (RendererWindow).
            command.add("-windowed");
            // Minecraft's window keeps the input, the renderer's lies over it (RendererWindow).
            launchedOverlay = true;
            command.add("-TMCGIOverlay");
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
            var window = minecraft != null ? minecraft.getWindow() : null;
            if (window != null) {
                command.add("-ResX=" + Math.max(640, window.getWidth()));
                command.add("-ResY=" + Math.max(360, window.getHeight()));
            }
        } else {
            command.add("-TMCGIBridgeFrameShare");
            command.add("-RenderOffScreen");
        }
        command.add("-NoSound");
        command.add("-TMCGIParentPid=" + ProcessHandle.current().pid());
        // The RHI takes ray tracing at its start only: switched off, it is told so here.
        if (!TmcgiSettings.hardwareRayTracing) {
            command.add("-noraytracing");
        }
        if (Platform.current() == Platform.MAC) {
            // Metal keeps every texture and buffer view of the renderer in one descriptor heap of 2 MB (87381 entries), and a big view distance (about 14000 chunk
            // sections) fills it: the renderer ended with "Reached Heap Max Capacity". The heap is made before the RHI starts, so its size is set in the engine ini.
            command.add("-ini:Engine:[SystemSettings]:Metal.Bindless.ResourceDescriptorHeapSize=16777216");
            // Metal translates the renderer's command lists on several threads: a shorter frame on the thread that submits them. Off with -norhiparallel in renderer.arguments.
            List<String> own = List.of(config.rendererArguments.toLowerCase(java.util.Locale.ROOT).split("\\s+"));
            if (!own.contains("-norhiparallel") && !own.contains("-rhiparallel")) {
                command.add("-rhiparallel");
            }
        }
        TmcgiSettings.launchedWithRayTracing = TmcgiSettings.hardwareRayTracing;
        // What the chosen frame generation needs when the renderer starts (its swap chain): the renderer says what, this only passes it on.
        for (String argument : TmcgiSettings.argumentsForLaunch().split("\\s+")) {
            if (!argument.isBlank()) {
                command.add(argument);
            }
        }
        lastExecutable = executable;
        lastConfig = config;
        command.add(TmcgiSettings.udsArgument(config.rendererArguments));
        command.addAll(TmcgiSettings.exposureArguments());
        for (String argument : config.rendererArguments.split("\\s+")) {
            if (!argument.isBlank() && !TmcgiSettings.isUdsArgument(argument)) {
                command.add(argument);
            }
        }
        // Unreal traces from its start by default (its default channels into a memory buffer, and to Unreal Insights when that runs). The renderer traces only
        // during the performance recording's CPU part (PerfRecording), unless the renderer's own arguments ask for tracing.
        if (!config.rendererArguments.toLowerCase(java.util.Locale.ROOT).contains("-trace")) {
            command.add("-traceautostart=0");
        }
        Path logFile = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("tmcgi-renderer.log");
        Files.createDirectories(logFile.getParent());
        ProcessBuilder builder = new ProcessBuilder(command)
            .directory(executable.getParent().toFile())
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.to(logFile.toFile()));
        process = builder.start();
        problem = null;
        Process started = process;
        TmcgiUeBridgeClient.LOGGER.info("Started the TMCGI renderer {} (process {}), its output is in {}", executable, started.pid(), logFile);
        started.onExit().thenAccept(finished -> {
            synchronized (RendererLauncher.class) {
                if (process != started) {
                    return;
                }
                process = null;
                TmcgiUeBridgeClient.LOGGER.warn("The TMCGI renderer ended on its own (exit code {})", finished.exitValue());
                // A renderer that crashes is started again, a few times: Minecraft sends the world again when it is connected.
                if (finished.exitValue() != 0 && restarts < 2 && ProcessHandle.current().isAlive()) {
                    restarts++;
                    try {
                        Thread.sleep(2000);
                        launch(executable, config);
                    } catch (IOException | InterruptedException e) {
                        TmcgiUeBridgeClient.LOGGER.warn("The TMCGI renderer could not be started again", e);
                        problem = "chat.rendererStartFailed";
                    }
                } else if (finished.exitValue() != 0) {
                    // Started again twice already, and it ended again: it is not started any more, and the chat says so.
                    problem = "chat.rendererStopped";
                }
            }
        });
    }

    /** The renderer's executable: the configured path, else the first match in the jar's folder and the folders below it. */
    private static Path find(BridgeConfig config) throws IOException {
        if (!config.rendererPath.isBlank()) {
            Path configured = Path.of(config.rendererPath.trim());
            if (!configured.isAbsolute()) {
                Path folder = jarFolder();
                if (folder == null) {
                    return null;
                }
                configured = folder.resolve(configured);
            }
            return executableOf(configured);
        }
        Path folder = jarFolder();
        if (folder == null) {
            return null;
        }
        try (Stream<Path> walk = Files.walk(folder, MAX_DEPTH)) {
            List<Path> candidates = walk.filter(RendererLauncher::isUnrealProgram)
                .sorted(Comparator.comparing((Path path) -> !path.getFileName().toString().toLowerCase(Locale.ROOT).contains("tmcgi")).thenComparing(Comparator.naturalOrder()))
                .toList();
            for (Path candidate : candidates) {
                Path executable = executableOf(candidate);
                if (executable != null) {
                    return executable;
                }
            }
        }
        return null;
    }

    /**
     * Whether a path is a packaged Unreal program of this system: on macOS an .app with Contents/UE in it (where the packaging puts the engine's and the project's
     * files), on Windows an .exe with the package's Engine folder next to it. The crash reporter and the command line programs are not it.
     */
    private static boolean isUnrealProgram(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.contains("crash") || name.contains("cmd")) {
            return false;
        }
        return switch (Platform.current()) {
            case MAC -> name.endsWith(".app") && Files.isDirectory(path.resolve("Contents").resolve("UE"));
            case WINDOWS -> name.endsWith(".exe") && Files.isRegularFile(path) && Files.isDirectory(path.resolveSibling("Engine"));
            case LINUX -> false;
        };
    }

    /**
     * The program to start. A .app is a folder: the program is Contents/MacOS/<its name>. The launcher of a Windows or Linux package (Name.exe, Name.sh) starts the
     * real program as another process, which would be left running when the launcher is ended: the real one, Name/Binaries/Win64/Name.exe or
     * Name/Binaries/Linux/Name next to it, is started when it is there.
     */
    private static Path executableOf(Path path) throws IOException {
        if (path == null || !Files.exists(path)) {
            return null;
        }
        String name = path.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(".app") && Files.isDirectory(path)) {
            Path macos = path.resolve("Contents").resolve("MacOS");
            if (!Files.isDirectory(macos)) {
                return null;
            }
            try (Stream<Path> files = Files.list(macos)) {
                Optional<Path> program = files.filter(Files::isRegularFile).filter(Files::isExecutable).findFirst();
                return program.orElse(null);
            }
        }
        String lower = name.toLowerCase(Locale.ROOT);
        boolean windows = lower.endsWith(".exe");
        if ((windows || lower.endsWith(".sh")) && Files.isRegularFile(path)) {
            String project = name.substring(0, name.lastIndexOf('.'));
            Path binaries = path.resolveSibling(project).resolve("Binaries").resolve(windows ? "Win64" : "Linux");
            Path real = binaries.resolve(windows ? project + ".exe" : project);
            if (Files.isRegularFile(real) && Files.isExecutable(real)) {
                return real;
            }
            // A Shipping (or Test, Debug) package names its program Name-Win64-Shipping.exe / Name-Linux-Shipping.
            if (Files.isDirectory(binaries)) {
                try (Stream<Path> files = Files.list(binaries)) {
                    Optional<Path> configured = files.filter(Files::isRegularFile).filter(Files::isExecutable)
                        .filter(file -> file.getFileName().toString().startsWith(project + "-" + (windows ? "Win64" : "Linux") + "-"))
                        .filter(file -> !windows || file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".exe"))
                        .sorted().findFirst();
                    if (configured.isPresent()) {
                        return configured.get();
                    }
                }
            }
        }
        return Files.isRegularFile(path) && Files.isExecutable(path) ? path : null;
    }

    /** The folder that the mod's jar is in. */
    private static Path jarFolder() {
        Optional<ModContainer> container = FabricLoader.getInstance().getModContainer("tmcgi_ue_bridge");
        if (container.isEmpty()) {
            return null;
        }
        for (Path origin : container.get().getOrigin().getPaths()) {
            File file = origin.toFile();
            if (file.isFile()) {
                return origin.toAbsolutePath().getParent();
            }
        }
        return null;
    }
}
