package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TmcgiUeBridgeClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("TMCGI-UE-Bridge");
    private static BridgeConnection connection;
    private static SectionTracker tracker;
    private static UiCapture uiCapture;
    private static FrameShare frameShare;
    private static int sentWidth;
    private static int sentHeight;
    private static int resolutionGeneration = -1;
    private static boolean lastGrabbed;
    private static int cursorGeneration = -1;
    private static int frame;
    /**
     * Set by GameRendererMixin while Minecraft draws its world: the draw calls are dropped (RenderPassMixin). Minecraft always draws its world (what was the
     * compatibility mode), so that the rendering code of other mods (Sodium, Iris, Flywheel, Create...) runs and the camera's bobbing is worked out; the picture is discarded. Render thread only.
     */
    public static volatile boolean discardDraws;
    /**
     * This frame's world was drawn with discardDraws: what Minecraft would lay over its picture afterwards from targets drawn with the world (the outline of glowing
     * entities) was never drawn, and is not laid over the renderer's picture either. Render thread.
     */
    public static boolean worldDrawsDropped;
    /** 26.2 PORT: the water overlay is left out of the screen effects GameRendererMixin draws (ScreenEffectRendererMixin). */
    public static boolean skipWaterOverlay;

    /** The bobbing of the camera that Minecraft worked out in this frame's drawing of the world (GameRendererMixin), identity when it was not. Render thread only. */
    private static final org.joml.Matrix4f BOBBING = new org.joml.Matrix4f();
    private static boolean bobbingCaptured;

    private static boolean bobbingReported;

    public static void captureBobbing(org.joml.Matrix4fc bobbing) {
        BOBBING.set(bobbing);
        bobbingCaptured = true;
        if (!bobbingReported) {
            bobbingReported = true;
            LOGGER.info("Camera bobbing: taken from Minecraft's drawing of the world");
        }
    }

    /** Config capture.customGeometry, or the environment variable TMCGI_CAPTURE_CUSTOM_GEOMETRY: record what mods draw through submitCustomGeometry. */
    private static boolean captureCustomGeometry = System.getenv("TMCGI_CAPTURE_CUSTOM_GEOMETRY") != null;

    public static boolean captureCustomGeometry() {
        return captureCustomGeometry;
    }

    @Override
    public void onInitializeClient() {
        BridgeConfig config = BridgeConfig.load();
        if (!config.enabled) {
            LOGGER.info("TMCGI UE bridge is disabled in the config");
            return;
        }
        // The renderer next to the jar, if there is one, is started once Minecraft's first resource load is over (RendererLauncher.startAfterLoading), and ends with Minecraft.
        HiddenParticles.set(config.hiddenParticles);
        captureCustomGeometry |= config.captureCustomGeometry;
        if (captureCustomGeometry) {
            LOGGER.info("TMCGI UE bridge: recording the custom geometry that mods submit");
        }
        TmcgiSettings.load();
        FrameRateHud.register();
        RendererLauncher.startAfterLoading(config);
        ClientTickEvents.END_CLIENT_TICK.register(RendererLauncher::startWhenLoaded);
        connection = new BridgeConnection(config.host, config.port, new RendererMessages());
        ApiFrame.connect(connection);
        tracker = new SectionTracker(connection, config.radiusChunks, config.followRenderDistance, config.maxRadiusChunks);
        connection.start();
        frameShare = new FrameShare();

        // In a world of a server, the chunks the game receives are kept for the far terrain (with "allow terrain preloading" on): see ChunkCache.
        ChunkCache.start();
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            tracker.onChunkLoad(chunk.getPos().x(), chunk.getPos().z());
            ChunkCache.onChunk(level, chunk);
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            tracker.onChunkUnload(chunk.getPos().x(), chunk.getPos().z());
            // Its last state (block changes since it came in).
            ChunkCache.onChunk(level, chunk);
        });
        ClientTickEvents.END_CLIENT_TICK.register(tracker::tick);
        ClientTickEvents.END_CLIENT_TICK.register(TmcgiUeBridgeClient::checkResourcePacks);
        ClientTickEvents.END_CLIENT_TICK.register(DhProbe::tick);
        ClientTickEvents.END_CLIENT_TICK.register(BackendNotice::tick);
        ClientTickEvents.END_CLIENT_TICK.register(TranslatorNotice::tick);
        ClientTickEvents.END_CLIENT_TICK.register(TmcgiWizard::tick);
        ClientTickEvents.END_CLIENT_TICK.register(RendererLauncher::tick);
        ClientTickEvents.END_CLIENT_TICK.register(PerfRecording::tick);
        ClientTickEvents.END_CLIENT_TICK.register(FogWeather::tick);
        // The scene queries' callbacks also while no frame is drawn.
        ClientTickEvents.END_CLIENT_TICK.register(client -> dev.leon.tmcgiue.core.SceneQueryStore.INSTANCE.dispatch());
        LodManager lod = new LodManager(connection, tracker, config);
        ClientTickEvents.END_CLIENT_TICK.register(lod::tick);
        FarLights farLights = new FarLights(connection, config);
        ClientTickEvents.END_CLIENT_TICK.register(farLights::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            lod.stop();
            farLights.stop();
            connection.stop();
            RendererLauncher.stop();
        });
        // Translators (the API) once the client has started: every mod's own initializer has run by then (Fabric runs them in no fixed order), and the
        // registries and the model manager are there for what a translator looks up when it registers.
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> Translators.load());
        Inspector.register();
        LOGGER.info("TMCGI UE bridge: sending {} around the camera to {}:{}", config.followRenderDistance ? "the chunks of Minecraft's render distance (at most " + config.maxRadiusChunks + ")" : config.radiusChunks + " chunks", config.host, config.port);
    }

    private static java.util.List<String> selectedPacks;

    /**
     * The resource packs that are selected. The renderer gets the block textures (and the labPBR maps with them) once per connection, so a change of the packs in a running
     * game does not reach it: it is restarted, and the new one is sent the textures as they are now.
     */
    private static void checkResourcePacks(Minecraft client) {
        java.util.List<String> now = java.util.List.copyOf(client.options.resourcePacks);
        if (selectedPacks == null) {
            selectedPacks = now;
        } else if (!now.equals(selectedPacks)) {
            selectedPacks = now;
            packsChanged = true;
        }
        // Only once the reload is over (its loading screen is gone): before that, the models and textures read would still be the old ones.
        if (packsChanged && client.gui.overlay() == null) {
            packsChanged = false;
            // The entity capture keeps the images it read, under ids that the new renderer gets from 0 again: a new one reads them as the packs have them now.
            if (entityCapture != null) {
                entityCapture.close();
                entityCapture = null;
            }
            TmcgiSettings.resourcePacksChanged();
        }
    }

    /** The weather overrides last sent (the translators' providers), null when none. */
    private static float[] sentOverrides;

    /** A change of the overrides worth sending: one came or went, or a value moved by more than 0.01 (the direction by more than a degree). */
    private static boolean overridesChanged(float[] now, float[] sent) {
        if (now == null || sent == null) {
            return now != sent;
        }
        for (int i = 0; i < now.length; i++) {
            if (Float.isNaN(now[i]) != Float.isNaN(sent[i])) {
                return true;
            }
            float tolerance = i == dev.leon.tmcgiue.core.WeatherBlend.WIND_DIRECTION ? 1.0f : 0.01f;
            if (!Float.isNaN(now[i]) && Math.abs(now[i] - sent[i]) > tolerance) {
                return true;
            }
        }
        return false;
    }

    /** The selected packs changed, and the renderer has not been restarted for it yet. */
    private static boolean packsChanged;

    /** Minecraft's clock at midnight: the nether and the end have no day, and the renderer's sky is night there. */
    private static final long MIDNIGHT_CLOCK = 18000L;

    /** The clock the renderer's sky follows: the overworld's, and midnight for ever in the nether and the end. */
    private static long worldClock(ClientLevel level) {
        if (level.dimension() == Level.NETHER || level.dimension() == Level.END) {
            return MIDNIGHT_CLOCK;
        }
        return level.getOverworldClockTime();
    }

    /** The connection to the renderer, or null before the client started it. */
    static BridgeConnection connection() {
        return connection;
    }

    /** A SETTINGS frame to the renderer, now. */
    static void sendSettings(byte[] frame) {
        if (connection != null) {
            connection.sendUrgent(frame);
        }
    }

    public static void onBlockChanged(BlockPos pos) {
        if (tracker != null) {
            tracker.onBlockChanged(pos);
        }
    }

    /**
     * True while the renderer shows the world: it is connected, has told us its window size, and a level is open. Minecraft then draws no
     * world, only the interface, on a transparent background, and the image goes to the renderer.
     */
    public static boolean overlayActive() {
        return connection != null && connection.isConnected() && connection.rendererWidth() > 0 && Minecraft.getInstance().level != null;
    }

    /** True while a page of the mod shows the renderer's bare picture (ExposureView): the game's HUD is not drawn. */
    public static boolean hudHidden() {
        return McUiScreen.hidesHud(Minecraft.getInstance().gui.screen());
    }

    /**
     * True while the player uses the renderer's window (TmcgiSettings.ueWindow): its input comes to Minecraft (UeInput), Minecraft's interface goes to it, and
     * Minecraft's own window is kept out of sight (RendererWindow). Unlike overlayActive, also without a level (the menus are shown there too).
     */
    public static boolean rendererWindow() {
        return RendererWindow.active();
    }

    /**
     * The renderer's window takes the keyboard and the mouse (UeInput) and Minecraft's own window is out of sight. False when the renderer's window is an overlay over
     * Minecraft's (RendererWindow), which leaves both to Minecraft's window, focused and in sight under it.
     */
    public static boolean rendererHasInput() {
        return RendererWindow.hasInput();
    }

    /**
     * While the renderer delivers frames, the world is not drawn by Minecraft: its frame is written into the render target instead.
     * Called where the world would be drawn. True when the world is taken care of.
     */
    public static boolean drawSharedFrame(com.mojang.blaze3d.pipeline.RenderTarget target) {
        if (connection == null || frameShare == null || !connection.isConnected() || Minecraft.getInstance().level == null) {
            return false;
        }
        if (!frameShare.isLive()) {
            return false;
        }
        // The picture of the pose before this one (full frame sync): waiting for this frame's own would leave the renderer's GPU idle while its CPU works on the pose,
        // and the other way round. With one picture in hand and one on the way, both work and the picture is one frame behind. Half: the one before that, so that
        // a third frame is on the way and the renderer's game thread, render thread and GPU work side by side.
        int sync = TmcgiSettings.effectiveFrameSync();
        int behind = sync == TmcgiSettings.FRAME_SYNC_FULL ? 1 : 2;
        frameShare.draw(target, sync != TmcgiSettings.FRAME_SYNC_OFF && sentFrame >= behind ? sentFrame - behind : -1);
        return true;
    }

    /** The number of the pose of the frame being drawn now. */
    private static int drawingFrame;
    /** The number of the pose this frame has sent (onWorldDrawn), -1 while it has sent none. */
    private static int sentFrame = -1;

    static int poseFrame() {
        return drawingFrame;
    }

    /** The world of this frame starts to be drawn: its camera is set. */
    public static void onWorldStart() {
        drawingFrame = frame;
        sentFrame = -1;
        LatencyProbe.frameStarted(frame);
    }

    /** Minecraft starts a frame: it works out the frame's time, and with it where the camera is. */
    public static void onFrameBegin() {
        LatencyProbe.mark(LatencyProbe.PHASE_PRESENT);
        int sync = TmcgiSettings.effectiveFrameSync();
        if (sync == TmcgiSettings.FRAME_SYNC_OFF) {
            limitFrameRate();
        } else if (TmcgiSettings.ueWindow) {
            // The renderer's own window: no picture to wait for, so Minecraft's main thread and the renderer's game thread are tied to each other instead.
            // Full: Minecraft starts a frame once the renderer's game thread has taken the pose of the one before. Half: one pose more may be on its way.
            waitForRendererPose(sync == TmcgiSettings.FRAME_SYNC_FULL ? 0 : 1);
        }
        LatencyProbe.mark(LatencyProbe.PHASE_LIMIT);
        frameBegin = System.nanoTime();
        LatencyProbe.frameBegins(frame);
    }

    /** The newest pose the renderer's game thread has said it took (POSE_TAKEN), and when it said so (System.nanoTime, 0 before the first). */
    private static volatile int poseTaken = -1;
    private static volatile long poseTakenNanos;
    /** The main thread, while it waits for the renderer's game thread (waitForRendererPose). */
    private static volatile Thread poseWaiter;
    /** The wait ran out and nothing has been heard since: frames do not wait again until the renderer says something (it stalled: sections loading, shaders compiling). */
    private static boolean poseWaitTimedOut;
    private static long poseTakenAtTimeout;
    /** The longest a frame waits for the renderer's game thread: a renderer that stalls must not hold Minecraft at this pace. */
    private static final long POSE_WAIT_NANOS = 50_000_000L;
    /** Without a POSE_TAKEN for this long the renderer is taken for one that does not send them (an older one) or one that is not drawing: Minecraft does not wait. */
    private static final long POSE_STALE_NANOS = 500_000_000L;

    /** Connection thread: the renderer's game thread took the pose of frame number poseFrame (and every older one). */
    static void onPoseTaken(int poseFrame) {
        if (poseFrame - poseTaken > 0) {
            poseTaken = poseFrame;
        }
        poseTakenNanos = System.nanoTime();
        Thread waiter = poseWaiter;
        if (waiter != null) {
            java.util.concurrent.locks.LockSupport.unpark(waiter);
        }
    }

    /**
     * Half-blocking frame sync in the renderer's own window (TmcgiSettings.frameSync on): this frame does not start until the renderer's game thread has taken the pose
     * of the frame allowedAhead + 1 before it, so that at most allowedAhead poses are on their way without having been taken. Minecraft's main thread and the renderer's
     * game thread then work on consecutive frames side by side, neither runs ahead of the other, and neither draws frames the other throws away. What the renderer's
     * render thread and GPU are doing is not waited for: the renderer's game thread has its own limit for them (tmcgi.GpuFramesAhead). Main thread, at most
     * POSE_WAIT_NANOS; not while there is no level, no connection or no renderer that sends POSE_TAKEN.
     */
    private static void waitForRendererPose(int allowedAhead) {
        if (connection == null || !connection.isConnected() || Minecraft.getInstance().level == null) {
            return;
        }
        long now = System.nanoTime();
        if (poseTakenNanos == 0 || now - poseTakenNanos > POSE_STALE_NANOS) {
            return;
        }
        // The poses up to frame - 1 are sent; the ones up to this one must be taken.
        int needed = frame - 1 - allowedAhead;
        if (poseTaken - needed >= 0) {
            return;
        }
        if (poseWaitTimedOut) {
            if (poseTakenNanos == poseTakenAtTimeout) {
                return;
            }
            poseWaitTimedOut = false;
        }
        long deadline = now + POSE_WAIT_NANOS;
        poseWaiter = Thread.currentThread();
        try {
            while (poseTaken - needed < 0) {
                long left = deadline - System.nanoTime();
                if (left <= 0) {
                    poseWaitTimedOut = true;
                    poseTakenAtTimeout = poseTakenNanos;
                    break;
                }
                java.util.concurrent.locks.LockSupport.parkNanos(left);
            }
        } finally {
            poseWaiter = null;
        }
    }

    /** When this frame worked out its time, and with it where the camera is (System.nanoTime). */
    private static long frameBegin;

    private static long lastFrameBegin;

    /**
     * While the renderer's pictures are shown in this window without frame sync (TmcgiSettings.frameSync off), a frame starts at most twice as often as the renderer delivers
     * pictures: drawing more only shows the same picture again, and a Minecraft that runs at hundreds of frames a second takes the computer from the renderer
     * (Windows gives the focused window's process the most). Twice, so that a new picture waits at most half of the renderer's frame to be shown. Never
     * below 30 frames a second. The renderer is not waited for: it takes the newest pose when it starts a frame, so the pictures follow the camera evenly.
     */
    private static void limitFrameRate() {
        long now = System.nanoTime();
        long interval = frameShare != null && connection != null && connection.isConnected() && !overlayActive()
            && Minecraft.getInstance().level != null ? frameShare.pictureIntervalNanos() : 0;
        if (interval > 0 && lastFrameBegin != 0) {
            long target = lastFrameBegin + Math.min(interval / 2, 33_333_333L);
            while (target - now > 300_000L) {
                java.util.concurrent.locks.LockSupport.parkNanos(target - now - 200_000L);
                now = System.nanoTime();
            }
            while (target - now > 0) {
                Thread.onSpinWait();
                now = System.nanoTime();
            }
        }
        lastFrameBegin = now;
    }

    public static void drainInput() {
        if (connection != null) {
            UeInput.drain();
        }
    }

    private static final boolean ENTITIES = System.getenv("TMCGI_NO_ENTITIES") == null;
    private static EntityCapture entityCapture;

    /** The entity capture of the connection, or null (inspect, Inspector). */
    static EntityCapture entityCapture() {
        return entityCapture;
    }
    private static ParticleCapture particleCapture;
    private static float sentRain = -1;
    private static boolean sentSnow;
    private static int sentFog;
    private static float sentThunder = -1;
    private static int weatherGeneration = -1;
    private static final float[] SENT_TINT = {-1, -1, -1};
    private static int tintGeneration = -1;
    private static String sentDimension;
    private static int dimensionGeneration = -1;
    private static int settingsOverflows;

    public static void onFrameRendered(GameRenderer renderer) {
        EntityCensus.frame(renderer.gameRenderState().levelRenderState);
        // The renderer's own window's frames that its GPU is done with (PRESENTED): the latency log.
        LatencyProbe.drainPresented(poseFrame());
        RendererWindow.update(connection);
        if (connection == null || !connection.isConnected()) {
            return;
        }
        // The renderer draws at the size Minecraft's window has, so that its frames can be shown as they are.
        // A new connection gets the settings first (BridgeConnection.run); after an emptied queue the renderer may have missed a change of them.
        if (connection.overflows() != settingsOverflows) {
            settingsOverflows = connection.overflows();
            connection.sendUrgent(TmcgiSettings.frame());
        }
        com.mojang.blaze3d.pipeline.RenderTarget mainTarget = renderer.mainRenderTarget();
        if (mainTarget.width != sentWidth || mainTarget.height != sentHeight || connection.epoch() != resolutionGeneration) {
            sentWidth = mainTarget.width;
            sentHeight = mainTarget.height;
            resolutionGeneration = connection.epoch();
            connection.send(BridgeProtocol.resolution(sentWidth, sentHeight));
        }
        if (rendererWindow()) {
            // The renderer's window needs to know whether to hide its pointer and send relative movement, or show it.
            boolean grabbed = Minecraft.getInstance().mouseHandler.isMouseGrabbed();
            if (grabbed != lastGrabbed || connection.epoch() != cursorGeneration) {
                lastGrabbed = grabbed;
                cursorGeneration = connection.epoch();
                connection.send(BridgeProtocol.cursor(grabbed));
            }
            if (uiCapture == null) {
                uiCapture = new UiCapture(connection);
            }
            uiCapture.capture(renderer.mainRenderTarget());
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            // The dimension the camera is in: the renderer shows its level (the sky of the overworld, the nether, the end).
            String dimension = level.dimension().identifier().toString();
            if (!dimension.equals(sentDimension) || connection.epoch() != dimensionGeneration) {
                sentDimension = dimension;
                dimensionGeneration = connection.epoch();
                connection.sendUrgent(BridgeProtocol.dimension(dimension));
            }
        }
        if (level != null) {
            // The weather as Minecraft draws it: the renderer's sky follows these levels, which climb or fall by 0.01 a tick.
            float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
            float rain = level.getRainLevel(partialTick);
            float thunder = level.getThunderLevel(partialTick);
            // What falls where the camera is: snow in a cold biome or high up, rain elsewhere (Minecraft decides it for its own weather drawing the same way).
            boolean snow = false;
            Camera weatherCamera = renderer.mainCamera();
            if (weatherCamera != null && weatherCamera.isInitialized()) {
                snow = level.getPrecipitationAt(weatherCamera.blockPosition()) == Biome.Precipitation.SNOW;
            }
            int fog = FogWeather.state(level);
            // The translators' weather providers (the API) mixed over Minecraft's.
            dev.leon.tmcgiue.core.WeatherBlend blend = ApiFrame.blendWeather(level, weatherCamera, rain, thunder, snow);
            float[] overrides = null;
            if (blend != null) {
                rain = blend.rain;
                thunder = blend.thunder;
                snow = blend.snow >= 0.5f;
                overrides = blend.hasOverrides() ? blend.overrides.clone() : null;
            }
            if (Math.abs(rain - sentRain) > 0.002f || Math.abs(thunder - sentThunder) > 0.002f || snow != sentSnow || fog != sentFog || connection.epoch() != weatherGeneration
                || overridesChanged(overrides, sentOverrides)) {
                sentRain = rain;
                sentThunder = thunder;
                sentSnow = snow;
                sentFog = fog;
                sentOverrides = overrides;
                weatherGeneration = connection.epoch();
                connection.sendUrgent(BridgeProtocol.weather(rain, thunder, snow, fog, overrides));
            }
        }
        if (level != null && connection.isConnected()) {
            BlockBreakExport.update(level, connection);
        }
        Camera tintCamera = renderer.mainCamera();
        if (level != null && tintCamera != null && tintCamera.isInitialized()) {
            // The tint Minecraft puts on the light of blocks (warm in the overworld, other in the nether and the end).
            // 26.2 PORT: a packed colour here (26.3: a vector), taken apart as LightmapRenderStateExtractor does.
            Vector3fc tint = net.minecraft.util.ARGB.vector3fFromRGB24(
                tintCamera.attributeProbe().getValue(EnvironmentAttributes.BLOCK_LIGHT_TINT, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
            if (Math.abs(tint.x() - SENT_TINT[0]) > 0.002f || Math.abs(tint.y() - SENT_TINT[1]) > 0.002f || Math.abs(tint.z() - SENT_TINT[2]) > 0.002f || connection.epoch() != tintGeneration) {
                SENT_TINT[0] = tint.x();
                SENT_TINT[1] = tint.y();
                SENT_TINT[2] = tint.z();
                tintGeneration = connection.epoch();
                connection.sendUrgent(BridgeProtocol.blockLight(tint.x(), tint.y(), tint.z()));
            }
        }
        if (tracker != null) {
            tracker.flushUrgent();
        }
    }

    /**
     * Minecraft has drawn (and thrown away) its world, so this frame's camera and its bobbing are known: the pose goes now, before the interface is drawn, and the
     * renderer can start on a picture with it while Minecraft still works on the rest of its frame.
     */
    public static void onWorldDrawn(GameRenderer renderer) {
        ClientLevel level = Minecraft.getInstance().level;
        if (connection == null || !connection.isConnected()) {
            return;
        }
        // What is placed in the world from this frame's camera goes before its pose, in the same batch (BridgeConnection.writeLatest writes them in that order): the
        // renderer starts on the picture as soon as the pose is there, and entities a frame older than the camera made them jerk back and forth while the player moved.
        ApiFrame.beforeCapture(Minecraft.getInstance());
        if (level != null) {
            DynamicLights.update(Minecraft.getInstance(), renderer.mainCamera(), connection);
        }
        if (ENTITIES) {
            if (entityCapture == null) {
                entityCapture = new EntityCapture(connection);
            }
            Camera particleCamera = renderer.mainCamera();
            // One state for both: the groups that are not quads are recorded with the entities, the quads by ParticleCapture.
            var particles = ParticleCapture.state(Minecraft.getInstance(), renderer, particleCamera);
            entityCapture.capture(Minecraft.getInstance(), renderer, particles);
            if (particleCamera != null && particleCamera.isInitialized()) {
                if (particleCapture == null) {
                    particleCapture = new ParticleCapture(connection);
                }
                particleCapture.capture(Minecraft.getInstance(), renderer, particleCamera, particles);
            }
        }
        ApiFrame.afterCapture(Minecraft.getInstance(), renderer.mainCamera(), connection);
        Camera camera = renderer.mainCamera();
        if (level == null || camera == null || !camera.isInitialized()) {
            return;
        }
        Vec3 position = camera.position();
        Vector3fc forward = camera.forwardVector();
        Vector3fc up = camera.upVector();
        // The bobbing B is in view space, and Minecraft draws with projection * B * view: the camera is moved by the inverse of B, in its own space. It goes as the camera's
        // forward and up directions and its offset (blocks) in the camera's own axes, the renderer's way (x forward, y right, z up; Minecraft's view space has x right,
        // y up, z backward). The pose itself, and everything placed from it, stays without the bobbing.
        org.joml.Matrix4f inverse = bobbingCaptured ? new org.joml.Matrix4f(BOBBING).invert() : new org.joml.Matrix4f();
        bobbingCaptured = false;
        org.joml.Vector3f bobForward = inverse.transformDirection(new org.joml.Vector3f(0.0f, 0.0f, -1.0f)).normalize();
        org.joml.Vector3f bobUp = inverse.transformDirection(new org.joml.Vector3f(0.0f, 1.0f, 0.0f));
        // Only a turn and a move: an up that is not square to the forward direction (a mod's scale) is made square.
        bobUp.fma(-bobUp.dot(bobForward), bobForward).normalize();
        org.joml.Vector3f bobOffset = inverse.transformPosition(new org.joml.Vector3f());
        if (!bobForward.isFinite() || !bobUp.isFinite() || !bobOffset.isFinite()) {
            bobForward.set(0.0f, 0.0f, -1.0f);
            bobUp.set(0.0f, 1.0f, 0.0f);
            bobOffset.zero();
        }
        sentFrame = frame;
        LatencyProbe.posed(frame, position.x, position.y, position.z);
        connection.sendPose(BridgeProtocol.pose(position.x, position.y, position.z,
            forward.x(), forward.y(), forward.z(), up.x(), up.y(), up.z(),
            camera.getFov(), worldClock(level), frame++, frameBegin / 1.0e9,
            new float[]{-bobForward.z, bobForward.x, bobForward.y, -bobUp.z, bobUp.x, bobUp.y, -bobOffset.z, bobOffset.x, bobOffset.y},
            waterSurface(level, position)));
    }

    /** At most this many water blocks are visited by the flood fill that looks for the open surface of the water the camera is in. */
    private static final int SURFACE_FILL_LIMIT = 4096;
    /** And at most this far from the camera's block across (blocks), so that a long roofed channel does not take the whole limit one way. */
    private static final int SURFACE_FILL_RADIUS = 24;
    /** The last answer, kept while the eye stays in the same block of the same level; worked out again every SURFACE_REFRESH poses for blocks that changed. */
    private static final int SURFACE_REFRESH = 20;
    private static ClientLevel surfaceLevel;
    private static long surfaceBlock = Long.MIN_VALUE;
    private static int surfaceAge;
    private static float surfaceValue = Float.NaN;

    /**
     * The water surface over the camera, from Minecraft's own fluids, NaN without water at the eye or right below it (the eye just above the surface). The renderer takes
     * it as one level plane, so it has to be the surface of the body of water the camera is in where it is open to the sky. Found by a flood fill through the water
     * connected to the eye's block, nearest first: the first water block reached that has no water and no full block over it is that surface. Straight up when the
     * camera's own column is open, round the edge of an overhang and up when it is roofed. The top of the camera's column alone was a block or two over the eye under an
     * overhang, and a search of the columns around took one beside it that was not the same water: the water went from clear to thick as the camera moved, whatever its
     * depth. Water roofed over as far as the fill goes (a flooded cave) keeps the top of the camera's own column.
     */
    private static float waterSurface(ClientLevel level, Vec3 eye) {
        BlockPos.MutableBlockPos pos = BlockPos.containing(eye).mutable();
        if (!isWater(level, pos)) {
            pos.move(0, -1, 0);
            if (!isWater(level, pos)) {
                surfaceBlock = Long.MIN_VALUE;
                return Float.NaN;
            }
        }
        long start = pos.asLong();
        if (level == surfaceLevel && start == surfaceBlock && ++surfaceAge < SURFACE_REFRESH) {
            return surfaceValue;
        }
        surfaceLevel = level;
        surfaceBlock = start;
        surfaceAge = 0;
        surfaceValue = openSurface(level, pos.getX(), pos.getY(), pos.getZ());
        return surfaceValue;
    }

    private static float openSurface(ClientLevel level, int x0, int y0, int z0) {
        java.util.ArrayDeque<Long> queue = new java.util.ArrayDeque<>();
        java.util.HashSet<Long> seen = new java.util.HashSet<>();
        long first = BlockPos.asLong(x0, y0, z0);
        queue.add(first);
        seen.add(first);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        int[][] steps = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};
        while (!queue.isEmpty()) {
            at.set(queue.poll());
            next.setWithOffset(at, 0, 1, 0);
            if (!isWater(level, next) && !level.getBlockState(next).isCollisionShapeFullBlock(level, next)) {
                return (float) (at.getY() + level.getFluidState(at).getHeight(level, at));
            }
            for (int[] step : steps) {
                next.setWithOffset(at, step[0], step[1], step[2]);
                if (Math.abs(next.getX() - x0) > SURFACE_FILL_RADIUS || Math.abs(next.getZ() - z0) > SURFACE_FILL_RADIUS || seen.size() >= SURFACE_FILL_LIMIT) {
                    continue;
                }
                long key = next.asLong();
                if (!seen.contains(key) && isWater(level, next)) {
                    seen.add(key);
                    queue.add(key);
                }
            }
        }
        // Roofed over everywhere the fill went: the top of the camera's own column.
        at.set(x0, y0, z0);
        for (int i = 0; i < 256 && isWater(level, at.above()); i++) {
            at.move(0, 1, 0);
        }
        return (float) (at.getY() + level.getFluidState(at).getHeight(level, at));
    }

    /** Water as TMCGI draws it (BlockExport.drawnAsWater): water a translator made plain or hidden has no water surface, so no underwater effects. */
    private static boolean isWater(ClientLevel level, BlockPos pos) {
        return BlockExport.drawnAsWater(level.getFluidState(pos));
    }
}
