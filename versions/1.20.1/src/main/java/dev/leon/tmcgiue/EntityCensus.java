package dev.leon.tmcgiue;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.TreeMap;

/**
 * A read-only look at what Minecraft draws besides the terrain: how many calls of each kind per frame, which model classes
 * with how many parts, and how many entities of each type. Logged every five seconds, only when the environment
 * variable TMCGI_CENSUS is set. Nothing is changed.
 *
 * <p>1.20.1 PORT: 26.3 counts the submits into Minecraft's SubmitNodeStorage (SubmitNodeStorageMixin) and reads the entity render states.
 * 1.20.1 has neither: renderers draw at once into the buffer source they are given. The census counts the calls of Minecraft's own drawing
 * of the world at their start instead (EntityRenderDispatcherMixin, BlockEntityRenderDispatcherMixin, EntityRendererMixin, MobRendererMixin,
 * ItemRendererMixin, BlockRenderDispatcherMixin, FontMixin, ParticleEngineMixin), leaving out EntityCapture's own run of the same code
 * (its buffer source). Kinds, as 26.3's: entity (per type) and its model (the renderer's model class; parts where the model has one root,
 * HierarchicalModel; the render type is chosen inside the renderer on 1.20.1 and is not counted), block entity, item, block model,
 * shadow, name tag, flame, leash, text, particles (one call of the particle engine per frame). There is no call for custom geometry
 * (a mod's own vertices go straight into a buffer) and no render state to count at the frame's start.
 */
public final class EntityCensus {
    public static final boolean ENABLED = System.getenv("TMCGI_CENSUS") != null;
    private static final Map<String, Integer> CALLS = new TreeMap<>();
    private static final Map<String, Integer> MODELS = new TreeMap<>();
    private static final Map<String, Integer> TYPES = new TreeMap<>();
    private static int frames;
    /** Set by GameRendererMixin while Minecraft draws the world (renderLevel): the interface's items, text and entities are not counted, as in 26.3. */
    public static boolean inLevel;
    private static long windowStart = System.nanoTime();

    private EntityCensus() {
    }

    /** Whether a call drawing into this buffer source is Minecraft's own drawing of the world (not EntityCapture's). */
    private static boolean counted(MultiBufferSource source) {
        return ENABLED && inLevel && !EntityCapture.capturing(source);
    }

    public static void call(String kind, MultiBufferSource source) {
        if (counted(source)) {
            CALLS.merge(kind, 1, Integer::sum);
        }
    }

    /** An entity Minecraft draws: its type, and its renderer's model. */
    public static void entity(Entity entity, EntityRenderer<?> renderer, MultiBufferSource source) {
        if (!counted(source)) {
            return;
        }
        CALLS.merge("entity", 1, Integer::sum);
        TYPES.merge(String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType())), 1, Integer::sum);
        if (renderer instanceof RenderLayerParent<?, ?> parent) {
            Model model = parent.getModel();
            String parts = model instanceof HierarchicalModel<?> hierarchical ? Long.toString(hierarchical.root().getAllParts().count()) : "?";
            MODELS.merge(model.getClass().getName() + " parts=" + parts, 1, Integer::sum);
            CALLS.merge("model", 1, Integer::sum);
        }
    }

    public static void blockEntity(MultiBufferSource source) {
        if (counted(source)) {
            CALLS.merge("block entity", 1, Integer::sum);
            TYPES.merge("(block entities)", 1, Integer::sum);
        }
    }

    /** Once per rendered frame. */
    public static void frame() {
        if (!ENABLED) {
            return;
        }
        frames++;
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
