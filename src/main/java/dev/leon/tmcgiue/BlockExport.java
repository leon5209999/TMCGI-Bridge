package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends what the renderer needs to draw a block state, taken from Minecraft itself: the baked quads of the state's model (so mods, resource packs and
 * Fabric API models all work, and nothing is read from files on the renderer's side), the shape's boxes and which sides of the block it covers, and the
 * images of the textures the quads use, as the resource packs have them (with their .mcmeta). Every state and every texture is sent once per connection.
 *
 * None of it runs on the game's thread. A state is asked for with request(); two worker threads do the work: the urgent one (for a section that a block
 * change just made, which the player is waiting for) and the bulk one (for the sections of chunks that are loading). A bulk request that an urgent
 * section turns out to need is taken over by the urgent thread. isReady() says when the frames of a state are queued, and a section is sent only after
 * that, so the renderer always has the model before the section that uses it.
 *
 * Frame order: the textures go through the connection's urgent queue (small frames, which the writer sends ahead of anything queued), a model through the
 * queue of the thread that made it. The writer sends urgent frames before each queued frame, so a texture is always there before a model that uses it.
 */
final class BlockExport {
    /**
     * The glow level of lava (and fluids of the lava tag) that no translator gave one: 8 of 15, the same as the renderer's, which uses 8 for
     * lava without this info and in the far terrain. Change them together.
     */
    private static final int LAVA_GLOW_LEVEL = 8;
    private static final Direction[] CULLS = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final Direction[] FACES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final Field ORIGINAL_IMAGE = originalImage();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    private final BridgeConnection connection;
    private final ExecutorService urgentLane = Executors.newSingleThreadExecutor(runnable -> thread(runnable, "TMCGI-Export-Urgent", Thread.NORM_PRIORITY));
    private final ExecutorService bulkLane = Executors.newSingleThreadExecutor(runnable -> thread(runnable, "TMCGI-Export", Thread.NORM_PRIORITY - 1));
    /** States whose frames are queued (or that have none to send). */
    private final Set<String> ready = ConcurrentHashMap.newKeySet();
    /** Per state, the tint indices of its quads whose colour the world decides (biome): the sections send those colours, block by block. */
    private final Map<String, int[]> worldTints = new ConcurrentHashMap<>();
    private final Map<String, Task> pending = new ConcurrentHashMap<>();
    /** The quads of the variants of position dependent models (see variantAt), by name, from when a section found them until their model is exported. */
    private final Map<String, List<BakedQuad>[]> placedQuads = new ConcurrentHashMap<>();
    /**
     * Per state, the variant name for each geometry key its position dependent model gave (Fabric's createGeometryKey: places with equal keys have equal quads). The
     * quads are taken once per key, not once per block: with Continuity and a pack of connected textures nearly every block depends on its place, and taking the
     * quads of each one held up Minecraft's client thread for tens of milliseconds a section.
     */
    private final Map<BlockState, Map<Object, String>> variantsByKey = new ConcurrentHashMap<>();
    /** Whether the model of a state depends on where it stands (see isPositional). */
    private final Map<BlockState, Boolean> positional = new ConcurrentHashMap<>();
    private static final Class<?>[] EMIT_QUADS = {net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter.class, net.minecraft.client.renderer.block.BlockAndTintGetter.class,
        BlockPos.class, BlockState.class, RandomSource.class, java.util.function.Predicate.class};
    private final Set<String> texturesSent = new HashSet<>();
    private final Object textureLock = new Object();
    /** Makes reset() and the marking of a state as ready one after the other. */
    private final Object readyLock = new Object();
    private final AtomicInteger finished = new AtomicInteger();
    private volatile int generation;
    private int models;
    private int quadsTotal;
    private int textures;

    private static Thread thread(Runnable runnable, String name, int priority) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        thread.setPriority(priority);
        return thread;
    }

    private final class Task {
        final String name;
        final BlockState state;
        final int generation;
        final AtomicBoolean claimed = new AtomicBoolean();
        volatile boolean onUrgentLane;

        Task(String name, BlockState state, int generation) {
            this.name = name;
            this.state = state;
            this.generation = generation;
        }

        void run(boolean urgent) {
            // The same task may be on both lanes (a bulk request that became urgent): whichever gets there first does it.
            if (!claimed.compareAndSet(false, true)) {
                return;
            }
            try {
                if (generation == BlockExport.this.generation) {
                    sendFluidTextures();
                    boolean fluidWorldTint = sendInfo(name, state, urgent);
                    export(name, state, urgent, fluidWorldTint);
                }
            } catch (RuntimeException | ReflectiveOperationException | java.io.IOException e) {
                if (FAILED.add(name)) {
                    TmcgiUeBridgeClient.LOGGER.warn("The model of {} could not be exported", name, e);
                }
            } finally {
                // Under the lock of reset(): a reset between the test and the add would leave the state ready for a connection that never got its frames.
                synchronized (readyLock) {
                    if (generation == BlockExport.this.generation) {
                        ready.add(name);
                    }
                }
                pending.remove(name, this);
                finished.incrementAndGet();
            }
        }
    }

    BlockExport(BridgeConnection connection) {
        this.connection = connection;
    }

    private volatile int fluidGeneration = -1;

    /**
     * Lava has no block model, so no model asks for its texture: the renderer draws it itself and needs it (the frames of the animation come with it). Water is drawn
     * with its own material, not Minecraft's texture. Once for each connection.
     */
    private void sendFluidTextures() throws ReflectiveOperationException, java.io.IOException {
        int current = generation;
        if (fluidGeneration == current) {
            return;
        }
        synchronized (textureLock) {
            if (fluidGeneration == current) {
                return;
            }
            fluidGeneration = current;
        }
        for (String name : new String[] {"block/lava_still"}) {
            sendTexture(name, Identifier.fromNamespaceAndPath("minecraft", name), null);
        }
    }

    /** A new connection knows nothing yet. Work in progress for the old one is dropped when it gets to run. */
    void reset() {
        synchronized (readyLock) {
            generation++;
            ready.clear();
            pending.clear();
            worldTints.clear();
            placedQuads.clear();
            variantsByKey.clear();
        }
        synchronized (textureLock) {
            texturesSent.clear();
        }
    }

    /** True when the state's frames have been queued. */
    boolean isReady(String name) {
        return ready.contains(name);
    }

    /** Per class of tint source, whether its colour depends on the world (see dependsOnWorld). */
    private static final Map<Class<?>, Boolean> TINT_IN_WORLD = new ConcurrentHashMap<>();

    /**
     * Whether a tint source's colour depends on where the block is (the biome): whether it has a colorInWorld of its own. BlockTintSource's default one only returns
     * color(state). relevantProperties() is not asked: it names the properties of the state the colour also depends on, and tall grass and large ferns (their
     * source reads DoublePlantBlock.HALF to take the biome of the lower half) would be taken for state-only and get GrassColor's default green everywhere. When the method
     * cannot be looked up the source counts as one of the world: colorInWorld gives the right colour either way, only block by block.
     */
    static boolean dependsOnWorld(net.minecraft.client.color.block.BlockTintSource source) {
        return TINT_IN_WORLD.computeIfAbsent(source.getClass(), type -> {
            try {
                return type.getMethod("colorInWorld", BlockState.class, net.minecraft.client.renderer.block.BlockAndTintGetter.class, BlockPos.class)
                    .getDeclaringClass() != net.minecraft.client.color.block.BlockTintSource.class;
            } catch (ReflectiveOperationException | RuntimeException e) {
                return true;
            }
        });
    }

    /** The tint indices of the state's quads that take their colour from the world, or null when it has none. Known once the state is ready. */
    int[] worldTints(String name) {
        return worldTints.get(name);
    }

    /** Counts the states that have been dealt with, so that a caller can tell cheaply whether anything new is ready. */
    int finishedCount() {
        return finished.get();
    }

    /** Asks for the state's model and textures to be sent, unless that is done or under way. Returns at once. */
    void request(String name, BlockState state, boolean urgent) {
        if (ready.contains(name)) {
            return;
        }
        Task task = pending.get(name);
        if (task == null) {
            Task created = new Task(name, state, generation);
            Task existing = pending.putIfAbsent(name, created);
            if (existing == null) {
                created.onUrgentLane = urgent;
                (urgent ? urgentLane : bulkLane).execute(() -> created.run(urgent));
                return;
            }
            task = existing;
        }
        if (urgent && !task.onUrgentLane) {
            // The bulk thread has not got to it yet, or is busy with it: the urgent thread takes over if it can.
            task.onUrgentLane = true;
            Task promoted = task;
            urgentLane.execute(() -> promoted.run(true));
        }
    }

    private static Field originalImage() {
        try {
            Field field = SpriteContents.class.getDeclaredField("originalImage");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Makes sure that the renderer has the image of a sprite (once for each connection), and gives the name it keeps it under. */
    String ensureTexture(TextureAtlasSprite sprite) {
        Identifier spriteName = sprite.contents().name();
        String name = key(spriteName);
        try {
            sendTexture(name, spriteName, sprite.contents());
        } catch (ReflectiveOperationException | java.io.IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The texture {} of the far terrain could not be sent", name, e);
        }
        return name;
    }

    /** "block/stone" for minecraft, "mymod:block/thing" for the others: the name the renderer keeps a texture under. */
    private static String key(Identifier name) {
        return name.getNamespace().equals("minecraft") ? name.getPath() : name.getNamespace() + ":" + name.getPath();
    }

    /**
     * True when the state's model gives its quads by where it stands: its emitQuads (Fabric's way to draw a block in the world, which the chunks use) is a mod's own, not
     * Minecraft's or Fabric's, which only hand out the parts that collectParts gives for any place. Such a model (Create's: connected casings, and a cogwheel whose wheel
     * its block entity draws) is not the same everywhere, and collectParts gives what it is in an inventory: drawn in the world too, it lay over the block entity's.
     */
    boolean isPositional(BlockState state) {
        return positional.computeIfAbsent(state, s -> {
            if (s.getRenderShape() != RenderShape.MODEL) {
                return false;
            }
            try {
                BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(s);
                String owner = model.getClass().getMethod("emitQuads", EMIT_QUADS).getDeclaringClass().getName();
                boolean own = !owner.startsWith("net.minecraft.") && !owner.startsWith("net.fabricmc.");
                if (own) {
                    TmcgiUeBridgeClient.LOGGER.info("The model of {} depends on its place ({}): it is exported per place", BlockStateNames.of(s), owner);
                }
                return own;
            } catch (ReflectiveOperationException | RuntimeException e) {
                return false;
            }
        });
    }

    /**
     * As variantAt, by the model's geometry key when it gives one: the quads are only taken for a key not met before (or whose variant has been forgotten since,
     * reset). Any thread, with a level that may be read there (a copy of the sections around, RenderSectionRegion, as Minecraft builds its own meshes from).
     */
    String variantName(BlockState state, String stateName, net.minecraft.client.renderer.block.BlockAndTintGetter level, BlockPos pos) {
        BlockPos place = pos.immutable();
        Object key;
        try {
            key = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).createGeometryKey(level, place, state, RandomSource.create(42L));
        } catch (RuntimeException e) {
            key = null;
        }
        if (key == null) {
            return variantAt(state, stateName, level, place);
        }
        // Which sides variantAt leaves out depends on the neighbours (skipRendering), which the model's key need not tell: it is part of the key here.
        int culled = 0;
        BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
        for (int face = 0; face < FACES.length; face++) {
            if (state.skipRendering(level.getBlockState(neighbour.setWithOffset(place, FACES[face])), FACES[face])) {
                culled |= 1 << face;
            }
        }
        key = java.util.List.of(key, culled);
        Map<Object, String> known = variantsByKey.computeIfAbsent(state, s -> new ConcurrentHashMap<>());
        String name = known.get(key);
        // Still known to the export: queued, being made, done, or with its quads waiting for it.
        if (name != null && (ready.contains(name) || pending.containsKey(name) || placedQuads.containsKey(name))) {
            return name;
        }
        name = variantAt(state, stateName, level, place);
        known.put(key, name);
        return name;
    }

    /**
     * The name of what a position dependent model is at a place: the state's name with a property tmcgi_variant that tells its quads apart (places with the same quads
     * share it). The quads are taken here, and exported under that name when the section asks for it. Any thread, with a level that may be read there.
     */
    @SuppressWarnings("unchecked")
    String variantAt(BlockState state, String stateName, net.minecraft.client.renderer.block.BlockAndTintGetter level, BlockPos pos) {
        net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh mesh = net.fabricmc.fabric.api.client.renderer.v1.Renderer.get().mutableMesh();
        BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
        try {
            // A face against a block Minecraft would not draw it against (skipRendering: glass next to glass) is left out: neighbouring variants have different palette
            // entries, and the renderer only leaves out translucent faces between equal entries, so the faces between two connected glass blocks were drawn. Every
            // other face is kept: the sections decide.
            BlockPos place = pos.immutable();
            BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
            model.emitQuads(mesh.emitter(), level, place, state, RandomSource.create(42L), direction -> direction != null
                && state.skipRendering(level.getBlockState(neighbour.setWithOffset(place, direction)), direction));
        } catch (RuntimeException e) {
            if (FAILED.add("emit:" + stateName)) {
                TmcgiUeBridgeClient.LOGGER.warn("The model of {} could not be taken at its place: the one it has anywhere is used", stateName, e);
            }
            return stateName;
        }
        Object atlas = Minecraft.getInstance().getTextureManager().getTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
        if (!(atlas instanceof net.fabricmc.fabric.api.client.renderer.v1.sprite.FabricTextureAtlas fabric)) {
            return stateName;
        }
        net.fabricmc.fabric.api.client.renderer.v1.sprite.SpriteFinder finder = fabric.spriteFinder();
        List<BakedQuad>[] faces = new List[CULLS.length];
        for (int i = 0; i < faces.length; i++) {
            faces[i] = new ArrayList<>();
        }
        long[] hash = {0xcbf29ce484222325L};
        mesh.forEach(quad -> {
            Direction cull = quad.cullFace();
            int face = cull == null ? 0 : cull.ordinal() + 1;
            BakedQuad baked = quad.toBakedQuad(finder.find(quad));
            faces[face].add(baked);
            long h = hash[0];
            h = (h ^ face) * 0x100000001b3L;
            h = (h ^ baked.materialInfo().tintIndex()) * 0x100000001b3L;
            h = (h ^ baked.materialInfo().sprite().contents().name().hashCode()) * 0x100000001b3L;
            for (int v = 0; v < 4; v++) {
                org.joml.Vector3fc p = baked.position(v);
                h = (h ^ Float.floatToIntBits(p.x())) * 0x100000001b3L;
                h = (h ^ Float.floatToIntBits(p.y())) * 0x100000001b3L;
                h = (h ^ Float.floatToIntBits(p.z())) * 0x100000001b3L;
                h = (h ^ baked.packedUV(v)) * 0x100000001b3L;
            }
            hash[0] = h;
        });
        // A property, so that what reads the name (the renderer: the block's id and properties, water, light) reads it as the state's.
        String variant = "tmcgi_variant=" + Long.toHexString(hash[0]);
        int bracket = stateName.indexOf('[');
        String name = bracket < 0 ? stateName + "[" + variant + "]" : stateName.substring(0, stateName.length() - 1) + "," + variant + "]";
        if (!ready.contains(name) && !pending.containsKey(name)) {
            placedQuads.putIfAbsent(name, faces);
        }
        return name;
    }

    private static final net.minecraft.tags.TagKey<Block> GLASS_BLOCKS = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
        Identifier.fromNamespaceAndPath("c", "glass_blocks"));
    private static final net.minecraft.tags.TagKey<Block> GLASS_PANES = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
        Identifier.fromNamespaceAndPath("c", "glass_panes"));
    private static final Map<String, net.minecraft.tags.TagKey<Block>> blockTags = new ConcurrentHashMap<>();
    private static final Map<String, net.minecraft.tags.TagKey<net.minecraft.world.level.material.Fluid>> fluidTags = new ConcurrentHashMap<>();

    /** The translators' look for a block: by its id, else by the first of its tags that has one (BlockLook.auto() for none). */
    static dev.leon.tmcgiue.api.BlockLook blockLook(BlockState state, dev.leon.tmcgiue.core.TranslatorRegistry.Looks looks) {
        if (looks.blocks().isEmpty()) {
            return dev.leon.tmcgiue.api.BlockLook.auto();
        }
        dev.leon.tmcgiue.api.BlockLook byId = looks.blocks().get(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        if (byId != null) {
            return byId;
        }
        for (Map.Entry<String, dev.leon.tmcgiue.api.BlockLook> entry : looks.blocks().entrySet()) {
            String key = entry.getKey();
            if (key.startsWith("#") && state.is(blockTags.computeIfAbsent(key, k -> net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
                Identifier.parse(k.substring(1)))))) {
                return entry.getValue();
            }
        }
        return dev.leon.tmcgiue.api.BlockLook.auto();
    }

    static dev.leon.tmcgiue.api.FluidLook fluidLook(net.minecraft.world.level.material.FluidState fluid, String id, dev.leon.tmcgiue.core.TranslatorRegistry.Looks looks) {
        if (looks.fluids().isEmpty()) {
            return dev.leon.tmcgiue.api.FluidLook.auto();
        }
        dev.leon.tmcgiue.api.FluidLook byId = looks.fluids().get(id);
        if (byId != null) {
            return byId;
        }
        for (Map.Entry<String, dev.leon.tmcgiue.api.FluidLook> entry : looks.fluids().entrySet()) {
            String key = entry.getKey();
            if (key.startsWith("#") && fluid.is(fluidTags.computeIfAbsent(key, k -> net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID,
                Identifier.parse(k.substring(1)))))) {
                return entry.getValue();
            }
        }
        return dev.leon.tmcgiue.api.FluidLook.auto();
    }

    /** The id of a fluid's still form ("minecraft:water" for flowing water too): what fluid looks are keyed by. */
    static String fluidId(net.minecraft.world.level.material.FluidState fluid) {
        net.minecraft.world.level.material.Fluid type = fluid.getType();
        net.minecraft.world.level.material.Fluid still = type instanceof net.minecraft.world.level.material.FlowingFluid flowing ? flowing.getSource() : type;
        return net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(still).toString();
    }

    /** How TMCGI draws a fluid (BridgeProtocol.FLUID_*): by the translators' look, else water for minecraft:water, lava for minecraft:lava, plain for the rest. */
    static int fluidKind(net.minecraft.world.level.material.FluidState fluid, dev.leon.tmcgiue.core.TranslatorRegistry.Looks looks) {
        if (fluid.isEmpty()) {
            return BridgeProtocol.FLUID_NONE;
        }
        return switch (fluidLook(fluid, fluidId(fluid), looks).kind()) {
            case AUTO -> fluid.is(net.minecraft.tags.FluidTags.WATER) ? BridgeProtocol.FLUID_WATER
                : fluid.is(net.minecraft.tags.FluidTags.LAVA) ? BridgeProtocol.FLUID_LAVA : BridgeProtocol.FLUID_PLAIN;
            case WATER -> BridgeProtocol.FLUID_WATER;
            case LAVA -> BridgeProtocol.FLUID_LAVA;
            case PLAIN -> BridgeProtocol.FLUID_PLAIN;
            case HIDDEN -> BridgeProtocol.FLUID_HIDDEN;
        };
    }

    /**
     * True when the fluid is drawn as TMCGI's water: what the camera's water surface (the underwater effects), the boats' water mask and the far terrain's water
     * go by. Not water a translator made plain or hidden; a mod's fluid it made water, yes.
     */
    static boolean drawnAsWater(net.minecraft.world.level.material.FluidState fluid) {
        return fluidKind(fluid, dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.looks()) == BridgeProtocol.FLUID_WATER;
    }

    /**
     * Sends BLOCK_INFO: what Minecraft says about the state (BridgeProtocol), with the look the translators gave it and its fluid, whose textures go first. Returns
     * true when the fluid's colour depends on the world (the sections then send it, tint index FLUID_TINT_INDEX).
     */
    private boolean sendInfo(String name, BlockState state, boolean urgent) throws ReflectiveOperationException, java.io.IOException {
        dev.leon.tmcgiue.core.TranslatorRegistry.Looks looks = dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.looks();
        int flags = 0;
        if (state.canOcclude()) flags |= BridgeProtocol.INFO_CAN_OCCLUDE;
        if (state.isSolidRender()) flags |= BridgeProtocol.INFO_SOLID_RENDER;
        if (state.propagatesSkylightDown()) flags |= BridgeProtocol.INFO_SKYLIGHT_THROUGH;
        if (state.is(net.minecraft.tags.BlockTags.LEAVES)) flags |= BridgeProtocol.INFO_LEAVES;
        if (state.is(net.minecraft.tags.BlockTags.ICE)) flags |= BridgeProtocol.INFO_ICE;
        // Glass: what stops water from flowing in and is see-through (minecraft:impermeable: glass, stained and tinted glass), and the conventional tags mods use.
        if (state.is(net.minecraft.tags.BlockTags.IMPERMEABLE) || state.is(GLASS_BLOCKS) || state.is(GLASS_PANES)) flags |= BridgeProtocol.INFO_GLASS;
        if (state.is(net.minecraft.tags.BlockTags.CLIMBABLE)) flags |= BridgeProtocol.INFO_CLIMBABLE;
        int light = state.getLightEmission();
        dev.leon.tmcgiue.api.BlockLook look = blockLook(state, looks);
        BridgeProtocol.FluidInfo fluidInfo = null;
        boolean worldTint = false;
        net.minecraft.world.level.material.FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            String id = fluidId(fluid);
            boolean tagWater = fluid.is(net.minecraft.tags.FluidTags.WATER);
            boolean tagLava = fluid.is(net.minecraft.tags.FluidTags.LAVA);
            dev.leon.tmcgiue.api.FluidLook fluidLook = fluidLook(fluid, id, looks);
            int kind = fluidKind(fluid, looks);
            boolean falling = fluid.hasProperty(net.minecraft.world.level.material.FlowingFluid.FALLING) && fluid.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING);
            // As the block's level property (LiquidBlock): a source 0, flowing 8 minus its amount, falling 8.
            int level = falling ? 8 : (fluid.isSource() ? 0 : Math.max(1, Math.min(7, 8 - fluid.getAmount())));
            // A translator's FluidLook.glowLevel wins over LAVA_GLOW_LEVEL.
            int glow = fluidLook.glowLevel() >= 0 ? fluidLook.glowLevel() : kind == BridgeProtocol.FLUID_LAVA ? LAVA_GLOW_LEVEL : kind == BridgeProtocol.FLUID_PLAIN ? light : 0;
            int fluidFlags = (tagWater ? BridgeProtocol.FLUID_TAG_WATER : 0) | (tagLava ? BridgeProtocol.FLUID_TAG_LAVA : 0);
            String stillTexture = "";
            String flowingTexture = "";
            int tint = 0xFFFFFFFF;
            net.minecraft.client.renderer.block.FluidModel model = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluid);
            if (model != null) {
                if (model.layer() == net.minecraft.client.renderer.chunk.ChunkSectionLayer.TRANSLUCENT) {
                    fluidFlags |= BridgeProtocol.FLUID_TRANSLUCENT;
                }
                // TMCGI's water does not use Minecraft's textures and colour; a hidden fluid nothing.
                boolean textured = kind == BridgeProtocol.FLUID_LAVA || kind == BridgeProtocol.FLUID_PLAIN;
                if (textured && model.stillMaterial() != null) {
                    TextureAtlasSprite sprite = model.stillMaterial().sprite();
                    stillTexture = key(sprite.contents().name());
                    sendTexture(stillTexture, sprite.contents().name(), sprite.contents());
                }
                if (textured && model.flowingMaterial() != null) {
                    TextureAtlasSprite sprite = model.flowingMaterial().sprite();
                    flowingTexture = key(sprite.contents().name());
                    sendTexture(flowingTexture, sprite.contents().name(), sprite.contents());
                }
                net.minecraft.client.color.block.BlockTintSource source = model.tintSource();
                if (textured && source != null) {
                    if (dependsOnWorld(source)) {
                        worldTint = true;
                        fluidFlags |= BridgeProtocol.FLUID_WORLD_TINT;
                    } else {
                        tint = 0xFF000000 | (source.color(state) & 0xFFFFFF);
                    }
                }
            }
            fluidInfo = new BridgeProtocol.FluidInfo(kind, id, level, fluidFlags, tint, glow, stillTexture, flowingTexture);
        }
        byte[] frame = BridgeProtocol.blockInfo(name, flags, light, look.kind().ordinal(), look.glowLevel(), fluidInfo);
        if (urgent) {
            connection.sendUrgent(frame);
        } else {
            connection.send(frame);
        }
        return worldTint;
    }

    @SuppressWarnings("unchecked")
    private void export(String name, BlockState state, boolean urgent, boolean fluidWorldTint) throws ReflectiveOperationException, java.io.IOException {
        if (state.getRenderShape() != RenderShape.MODEL) {
            // A fluid block (water, lava, a mod's fluid) has no model: the renderer draws it from its BLOCK_INFO. Its colour may come from the world.
            if (fluidWorldTint) {
                worldTints.put(name, new int[] {BridgeProtocol.FLUID_TINT_INDEX});
            }
            return;
        }
        // A variant of a position dependent model comes with its quads; any other state has those its model gives anywhere.
        List<BakedQuad>[] faces = placedQuads.remove(name);
        boolean placed = faces != null;
        if (faces == null) {
            BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
            List<BlockStateModelPart> parts = new ArrayList<>();
            model.collectParts(RandomSource.create(42L), parts);
            faces = new List[CULLS.length];
            for (int cull = 0; cull < CULLS.length; cull++) {
                faces[cull] = new ArrayList<>();
                for (BlockStateModelPart part : parts) {
                    faces[cull].addAll(part.getQuads(CULLS[cull]));
                }
            }
        }
        List<float[]> quads = new ArrayList<>();
        Map<String, Integer> textureIndex = new LinkedHashMap<>();
        // A tint source that does not look at the world (redstone power, stem age: it only reads the state) gives the colour of exactly this state; the others
        // depend on the world (the biome), and the sections send their colours block by block (dependsOnWorld).
        List<net.minecraft.client.color.block.BlockTintSource> tintSources = Minecraft.getInstance().getBlockColors().getTintSources(state);
        java.util.TreeSet<Integer> inWorld = new java.util.TreeSet<>();
        {
            for (int cull = 0; cull < CULLS.length; cull++) {
                for (BakedQuad quad : faces[cull]) {
                    BakedQuad.MaterialInfo info = quad.materialInfo();
                    TextureAtlasSprite sprite = info.sprite();
                    Identifier spriteName = sprite.contents().name();
                    String texture = key(spriteName);
                    Integer index = textureIndex.get(texture);
                    if (index == null) {
                        index = textureIndex.size();
                        textureIndex.put(texture, index);
                        sendTexture(texture, spriteName, sprite.contents());
                    }
                    float u0 = sprite.getU0();
                    float v0 = sprite.getV0();
                    float du = Math.max(sprite.getU1() - u0, 1.0e-9f);
                    float dv = Math.max(sprite.getV1() - v0, 1.0e-9f);
                    float[] data = new float[4 + 20 + 2];
                    data[0] = cull - 1;
                    data[1] = info.tintIndex();
                    boolean hasTintColor = false;
                    int tintColor = 0;
                    if (info.tintIndex() >= 0 && info.tintIndex() < tintSources.size()) {
                        net.minecraft.client.color.block.BlockTintSource source = tintSources.get(info.tintIndex());
                        if (!dependsOnWorld(source)) {
                            hasTintColor = true;
                            tintColor = source.color(state) & 0xFFFFFF;
                        } else {
                            inWorld.add(info.tintIndex());
                        }
                    } else if (info.tintIndex() >= 0) {
                        // A model with a tint index that its block has no source for: Minecraft leaves it white (cherry and pale oak leaves share the tinted leaves model).
                        hasTintColor = true;
                        tintColor = 0xFFFFFF;
                    }
                    data[24] = hasTintColor ? 1 : 0;
                    data[25] = tintColor;
                    data[2] = info.layer().translucent() ? 1 : 0;
                    data[3] = index;
                    for (int v = 0; v < 4; v++) {
                        org.joml.Vector3fc position = quad.position(v);
                        long packed = quad.packedUV(v);
                        data[4 + v * 5] = position.x();
                        data[5 + v * 5] = position.y();
                        data[6 + v * 5] = position.z();
                        data[7 + v * 5] = (UVPair.unpackU(packed) - u0) / du;
                        data[8 + v * 5] = (UVPair.unpackV(packed) - v0) / dv;
                    }
                    quads.add(data);
                }
            }
        }
        if (fluidWorldTint) {
            // A waterlogged block of a fluid whose colour is the world's.
            inWorld.add(BridgeProtocol.FLUID_TINT_INDEX);
        }
        if (!inWorld.isEmpty()) {
            worldTints.put(name, inWorld.stream().mapToInt(Integer::intValue).toArray());
        }
        // A variant with nothing at its place (a cogwheel whose wheel only its block entity draws) is still sent, empty: without a model the renderer would look for
        // one of the state in the resource pack.
        if (quads.isEmpty() && !placed) {
            return;
        }
        int occlusion = 0;
        if (state.canOcclude()) {
            for (int face = 0; face < 6; face++) {
                if (Block.isFaceFull(state.getOcclusionShape(), FACES[face])) {
                    occlusion |= 1 << face;
                }
            }
        }
        List<float[]> boxes = new ArrayList<>();
        // An empty variant has no boxes either: nothing drawn, nothing that takes the rain or casts a shadow.
        if (!quads.isEmpty()) {
            try {
                for (AABB box : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) {
                    if (boxes.size() < 64) {
                        boxes.add(new float[] {(float) box.minX, (float) box.minY, (float) box.minZ, (float) box.maxX, (float) box.maxY, (float) box.maxZ});
                    }
                }
            } catch (RuntimeException e) {
                // A shape that needs a real level: the renderer takes the bounds of the quads.
                boxes.clear();
            }
        }
        byte[] frame = BridgeProtocol.blockModel(name, occlusion, boxes, new ArrayList<>(textureIndex.keySet()), quads);
        if (urgent) {
            connection.sendUrgent(frame);
        } else {
            connection.send(frame);
        }
        synchronized (textureLock) {
            models++;
            quadsTotal += quads.size();
            if (models <= 3 || models % 200 == 0) {
                TmcgiUeBridgeClient.LOGGER.info("Exported {} block models so far ({} quads, {} textures); last: {}", models, quadsTotal, textures, name);
            }
        }
    }

    /** Sends a texture's image once. Under the lock, so that a task that finds it already sent can rely on its frame being queued. */
    private void sendTexture(String key, Identifier spriteName, SpriteContents contents) throws ReflectiveOperationException, java.io.IOException {
        synchronized (textureLock) {
            if (!texturesSent.add(key)) {
                return;
            }
            Identifier file = Identifier.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + ".png");
            byte[] png = EntityCapture.readResource(file);
            if (png.length == 0 && ORIGINAL_IMAGE != null && contents != null) {
                // A sprite that no file stands behind (made by code): its pixels, written as a png.
                Object image = ORIGINAL_IMAGE.get(contents);
                if (image instanceof com.mojang.blaze3d.platform.NativeImage nativeImage) {
                    png = EntityCapture.encodePng(nativeImage);
                }
            }
            png = TextureScaler.limit(png, TextureScaler.BLOCK_SIZE, key);
            byte[] meta = EntityCapture.readResource(Identifier.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + ".png.mcmeta"));
            if (png.length == 0) {
                TmcgiUeBridgeClient.LOGGER.warn("No image for the texture {}", key);
                return;
            }
            // The labPBR maps, from whichever resource packs have them (the resource manager gives the pack that wins, as for the colour).
            byte[] normal = TextureScaler.limit(EntityCapture.readResource(Identifier.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + "_n.png")),
                TextureScaler.BLOCK_SIZE, key + "_n");
            byte[] specular = TextureScaler.limit(EntityCapture.readResource(Identifier.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + "_s.png")),
                TextureScaler.BLOCK_SIZE, key + "_s");
            connection.sendUrgent(BridgeProtocol.blockTexture(key, png, meta, normal, specular));
            textures++;
        }
    }
}
