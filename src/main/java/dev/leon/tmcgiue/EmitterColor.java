package dev.leon.tmcgiue;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * The colour of the light a block gives. Minecraft has no colour for block light (only the dimension's tint), so it comes from, in this order:
 * <ol>
 * <li>an active translator's block colour override;</li>
 * <li>config/tmcgi-ue-bridge-lights.properties, written the way Iris shader packs write block.properties, with a colour in the key:
 *     {@code light.ff2010 = minecraft:redstone_torch minecraft:redstone_wall_torch minecraft:lantern:hanging=true}. Entries are block ids, optionally followed by
 *     {@code :property=value} conditions on the block state. The colours themselves are not part of Iris (a shader pack keeps them in its own code).</li>
 * <li>for blocks of Minecraft, the colours of TMCGI v2 (by block name, with soul wall torches and redstone wall torches included);</li>
 * <li>for blocks of mods and the rest: the brightest pixels of the block's particle sprite, weighted by brightness cubed;</li>
 * <li>nothing (-1): the renderer then uses the dimension's tint.</li>
 * </ol>
 * Client thread only.
 */
final class EmitterColor {
    private static final Field ORIGINAL_IMAGE = originalImageField();
    private static final IdentityHashMap<BlockState, Integer> CACHE = new IdentityHashMap<>();
    private static final Map<String, List<Override>> OVERRIDES = new HashMap<>();
    private static boolean overridesLoaded;

    /** One line's colour for a block id, with the state properties it needs (all of them equal). */
    private record Override(Map<String, String> conditions, int color) {
    }

    private EmitterColor() {
    }

    private static Field originalImageField() {
        try {
            Field field = SpriteContents.class.getDeclaredField("originalImage");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** 0xRRGGBB, or -1 when nothing says a colour (the renderer then uses the dimension's tint). */
    static int of(BlockState state) {
        Map<String, Integer> rules = dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.blockColors();
        if (!rules.isEmpty()) {
            Integer override = rules.get(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            if (override != null) return override;
        }
        Integer cached = CACHE.get(state);
        if (cached != null) {
            return cached;
        }
        int color = compute(state);
        CACHE.put(state, color);
        if (CACHE.size() <= 120) {
            TmcgiUeBridgeClient.LOGGER.info("Light colour of {}: {}", BlockStateNames.of(state), color < 0 ? "none (dimension tint)" : String.format("#%06X", color));
        }
        return color;
    }

    private static int compute(BlockState state) {
        loadOverrides();
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        List<Override> overrides = OVERRIDES.get(key.toString());
        if (overrides != null) {
            for (Override override : overrides) {
                if (matches(state, override.conditions)) {
                    return override.color;
                }
            }
        }
        if (key.getNamespace().equals("minecraft")) {
            int vanilla = vanilla(key.getPath());
            if (vanilla >= 0) {
                return vanilla;
            }
        }
        return fromTexture(state);
    }

    private static boolean matches(BlockState state, Map<String, String> conditions) {
        for (Map.Entry<String, String> condition : conditions.entrySet()) {
            boolean found = false;
            for (Property<?> property : state.getProperties()) {
                if (property.getName().equals(condition.getKey())) {
                    found = valueName(state, property).equals(condition.getValue());
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String valueName(BlockState state, Property<?> property) {
        return ((Property) property).getName(state.getValue(property));
    }

    private static int rgb(float red, float green, float blue) {
        return Math.round(red * 255) << 16 | Math.round(green * 255) << 8 | Math.round(blue * 255);
    }

    /** The colours of TMCGI v2, by block name, in its order. -1 for a block it has no entry for. */
    private static int vanilla(String path) {
        boolean soul = path.contains("soul_");
        if (soul && (path.contains("torch") || path.contains("lantern") || path.contains("fire") || path.contains("campfire"))) {
            return rgb(0.22f, 0.66f, 1.0f);
        }
        // Copper's flame is green, in every state of oxidation and waxed too. The colour of the flame's bright pixels.
        if (path.contains("copper") && (path.contains("torch") || path.contains("lantern"))) {
            return rgb(0.6f, 1.0f, 0.6f);
        }
        if (path.contains("sea_lantern") || path.contains("end_rod")) {
            return rgb(0.58f, 0.86f, 1.0f);
        }
        if (path.contains("pearlescent_froglight")) {
            return rgb(1.0f, 0.64f, 0.88f);
        }
        if (path.contains("verdant_froglight")) {
            return rgb(0.64f, 1.0f, 0.62f);
        }
        if (path.contains("ochre_froglight") || path.contains("shroomlight")) {
            return rgb(1.0f, 0.62f, 0.28f);
        }
        if (path.contains("redstone") && path.contains("torch")) {
            return rgb(1.0f, 0.12f, 0.05f);
        }
        if (path.contains("redstone_lamp")) {
            return rgb(1.0f, 0.46f, 0.18f);
        }
        if (path.contains("glowstone") || path.contains("jack_o_lantern") || path.contains("lantern") || path.contains("torch") || path.contains("campfire") || path.contains("fire")) {
            return rgb(1.0f, 0.64f, 0.3f);
        }
        return -1;
    }

    /** The brightest pixels of the block's particle sprite, weighted by brightness cubed, strongest component to 1 then a quarter of the way to white. */
    private static int fromTexture(BlockState state) {
        if (ORIGINAL_IMAGE == null) {
            return -1;
        }
        try {
            TextureAtlasSprite sprite = Minecraft.getInstance().getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
            NativeImage image = (NativeImage) ORIGINAL_IMAGE.get(sprite.contents());
            // An animated texture is a strip of frames: the first one is enough.
            int width = image.getWidth();
            int height = Math.min(image.getHeight(), width);
            double sumR = 0;
            double sumG = 0;
            double sumB = 0;
            double sumWeight = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int argb = image.getPixel(x, y);
                    if ((argb >>> 24) < 128) {
                        continue;
                    }
                    double r = (argb >> 16 & 255) / 255.0;
                    double g = (argb >> 8 & 255) / 255.0;
                    double b = (argb & 255) / 255.0;
                    double brightness = Math.max(r, Math.max(g, b));
                    double weight = brightness * brightness * brightness;
                    sumR += r * weight;
                    sumG += g * weight;
                    sumB += b * weight;
                    sumWeight += weight;
                }
            }
            if (sumWeight <= 0) {
                return -1;
            }
            double r = sumR / sumWeight;
            double g = sumG / sumWeight;
            double b = sumB / sumWeight;
            double max = Math.max(r, Math.max(g, b));
            if (max < 0.05) {
                return -1;
            }
            int red = (int) Math.round((0.25 + 0.75 * r / max) * 255);
            int green = (int) Math.round((0.25 + 0.75 * g / max) * 255);
            int blue = (int) Math.round((0.25 + 0.75 * b / max) * 255);
            return red << 16 | green << 8 | blue;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    /** config/tmcgi-ue-bridge-lights.properties: {@code light.RRGGBB = id id:prop=value ...}, see the class comment. Read once. */
    private static void loadOverrides() {
        if (overridesLoaded) {
            return;
        }
        overridesLoaded = true;
        Path file = FabricLoader.getInstance().getConfigDir().resolve("tmcgi-ue-bridge-lights.properties");
        if (!Files.exists(file)) {
            return;
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        } catch (IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("Cannot read {}: {}", file, e.toString());
            return;
        }
        int entries = 0;
        for (String name : properties.stringPropertyNames()) {
            if (!name.startsWith("light.")) {
                continue;
            }
            int color;
            try {
                color = Integer.parseInt(name.substring("light.".length()).trim(), 16) & 0xFFFFFF;
            } catch (NumberFormatException e) {
                TmcgiUeBridgeClient.LOGGER.warn("{}: '{}' is not a light.RRGGBB colour", file, name);
                continue;
            }
            for (String entry : properties.getProperty(name).trim().split("\\s+")) {
                if (entry.isEmpty()) {
                    continue;
                }
                String[] parts = entry.split(":");
                int next;
                String id;
                if (parts.length >= 2 && !parts[1].contains("=")) {
                    id = parts[0] + ":" + parts[1];
                    next = 2;
                } else {
                    id = "minecraft:" + parts[0];
                    next = 1;
                }
                Map<String, String> conditions = new HashMap<>();
                for (int i = next; i < parts.length; i++) {
                    int equals = parts[i].indexOf('=');
                    if (equals > 0) {
                        conditions.put(parts[i].substring(0, equals), parts[i].substring(equals + 1));
                    }
                }
                OVERRIDES.computeIfAbsent(id, k -> new ArrayList<>()).add(new Override(conditions, color));
                entries++;
            }
        }
        TmcgiUeBridgeClient.LOGGER.info("{} light colours for {} blocks read from {}", entries, OVERRIDES.size(), file);
    }
}
