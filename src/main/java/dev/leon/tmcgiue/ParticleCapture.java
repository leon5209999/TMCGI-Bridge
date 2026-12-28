package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import dev.leon.tmcgiue.core.SpriteIndex;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Particles. Minecraft simulates them and puts every textured quad of a particle (also the ones of other mods) in a QuadParticleRenderState; this reads the
 * quads, exactly as Minecraft would draw them (position relative to the camera, the sprite's uv in its atlas, colour, light), and sends them as one PARTICLES
 * frame per rendered frame. The renderer only draws them. The atlases they use are put together from the sprites on a worker thread and sent once as ATLAS
 * frames; a particle whose atlas is not there yet is not sent. Only the particle atlas goes as a whole: of the others (blocks, items), which a high resolution pack makes
 * larger than a frame may be, each sprite a particle uses is sent as an atlas of one picture, uv 0 to 1 (SpriteIndex). So is a texture that is not an atlas.
 * Particles drawn with models, items or custom geometry are not quads: EntityCapture records them (recordParticleGroups). What is left out for longer than a
 * moment is written in the missed report (particles_dropped).
 * <p>
 * The renderer lights the particles with its own light, so Minecraft's brightness is not sent. What is sent is how much a particle shines by itself: Minecraft
 * gives a particle the light of the world where it is (Particle.getLightCoords: LightCoordsUtil.getLightCoords at its block), and a particle that glows (flames,
 * lava, end rods, and those of mods, which do it the same way) asks for more block light than that. The part above the world's block light is its emission.
 */
final class ParticleCapture {
    /** What one frame may carry; more would be a storm nobody can read anyway. */
    private static final int MAX_QUADS = 8000;
    /** The particle atlas goes as a whole up to this many texels (its png is at most 64 MB then; a frame may have 192 MB). */
    private static final long MAX_WHOLE_ATLAS = 4096L * 4096L;
    /** The longest side of a sprite's own picture: a larger sprite is thinned out (a particle is a tenth of a block large). */
    private static final int MAX_PICTURE = 512;
    private static final Field ORIGINAL_IMAGE = field(SpriteContents.class, "originalImage");
    private static final Field SPRITES = field(TextureAtlas.class, "sprites");
    private static final Field ATLAS_WIDTH = field(TextureAtlas.class, "width");
    private static final Field ATLAS_HEIGHT = field(TextureAtlas.class, "height");

    private final BridgeConnection connection;
    private final SubmitNodeCollector collector = recorder();
    /** The atlas texture objects that were exported (a new object after a resource reload means the atlas has to be sent again). */
    private final Map<Identifier, TextureHandle> exported = new ConcurrentHashMap<>();
    private final Set<Identifier> pending = ConcurrentHashMap.newKeySet();
    /** When an atlas that could not be put together may be tried again (nanoTime): during a resource reload its sprites are not there yet. */
    private final Map<Identifier, Long> retryAt = new ConcurrentHashMap<>();
    /** The atlases whose sprites are sent one by one, with what has been sent of them. */
    private final Map<Identifier, SpriteIndex<TextureAtlasSprite>> indexes = new java.util.HashMap<>();
    /** Since when (nanoTime) the groups of a texture have been left out, while they are; reported as dropped after DROPPED_AFTER. */
    private final Map<Identifier, Long> leftOutSince = new ConcurrentHashMap<>();
    /** What was reported as dropped once already (more only while a report window is open). */
    private final Set<String> droppedSeen = ConcurrentHashMap.newKeySet();
    private static final long DROPPED_AFTER = 2_000_000_000L;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "TMCGI-Particle-Atlas");
        thread.setDaemon(true);
        return thread;
    });
    private final QuadRecorder quads = new QuadRecorder();
    private int generation = -1;
    private boolean sentEmpty;
    private boolean warned;
    private long logged;

    // The frame being built.
    private ByteArrayOutputStream groups;
    private int groupCount;
    private int quadTotal;
    private double cameraX;
    private double cameraY;
    private double cameraZ;
    private ClientLevel level;
    /** The world's light (packed light coordinates) at each block a particle of this frame is in, by BlockPos.asLong; -1 when not looked up yet. */
    private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap worldLight = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
    {
        worldLight.defaultReturnValue(-1);
    }

    ParticleCapture(BridgeConnection connection) {
        this.connection = connection;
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

    /**
     * The particles of this frame: Minecraft's own extraction, or one made here when Minecraft did not extract them (it does not draw the world). Null when there
     * are none to be had. EntityCapture records the groups that are not quads from the same state.
     */
    static ParticlesRenderState state(Minecraft minecraft, GameRenderer renderer, Camera camera) {
        if (minecraft.level == null || camera == null || !camera.isInitialized()) {
            return null;
        }
        try {
            LevelRenderState levelState = renderer.gameRenderState().levelRenderState;
            CameraRenderState cameraState = levelState.cameraRenderState;
            ParticlesRenderState state = levelState.particlesRenderState;
            if (state.particles.isEmpty() && cameraState.cullFrustum != null) {
                state = new ParticlesRenderState();
                minecraft.particleEngine.extract(state, cameraState.cullFrustum, camera, minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
            }
            return state;
        } catch (RuntimeException e) {
            if (!stateWarned) {
                stateWarned = true;
                TmcgiUeBridgeClient.LOGGER.warn("The particles could not be extracted", e);
            }
            return null;
        }
    }

    private static boolean stateWarned;

    /** Once per rendered frame, after the extraction of the level; particles is this frame's state (see state). */
    void capture(Minecraft minecraft, GameRenderer renderer, Camera camera, ParticlesRenderState particles) {
        if (generation != connection.epoch()) {
            generation = connection.epoch();
            exported.clear();
            pending.clear();
            retryAt.clear();
            indexes.clear();
            leftOutSince.clear();
            sentEmpty = false;
        }
        level = minecraft.level;
        if (level == null) {
            return;
        }
        Vec3 position = camera.position();
        cameraX = position.x;
        cameraY = position.y;
        cameraZ = position.z;
        worldLight.clear();
        hooked = Translators.any() && dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.hasParticleHooks();
        reporting = dev.leon.tmcgiue.core.MissedReport.INSTANCE.collectingDraws();
        // For the next frame's extraction (Minecraft extracts before this runs): the quads' type ids, only while someone hooks particles or a missed report is open.
        ParticleTypes.recording = hooked || reporting;
        groups = new ByteArrayOutputStream(64 * 1024);
        groupCount = 0;
        quadTotal = 0;
        try {
            if (particles != null) {
                // Every group: one a mod made may submit quads and models both (the models are EntityCapture's, this recorder leaves them).
                particles.submit(collector, renderer.gameRenderState().levelRenderState.cameraRenderState);
            }
        } catch (RuntimeException e) {
            if (!warned) {
                warned = true;
                TmcgiUeBridgeClient.LOGGER.warn("The particles could not be recorded", e);
            }
        }
        long now = System.nanoTime();
        if (now - logged > 10_000_000_000L && quadTotal > 0) {
            logged = now;
            TmcgiUeBridgeClient.LOGGER.info("Particles: {} quads in {} groups sent in this frame", quadTotal, groupCount);
        }
        if (groupCount == 0) {
            if (sentEmpty) {
                return;
            }
            sentEmpty = true;
        } else {
            sentEmpty = false;
        }
        byte[] body = groups.toByteArray();
        ByteBuffer frame = ByteBuffer.allocate(5 + 24 + 4 + body.length).order(ByteOrder.LITTLE_ENDIAN);
        frame.putInt(1 + 24 + 4 + body.length).put((byte) BridgeProtocol.PARTICLES);
        frame.putDouble(cameraX).putDouble(cameraY).putDouble(cameraZ);
        frame.putInt(groupCount);
        frame.put(body);
        connection.sendParticles(frame.array());
        groups = null;
    }

    private SubmitNodeCollector recorder() {
        InvocationHandler handler = (proxy, method, args) -> {
            String name = method.getName();
            if (name.equals("order")) {
                return proxy;
            }
            if (name.equals("submitQuadParticleGroup") && args != null && args.length == 1) {
                group((QuadParticleRenderState) args[0]);
                return null;
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            return null;
        };
        return (SubmitNodeCollector) Proxy.newProxyInstance(ParticleCapture.class.getClassLoader(), new Class<?>[]{SubmitNodeCollector.class}, handler);
    }

    /** PARTICLES group: uint16 length + atlas name, uint8 translucent, int32 quads, per quad 4 x (x y z u v) floats, int32 argb colour, float emission. */
    private void group(QuadParticleRenderState state) {
        if (groups == null) {
            return;
        }
        for (SingleQuadParticle.Layer layer : state.layers()) {
            Identifier atlas = layer.textureAtlasLocation();
            if (quadTotal >= MAX_QUADS) {
                dropped(atlas, "over_limit", state, layer);
                continue;
            }
            TextureAtlas split = splitAtlas(atlas);
            SpriteIndex<TextureAtlasSprite> index = split == null ? null : spriteIndex(atlas, split);
            if (split == null ? !atlasReady(atlas) : index == null) {
                notReady(atlas, state, layer);
                continue;
            }
            if (split == null) {
                leftOutSince.remove(atlas);
            }
            quads.clear();
            state.buildLayer(layer, quads);
            if (quads.vertices / 4 > MAX_QUADS - quadTotal) {
                dropped(atlas, "over_limit", state, layer);
            }
            int count = Math.min(quads.vertices / 4, MAX_QUADS - quadTotal);
            if (count <= 0) {
                continue;
            }
            // By atlas name: one group, or one for each sprite's picture.
            Map<String, ByteArrayOutputStream> bodies = new java.util.LinkedHashMap<>();
            String whole = atlas.toString();
            int missing = 0;
            java.util.List<String> types = hooked && state instanceof ParticleTypes.Recorded recorded ? recorded.tmcgiue$types(layer) : null;
            // The positions are relative to the camera in Minecraft's own extraction; make sure of it by looking at the first corner.
            boolean absolute = false;
            if (quads.x[0] * quads.x[0] + quads.y[0] * quads.y[0] + quads.z[0] * quads.z[0]
                > square(quads.x[0] - cameraX) + square(quads.y[0] - cameraY) + square(quads.z[0] - cameraZ)) {
                absolute = true;
            }
            for (int quad = 0; quad < count; quad++) {
                String name = whole;
                if (index != null) {
                    SpriteIndex.Entry<TextureAtlasSprite> entry = index.find(quads.u, quads.v, quad * 4);
                    if (entry == null || !spriteReady(entry)) {
                        missing++;
                        continue;
                    }
                    entry.toPicture(quads.u, quads.v, quad * 4);
                    name = entry.name;
                }
                // The middle of the quad, relative to the camera: where the particle is.
                double middleX = 0.0;
                double middleY = 0.0;
                double middleZ = 0.0;
                for (int corner = 0; corner < 4; corner++) {
                    int i = quad * 4 + corner;
                    corners[corner * 3] = absolute ? (float) (quads.x[i] - cameraX) : quads.x[i];
                    corners[corner * 3 + 1] = absolute ? (float) (quads.y[i] - cameraY) : quads.y[i];
                    corners[corner * 3 + 2] = absolute ? (float) (quads.z[i] - cameraZ) : quads.z[i];
                    middleX += corners[corner * 3] * 0.25;
                    middleY += corners[corner * 3 + 1] * 0.25;
                    middleZ += corners[corner * 3 + 2] * 0.25;
                }
                int color = quads.color[quad * 4];
                float emission = emission(quads.light[quad * 4], cameraX + middleX, cameraY + middleY, cameraZ + middleZ);
                if (hooked) {
                    float dx = corners[0] - corners[6], dy = corners[1] - corners[7], dz = corners[2] - corners[8];
                    float half = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * 0.5f / (float) Math.sqrt(2.0);
                    particle.set(types != null && quad < types.size() ? types.get(quad) : null, cameraX + middleX, cameraY + middleY, cameraZ + middleZ, half, color,
                        LightCoordsUtil.block(quads.light[quad * 4]));
                    dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.runParticleHooks(particle);
                    if (particle.hidden) {
                        continue;
                    }
                    color = particle.color;
                    if (particle.emissive) {
                        emission = 1.0f;
                    }
                    if (particle.halfSize != half && half > 1.0e-6f) {
                        float scale = particle.halfSize / half;
                        for (int corner = 0; corner < 4; corner++) {
                            corners[corner * 3] = (float) (middleX + (corners[corner * 3] - middleX) * scale);
                            corners[corner * 3 + 1] = (float) (middleY + (corners[corner * 3 + 1] - middleY) * scale);
                            corners[corner * 3 + 2] = (float) (middleZ + (corners[corner * 3 + 2] - middleZ) * scale);
                        }
                    }
                }
                record.clear();
                for (int corner = 0; corner < 4; corner++) {
                    int i = quad * 4 + corner;
                    record.putFloat(corners[corner * 3]).putFloat(corners[corner * 3 + 1]).putFloat(corners[corner * 3 + 2]);
                    record.putFloat(quads.u[i]).putFloat(quads.v[i]);
                }
                record.putInt(color).putFloat(emission);
                bodies.computeIfAbsent(name, key -> new ByteArrayOutputStream(88 * 32)).write(record.array(), 0, 88);
            }
            if (bodies.isEmpty() && missing > 0) {
                notReady(atlas, state, layer);
                continue;
            }
            if (index != null) {
                leftOutSince.remove(atlas);
            }
            for (Map.Entry<String, ByteArrayOutputStream> entry : bodies.entrySet()) {
                byte[] name = entry.getKey().getBytes(StandardCharsets.UTF_8);
                byte[] body = entry.getValue().toByteArray();
                ByteBuffer head = ByteBuffer.allocate(2 + name.length + 1 + 4).order(ByteOrder.LITTLE_ENDIAN);
                head.putShort((short) name.length).put(name).put((byte) (layer.translucent() ? 1 : 0)).putInt(body.length / 88);
                groups.write(head.array(), 0, head.position());
                groups.write(body, 0, body.length);
                groupCount++;
                quadTotal += body.length / 88;
            }
        }
    }

    /** One quad of a group: 4 x (x y z u v) floats, int32 argb colour, float emission. */
    private final ByteBuffer record = ByteBuffer.allocate(88).order(ByteOrder.LITTLE_ENDIAN);

    /** Particles left out in this frame because their picture has not been sent: reported once that has lasted. */
    private void notReady(Identifier atlas, QuadParticleRenderState state, SingleQuadParticle.Layer layer) {
        long now = System.nanoTime();
        Long since = leftOutSince.putIfAbsent(atlas, now);
        if (since != null && now - since > DROPPED_AFTER) {
            dropped(atlas, Minecraft.getInstance().getTextureManager().getTexture(atlas) == null ? "texture_missing" : "texture_not_ready", state, layer);
        }
    }

    private boolean hooked;
    /** A missed report window is open: the dropped groups are counted in every frame. */
    private boolean reporting;

    /**
     * A layer of particles that is left out (reason: texture_missing, texture_not_ready, over_limit), into the missed report: the first time for each texture, reason
     * and types, and in every frame while a report window is open. The particle types are known while they are recorded (ParticleTypes.recording).
     */
    private void dropped(Identifier texture, String reason, QuadParticleRenderState state, SingleQuadParticle.Layer layer) {
        String types = "?";
        if (state instanceof ParticleTypes.Recorded recorded) {
            List<String> list = recorded.tmcgiue$types(layer);
            if (list != null) {
                java.util.TreeSet<String> distinct = new java.util.TreeSet<>();
                for (String type : list) {
                    if (type != null) {
                        distinct.add(type);
                    }
                }
                if (!distinct.isEmpty()) {
                    types = String.join(",", distinct.size() > 4 ? List.copyOf(distinct).subList(0, 4) : distinct) + (distinct.size() > 4 ? ",..." : "");
                }
            }
        }
        String key = texture + " | " + reason + " | " + types;
        if (droppedSeen.add(key)) {
            TmcgiUeBridgeClient.LOGGER.info("Particles with the texture {} are left out ({}, types {})", texture, reason, types);
        } else if (!reporting) {
            return;
        }
        dev.leon.tmcgiue.core.MissedReport.INSTANCE.particlesDropped(texture.toString(), reason, types, "submitQuadParticleGroup");
    }

    private final float[] corners = new float[12];
    private final Hooked particle = new Hooked();

    /** The particle the translators' hooks see (one object, reused). */
    private static final class Hooked implements dev.leon.tmcgiue.api.CapturedParticle {
        String type;
        double x;
        double y;
        double z;
        float halfSize;
        int color;
        int light;
        boolean emissive;
        boolean hidden;

        void set(String type, double x, double y, double z, float halfSize, int color, int light) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.z = z;
            this.halfSize = halfSize;
            this.color = color;
            this.light = light;
            this.emissive = false;
            this.hidden = false;
        }

        @Override
        public String typeId() {
            return type;
        }

        @Override
        public double x() {
            return x;
        }

        @Override
        public double y() {
            return y;
        }

        @Override
        public double z() {
            return z;
        }

        @Override
        public float size() {
            return halfSize;
        }

        @Override
        public void size(float halfSize) {
            if (!Float.isNaN(halfSize) && halfSize >= 0.0f) {
                this.halfSize = halfSize;
            }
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
        public int light() {
            return light;
        }

        @Override
        public void emissive(boolean emissive) {
            this.emissive = emissive;
        }

        @Override
        public void hide() {
            hidden = true;
        }
    }

    private static double square(double value) {
        return value * value;
    }

    /**
     * How much a particle at (x, y, z) with the light coordinates it asked for shines by itself, 0 to 1: its block light above the block light the world has there
     * (what Particle.getLightCoords would give it). Full brightness where the world is not fully bright counts as 1 (inside lava, where the world's block light is 15
     * already). Known limit: the middle of the quad is the particle's place in this frame, Particle.getLightCoords takes the place of its last tick, so a particle
     * crossing into a darker block can show a little emission for a frame.
     */
    private float emission(int light, double x, double y, double z) {
        int own = LightCoordsUtil.block(light);
        if (own == 0 || level == null) {
            return 0.0f;
        }
        net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(x, y, z);
        long key = pos.asLong();
        int world = worldLight.get(key);
        if (world < 0) {
            world = level.hasChunkAt(pos) ? LightCoordsUtil.getLightCoords(level, pos) : 0;
            worldLight.put(key, world);
        }
        if (light == LightCoordsUtil.FULL_BRIGHT && world != LightCoordsUtil.FULL_BRIGHT) {
            return 1.0f;
        }
        return Math.max(0, own - LightCoordsUtil.block(world)) / 15.0f;
    }

    /** The atlas at that place when its sprites are sent one by one; null for the particle atlas, which goes as a whole, and for a texture that is not an atlas. */
    private static TextureAtlas splitAtlas(Identifier location) {
        TextureAtlas atlas = RuntimeTextures.atlas(location);
        return atlas == null || location.equals(TextureAtlas.LOCATION_PARTICLES) && texels(atlas) <= MAX_WHOLE_ATLAS ? null : atlas;
    }

    private static long texels(TextureAtlas atlas) {
        try {
            return (long) ATLAS_WIDTH.getInt(atlas) * ATLAS_HEIGHT.getInt(atlas);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The sprites of an atlas by their place, made again after a resource reload; null while the atlas has none. */
    @SuppressWarnings("unchecked")
    private SpriteIndex<TextureAtlasSprite> spriteIndex(Identifier location, TextureAtlas atlas) {
        List<TextureAtlasSprite> sprites;
        try {
            sprites = (List<TextureAtlasSprite>) SPRITES.get(atlas);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        if (sprites == null || sprites.isEmpty()) {
            return null;
        }
        SpriteIndex<TextureAtlasSprite> index = indexes.get(location);
        if (index == null || index.source != sprites) {
            index = new SpriteIndex<>(sprites);
            for (TextureAtlasSprite sprite : sprites) {
                index.add(sprite, location + "#" + sprite.contents().name(), sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1());
            }
            indexes.put(location, index);
        }
        return index;
    }

    /** Whether the sprite's picture has been sent. If not, it is copied here, and encoded and sent on the worker thread (once), as atlasReady does with an atlas. */
    private boolean spriteReady(SpriteIndex.Entry<TextureAtlasSprite> entry) {
        if (entry.sent) {
            return true;
        }
        if (entry.sending || entry.failed && System.nanoTime() - entry.retryAt < 0) {
            return false;
        }
        NativeImage copy = null;
        try {
            copy = picture(entry.sprite);
        } catch (Exception | LinkageError e) {
            if (!entry.failed) {
                TmcgiUeBridgeClient.LOGGER.warn("The particle picture {} could not be made (it is tried again)", entry.name, e);
            }
        }
        if (copy == null) {
            entry.retryAt = System.nanoTime() + 2_000_000_000L;
            entry.failed = true;
            return false;
        }
        entry.sending = true;
        NativeImage image = copy;
        worker.execute(() -> {
            try (image) {
                sendAtlas(entry.name, image);
                entry.sent = true;
            } catch (Exception | LinkageError e) {
                if (!entry.failed) {
                    TmcgiUeBridgeClient.LOGGER.warn("The particle picture {} could not be sent (it is tried again)", entry.name, e);
                }
                entry.retryAt = System.nanoTime() + 2_000_000_000L;
                entry.failed = true;
            } finally {
                entry.sending = false;
            }
        });
        return false;
    }

    /** The first frame of the sprite in an image of its own, at most MAX_PICTURE large; null when its image is gone. On the render thread only (see assembleAtlas). */
    private static NativeImage picture(TextureAtlasSprite sprite) throws Exception {
        SpriteContents contents = sprite.contents();
        if (!(ORIGINAL_IMAGE.get(contents) instanceof NativeImage original) || original.isClosed()) {
            return null;
        }
        int step = SpriteIndex.step(contents.width(), contents.height(), MAX_PICTURE);
        int width = Math.max(1, contents.width() / step);
        int height = Math.max(1, contents.height() / step);
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, true);
        try {
            if (step == 1) {
                original.copyRect(image, 0, 0, 0, 0, width, height, false, false);
            } else {
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        original.copyRect(image, x * step, y * step, x, y, 1, 1, false, false);
                    }
                }
            }
        } catch (Exception | LinkageError e) {
            image.close();
            throw e;
        }
        return image;
    }

    /** Whether the atlas has been sent. If not, it is put together and sent on the worker thread (once). */
    private boolean atlasReady(Identifier location) {
        TextureHandle texture = Minecraft.getInstance().getTextureManager().getTexture(location);
        if (texture == null) {
            return false;
        }
        if (exported.get(location) == texture) {
            return true;
        }
        Long later = retryAt.get(location);
        if (later != null && System.nanoTime() - later < 0) {
            return false;
        }
        TextureAtlas atlas = RuntimeTextures.atlas(location);
        if (atlas == null) {
            // A texture of its own: an atlas of one picture.
            if (exportPicture(location)) {
                exported.put(location, texture);
                retryAt.remove(location);
                return true;
            }
            if (!RuntimeTextures.reading(location)) {
                retryAt.put(location, System.nanoTime() + 2_000_000_000L);
            }
            return false;
        }
        if (!pending.contains(location)) {
            // The sprites' images belong to the render thread, which frees them on a resource reload: they are copied here, and the worker only encodes and sends
            // the copy. (Copying them on the worker let a reload free them halfway, and stb_image_write then wrote out of bounds in lwjgl_stb, killing the game.)
            NativeImage copy;
            try {
                copy = assembleAtlas(atlas);
            } catch (Exception | LinkageError e) {
                if (retryAt.put(location, System.nanoTime() + 2_000_000_000L) == null) {
                    TmcgiUeBridgeClient.LOGGER.warn("The particle atlas {} could not be put together (it is tried again)", location, e);
                }
                return false;
            }
            if (copy == null) {
                retryAt.put(location, System.nanoTime() + 2_000_000_000L);
                return false;
            }
            pending.add(location);
            worker.execute(() -> {
                try (copy) {
                    sendAtlas(location.toString(), copy);
                    exported.put(location, texture);
                    retryAt.remove(location);
                } catch (Exception | LinkageError e) {
                    if (retryAt.put(location, System.nanoTime() + 2_000_000_000L) == null) {
                        TmcgiUeBridgeClient.LOGGER.warn("The particle atlas {} could not be put together (it is tried again)", location, e);
                    }
                } finally {
                    pending.remove(location);
                }
            });
        }
        return false;
    }

    /** A texture that is not an atlas, sent as an ATLAS of that one picture (the particles' uv are 0 to 1 in it). False when its pixels cannot be had (yet). */
    private boolean exportPicture(Identifier location) {
        byte[] png = EntityCapture.readRuntimeTexture(location);
        if (png.length == 0 && RuntimeTextures.reading(location)) {
            // Its pixels come back from the graphics card in a frame or two.
            return false;
        }
        if (png.length == 0) {
            png = EntityCapture.readResource(location);
        }
        // The size from the png's header (IHDR: width and height, big endian, at 16 and 20).
        if (png.length < 24 || png[12] != 'I' || png[13] != 'H' || png[14] != 'D' || png[15] != 'R') {
            return false;
        }
        int width = ByteBuffer.wrap(png, 16, 4).getInt();
        int height = ByteBuffer.wrap(png, 20, 4).getInt();
        if (width <= 0 || height <= 0) {
            return false;
        }
        byte[] name = location.toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer frame = ByteBuffer.allocate(5 + 2 + name.length + 8 + 4 + png.length).order(ByteOrder.LITTLE_ENDIAN);
        frame.putInt(frame.capacity() - 4).put((byte) BridgeProtocol.ATLAS);
        frame.putShort((short) name.length).put(name).putInt(width).putInt(height).putInt(png.length).put(png);
        connection.send(frame.array());
        TmcgiUeBridgeClient.LOGGER.info("The particle texture {} was sent as an atlas of one picture ({} x {}, {} KB)", location, width, height, png.length / 1024);
        return true;
    }

    /**
     * The first frame of every sprite at its place (inside its padding), in an image of its own; null when there is nothing to copy (yet). On the render thread
     * only: the sprites' images are the render thread's, freed by a resource reload.
     */
    @SuppressWarnings("unchecked")
    private static NativeImage assembleAtlas(TextureAtlas atlas) throws Exception {
        int width = ATLAS_WIDTH.getInt(atlas);
        int height = ATLAS_HEIGHT.getInt(atlas);
        List<TextureAtlasSprite> sprites = (List<TextureAtlasSprite>) SPRITES.get(atlas);
        if (width <= 0 || height <= 0 || sprites == null || sprites.isEmpty()) {
            return null;
        }
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, true);
        int copied = 0;
        try {
            for (TextureAtlasSprite sprite : List.copyOf(sprites)) {
                SpriteContents contents = sprite.contents();
                if (ORIGINAL_IMAGE.get(contents) instanceof NativeImage original && !original.isClosed()) {
                    // The sprite's pixels start after its padding: getX() and getY() are the corner of the padded cell, the sprite's uv (what the particles use) begin inside it.
                    int x = Math.round(sprite.getU0() * width);
                    int y = Math.round(sprite.getV0() * height);
                    original.copyRect(image, 0, 0, x, y, contents.width(), contents.height(), false, false);
                    copied++;
                }
            }
        } catch (Exception | LinkageError e) {
            image.close();
            throw e;
        }
        if (copied == 0) {
            // Every sprite image is gone (a reload is under way): an empty atlas would make the particles invisible for good.
            image.close();
            return null;
        }
        return image;
    }

    /** ATLAS 21: uint16 length + atlas name, int32 width, int32 height, uint32 size + png. On the worker thread, with the copy assembleAtlas or picture made (nothing else frees it). */
    private void sendAtlas(String location, NativeImage image) throws Exception {
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] png = EntityCapture.encodePng(image);
        byte[] name = location.getBytes(StandardCharsets.UTF_8);
        ByteBuffer frame = ByteBuffer.allocate(5 + 2 + name.length + 8 + 4 + png.length).order(ByteOrder.LITTLE_ENDIAN);
        frame.putInt(frame.capacity() - 4).put((byte) BridgeProtocol.ATLAS);
        frame.putShort((short) name.length).put(name).putInt(width).putInt(height).putInt(png.length).put(png);
        connection.send(frame.array());
        TmcgiUeBridgeClient.LOGGER.info("The particle atlas {} was sent ({} x {}, {} KB)", location, width, height, png.length / 1024);
    }

    /** Collects the corners that the particles' own code puts out. */
    private static final class QuadRecorder implements VertexConsumer {
        float[] x = new float[4096];
        float[] y = new float[4096];
        float[] z = new float[4096];
        float[] u = new float[4096];
        float[] v = new float[4096];
        int[] color = new int[4096];
        int[] light = new int[4096];
        int vertices;

        void clear() {
            vertices = 0;
        }

        @Override
        public VertexConsumer addVertex(float px, float py, float pz) {
            if (vertices == x.length) {
                int size = vertices * 2;
                x = java.util.Arrays.copyOf(x, size);
                y = java.util.Arrays.copyOf(y, size);
                z = java.util.Arrays.copyOf(z, size);
                u = java.util.Arrays.copyOf(u, size);
                v = java.util.Arrays.copyOf(v, size);
                color = java.util.Arrays.copyOf(color, size);
                light = java.util.Arrays.copyOf(light, size);
            }
            x[vertices] = px;
            y[vertices] = py;
            z[vertices] = pz;
            u[vertices] = 0.0f;
            v[vertices] = 0.0f;
            color[vertices] = -1;
            light[vertices] = LightCoordsUtil.FULL_BRIGHT;
            vertices++;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor((a & 255) << 24 | (r & 255) << 16 | (g & 255) << 8 | (b & 255));
        }

        @Override
        public VertexConsumer setColor(int argb) {
            if (vertices > 0) {
                color[vertices - 1] = argb;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv(float pu, float pv) {
            if (vertices > 0) {
                u[vertices - 1] = pu;
                v[vertices - 1] = pv;
            }
            return this;
        }

        @Override
        public VertexConsumer setLight(int packed) {
            if (vertices > 0) {
                light[vertices - 1] = packed;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv1(int a, int b) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int a, int b) {
            if (vertices > 0) {
                light[vertices - 1] = (b & 0xFFFF) << 16 | (a & 0xFFFF);
            }
            return this;
        }

        @Override
        public VertexConsumer setUv3(float a, float b) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float a, float b, float c) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
