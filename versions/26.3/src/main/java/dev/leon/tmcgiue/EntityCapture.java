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
import dev.leon.tmcgiue.platform.CustomGeometryRecorder;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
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
 * <p>PORTING SHEET: Level.entitiesForRendering, EntityRenderDispatcher.prepare / extractEntity / submit, BlockEntityRenderDispatcher.tryExtractRenderState / submit,
 * FirstPersonHandsAndItemsRenderer.submitHandsWithItems, every SubmitNodeCollector method handled in recorder() (their argument lists are matched by count),
 * ModelPart's private fields cubes and children, RenderType's private fields state and name, Camera.forwardVector / getFov.
 */
public final class EntityCapture {
    private static final double RANGE = 96.0;
    private static final Field CUBES = field(ModelPart.class, "cubes");
    private static final Field CHILDREN = field(ModelPart.class, "children");
    private static final Field RENDER_TYPE_STATE = field(RenderType.class, "state");
    private static final Field RENDER_TYPE_NAME = field(RenderType.class, "name");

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
    private final Map<Identifier, Integer> textureIds = new HashMap<>();
    private final List<byte[]> textureFrames = new ArrayList<>();
    /** Textures made at run time whose pixels could not be read yet (a skin or cape still downloading, a mod's texture): tried again now and then, see retryTextures. */
    private final Map<Integer, PendingTexture> pendingTextures = new HashMap<>();
    /** Textures that were sent before their pixels could be read, to be sent again with them. */
    private final List<Integer> replacedTextures = new ArrayList<>();
    private static final long TEXTURE_RETRY_NANOS = 1_000_000_000L;
    private static final int TEXTURE_TRIES = 30;

    private static final class PendingTexture {
        final Identifier location;
        long next;
        int tries;
        /** The texture that was registered under the name at the last try: it is read again only when that changed (a download that finished, a mod that replaced it). */
        Object tried;

        PendingTexture(Identifier location, long next, Object tried) {
            this.location = location;
            this.next = next;
            this.tried = tried;
        }
    }
    /** Mesh capture: the recorder is the version specific part (platform), the cache is not (core). */
    private final CustomGeometryRecorder geometry = new CustomGeometryRecorder();
    private final MeshCache meshes = new MeshCache(this::defineShape);
    /** Which cubes are shapes of custom geometry (they are sent in place and urgently, see defineShape), the ones among them that were replaced since they were sent, and the per frame count that tells equal drawings of one entity apart. */
    private final java.util.BitSet customCubes = new java.util.BitSet();
    private final List<Integer> replacedCubes = new ArrayList<>();
    private final Map<Long, Integer> customOrdinals = new HashMap<>();
    private final SubmitNodeCollector collector = recorder();
    /** The two sprites that Minecraft alternates for the flames of a burning entity, with their frames (see FlameStrip). */
    private static final Identifier[] FIRE = {
        Identifier.fromNamespaceAndPath("minecraft", "textures/block/fire_0.png"),
        Identifier.fromNamespaceAndPath("minecraft", "textures/block/fire_1.png")};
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
    private final Map<ItemQuads, List<ItemPart>> itemParts = new IdentityHashMap<>();
    private final Map<Identifier, Integer> stripFrames = new HashMap<>();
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
    private Model<?> lastModel;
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

    private static Field field(Class<?> type, String name) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Once per rendered frame: records the entities around the camera and sends them. */
    public void capture(Minecraft minecraft, GameRenderer renderer, net.minecraft.client.renderer.state.level.ParticlesRenderState particles) {
        ClientLevel level = minecraft.level;
        Camera camera = renderer.mainCamera();
        if (level == null || camera == null || !camera.isInitialized()) {
            return;
        }
        gameTicks = level.getGameTime();
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 cameraPosition = camera.position();
        dispatcher.prepare(camera, dispatcher.crosshairPickEntity);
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
                if (e != camera.entity() && e instanceof net.minecraft.world.entity.LivingEntity living && living.walkAnimation.speed() > 0.3f && e.distanceToSqr(cameraPosition) < 4096) {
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
            shadowOnly = entity == camera.entity() && !camera.isDetached();
            flatEntity = isFlat(dispatcher, entity);
            if (!shadowOnly && !inspecting && out.sendAgain(entity.getId(), entity.getX() - cameraPosition.x, entity.getY() - cameraPosition.y, entity.getZ() - cameraPosition.z,
                    cameraPosition.x, cameraPosition.y, cameraPosition.z)) {
                continue;
            }
            customThisEntity = false;
            try {
                EntityRenderState state = dispatcher.extractEntity(entity, partialTick);
                beginEntity(entity.getId());
                currentSource = entity;
                entityPosition.set(state.x, state.y, state.z);
                lastModelTexture = -1;
                lastModel = null;
                currentLayer = 0;
                PoseStack poseStack = new PoseStack();
                dispatcher.submit(state, renderer.gameRenderState().levelRenderState.cameraRenderState,
                    state.x - cameraPosition.x, state.y - cameraPosition.y, state.z - cameraPosition.z, poseStack, collector);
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
            recordParticleGroups(particles, renderer.gameRenderState().levelRenderState.cameraRenderState, cameraPosition);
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

    /**
     * The particle groups that are not textured quads (those are ParticleCapture's): each is drawn through the recording like an entity, as a stand-in entity. Their
     * poses are relative to the camera already (as the entities' are). A particle type a translator took over is never made (HiddenParticles), so it is not here.
     */
    private void recordParticleGroups(net.minecraft.client.renderer.state.level.ParticlesRenderState particles,
                                      net.minecraft.client.renderer.state.level.CameraRenderState cameraState, Vec3 cameraPosition) {
        if (particles == null || particles.particles.isEmpty()) {
            return;
        }
        int index = 0;
        for (net.minecraft.client.renderer.state.level.ParticleGroupRenderState group : List.copyOf(particles.particles)) {
            if (group instanceof net.minecraft.client.renderer.state.level.QuadParticleRenderState) {
                continue;
            }
            if (index >= MAX_PARTICLE_GROUPS) {
                return;
            }
            int id = PARTICLE_GROUP_FIRST + index++;
            customThisEntity = false;
            try {
                beginEntity(id);
                currentSource = group;
                entityPosition.set(cameraPosition.x, cameraPosition.y, cameraPosition.z);
                lastModelTexture = -1;
                lastModel = null;
                currentLayer = 0;
                recordingParticles = true;
                group.submit(collector, cameraState);
                recordingParticles = false;
                int made = out.entityParts();
                if (REPORTED.add("particles " + group.getClass().getName() + (made > 0 ? "+" : "-"))) {
                    TmcgiUeBridgeClient.LOGGER.info("Particle group {} recorded {} part(s)", group.getClass().getName(), made);
                }
                if (made == 0 && (firstMissed("empty", group.getClass()) || MissedReport.INSTANCE.collectingDraws())) {
                    MissedReport.INSTANCE.particlesDropped("?", "drew_nothing", "?", group.getClass().getName());
                }
                out.endEntity(cameraPosition.x, cameraPosition.y, cameraPosition.z, customThisEntity);
            } catch (RuntimeException e) {
                recordingParticles = false;
                MissedReport.INSTANCE.failure("particles " + group.getClass().getName(), e.toString());
                if (FAILED.add(group.getClass())) {
                    TmcgiUeBridgeClient.LOGGER.warn("Particle group {} could not be recorded", group.getClass().getName(), e);
                }
            }
        }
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
        org.joml.Vector3fc forward = camera.forwardVector();
        double length = Math.sqrt(forward.x() * forward.x() + forward.y() * forward.y() + forward.z() * forward.z());
        var window = minecraft.getWindow();
        if (length < 1.0e-6 || window.getWidth() <= 0 || window.getHeight() <= 0) {
            out.beginFrame(0.0, 0.0, 0.0, -1.0);
            return;
        }
        double aspect = window.getWidth() / (double) window.getHeight();
        double tanHalf = Math.tan(Math.toRadians(Math.max(10.0, Math.min(170.0, camera.getFov()))) * 0.5);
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

    private SubmitNodeCollector recorder() {
        InvocationHandler dispatch = (proxy, method, args) -> {
            String name = method.getName();
            if (name.equals("order")) {
                return proxy;
            }
            if (name.equals("submitQuadParticleGroup") && recordingParticles) {
                return null;
            }
            if (name.equals("submitModel") && args != null && args.length == 9 && args[3] instanceof RenderType) {
                record((Model<?>) args[0], args[1], (PoseStack) args[2], (RenderType) args[3], (Integer) args[5], (Integer) args[6], args[7]);
                return null;
            }
            if (name.equals("submitItem") && args != null && args.length == 8) {
                recordItem((PoseStack) args[0], (int[]) args[5], (ItemQuads) args[6], args[7] != null && args[7] != ItemStackRenderState.FoilType.NONE);
                return null;
            }
            if (name.equals("submitBlockModel") && args != null && args.length == 7) {
                recordBlock((PoseStack) args[0], (List<?>) args[2], (int[]) args[3], (Integer) args[5]);
                return null;
            }
            if (name.equals("submitBlockModel") && args != null && args.length == 9 && args[3] instanceof List<?>) {
                // Fabric's overload: the model parts, and the quads that a Fabric renderer put in a mesh (the vanilla list is empty then).
                recordBlock((PoseStack) args[0], (List<?>) args[3], (int[]) args[5], (Integer) args[7]);
                recordMesh((PoseStack) args[0], (net.fabricmc.fabric.api.client.renderer.v1.mesh.MeshView) args[4], (int[]) args[5], (Integer) args[7]);
                return null;
            }
            if (name.equals("submitMovingBlock") && args != null && args.length == 3) {
                recordMovingBlock((PoseStack) args[0], (net.minecraft.client.renderer.block.MovingBlockRenderState) args[1]);
                return null;
            }
            if (name.equals("submitNameTag") && args != null && args.length == 7) {
                recordNameTag((PoseStack) args[0], (Vec3) args[1], (Integer) args[2], (net.minecraft.network.chat.Component) args[3], (net.minecraft.client.renderer.state.level.CameraRenderState) args[6]);
                return null;
            }
            if (name.equals("submitText") && args != null && args.length == 10) {
                recordText((PoseStack) args[0], (Float) args[1], (Float) args[2], (net.minecraft.util.FormattedCharSequence) args[3], (Integer) args[7], (Integer) args[9]);
                return null;
            }
            if (name.equals("submitLeash") && args != null && args.length == 2) {
                recordLeash((PoseStack) args[0], (EntityRenderState.LeashState) args[1]);
                return null;
            }
            if (name.equals("submitFlame") && args != null && args.length == 3) {
                recordFlame((PoseStack) args[0], (EntityRenderState) args[1], (Quaternionf) args[2]);
                return null;
            }
            if (name.equals("submitCustomGeometry") && args != null && args.length == 3 && TmcgiUeBridgeClient.captureCustomGeometry()) {
                recordCustomGeometry((PoseStack) args[0], (RenderType) args[1], (SubmitNodeCollector.CustomGeometryRenderer) args[2]);
                return null;
            }
            if (REPORTED.add("call:" + method.toGenericString())) {
                TmcgiUeBridgeClient.LOGGER.info("Entity drawing calls {} ({} arguments), not recorded", method.toGenericString(), args == null ? 0 : args.length);
            }
            if (method.isDefault()) {
                // A default method passes the drawing on to the other methods (which come here again).
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            if (firstMissed(method, currentTypeObject()) || MissedReport.INSTANCE.collectingDraws()) {
                MissedReport.INSTANCE.unhandledCall(name + "/" + (args == null ? 0 : args.length), currentType());
            }
            return null;
        };
        // While an inspect target is drawn: every call is written down, with how many records it made.
        InvocationHandler handler = (proxy, method, args) -> {
            if (inspectCalls == null || out.entity() != inspectId || method.getName().equals("order")) {
                return dispatch.invoke(proxy, method, args);
            }
            int before = out.entityParts();
            Object result = dispatch.invoke(proxy, method, args);
            noteCall(method, args, out.entityParts() - before);
            return result;
        };
        return (SubmitNodeCollector) Proxy.newProxyInstance(EntityCapture.class.getClassLoader(), new Class<?>[]{SubmitNodeCollector.class}, handler);
    }

    /**
     * What a mod draws itself (submitCustomGeometry): its code runs against a recording VertexConsumer (platform package), the mesh goes through the
     * version-free core (MeshCache) and comes out as a shape plus a place, sent like a model cube. The texture and the flags come from the render type.
     */
    private void recordCustomGeometry(PoseStack stack, RenderType renderType, SubmitNodeCollector.CustomGeometryRenderer renderer) {
        if (!out.recording()) {
            return;
        }
        // Taken over by a translator: the class that draws it (its mod, its name) or its render type.
        if (Translators.any()) {
            TranslatorRegistry.Claim claim = Translators.geometryClaim(renderer.getClass(), renderTypeName(renderType));
            if (claim != null) {
                if (inspectCalls != null && out.entity() == inspectId) {
                    noteClaim(claim);
                }
                return;
            }
        }
        // The glint alone (see isGlintOnly): as a mesh of its own it would be an opaque shell.
        if (isGlintOnly(renderType)) {
            return;
        }
        currentRenderType = renderTypeName(renderType);
        currentDrawnBy = renderer.getClass().getName();
        try {
            // A fishing line is the one thing drawn as lines that is taken: what mods draw as lines is left out, as before.
            NeutralMesh mesh = geometry.capture(stack, renderType, renderer, currentSource instanceof net.minecraft.world.entity.projectile.FishingHook);
            if (mesh == null) {
                if (geometry.overflowed()) {
                    MissedReport.INSTANCE.failure("custom_geometry_too_large " + renderTypeName(renderType), "more than " + MeshCache.MAX_VERTICES + " vertices, drawn by " + renderer.getClass().getName());
                }
                if (geometry.overflowed() && FAILED.add("overflow:" + renderType)) {
                    TmcgiUeBridgeClient.LOGGER.warn("Custom geometry of {} has more than {} vertices: it is not shown", renderType, MeshCache.MAX_VERTICES);
                }
                return;
            }
            if (mesh.kind == NeutralMesh.Kind.LINES) {
                placeStrip(mesh);
                return;
            }
            int flags = flagsOf(renderType);
            Identifier location = textureLocation(renderType);
            if (location != null && !isEndPortal(renderType) && registeredTexture(location) instanceof net.minecraft.client.renderer.texture.TextureAtlas atlas) {
                recordAtlasMesh(mesh, atlas, flags);
                return;
            }
            int texture = textureOf(renderType);
            if (isEndPortal(renderType)) {
                // Its first texture is the purple sky; the layers that make the portal's look are the second one (dark, with pale blue and green specks).
                Identifier layers = textureLocation(renderType, "Sampler1");
                if (layers != null) {
                    texture = textureOf(layers);
                }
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
            MissedReport.INSTANCE.failure("custom_geometry " + renderTypeName(renderType), e + " (drawn by " + renderer.getClass().getName() + ")");
            if (FAILED.add("custom:" + renderType)) {
                TmcgiUeBridgeClient.LOGGER.warn("Custom geometry of {} could not be recorded", renderType, e);
            }
        } finally {
            currentDrawnBy = null;
            currentRenderType = null;
        }
    }

    /** A leash, as LeashFeatureRenderer draws it: from the leashed entity's offset to its holder. */
    private void recordLeash(PoseStack stack, EntityRenderState.LeashState leash) {
        if (!out.recording()) {
            return;
        }
        float[] pose = new Matrix4f(stack.last().pose()).translate((float) leash.offset.x, (float) leash.offset.y, (float) leash.offset.z).get(new float[16]);
        NeutralMesh strip = Strips.leash(pose, (float) (leash.end.x - leash.start.x), (float) (leash.end.y - leash.start.y), (float) (leash.end.z - leash.start.z), leash.slack);
        for (NeutralMesh shade : Strips.ribbon(strip)) {
            placeStrip(shade);
        }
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
        if (!(atlas instanceof net.fabricmc.fabric.api.client.renderer.v1.sprite.FabricTextureAtlas fabric)) {
            return;
        }
        net.fabricmc.fabric.api.client.renderer.v1.sprite.SpriteFinder finder = fabric.spriteFinder();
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

    @SuppressWarnings("unchecked")
    private void record(Model<?> model, Object state, PoseStack stack, RenderType renderType, int overlay, int color, Object uvMapping) {
        // The water mask (the patch inside a boat) only writes depth in Minecraft, to keep the water out of the boat; it has no colour or texture of its own. The renderer's
        // water is drawn over the boat's inside without it, so it is drawn as part of the boat: with the texture of the model that the entity drew before it, or not at all.
        boolean mask = out.recording() && isWaterMask(renderType);
        if (mask && REPORTED.add("mask-seen")) {
            TmcgiUeBridgeClient.LOGGER.info("Water mask submitted (texture of the model before it: {})", lastModelTexture);
        }
        // Without water around there is nothing to keep out of the boat.
        if (!out.recording() || (mask && (lastModelTexture < 0 || !maskWaterSurface()))) {
            return;
        }
        if (Translators.any() && Translators.renderTypeClaimed(renderTypeName(renderType))) {
            return;
        }
        if (!mask && isGlintOnly(renderType)) {
            int glint = flagsOf(renderType) & FLAG_GLINT_MASK;
            textureOf(glint == FLAG_GLINT_ARMOR ? ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR : ItemFeatureRenderer.ENCHANTED_GLINT_ITEM);
            out.markModel(model, poseOf(stack), glint, FLAG_GLINT_MASK | NO_GLINT);
            return;
        }
        // Minecraft poses a model only when it draws it (the feature renderer calls setupAnim just before renderToBuffer), and this
        // frame's drawing never happens: without this the parts keep the pose of whichever entity or frame was posed last.
        try {
            ((Model<Object>) model).setupAnim(state);
        } catch (RuntimeException e) {
            if (FAILED.add(model.getClass())) {
                TmcgiUeBridgeClient.LOGGER.warn("Model {} could not be posed", model.getClass().getName(), e);
            }
        }
        int texture;
        if (mask) {
            texture = lastModelTexture;
        } else if (uvMapping instanceof TextureAtlasSprite sprite) {
            // A model drawn with a sprite of an atlas (the books, the bell, the chests, the beds, the signs): the render type is the atlas, and the model's uv are those of the sprite's own image.
            texture = spriteTexture(sprite).id();
        } else if (uvMapping instanceof net.minecraft.client.resources.palette.PalettedTextureManager.Handle handle) {
            // A texture coloured by a palette at run time (worn armour trims since 26.x): a slot of a texture of the PalettedTextureManager, the model's uv those of the slot.
            texture = palettedTexture(handle);
        } else {
            texture = textureOf(renderType);
        }
        int flags = mask ? 0 : flagsOf(renderType);
        if ((flags & FLAG_GLINT_MASK) == FLAG_GLINT_ARMOR) {
            textureOf(ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR);
        } else if ((flags & FLAG_GLINT_MASK) != 0) {
            textureOf(ItemFeatureRenderer.ENCHANTED_GLINT_ITEM);
        }
        if (!mask) {
            lastModelTexture = texture;
            lastModel = model;
        } else if (lastModel == null) {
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
            collectCubes(lastModel.root(), maskSources);
        }
        try {
            walk(model.root(), stack, texture, flags, overlay, color);
        } finally {
            maskSources = null;
            out.endModel();
            currentRenderType = null;
            currentLayer++;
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

    @SuppressWarnings("unchecked")
    private void walk(ModelPart part, PoseStack stack, int texture, int flags, int overlay, int color) {
        if (!part.visible) {
            return;
        }
        try {
            List<ModelPart.Cube> cubes = (List<ModelPart.Cube>) CUBES.get(part);
            Map<String, ModelPart> children = (Map<String, ModelPart>) CHILDREN.get(part);
            if (cubes.isEmpty() && children.isEmpty()) {
                return;
            }
            stack.pushPose();
            part.translateAndRotate(stack);
            if (!part.skipDraw) {
                for (ModelPart.Cube cube : cubes) {
                    emit(cube, stack, texture, flags, overlay, color);
                }
            }
            for (ModelPart child : children.values()) {
                walk(child, stack, texture, flags, overlay, color);
            }
            stack.popPose();
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void collectCubes(ModelPart part, List<ModelPart.Cube> into) {
        try {
            into.addAll((List<ModelPart.Cube>) CUBES.get(part));
            for (ModelPart child : ((Map<String, ModelPart>) CHILDREN.get(part)).values()) {
                collectCubes(child, into);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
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
        var levelState = renderer.gameRenderState().levelRenderState;
        var dispatcher = minecraft.getBlockEntityRenderDispatcher();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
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
                        var state = dispatcher.tryExtractRenderState(blockEntity, partialTick, null, false);
                        if (state == null) {
                            state = dispatcher.tryExtractRenderState(blockEntity, partialTick, null, true);
                        }
                        if (state == null) {
                            continue;
                        }
                        beginEntity(blockEntityId);
                        currentSource = blockEntity;
                        currentLayer = 0;
                        lastModelTexture = -1;
                        lastModel = null;
                        PoseStack poseStack = new PoseStack();
                        poseStack.translate(pos.getX() - cameraPosition.x, pos.getY() - cameraPosition.y, pos.getZ() - cameraPosition.z);
                        dispatcher.submit(state, poseStack, collector, levelState.cameraRenderState);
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
        var levelState = renderer.gameRenderState().levelRenderState;
        var playerState = levelState.playerRenderState;
        var cameraState = levelState.cameraRenderState;
        var options = renderer.gameRenderState().optionsRenderState;
        if (!playerState.hasPlayer || playerState.firstPersonHandsAndItems == null || cameraState.isPanoramicMode
            || !options.cameraType.isFirstPerson() || cameraState.entityRenderState.isSleeping
            || renderer.gameRenderState().guiRenderState.isHudHidden
            || minecraft.gameMode == null || minecraft.gameMode.getPlayerMode() == net.minecraft.world.level.GameType.SPECTATOR) {
            return;
        }
        // The hand is the player's: a translator that took over players draws it too.
        if (Translators.any() && Translators.claimed(Channel.ENTITIES, "minecraft:player")) {
            return;
        }
        PoseStack poseStack = new PoseStack();
        poseStack.pushPose();
        poseStack.mulPose(cameraState.viewRotationMatrix.invert(new Matrix4f()));
        // Minecraft bobs the hand with the same bobbing as the world. The renderer turns its camera by that bobbing (POSE), and the hand is placed from the camera
        // without it, so it has it once on screen, like in Minecraft.
        beginEntity(HAND_ENTITY);
        currentSource = "hand";
        currentLayer = 0;
        renderer.firstPersonHandsAndItemsRenderer.submitHandsWithItems(cameraState.cameraEntityPartialTicks, poseStack, collector, playerState, playerState.firstPersonHandsAndItems);
        poseStack.popPose();
    }

    /** An item model's quads (what Minecraft draws for a held, dropped or framed item), at the pose that the layer has already set. */
    private void recordItem(PoseStack stack, int[] tints, ItemQuads quads, boolean foil) {
        if (!out.recording() || quads == null || quads.isEmpty()) {
            return;
        }
        List<ItemPart> parts = itemParts.get(quads);
        if (parts == null) {
            parts = defineItem(quads);
            itemParts.put(quads, parts);
        }
        if (foil) {
            textureOf(ItemFeatureRenderer.ENCHANTED_GLINT_ITEM);
        }
        writeParts(stack, parts, tints, NO_OVERLAY, foil ? FLAG_GLINT_ITEM : 0);
    }

    private void writeParts(PoseStack stack, List<ItemPart> parts, int[] tints, int overlay) {
        writeParts(stack, parts, tints, overlay, 0);
    }

    private void writeParts(PoseStack stack, List<ItemPart> parts, int[] tints, int overlay, int extraFlags) {
        for (ItemPart part : parts) {
            int color = part.tint() >= 0 && tints != null && part.tint() < tints.length ? tints[part.tint()] : -1;
            stack.last().pose().get(matrix);
            part(EntityRecords.SOURCE_SHAPE, part.cube(), part.cube(), part.texture(), part.flags() | extraFlags, color, overlay);
        }
    }

    /**
     * A block that an entity draws as a model (a lit TNT, a TNT minecart, a block display, what an enderman carries): the quads of the block's model parts, at the
     * pose that the renderer has set, with the overlay that Minecraft puts over it (the white flash of a TNT).
     */
    private void recordBlock(PoseStack stack, List<?> modelParts, int[] tints, int overlay) {
        if (!out.recording() || modelParts == null || modelParts.isEmpty()) {
            if (REPORTED.add("block-empty")) {
                TmcgiUeBridgeClient.LOGGER.info("A block model was submitted with no parts (records {}, parts {})", out.recording(), modelParts);
            }
            return;
        }
        BlockKey key = new BlockKey(modelParts);
        List<ItemPart> parts = blockParts.get(key);
        if (parts == null) {
            List<BakedQuad> quads = new ArrayList<>();
            for (Object object : modelParts) {
                net.minecraft.client.renderer.block.dispatch.BlockStateModelPart modelPart = (net.minecraft.client.renderer.block.dispatch.BlockStateModelPart) object;
                for (net.minecraft.core.Direction cull : CULLS) {
                    quads.addAll(modelPart.getQuads(cull));
                }
            }
            parts = defineQuads(quads);
            blockParts.put(key, parts);
            if (REPORTED.size() < 400) {
                TmcgiUeBridgeClient.LOGGER.info("A block model of {} part(s) with {} quad(s) became {} cube part(s)", modelParts.size(), quads.size(), parts.size());
            }
        }
        writeParts(stack, parts, tints, overlay);
    }

    private final Map<List<BakedQuad>, List<ItemPart>> meshParts = new HashMap<>();

    /** The quads of a Fabric mesh (a block model that a Fabric renderer made), recorded like the quads of a vanilla block model. */
    private void recordMesh(PoseStack stack, net.fabricmc.fabric.api.client.renderer.v1.mesh.MeshView mesh, int[] tints, int overlay) {
        if (!out.recording() || mesh == null || mesh.size() == 0) {
            return;
        }
        net.fabricmc.fabric.api.client.renderer.v1.sprite.SpriteFinder finder = blockSpriteFinder();
        if (finder == null) {
            return;
        }
        List<BakedQuad> quads = new ArrayList<>();
        mesh.forEach(quad -> quads.add(quad.toBakedQuad(finder.find(quad))));
        List<ItemPart> parts = meshParts.get(quads);
        if (parts == null) {
            if (meshParts.size() > 512) {
                meshParts.clear();
            }
            parts = defineQuads(quads);
            meshParts.put(quads, parts);
            if (REPORTED.size() < 400) {
                TmcgiUeBridgeClient.LOGGER.info("A mesh of {} quad(s) became {} cube part(s)", quads.size(), parts.size());
            }
        }
        writeParts(stack, parts, tints, overlay);
    }

    private static net.fabricmc.fabric.api.client.renderer.v1.sprite.SpriteFinder blockSpriteFinder() {
        Object atlas = Minecraft.getInstance().getTextureManager().getTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
        return atlas instanceof net.fabricmc.fabric.api.client.renderer.v1.sprite.FabricTextureAtlas fabric ? fabric.spriteFinder() : null;
    }

    /** A block that moves (a falling block, a block that a piston pushes): Minecraft draws it from its block state, so the model and the tint come from the state. */
    private void recordMovingBlock(PoseStack stack, net.minecraft.client.renderer.block.MovingBlockRenderState moving) {
        net.minecraft.world.level.block.state.BlockState state = moving.blockState;
        if (!out.recording() || state == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        List<net.minecraft.client.renderer.block.dispatch.BlockStateModelPart> modelParts = new ArrayList<>();
        long seed = moving.randomSeedPos != null ? state.getSeed(moving.randomSeedPos) : 42L;
        minecraft.getModelManager().getBlockStateModelSet().get(state).collectParts(net.minecraft.util.RandomSource.create(seed), modelParts);
        List<net.minecraft.client.color.block.BlockTintSource> sources = minecraft.getBlockColors().getTintSources(state);
        int[] tints = new int[sources.size()];
        for (int i = 0; i < tints.length; i++) {
            tints[i] = sources.get(i).colorInWorld(state, moving, moving.blockPos) | 0xFF000000;
        }
        recordBlock(stack, modelParts, tints, NO_OVERLAY);
    }

    /**
     * The quads of an item model grouped by sprite and tint, each group a cube. The sprite is a cell of an atlas: its own png is sent as the
     * texture (an animated one is a strip of frames, the first frame is shown), and the uv inside the atlas turned into the uv inside the sprite.
     */
    private List<ItemPart> defineItem(ItemQuads quads) {
        return defineQuads(quads.all());
    }

    private List<ItemPart> defineQuads(Iterable<BakedQuad> quads) {
        Map<String, List<BakedQuad>> groups = new java.util.LinkedHashMap<>();
        for (BakedQuad quad : quads) {
            BakedQuad.MaterialInfo info = quad.materialInfo();
            String key = info.sprite().contents().name() + "|" + info.tintIndex() + "|" + (info.layer().translucent() ? 1 : 0);
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(quad);
        }
        List<ItemPart> parts = new ArrayList<>();
        for (List<BakedQuad> group : groups.values()) {
            BakedQuad.MaterialInfo info = group.get(0).materialInfo();
            TextureAtlasSprite sprite = info.sprite();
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
            for (BakedQuad quad : group) {
                org.joml.Vector3f normal = new org.joml.Vector3f(quad.position1()).sub(quad.position0()).cross(new org.joml.Vector3f(quad.position2()).sub(quad.position0()));
                if (normal.lengthSquared() < 1.0e-12f) {
                    normal.set(0.0f, 1.0f, 0.0f);
                } else {
                    normal.normalize();
                }
                buffer.putFloat(normal.x).putFloat(normal.y).putFloat(normal.z);
                for (int vertex = 0; vertex < 4; vertex++) {
                    org.joml.Vector3fc position = quad.position(vertex);
                    long packed = quad.packedUV(vertex);
                    float u = (UVPair.unpackU(packed) - u0) / du;
                    float v = (UVPair.unpackV(packed) - v0) / dv / frames;
                    buffer.putFloat(position.x()).putFloat(position.y()).putFloat(position.z()).putFloat(u).putFloat(v);
                    centre[0] += position.x();
                    centre[1] += position.y();
                    centre[2] += position.z();
                }
            }
            float count = group.size() * 4.0f;
            cubeCenters.add(new float[]{centre[0] / count, centre[1] / count, centre[2] / count});
            cubeFrames.add(buffer.array());
            // Bit 2: the see-through comes from the texture itself (stained glass), whatever the colour says.
            parts.add(new ItemPart(id, texture, info.tintIndex(), info.layer().translucent() ? 1 | 4 : 0));
        }
        return parts;
    }

    /** How many square frames a texture's png holds (its height over its width). */
    /** A sprite's texture for the renderer: its id, and how many frames its image has one above the other (the uv of the sprite cover the first). */
    private record SpriteTexture(int id, int frames) {
    }

    /** By the atlas and the sprite's name (two atlases can have sprites of the same name). */
    private final Map<String, SpriteTexture> spriteTextures = new HashMap<>();

    /** The sources of each atlas (from its atlases/*.json in every pack), read once per capture: the capture is made anew when the packs change. */
    private final Map<Identifier, List<AtlasSource>> atlasSources = new HashMap<>();

    /**
     * Where an atlas finds its sprites. A directory source names its sprites by the file's path below textures/&lt;source&gt;/ with its prefix put in front
     * (blocks: source "block", prefix "block/"); a single source names one file, as itself or under the name it gives.
     */
    private record AtlasSource(String directory, String prefix, Identifier file, Identifier sprite) {
    }

    /**
     * The texture of a sprite of an atlas, wherever it was drawn from. The renderer gets each sprite's own png (with its _n and _s images, when a pack has them) rather
     * than the atlas. The file is textures/&lt;name&gt;.png for most atlases (blocks, items, the entity ones), but an atlas can name its sprites otherwise: the paintings'
     * are named without their directory ("kebab" is textures/painting/kebab.png). So the file is found as the atlas finds it, from the atlas's own sources; a sprite that
     * no file stands behind (made at run time, or from a source of a kind not known here) is sent as the pixels the atlas has for it.
     */
    private SpriteTexture spriteTexture(TextureAtlasSprite sprite) {
        Identifier atlas = sprite.atlasLocation();
        Identifier name = sprite.contents().name();
        String key = atlas + "|" + name;
        SpriteTexture known = spriteTextures.get(key);
        if (known != null) {
            return known;
        }
        Identifier file = spriteFile(atlas, name);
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

    /**
     * The texture of a palette coloured slot (a PalettedTextureManager.Handle: worn armour trims since 26.x): the slot's pixels as a texture of their own, so that the
     * model's uv (those of the slot, as with a sprite) fit. Only public interfaces: the handle's texture (textureLocation, from TextureManager.getTexture) and its corners
     * (UvMapping.getU and getV of 0 and 1). The manager's textures exist only on the graphics card (an atlas) or, when it is full, as a DynamicTexture; the atlas is
     * read back (TextureUtil.writeAsPNG, keeping the alpha) and the slot cut out a frame or two later (drainPaletted). Until then, and if it cannot be read, the part is untextured. Render thread.
     */
    private int palettedTexture(net.minecraft.client.resources.palette.PalettedTextureManager.Handle handle) {
        Identifier location = handle.textureLocation();
        float u0 = handle.getU(0.0f);
        float u1 = handle.getU(1.0f);
        float v0 = handle.getV(0.0f);
        float v1 = handle.getV(1.0f);
        String key = location + "@" + u0 + "," + v0 + "," + u1 + "," + v1;
        Integer known = palettedTextures.get(key);
        if (known != null) {
            return known;
        }
        int id = textureFrames.size();
        String name = "tmcgi:paletted/" + key;
        palettedTextures.put(key, id);
        textureNames.put(id, key);
        textureFrames.add(pngTextureFrame(id, name, new byte[0]));
        try {
            // Registered by the manager before the model was drawn with it (its render type names it), so getTexture finds it and registers nothing.
            Object texture = Minecraft.getInstance().getTextureManager().getTexture(location);
            if (texture instanceof net.minecraft.client.renderer.texture.DynamicTexture dynamic && dynamic.getPixels() != null) {
                textureFrames.set(id, pngTextureFrame(id, name, cutOut(dynamic.getPixels(), u0, v0, u1, v1, key)));
            } else if (texture instanceof net.minecraft.client.renderer.texture.AbstractTexture gpu && gpu.getTexture() != null) {
                // Read back as it is: the texture's own dump (Dumpable) makes the transparent pixels opaque black for viewing, which covered the armour under the trim.
                java.nio.file.Path directory = java.nio.file.Files.createTempDirectory("tmcgi-paletted");
                com.mojang.blaze3d.platform.TextureUtil.writeAsPNG(directory, "slot", gpu.getTexture(), 0, color -> color);
                palettedReads.put(id, new PalettedRead(directory, name, u0, v0, u1, v1, System.nanoTime() + PALETTED_READ_NANOS));
            } else if (REPORTED.add("paletted-kind:" + location)) {
                TmcgiUeBridgeClient.LOGGER.warn("The palette coloured texture {} is of a kind that cannot be read ({}): the part stays untextured", location,
                    texture.getClass().getName());
            }
        } catch (Exception e) {
            if (REPORTED.add("paletted-read:" + key)) {
                TmcgiUeBridgeClient.LOGGER.warn("The palette coloured texture {} could not be read", key, e);
            }
        }
        return id;
    }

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
    private Identifier spriteFile(Identifier atlas, Identifier name) {
        Identifier direct = Identifier.fromNamespaceAndPath(name.getNamespace(), "textures/" + name.getPath() + ".png");
        if (resourceExists(direct)) {
            return direct;
        }
        for (AtlasSource source : atlasSources.computeIfAbsent(atlas, EntityCapture::readAtlasSources)) {
            Identifier candidate = null;
            if (source.directory() != null && name.getPath().startsWith(source.prefix())) {
                candidate = Identifier.fromNamespaceAndPath(name.getNamespace(),
                    "textures/" + source.directory() + "/" + name.getPath().substring(source.prefix().length()) + ".png");
            } else if (source.file() != null && name.equals(source.sprite())) {
                candidate = Identifier.fromNamespaceAndPath(source.file().getNamespace(), "textures/" + source.file().getPath() + ".png");
            }
            if (candidate != null && resourceExists(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean resourceExists(Identifier location) {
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
    private static List<AtlasSource> readAtlasSources(Identifier atlas) {
        List<AtlasSource> sources = new ArrayList<>();
        String path = atlas.getPath();
        if (!path.startsWith("textures/atlas/") || !path.endsWith(".png")) {
            return sources;
        }
        Identifier definition = Identifier.fromNamespaceAndPath(atlas.getNamespace(),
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
                            Identifier file = Identifier.tryParse(object.get("resource").getAsString());
                            Identifier sprite = object.has("sprite") ? Identifier.tryParse(object.get("sprite").getAsString()) : file;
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

    /** SpriteContents.originalImage, or null where it cannot be had (another version): then a sprite without a file stays white, and nothing else is affected. */
    private static final Field SPRITE_ORIGINAL_IMAGE = optionalField(net.minecraft.client.renderer.texture.SpriteContents.class, "originalImage");

    private static Field optionalField(Class<?> type, String name) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            TmcgiUeBridgeClient.LOGGER.warn("{}.{} is not there: sprites without a file of their own will be white", type.getName(), name);
            return null;
        }
    }

    /** A texture of the sprite's first frame, from the pixels the atlas was made from (base image only); white if they cannot be read. Render thread. */
    private int spritePixelsTexture(String key, net.minecraft.client.renderer.texture.SpriteContents contents) {
        byte[] png = new byte[0];
        try {
            if (SPRITE_ORIGINAL_IMAGE != null && SPRITE_ORIGINAL_IMAGE.get(contents) instanceof com.mojang.blaze3d.platform.NativeImage original && !original.isClosed()) {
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

    private static int framesOf(Identifier location) {
        int[] size = resourceSize(location);
        if (size != null && size[0] > 0 && size[1] > size[0]) {
            return size[1] / size[0];
        }
        return 1;
    }

    /** The width and height of a png in the resource packs from its header alone (a pack's strip can be hundreds of megabytes), or null. */
    static int[] resourceSize(Identifier location) {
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
    private void recordFlame(PoseStack stack, EntityRenderState state, Quaternionf rotation) {
        if (!out.recording()) {
            return;
        }
        float s = state.boundingBoxWidth * 1.4f;
        Matrix4f m = new Matrix4f(stack.last().pose()).scale(s, s, s);
        float h = state.boundingBoxHeight / s;
        m.rotate(rotation);
        m.translate(0.0f, 0.0f, 0.3f - (float) ((int) h) * 0.02f);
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
            zo -= 0.03f;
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

        FlameStrip(int texture, Identifier location) {
            this.texture = texture;
            int[] size = resourceSize(location);
            int count = 1;
            if (size != null && size[0] > 0) {
                count = Math.max(1, size[1] / size[0]);
            }
            frames = count;
            int frameTime = 1;
            java.util.List<int[]> steps = new ArrayList<>();
            byte[] meta = readResource(Identifier.fromNamespaceAndPath(location.getNamespace(), location.getPath() + ".mcmeta"));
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
            for (ModelPart.Vertex vertex : polygon.vertices()) {
                low[0] = Math.min(low[0], vertex.worldX());
                low[1] = Math.min(low[1], vertex.worldY());
                low[2] = Math.min(low[2], vertex.worldZ());
                high[0] = Math.max(high[0], vertex.worldX());
                high[1] = Math.max(high[1], vertex.worldY());
                high[2] = Math.max(high[2], vertex.worldZ());
            }
        }
        cubeCenters.add(new float[]{(low[0] + high[0]) / 2, (low[1] + high[1]) / 2, (low[2] + high[2]) / 2});
        for (int p = 0; p < polygons.length; p++) {
            ModelPart.Polygon polygon = polygons[p];
            buffer.putFloat(polygon.normal().x()).putFloat(polygon.normal().y()).putFloat(polygon.normal().z());
            ModelPart.Vertex[] vertices = polygon.vertices();
            for (int v = 0; v < vertices.length; v++) {
                ModelPart.Vertex vertex = vertices[v];
                ModelPart.Vertex uv = uvSource != null ? uvSource.polygons[p].vertices()[v] : vertex;
                buffer.putFloat(vertex.worldX()).putFloat(vertex.worldY()).putFloat(vertex.worldZ());
                // A model with no texture size (the boat's water patch, when nothing gives it uv) has uv that are not numbers.
                buffer.putFloat(Float.isFinite(uv.u()) ? uv.u() : 0.0f).putFloat(Float.isFinite(uv.v()) ? uv.v() : 0.0f);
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
        Identifier location = textureLocation(renderType);
        if (location == null) {
            return -1;
        }
        return textureOf(location);
    }

    private int textureOf(Identifier location) {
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

    private record FinishedTexture(int id, Identifier location, byte[] frame) {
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
    private void recordNameTag(PoseStack stack, Vec3 attachment, int offset, net.minecraft.network.chat.Component text, net.minecraft.client.renderer.state.level.CameraRenderState camera) {
        // A name tag without a place to hang it (some servers' players, from their teams and the scoreboard): Minecraft draws nothing for it either.
        if (!out.recording() || attachment == null) {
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
            stack.rotate(camera.orientation);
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
    private void recordText(PoseStack stack, float x, float y, net.minecraft.util.FormattedCharSequence text, int color, int outline) {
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
        layerMatrix.set(stack.last().pose()).translate(middle - width / 2.0f, y + 7.0f - label.baseline() / (float) LabelExport.SCALE, 0.0f).scale(width, height, 1.0f).get(matrix);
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
    private static byte[] textureFrame(int id, Identifier location, boolean runtime) {
        byte[][] images = new byte[3][];
        String path = location.getPath();
        String base = path.endsWith(".png") ? path.substring(0, path.length() - 4) : path;
        String[] suffixes = {"", "_n", "_s"};
        for (int i = 0; i < 3; i++) {
            images[i] = readResource(Identifier.fromNamespaceAndPath(location.getNamespace(), base + suffixes[i] + ".png"));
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
    private static final java.util.Set<Identifier> ANIMATED_SPRITES = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * TEXTURE 11 of the three images (base, _n, _s; empty when absent), then (0.3.0, left out by older bridges) uint32 size + the .mcmeta text of an animated
     * sprite's strip (0 for the others): the renderer shows the frame its sequence says in the first frame's place, which the parts' uv cover.
     */
    private static byte[] textureFrame(int id, Identifier location, byte[][] images) {
        byte[] name = location.toString().getBytes(StandardCharsets.UTF_8);
        byte[] meta = new byte[0];
        if (ANIMATED_SPRITES.contains(location) && images[0].length > 0) {
            meta = readResource(Identifier.fromNamespaceAndPath(location.getNamespace(), location.getPath() + ".mcmeta"));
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

    private static final Method WRITE_TO_CHANNEL = findWriteToChannel();

    private static Method findWriteToChannel() {
        try {
            Method method = com.mojang.blaze3d.platform.NativeImage.class.getDeclaredMethod("writeToChannel", java.nio.channels.WritableByteChannel.class);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** An image as png bytes: encoded into memory by the method that writes a file, with a channel on a byte array in place of the file. A temporary file only if that method is gone. */
    static byte[] encodePng(com.mojang.blaze3d.platform.NativeImage image) throws java.io.IOException {
        // NativeImage hands its pixels to stb_image_write without checking they are still there: a closed image would make stb read and write freed memory.
        if (image.isClosed()) {
            throw new java.io.IOException("The image was closed before it could be written");
        }
        if (WRITE_TO_CHANNEL != null) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(64 * 1024);
            try (java.nio.channels.WritableByteChannel channel = java.nio.channels.Channels.newChannel(bytes)) {
                if (Boolean.TRUE.equals(WRITE_TO_CHANNEL.invoke(image, channel))) {
                    return bytes.toByteArray();
                }
            } catch (ReflectiveOperationException e) {
                // Falls through to the file.
            }
        }
        java.nio.file.Path temp = java.nio.file.Files.createTempFile("tmcgi-image", ".png");
        try {
            image.writeToFile(temp);
            return java.nio.file.Files.readAllBytes(temp);
        } finally {
            java.nio.file.Files.deleteIfExists(temp);
        }
    }

    private static final Field TEXTURES_BY_PATH = field(net.minecraft.client.renderer.texture.TextureManager.class, "byPath");

    /** The texture registered under the name, or null; unlike TextureManager.getTexture it does not register a missing one (which would load the missing texture under the name). */
    private static Object registeredTexture(Identifier location) {
        try {
            return ((Map<?, ?>) TEXTURES_BY_PATH.get(Minecraft.getInstance().getTextureManager())).get(location);
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    /**
     * The pixels of a texture that was made at run time (skins and capes, also those that mods download), written as a png; empty if they cannot be had (yet). The GPU copy
     * cannot be read back (the textures are made without copy source use), so the pixels come from the texture's own image: the one a DynamicTexture keeps, the one a
     * ReloadableTexture loads (most textures of mods are one), or what a Dumpable texture writes out.
     */
    static byte[] readRuntimeTexture(Identifier location) {
        Object texture = registeredTexture(location);
        try {
            if (texture instanceof net.minecraft.client.renderer.texture.DynamicTexture dynamic && dynamic.getPixels() != null) {
                return encodePng(dynamic.getPixels());
            }
            if (texture instanceof net.minecraft.client.renderer.texture.ReloadableTexture reloadable) {
                try (net.minecraft.client.renderer.texture.TextureContents contents = reloadable.loadContents(Minecraft.getInstance().getResourceManager())) {
                    if (contents.image() != null) {
                        return encodePng(contents.image());
                    }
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

    static byte[] readResource(Identifier location) {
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

    private static Identifier textureLocation(RenderType renderType) {
        return textureLocation(renderType, "Sampler0");
    }

    private static Identifier textureLocation(RenderType renderType, String sampler) {
        try {
            Object setup = RENDER_TYPE_STATE.get(renderType);
            Field texturesField = setup.getClass().getDeclaredField("textures");
            texturesField.setAccessible(true);
            Map<?, ?> textures = (Map<?, ?>) texturesField.get(setup);
            Object binding = textures.get(sampler);
            if (binding == null) {
                return null;
            }
            Method location = binding.getClass().getDeclaredMethod("location");
            location.setAccessible(true);
            return (Identifier) location.invoke(binding);
        } catch (ReflectiveOperationException e) {
            return null;
        }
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

    /** One drawing call of the inspect target: its method, its arguments as far as they say something, and how many records TMCGI made of it. */
    private void noteCall(Method method, Object[] args, int records) {
        Map<String, Object> call = new java.util.LinkedHashMap<>();
        call.put("call", method.getName());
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
            Identifier texture = textureLocation(renderType);
            return "render_type " + renderTypeName(renderType) + (texture != null ? " texture " + texture : "");
        }
        if (arg instanceof Number || arg instanceof Boolean) {
            return arg;
        }
        if (arg instanceof Identifier identifier) {
            return identifier.toString();
        }
        Class<?> type = arg.getClass();
        if (arg instanceof SubmitNodeCollector.CustomGeometryRenderer) {
            String mod = Translators.modOf(type);
            return "custom_geometry drawn by " + type.getName() + (mod != null ? " (mod " + mod + ")" : "");
        }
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
        Identifier location = surfaceLocation(id);
        textureNames.put(id, "surface " + name.substring(ModelStore.SURFACE_PREFIX.length()));
        textureFrames.add(textureFrame(id, location, new byte[3][0]));
        modelTextureFrames.put(id, 1);
        packSurface(id, name, surface);
        return id;
    }

    private static Identifier surfaceLocation(int id) {
        return Identifier.fromNamespaceAndPath("tmcgi", "surface/" + id);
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
        Map<String, Identifier> files = new HashMap<>();
        net.minecraft.client.renderer.texture.TextureAtlas atlas =
            registeredTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS) instanceof net.minecraft.client.renderer.texture.TextureAtlas a ? a : null;
        for (dev.leon.tmcgiue.api.Surface.Source source : new dev.leon.tmcgiue.api.Surface.Source[] {surface.base(), surface.normalSource(), surface.roughnessSource(),
            surface.metallicSource(), surface.specularSource(), surface.emissionSource(), surface.occlusionSource()}) {
            if (source == null || source.name() == null || files.containsKey(source.name())) {
                continue;
            }
            Identifier file = Identifier.tryParse(source.name());
            if (file != null && atlas != null) {
                TextureAtlasSprite sprite = atlas.getSprite(file);
                if (sprite != null && sprite != atlas.missingSprite()) {
                    Identifier spritePng = spriteFile(sprite.atlasLocation(), sprite.contents().name());
                    file = spritePng != null ? spritePng : file;
                }
            }
            files.put(source.name(), file);
        }
        Identifier location = surfaceLocation(id);
        String shown = name.substring(ModelStore.SURFACE_PREFIX.length());
        TEXTURE_WORKER.execute(() -> {
            try {
                byte[][] images = dev.leon.tmcgiue.core.SurfacePacker.pack(surface, source -> {
                    Identifier file = files.get(source);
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
            Identifier id = Identifier.tryParse(name);
            if (id == null) {
                return -1;
            }
            if (registeredTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS) instanceof net.minecraft.client.renderer.texture.TextureAtlas atlas) {
                TextureAtlasSprite sprite = atlas.getSprite(id);
                if (sprite != null && sprite != atlas.missingSprite()) {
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
            if (entity == null || entity.isRemoved() || entity.distanceToSqr(rigCamera.position()) > rigRangeSquared) {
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
            return rigCamera != null && rigCamera.entity() != null && rigCamera.entity().getId() == entityId && !rigCamera.isDetached();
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
        if (currentSource instanceof net.minecraft.client.renderer.state.level.ParticleGroupRenderState group) {
            return group.getClass();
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
        if (currentSource instanceof net.minecraft.client.renderer.state.level.ParticleGroupRenderState group) {
            return "particles " + group.getClass().getName();
        }
        return String.valueOf(currentSource);
    }

    /** The name Minecraft gives a render type ("entity_cutout"), or null. */
    private static String renderTypeName(RenderType renderType) {
        try {
            return renderType == null ? null : String.valueOf(RENDER_TYPE_NAME.get(renderType));
        } catch (IllegalAccessException e) {
            return null;
        }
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
        try {
            String name = String.valueOf(RENDER_TYPE_NAME.get(renderType));
            return name.contains("end_portal") || name.contains("end_gateway");
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    /**
     * The enchantment glint drawn over a model as the same model again, with the glint as its only texture. It becomes a flag of the model under it (EntityRecords.markModel).
     * 26.3: only trimmed armour (trimmed_armor_glint) and shields with a pattern (patterned_shield_glint) do it, the others have the glint in their own render type.
     */
    private static boolean isGlintOnly(RenderType renderType) {
        if (renderType == null || !String.valueOf(renderTypeName(renderType)).contains("glint")) {
            return false;
        }
        Identifier texture = textureLocation(renderType);
        return ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR.equals(texture) || ItemFeatureRenderer.ENCHANTED_GLINT_ITEM.equals(texture);
    }

    private static float[] poseOf(PoseStack stack) {
        return stack.last().pose().get(new float[16]);
    }

    private static boolean isWaterMask(RenderType renderType) {
        try {
            return String.valueOf(RENDER_TYPE_NAME.get(renderType)).contains("water_mask");
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    /** Bit 0: blended (translucent), bit 1: drawn at full brightness (eyes, glowing layers). Bits 8 and 9 are added when it is written (withShadowFlags). */
    private static int flagsOf(RenderType renderType) {
        String name;
        try {
            name = String.valueOf(RENDER_TYPE_NAME.get(renderType));
        } catch (IllegalAccessException e) {
            return 0;
        }
        int flags = 0;
        // The name is not enough: the beacon's beam and its blended glow are both "beacon_beam".
        if (name.contains("trans") || renderType.hasBlending()) {
            flags |= 1;
        }
        if (name.contains("eyes") || name.contains("emissive") || name.contains("energy_swirl") || name.contains("beacon")) {
            flags |= 2;
        }
        if (name.contains("glint")) {
            flags |= name.contains("armor") ? FLAG_GLINT_ARMOR : FLAG_GLINT_ENTITY;
        }
        return flags;
    }
}
