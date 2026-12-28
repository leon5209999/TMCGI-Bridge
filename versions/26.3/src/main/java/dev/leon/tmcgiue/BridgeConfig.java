package dev.leon.tmcgiue;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** config/tmcgi-ue-bridge.properties, written with the defaults on first start. */
final class BridgeConfig {
    boolean enabled = true;
    String host = "127.0.0.1";
    int port = 9477;
    /** Chunks around the camera that are sent, as the largest of the x and z distances. */
    int radiusChunks = 6;
    /** Follow Minecraft's render distance (the video setting, as the server allows it) instead of using radiusChunks. */
    boolean followRenderDistance = true;
    /** The most chunks around the camera that are sent when following the render distance: the renderer's cost grows with the square of this. */
    int maxRadiusChunks = 32;
    /** Start the renderer that sits next to the jar (see RendererLauncher). */
    boolean launch = true;
    /** A renderer to start instead of looking for one next to the jar: a .app, a program, or a path relative to the jar's folder. */
    String rendererPath = "";
    /** Extra switches for the renderer, separated by spaces. */
    String rendererArguments = "";
    /** Show the far terrain that Distant Horizons has (only when it is installed). */
    boolean lod = true;
    /** The most chunks around the camera that the far terrain reaches (Distant Horizons' own distance, when that is smaller). */
    int lodMaxChunks = 256;
    /** Read the lights of the saved world (single player) and send them, to be drawn far away as points of light (FarLights). */
    boolean farLights = true;
    /**
     * Also record what mods draw with submitCustomGeometry (their own vertices, through a VertexConsumer) and send it as shapes. On by default. A mesh that
     * changes every frame is sent in place of its shape every frame (see MeshCache), up to a limit per frame.
     */
    boolean captureCustomGeometry = true;
    /** Particle types that are not made at all (their ids, separated by commas): minecraft:rain is the splash of rain on the ground, which the renderer's weather has itself. */
    String hiddenParticles = "minecraft:rain";

    static BridgeConfig load() {
        BridgeConfig config = new BridgeConfig();
        Path file = FabricLoader.getInstance().getConfigDir().resolve("tmcgi-ue-bridge.properties");
        Properties properties = new Properties();
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                properties.load(in);
            } catch (IOException e) {
                TmcgiUeBridgeClient.LOGGER.warn("Cannot read {}: {}", file, e.toString());
            }
        }
        config.enabled = Boolean.parseBoolean(properties.getProperty("enabled", Boolean.toString(config.enabled)));
        config.host = properties.getProperty("host", config.host).trim();
        config.port = parseInt(properties.getProperty("port"), config.port);
        config.radiusChunks = Math.max(1, Math.min(32, parseInt(properties.getProperty("radiusChunks"), config.radiusChunks)));
        config.followRenderDistance = Boolean.parseBoolean(properties.getProperty("radius.follow", Boolean.toString(config.followRenderDistance)));
        config.maxRadiusChunks = Math.max(2, Math.min(64, parseInt(properties.getProperty("radius.max"), config.maxRadiusChunks)));
        config.launch = Boolean.parseBoolean(properties.getProperty("launch", Boolean.toString(config.launch)));
        config.rendererPath = properties.getProperty("renderer.path", config.rendererPath).trim();
        config.rendererArguments = properties.getProperty("renderer.arguments", config.rendererArguments).trim();
        config.hiddenParticles = properties.getProperty("particles.hidden", config.hiddenParticles).trim();
        config.lod = Boolean.parseBoolean(properties.getProperty("lod", Boolean.toString(config.lod)));
        config.captureCustomGeometry = Boolean.parseBoolean(properties.getProperty("capture.customGeometry", Boolean.toString(config.captureCustomGeometry)));
        config.lodMaxChunks = Math.max(32, Math.min(512, parseInt(properties.getProperty("lod.maxChunks"), config.lodMaxChunks)));
        config.farLights = Boolean.parseBoolean(properties.getProperty("farLights", Boolean.toString(config.farLights)));

        properties.setProperty("enabled", Boolean.toString(config.enabled));
        properties.setProperty("host", config.host);
        properties.setProperty("port", Integer.toString(config.port));
        properties.setProperty("radiusChunks", Integer.toString(config.radiusChunks));
        properties.setProperty("radius.follow", Boolean.toString(config.followRenderDistance));
        properties.setProperty("radius.max", Integer.toString(config.maxRadiusChunks));
        properties.setProperty("launch", Boolean.toString(config.launch));
        properties.setProperty("renderer.path", config.rendererPath);
        properties.setProperty("renderer.arguments", config.rendererArguments);
        properties.setProperty("particles.hidden", config.hiddenParticles);
        properties.setProperty("lod", Boolean.toString(config.lod));
        properties.setProperty("capture.customGeometry", Boolean.toString(config.captureCustomGeometry));
        properties.setProperty("lod.maxChunks", Integer.toString(config.lodMaxChunks));
        properties.setProperty("farLights", Boolean.toString(config.farLights));
        try (OutputStream out = Files.newOutputStream(file)) {
            properties.store(out, "TMCGI UE bridge: where the Unreal Engine renderer listens, how many chunks around the camera are sent, and whether the renderer next to the jar is started (launch, renderer.path, renderer.arguments)");
        } catch (IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot write {}: {}", file, e.toString());
        }
        return config;
    }

    /** Changes one key of the file and keeps the rest as it is. */
    static void store(String key, String value) {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("tmcgi-ue-bridge.properties");
        Properties properties = new Properties();
        try {
            if (Files.exists(file)) {
                try (InputStream in = Files.newInputStream(file)) {
                    properties.load(in);
                }
            }
            properties.setProperty(key, value);
            try (OutputStream out = Files.newOutputStream(file)) {
                properties.store(out, "TMCGI UE bridge");
            }
        } catch (IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot write {}: {}", file, e.toString());
        }
    }

    private static int parseInt(String text, int fallback) {
        try {
            return text == null ? fallback : Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
