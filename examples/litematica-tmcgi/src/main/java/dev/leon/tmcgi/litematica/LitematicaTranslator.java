package dev.leon.tmcgi.litematica;

import dev.leon.tmcgiue.api.Material;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.TmcgiRegistrar;
import dev.leon.tmcgiue.api.TmcgiTranslator;
import dev.leon.tmcgiue.api.Translator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.joml.Vector3fc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The TMCGI translator for Litematica: every schematic section Litematica builds (SchematicSections, fed by mixins on Litematica's builder) becomes TMCGI models,
 * one per section and block tint, in the guide material with Litematica's ghost block alpha.
 *
 * <p>Only TMCGI's api package and Minecraft are used; Litematica's settings are read by reflection, its builder through mixins.
 */
public final class LitematicaTranslator implements TmcgiTranslator {
    static final Logger LOGGER = LoggerFactory.getLogger("Litematica-TMCGI");
    private static final Set<String> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Direction[] FACES = Direction.values();
    /** Time per tick for building section meshes (the rest waits for the next tick). */
    private static final long BUDGET_NANOS = 4_000_000L;

    private Translator translator;
    /** Per section key: the models it has (one per tint colour), by their key. */
    private final Map<Long, Set<String>> sectionModels = new HashMap<>();
    private final Map<String, Integer> textures = new HashMap<>();
    private final Settings settings = new Settings();
    private final SelectionOutlines outlines = new SelectionOutlines();
    private boolean shown = true;
    private int alpha = -1;
    private boolean translucent = true;

    @Override
    public void register(TmcgiRegistrar registrar) {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("litematica")) {
            LOGGER.info("Litematica is not installed: nothing to translate");
            return;
        }
        translator = registrar.translator("litematica_tmcgi:schematic", "v1+").targets("litematica");
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        LOGGER.info("Litematica's schematic projection goes to TMCGI");
    }

    static void warnOnce(String key, String text, Throwable error) {
        if (WARNED.add(key)) {
            LOGGER.warn("[Litematica-TMCGI] {}", text, error);
        }
    }

    private void tick(Minecraft minecraft) {
        try {
            update(minecraft);
        } catch (RuntimeException e) {
            // TMCGI pauses this translator (its models are hidden meanwhile) and logs it.
            translator.reportError(e);
        }
    }

    private void update(Minecraft minecraft) {
        if (SchematicSections.takeReset()) {
            for (Set<String> keys : sectionModels.values()) {
                for (String key : keys) {
                    translator.model(key).remove();
                }
            }
            sectionModels.clear();
        }
        settings.read();
        outlines.update(translator, minecraft.level != null && settings.rendering);
        boolean nowShown = settings.rendering && settings.schematicRendering && settings.schematicBlocks && minecraft.level != null;
        int nowAlpha = (int) Math.round(Math.max(0.0, Math.min(1.0, settings.ghostAlpha)) * 255.0);
        if (nowShown != shown || nowAlpha != alpha || settings.translucent != translucent) {
            shown = nowShown;
            alpha = nowAlpha;
            translucent = settings.translucent;
            for (Set<String> keys : sectionModels.values()) {
                for (String key : keys) {
                    style(translator.model(key), colorOf(key));
                }
            }
        }
        long start = System.nanoTime();
        Long key;
        while (System.nanoTime() - start < BUDGET_NANOS && (key = SchematicSections.nextChanged()) != null) {
            rebuild(minecraft, key);
        }
    }

    /** The section's models again from what Litematica now shows there. */
    private void rebuild(Minecraft minecraft, long key) {
        SchematicSections.Section section = SchematicSections.section(key);
        Set<String> old = sectionModels.remove(key);
        if (section == null || minecraft.level == null) {
            if (old != null) {
                for (String model : old) {
                    translator.model(model).remove();
                }
            }
            return;
        }
        Map<Integer, Mesh> meshes = new HashMap<>();
        RandomSource random = RandomSource.create();
        List<BlockStateModelPart> parts = new ArrayList<>();
        BlockPos origin = section.origin();
        for (SchematicSections.Shown shown : section.blocks().values()) {
            BlockState state = shown.state();
            BlockPos pos = shown.pos();
            float ox = pos.getX() - origin.getX();
            float oy = pos.getY() - origin.getY();
            float oz = pos.getZ() - origin.getZ();
            if (shown.fluid() || !state.getFluidState().isEmpty()) {
                fluid(meshes, state.getFluidState().isEmpty() ? state : state.getFluidState().createLegacyBlock(), pos, ox, oy, oz);
                if (shown.fluid()) {
                    continue;
                }
            }
            if (state.getRenderShape() != RenderShape.MODEL) {
                // Chests, signs, beds...: Litematica draws them with block entity renderers (not translated yet).
                continue;
            }
            BlockStateModel model = minecraft.getModelManager().getBlockStateModelSet().get(state);
            parts.clear();
            random.setSeed(state.getSeed(pos));
            model.collectParts(random, parts);
            for (BlockStateModelPart part : parts) {
                for (Direction face : FACES) {
                    if (!faceShown(state, pos, face)) {
                        continue;
                    }
                    for (BakedQuad quad : part.getQuads(face)) {
                        addQuad(minecraft, meshes, quad, state, pos, ox, oy, oz);
                    }
                }
                for (BakedQuad quad : part.getQuads(null)) {
                    addQuad(minecraft, meshes, quad, state, pos, ox, oy, oz);
                }
            }
        }
        Set<String> made = new HashSet<>();
        for (Map.Entry<Integer, Mesh> entry : meshes.entrySet()) {
            if (entry.getValue().quadCount() == 0) {
                continue;
            }
            String modelKey = key + ":" + Integer.toHexString(entry.getKey());
            Model model = translator.model(modelKey).mesh(entry.getValue()).at(origin.getX(), origin.getY(), origin.getZ());
            style(model, entry.getKey());
            made.add(modelKey);
        }
        if (old != null) {
            for (String model : old) {
                if (!made.contains(model)) {
                    translator.model(model).remove();
                }
            }
        }
        if (!made.isEmpty()) {
            sectionModels.put(key, made);
        }
    }

    /** A face is drawn unless the block Litematica shows next to it hides it (faces between two schematic blocks inside a wall). */
    private static boolean faceShown(BlockState state, BlockPos pos, Direction face) {
        SchematicSections.Shown neighbour = SchematicSections.at(pos.relative(face));
        BlockState other = neighbour == null || neighbour.fluid() ? Blocks.AIR.defaultBlockState() : neighbour.state();
        return Block.shouldRenderFace(state, other, face);
    }

    private void addQuad(Minecraft minecraft, Map<Integer, Mesh> meshes, BakedQuad quad, BlockState state, BlockPos pos, float ox, float oy, float oz) {
        BakedQuad.MaterialInfo info = quad.materialInfo();
        TextureAtlasSprite sprite = info.sprite();
        int texture = texture(sprite.contents().name().toString());
        int tint = 0xFFFFFF;
        if (info.tintIndex() >= 0) {
            BlockTintSource source = minecraft.getBlockColors().getTintSource(state, info.tintIndex());
            if (source != null) {
                // The colour of the real world at that place (its biome), as the block will have there.
                tint = source.colorInWorld(state, minecraft.level, pos) & 0xFFFFFF;
            }
        }
        float u0 = sprite.getU0();
        float v0 = sprite.getV0();
        float du = Math.max(sprite.getU1() - u0, 1.0e-9f);
        float dv = Math.max(sprite.getV1() - v0, 1.0e-9f);
        float[] corners = new float[20];
        for (int vertex = 0; vertex < 4; vertex++) {
            Vector3fc position = quad.position(vertex);
            long packed = quad.packedUV(vertex);
            corners[vertex * 5] = ox + position.x();
            corners[vertex * 5 + 1] = oy + position.y();
            corners[vertex * 5 + 2] = oz + position.z();
            corners[vertex * 5 + 3] = (UVPair.unpackU(packed) - u0) / du;
            corners[vertex * 5 + 4] = (UVPair.unpackV(packed) - v0) / dv;
        }
        meshes.computeIfAbsent(tint, t -> new Mesh()).quad(texture, corners);
    }

    /** A fluid as Litematica shows it: a block of its still texture (the faces next to the same fluid left out), at 14/16 height on top. */
    private void fluid(Map<Integer, Mesh> meshes, BlockState state, BlockPos pos, float ox, float oy, float oz) {
        boolean lava = state.getFluidState().getType().isSame(Fluids.LAVA);
        int texture = texture(lava ? "minecraft:block/lava_still" : "minecraft:block/water_still");
        int tint = lava ? 0xFFFFFF : 0x3F76E4;
        float top = 14.0f / 16.0f;
        Mesh mesh = meshes.computeIfAbsent(tint, t -> new Mesh());
        for (Direction face : FACES) {
            SchematicSections.Shown neighbour = SchematicSections.at(pos.relative(face));
            if (neighbour != null && !neighbour.state().getFluidState().isEmpty()
                && neighbour.state().getFluidState().getType().isSame(state.getFluidState().getType())) {
                continue;
            }
            mesh.quad(texture, box(face, ox, oy, oz, top));
        }
    }

    /** The face of a block from (0,0,0) to (1,top,1), counter-clockwise seen from outside, uv over the whole sprite. */
    private static float[] box(Direction face, float x, float y, float z, float top) {
        float x1 = x + 1, y1 = y + top, z1 = z + 1;
        return switch (face) {
            case UP -> new float[]{x, y1, z, 0, 0, x, y1, z1, 0, 1, x1, y1, z1, 1, 1, x1, y1, z, 1, 0};
            case DOWN -> new float[]{x, y, z1, 0, 1, x, y, z, 0, 0, x1, y, z, 1, 0, x1, y, z1, 1, 1};
            case NORTH -> new float[]{x1, y1, z, 0, 0, x1, y, z, 0, 1, x, y, z, 1, 1, x, y1, z, 1, 0};
            case SOUTH -> new float[]{x, y1, z1, 0, 0, x, y, z1, 0, 1, x1, y, z1, 1, 1, x1, y1, z1, 1, 0};
            case WEST -> new float[]{x, y1, z, 0, 0, x, y, z, 0, 1, x, y, z1, 1, 1, x, y1, z1, 1, 0};
            case EAST -> new float[]{x1, y1, z1, 0, 0, x1, y, z1, 0, 1, x1, y, z, 1, 1, x1, y1, z, 1, 0};
        };
    }

    private int texture(String name) {
        return textures.computeIfAbsent(name, translator::texture);
    }

    private static int colorOf(String modelKey) {
        return Integer.parseUnsignedInt(modelKey.substring(modelKey.lastIndexOf(':') + 1), 16);
    }

    private void style(Model model, int tint) {
        model.visible(shown);
        if (translucent) {
            // Not lit by the scene: Litematica's ghost blocks read the same everywhere (fixed shade per face direction).
            model.material(Material.GUIDE).lighting(0.0f).color((alpha << 24) | tint);
        } else {
            model.material(Material.OPAQUE).color(0xFF000000 | tint);
        }
    }

    /**
     * Litematica's settings, by reflection: fi.dy.masa.litematica.config.Configs.Visuals (malilib config objects: getBooleanValue, getDoubleValue). When they cannot
     * be read the projection shows, at half alpha.
     */
    private static final class Settings {
        boolean rendering = true;
        boolean schematicRendering = true;
        boolean schematicBlocks = true;
        boolean translucent = true;
        double ghostAlpha = 0.5;
        private Field[] fields;
        private boolean broken;

        void read() {
            if (broken) {
                return;
            }
            try {
                if (fields == null) {
                    Class<?> visuals = Class.forName("fi.dy.masa.litematica.config.Configs$Visuals");
                    fields = new Field[]{visuals.getField("ENABLE_RENDERING"), visuals.getField("ENABLE_SCHEMATIC_RENDERING"), visuals.getField("ENABLE_SCHEMATIC_BLOCKS"),
                        visuals.getField("RENDER_BLOCKS_AS_TRANSLUCENT"), visuals.getField("GHOST_BLOCK_ALPHA")};
                }
                rendering = bool(fields[0]);
                schematicRendering = bool(fields[1]);
                schematicBlocks = bool(fields[2]);
                translucent = bool(fields[3]);
                Object alpha = fields[4].get(null);
                ghostAlpha = ((Number) method(alpha, "getDoubleValue").invoke(alpha)).doubleValue();
            } catch (ReflectiveOperationException | RuntimeException e) {
                broken = true;
                warnOnce("settings", "Litematica's settings could not be read (another Litematica version?): the projection always shows, at half alpha", e);
            }
        }

        private static boolean bool(Field field) throws ReflectiveOperationException {
            Object option = field.get(null);
            return (Boolean) method(option, "getBooleanValue").invoke(option);
        }

        private static Method method(Object target, String name) throws NoSuchMethodException {
            return target.getClass().getMethod(name);
        }
    }
}
