package dev.leon.tmcgiue;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.LevelRenderState;

import java.util.Map;
import java.util.TreeMap;

/**
 * A read-only look at what Minecraft submits for drawing besides the terrain: how many calls of each kind per frame, which model classes
 * with how many parts and which render types, and how many entities of each type. Logged every five seconds, only when the environment
 * variable TMCGI_CENSUS is set. Nothing is changed.
 */
public final class EntityCensus {
    private static final boolean ENABLED = System.getenv("TMCGI_CENSUS") != null;
    private static final Map<String, Integer> CALLS = new TreeMap<>();
    private static final Map<String, Integer> MODELS = new TreeMap<>();
    private static final Map<String, Integer> TYPES = new TreeMap<>();
    private static int frames;
    private static long windowStart = System.nanoTime();

    private EntityCensus() {
    }

    public static void call(String kind) {
        if (ENABLED) {
            CALLS.merge(kind, 1, Integer::sum);
        }
    }

    public static void model(Model<?> model, RenderType renderType) {
        if (!ENABLED) {
            return;
        }
        CALLS.merge("submitModel", 1, Integer::sum);
        String key = model.getClass().getName() + " parts=" + model.allParts().size() + " type=" + renderType;
        MODELS.merge(key, 1, Integer::sum);
    }

    /** At the start of the frame's rendering: what the extraction has put into the render state. */
    public static void head(LevelRenderState state) {
        if (ENABLED) {
            CALLS.merge("entity states at render start", state.entityRenderStates.size(), Integer::sum);
            CALLS.merge("block entity states at render start", state.blockEntityRenderStates.size(), Integer::sum);
            CALLS.merge("lastEntityRenderStateCount", state.lastEntityRenderStateCount, Integer::sum);
        }
    }

    /** Once per rendered frame. */
    public static void frame(LevelRenderState state) {
        if (!ENABLED) {
            return;
        }
        frames++;
        for (EntityRenderState entity : state.entityRenderStates) {
            TYPES.merge(String.valueOf(entity.entityType), 1, Integer::sum);
        }
        TYPES.merge("(block entities)", state.blockEntityRenderStates.size(), Integer::sum);
        long now = System.nanoTime();
        if (now - windowStart < 5_000_000_000L || frames == 0) {
            return;
        }
        TmcgiUeBridgeClient.LOGGER.info("Census over {} frames (per frame):", frames);
        CALLS.forEach((k, v) -> TmcgiUeBridgeClient.LOGGER.info("  call {}: {}", k, String.format("%.2f", v / (double) frames)));
        MODELS.forEach((k, v) -> TmcgiUeBridgeClient.LOGGER.info("  model {}: {}", k, String.format("%.2f", v / (double) frames)));
        TYPES.forEach((k, v) -> TmcgiUeBridgeClient.LOGGER.info("  entity {}: {}", k, String.format("%.2f", v / (double) frames)));
        CALLS.clear();
        MODELS.clear();
        TYPES.clear();
        frames = 0;
        windowStart = now;
    }
}
