package dev.leon.tmcgi.geckolib;

import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoLocator;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.geckolib.constant.DataTickets;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.geckolib.renderer.layer.builtin.BlockAndItemGeoLayer;
import com.geckolib.renderer.layer.builtin.ItemArmorGeoLayer;
import com.geckolib.renderer.layer.builtin.ItemInHandGeoLayer;
import com.geckolib.renderer.layer.builtin.TextureLayerGeoLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.leon.tmcgiue.api.Channel;
import dev.leon.tmcgiue.api.Material;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Rig;
import dev.leon.tmcgiue.api.RigInstance;
import dev.leon.tmcgiue.api.Translator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * GeckoLib entities as TMCGI rigs (render thread only).
 *
 * <p><b>The skeleton</b> (once per GeckoLib model): a rig bone per GeoBone, in GeckoLib's tree; a bone's mesh is its cubes, each cube's own pivot and rotation baked
 * into its vertices (model space, blocks: as the vertices are before GeckoLib's bone matrices). Layer 0 is the texture, layer 1 the glow mask when the renderer has
 * one: an AutoGlowingGeoLayer, or any other TextureLayerGeoLayer that draws the model again with the "eyes" render type (full bright, like a spider's eyes; The
 * Graveyard's GraveyardEyesLayer is one). Locators become sockets.
 *
 * <p><b>The pose</b> (every render pass of an entity): when GeckoLib has set up the pass (RenderPassInfo.captureModelRenderPose), the translator runs GeckoLib's own
 * bone walk once more under GeckoLib's posed state (renderPosed), with no vertex output, and reads each bone's matrix at CuboidGeoBone.render; the cubes are not
 * drawn in that walk. The matrix is camera relative; moved by (camera - entity) it is relative to the entity, which is what the rig instance follows. Bones the walk
 * does not reach (their parent hides its children) and bones GeckoLib hides are hidden. Bone position listeners still fire in that walk, so mods that place
 * particles or items on bones keep working.
 *
 * <p><b>The mod's own drawing</b>: while TMCGI's renderer is shown, the cubes of a pass the translator showed as a rig are skipped (TMCGI then records nothing of
 * them). Otherwise GeckoLib draws as always.
 *
 * <p><b>Left to TMCGI's capture</b>: block entities, items and armour drawn by GeckoLib; entities whose renderer has a render layer other than one glow mask and
 * the item layers, or a texture layer whose render type is not "eyes" (its look could not be reproduced); entity types another translator claimed.
 */
public final class GeckoRigs {
    private static Translator translator;

    /** A GeckoLib model as a rig: its bones' indices. */
    private record ModelRig(Rig rig, Map<GeoBone, Integer> index, int bones) {
    }

    /**
     * A renderer the translator can show: its glow mask layer, if any (an AutoGlowingGeoLayer, or a TextureLayerGeoLayer that is checked to draw with the "eyes"
     * render type when first shown: checkGlow).
     */
    private record Support(boolean supported, GeoRenderLayer<?, ?, ?> glow, boolean checkGlow) {
    }

    private static final class Shown {
        RigInstance instance;
        ModelRig rig;
        long seen;
    }

    /** The translator's own bone walk in progress. */
    private record Capture(RenderPassInfo<?> info, ModelRig rig, RigInstance instance, float dx, float dy, float dz) {
    }

    private static final Map<BakedGeoModel, ModelRig> RIGS = new IdentityHashMap<>();
    private static final Map<BakedGeoModel, ModelRig> GLOW_RIGS = new IdentityHashMap<>();
    private static final Map<Object, Support> SUPPORT = new IdentityHashMap<>();
    private static final Set<RenderPassInfo<?>> HANDLED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Integer, Shown> SHOWN = new HashMap<>();
    private static final Map<Identifier, Integer> TEXTURES = new HashMap<>();
    private static final Set<String> WARNED = new java.util.HashSet<>();
    private static final float[] MATRIX = new float[16];
    private static final VertexConsumer DISCARD = (VertexConsumer) Proxy.newProxyInstance(GeckoRigs.class.getClassLoader(), new Class<?>[]{VertexConsumer.class},
        (proxy, method, args) -> {
            if (method.isDefault()) {
                return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
            }
            return method.getReturnType() == VertexConsumer.class ? proxy : null;
        });
    private static Method glowTexture;
    private static Method layerRenderType;
    private static Capture capture;
    private static int nextRig;
    private static Object level;

    private GeckoRigs() {
    }

    static void start(Translator t) {
        translator = t;
    }

    /** Called by RenderPassInfoMixin: the pass is set up, its model is about to be submitted. */
    public static void posed(RenderPassInfo<?> info) {
        Translator t = translator;
        if (t == null || !t.active() || capture != null) {
            return;
        }
        try {
            show(t, info);
        } catch (RuntimeException | LinkageError e) {
            capture = null;
            t.reportError(e);
        }
    }

    /**
     * Called by CuboidGeoBoneMixin at the start of a bone's drawing: reads its matrix in the translator's own walk. True: skip the bone's cubes (the translator's walk,
     * or a pass shown as a rig while TMCGI's renderer is shown).
     */
    public static boolean bone(CuboidGeoBone bone, RenderPassInfo<?> info, PoseStack poseStack) {
        Capture c = capture;
        if (c != null && c.info == info) {
            Integer index = c.rig.index.get(bone);
            if (index != null && (bone.frameSnapshot == null || !bone.frameSnapshot.isHidden())) {
                poseStack.last().pose().get(MATRIX);
                MATRIX[12] += c.dx;
                MATRIX[13] += c.dy;
                MATRIX[14] += c.dz;
                c.instance.poseModel(index, MATRIX).hidden(index, false);
            }
            return true;
        }
        Translator t = translator;
        return t != null && !HANDLED.isEmpty() && HANDLED.contains(info) && t.active() && t.rendererShowing();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void show(Translator t, RenderPassInfo<?> info) {
        if (!(info.renderState() instanceof EntityRenderState state) || info.model().isMissingno()) {
            return;
        }
        Identifier type = BuiltInRegistries.ENTITY_TYPE.getKey(state.entityType);
        String claimant = type == null ? null : t.claimant(Channel.ENTITIES, type.toString());
        if (claimant != null && !claimant.equals(t.id())) {
            return;
        }
        GeoRenderState geo = info.renderState();
        Long instanceId = geo.getOrDefaultGeckolibData(DataTickets.ANIMATABLE_INSTANCE_ID, (Long) null);
        if (instanceId == null) {
            return;
        }
        Support support = support(info.renderer(), type);
        if (!support.supported) {
            return;
        }
        GeoRenderer renderer = info.renderer();
        Identifier texture = renderer.getTextureLocation(geo);
        Identifier glow = support.glow == null ? null : glowTexture(support.glow, geo);
        if (glow != null && support.checkGlow && !drawsAsEyes(support.glow, geo, glow)) {
            // A texture layer drawn some other way (a cutout overlay, a translucent one): not a glow mask, its look is not reproduced.
            SUPPORT.put(renderer, new Support(false, null, false));
            if (WARNED.add(String.valueOf(type))) {
                GeckoLibTranslator.LOGGER.info("[GeckoLib-TMCGI] {} is left to TMCGI's capture: its texture layer {} does not draw with the eyes render type", type,
                    support.glow.getClass().getName());
            }
            return;
        }
        ModelRig rig = rig(t, info.model(), texture, glow != null);
        int entity = instanceId.intValue();
        Shown shown = SHOWN.computeIfAbsent(entity, k -> new Shown());
        if (shown.instance == null || shown.rig != rig) {
            if (shown.instance != null) {
                shown.instance.remove();
            }
            shown.instance = t.rigInstance("entity/" + entity, rig.rig).attachToEntity(entity);
            shown.rig = rig;
        }
        shown.seen = System.nanoTime();
        RigInstance instance = shown.instance;
        for (int bone = 0; bone < rig.bones; bone++) {
            instance.hidden(bone, true);
        }
        Vec3 camera = info.cameraState().pos;
        capture = new Capture(info, rig, instance, (float) (camera.x - state.x), (float) (camera.y - state.y), (float) (camera.z - state.z));
        try {
            walk((RenderPassInfo) info);
        } finally {
            capture = null;
        }
        int overlay = info.packedOverlay();
        instance.texture(0, texture(t, texture)).texture(1, glow == null ? -1 : texture(t, glow)).color(info.renderColor())
            .overlay((overlay & 0xFFFF) / 15.0f, (overlay >>> 16) < 8).visible(!state.isInvisible).commit();
        HANDLED.add(info);
    }

    /** GeckoLib's bone walk under its posed state, with no vertex output: BakedGeoModel.render calls positionAndRender for every top level bone. */
    private static <R extends GeoRenderState> void walk(RenderPassInfo<R> info) {
        info.renderPosed(() -> info.model().render(info, DISCARD, info.packedLight(), info.packedOverlay(), info.renderColor()));
    }

    private static Support support(GeoRenderer<?, ?, ?> renderer, Identifier type) {
        Support support = SUPPORT.get(renderer);
        if (support == null) {
            GeoRenderLayer<?, ?, ?> glow = null;
            boolean checkGlow = false;
            String unsupported = null;
            for (GeoRenderLayer<?, ?, ?> layer : renderer.getRenderLayers()) {
                if (layer instanceof ItemArmorGeoLayer<?, ?, ?> || layer instanceof BlockAndItemGeoLayer<?, ?, ?> || layer instanceof ItemInHandGeoLayer<?, ?, ?>) {
                    continue;
                }
                if (layer instanceof TextureLayerGeoLayer<?, ?, ?> && glow == null) {
                    // The model drawn again with another texture: a glow mask when it is GeckoLib's own, or when its render type is "eyes" (checked when shown).
                    glow = layer;
                    checkGlow = !(layer instanceof AutoGlowingGeoLayer<?, ?, ?>);
                } else {
                    unsupported = layer.getClass().getName();
                }
            }
            support = unsupported == null ? new Support(true, glow, checkGlow) : new Support(false, null, false);
            SUPPORT.put(renderer, support);
            if (unsupported != null && WARNED.add(String.valueOf(type))) {
                GeckoLibTranslator.LOGGER.info("[GeckoLib-TMCGI] {} is left to TMCGI's capture: its renderer has the render layer {}", type, unsupported);
            }
        }
        return support;
    }

    /** Whether a texture layer draws with the "eyes" render type (RenderTypes keeps one per texture, so the same texture gives an equal render type). */
    private static boolean drawsAsEyes(GeoRenderLayer<?, ?, ?> layer, GeoRenderState state, Identifier texture) {
        try {
            if (layerRenderType == null) {
                layerRenderType = TextureLayerGeoLayer.class.getDeclaredMethod("getRenderType", GeoRenderState.class);
                layerRenderType.setAccessible(true);
            }
            RenderType type = (RenderType) layerRenderType.invoke(layer, state);
            return type != null && type.equals(RenderTypes.eyes(texture));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("TextureLayerGeoLayer.getRenderType", e);
        }
    }

    private static Identifier glowTexture(GeoRenderLayer<?, ?, ?> layer, GeoRenderState state) {
        try {
            if (glowTexture == null) {
                // Declared by TextureLayerGeoLayer; AutoGlowingGeoLayer and the mods' own layers override it, and the call goes to their override.
                glowTexture = TextureLayerGeoLayer.class.getDeclaredMethod("getTextureResource", GeoRenderState.class);
                glowTexture.setAccessible(true);
            }
            return (Identifier) glowTexture.invoke(layer, state);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("TextureLayerGeoLayer.getTextureResource", e);
        }
    }

    private static int texture(Translator t, Identifier location) {
        return TEXTURES.computeIfAbsent(location, l -> t.texture(l.toString()));
    }

    /** The rig of a GeckoLib model (made once; glow: with the glow mask layer). */
    private static ModelRig rig(Translator t, BakedGeoModel model, Identifier texture, boolean glow) {
        Map<BakedGeoModel, ModelRig> rigs = glow ? GLOW_RIGS : RIGS;
        ModelRig made = rigs.get(model);
        if (made != null) {
            return made;
        }
        Rig rig = t.rig("model/" + nextRig++);
        Map<GeoBone, Integer> index = new IdentityHashMap<>();
        int handle = texture(t, texture);
        for (GeoBone top : model.topLevelBones()) {
            add(rig, index, top, -1, handle, glow);
        }
        if (glow) {
            rig.layer(1, Material.OPAQUE, true);
        }
        made = new ModelRig(rig, index, rig.boneCount());
        rigs.put(model, made);
        return made;
    }

    private static void add(Rig rig, Map<GeoBone, Integer> index, GeoBone bone, int parent, int texture, boolean glow) {
        if (rig.boneCount() >= Rig.MAX_BONES) {
            return;
        }
        // GeckoLib's bone names are unique in a model; the index makes them so anyway.
        int at = rig.bone(bone.name() + "#" + rig.boneCount(), parent);
        index.put(bone, at);
        if (bone instanceof CuboidGeoBone cuboid && cuboid.cubes.length > 0) {
            Mesh mesh = cubes(cuboid, texture);
            rig.mesh(at, 0, mesh);
            if (glow) {
                rig.mesh(at, 1, mesh);
            }
        }
        for (GeoLocator locator : bone.locators()) {
            rig.socket(locator.name(), at, locator.offsetX() / 16.0f, locator.offsetY() / 16.0f, locator.offsetZ() / 16.0f);
        }
        for (GeoBone child : bone.children()) {
            add(rig, index, child, at, texture, glow);
        }
    }

    /** A bone's cubes in model space: each cube's own pivot and rotation (GeoCube.render applies them before its quads) baked into the vertices. */
    private static Mesh cubes(CuboidGeoBone bone, int texture) {
        Mesh mesh = new Mesh();
        Vector4f v = new Vector4f();
        float[] corners = new float[20];
        for (GeoCube cube : bone.cubes) {
            PoseStack local = new PoseStack();
            cube.translateToPivotPoint(local);
            cube.rotate(local);
            cube.translateAwayFromPivotPoint(local);
            Matrix4f m = local.last().pose();
            for (GeoQuad quad : cube.quads()) {
                if (quad == null || quad.vertices().length != 4) {
                    continue;
                }
                for (int corner = 0; corner < 4; corner++) {
                    GeoVertex vertex = quad.vertices()[corner];
                    m.transform(v.set(vertex.posX(), vertex.posY(), vertex.posZ(), 1.0f));
                    corners[corner * 5] = v.x;
                    corners[corner * 5 + 1] = v.y;
                    corners[corner * 5 + 2] = v.z;
                    corners[corner * 5 + 3] = vertex.texU();
                    corners[corner * 5 + 4] = vertex.texV();
                }
                mesh.quad(texture, corners);
            }
        }
        return mesh;
    }

    /** Client tick: lets go of the instances of entities that are gone (not drawn for 5 s, or no longer in the level) and of everything when the level changes. */
    static void tick(Minecraft minecraft) {
        if (translator == null) {
            return;
        }
        if (minecraft.level != level) {
            level = minecraft.level;
            for (Shown shown : SHOWN.values()) {
                if (shown.instance != null) {
                    shown.instance.remove();
                }
            }
            SHOWN.clear();
            return;
        }
        long now = System.nanoTime();
        for (Iterator<Map.Entry<Integer, Shown>> it = SHOWN.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Shown> entry = it.next();
            Shown shown = entry.getValue();
            if (now - shown.seen > 5_000_000_000L || minecraft.level == null || minecraft.level.getEntity(entry.getKey()) == null) {
                if (shown.instance != null) {
                    shown.instance.remove();
                }
                it.remove();
            }
        }
        // A resource reload makes new models: past many, start over.
        if (RIGS.size() + GLOW_RIGS.size() > 512) {
            List<ModelRig> all = new ArrayList<>(RIGS.values());
            all.addAll(GLOW_RIGS.values());
            RIGS.clear();
            GLOW_RIGS.clear();
            SHOWN.clear();
            for (ModelRig rig : all) {
                rig.rig.remove();
            }
        }
    }
}
