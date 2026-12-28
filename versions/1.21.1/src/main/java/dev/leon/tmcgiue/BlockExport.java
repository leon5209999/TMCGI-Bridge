package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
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
public final class BlockExport {
    /**
     * The glow level of lava (and fluids of the lava tag) that no translator gave one: 8 of 15, the same as the renderer's, which uses 8 for
     * lava without this info and in the far terrain. Change them together.
     */
    private static final int LAVA_GLOW_LEVEL = 8;
    private static final Direction[] CULLS = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final Direction[] FACES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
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
            sendTexture(name, ResourceLocation.fromNamespaceAndPath("minecraft", name), null);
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

    /**
     * 1.21.1: a block's colours come from one BlockColor provider (BlockColors), asked with the level and the place. Whether a colour depends on the world cannot be
     * told from the provider (26.3: a BlockTintSource with its own colorInWorld), so every tint index of a block that has a provider counts as one of the world, and
     * the sections send its colours block by block (SectionTracker): right for every block, only more data. A block without a provider is white, as Minecraft draws it.
     * Whether there is a provider is looked up, not asked with no level: Minecraft's own for sugar cane and for water (the water cauldron, the bubble column) give -1
     * without a level and the biome's colour with one, and so do many mods'; asking them with null took those blocks for untinted (grey).
     */
    static boolean hasTint(BlockState state, int tintIndex) {
        return Minecraft.getInstance().getBlockColors().blockColors.byId(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getId(state.getBlock())) != null;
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


    /** Makes sure that the renderer has the image of a sprite (once for each connection), and gives the name it keeps it under. */
    String ensureTexture(TextureAtlasSprite sprite) {
        ResourceLocation spriteName = sprite.contents().name();
        String name = key(spriteName);
        try {
            sendTexture(name, spriteName, sprite.contents());
        } catch (ReflectiveOperationException | java.io.IOException e) {
            TmcgiUeBridgeClient.LOGGER.warn("The texture {} of the far terrain could not be sent", name, e);
        }
        return name;
    }

    /** "block/stone" for minecraft, "mymod:block/thing" for the others: the name the renderer keeps a texture under. */
    private static String key(ResourceLocation name) {
        return name.getNamespace().equals("minecraft") ? name.getPath() : name.getNamespace() + ":" + name.getPath();
    }

    /**
     * True when the state's model gives its quads by where it stands: its emitQuads (Fabric's way to draw a block in the world, which the chunks use) is a mod's own, not
     * Minecraft's or Fabric's, which only hand out the parts that collectParts gives for any place. Such a model (Create's: connected casings, and a cogwheel whose wheel
     * its block entity draws) is not the same everywhere, and collectParts gives what it is in an inventory: drawn in the world too, it lay over the block entity's.
     */
    boolean isPositional(BlockState state) {
        return positional.computeIfAbsent(state, s -> {
            if (s.getRenderShape() != RenderShape.MODEL || !net.fabricmc.fabric.api.renderer.v1.RendererAccess.INSTANCE.hasRenderer()) {
                return false;
            }
            try {
                // 1.21.1 PORT: Fabric makes every BakedModel a FabricBakedModel; one that is not a "vanilla adapter" draws itself with emitBlockQuads (26.3: whose
                // emitQuads is a mod's own). Weighted and multipart models are not adapters when one of their models is not.
                BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(s);
                boolean own = !((net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel) model).isVanillaAdapter();
                if (own) {
                    TmcgiUeBridgeClient.LOGGER.info("The model of {} depends on its place ({}): it is exported per place", BlockStateNames.of(s), model.getClass().getName());
                }
                return own;
            } catch (RuntimeException e) {
                return false;
            }
        });
    }

    /**
     * As variantAt. 1.21.1 PORT: Fabric's renderer API of 1.21.1 has no geometry key (26.3: createGeometryKey), so the quads are taken for every block that asks. That
     * is on the section builders' threads (SectionTracker.build), not Minecraft's client thread.
     */
    String variantName(BlockState state, String stateName, BlockAndTintGetter level, BlockPos pos) {
        return variantAt(state, stateName, level, pos);
    }

    /**
     * The name of what a position dependent model is at a place: the state's name with a property tmcgi_variant that tells its quads apart (places with the same quads
     * share it). The quads are taken here, and exported under that name when the section asks for it. Any thread, with a level that may be read there.
     */
    @SuppressWarnings("unchecked")
    String variantAt(BlockState state, String stateName, BlockAndTintGetter level, BlockPos pos) {
        net.fabricmc.fabric.api.renderer.v1.Renderer renderer = net.fabricmc.fabric.api.renderer.v1.RendererAccess.INSTANCE.getRenderer();
        if (renderer == null) {
            return stateName;
        }
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        net.fabricmc.fabric.api.renderer.v1.mesh.MeshBuilder out = renderer.meshBuilder();
        PlacedContext context = new PlacedContext(renderer, out.getEmitter(), level, pos.immutable(), state);
        try {
            ((net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel) model).emitBlockQuads(level, state, pos.immutable(), () -> RandomSource.create(42L), context);
        } catch (RuntimeException e) {
            if (FAILED.add("emit:" + stateName)) {
                TmcgiUeBridgeClient.LOGGER.warn("The model of {} could not be taken at its place: the one it has anywhere is used", stateName, e);
            }
            return stateName;
        }
        net.fabricmc.fabric.api.renderer.v1.model.SpriteFinder finder = net.fabricmc.fabric.api.renderer.v1.model.SpriteFinder.get(
            Minecraft.getInstance().getModelManager().getAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
        List<BakedQuad>[] faces = new List[CULLS.length];
        for (int i = 0; i < faces.length; i++) {
            faces[i] = new ArrayList<>();
        }
        long[] hash = {0xcbf29ce484222325L};
        out.build().forEach(quad -> {
            Direction cull = quad.cullFace();
            int face = cull == null ? 0 : cull.ordinal() + 1;
            BakedQuad baked = quad.toBakedQuad(finder.find(quad));
            faces[face].add(baked);
            long h = hash[0];
            h = (h ^ face) * 0x100000001b3L;
            h = (h ^ baked.getTintIndex()) * 0x100000001b3L;
            h = (h ^ baked.getSprite().contents().name().hashCode()) * 0x100000001b3L;
            // The vertices as Minecraft packs them: position, colour, uv, light, normal (8 ints each).
            for (int v : baked.getVertices()) {
                h = (h ^ v) * 0x100000001b3L;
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

    /**
     * 1.21.1 PORT: the render context a FabricBakedModel draws into (26.3 hands emitQuads a QuadEmitter and needs none). A face against a block that Minecraft would
     * not draw it against (skipRendering: glass next to glass) is left out here: neighbouring variants have different palette entries, and the renderer only leaves
     * out translucent faces between equal entries, so the faces between two connected glass blocks were drawn. Every other face is kept: the sections decide. Its transforms (Continuity's connected textures are made by them) apply to the quads
     * the model emits and to those of the vanilla models it hands back (bakedModelConsumer), as in Fabric's own renderer. A quad is made in a scratch emitter, goes
     * through the transforms there, and is copied to the output if none of them drops it.
     */
    @SuppressWarnings("removal") // bakedModelConsumer: abstract in this Fabric API, so it must be there.
    public static final class PlacedContext implements net.fabricmc.fabric.api.renderer.v1.render.RenderContext {
        private final net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter output;
        private final net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter scratch;
        private final net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter emitter;
        private final net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial standard;
        private final java.util.ArrayList<QuadTransform> transforms = new java.util.ArrayList<>();
        private final BlockAndTintGetter level;
        private final BlockPos pos;
        private final BlockState state;
        private final BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();

        PlacedContext(net.fabricmc.fabric.api.renderer.v1.Renderer renderer, net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter output, BlockAndTintGetter level,
            BlockPos pos, BlockState state) {
            this.output = output;
            this.level = level;
            this.pos = pos;
            this.state = state;
            this.scratch = renderer.meshBuilder().getEmitter();
            this.standard = renderer.materialFinder().find();
            // The emitter the model is given: the scratch one, but its emit() runs the transforms and copies the quad to the output.
            this.emitter = (net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter) java.lang.reflect.Proxy.newProxyInstance(
                net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter.class.getClassLoader(), new Class<?>[] {net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("emit") && method.getParameterCount() == 0) {
                        emitScratch();
                        return proxy;
                    }
                    Object result;
                    try {
                        result = method.invoke(scratch, args);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                    return result == scratch ? proxy : result;
                });
        }

        private void emitScratch() {
            boolean keep = true;
            for (int i = transforms.size() - 1; i >= 0 && keep; i--) {
                keep = transforms.get(i).transform(scratch);
            }
            if (keep && isFaceCulled(scratch.cullFace())) {
                keep = false;
            }
            if (keep) {
                scratch.copyTo(output);
                output.emit();
            }
            // Clears the scratch quad for the next one (the scratch mesh itself is thrown away with the context).
            scratch.emit();
        }

        @Override
        public net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter getEmitter() {
            return emitter;
        }

        @Override
        public boolean hasTransform() {
            return !transforms.isEmpty();
        }

        @Override
        public void pushTransform(QuadTransform transform) {
            transforms.add(transform);
        }

        @Override
        public void popTransform() {
            transforms.remove(transforms.size() - 1);
        }

        @Override
        public boolean isFaceCulled(Direction face) {
            if (face == null) {
                return false;
            }
            try {
                return state.skipRendering(level.getBlockState(neighbour.setWithOffset(pos, face)), face);
            } catch (RuntimeException e) {
                return false;
            }
        }

        /** The quads of a vanilla model, through the transforms (see ForwardingBakedModelMixin). */
        public void acceptVanilla(BakedModel model, BlockState state) {
            for (Direction cull : CULLS) {
                for (BakedQuad quad : model.getQuads(state, cull, RandomSource.create(42L))) {
                    scratch.fromVanilla(quad, standard, cull);
                    emitScratch();
                }
            }
        }

        @Override
        public BakedModelConsumer bakedModelConsumer() {
            return new BakedModelConsumer() {
                @Override
                public void accept(BakedModel model) {
                    acceptVanilla(model, null);
                }

                @Override
                public void accept(BakedModel model, BlockState state) {
                    acceptVanilla(model, state);
                }
            };
        }
    }

    private static final net.minecraft.tags.TagKey<Block> GLASS_BLOCKS = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath("c", "glass_blocks"));
    private static final net.minecraft.tags.TagKey<Block> GLASS_PANES = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath("c", "glass_panes"));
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
                ResourceLocation.parse(k.substring(1)))))) {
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
                ResourceLocation.parse(k.substring(1)))))) {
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
        if (state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) flags |= BridgeProtocol.INFO_SOLID_RENDER;
        if (state.propagatesSkylightDown(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) flags |= BridgeProtocol.INFO_SKYLIGHT_THROUGH;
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
            // 1.21.1: a fluid's sprites and colour come from Fabric's FluidRenderHandler (26.3: Minecraft's FluidModel).
            FluidRenderHandler handler = FluidRenderHandlerRegistry.INSTANCE.get(fluid.getType());
            if (handler != null) {
                if (ItemBlockRenderTypes.getRenderLayer(fluid) == RenderType.translucent()) {
                    fluidFlags |= BridgeProtocol.FLUID_TRANSLUCENT;
                }
                // TMCGI's water does not use Minecraft's textures and colour; a hidden fluid nothing.
                boolean textured = kind == BridgeProtocol.FLUID_LAVA || kind == BridgeProtocol.FLUID_PLAIN;
                TextureAtlasSprite[] sprites = textured ? handler.getFluidSprites(null, null, fluid) : null;
                if (sprites != null && sprites.length > 0 && sprites[0] != null) {
                    stillTexture = key(sprites[0].contents().name());
                    sendTexture(stillTexture, sprites[0].contents().name(), sprites[0].contents());
                }
                if (sprites != null && sprites.length > 1 && sprites[1] != null) {
                    flowingTexture = key(sprites[1].contents().name());
                    sendTexture(flowingTexture, sprites[1].contents().name(), sprites[1].contents());
                }
                if (textured) {
                    int color;
                    try {
                        color = handler.getFluidColor(null, null, fluid);
                    } catch (RuntimeException e) {
                        color = Integer.MIN_VALUE;
                    }
                    // Water's colour is the biome's; a colour that needs the place: the sections send it.
                    if (color == Integer.MIN_VALUE || fluid.is(net.minecraft.tags.FluidTags.WATER)) {
                        worldTint = true;
                        fluidFlags |= BridgeProtocol.FLUID_WORLD_TINT;
                    } else if (color != -1) {
                        tint = 0xFF000000 | (color & 0xFFFFFF);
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
            BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            faces = new List[CULLS.length];
            for (int cull = 0; cull < CULLS.length; cull++) {
                // The same seed for every side, as Minecraft's own block renderer uses one random per model.
                faces[cull] = new ArrayList<>(model.getQuads(state, CULLS[cull], RandomSource.create(42L)));
            }
        }
        List<float[]> quads = new ArrayList<>();
        Map<String, Integer> textureIndex = new LinkedHashMap<>();
        // A tint source that does not look at the world (redstone power, stem age: it only reads the state) gives the colour of exactly this state; the others
        // depend on the world (the biome), and the sections send their colours block by block (dependsOnWorld).
        // 1.21.1: the whole block is in one chunk layer (26.3: each quad has its own).
        boolean translucent = ItemBlockRenderTypes.getChunkRenderType(state) == RenderType.translucent();
        java.util.TreeSet<Integer> inWorld = new java.util.TreeSet<>();
        {
            for (int cull = 0; cull < CULLS.length; cull++) {
                for (BakedQuad quad : faces[cull]) {
                    int tintIndex = quad.getTintIndex();
                    TextureAtlasSprite sprite = quad.getSprite();
                    ResourceLocation spriteName = sprite.contents().name();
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
                    data[1] = tintIndex;
                    boolean hasTintColor = false;
                    int tintColor = 0;
                    if (tintIndex >= 0 && hasTint(state, tintIndex)) {
                        inWorld.add(tintIndex);
                    } else if (tintIndex >= 0) {
                        // A model with a tint index that its block has no source for: Minecraft leaves it white (cherry and pale oak leaves share the tinted leaves model).
                        hasTintColor = true;
                        tintColor = 0xFFFFFF;
                    }
                    data[24] = hasTintColor ? 1 : 0;
                    data[25] = tintColor;
                    data[2] = translucent ? 1 : 0;
                    data[3] = index;
                    // 1.21.1: eight ints a vertex (x, y, z as float bits, colour, u, v as float bits, light, normal).
                    int[] vertices = quad.getVertices();
                    int stride = vertices.length / 4;
                    for (int v = 0; v < 4; v++) {
                        data[4 + v * 5] = Float.intBitsToFloat(vertices[v * stride]);
                        data[5 + v * 5] = Float.intBitsToFloat(vertices[v * stride + 1]);
                        data[6 + v * 5] = Float.intBitsToFloat(vertices[v * stride + 2]);
                        data[7 + v * 5] = (Float.intBitsToFloat(vertices[v * stride + 4]) - u0) / du;
                        data[8 + v * 5] = (Float.intBitsToFloat(vertices[v * stride + 5]) - v0) / dv;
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
                if (Block.isFaceFull(state.getOcclusionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO), FACES[face])) {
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
    private void sendTexture(String key, ResourceLocation spriteName, SpriteContents contents) throws ReflectiveOperationException, java.io.IOException {
        synchronized (textureLock) {
            if (!texturesSent.add(key)) {
                return;
            }
            ResourceLocation file = ResourceLocation.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + ".png");
            byte[] png = EntityCapture.readResource(file);
            if (png.length == 0 && contents != null) {
                // A sprite that no file stands behind (made by code): its pixels, written as a png.
                Object image = LodColors.originalImage(contents);
                if (image instanceof com.mojang.blaze3d.platform.NativeImage nativeImage) {
                    png = EntityCapture.encodePng(nativeImage);
                }
            }
            png = TextureScaler.limit(png, TextureScaler.BLOCK_SIZE, key);
            byte[] meta = EntityCapture.readResource(ResourceLocation.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + ".png.mcmeta"));
            if (png.length == 0) {
                TmcgiUeBridgeClient.LOGGER.warn("No image for the texture {}", key);
                return;
            }
            // The labPBR maps, from whichever resource packs have them (the resource manager gives the pack that wins, as for the colour).
            byte[] normal = TextureScaler.limit(EntityCapture.readResource(ResourceLocation.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + "_n.png")),
                TextureScaler.BLOCK_SIZE, key + "_n");
            byte[] specular = TextureScaler.limit(EntityCapture.readResource(ResourceLocation.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + "_s.png")),
                TextureScaler.BLOCK_SIZE, key + "_s");
            connection.sendUrgent(BridgeProtocol.blockTexture(key, png, meta, normal, specular));
            textures++;
        }
    }
}
