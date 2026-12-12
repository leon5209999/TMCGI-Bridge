package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeConnection;
import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.ClothStore;
import dev.leon.tmcgiue.core.EffectStore;
import dev.leon.tmcgiue.core.LightStore;
import dev.leon.tmcgiue.core.SceneQueryStore;
import dev.leon.tmcgiue.core.TranslatorRegistry;
import dev.leon.tmcgiue.core.ViewStore;
import dev.leon.tmcgiue.core.VisibilityStore;
import dev.leon.tmcgiue.core.WeatherBlend;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Platform: the translators' per frame work around TMCGI's capture. Before it: their frame tasks. After it: their lights, particle effects and cloths (placed on what they follow), their
 * views, the views' pictures, and their time into their health. The weather providers are asked by the weather code (blendWeather), about ten times a second.
 */
final class ApiFrame {
    private static final long WEATHER_NANOS = 100_000_000L;

    private static ClientLevel lastLevel;
    private static long weatherAsked;
    private static final WeatherBlend BLEND = new WeatherBlend();
    private static boolean blended;
    private static int viewEpoch = -1;

    private ApiFrame() {
    }

    /** Render thread, before the entities are captured. */
    static void beforeCapture(Minecraft minecraft) {
        if (minecraft.level != lastLevel) {
            // Entity ids and block positions belong to the old world.
            lastLevel = minecraft.level;
            VisibilityStore.INSTANCE.clear();
        }
        if (!Translators.any()) {
            return;
        }
        // The scene queries' callbacks first: the frame tasks see what came.
        SceneQueryStore.INSTANCE.dispatch();
        TranslatorRegistry.INSTANCE.runFrameTasks();
    }

    /** An entity's interpolated x, y, z and the way its body faces (degrees), for what is attached to it; null when it is not loaded. */
    static double[] entityPose(ClientLevel level, int id, float partialTick) {
        Entity entity = level.getEntity(id);
        if (entity == null || entity.isRemoved()) {
            return null;
        }
        Vec3 at = entity.getPosition(partialTick);
        // A living entity's body turns after its head; what is attached goes with the body.
        float yaw = entity instanceof LivingEntity living ? Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot) : entity.getYRot(partialTick);
        return new double[]{at.x, at.y, at.z, yaw};
    }

    /** Render thread, after the capture. */
    static void afterCapture(Minecraft minecraft, Camera camera, BridgeConnection connection) {
        if (!Translators.any()) {
            return;
        }
        ClientLevel level = minecraft.level;
        if (level != null && camera != null && camera.isInitialized()) {
            float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            Vec3 eye = camera.position();
            java.util.function.IntFunction<double[]> pose = id -> entityPose(level, id, partialTick);
            byte[] lights = LightStore.INSTANCE.frame(eye.x, eye.y, eye.z, pose, TranslatorRegistry.INSTANCE::isActive, connection.epoch());
            if (lights != null) {
                connection.send(lights);
            }
            EntityCapture capture = TmcgiUeBridgeClient.entityCapture();
            byte[] effects = EffectStore.INSTANCE.frame(eye.x, eye.y, eye.z, pose, name -> capture == null ? -1 : capture.apiTexture(name), TranslatorRegistry.INSTANCE::isActive, connection.epoch());
            if (effects != null) {
                connection.send(effects);
            }
            byte[] cloths = ClothStore.INSTANCE.frame(eye.x, eye.y, eye.z, pose, name -> capture == null ? -1 : capture.apiTexture(name), TranslatorRegistry.INSTANCE::isActive, connection.epoch());
            if (cloths != null) {
                connection.send(cloths);
            }
        }
        if (connection.epoch() != viewEpoch) {
            viewEpoch = connection.epoch();
            ExtraViews.reset(minecraft);
        }
        float viewTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        byte[] views = ViewStore.INSTANCE.frame(id -> level == null ? null : entityPose(level, id, viewTick), TranslatorRegistry.INSTANCE::isActive, connection.epoch());
        if (views != null) {
            connection.sendUrgent(views);
        }
        ExtraViews.poll(minecraft);
        TranslatorRegistry.INSTANCE.endFrame();
    }

    /**
     * Minecraft's weather at the camera with the translators' providers mixed in (rain, thunder, snow, overrides), or null when no provider is active (Minecraft's
     * own weather goes as it is). The providers are asked at most ten times a second; between, the last answer is used again.
     */
    static WeatherBlend blendWeather(ClientLevel level, Camera camera, float rain, float thunder, boolean snow) {
        if (!Translators.any() || !TranslatorRegistry.INSTANCE.hasWeatherProviders() || camera == null || !camera.isInitialized()) {
            blended = false;
            return null;
        }
        long now = System.nanoTime();
        if (!blended || now - weatherAsked >= WEATHER_NANOS) {
            weatherAsked = now;
            blended = true;
            BLEND.start(rain, thunder, snow);
            Vec3 at = camera.position();
            String biome = level.getBiome(camera.blockPosition()).unwrapKey().map(key -> key.identifier().toString()).orElse("");
            TranslatorRegistry.INSTANCE.blendWeather(at.x, at.y, at.z, level.dimension().identifier().toString(), biome, BLEND);
        }
        return BLEND;
    }

    /** Where the translators' lightning goes (the renderer's flash, as for a bolt of Minecraft's), and whether the renderer's picture is shown. */
    static void connect(BridgeConnection connection) {
        TranslatorRegistry.INSTANCE.lightning = (x, y, z) -> connection.sendUrgent(BridgeProtocol.lightning(x, y, z, System.nanoTime()));
        TranslatorRegistry.INSTANCE.rendererShowing = () -> connection.isConnected() && Minecraft.getInstance().level != null;
        SceneQueryStore.INSTANCE.link = new SceneQueryStore.Link() {
            @Override
            public boolean showing() {
                return connection.isConnected() && Minecraft.getInstance().level != null;
            }

            @Override
            public int generation() {
                return connection.generation();
            }

            @Override
            public int epoch() {
                return connection.epoch();
            }

            @Override
            public void send(byte[] frame) {
                connection.sendUrgent(frame);
            }
        };
    }
}
