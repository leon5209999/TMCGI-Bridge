package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.leon.tmcgiue.api.Channel;
import dev.leon.tmcgiue.core.EntityRecords;
import dev.leon.tmcgiue.core.MissedReport;
import dev.leon.tmcgiue.core.ModelStore;
import dev.leon.tmcgiue.core.RigStore;
import dev.leon.tmcgiue.core.TranslatorRegistry;
import dev.leon.tmcgiue.core.VisibilityStore;
import dev.leon.tmcgiue.core.MeshCache;
import dev.leon.tmcgiue.core.NeutralMesh;
import dev.leon.tmcgiue.core.Strips;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.io.InputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects what Minecraft would draw for entities, without drawing it. Every nearby entity goes through Minecraft's own extraction and
 * submit code, with a collector that records each model it is asked to draw: for every visible cube of the model the cube's place in the
 * world, its texture and its colour. The cube shapes and the textures are sent once, the places every frame.
 *
 * <p>Platform layer. The frame itself (records, part keys, distance tiers) is core.EntityRecords; custom geometry goes through core.MeshCache.
 *
 * <p>1.21.1 PORT: Minecraft 1.21.1 has no extraction and no submit (26.3's SubmitNodeCollector): its renderers draw at once into a MultiBufferSource. Each entity is drawn
 * by EntityRenderDispatcher.render into CaptureBuffers, which draws nothing. A model part that is drawn into it is recorded as its cubes (ModelPartMixin, the same
 * records as 26.3's submitModel gave), flames, shadows, name tags and text are taken where Minecraft draws them (EntityRenderDispatcherMixin, EntityRendererMixin,
 * FontMixin), and every other vertex (items, blocks, a mod's own drawing) is recorded as a mesh per render type (flushMeshes), as 26.3 records custom geometry.
 *
 * <p>26.3 PORTING SHEET: Level.entitiesForRendering, EntityRenderDispatcher.prepare / extractEntity / submit, BlockEntityRenderDispatcher.tryExtractRenderState / submit,
 * FirstPersonHandsAndItemsRenderer.submitHandsWithItems, every SubmitNodeCollector method handled in recorder() (their argument lists are matched by count),
 * ModelPart's private fields cubes and children, RenderType's private fields state and name, Camera.forwardVector / getFov.
 */
public final class EntityCapture {
    private static final double RANGE = 96.0;
    /** The capture that is recording now (render thread), for the mixins: null outside of capture. */
    static EntityCapture active;

    private static final java.util.Set<Object> FAILED = new java.util.HashSet<>();

    private static final java.util.Set<String> REPORTED = new java.util.HashSet<>();

    /** How long an entity that could not be recorded is left out before it is tried again. */
    private static final long FAILED_PAUSE_NANOS = 10_000_000_000L;

    private final BridgeConnection connection;
    /**
     * The entities that could not be recorded, and until when (System.nanoTime) they are left out. Minecraft makes a crash report of every exception from an entity's
     * renderer (EntityRenderDispatcher.submit), with the machine's description in it: on a Mac that runs system_profiler, about 400 ms. Tried again every frame,
     * one broken entity made the game run at 2 frames a second.
     */
    private final Map<Integer, Long> failedUntil = new java.util.HashMap<>();
    private final Map<ModelPart.Cube, Integer> cubeIds = new IdentityHashMap<>();
    /** The water mask's cube as defined with the uv of a cube of the boat (by that cube: boats of different texture sizes share the mask's model). */
    private final Map<ModelPart.Cube, Integer> maskCubeIds = new IdentityHashMap<>();
    private final List<byte[]> cubeFrames = new ArrayList<>();
    private final Map<ResourceLocation, Integer> textureIds = new HashMap<>();
    private final List<byte[]> textureFrames = new ArrayList<>();
    /** Textures made at run time whose pixels could not be read yet (a skin or cape still downloading, a mod's texture): tried again now and then, see retryTextures. */
    private final Map<Integer, PendingTexture> pendingTextures = new HashMap<>();
    /** Textures that were sent before their pixels could be read, to be sent again with them. */
    private final List<Integer> replacedTextures = new ArrayList<>();
    private static final long TEXTURE_RETRY_NANOS = 1_000_000_000L;
    private static final int TEXTURE_TRIES = 30;

    private static final class PendingTexture {
        final ResourceLocation location;
        long next;
        int tries;
        /** The texture that was registered under the name at the last try: it is read again only when that changed (a download that finished, a mod that replaced it). */
        Object tried;

        PendingTexture(ResourceLocation location, long next, Object tried) {
            this.location = location;
            this.next = next;
            this.tried = tried;
        }
    }
    /** Mesh capture: what is drawn into the buffers that is not a model part (platform), and the cache of the meshes (core). */
    private final MeshCache meshes = new MeshCache(this::defineShape);
    /** Which cubes are shapes of custom geometry (they are sent in place and urgently, see defineShape), the ones among them that were replaced since they were sent, and the per frame count that tells equal drawings of one entity apart. */
    private final java.util.BitSet customCubes = new java.util.BitSet();
    private final List<Integer> replacedCubes = new ArrayList<>();
    private final Map<Long, Integer> customOrdinals = new HashMap<>();
    private final CaptureBuffers buffers = new CaptureBuffers();
    /** The two sprites that Minecraft alternates for the flames of a burning entity, with their frames (see FlameStrip). */
    private static final ResourceLocation[] FIRE = {
        ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/fire_0.png"),
        ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/fire_1.png")};
    private static final int NO_OVERLAY = 10 << 16;
    private final FlameStrip[] flameStrips = new FlameStrip[2];
    private final Map<Long, Integer> flameCubes = new HashMap<>();
    private long gameTicks;
    /** The first person hand is recorded as an entity of this id, after the others. */
    private static final int HAND_ENTITY = Integer.MIN_VALUE + 7;
    /**
     * A particle group that is not quads (models, items, custom geometry: the elder guardian's ghost, an item being picked up, a mod's 3D particles) is recorded as a
     * stand-in entity of this id plus its place among those groups in the frame (below the rig instances' ids, far above the translators' models').
     */
    private static final int PARTICLE_GROUP_FIRST = Integer.MIN_VALUE + 0x20000000;
    /** At most this many such groups per frame. */
    private static final int MAX_PARTICLE_GROUPS = 4096;
    /** True while a particle group is recorded: its quads are ParticleCapture's. */
    private boolean recordingParticles;
    private final Map<ResourceLocation, Integer> stripFrames = new HashMap<>();
    /** Name tags: their images are drawn on a worker thread (LabelExport), each one becomes a texture, all share one quad as their cube. */
    private final LabelExport labels = new LabelExport();
    private final Map<String, Integer> labelTextures = new HashMap<>();
    private int labelCube = -1;

    /** One texture and tint of an item model: its quads as a cube, the texture, which of the item's tints colours it. */
    private record ItemPart(int cube, int texture, int tint, int flags) {
    }
    private final float[] matrix = new float[16];
    private final Map<BlockKey, List<ItemPart>> blockParts = new HashMap<>();

    /** The parts of a block model, compared by identity: Minecraft gives out the same parts for a block state every time, in a new list. */
    private static final class BlockKey {
        private final Object[] parts;

        BlockKey(List<?> list) {
            parts = list.toArray();
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof BlockKey key) || key.parts.length != parts.length) {
                return false;
            }
            for (int i = 0; i < parts.length; i++) {
                if (key.parts[i] != parts[i]) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            int hash = parts.length;
            for (Object part : parts) {
                hash = hash * 31 + System.identityHashCode(part);
            }
            return hash;
        }
    }

    private static final net.minecraft.core.Direction[] CULLS = {null, net.minecraft.core.Direction.DOWN, net.minecraft.core.Direction.UP, net.minecraft.core.Direction.NORTH,
        net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST, net.minecraft.core.Direction.EAST};

    private int sentGeneration = -1;
    private int sentCubes;
    private int sentTextures;

    /**
     * The entity frame being written (core, version free): records, stable part keys and the distance tiers (an entity past NEAR blocks is recorded every 3 frames in
     * the view, past MID every 8, outside the view every 30; in the other frames its last records go again, moved by the camera). An entity with custom geometry is
     * recorded in every frame.
     */
    private final EntityRecords out = new EntityRecords();
    /** What is being recorded (an Entity, a BlockEntity, or "hand"): its type names it in the missed report and in inspect notes. */
    private Object currentSource = "hand";
    private static final int NO_INSPECT = Integer.MIN_VALUE + 1;
    /** /tmcgi inspect: the id whose drawing is written down in the next frame (an entity id or blockEntityId), and who gets the notes. */
    private volatile int inspectId = NO_INSPECT;
    private volatile java.util.function.Consumer<Map<String, Object>> inspectDone;
    private Map<String, Object> inspectNotes;
    private List<Object> inspectCalls;
    private boolean customThisEntity;
    private long statsStart;
    private long statsFrames;
    private int currentEntity;
    /** The texture of the last model that the entity being recorded drew (-1 before the first), for the water mask. */
    private int lastModelTexture = -1;
    /** The last model that the entity being recorded drew (null before the first): the water mask takes its uv from the cube of it that has the mask's size. */
    private final List<ModelPart> lastRoots = new ArrayList<>();
    /** The model parts drawn with the render type and sprite of currentPartKey: the water mask's model before it is these. */
    private final List<ModelPart> currentRoots = new ArrayList<>();
    /** The render type and sprite of the model part drawn last for the entity (1.21.1: a new one starts a new layer, see currentLayer). */
    private Object currentPartKey;
    /** While the water mask is walked: the cubes of the model before it, else null. */
    private List<ModelPart.Cube> maskSources;
    /**
     * Which model of the entity is being recorded: 0 is its body, higher ones are layers drawn over it (wool, armour, eyes). Many layers have
     * exactly the shape of what they cover, which Minecraft resolves by drawing order; the renderer would z-fight, so a layer is made a
     * little larger than the model below it.
     */
    private int currentLayer;
    private final List<float[]> cubeCenters = new ArrayList<>();
    private final java.util.Set<Integer> seenBolts = new java.util.HashSet<>();
    private final org.joml.Matrix4f layerMatrix = new org.joml.Matrix4f();
    /** How far (blocks, in the model's space) the faces of each layer stand outside those of the layer below. */
    private static final float LAYER_GAP = 0.002f;
    private static final boolean DEBUG = System.getenv("TMCGI_DEBUG_ENTITY") != null;
    private int debugEntity = -1;
    private final StringBuilder debugLine = new StringBuilder();
    private long debugLast;
    private long debugPick;
    private int debugCube;
    private final float[] debugMin = new float[64];
    private final float[] debugMax = new float[64];
    private int debugCubeCount;
    private long debugSwing;
    private float debugShear;
    { java.util.Arrays.fill(debugMin, 9f); java.util.Arrays.fill(debugMax, -9f); }
    private String debugType = "";

    public EntityCapture(BridgeConnection connection) {
        this.connection = connection;
    }

    /** Lets go of the worker thread, before the capture is replaced by a new one. */
    void close() {
        labels.close();
    }

    /** Once per rendered frame: records the entities around the camera and sends them. */
    public void capture(Minecraft minecraft, GameRenderer renderer, Object particles) {
        active = this;
        try {
            captureFrame(minecraft, renderer, particles);
        } finally {
            active = null;
            buffers.discard();
        }
    }

    private void captureFrame(Minecraft minecraft, GameRenderer renderer, Object particles) {
        ClientLevel level = minecraft.level;
        Camera camera = renderer.getMainCamera();
        if (level == null || camera == null || !camera.isInitialized()) {
            return;
        }
        gameTicks = level.getGameTime();
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        float partialTick = dev.leon.tmcgiue.TmcgiUeBridgeClient.partialTick();
        Vec3 cameraPosition = camera.getPosition();
        dispatcher.prepare(level, camera, minecraft.crosshairPickEntity);
        setView(minecraft, camera);
        debugCubeCount = Math.max(debugCubeCount, debugCube);
        debugCube = 0;
        if (DEBUG && debugEntity >= 0 && System.nanoTime() - debugSwing > 3_000_000_000L) {
            debugSwing = System.nanoTime();
            StringBuilder swing = new StringBuilder();
            for (int i = 0; i < Math.min(debugCubeCount, 64); i++) {
                swing.append(String.format(" %d:%.2f", i, debugMax[i] - debugMin[i]));
                debugMin[i] = 9;
                debugMax[i] = -9;
            }
            TmcgiUeBridgeClient.LOGGER.info("Entity {} {} swing per cube (range of m12):{} | max column dot (shear) {}", debugEntity, debugType, swing, debugShear);
            debugShear = 0;
        }
        debugCubeCount = Math.max(debugCubeCount, debugCube);
        if (DEBUG && debugLine.length() > 0) {
            if (System.nanoTime() - debugLast > 1_000_000_000L) {
                debugLast = System.nanoTime();
                TmcgiUeBridgeClient.LOGGER.info("Entity {} {} cubes:{}", debugEntity, debugType, debugLine);
            }
            debugLine.setLength(0);
        }
        if (DEBUG && (debugEntity < 0 || System.nanoTime() - debugPick > 6_000_000_000L)) {
            debugPick = System.nanoTime();
            debugEntity = -1;
            for (Entity e : level.entitiesForRendering()) {
                if (e != camera.getEntity() && e instanceof net.minecraft.world.entity.LivingEntity living && living.walkAnimation.speed() > 0.3f && e.distanceToSqr(cameraPosition) < 4096) {
                    debugEntity = e.getId();
                    debugType = e.getType().toString();
                    break;
                }
            }
        }
        meshes.beginFrame();
        customOrdinals.clear();
        for (LabelExport.Label label : labels.drain()) {
            int id = textureFrames.size();
            textureFrames.add(pngTextureFrame(id, "tmcgi:label/" + Integer.toHexString(label.key().hashCode()) + "_" + id, label.png()));
            labelTextures.put(label.key(), id);
        }
        double rangeSquared = RANGE * RANGE;
        long now = System.nanoTime();
        if (failedUntil.size() > 256) {
            failedUntil.values().removeIf(until -> now - until >= 0);
        }
        for (Entity entity : level.entitiesForRendering()) {
            Long until = failedUntil.get(entity.getId());
            if (until != null) {
                if (now - until < 0) {
                    continue;
                }
                failedUntil.remove(entity.getId());
            }
            boolean inspecting = entity.getId() == inspectId;
            if (inspecting) {
                beginInspect();
            }
            // Taken over by a translator (the API): it submits the entity itself.
            if (Translators.any()) {
                TranslatorRegistry.Claim claim = Translators.claim(Channel.ENTITIES, typeId(entity));
                if (claim != null) {
                    if (inspecting) {
                        noteClaim(claim);
                    }
                    continue;
                }
                if (!VisibilityStore.INSTANCE.isEmpty() && VisibilityStore.INSTANCE.entityHiddenInRenderer(entity.getId())) {
                    if (inspecting && inspectNotes != null) {
                        inspectNotes.put("hidden", "a translator hid this entity in the renderer (entityVisibility)");
                    }
                    continue;
                }
            }
            if (entity instanceof net.minecraft.world.entity.LightningBolt) {
                // A bolt is drawn with custom geometry, not a model. The renderer makes its own flash, at the same place.
                if (seenBolts.size() > 512) {
                    seenBolts.clear();
                }
                if (seenBolts.add(entity.getId())) {
                    connection.sendUrgent(BridgeProtocol.lightning(entity.getX(), entity.getY(), entity.getZ(), entity.getId()));
                }
                continue;
            }
            if (entity.distanceToSqr(cameraPosition) > rangeSquared) {
                continue;
            }
            // A rocket that boosts a gliding player is never drawn, only its sparks are: shouldRender is false while it is attached (and, as in Minecraft, beyond 64 blocks).
            if (entity instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity
                && !entity.shouldRender(cameraPosition.x, cameraPosition.y, cameraPosition.z)) {
                continue;
            }
            // The camera's own entity in first person is not drawn for the camera (the hand is), but its body casts its shadow: it is recorded with the shadow only flag.
            shadowOnly = entity == camera.getEntity() && !camera.isDetached();
            flatEntity = isFlat(dispatcher, entity);
            if (!shadowOnly && !inspecting && out.sendAgain(entity.getId(), entity.getX() - cameraPosition.x, entity.getY() - cameraPosition.y, entity.getZ() - cameraPosition.z,
                    cameraPosition.x, cameraPosition.y, cameraPosition.z)) {
                continue;
            }
            customThisEntity = false;
            try {
                double x = Mth.lerp(partialTick, entity.xOld, entity.getX());
                double y = Mth.lerp(partialTick, entity.yOld, entity.getY());
                double z = Mth.lerp(partialTick, entity.zOld, entity.getZ());
                beginEntity(entity.getId());
                currentSource = entity;
                entityPosition.set(x, y, z);
                beginParts();
                PoseStack poseStack = new PoseStack();
                dispatcher.render(entity, x - cameraPosition.x, y - cameraPosition.y, z - cameraPosition.z, Mth.lerp(partialTick, entity.yRotO, entity.getYRot()),
                    partialTick, poseStack, buffers, dispatcher.getPackedLightCoords(entity, partialTick));
                flushMeshes();
                // Once per entity type, what the recording made of it: nothing means Minecraft submitted nothing that is recorded.
                int made = out.entityParts();
                if (REPORTED.add(entity.getType().toString() + (made > 0 ? "+" : "-"))) {
                    TmcgiUeBridgeClient.LOGGER.info("Entity {} recorded {} part(s)", entity.getType(), made);
                }
                if (made == 0 && !shadowOnly && (firstMissed("empty", entity.getType()) || MissedReport.INSTANCE.collectingDraws())) {
                    MissedReport.INSTANCE.emptyDrawing("entity " + typeId(entity));
                }
                if (inspecting) {
                    endInspect(made);
                }
                out.endEntity(cameraPosition.x, cameraPosition.y, cameraPosition.z, customThisEntity);
            } catch (RuntimeException e) {
                buffers.discard();
                failedUntil.put(entity.getId(), now + FAILED_PAUSE_NANOS);
                MissedReport.INSTANCE.failure("entity " + typeId(entity), e.toString());
                if (inspecting && inspectNotes != null) {
                    inspectNotes.put("failed", e.toString());
                }
                if (FAILED.add(entity.getType())) {
                    TmcgiUeBridgeClient.LOGGER.warn("Entity {} could not be recorded (left out for {} s at a time from now on)", entity.getType(), FAILED_PAUSE_NANOS / 1_000_000_000L, e);
                }
            }
        }
        shadowOnly = false;
        flatEntity = false;
        capturingBlockEntities = true;
        try {
            recordBlockEntities(minecraft, renderer, cameraPosition, rangeSquared);
        } catch (RuntimeException e) {
            if (FAILED.add("blockEntities")) {
                TmcgiUeBridgeClient.LOGGER.warn("The block entities could not be recorded", e);
            }
        } finally {
            capturingBlockEntities = false;
        }
        try {
            recordParticleGroups(minecraft, camera, particles, cameraPosition);
        } catch (RuntimeException e) {
            if (FAILED.add("particleGroups")) {
                TmcgiUeBridgeClient.LOGGER.warn("The particles drawn as models could not be recorded", e);
            }
        } finally {
            recordingParticles = false;
        }
        try {
            recordHand(minecraft, renderer);
        } catch (RuntimeException e) {
            if (FAILED.add("hand")) {
                TmcgiUeBridgeClient.LOGGER.warn("The first person hand could not be recorded", e);
            }
        }
        try {
            ModelStore.INSTANCE.emit(modelHost, this, cameraPosition.x, cameraPosition.y, cameraPosition.z, TranslatorRegistry.INSTANCE::isActive);
        } catch (RuntimeException e) {
            if (FAILED.add("translatorModels")) {
                TmcgiUeBridgeClient.LOGGER.warn("[TMCGI API] event=models_failed (the translators' models are left out)", e);
            }
            MissedReport.INSTANCE.failure("translator_models", e.toString());
        }
        try {
            rigLevel = level;
            rigCamera = camera;
            rigPartialTick = partialTick;
            rigRangeSquared = rangeSquared;
            RigStore.INSTANCE.emit(rigHost, this, cameraPosition.x, cameraPosition.y, cameraPosition.z, TranslatorRegistry.INSTANCE::isActive);
            // Models attached to rig instances: placed with this frame's pose.
            ModelStore.INSTANCE.emitAttached(modelHost, cameraPosition.x, cameraPosition.y, cameraPosition.z, TranslatorRegistry.INSTANCE::isActive);
        } catch (RuntimeException e) {
            if (FAILED.add("translatorRigs")) {
                TmcgiUeBridgeClient.LOGGER.warn("[TMCGI API] event=rigs_failed (the translators' rig instances are left out)", e);
            }
            MissedReport.INSTANCE.failure("translator_rigs", e.toString());
        } finally {
            rigLevel = null;
            rigCamera = null;
        }
        meshes.endFrame();
        finishInspect();
        logRecording();
        if (connection.epoch() != sentGeneration) {
            sentGeneration = connection.epoch();
            sentCubes = 0;
            sentTextures = 0;
        }
        repackSurfaces();
        drainTextures();
        retryTextures();
        drainPaletted();
        for (int id : replacedTextures) {
            if (id < sentTextures) {
                connection.send(textureFrames.get(id));
            }
        }
        replacedTextures.clear();
        for (; sentTextures < textureFrames.size(); sentTextures++) {
            connection.send(textureFrames.get(sentTextures));
        }
        // Urgent: a screen's pixels must not wait behind the sections. The renderer takes them before their TEXTURE frame too.
        dev.leon.tmcgiue.core.DynamicTextureStore.INSTANCE.send(dynamicIds, connection.epoch(), connection::sendUrgent);
        // Shapes that were replaced after they had been sent (a new one is in the loop below). Urgent, so that they are written before this frame's entities and in order.
        for (int id : replacedCubes) {
            if (id < sentCubes) {
                connection.sendUrgent(cubeFrames.get(id));
            }
        }
        replacedCubes.clear();
        for (; sentCubes < cubeFrames.size(); sentCubes++) {
            if (customCubes.get(sentCubes)) {
                connection.sendUrgent(cubeFrames.get(sentCubes));
            } else {
                connection.send(cubeFrames.get(sentCubes));
            }
        }
        connection.sendEntities(out.finish(BridgeProtocol.ENTITIES, cameraPosition.x, cameraPosition.y, cameraPosition.z));
    }

    /** Takes every vertex and keeps none: what a CUSTOM particle is handed (it draws into Minecraft's buffer source, which is the capture's then). */
    private final dev.leon.tmcgiue.platform.RecordingVertexConsumer nowhere = new dev.leon.tmcgiue.platform.RecordingVertexConsumer(new dev.leon.tmcgiue.core.MeshBuilder(4));

    /**
     * 1.21.1: the CUSTOM particles (the elder guardian's ghost, an item being picked up, a mod's 3D particles), each as a stand-in entity (26.3: the particle groups that
     * are not quads). They draw into Minecraft's own buffer source (RenderBuffersMixin gives them the capture's), relative to the camera as the entities are. The
     * textured quads are ParticleCapture's. A particle type a translator took over is never made (HiddenParticles), so it is not here.
     */
    @SuppressWarnings("unchecked")
    private void recordParticleGroups(Minecraft minecraft, Camera camera, Object particles, Vec3 cameraPosition) {
        if (!(particles instanceof Map<?, ?> map)) {
            return;
        }
        java.util.Queue<net.minecraft.client.particle.Particle> custom = (java.util.Queue<net.minecraft.client.particle.Particle>) map.get(
            net.minecraft.client.particle.ParticleRenderType.CUSTOM);
        if (custom == null || custom.isEmpty()) {
            return;
        }
        float partialTick = dev.leon.tmcgiue.TmcgiUeBridgeClient.partialTick();
        nowhere.begin(false, false);
        int index = 0;
        for (net.minecraft.client.particle.Particle particle : List.copyOf(custom)) {
            if (index >= MAX_PARTICLE_GROUPS) {
                return;
            }
            int id = PARTICLE_GROUP_FIRST + index++;
            customThisEntity = false;
            try {
                beginEntity(id);
                currentSource = particle;
                entityPosition.set(cameraPosition.x, cameraPosition.y, cameraPosition.z);
                beginParts();
                recordingParticles = true;
                particle.render(nowhere, camera, partialTick);
                flushMeshes();
                recordingParticles = false;
                int made = out.entityParts();
                if (REPORTED.add("particles " + particle.getClass().getName() + (made > 0 ? "+" : "-"))) {
                    TmcgiUeBridgeClient.LOGGER.info("Particle {} recorded {} part(s)", particle.getClass().getName(), made);
                }
                if (made == 0 && (firstMissed("empty", particle.getClass()) || MissedReport.INSTANCE.collectingDraws())) {
                    MissedReport.INSTANCE.particlesDropped("?", "drew_nothing", "?", particle.getClass().getName());
                }
                out.endEntity(cameraPosition.x, cameraPosition.y, cameraPosition.z, customThisEntity);
            } catch (RuntimeException e) {
                recordingParticles = false;
                buffers.discard();
                MissedReport.INSTANCE.failure("particles " + particle.getClass().getName(), e.toString());
                if (FAILED.add(particle.getClass())) {
                    TmcgiUeBridgeClient.LOGGER.warn("Particle {} could not be recorded", particle.getClass().getName(), e);
                }
            }
        }
    }

    /** 1.21.1: the parts of a new entity start with no model drawn before them (the water mask, the layers). */
    private void beginParts() {
        lastModelTexture = -1;
        lastRoots.clear();
        currentRoots.clear();
        currentPartKey = null;
        currentLayer = 0;
        buffers.discard();
    }

    /** The parts recorded from now on belong to this entity (an entity id, a block entity's stand-in id, or the hand). */
    private void beginEntity(int id) {
        currentEntity = id;
        out.beginEntity(id);
    }

    /** One part of the current entity, at the pose in matrix (camera relative, column major 4 x 4). The translators' part hooks see it first. */
    private void part(int kind, long source, int shape, int texture, int flags, int color, int overlay) {
        if (Translators.any()) {
            Channel channel = kind == EntityRecords.SOURCE_MESH && currentDrawnBy != null ? Channel.CUSTOM_GEOMETRY
                : currentSource instanceof net.minecraft.world.level.block.entity.BlockEntity ? Channel.BLOCK_ENTITIES : Channel.ENTITIES;
            if (TranslatorRegistry.INSTANCE.hasPartHooks(channel)) {
                captured.set(channel, kind, texture, flags, color);
                TranslatorRegistry.INSTANCE.runPartHooks(captured, captured::hidden);
                if (captured.hidden) {
                    return;
                }
                flags = captured.flags;
                color = captured.color;
            }
        }
        out.part(kind, source, shape, texture, withShadowFlags(flags), color, overlay, matrix);
    }

    /** True while TMCGI asks Minecraft for the block entities' render states itself (BlockEntityRenderDispatcherMixin lets hidden ones through then). Render thread. */
    public static boolean capturingBlockEntities;
    /** A name tag or text label is being recorded. */
    private boolean labelPart;
    /** The class that draws the custom geometry being recorded, else null. */
    private String currentDrawnBy;
    /** The name of the render type being recorded, else null. */
    private String currentRenderType;
    /** Texture names by the renderer's texture id, for the part hooks. */
    private final Map<Integer, String> textureNames = new HashMap<>();
    private final Captured captured = new Captured();

    /** The part the hooks see (one object, reused). */
    private final class Captured implements dev.leon.tmcgiue.api.CapturedPart {
        Channel channel;
        int kind;
        int texture;
        int flags;
        int color;
        boolean hidden;

        void set(Channel channel, int kind, int texture, int flags, int color) {
            this.channel = channel;
            this.kind = kind;
            this.texture = texture;
            this.flags = flags;
            this.color = color;
            this.hidden = false;
        }

        boolean hidden() {
            return hidden;
        }

        @Override
        public Channel channel() {
            return channel;
        }

        @Override
        public String typeId() {
            if (currentSource instanceof Entity entity) {
                return EntityCapture.typeId(entity);
            }
            if (currentSource instanceof net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
                return blockEntityTypeId(blockEntity);
            }
            return "hand".equals(currentSource) ? "minecraft:player" : String.valueOf(currentSource);
        }

        @Override
        public int entityId() {
            return currentSource instanceof Entity entity ? entity.getId() : 0;
        }

        @Override
        public int blockX() {
            return currentSource instanceof net.minecraft.world.level.block.entity.BlockEntity b ? b.getBlockPos().getX() : 0;
        }

        @Override
        public int blockY() {
            return currentSource instanceof net.minecraft.world.level.block.entity.BlockEntity b ? b.getBlockPos().getY() : 0;
        }

        @Override
        public int blockZ() {
            return currentSource instanceof net.minecraft.world.level.block.entity.BlockEntity b ? b.getBlockPos().getZ() : 0;
        }

        @Override
        public String kind() {
            return switch (kind) {
                case EntityRecords.SOURCE_MESH -> "mesh";
                case EntityRecords.SOURCE_FLAME -> "flame";
                default -> labelPart ? "label" : "model";
            };
        }

        @Override
        public String renderType() {
            return currentRenderType;
        }

        @Override
        public String texture() {
            return textureNames.get(texture);
        }

        @Override
        public String drawnBy() {
            return currentDrawnBy;
        }

        @Override
        public int color() {
            return color;
        }

        @Override
        public void color(int argb) {
            color = argb;
        }

        @Override
        public boolean emissive() {
            return (flags & 2) != 0;
        }

        @Override
        public void emissive(boolean emissive) {
            flags = emissive ? flags | 2 : flags & ~2;
        }

        @Override
        public void guide(float lighting) {
            float share = Float.isNaN(lighting) ? 0.0f : Math.max(0.0f, Math.min(1.0f, lighting));
            // The guide master: translucent, no shadow, the lighting share in bits 16 to 23; glints and see-through textures do not apply to it.
            flags = (flags & 2) | 1 | 0x200 | 0x1000 | (Math.round(share * 255.0f) << 16);
        }

        @Override
        public void glass(float thickness) {
            // The glass master: translucent, its shadow kept as it was (bits 8 and 9), the thickness in bits 16 to 23; glints and the guide master do not apply.
            flags = (flags & 0x300) | 1 | dev.leon.tmcgiue.core.ModelStore.FLAG_GLASS | dev.leon.tmcgiue.core.ModelStore.glassBits(thickness);
        }

        @Override
        public void castShadow(boolean castShadow) {
            flags = castShadow ? flags & ~0x200 : flags | 0x200;
        }

        @Override
        public void hide() {
            hidden = true;
        }
    }

    /** Starts the entity frame with the camera's view, which picks the tier of far entities (see out). */
    private void setView(Minecraft minecraft, Camera camera) {
        org.joml.Vector3fc forward = camera.getLookVector();
        double length = Math.sqrt(forward.x() * forward.x() + forward.y() * forward.y() + forward.z() * forward.z());
        var window = minecraft.getWindow();
        if (length < 1.0e-6 || window.getWidth() <= 0 || window.getHeight() <= 0) {
            out.beginFrame(0.0, 0.0, 0.0, -1.0);
            return;
        }
        double aspect = window.getWidth() / (double) window.getHeight();
        double tanHalf = Math.tan(Math.toRadians(Math.max(10.0, Math.min(170.0, minecraft.options.fov().get()))) * 0.5);
        // 10 degrees more: an entity reaches past its position.
        double viewCos = Math.cos(Math.min(Math.PI, Math.atan(tanHalf * Math.sqrt(1.0 + aspect * aspect)) + Math.toRadians(10.0)));
        out.beginFrame(forward.x() / length, forward.y() / length, forward.z() / length, viewCos);
    }

    private void logRecording() {
        long now = System.nanoTime();
        statsFrames++;
        if (statsStart == 0) {
            statsStart = now;
            out.takeStats();
        } else if (now - statsStart >= 5_000_000_000L) {
            long[] stats = out.takeStats();
            TmcgiUeBridgeClient.LOGGER.info("Entities over {} s: per frame {} recorded, {} sent again from the last time",
                String.format("%.1f", (now - statsStart) / 1.0e9), String.format("%.1f", stats[0] / (double) statsFrames), String.format("%.1f", stats[1] / (double) statsFrames));
            statsStart = now;
            statsFrames = 0;
        }
    }

    /**
     * 1.21.1: what was drawn into the capture buffers since the last flush that is not a model part (an item, a block, a mod's own vertices), one mesh per render
     * type, recorded as 26.3 records custom geometry: through the version-free core (MeshCache) as a shape plus a place, the texture and the flags from the render type.
     * A glint drawn over it at the same time (VertexMultiConsumer) is a flag of the mesh under it, not a mesh. Called before each new buffer is handed out and at the
     * end of each entity, so that each item and block of an entity is a mesh of its own.
     */
    void flushMeshes() {
        int glint = 0;
        for (CaptureBuffers.Capture capture : buffers.dirty()) {
            if (isGlint(capture.renderType)) {
                glint |= flagsOf(capture.renderType) & FLAG_GLINT_MASK;
            }
        }
        for (CaptureBuffers.Capture capture : buffers.dirty()) {
            if (capture.form != Form.SURFACE) {
                NeutralMesh vertices = capture.build();
                if (capture.form == Form.LEASH) {
                    for (NeutralMesh shade : Strips.ribbon(vertices)) {
                        recordMesh(capture.renderType, shade, 0);
                    }
                } else {
                    NeutralMesh lines = Strips.lines(vertices, true);
                    if (lines != null) {
                        recordMesh(capture.renderType, lines, 0);
                    }
                }
            } else if (!isGlint(capture.renderType)) {
                NeutralMesh mesh = capture.build();
                if (mesh != null) {
                    int before = inspecting() ? out.entityParts() : -1;
                    recordMesh(capture.renderType, mesh, glint);
                    if (before >= 0) {
                        noteCall("vertices", new Object[] {capture.renderType, drawerClass()}, out.entityParts() - before);
                    }
                } else if (capture.overflowed()) {
                    MissedReport.INSTANCE.failure("custom_geometry_too_large " + renderTypeName(capture.renderType), "more than " + MeshCache.MAX_VERTICES + " vertices");
                    if (FAILED.add("overflow:" + capture.renderType)) {
                        TmcgiUeBridgeClient.LOGGER.warn("Geometry of {} has more than {} vertices: it is not shown", capture.renderType, MeshCache.MAX_VERTICES);
                    }
                }
            }
        }
        buffers.clean();
    }

    /** The class that drew what the buffers hold now: the renderer of the entity or block entity being drawn (the hand and particles have none: this class). */
    private Class<?> drawerClass() {
        return currentSource instanceof Entity entity ? Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity).getClass()
            : currentSource instanceof net.minecraft.world.level.block.entity.BlockEntity blockEntity
            && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(blockEntity) != null
            ? Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(blockEntity).getClass() : EntityCapture.class;
    }

    private void recordMesh(RenderType renderType, NeutralMesh mesh, int glint) {
        if (!out.recording() || !writesColor(renderType)) {
            return;
        }
        Class<?> drawer = drawerClass();
        // Taken over by a translator: the class that draws it (its mod, its name) or its render type.
        if (Translators.any()) {
            TranslatorRegistry.Claim claim = Translators.geometryClaim(drawer, renderTypeName(renderType));
            if (claim != null) {
                if (inspectCalls != null && out.entity() == inspectId) {
                    noteClaim(claim);
                }
                return;
            }
        }
        currentRenderType = renderTypeName(renderType);
        currentDrawnBy = drawer.getName();
        try {
            if (mesh.kind != NeutralMesh.Kind.SURFACE) {
                placeStrip(mesh);
                return;
            }
            int flags = flagsOf(renderType) | glint;
            if (glint != 0) {
                textureOf(ItemRenderer.ENCHANTED_GLINT_ITEM);
            }
            ResourceLocation location = textureLocation(renderType);
            if (location != null && !isEndPortal(renderType) && registeredTexture(location) instanceof net.minecraft.client.renderer.texture.TextureAtlas atlas) {
                recordAtlasMesh(mesh, atlas, flags);
                return;
            }
            int texture = textureOf(renderType);
            if (isEndPortal(renderType)) {
                // Its first texture is the purple sky; the layers that make the portal's look are the second one (dark, with pale blue and green specks).
                texture = textureOf(net.minecraft.client.renderer.blockentity.TheEndPortalRenderer.END_PORTAL_LOCATION);
                // The end portal's picture is made by its shader from two textures; its quads have no texture coordinates. They get coordinates from their place (one texture
                // per block, from the mesh's first vertex, so that a mesh that only moves does not change) and shine like the portal does.
                flags |= 2;
                float ox = mesh.positions[0];
                float oz = mesh.positions[2];
                for (int i = 0; i < mesh.vertexCount; i++) {
                    mesh.uvs[2 * i] = mesh.positions[3 * i] - ox;
                    mesh.uvs[2 * i + 1] = mesh.positions[3 * i + 2] - oz;
                }
            }
            placeMesh(mesh, texture, flags);
        } catch (RuntimeException e) {
            MissedReport.INSTANCE.failure("custom_geometry " + renderTypeName(renderType), e + " (drawn by " + drawer.getName() + ")");
            if (FAILED.add("custom:" + renderType)) {
                TmcgiUeBridgeClient.LOGGER.warn("Geometry of {} could not be recorded", renderType, e);
            }
        } finally {
            currentDrawnBy = null;
            currentRenderType = null;
        }
    }

    /**
     * 1.21.1: what the capture buffers hand out for each render type. Nothing is drawn: the vertices go into a MeshBuilder (RecordingVertexConsumer), and a model part
     * drawn into one is recorded as cubes instead (ModelPartMixin, modelPart). It is a BufferSource so that the first person hand (ItemInHandRenderer takes one) can be drawn
     * into it too.
     */
    final class CaptureBuffers extends net.minecraft.client.renderer.MultiBufferSource.BufferSource {
        private final Map<RenderType, Capture> captures = new IdentityHashMap<>();
        private final List<Capture> dirty = new ArrayList<>();

        CaptureBuffers() {
            super(new com.mojang.blaze3d.vertex.ByteBufferBuilder(256), new java.util.LinkedHashMap<>());
        }

        final class Capture extends dev.leon.tmcgiue.platform.RecordingVertexConsumer {
            final RenderType renderType;
            boolean drawn;
            Form form = Form.SURFACE;

            Capture(RenderType renderType) {
                super(new dev.leon.tmcgiue.core.MeshBuilder(MeshCache.MAX_VERTICES));
                this.renderType = renderType;
            }

            @Override
            protected void touched() {
                if (!drawn) {
                    drawn = true;
                    dirty.add(this);
                }
            }
        }

        @Override
        public VertexConsumer getBuffer(RenderType renderType) {
            if (!dirty.isEmpty() && active == EntityCapture.this) {
                flushMeshes();
            }
            Capture capture = captures.computeIfAbsent(renderType, Capture::new);
            String mode = renderType.mode().name();
            capture.form = formOf(renderType, mode);
            if (capture.form != Form.SURFACE) {
                capture.beginVertices();
                return capture;
            }
            capture.begin(mode.equals("TRIANGLES"), mode.equals("QUADS") || mode.equals("TRIANGLES"));
            return capture;
        }

        List<Capture> dirty() {
            return List.copyOf(dirty);
        }

        void clean() {
            for (Capture capture : dirty) {
                capture.drawn = false;
            }
            dirty.clear();
        }

        /** What was drawn and not flushed is thrown away (an entity that failed half way). */
        void discard() {
            clean();
        }

        @Override
        public void endBatch() {
        }

        @Override
        public void endBatch(RenderType renderType) {
        }

        @Override
        public void endLastBatch() {
        }
    }

    /** What the vertices of a capture buffer are: a surface (quads, triangles; other modes are not kept), a leash's triangle strip, a fishing line. */
    private enum Form {
        SURFACE, LEASH, LINE
    }

    /** The leash and the fishing line are the only strips and lines that are taken: what mods draw that way is left out, as before. */
    private Form formOf(RenderType renderType, String mode) {
        if (renderType == RenderType.leash()) {
            return Form.LEASH;
        }
        if (mode.equals("LINE_STRIP") && currentSource instanceof net.minecraft.world.entity.projectile.FishingHook) {
            // Its line is a LINE_STRIP; LINES is the hitbox that F3 + B shows.
            return Form.LINE;
        }
        return Form.SURFACE;
    }

    /** A leash or a fishing line (core Strips): no texture; the leash is a surface like any other, a line has Minecraft's width on screen. */
    private void placeStrip(NeutralMesh mesh) {
        placeMesh(mesh, -1, mesh.kind == NeutralMesh.Kind.LINES
            ? Strips.lineFlags(Minecraft.getInstance().getWindow().getWidth(), TmcgiSettings.renderScale()) : 0);
    }

    /** Records a mesh of custom geometry as a shape of the mesh cache, placed at its first vertex. */
    private void placeMesh(NeutralMesh mesh, int texture, int flags) {
        customThisEntity = true;
        // The source of the mesh: this entity's n-th drawing of this size with this texture in this frame.
        long signature = ((long) currentEntity << 32) ^ ((long) texture * 0x9E3779B97F4A7C15L) ^ ((long) flags << 8) ^ ((long) mesh.vertexCount * 0xC2B2AE3D27D4EB4FL);
        int ordinal = customOrdinals.merge(signature, 1, Integer::sum) - 1;
        MeshCache.Placed placed = meshes.place(signature * 31 + ordinal, mesh);
        if (placed == null) {
            if (meshes.takeFullReport()) {
                TmcgiUeBridgeClient.LOGGER.warn("Custom geometry: the limit of {} shapes is reached, meshes that are new are dropped", MeshCache.MAX_SHAPES);
            }
            return;
        }
        float[] r = placed.rotation();
        // Matrix4f takes its values column by column; rotation is row major.
        new Matrix4f(r[0], r[3], r[6], 0.0f, r[1], r[4], r[7], 0.0f, r[2], r[5], r[8], 0.0f, placed.ox(), placed.oy(), placed.oz(), 1.0f).get(matrix);
        // The part keeps its slot while the mesh cache keeps the source (its shape may be replaced under the same id, or get a new one).
        part(EntityRecords.SOURCE_MESH, signature * 31 + ordinal, placed.shape(), texture, flags, placed.color(), NO_OVERLAY);
    }

    /**
     * Custom geometry drawn with an atlas (Create's moving parts are blocks drawn this way): the renderer gets the sprites' own pngs, not the atlas, so the mesh is split
     * by the sprite each primitive lies in, and the uv in the atlas become uv in the sprite (an animated one shows its first frame), like the quads of a block model.
     */
    private void recordAtlasMesh(NeutralMesh mesh, net.minecraft.client.renderer.texture.TextureAtlas atlas, int flags) {
        // 1.21.1: Fabric's SpriteFinder.get (26.3: FabricTextureAtlas.spriteFinder).
        net.fabricmc.fabric.api.renderer.v1.model.SpriteFinder finder = net.fabricmc.fabric.api.renderer.v1.model.SpriteFinder.get(atlas);
        int per = mesh.triangles ? 3 : 4;
        int primitives = mesh.vertexCount / per;
        Map<TextureAtlasSprite, List<Integer>> groups = new java.util.LinkedHashMap<>();
        for (int primitive = 0; primitive < primitives; primitive++) {
            float u = 0.0f;
            float v = 0.0f;
            for (int i = 0; i < per; i++) {
                u += mesh.uvs[2 * (primitive * per + i)];
                v += mesh.uvs[2 * (primitive * per + i) + 1];
            }
            TextureAtlasSprite sprite = finder.find(u / per, v / per);
            if (sprite != null) {
                groups.computeIfAbsent(sprite, k -> new ArrayList<>()).add(primitive);
            }
        }
        for (Map.Entry<TextureAtlasSprite, List<Integer>> group : groups.entrySet()) {
            TextureAtlasSprite sprite = group.getKey();
            SpriteTexture spriteTexture = spriteTexture(sprite);
            int texture = spriteTexture.id();
            int frames = spriteTexture.frames();
            float u0 = sprite.getU0();
            float v0 = sprite.getV0();
            float du = Math.max(sprite.getU1() - u0, 1.0e-9f);
            float dv = Math.max(sprite.getV1() - v0, 1.0e-9f);
            NeutralMesh part = mesh.select(group.getValue());
            for (int i = 0; i < part.vertexCount; i++) {
                part.uvs[2 * i] = (part.uvs[2 * i] - u0) / du;
                part.uvs[2 * i + 1] = (part.uvs[2 * i + 1] - v0) / dv / frames;
            }
            placeMesh(part, texture, flags);
        }
    }

    /**
     * The core asks for a shape to be defined, or replaced when it has an id: it becomes a cube frame like the others (the id is the cube's place in cubeFrames).
     * A renderer that gets a cube frame for an id it has takes the new shape and shows it on the next entity frame.
     *
     * shapeFlags (ModelStore.SHAPE_*) other than 0 extend the CUBE frame: the count gets bit 15, a byte of the flags follows it, and with SHAPE_COLORS every corner
     * has a uint32 ARGB after its u v (colors holds four per quad).
     */
    private int defineShape(int existing, int quads, float[] data, int[] colors, int shapeFlags, float cx, float cy, float cz) {
        boolean extended = shapeFlags != 0;
        boolean colored = (shapeFlags & ModelStore.SHAPE_COLORS) != 0 && colors != null;
        ByteBuffer buffer = ByteBuffer.allocate(5 + 4 + 2 + (extended ? 1 : 0) + quads * (12 + 4 * 20 + (colored ? 16 : 0))).order(ByteOrder.LITTLE_ENDIAN);
        int id = existing >= 0 ? existing : cubeFrames.size();
        buffer.putInt(buffer.capacity() - 4).put((byte) BridgeProtocol.CUBE);
        buffer.putInt(id).putShort((short) (quads | (extended ? 0x8000 : 0)));
        if (extended) {
            buffer.put((byte) (colored ? shapeFlags : shapeFlags & ~ModelStore.SHAPE_COLORS));
        }
        if (colored) {
            // Per quad: the normal, then per corner x y z u v and the colour.
            for (int quad = 0, at = 0; quad < quads; quad++) {
                buffer.putFloat(data[at++]).putFloat(data[at++]).putFloat(data[at++]);
                for (int corner = 0; corner < 4; corner++) {
                    for (int v = 0; v < 5; v++) {
                        buffer.putFloat(data[at++]);
                    }
                    buffer.putInt(colors[quad * 4 + corner]);
                }
            }
        } else {
            for (float value : data) {
                buffer.putFloat(value);
            }
        }
        if (existing >= 0) {
            cubeCenters.set(id, new float[]{cx, cy, cz});
            cubeFrames.set(id, buffer.array());
            replacedCubes.add(id);
        } else {
            cubeCenters.add(new float[]{cx, cy, cz});
            cubeFrames.add(buffer.array());
            customCubes.set(id);
        }
        return id;
    }

    /**
     * 1.21.1 (ModelPartMixin): a model part is drawn. When it is drawn into the capture buffers (also through a sprite of an atlas, SpriteCoordinateExpander, or with
     * the enchantment glint over it, VertexMultiConsumer), it is recorded as its cubes and true is returned: Minecraft's drawing of it is skipped. The part has been posed
     * by its renderer already (26.3 posed the model here with setupAnim). Render thread.
     */
    public static boolean modelPart(ModelPart part, PoseStack stack, VertexConsumer consumer, int overlay, int color) {
        EntityCapture capture = active;
        if (capture == null) {
            return false;
        }
        Target target = target(consumer);
        if (target == null) {
            return false;
        }
        CaptureBuffers.Capture base = target.base();
        TextureAtlasSprite sprite = target.sprite();
        int glint = target.glint();
        int before = capture.inspecting() ? capture.out.entityParts() : -1;
        capture.recordPart(part, stack, base.renderType, sprite, glint, overlay, color);
        if (before >= 0) {
            capture.noteCall("modelPart", new Object[] {base.renderType, sprite == null ? null : sprite.contents().name()}, capture.out.entityParts() - before);
        }
        return true;
    }

    /** What a VertexConsumer handed to a model, an item or a block draws into: a capture buffer, through a sprite (SpriteCoordinateExpander), with a glint over it. */
    private record Target(CaptureBuffers.Capture base, TextureAtlasSprite sprite, int glint) {
    }

    /** The capture buffer under the consumer's wrappers, or null when it is not one of the capture's (Minecraft's own drawing). */
    private static Target target(VertexConsumer consumer) {
        TextureAtlasSprite sprite = null;
        int glint = 0;
        VertexConsumer at = consumer;
        for (int depth = 0; depth < 8; depth++) {
            if (at instanceof net.minecraft.client.renderer.SpriteCoordinateExpander expander) {
                sprite = expander.sprite;
                at = expander.delegate;
            } else if (at instanceof com.mojang.blaze3d.vertex.VertexMultiConsumer.Double both) {
                if (both.first instanceof CaptureBuffers.Capture over && isGlint(over.renderType)) {
                    glint |= flagsOf(over.renderType) & FLAG_GLINT_MASK;
                } else if (both.first instanceof com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator) {
                    // A compass's or a recovery compass's glint (getCompassFoilBuffer).
                    glint |= FLAG_GLINT_ITEM;
                }
                at = both.second;
            } else {
                break;
            }
        }
        return at instanceof CaptureBuffers.Capture base ? new Target(base, sprite, glint) : null;
    }

    private static final net.minecraft.core.Direction[] FACES = {net.minecraft.core.Direction.DOWN, net.minecraft.core.Direction.UP, net.minecraft.core.Direction.NORTH,
        net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST, net.minecraft.core.Direction.EAST, null};

    /** A model's quads as Minecraft draws them: each face's, then the loose ones, the random seeded again for each list (ItemRenderer.renderModelLists, ModelBlockRenderer). */
    private static List<net.minecraft.client.renderer.block.model.BakedQuad> quadsOf(net.minecraft.client.resources.model.BakedModel model,
            net.minecraft.world.level.block.state.BlockState state, long seed) {
        List<net.minecraft.client.renderer.block.model.BakedQuad> quads = new ArrayList<>();
        net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create();
        for (net.minecraft.core.Direction face : FACES) {
            random.setSeed(seed);
            quads.addAll(model.getQuads(state, face, random));
        }
        return quads;
    }

    /**
     * 1.21.1 (ItemRendererMixin): an item model drawn into the capture buffers (a held, dropped or framed item) becomes cube parts of its quads, defined once (26.3:
     * submitItem with its ItemQuads). True when it was taken: Minecraft's drawing of it is skipped.
     */
    public static boolean item(net.minecraft.client.resources.model.BakedModel model, net.minecraft.world.item.ItemStack stack, int overlay, PoseStack stack3d,
                               VertexConsumer consumer) {
        EntityCapture capture = active;
        Target target = capture == null ? null : target(consumer);
        if (target == null) {
            return false;
        }
        if (capture.out.recording()) {
            boolean translucent = target.base().renderType.name.contains("translucent");
            var colors = Minecraft.getInstance().itemColors;
            int before = capture.inspecting() ? capture.out.entityParts() : -1;
            capture.recordQuads(model, null, 42L, translucent, stack3d.last().pose(), overlay, target.glint(), tint -> {
                if (stack.isEmpty()) {
                    return -1;
                }
                int rgb = colors.getColor(stack, tint);
                return rgb == -1 ? -1 : rgb | 0xFF000000;
            });
            if (before >= 0) {
                capture.noteCall("item", new Object[] {target.base().renderType, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())},
                    capture.out.entityParts() - before);
            }
        }
        return true;
    }

    /**
     * 1.21.1 (ModelBlockRendererMixin): a block an entity draws (a lit TNT, a block display, what an enderman carries; renderModel with one colour for its tinted quads, or
     * a falling block and a block a piston moves, tesselateBlock with the world's tints) becomes cube parts of its quads (26.3: submitBlockModel, submitMovingBlock).
     */
    public static boolean block(net.minecraft.client.resources.model.BakedModel model, net.minecraft.world.level.block.state.BlockState state, long seed,
                                Matrix4f pose, int overlay, VertexConsumer consumer, java.util.function.IntUnaryOperator tint) {
        EntityCapture capture = active;
        Target target = capture == null ? null : target(consumer);
        if (target == null) {
            return false;
        }
        if (capture.out.recording()) {
            boolean translucent = state != null ? net.minecraft.client.renderer.ItemBlockRenderTypes.getChunkRenderType(state) == RenderType.translucent()
                : target.base().renderType.name.contains("translucent");
            int before = capture.inspecting() ? capture.out.entityParts() : -1;
            capture.recordQuads(model, state, seed, translucent, pose, overlay, target.glint(), tint);
            if (before >= 0) {
                capture.noteCall("block", new Object[] {target.base().renderType, state == null ? null : BlockStateNames.of(state)}, capture.out.entityParts() - before);
            }
        }
        return true;
    }

    private final Map<BlockKey, List<ItemPart>> translucentParts = new HashMap<>();

    private void recordQuads(net.minecraft.client.resources.model.BakedModel model, net.minecraft.world.level.block.state.BlockState state, long seed, boolean translucent,
                             Matrix4f pose, int overlay, int glint, java.util.function.IntUnaryOperator tint) {
        List<net.minecraft.client.renderer.block.model.BakedQuad> quads = quadsOf(model, state, seed);
        if (quads.isEmpty()) {
            return;
        }
        // The quads are compared by identity: a model gives out the same quads every time, in a new list.
        BlockKey key = new BlockKey(quads);
        Map<BlockKey, List<ItemPart>> cache = translucent ? translucentParts : blockParts;
        List<ItemPart> parts = cache.get(key);
        if (parts == null) {
            if (cache.size() > 4096) {
                cache.clear();
            }
            parts = defineQuads(quads, translucent);
            cache.put(key, parts);
        }
        if (glint != 0) {
            textureOf((glint & FLAG_GLINT_MASK) == FLAG_GLINT_ITEM ? ItemRenderer.ENCHANTED_GLINT_ITEM : ItemRenderer.ENCHANTED_GLINT_ENTITY);
        }
        for (ItemPart part : parts) {
            int color = part.tint() >= 0 ? tint.applyAsInt(part.tint()) : -1;
            pose.get(matrix);
            part(EntityRecords.SOURCE_SHAPE, part.cube(), part.cube(), part.texture(), part.flags() | glint, color, overlay);
        }
    }

    /**
     * The quads of a model grouped by sprite and tint, each group a cube. The sprite is a cell of an atlas: its own png is sent as the texture (an animated one is a strip
     * of frames, the first frame is shown), and the uv inside the atlas turned into the uv inside the sprite. 1.21.1: a quad is its packed vertex data (x y z as float bits,
     * colour, u v as float bits, light, normal per vertex); 26.3 has positions and packed uv.
     */
    private List<ItemPart> defineQuads(List<net.minecraft.client.renderer.block.model.BakedQuad> quads, boolean translucent) {
        Map<String, List<net.minecraft.client.renderer.block.model.BakedQuad>> groups = new java.util.LinkedHashMap<>();
        for (net.minecraft.client.renderer.block.model.BakedQuad quad : quads) {
            String key = quad.getSprite().contents().name() + "|" + quad.getTintIndex();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(quad);
        }
        List<ItemPart> parts = new ArrayList<>();
        for (List<net.minecraft.client.renderer.block.model.BakedQuad> group : groups.values()) {
            net.minecraft.client.renderer.block.model.BakedQuad first = group.get(0);
            TextureAtlasSprite sprite = first.getSprite();
            SpriteTexture spriteTexture = spriteTexture(sprite);
            int texture = spriteTexture.id();
            int frames = spriteTexture.frames();
            float u0 = sprite.getU0();
            float v0 = sprite.getV0();
            float du = Math.max(sprite.getU1() - u0, 1.0e-9f);
            float dv = Math.max(sprite.getV1() - v0, 1.0e-9f);
            ByteBuffer buffer = ByteBuffer.allocate(5 + 4 + 2 + group.size() * (12 + 4 * 20)).order(ByteOrder.LITTLE_ENDIAN);
            int id = cubeFrames.size();
            buffer.putInt(buffer.capacity() - 4).put((byte) BridgeProtocol.CUBE);
            buffer.putInt(id).putShort((short) group.size());
            float[] centre = new float[3];
            float[] p = new float[12];
            for (net.minecraft.client.renderer.block.model.BakedQuad quad : group) {
                int[] data = quad.getVertices();
                int stride = data.length / 4;
                for (int vertex = 0; vertex < 4; vertex++) {
                    p[vertex * 3] = Float.intBitsToFloat(data[vertex * stride]);
                    p[vertex * 3 + 1] = Float.intBitsToFloat(data[vertex * stride + 1]);
                    p[vertex * 3 + 2] = Float.intBitsToFloat(data[vertex * stride + 2]);
                }
                org.joml.Vector3f normal = new org.joml.Vector3f(p[3] - p[0], p[4] - p[1], p[5] - p[2]).cross(p[6] - p[0], p[7] - p[1], p[8] - p[2]);
                if (normal.lengthSquared() < 1.0e-12f) {
                    normal.set(0.0f, 1.0f, 0.0f);
                } else {
                    normal.normalize();
                }
                buffer.putFloat(normal.x).putFloat(normal.y).putFloat(normal.z);
                for (int vertex = 0; vertex < 4; vertex++) {
                    float u = (Float.intBitsToFloat(data[vertex * stride + 4]) - u0) / du;
                    float v = (Float.intBitsToFloat(data[vertex * stride + 5]) - v0) / dv / frames;
                    buffer.putFloat(p[vertex * 3]).putFloat(p[vertex * 3 + 1]).putFloat(p[vertex * 3 + 2]).putFloat(u).putFloat(v);
                    centre[0] += p[vertex * 3];
                    centre[1] += p[vertex * 3 + 1];
                    centre[2] += p[vertex * 3 + 2];
                }
            }
            float count = group.size() * 4.0f;
            cubeCenters.add(new float[]{centre[0] / count, centre[1] / count, centre[2] / count});
            cubeFrames.add(buffer.array());
            // Bit 2: the see-through comes from the texture itself (stained glass), whatever the colour says.
            parts.add(new ItemPart(id, texture, first.getTintIndex(), translucent && partlyTransparent(sprite.contents()) ? 1 | 4 : 0));
        }
        return parts;
    }

    /**
     * Whether any pixel of a sprite is neither clear nor solid. This Minecraft draws every item that is not a block with a translucent render type, also a fishing rod or a sword
     * whose pixels are all or nothing: as glass, the clear pixels of its square would still reflect, and it would look like a pane around the item. So the render type alone does not
     * say it (26.3 decides by the sprite too: the layer of its quads).
     */
    private static boolean partlyTransparent(net.minecraft.client.renderer.texture.SpriteContents contents) {
        try {
            com.mojang.blaze3d.platform.NativeImage image = contents.originalImage;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int alpha = image.getPixelRGBA(x, y) >>> 24;
                    if (alpha != 0 && alpha != 255) {
                        return true;
                    }
                }
            }
            return false;
        } catch (RuntimeException e) {
            // Its pixels cannot be read: what the render type says.
            return true;
        }
    }

    private void recordPart(ModelPart model, PoseStack stack, RenderType renderType, TextureAtlasSprite sprite, int glint, int overlay, int color) {
        // The water mask (the patch inside a boat) only writes depth in Minecraft, to keep the water out of the boat; it has no colour or texture of its own. The renderer's
        // water is drawn over the boat's inside without it, so it is drawn as part of the boat: with the texture of the model that the entity drew before it, or not at all.
        boolean mask = out.recording() && isWaterMask(renderType);
        if (mask && REPORTED.add("mask-seen")) {
            TmcgiUeBridgeClient.LOGGER.info("Water mask submitted (texture of the model before it: {})", lastModelTexture);
        }
        // 1.21.1 PORT: the glint of worn armour is the same parts drawn once more, with the glint's render type (HumanoidArmorLayer.renderGlint). It is a flag of the parts under
        // it; recorded as parts of its own it would be an opaque shell of the glint's picture. The parts that the armour piece does not show must not mark another piece's.
        if (!mask && isGlint(renderType)) {
            int over = flagsOf(renderType) & FLAG_GLINT_MASK;
            if (out.recording() && model.visible) {
                textureOf(over == FLAG_GLINT_ITEM ? ItemRenderer.ENCHANTED_GLINT_ITEM : ItemRenderer.ENCHANTED_GLINT_ENTITY);
                out.markModel(model, poseOf(stack), over, FLAG_GLINT_MASK | NO_GLINT);
            }
            return;
        }
        // A new render type or sprite is a new model: a layer over the ones before it (26.3: one submitModel each).
        Object key = sprite != null ? sprite : renderType;
        if (!mask && key != currentPartKey) {
            if (currentPartKey != null) {
                currentLayer++;
                lastRoots.clear();
                lastRoots.addAll(currentRoots);
            }
            currentRoots.clear();
            currentPartKey = key;
        }
        // Without water around there is nothing to keep out of the boat.
        if (!out.recording() || (mask && (lastModelTexture < 0 || !maskWaterSurface()))) {
            return;
        }
        if (Translators.any() && Translators.renderTypeClaimed(renderTypeName(renderType))) {
            return;
        }
        int texture;
        if (mask) {
            texture = lastModelTexture;
        } else if (sprite != null) {
            // A model drawn with a sprite of an atlas (the books, the bell, the chests, the beds, the signs): the render type is the atlas, and the model's uv are those of the sprite's own image.
            texture = spriteTexture(sprite).id();
        } else {
            texture = textureOf(renderType);
        }
        int flags = mask ? 0 : flagsOf(renderType) | glint;
        if ((flags & FLAG_GLINT_MASK) != 0) {
            // 1.21.1 has one glint texture for armour and entities (ENCHANTED_GLINT_ENTITY) and one for items.
            textureOf((flags & FLAG_GLINT_MASK) == FLAG_GLINT_ITEM ? ItemRenderer.ENCHANTED_GLINT_ITEM : ItemRenderer.ENCHANTED_GLINT_ENTITY);
        }
        List<ModelPart> roots = mask ? (lastRoots.isEmpty() ? currentRoots : lastRoots) : null;
        if (!mask) {
            lastModelTexture = texture;
            currentRoots.add(model);
        } else if (roots.isEmpty()) {
            return;
        }
        currentRenderType = renderTypeName(renderType);
        out.beginModel(model, poseOf(stack));
        stack.pushPose();
        if (mask) {
            lowerMask(stack);
            // The mask's model has no texture size, so its own uv are not numbers. The boat's bottom is a cube of the same size at the same place in the texture
            // (BoatModel): its uv show the planks. Without them it took the texture's corner, which is transparent, and the mask was cut away.
            maskSources = new ArrayList<>();
            for (ModelPart root : roots) {
                collectCubes(root, maskSources);
            }
        }
        try {
            walk(model, stack, texture, flags, overlay, color);
        } finally {
            maskSources = null;
            out.endModel();
            currentRenderType = null;
            stack.popPose();
        }
    }

    private double maskSurface;

    /** The height of the water that the entity stands in (into maskSurface), false when there is none. */
    private boolean maskWaterSurface() {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        // The boat's origin is near the surface: the water can be in the block of its origin or the ones next to it in height.
        for (double offset : new double[]{0.0, 0.4, -0.4, 0.8}) {
            net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(entityPosition.x, entityPosition.y + offset, entityPosition.z);
            var fluid = level.getFluidState(pos);
            if (BlockExport.drawnAsWater(fluid)) {
                maskSurface = pos.getY() + fluid.getHeight(level, pos);
                return true;
            }
        }
        if (REPORTED.add("mask-nowater")) {
            TmcgiUeBridgeClient.LOGGER.info("Water mask: no water found at the entity ({}, {}, {})", entityPosition.x, entityPosition.y, entityPosition.z);
        }
        return false;
    }

    /**
     * The water mask hides the water inside a boat in Minecraft by sitting at the rim, drawn with no colour. Here it is drawn as part of the boat, and at the rim it would
     * cover the whole inside like a lid: it is put just above the surface of the water that the boat floats in, so that the inside shows planks at the water's level.
     */
    private void lowerMask(PoseStack stack) {
        double surface = maskSurface;
        // The patch's top is 0.5625 above the boat's origin (see BoatModel); its slab is 3/16 thick and goes down from there.
        double shift = surface + 0.01 - (entityPosition.y + 0.5625);
        stack.last().pose().translateLocal(0.0f, (float) shift, 0.0f);
    }

    private void walk(ModelPart part, PoseStack stack, int texture, int flags, int overlay, int color) {
        if (!part.visible) {
            return;
        }
        List<ModelPart.Cube> cubes = part.cubes;
        Map<String, ModelPart> children = part.children;
        if (cubes.isEmpty() && children.isEmpty()) {
            return;
        }
        stack.pushPose();
        part.translateAndRotate(stack);
        // skipDraw: the part itself is not drawn, its children are (the body of a rolled up armadillo, what a glowing layer of the warden leaves out).
        if (!part.skipDraw) {
            for (ModelPart.Cube cube : cubes) {
                emit(cube, stack, texture, flags, overlay, color);
            }
        }
        for (ModelPart child : children.values()) {
            walk(child, stack, texture, flags, overlay, color);
        }
        stack.popPose();
    }

    private static void collectCubes(ModelPart part, List<ModelPart.Cube> into) {
        into.addAll(part.cubes);
        for (ModelPart child : part.children.values()) {
            collectCubes(child, into);
        }
    }

    /** The cube of the model before the water mask that has the size of this one and as many faces, else null. */
    private ModelPart.Cube maskSource(ModelPart.Cube cube) {
        for (ModelPart.Cube source : maskSources) {
            if (source.polygons.length == cube.polygons.length && Math.abs((source.maxX - source.minX) - (cube.maxX - cube.minX)) < 1e-3f
                    && Math.abs((source.maxY - source.minY) - (cube.maxY - cube.minY)) < 1e-3f && Math.abs((source.maxZ - source.minZ) - (cube.maxZ - cube.minZ)) < 1e-3f) {
                return source;
            }
        }
        return null;
    }

    private void emit(ModelPart.Cube cube, PoseStack stack, int texture, int flags, int overlay, int color) {
        int id;
        if (maskSources != null) {
            ModelPart.Cube source = maskSource(cube);
            if (source == null) {
                if (REPORTED.add("mask-nosource")) {
                    TmcgiUeBridgeClient.LOGGER.info("Water mask: the model before it has no cube of its size, it is left out");
                }
                return;
            }
            Integer known = maskCubeIds.get(source);
            id = known != null ? known : defineCube(cube, source);
        } else {
            Integer known = cubeIds.get(cube);
            id = known != null ? known : defineCube(cube, null);
        }
        if (currentLayer > 0) {
            // Each layer's faces stand a fixed distance outside those of the layer below: a scale by a share of the size left a thin cube's faces in one
            // plane (a banner's flag is a pixel thick), and the layers past the fourth all had the same size (an ominous banner has eight patterns): they flickered.
            float[] center = cubeCenters.get(id);
            float out = LAYER_GAP * Math.min(currentLayer, 16);
            float sx = 1.0f + 2.0f * out / Math.max(cube.maxX - cube.minX, 0.01f) * 16.0f;
            float sy = 1.0f + 2.0f * out / Math.max(cube.maxY - cube.minY, 0.01f) * 16.0f;
            float sz = 1.0f + 2.0f * out / Math.max(cube.maxZ - cube.minZ, 0.01f) * 16.0f;
            layerMatrix.set(stack.last().pose()).translate(center[0], center[1], center[2]).scale(sx, sy, sz).translate(-center[0], -center[1], -center[2]).get(matrix);
        } else {
            stack.last().pose().get(matrix);
        }
        if (DEBUG && currentEntity == debugEntity) {
            if (debugCube < 64) {
                debugMin[debugCube] = Math.min(debugMin[debugCube], matrix[6]);
                debugMax[debugCube] = Math.max(debugMax[debugCube], matrix[6]);
            }
            float d01 = matrix[0] * matrix[4] + matrix[1] * matrix[5] + matrix[2] * matrix[6];
            float d02 = matrix[0] * matrix[8] + matrix[1] * matrix[9] + matrix[2] * matrix[10];
            float d12 = matrix[4] * matrix[8] + matrix[5] * matrix[9] + matrix[6] * matrix[10];
            debugShear = Math.max(debugShear, Math.max(Math.abs(d01), Math.max(Math.abs(d02), Math.abs(d12))));
            debugCube++;
        }
        part(EntityRecords.SOURCE_SHAPE, id, id, texture, flags, color, overlay);
    }

    /**
     * The first person hand and what it holds: Minecraft's own FirstPersonHandsAndItemsRenderer, posed like GameRenderer.renderItemInHand does
     * (the view rotation undone; the bobbing is the renderer's camera's, see TmcgiUeBridgeClient.captureBobbing), into the same recording collector as the entities. The arm is a model part (the entity path), the
     * item its baked quads (recordItem). Everything is relative to the camera, like the entities, so Unreal places it in front of the camera.
     */
    /** Block entities (lectern and enchanting table books, bells, chests, beds, signs...) are drawn by their own renderers, not by the block's model. */
    /**
     * The block entities around the camera (the book on an enchanting table or a lectern, a bell, a chest, a sign). Minecraft clears its list of
     * their render states once it has drawn them, so they are extracted again here, from the loaded chunks and not only from the sections in view.
     */
    private void recordBlockEntities(Minecraft minecraft, GameRenderer renderer, Vec3 cameraPosition, double rangeSquared) {
        var level = minecraft.level;
        if (level == null) {
            return;
        }
        var dispatcher = minecraft.getBlockEntityRenderDispatcher();
        float partialTick = dev.leon.tmcgiue.TmcgiUeBridgeClient.partialTick();
        int centerX = (int) Math.floor(cameraPosition.x) >> 4;
        int centerZ = (int) Math.floor(cameraPosition.z) >> 4;
        int chunkRange = (int) Math.ceil(RANGE / 16.0) + 1;
        for (int cx = centerX - chunkRange; cx <= centerX + chunkRange; cx++) {
            for (int cz = centerZ - chunkRange; cz <= centerZ + chunkRange; cz++) {
                net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
                if (chunk == null || chunk.getBlockEntities().isEmpty()) {
                    continue;
                }
                for (net.minecraft.world.level.block.entity.BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    net.minecraft.core.BlockPos pos = blockEntity.getBlockPos();
                    double dx = pos.getX() + 0.5 - cameraPosition.x;
                    double dy = pos.getY() + 0.5 - cameraPosition.y;
                    double dz = pos.getZ() + 0.5 - cameraPosition.z;
                    if (blockEntity.isRemoved() || dx * dx + dy * dy + dz * dz > rangeSquared) {
                        continue;
                    }
                    int blockEntityId = blockEntityId(pos);
                    boolean inspecting = blockEntityId == inspectId;
                    if (inspecting) {
                        beginInspect();
                    }
                    if (Translators.any()) {
                        TranslatorRegistry.Claim claim = Translators.claim(Channel.BLOCK_ENTITIES, blockEntityTypeId(blockEntity));
                        if (claim != null) {
                            if (inspecting) {
                                noteClaim(claim);
                            }
                            continue;
                        }
                        if (!VisibilityStore.INSTANCE.isEmpty() && VisibilityStore.INSTANCE.blockEntityHiddenInRenderer(pos.getX(), pos.getY(), pos.getZ())) {
                            if (inspecting && inspectNotes != null) {
                                inspectNotes.put("hidden", "a translator hid this block entity in the renderer (blockEntityVisibility)");
                            }
                            continue;
                        }
                    }
                    if (!inspecting && out.sendAgain(blockEntityId, dx, dy, dz, cameraPosition.x, cameraPosition.y, cameraPosition.z)) {
                        continue;
                    }
                    customThisEntity = false;
                    try {
                        // 1.21.1: drawn at once (26.3: extracted, then submitted); the dispatcher leaves the translation to its caller.
                        if (dispatcher.getRenderer(blockEntity) == null) {
                            continue;
                        }
                        beginEntity(blockEntityId);
                        currentSource = blockEntity;
                        beginParts();
                        PoseStack poseStack = new PoseStack();
                        poseStack.translate(pos.getX() - cameraPosition.x, pos.getY() - cameraPosition.y, pos.getZ() - cameraPosition.z);
                        dispatcher.render(blockEntity, partialTick, poseStack, buffers);
                        flushMeshes();
                        if (REPORTED.add("blockEntity " + blockEntity.getType())) {
                            TmcgiUeBridgeClient.LOGGER.info("Block entity {} recorded", blockEntity.getType());
                        }
                        int made = out.entityParts();
                        if (made == 0 && (firstMissed("empty", blockEntity.getType()) || MissedReport.INSTANCE.collectingDraws())) {
                            MissedReport.INSTANCE.emptyDrawing("block_entity " + blockEntityTypeId(blockEntity));
                        }
                        if (inspecting) {
                            endInspect(made);
                        }
                        out.endEntity(cameraPosition.x, cameraPosition.y, cameraPosition.z, customThisEntity);
                    } catch (RuntimeException e) {
                        buffers.discard();
                        MissedReport.INSTANCE.failure("block_entity " + blockEntityTypeId(blockEntity), e.toString());
                        if (FAILED.add(blockEntity.getType())) {
                            TmcgiUeBridgeClient.LOGGER.warn("Block entity {} could not be recorded", blockEntity.getType(), e);
                        }
                    }
                }
            }
        }
    }

    private void recordHand(Minecraft minecraft, GameRenderer renderer) {
        Camera camera = renderer.getMainCamera();
        // 1.21.1: the conditions of GameRenderer.renderItemInHand (26.3: the render state's).
        if (!(minecraft.getCameraEntity() instanceof net.minecraft.client.player.LocalPlayer) || minecraft.player == null || !minecraft.options.getCameraType().isFirstPerson()
            || camera.isDetached() || minecraft.options.hideGui || (minecraft.getCameraEntity() instanceof net.minecraft.world.entity.LivingEntity living && living.isSleeping())
            || minecraft.gameMode == null || minecraft.gameMode.getPlayerMode() == net.minecraft.world.level.GameType.SPECTATOR) {
            return;
        }
        // The hand is the player's: a translator that took over players draws it too.
        if (Translators.any() && Translators.claimed(Channel.ENTITIES, "minecraft:player")) {
            return;
        }
        float partialTick = dev.leon.tmcgiue.TmcgiUeBridgeClient.partialTick();
        PoseStack poseStack = new PoseStack();
        poseStack.pushPose();
        // The view rotation undone (LevelRenderer turns by X then Y + 180): the hand is placed relative to the camera in the world's axes, like the entities.
        poseStack.mulPose(Axis.YP.rotationDegrees(-(camera.getYRot() + 180.0f)));
        poseStack.mulPose(Axis.XP.rotationDegrees(-camera.getXRot()));
        // Minecraft bobs the hand with the same bobbing as the world. The renderer turns its camera by that bobbing (POSE), and the hand is placed from the camera
        // without it, so it has it once on screen, like in Minecraft.
        beginEntity(HAND_ENTITY);
        currentSource = "hand";
        beginParts();
        try {
            renderer.itemInHandRenderer.renderHandsWithItems(partialTick, poseStack, buffers, minecraft.player,
                minecraft.getEntityRenderDispatcher().getPackedLightCoords(minecraft.player, partialTick));
            flushMeshes();
        } finally {
            buffers.discard();
        }
        poseStack.popPose();
    }

    /** A sprite's texture for the renderer: its id, and how many frames its image has one above the other (the uv of the sprite cover the first). */
    private record SpriteTexture(int id, int frames) {
    }


    /** By the atlas and the sprite's name (two atlases can have sprites of the same name). */
    private final Map<String, SpriteTexture> spriteTextures = new HashMap<>();

    /** The sources of each atlas (from its atlases/*.json in every pack), read once per capture: the capture is made anew when the packs change. */
    private final Map<ResourceLocation, List<AtlasSource>> atlasSources = new HashMap<>();

    /**
     * Where an atlas finds its sprites. A directory source names its sprites by the file's path below textures/&lt;source&gt;/ with its prefix put in front
     * (blocks: source "block", prefix "block/"); a single source names one file, as itself or under the name it gives.
     */
    private record AtlasSource(String directory, String prefix, ResourceLocation file, ResourceLocation sprite) {
    }

    /**
     * The texture of a sprite of an atlas, wherever it was drawn from. The renderer gets each sprite's own png (with its _n and _s images, when a pack has them) rather
     * than the atlas. The file is textures/&lt;name&gt;.png for most atlases (blocks, items, the entity ones), but an atlas can name its sprites otherwise: the paintings'
     * are named without their directory ("kebab" is textures/painting/kebab.png). So the file is found as the atlas finds it, from the atlas's own sources; a sprite that
     * no file stands behind (made at run time, or from a source of a kind not known here) is sent as the pixels the atlas has for it.
     */
    private SpriteTexture spriteTexture(TextureAtlasSprite sprite) {
        ResourceLocation atlas = sprite.atlasLocation();
        ResourceLocation name = sprite.contents().name();
        String key = atlas + "|" + name;
        SpriteTexture known = spriteTextures.get(key);
        if (known != null) {
            return known;
        }
        ResourceLocation file = spriteFile(atlas, name);
        SpriteTexture made;
        if (file != null) {
            int frames = stripFrames.computeIfAbsent(file, EntityCapture::framesOf);
            // Not the flames of a burning entity: their parts pick the frame themselves (FlameStrip), on the same texture.
            if (frames > 1 && !file.equals(FIRE[0]) && !file.equals(FIRE[1])) {
                // Before textureOf makes its frame: the strip goes with its .mcmeta, and the renderer plays it in the first frame's place (TEXTURE).
                ANIMATED_SPRITES.add(file);
            }
            made = new SpriteTexture(textureOf(file), frames);
        } else {
            made = new SpriteTexture(spritePixelsTexture(key, sprite.contents()), 1);
        }
        spriteTextures.put(key, made);
        textureNames.put(made.id(), name.toString());
        return made;
    }

    /** Per slot of a PalettedTextureManager texture (its texture, place and size), the id of the texture made of it. */
    private final Map<String, Integer> palettedTextures = new HashMap<>();
    /** Slots whose texture is being read back from the graphics card into a directory (TextureUtil.writeAsPNG finishes later): the slot is cut out when the file is there. */
    private final Map<Integer, PalettedRead> palettedReads = new HashMap<>();

    /** A slot by its corners in the texture (0 to 1): its pixels are found once the texture's size is known. */
    private record PalettedRead(java.nio.file.Path directory, String name, float u0, float v0, float u1, float v1, long deadline) {
    }

    private static final long PALETTED_READ_NANOS = 5_000_000_000L;

    // 1.21.1 has no palette coloured textures (26.3: PalettedTextureManager, for armour trims): its trims are sprites of an atlas.

    /** Render thread, every frame: the slots whose texture was written by now are cut out and replace their (empty) frame. */
    private void drainPaletted() {
        if (palettedReads.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        var iterator = palettedReads.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            int id = entry.getKey();
            PalettedRead read = entry.getValue();
            java.nio.file.Path png = null;
            try (var files = java.nio.file.Files.list(read.directory())) {
                png = files.filter(file -> file.toString().endsWith(".png")).sorted().findFirst().orElse(null);
            } catch (java.io.IOException e) {
                // Tried again next frame, until the deadline.
            }
            if (png == null && now < read.deadline()) {
                continue;
            }
            iterator.remove();
            try {
                if (png != null) {
                    // A file still being written is read again next frame (the read fails or the image is short).
                    byte[] bytes = java.nio.file.Files.readAllBytes(png);
                    try (com.mojang.blaze3d.platform.NativeImage image = com.mojang.blaze3d.platform.NativeImage.read(bytes)) {
                        textureFrames.set(id, pngTextureFrame(id, read.name(), cutOut(image, read.u0(), read.v0(), read.u1(), read.v1(), read.name())));
                        replacedTextures.add(id);
                    }
                } else if (REPORTED.add("paletted-late:" + read.name())) {
                    TmcgiUeBridgeClient.LOGGER.warn("The palette coloured texture {} was not read back in time: the part stays untextured", read.name());
                }
            } catch (Exception e) {
                if (now < read.deadline()) {
                    palettedReads.put(id, read);
                    return;
                }
                if (REPORTED.add("paletted-read:" + read.name())) {
                    TmcgiUeBridgeClient.LOGGER.warn("The palette coloured texture {} could not be read", read.name(), e);
                }
            }
            deleteDirectory(read.directory());
        }
    }

    /** The rectangle between the corners (0 to 1, either way round) of an image, as a png. */
    private static byte[] cutOut(com.mojang.blaze3d.platform.NativeImage source, float u0, float v0, float u1, float v1, String key) throws java.io.IOException {
        int width = source.getWidth();
        int height = source.getHeight();
        int x = Math.max(0, Math.min(width - 1, Math.round(Math.min(u0, u1) * width)));
        int y = Math.max(0, Math.min(height - 1, Math.round(Math.min(v0, v1) * height)));
        int w = Math.max(1, Math.min(width - x, Math.round(Math.abs(u1 - u0) * width)));
        int h = Math.max(1, Math.min(height - y, Math.round(Math.abs(v1 - v0) * height)));
        try (var slot = new com.mojang.blaze3d.platform.NativeImage(com.mojang.blaze3d.platform.NativeImage.Format.RGBA, w, h, false)) {
            source.copyRect(slot, x, y, 0, 0, w, h, false, false);
            return TextureScaler.limit(encodePng(slot), TextureScaler.ENTITY_SIZE, key);
        }
    }

    private static void deleteDirectory(java.nio.file.Path directory) {
        try (var files = java.nio.file.Files.list(directory)) {
            for (java.nio.file.Path file : (Iterable<java.nio.file.Path>) files::iterator) {
                java.nio.file.Files.deleteIfExists(file);
            }
            java.nio.file.Files.deleteIfExists(directory);
        } catch (java.io.IOException e) {
            // A temporary directory: left for the system.
        }
    }

    /** The png in the packs that the sprite was made from, or null. */
    private ResourceLocation spriteFile(ResourceLocation atlas, ResourceLocation name) {
        ResourceLocation direct = ResourceLocation.fromNamespaceAndPath(name.getNamespace(), "textures/" + name.getPath() + ".png");
        if (resourceExists(direct)) {
            return direct;
        }
        for (AtlasSource source : atlasSources.computeIfAbsent(atlas, EntityCapture::readAtlasSources)) {
            ResourceLocation candidate = null;
            if (source.directory() != null && name.getPath().startsWith(source.prefix())) {
                candidate = ResourceLocation.fromNamespaceAndPath(name.getNamespace(),
                    "textures/" + source.directory() + "/" + name.getPath().substring(source.prefix().length()) + ".png");
            } else if (source.file() != null && name.equals(source.sprite())) {
                candidate = ResourceLocation.fromNamespaceAndPath(source.file().getNamespace(), "textures/" + source.file().getPath() + ".png");
            }
            if (candidate != null && resourceExists(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean resourceExists(ResourceLocation location) {
        try {
            return Minecraft.getInstance().getResourceManager().getResource(location).isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The directory and single sources of an atlas, from every pack's atlases/&lt;name&gt;.json (a pack adds its sources to those below it). The atlas texture is
     * textures/atlas/&lt;name&gt;.png; an atlas named otherwise, or a source of another kind, gives nothing here (its sprites are sent as pixels).
     */
    private static List<AtlasSource> readAtlasSources(ResourceLocation atlas) {
        List<AtlasSource> sources = new ArrayList<>();
        String path = atlas.getPath();
        if (!path.startsWith("textures/atlas/") || !path.endsWith(".png")) {
            return sources;
        }
        ResourceLocation definition = ResourceLocation.fromNamespaceAndPath(atlas.getNamespace(),
            "atlases/" + path.substring("textures/atlas/".length(), path.length() - ".png".length()) + ".json");
        try {
            for (var resource : Minecraft.getInstance().getResourceManager().getResourceStack(definition)) {
                try (var reader = resource.openAsReader()) {
                    var list = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("sources");
                    if (list == null) {
                        continue;
                    }
                    for (var element : list) {
                        if (!element.isJsonObject()) {
                            continue;
                        }
                        var object = element.getAsJsonObject();
                        String type = object.has("type") ? object.get("type").getAsString() : "";
                        type = type.substring(type.indexOf(':') + 1);
                        if (type.equals("directory") && object.has("source")) {
                            String prefix = object.has("prefix") ? object.get("prefix").getAsString() : "";
                            sources.add(new AtlasSource(object.get("source").getAsString(), prefix, null, null));
                        } else if (type.equals("single") && object.has("resource")) {
                            ResourceLocation file = ResourceLocation.tryParse(object.get("resource").getAsString());
                            ResourceLocation sprite = object.has("sprite") ? ResourceLocation.tryParse(object.get("sprite").getAsString()) : file;
                            if (file != null && sprite != null) {
                                sources.add(new AtlasSource(null, null, file, sprite));
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            if (REPORTED.add("atlas-sources:" + atlas)) {
                TmcgiUeBridgeClient.LOGGER.warn("The sources of the atlas {} could not be read: its sprites that are not at textures/<name>.png are sent as pixels", atlas, e);
            }
        }
        return sources;
    }

    /** A texture of the sprite's first frame, from the pixels the atlas was made from (base image only); white if they cannot be read. Render thread. */
    private int spritePixelsTexture(String key, net.minecraft.client.renderer.texture.SpriteContents contents) {
        byte[] png = new byte[0];
        try {
            com.mojang.blaze3d.platform.NativeImage original = contents.originalImage;
            if (original != null) {
                int width = Math.min(contents.width(), original.getWidth());
                int height = Math.min(contents.height(), original.getHeight());
                try (var frame = new com.mojang.blaze3d.platform.NativeImage(com.mojang.blaze3d.platform.NativeImage.Format.RGBA, width, height, false)) {
                    original.copyRect(frame, 0, 0, 0, 0, width, height, false, false);
                    png = TextureScaler.limit(encodePng(frame), TextureScaler.ENTITY_SIZE, key);
                }
            }
        } catch (Exception e) {
            if (REPORTED.add("sprite-pixels:" + key)) {
                TmcgiUeBridgeClient.LOGGER.warn("The pixels of the sprite {} could not be read: it stays white", key, e);
            }
        }
        if (png.length == 0 && REPORTED.add("sprite-white:" + key)) {
            TmcgiUeBridgeClient.LOGGER.warn("The sprite {} has no file and no pixels that can be read: it stays white", key);
        }
        int id = textureFrames.size();
        textureFrames.add(pngTextureFrame(id, "tmcgi:sprite/" + key, png));
        return id;
    }

    private static int framesOf(ResourceLocation location) {
        int[] size = resourceSize(location);
        if (size != null && size[0] > 0 && size[1] > size[0]) {
            return size[1] / size[0];
        }
        return 1;
    }

    /** The width and height of a png in the resource packs from its header alone (a pack's strip can be hundreds of megabytes), or null. */
    static int[] resourceSize(ResourceLocation location) {
        try {
            var resource = Minecraft.getInstance().getResourceManager().getResource(location);
            if (resource.isEmpty()) {
                return null;
            }
            try (InputStream in = resource.get().open()) {
                return TextureScaler.size(in);
            }
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * What Minecraft draws on a burning entity (FlameFeatureRenderer): a stack of upright quads that face the camera, with the sprites
     * fire_0 and fire_1 of the block atlas, at full brightness. Each is sent as a cube of two polygons (both sides) that shows one frame
     * of the sprite's strip: the frame of the game tick, so that the flames move like Minecraft's.
     */
    public static boolean flame(PoseStack stack, net.minecraft.client.renderer.MultiBufferSource source, Entity entity, float cameraYaw) {
        EntityCapture capture = active;
        if (capture == null || source != capture.buffers) {
            return false;
        }
        int before = capture.inspecting() ? capture.out.entityParts() : -1;
        capture.recordFlame(stack, entity.getBbWidth(), entity.getBbHeight(), cameraYaw);
        if (before >= 0) {
            capture.noteCall("flame", null, capture.out.entityParts() - before);
        }
        return true;
    }

    /** 1.21.1: EntityRenderDispatcher.renderFlame's own placing (EntityRenderDispatcherMixin), turned to the camera's yaw only. The game turns by the camera's yaw plus 180
     * degrees with x, z and the sides of the image reversed, which is the same flame. */
    private void recordFlame(PoseStack stack, float width, float height, float cameraYaw) {
        if (!out.recording()) {
            return;
        }
        float s = width * 1.4f;
        Matrix4f m = new Matrix4f(stack.last().pose()).scale(s, s, s);
        float h = height / s;
        m.rotate(Axis.YP.rotationDegrees(-cameraYaw));
        m.translate(0.0f, 0.0f, -0.3f + (float) ((int) h) * 0.02f);
        float r = 0.5f;
        float yo = 0.0f;
        float zo = 0.0f;
        int step = 0;
        while (h > 0.0f) {
            int which = step % 2;
            boolean flip = (step / 2) % 2 == 0;
            FlameStrip strip = flameStrip(which);
            int cube = flameCube(which, strip.frameAt(gameTicks), strip.frames, flip);
            Matrix4f placed = new Matrix4f(m).translate(0.0f, -yo, zo).scale(r * 2.0f, 1.0f, 1.0f);
            placed.get(matrix);
            // Keyed by its place in the stack: the shape changes with the animation frame, the slot stays.
            part(EntityRecords.SOURCE_FLAME, step, cube, strip.texture, 2, -1, NO_OVERLAY);
            h -= 0.45f;
            yo -= 0.45f;
            r *= 0.9f;
            zo += 0.03f;
            step++;
        }
    }

    private FlameStrip flameStrip(int which) {
        if (flameStrips[which] == null) {
            flameStrips[which] = new FlameStrip(textureOf(FIRE[which]), FIRE[which]);
        }
        return flameStrips[which];
    }

    /** A cube of one polygon (the entity material is two sided), 1 block wide and 1.4 high, that shows one frame of a strip. */
    private int flameCube(int which, int frame, int frames, boolean flip) {
        long key = ((long) which << 32) | ((long) frame << 1) | (flip ? 1 : 0);
        Integer known = flameCubes.get(key);
        if (known != null) {
            return known;
        }
        int id = cubeFrames.size();
        float inset = 0.01f / frames;
        float top = (frame + inset * frames) / frames;
        float bottom = (frame + 1 - inset * frames) / frames;
        float left = flip ? 0.0f : 1.0f;
        float right = 1.0f - left;
        float[][] corners = {
            {-0.5f, 0.0f, left, bottom}, {0.5f, 0.0f, right, bottom}, {0.5f, 1.4f, right, top}, {-0.5f, 1.4f, left, top}};
        ByteBuffer buffer = ByteBuffer.allocate(5 + 4 + 2 + (12 + 4 * 20)).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(buffer.capacity() - 4).put((byte) BridgeProtocol.CUBE);
        buffer.putInt(id).putShort((short) 1);
        buffer.putFloat(0.0f).putFloat(0.0f).putFloat(1.0f);
        for (int i = 0; i < 4; i++) {
            buffer.putFloat(corners[i][0]).putFloat(corners[i][1]).putFloat(0.0f).putFloat(corners[i][2]).putFloat(corners[i][3]);
        }
        cubeCenters.add(new float[]{0.0f, 0.7f, 0.0f});
        cubeFrames.add(buffer.array());
        flameCubes.put(key, id);
        return id;
    }

    /** A sprite of the block atlas as a strip of frames (its png) and the sequence of its .mcmeta: which frame shows at which tick. */
    private static final class FlameStrip {
        final int texture;
        final int frames;
        final int[] order;
        final int[] times;
        final int total;

        FlameStrip(int texture, ResourceLocation location) {
            this.texture = texture;
            int[] size = resourceSize(location);
            int count = 1;
            if (size != null && size[0] > 0) {
                count = Math.max(1, size[1] / size[0]);
            }
            frames = count;
            int frameTime = 1;
            java.util.List<int[]> steps = new ArrayList<>();
            byte[] meta = readResource(ResourceLocation.fromNamespaceAndPath(location.getNamespace(), location.getPath() + ".mcmeta"));
            if (meta.length > 0) {
                try {
                    com.google.gson.JsonObject animation = com.google.gson.JsonParser.parseString(new String(meta, StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonObject("animation");
                    if (animation != null) {
                        if (animation.has("frametime")) {
                            frameTime = Math.max(1, animation.get("frametime").getAsInt());
                        }
                        if (animation.has("frames")) {
                            for (com.google.gson.JsonElement entry : animation.getAsJsonArray("frames")) {
                                if (entry.isJsonObject()) {
                                    com.google.gson.JsonObject object = entry.getAsJsonObject();
                                    steps.add(new int[]{object.get("index").getAsInt(), object.has("time") ? Math.max(1, object.get("time").getAsInt()) : frameTime});
                                } else {
                                    steps.add(new int[]{entry.getAsInt(), frameTime});
                                }
                            }
                        }
                    }
                } catch (RuntimeException e) {
                    steps.clear();
                }
            }
            if (steps.isEmpty()) {
                for (int i = 0; i < count; i++) {
                    steps.add(new int[]{i, frameTime});
                }
            }
            order = new int[steps.size()];
            times = new int[steps.size()];
            int sum = 0;
            for (int i = 0; i < order.length; i++) {
                order[i] = Math.min(Math.max(steps.get(i)[0], 0), count - 1);
                times[i] = steps.get(i)[1];
                sum += times[i];
            }
            total = Math.max(sum, 1);
        }

        int frameAt(long ticks) {
            int inSequence = (int) (ticks % total);
            int step = 0;
            int start = 0;
            while (step + 1 < order.length && start + times[step] <= inSequence) {
                start += times[step];
                step++;
            }
            return order[step];
        }
    }

    /** CUBE 10: int32 id, uint16 polygon count, per polygon: float normal x y z and four vertices of float x y z (blocks) u v. */
    /** uvSource: a cube with the same faces whose uv are taken (the water mask's), or null for the cube's own. */
    private int defineCube(ModelPart.Cube cube, ModelPart.Cube uvSource) {
        ModelPart.Polygon[] polygons = cube.polygons;
        ByteBuffer buffer = ByteBuffer.allocate(5 + 4 + 2 + polygons.length * (12 + 4 * 20)).order(ByteOrder.LITTLE_ENDIAN);
        int id = cubeFrames.size();
        buffer.putInt(buffer.capacity() - 4).put((byte) BridgeProtocol.CUBE);
        buffer.putInt(id).putShort((short) polygons.length);
        float[] low = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] high = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (ModelPart.Polygon polygon : polygons) {
            for (ModelPart.Vertex vertex : polygon.vertices) {
                // 1.21.1: a vertex is in pixels (26.3: worldX() is in blocks).
                low[0] = Math.min(low[0], vertex.pos.x() / 16.0f);
                low[1] = Math.min(low[1], vertex.pos.y() / 16.0f);
                low[2] = Math.min(low[2], vertex.pos.z() / 16.0f);
                high[0] = Math.max(high[0], vertex.pos.x() / 16.0f);
                high[1] = Math.max(high[1], vertex.pos.y() / 16.0f);
                high[2] = Math.max(high[2], vertex.pos.z() / 16.0f);
            }
        }
        cubeCenters.add(new float[]{(low[0] + high[0]) / 2, (low[1] + high[1]) / 2, (low[2] + high[2]) / 2});
        for (int p = 0; p < polygons.length; p++) {
            ModelPart.Polygon polygon = polygons[p];
            buffer.putFloat(polygon.normal.x()).putFloat(polygon.normal.y()).putFloat(polygon.normal.z());
            ModelPart.Vertex[] vertices = polygon.vertices;
            for (int v = 0; v < vertices.length; v++) {
                ModelPart.Vertex vertex = vertices[v];
                ModelPart.Vertex uv = uvSource != null ? uvSource.polygons[p].vertices[v] : vertex;
                buffer.putFloat(vertex.pos.x() / 16.0f).putFloat(vertex.pos.y() / 16.0f).putFloat(vertex.pos.z() / 16.0f);
                // A model with no texture size (the boat's water patch, when nothing gives it uv) has uv that are not numbers.
                buffer.putFloat(Float.isFinite(uv.u) ? uv.u : 0.0f).putFloat(Float.isFinite(uv.v) ? uv.v : 0.0f);
            }
        }
        cubeFrames.add(buffer.array());
        if (uvSource != null) {
            maskCubeIds.put(uvSource, id);
        } else {
            cubeIds.put(cube, id);
        }
        return id;
    }

    private int textureOf(RenderType renderType) {
        ResourceLocation location = textureLocation(renderType);
        if (location == null) {
            return -1;
        }
        return textureOf(location);
    }

    private int textureOf(ResourceLocation location) {
        Integer existing = textureIds.get(location);
        if (existing != null) {
            return existing;
        }
        int id = textureFrames.size();
        textureIds.put(location, id);
        textureNames.put(id, location.toString());
        // Reading, shrinking and writing a pack's image takes long for a large one (hundreds of milliseconds at 4096 pixels): it is done on a thread of its own, and
        // the texture goes out without images until then (the renderer shows the part untextured for a moment, and takes the images when they come, see drainTextures).
        textureFrames.add(textureFrame(id, location, new byte[3][0]));
        TEXTURE_WORKER.execute(() -> finishedTextures.add(new FinishedTexture(id, location, textureFrame(id, location, false))));
        return id;
    }

    private record FinishedTexture(int id, ResourceLocation location, byte[] frame) {
    }

    /** Pack images read on TEXTURE_WORKER, waiting for the render thread. */
    private final java.util.concurrent.ConcurrentLinkedQueue<FinishedTexture> finishedTextures = new java.util.concurrent.ConcurrentLinkedQueue<>();

    private static final java.util.concurrent.ExecutorService TEXTURE_WORKER = java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "TMCGI-Entity-Textures");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });

    /**
     * Render thread: the textures whose pack images were read replace their frames (sent again if they were sent). One with no file behind it is read from the texture
     * manager here (a skin or cape that was downloaded: that needs the render thread, and is small), and tried again later when it has no pixels yet.
     */
    private void drainTextures() {
        FinishedTexture done;
        while ((done = finishedTextures.poll()) != null) {
            byte[] frame = done.frame();
            if (baseSizeOf(frame) == 0) {
                frame = textureFrame(done.id(), done.location(), true);
                if (baseSizeOf(frame) == 0) {
                    pendingTextures.put(done.id(), new PendingTexture(done.location(), System.nanoTime() + TEXTURE_RETRY_NANOS, registeredTexture(done.location())));
                }
            }
            textureFrames.set(done.id(), frame);
            replacedTextures.add(done.id());
        }
    }

    /** Reads the textures whose pixels were missing again, once a second for a while; one that has them now replaces its frame (and is sent again if it was sent). */
    private void retryTextures() {
        if (pendingTextures.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        var iterator = pendingTextures.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            PendingTexture pending = entry.getValue();
            if (now < pending.next) {
                continue;
            }
            int id = entry.getKey();
            Object texture = registeredTexture(pending.location);
            // Reading the same texture again would give the same nothing (and a ReloadableTexture loads, a Dumpable writes files, every time).
            byte[] frame = texture == pending.tried ? null : textureFrame(id, pending.location, true);
            pending.tried = texture;
            if (frame != null && baseSizeOf(frame) > 0) {
                textureFrames.set(id, frame);
                replacedTextures.add(id);
                iterator.remove();
                TmcgiUeBridgeClient.LOGGER.info("The texture {} could be read after {} tries", pending.location, pending.tries + 1);
            } else if (++pending.tries >= TEXTURE_TRIES) {
                iterator.remove();
                TmcgiUeBridgeClient.LOGGER.warn("The texture {} has no pixels that can be read ({}): it stays white", pending.location,
                    texture == null ? "not registered" : texture.getClass().getName());
            } else {
                pending.next = now + TEXTURE_RETRY_NANOS;
            }
        }
    }

    /** The size of the base image in a TEXTURE frame: after the length, the type, the id and the name. */
    private static int baseSizeOf(byte[] frame) {
        ByteBuffer buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        return buffer.getInt(11 + Short.toUnsignedInt(buffer.getShort(9)));
    }

    /** A name tag: a quad with the text's image that turns to the camera, placed as Minecraft does (above the entity, 0.025 blocks per pixel). */
    public static boolean nameTag(Entity entity, net.minecraft.network.chat.Component text, PoseStack stack, net.minecraft.client.renderer.MultiBufferSource source,
                                  float partialTick) {
        EntityCapture capture = active;
        if (capture == null || source != capture.buffers) {
            return false;
        }
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        // As EntityRenderer.renderNameTag: not beyond 64 blocks.
        net.minecraft.world.phys.Vec3 attachment = dispatcher.distanceToSqr(entity) <= 4096.0
            ? entity.getAttachments().getNullable(net.minecraft.world.entity.EntityAttachment.NAME_TAG, 0, entity.getViewYRot(partialTick)) : null;
        if (attachment != null) {
            int before = capture.inspecting() ? capture.out.entityParts() : -1;
            capture.recordNameTag(stack, attachment, "deadmau5".equals(text.getString()) ? -10 : 0, text, dispatcher.cameraOrientation());
            if (before >= 0) {
                capture.noteCall("nameTag", new Object[] {text.getString()}, capture.out.entityParts() - before);
            }
        }
        return true;
    }

    /** 1.21.1: placed as EntityRenderer.renderNameTag does (half a block above the entity's name tag attachment, turned with cameraOrientation, scaled -0.025 in y). */
    private void recordNameTag(PoseStack stack, net.minecraft.world.phys.Vec3 attachment, int offset, net.minecraft.network.chat.Component text, Quaternionf orientation) {
        if (!out.recording()) {
            return;
        }
        List<LabelExport.Segment> segments = LabelExport.segments(text);
        if (segments.isEmpty()) {
            return;
        }
        String key = LabelExport.keyOf(segments);
        LabelExport.Label label = labels.get(key, segments);
        Integer texture = labelTextures.get(key);
        if (label == null || texture == null) {
            return;
        }
        if (labelCube < 0) {
            labelCube = unitQuadCube();
        }
        float width = label.width() / (float) LabelExport.SCALE;
        float height = label.height() / (float) LabelExport.SCALE;
        stack.pushPose();
        try {
            stack.translate(attachment.x, attachment.y + 0.5, attachment.z);
            stack.mulPose(orientation);
            stack.scale(0.025f, -0.025f, 0.025f);
            // The image is centred on the line of text (its middle is 4 pixels below the line's top).
            layerMatrix.set(stack.last().pose()).translate(-width / 2.0f, offset + 4.0f - height / 2.0f, 0.0f).scale(width, height, 1.0f).get(matrix);
        } finally {
            stack.popPose();
        }
        labelPart = true;
        try {
            part(EntityRecords.SOURCE_SHAPE, labelCube, labelCube, texture, 2, -1, NO_OVERLAY);
        } finally {
            labelPart = false;
        }
    }

    /**
     * A line of text drawn in the world (the text of a sign): an image of it like a name tag's, on a quad where Minecraft's font would put the letters. The pose is the
     * renderer's, in font units (y down); x and y are the top left of the line. A sign whose text glows has an outline colour, and its text shines.
     */
    /** 1.21.1 (RenderBuffersMixin): the capture buffers while a capture records, else null. */
    public static net.minecraft.client.renderer.MultiBufferSource.BufferSource captureBuffers() {
        EntityCapture capture = active;
        return capture != null ? capture.buffers : null;
    }

    /** 1.21.1: whether this buffer source is the capture's (the mixins leave Minecraft's own drawing alone). */
    public static boolean capturing(net.minecraft.client.renderer.MultiBufferSource source) {
        EntityCapture capture = active;
        return capture != null && source == capture.buffers;
    }

    /** 1.21.1 (FontMixin): text drawn into the capture buffers (a sign's), with its matrix; true when it was taken. */
    public static boolean text(Matrix4f pose, float x, float y, net.minecraft.util.FormattedCharSequence text, int color, int outline, net.minecraft.client.renderer.MultiBufferSource source) {
        EntityCapture capture = active;
        if (capture == null || source != capture.buffers) {
            return false;
        }
        int before = capture.inspecting() ? capture.out.entityParts() : -1;
        capture.recordText(pose, x, y, text, color, outline);
        if (before >= 0) {
            capture.noteCall("text", null, capture.out.entityParts() - before);
        }
        return true;
    }

    private void recordText(Matrix4f pose, float x, float y, net.minecraft.util.FormattedCharSequence text, int color, int outline) {
        if (!out.recording()) {
            return;
        }
        List<LabelExport.Segment> segments = LabelExport.segments(text, color);
        if (segments.isEmpty()) {
            return;
        }
        String key = Integer.toHexString(outline) + '\u0002' + LabelExport.keyOf(segments);
        LabelExport.Label label = labels.get(key, segments, outline);
        Integer texture = labelTextures.get(key);
        if (label == null || texture == null) {
            return;
        }
        if (labelCube < 0) {
            labelCube = unitQuadCube();
        }
        float width = label.width() / (float) LabelExport.SCALE;
        float height = label.height() / (float) LabelExport.SCALE;
        // The system font is not as wide as Minecraft's: the image is centred on the middle of the line Minecraft would draw, its baseline on Minecraft's (7 below the top).
        float middle = x + Minecraft.getInstance().font.width(text) / 2.0f;
        layerMatrix.set(pose).translate(middle - width / 2.0f, y + 7.0f - label.baseline() / (float) LabelExport.SCALE, 0.0f).scale(width, height, 1.0f).get(matrix);
        labelPart = true;
        try {
            part(EntityRecords.SOURCE_SHAPE, labelCube, labelCube, texture, outline != 0 ? 2 : 0, -1, NO_OVERLAY);
        } finally {
            labelPart = false;
        }
    }

    /** A cube of one polygon, 1 by 1 at the origin, whose uv covers a whole image (top row first, like the images). */
    private int unitQuadCube() {
        int id = cubeFrames.size();
        float[][] corners = {{0.0f, 1.0f}, {1.0f, 1.0f}, {1.0f, 0.0f}, {0.0f, 0.0f}};
        float[][] uvs = {{0.0f, 1.0f}, {1.0f, 1.0f}, {1.0f, 0.0f}, {0.0f, 0.0f}};
        ByteBuffer buffer = ByteBuffer.allocate(5 + 4 + 2 + (12 + 4 * 20)).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(buffer.capacity() - 4).put((byte) BridgeProtocol.CUBE);
        buffer.putInt(id).putShort((short) 1);
        buffer.putFloat(0.0f).putFloat(0.0f).putFloat(1.0f);
        for (int i = 0; i < 4; i++) {
            buffer.putFloat(corners[i][0]).putFloat(corners[i][1]).putFloat(0.0f).putFloat(uvs[i][0]).putFloat(uvs[i][1]);
        }
        cubeCenters.add(new float[]{0.5f, 0.5f, 0.0f});
        cubeFrames.add(buffer.array());
        return id;
    }

    /** TEXTURE 11 for an image that is not a resource: the base image only. */
    private static byte[] pngTextureFrame(int id, String name, byte[] png) {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.allocate(5 + 4 + 2 + nameBytes.length + 4 + png.length + 8).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(buffer.capacity() - 4).put((byte) BridgeProtocol.TEXTURE);
        buffer.putInt(id).putShort((short) nameBytes.length).put(nameBytes);
        buffer.putInt(png.length).put(png).putInt(0).putInt(0);
        return buffer.array();
    }

    /** TEXTURE 11: int32 id, uint16 length + UTF-8 name, then three images (base, _n, _s): uint32 size and the PNG file bytes, 0 if absent. */
    /**
     * The images of a texture from the resource packs, each at most TextureScaler.ENTITY_SIZE (the renderer keeps them as textures of their own, without mip maps: a
     * 4096 pixel image and its maps were 192 MB of graphics memory). With runtime (render thread only), a base image that no file stands behind is read from the
     * texture manager.
     */
    private static byte[] textureFrame(int id, ResourceLocation location, boolean runtime) {
        byte[][] images = new byte[3][];
        String path = location.getPath();
        String base = path.endsWith(".png") ? path.substring(0, path.length() - 4) : path;
        String[] suffixes = {"", "_n", "_s"};
        for (int i = 0; i < 3; i++) {
            images[i] = readResource(ResourceLocation.fromNamespaceAndPath(location.getNamespace(), base + suffixes[i] + ".png"));
            if (i == 0 && images[i].length == 0 && runtime) {
                // No file behind it: a texture made at run time, like a player's skin or cape that was downloaded
                images[i] = readRuntimeTexture(location);
            }
            images[i] = TextureScaler.limit(images[i], TextureScaler.ENTITY_SIZE, location + suffixes[i]);
        }
        return textureFrame(id, location, images);
    }

    /**
     * The pngs of sprites whose image is a strip of frames (an animated block or item texture drawn on an entity, a held item, an item frame). Only these send their
     * .mcmeta: Minecraft animates the sprites of its atlases, not a texture file an entity names directly.
     */
    private static final java.util.Set<ResourceLocation> ANIMATED_SPRITES = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * TEXTURE 11 of the three images (base, _n, _s; empty when absent), then (0.3.0, left out by older bridges) uint32 size + the .mcmeta text of an animated
     * sprite's strip (0 for the others): the renderer shows the frame its sequence says in the first frame's place, which the parts' uv cover.
     */
    private static byte[] textureFrame(int id, ResourceLocation location, byte[][] images) {
        // 1.21.1 PORT: the armour and entity glint is enchanted_glint_entity.png here; the renderer knows it by 26.x's name (enchanted_glint_armor.png).
        String sent = location.equals(ItemRenderer.ENCHANTED_GLINT_ENTITY) ? "minecraft:textures/misc/enchanted_glint_armor.png" : location.toString();
        byte[] name = sent.getBytes(StandardCharsets.UTF_8);
        byte[] meta = new byte[0];
        if (ANIMATED_SPRITES.contains(location) && images[0].length > 0) {
            meta = readResource(ResourceLocation.fromNamespaceAndPath(location.getNamespace(), location.getPath() + ".mcmeta"));
        }
        int total = 4 + meta.length;
        for (byte[] image : images) {
            total += 4 + image.length;
        }
        ByteBuffer buffer = ByteBuffer.allocate(5 + 4 + 2 + name.length + total).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(buffer.capacity() - 4).put((byte) BridgeProtocol.TEXTURE);
        buffer.putInt(id).putShort((short) name.length).put(name);
        for (byte[] image : images) {
            buffer.putInt(image.length).put(image);
        }
        buffer.putInt(meta.length).put(meta);
        return buffer.array();
    }

    /** An image as png bytes (1.21.1: NativeImage.asByteArray; 26.3 has no such method and wrote to a channel). */
    static byte[] encodePng(com.mojang.blaze3d.platform.NativeImage image) throws java.io.IOException {
        // NativeImage hands its pixels to stb_image_write without checking they are still there (1.21.1 has no isClosed: a closed image has no pixels).
        if (image.pixels == 0L) {
            throw new java.io.IOException("The image was closed before it could be written");
        }
        return image.asByteArray();
    }


    /** The texture registered under the name, or null; unlike TextureManager.getTexture it does not register a missing one (which would load the missing texture under the name). */
    private static Object registeredTexture(ResourceLocation location) {
        return Minecraft.getInstance().getTextureManager().byPath.get(location);
    }

    /**
     * The pixels of a texture that was made at run time (skins and capes, also those that mods download), written as a png; empty if they cannot be had (yet). The GPU copy
     * cannot be read back (the textures are made without copy source use), so the pixels come from the texture's own image: the one a DynamicTexture keeps, the one a
     * ReloadableTexture loads (most textures of mods are one), or what a Dumpable texture writes out.
     */
    static byte[] readRuntimeTexture(ResourceLocation location) {
        Object texture = registeredTexture(location);
        try {
            if (texture instanceof net.minecraft.client.renderer.texture.DynamicTexture dynamic && dynamic.getPixels() != null) {
                return encodePng(dynamic.getPixels());
            }
            // 1.21.1: a downloaded skin or cape keeps its file (26.3: ReloadableTexture.loadContents).
            if (texture instanceof net.minecraft.client.renderer.texture.HttpTexture http && http.file != null && http.file.isFile()) {
                return java.nio.file.Files.readAllBytes(http.file.toPath());
            }
            if (texture instanceof net.minecraft.client.renderer.texture.SimpleTexture simple) {
                try (net.minecraft.client.renderer.texture.SimpleTexture.TextureImage contents = simple.getTextureImage(Minecraft.getInstance().getResourceManager())) {
                    return encodePng(contents.getImage());
                } catch (java.io.IOException | RuntimeException e) {
                    // Falls through to the dump.
                }
            }
            // An atlas is not one image for the renderer (its sprites are sent one by one), and dumping it writes every mip of a very large image.
            if (texture instanceof net.minecraft.client.renderer.texture.Dumpable dumpable && !(texture instanceof net.minecraft.client.renderer.texture.TextureAtlas)) {
                java.nio.file.Path directory = java.nio.file.Files.createTempDirectory("tmcgi-texture");
                try {
                    dumpable.dumpContents(location, directory);
                    try (var files = java.nio.file.Files.list(directory)) {
                        java.nio.file.Path png = files.filter(file -> file.toString().endsWith(".png")).sorted().findFirst().orElse(null);
                        if (png != null) {
                            return java.nio.file.Files.readAllBytes(png);
                        }
                    }
                } finally {
                    try (var files = java.nio.file.Files.list(directory)) {
                        for (java.nio.file.Path file : (Iterable<java.nio.file.Path>) files::iterator) {
                            java.nio.file.Files.deleteIfExists(file);
                        }
                    }
                    java.nio.file.Files.deleteIfExists(directory);
                }
            }
        } catch (Exception e) {
            if (REPORTED.add("runtime-texture:" + location)) {
                TmcgiUeBridgeClient.LOGGER.warn("The run-time texture {} could not be read", location, e);
            }
        }
        return new byte[0];
    }

    static byte[] readResource(ResourceLocation location) {
        try {
            var resource = Minecraft.getInstance().getResourceManager().getResource(location);
            if (resource.isEmpty()) {
                return new byte[0];
            }
            try (InputStream in = resource.get().open()) {
                return in.readAllBytes();
            }
        } catch (Exception e) {
            return new byte[0];
        }
    }

    /** 1.21.1: the texture of a render type's texture state (26.3: the "Sampler0" of its setup); null for one that is not a composite of states. */
    static ResourceLocation textureLocation(RenderType renderType) {
        if (renderType instanceof RenderType.CompositeRenderType composite && composite.state.textureState != null) {
            return composite.state.textureState.cutoutTexture().orElse(null);
        }
        return null;
    }

    /** Flag bit 8: the cube is not drawn for the camera but casts its shadow (the player's own body in first person). */
    private static final int FLAG_SHADOW_ONLY = 0x100;
    /** Flag bit 9: the cube casts no shadow (the first person hand, whose arm hangs in front of the camera). */
    private static final int FLAG_NO_SHADOW = 0x200;
    /** Flag bits 10 and 11: the enchantment glint, by the scale of its texture transform: an item's, armour's (its own texture), another model's (a trident, a shield). */
    private static final int FLAG_GLINT_ITEM = 0x400;
    private static final int FLAG_GLINT_ARMOR = 0x800;
    private static final int FLAG_GLINT_ENTITY = 0xC00;
    private static final int FLAG_GLINT_MASK = 0xC00;
    /** Parts with one of these flags are drawn with a material that has no glint (the guide and the glass master). */
    private static final int NO_GLINT = 0x1000 | dev.leon.tmcgiue.core.ModelStore.FLAG_GLASS;
    /** True while the camera's own entity is recorded in first person. */
    private boolean shadowOnly;
    /** True while an entity drawn as a flat picture is recorded: see isFlat. */
    private boolean flatEntity;
    /** Where the entity that is being recorded stands, in the world. */
    private final org.joml.Vector3d entityPosition = new org.joml.Vector3d();

    /** The flags of a record with the shadow bits of the entity that is being recorded. */
    private int withShadowFlags(int flags) {
        if (shadowOnly) {
            flags |= FLAG_SHADOW_ONLY;
        }
        if (currentEntity == HAND_ENTITY || flatEntity) {
            flags |= FLAG_NO_SHADOW;
        }
        return flags;
    }

    /**
     * An entity that Minecraft draws as a flat picture turned to the camera (the fishing bobber, an experience orb, a thrown snowball, egg, ender pearl or potion, a
     * fireball, the dragon's fireball). It casts no shadow: the picture turns with the camera, and the renderer's ray traced shadows of the lights do not see
     * through its transparent pixels (inline ray tracing evaluates no material), so it cast a square.
     */
    private static boolean isFlat(EntityRenderDispatcher dispatcher, Entity entity) {
        try {
            Object entityRenderer = dispatcher.getRenderer(entity);
            return entityRenderer instanceof net.minecraft.client.renderer.entity.FishingHookRenderer
                || entityRenderer instanceof net.minecraft.client.renderer.entity.ExperienceOrbRenderer
                || entityRenderer instanceof net.minecraft.client.renderer.entity.ThrownItemRenderer<?>
                || entityRenderer instanceof net.minecraft.client.renderer.entity.DragonFireballRenderer;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The water mask (the patch inside a boat) only writes depth to keep the water out of the boat. It has no colour or texture of its own (recorded as it is,
     * it became a white box in the boat).
     */
    /**
     * /tmcgi inspect: in the next frame, writes down how the entity with this id (or the block entity of blockEntityId) is drawn, and hands the notes to done on the
     * render thread. The notes say drawn=false when it was not drawn in that frame.
     */
    void inspect(int id, java.util.function.Consumer<Map<String, Object>> done) {
        inspectDone = done;
        inspectId = id;
    }

    /** A block entity has no entity id: its position stands for one (above any real id, below the int limit), so that the renderer keeps its parts in place. */
    static int blockEntityId(net.minecraft.core.BlockPos pos) {
        return 0x40000000 | (int) ((pos.asLong() * 0x9E3779B97F4A7C15L) >>> 34);
    }

    private void beginInspect() {
        inspectNotes = new java.util.LinkedHashMap<>();
        inspectCalls = new ArrayList<>();
        inspectNotes.put("drawn", false);
        inspectNotes.put("why", "skipped before drawing: farther than " + (int) RANGE + " blocks, or Minecraft would not draw it now");
        inspectNotes.put("capture", "auto");
    }

    private void noteClaim(TranslatorRegistry.Claim claim) {
        if (inspectNotes == null) {
            beginInspect();
        }
        inspectNotes.put("capture", "translator");
        inspectNotes.put("why", "taken over by a translator: TMCGI does not capture it");
        inspectNotes.put("translator", claim.translator());
        inspectNotes.put("claim_rule", claim.rule());
    }

    private void endInspect(int parts) {
        inspectNotes.put("drawn", true);
        inspectNotes.remove("why");
        inspectNotes.put("records", parts);
        inspectNotes.put("custom_geometry", customThisEntity);
    }

    private void finishInspect() {
        if (inspectId == NO_INSPECT) {
            return;
        }
        Map<String, Object> notes = inspectNotes;
        if (notes == null) {
            notes = new java.util.LinkedHashMap<>();
            notes.put("drawn", false);
            notes.put("why", "not recorded in this frame: farther than " + (int) RANGE + " blocks, not in the level, or left out after a failure");
        } else {
            notes.put("calls", inspectCalls);
        }
        java.util.function.Consumer<Map<String, Object>> done = inspectDone;
        inspectId = NO_INSPECT;
        inspectDone = null;
        inspectNotes = null;
        inspectCalls = null;
        if (done != null) {
            done.accept(notes);
        }
    }

    /** Whether what is drawn now is the inspect target's: its drawing calls are written down (noteCall). */
    private boolean inspecting() {
        return inspectCalls != null && out.entity() == inspectId;
    }

    /**
     * One drawing call of the inspect target: what Minecraft drew (1.21.1 PORT: the place the Bridge took it, as there are no submit calls: modelPart, item, block,
     * vertices for the rest of the buffers, flame, nameTag, text), its arguments as far as they say something, and how many records TMCGI made of it.
     */
    private void noteCall(String name, Object[] args, int records) {
        Map<String, Object> call = new java.util.LinkedHashMap<>();
        call.put("call", name);
        List<Object> described = new ArrayList<>();
        if (args != null) {
            for (Object arg : args) {
                Object text = describeArg(arg);
                if (text != null) {
                    described.add(text);
                }
            }
        }
        call.put("args", described);
        call.put("records", records);
        call.put("captured", records > 0);
        if (inspectCalls.size() < 500) {
            inspectCalls.add(call);
        }
    }

    private static Object describeArg(Object arg) {
        if (arg == null || arg instanceof PoseStack) {
            return null;
        }
        if (arg instanceof RenderType renderType) {
            ResourceLocation texture = textureLocation(renderType);
            return "render_type " + renderTypeName(renderType) + (texture != null ? " texture " + texture : "");
        }
        if (arg instanceof Number || arg instanceof Boolean) {
            return arg;
        }
        if (arg instanceof ResourceLocation identifier) {
            return identifier.toString();
        }
        if (arg instanceof String text) {
            return text;
        }
        if (arg instanceof Class<?> drawer) {
            String mod = Translators.modOf(drawer);
            return "drawn by " + drawer.getName() + (mod != null && !mod.equals("minecraft") ? " (mod " + mod + ")" : "");
        }
        Class<?> type = arg.getClass();
        String mod = Translators.modOf(type);
        return type.getName() + (mod != null && !mod.equals("minecraft") ? " (mod " + mod + ")" : "");
    }

    /** The renderer's texture ids of translators' surfaces (Translator.texture(key, Surface)) by texture name, and the surface each was last packed from. */
    private final Map<String, Integer> surfaceIds = new HashMap<>();

    /** The translators' dynamic textures that shown models used, by name: their renderer ids. Their pixels go out with DynamicTextureStore.send. */
    private final Map<String, Integer> dynamicIds = new java.util.LinkedHashMap<>();

    /** Render thread: a translator's dynamic texture as a texture id. Its TEXTURE frame has no image (the renderer ignores it); DYNAMIC_TEXTURE frames fill it. */
    private int dynamicTexture(String name) {
        Integer existing = dynamicIds.get(name);
        if (existing != null) {
            return existing;
        }
        int id = textureFrames.size();
        dynamicIds.put(name, id);
        textureNames.put(id, "dynamic " + dev.leon.tmcgiue.core.DynamicTextureStore.label(name));
        textureFrames.add(pngTextureFrame(id, "tmcgi:dynamic/" + id, new byte[0]));
        modelTextureFrames.put(id, 1);
        return id;
    }
    private final Map<String, dev.leon.tmcgiue.api.Surface> packedSurfaces = new HashMap<>();

    /** Render thread: a translator's surface as a texture; it goes out without images until SurfacePacker has made them on TEXTURE_WORKER. */
    private int surfaceTexture(String name, dev.leon.tmcgiue.api.Surface surface) {
        Integer existing = surfaceIds.get(name);
        if (existing != null) {
            return existing;
        }
        int id = textureFrames.size();
        surfaceIds.put(name, id);
        ResourceLocation location = surfaceLocation(id);
        textureNames.put(id, "surface " + name.substring(ModelStore.SURFACE_PREFIX.length()));
        textureFrames.add(textureFrame(id, location, new byte[3][0]));
        modelTextureFrames.put(id, 1);
        packSurface(id, name, surface);
        return id;
    }

    private static ResourceLocation surfaceLocation(int id) {
        return ResourceLocation.fromNamespaceAndPath("tmcgi", "surface/" + id);
    }

    /** Render thread, each frame: surfaces given again under a key in use are packed again, into the same texture id. */
    private void repackSurfaces() {
        for (String name; (name = ModelStore.INSTANCE.pollChangedSurface()) != null; ) {
            Integer id = surfaceIds.get(name);
            dev.leon.tmcgiue.api.Surface surface = ModelStore.INSTANCE.surfaceOf(name);
            if (id != null && surface != null && packedSurfaces.get(name) != surface) {
                packSurface(id, name, surface);
            }
        }
    }

    /**
     * Render thread: the names of the surface's images are looked up here (a sprite of the block atlas is the png it was made from), the images are read and packed on
     * TEXTURE_WORKER, and the frame replaces the texture's (drainTextures). A surface whose images cannot be read keeps its last images and is reported.
     */
    private void packSurface(int id, String name, dev.leon.tmcgiue.api.Surface surface) {
        packedSurfaces.put(name, surface);
        Map<String, ResourceLocation> files = new HashMap<>();
        net.minecraft.client.renderer.texture.TextureAtlas atlas =
            registeredTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS) instanceof net.minecraft.client.renderer.texture.TextureAtlas a ? a : null;
        for (dev.leon.tmcgiue.api.Surface.Source source : new dev.leon.tmcgiue.api.Surface.Source[] {surface.base(), surface.normalSource(), surface.roughnessSource(),
            surface.metallicSource(), surface.specularSource(), surface.emissionSource(), surface.occlusionSource()}) {
            if (source == null || source.name() == null || files.containsKey(source.name())) {
                continue;
            }
            ResourceLocation file = ResourceLocation.tryParse(source.name());
            if (file != null && atlas != null) {
                TextureAtlasSprite sprite = atlas.getSprite(file);
                if (sprite != null && !sprite.contents().name().equals(net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation())) {
                    ResourceLocation spritePng = spriteFile(sprite.atlasLocation(), sprite.contents().name());
                    file = spritePng != null ? spritePng : file;
                }
            }
            files.put(source.name(), file);
        }
        ResourceLocation location = surfaceLocation(id);
        String shown = name.substring(ModelStore.SURFACE_PREFIX.length());
        TEXTURE_WORKER.execute(() -> {
            try {
                byte[][] images = dev.leon.tmcgiue.core.SurfacePacker.pack(surface, source -> {
                    ResourceLocation file = files.get(source);
                    return file == null ? new byte[0] : readResource(file);
                });
                String[] suffixes = {"", "_n", "_s"};
                for (int i = 0; i < 3; i++) {
                    images[i] = TextureScaler.limit(images[i], TextureScaler.ENTITY_SIZE, "surface " + shown + suffixes[i]);
                }
                finishedTextures.add(new FinishedTexture(id, location, textureFrame(id, location, images)));
            } catch (java.io.IOException | RuntimeException e) {
                MissedReport.INSTANCE.failure("translator_surface " + shown, String.valueOf(e.getMessage()));
                TmcgiUeBridgeClient.LOGGER.warn("[TMCGI API] event=surface_failed surface={} ({})", shown, e.toString());
            }
        });
    }

    /** The renderer's texture id of a translator texture name (a sprite, a texture file or a surface; sent first when it was not yet), -1 when there is none. Render thread. */
    int apiTexture(String name) {
        return modelHost.texture(name);
    }

    /** What the translators' models (core.ModelStore) need from this capture: textures by name, shapes, and records. */
    private final Map<Integer, Integer> modelTextureFrames = new HashMap<>();
    private final ModelStore.Host modelHost = new ModelStore.Host() {
        @Override
        public int texture(String name) {
            dev.leon.tmcgiue.api.Surface surface = ModelStore.INSTANCE.surfaceOf(name);
            if (surface != null) {
                return surfaceTexture(name, surface);
            }
            if (name.startsWith(dev.leon.tmcgiue.core.DynamicTextureStore.PREFIX)) {
                return dynamicTexture(name);
            }
            ResourceLocation id = ResourceLocation.tryParse(name);
            if (id == null) {
                return -1;
            }
            if (registeredTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS) instanceof net.minecraft.client.renderer.texture.TextureAtlas atlas) {
                TextureAtlasSprite sprite = atlas.getSprite(id);
                if (sprite != null && !sprite.contents().name().equals(net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation())) {
                    SpriteTexture texture = spriteTexture(sprite);
                    modelTextureFrames.put(texture.id(), texture.frames());
                    return texture.id();
                }
            }
            // A texture with no file behind it that Minecraft holds (a downloaded skin or cape) is read from the texture manager, as for the entities.
            if (!resourceExists(id) && registeredTexture(id) == null) {
                MissedReport.INSTANCE.failure("translator_texture " + name, "no sprite of the block atlas, no texture file and no loaded texture of this name");
                return -1;
            }
            int texture = textureOf(id);
            modelTextureFrames.put(texture, Math.max(1, framesOf(id)));
            return texture;
        }

        @Override
        public int frames(int texture) {
            return modelTextureFrames.getOrDefault(texture, 1);
        }

        @Override
        public int defineShape(int existing, int quads, float[] data, int[] colors, int shapeFlags, float cx, float cy, float cz) {
            int id = EntityCapture.this.defineShape(existing, quads, data, colors, shapeFlags, cx, cy, cz);
            if (existing < 0) {
                // A new model shape can be large (a whole section of a schematic): it goes with the ordinary frames, not the urgent ones of custom geometry.
                customCubes.clear(id);
            }
            return id;
        }

        @Override
        public void beginObject(int id) {
            beginEntity(id);
            currentSource = "translator model";
        }

        @Override
        public void part(long source, int shape, int texture, int flags, int color, float[] matrix) {
            out.part(EntityRecords.SOURCE_FIRST_FREE, source, shape, texture, flags, color, NO_OVERLAY, matrix);
        }
    };

    /** What the translators' rig instances (core.RigStore) need from this capture: the model host's, plus entities and the overlay. Set for the emit only. */
    private net.minecraft.client.multiplayer.ClientLevel rigLevel;
    private net.minecraft.client.Camera rigCamera;
    private float rigPartialTick;
    private double rigRangeSquared;
    private final RigStore.Host rigHost = new RigStore.Host() {
        @Override
        public int texture(String name) {
            return modelHost.texture(name);
        }

        @Override
        public int frames(int texture) {
            return modelHost.frames(texture);
        }

        @Override
        public int defineShape(int existing, int quads, float[] data, int[] colors, int shapeFlags, float cx, float cy, float cz) {
            return modelHost.defineShape(existing, quads, data, colors, shapeFlags, cx, cy, cz);
        }

        @Override
        public void beginObject(int id) {
            beginEntity(id);
            currentSource = "translator rig";
        }

        @Override
        public void part(long source, int shape, int texture, int flags, int color, float[] matrix) {
            part(source, shape, texture, flags, color, NO_OVERLAY, matrix);
        }

        @Override
        public void part(long source, int shape, int texture, int flags, int color, int overlay, float[] matrix) {
            out.part(EntityRecords.SOURCE_FIRST_FREE + 1, source, shape, texture, flags, color, overlay, matrix);
        }

        @Override
        public double[] entityPosition(int entityId) {
            if (rigLevel == null || rigCamera == null) {
                return null;
            }
            Entity entity = rigLevel.getEntity(entityId);
            if (entity == null || entity.isRemoved() || entity.distanceToSqr(rigCamera.getPosition()) > rigRangeSquared) {
                return null;
            }
            if (!VisibilityStore.INSTANCE.isEmpty() && VisibilityStore.INSTANCE.entityHiddenInRenderer(entityId)) {
                return null;
            }
            Vec3 at = entity.getPosition(rigPartialTick);
            return new double[]{at.x, at.y, at.z};
        }

        @Override
        public double[] entityPose(int entityId) {
            // Also asked after the emit (lights and others on a model that follows an entity): not from rigLevel.
            net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
            return level == null ? null : ApiFrame.entityPose(level, entityId, rigPartialTick);
        }

        @Override
        public boolean firstPersonBody(int entityId) {
            return rigCamera != null && rigCamera.getEntity() != null && rigCamera.getEntity().getId() == entityId && !rigCamera.isDetached();
        }
    };

    /**
     * The missed report is told of each (call or "empty", type) the first time it happens, and of every one while a /tmcgi missed window is open: building its
     * strings for every call of every entity in every frame would cost the render thread for nothing.
     */
    private final Map<Object, java.util.Set<Object>> missedSeen = new IdentityHashMap<>();

    private boolean firstMissed(Object what, Object type) {
        return missedSeen.computeIfAbsent(what, k -> java.util.Collections.newSetFromMap(new IdentityHashMap<>())).add(type);
    }

    /** The type object of what is being recorded (EntityType, BlockEntityType, or a string). */
    private Object currentTypeObject() {
        if (currentSource instanceof Entity entity) {
            return entity.getType();
        }
        if (currentSource instanceof net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
            return blockEntity.getType();
        }
        if (currentSource instanceof net.minecraft.client.particle.Particle particle) {
            return particle.getClass();
        }
        return currentSource;
    }

    /** The type of what is being recorded, for the reports. */
    private String currentType() {
        if (currentSource instanceof Entity entity) {
            return "entity " + typeId(entity);
        }
        if (currentSource instanceof net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
            return "block_entity " + blockEntityTypeId(blockEntity);
        }
        if (currentSource instanceof net.minecraft.client.particle.Particle particle) {
            return "particles " + particle.getClass().getName();
        }
        return String.valueOf(currentSource);
    }

    /** The name Minecraft gives a render type ("entity_cutout"), or null. */
    private static String renderTypeName(RenderType renderType) {
        return renderType == null ? null : renderType.name;
    }

    /** An entity's type id ("minecraft:zombie"). */
    private static String typeId(Entity entity) {
        return String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }

    /** A block entity's type id ("minecraft:chest"), or null. */
    private static String blockEntityTypeId(net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
        var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType());
        return key == null ? null : key.toString();
    }

    private static boolean isEndPortal(RenderType renderType) {
        return renderType.name.contains("end_portal") || renderType.name.contains("end_gateway");
    }

    /**
     * False for a render type that writes depth only: nothing of it is seen, and recorded it would be an opaque shape. 1.21.1 draws the rays of a dying ender dragon a
     * second time that way (dragon_rays_depth). The boat's water mask is one too, but it is a model part and does not come through here.
     */
    private static boolean writesColor(RenderType renderType) {
        return !(renderType instanceof RenderType.CompositeRenderType composite) || composite.state.writeMaskState.writeColor;
    }

    private static boolean isWaterMask(RenderType renderType) {
        return renderType.name.contains("water_mask");
    }

    /** 1.21.1: the enchantment glint is a render type of its own drawn over the item at the same time (VertexMultiConsumer) or over the armour after it (renderGlint); it becomes a flag of what is under it. */
    private static boolean isGlint(RenderType renderType) {
        return renderType.name.contains("glint");
    }

    private static float[] poseOf(PoseStack stack) {
        return stack.last().pose().get(new float[16]);
    }

    /** Bit 0: blended (translucent), bit 1: drawn at full brightness (eyes, glowing layers). Bits 8 and 9 are added when it is written (withShadowFlags). */
    private static int flagsOf(RenderType renderType) {
        String name = renderType.name;
        int flags = 0;
        // The name is not enough: the beacon's beam and its blended glow are both "beacon_beam". 1.21.1: blending is the composite's transparency state.
        if (name.contains("trans") || renderType instanceof RenderType.CompositeRenderType composite && composite.state.transparencyState != null
            && !"no_transparency".equals(composite.state.transparencyState.name)) {
            flags |= 1;
        }
        if (name.contains("eyes") || name.contains("emissive") || name.contains("energy_swirl") || name.contains("beacon")) {
            flags |= 2;
        }
        // 1.21.1's glint render types: armor_glint / armor_entity_glint, entity_glint(_direct), and glint / glint_translucent / glint_direct for items.
        if (name.contains("glint")) {
            flags |= name.contains("armor") ? FLAG_GLINT_ARMOR : name.contains("entity") ? FLAG_GLINT_ENTITY : FLAG_GLINT_ITEM;
        }
        return flags;
    }
}
