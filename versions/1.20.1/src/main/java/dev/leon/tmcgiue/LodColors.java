package dev.leon.tmcgiue;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * The colour a block state has when it is seen from far away: the average of the picture of the face that looks up (or of the first face there is), with the colour that
 * Minecraft multiplies into it for grass, leaves and water (the same plains colours as the renderer uses for the blocks near the camera). Client thread only.
 */
final class LodColors {
    private static final int WATER = 0x3F76E4;
    private static final int FOLIAGE = 0x77AB2F;
    private static final int GRASS = 0x91BD59;

    private LodColors() {
    }

    /** 1.20.1 PORT: the sprite's picture through SpriteContentsAccessor (26.3: reflection, which does not see the runtime's intermediary names here). */
    static NativeImage originalImage(SpriteContents contents) {
        return ((dev.leon.tmcgiue.mixin.SpriteContentsAccessor) (Object) contents).tmcgiue$originalImage();
    }

    /**
     * 1.20.1 PORT: a block state's model as one part (26.3: BlockStateModel.collectParts gives several, each with getQuads(direction)). The random is the fixed seed the
     * 26.3 code used, so a block with several models always gives the same one.
     */
    private record Part(BlockState state, BakedModel model) {
        List<BakedQuad> getQuads(Direction direction) {
            return model.getQuads(state, direction, RandomSource.create(42L));
        }
    }

    private static List<Part> parts(BlockState state) {
        return List.of(new Part(state, Minecraft.getInstance().getBlockRenderer().getBlockModel(state)));
    }


    /**
     * How a block state looks from far away: its average colour and flags, and for the near terrain the sprites of its top and its sides with the colour that Minecraft
     * multiplies into each (0xFFFFFF for none). The sprites are null for a state that has no model (water).
     */
    record Look(int rgb, int flags, TextureAtlasSprite top, int topTint, TextureAtlasSprite side, int sideTint) {
    }

    /** {0xRRGGBB, flags (LodPalette.FLAG_*)} of a block state. */
    static int[] of(BlockState state) {
        Look look = look(state);
        return new int[] {look.rgb(), look.flags()};
    }

    static Look look(BlockState state) {
        int[] flat = flatOf(state);
        try {
            String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            if (flat[1] != 0) {
                return new Look(flat[0], flat[1], null, 0xFFFFFF, null, 0xFFFFFF);
            }
            List<Part> parts = parts(state);
            BakedQuad up = null;
            BakedQuad side = null;
            for (var part : parts) {
                if (up == null) {
                    List<BakedQuad> quads = part.getQuads(Direction.UP);
                    if (!quads.isEmpty()) {
                        up = quads.get(0);
                    }
                }
                if (side == null) {
                    for (Direction direction : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                        List<BakedQuad> quads = part.getQuads(direction);
                        if (!quads.isEmpty()) {
                            side = quads.get(0);
                            break;
                        }
                    }
                }
            }
            if (up == null && side == null) {
                return new Look(flat[0], flat[1], null, 0xFFFFFF, null, 0xFFFFFF);
            }
            BakedQuad topQuad = up != null ? up : side;
            BakedQuad sideQuad = side != null ? side : up;
            int topTint = topQuad.getTintIndex() >= 0 ? tint(path) : 0xFFFFFF;
            int sideTint = sideQuad.getTintIndex() >= 0 ? tint(path) : 0xFFFFFF;
            return new Look(flat[0], flat[1], topQuad.getSprite(), topTint, sideQuad.getSprite(), sideTint);
        } catch (RuntimeException e) {
            return new Look(flat[0], flat[1], null, 0xFFFFFF, null, 0xFFFFFF);
        }
    }

    /**
     * Which biome colour a block state takes on the far terrain: 0 none (also the leaves with a colour of their own, and water, which the far terrain does not colour by biome),
     * 1 the grass colour, 2 the foliage colour (leaves, vines). The same decision as look() makes for the plains colour it multiplies in: where that is the grass or foliage tint,
     * the renderer takes the colour of the biome the column is in instead (BIOME_COLORS).
     */
    static int tintKind(BlockState state) {
        try {
            String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            if (path.equals("water") || path.equals("bubble_column")) {
                return 0;
            }
            List<Part> parts = parts(state);
            BakedQuad up = null;
            BakedQuad side = null;
            for (var part : parts) {
                if (up == null) {
                    List<BakedQuad> quads = part.getQuads(Direction.UP);
                    if (!quads.isEmpty()) {
                        up = quads.get(0);
                    }
                }
                if (side == null) {
                    for (Direction direction : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                        List<BakedQuad> quads = part.getQuads(direction);
                        if (!quads.isEmpty()) {
                            side = quads.get(0);
                            break;
                        }
                    }
                }
            }
            BakedQuad quad = up != null ? up : side;
            if (quad == null || quad.getTintIndex() < 0) {
                return 0;
            }
            int tint = tint(path);
            return tint == GRASS ? 1 : tint == FOLIAGE ? 2 : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static int[] flatOf(BlockState state) {
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (path.equals("water") || path.equals("bubble_column")) {
            return new int[] {WATER, LodPalette.FLAG_WATER};
        }
        int fallback = state.getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO).col;
        try {
            List<Part> parts = parts(state);
            BakedQuad best = null;
            for (var part : parts) {
                List<BakedQuad> up = part.getQuads(Direction.UP);
                if (!up.isEmpty()) {
                    best = up.get(0);
                    break;
                }
                if (best == null) {
                    for (Direction side : Direction.values()) {
                        List<BakedQuad> quads = part.getQuads(side);
                        if (!quads.isEmpty()) {
                            best = quads.get(0);
                            break;
                        }
                    }
                }
                if (best == null) {
                    List<BakedQuad> loose = part.getQuads(null);
                    if (!loose.isEmpty()) {
                        best = loose.get(0);
                    }
                }
            }
            if (best == null) {
                return new int[] {fallback, 0};
            }
            BakedQuad info = best;
            int average = average(info.getSprite());
            if (average < 0) {
                return new int[] {fallback, 0};
            }
            if (info.getTintIndex() >= 0) {
                average = multiply(average, tint(path));
            }
            return new int[] {average, 0};
        } catch (RuntimeException e) {
            return new int[] {fallback, 0};
        }
    }

    private static int tint(String path) {
        // They share the tinted leaves model, but Minecraft has no tint source for them: white.
        if (path.contains("cherry_leaves") || path.contains("pale_oak_leaves")) {
            return 0xFFFFFF;
        }
        if (path.contains("spruce_leaves")) {
            return 0x619961;
        }
        if (path.contains("birch_leaves")) {
            return 0x80A755;
        }
        if (path.contains("leaves") || path.contains("vine")) {
            return FOLIAGE;
        }
        return GRASS;
    }

    private static int multiply(int color, int tint) {
        int r = (color >> 16 & 255) * (tint >> 16 & 255) / 255;
        int g = (color >> 8 & 255) * (tint >> 8 & 255) / 255;
        int b = (color & 255) * (tint & 255) / 255;
        return r << 16 | g << 8 | b;
    }

    /** The average colour of the pixels of a sprite's first frame that are not see-through, 0xRRGGBB, or -1 when it cannot be read. */
    private static int average(TextureAtlasSprite sprite) {
        try {
            NativeImage image = LodColors.originalImage(sprite.contents());
            if (image == null) {
                return -1;
            }
            int width = image.getWidth();
            int height = Math.min(image.getHeight(), width);
            long red = 0;
            long green = 0;
            long blue = 0;
            long count = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    // 1.20.1: getPixelRGBA gives ABGR (26.3: getPixel gives ARGB).
                    int abgr = image.getPixelRGBA(x, y);
                    int argb = (abgr & 0xFF00FF00) | (abgr & 0xFF) << 16 | (abgr >> 16 & 0xFF);
                    if ((argb >>> 24) > 16) {
                        red += argb >> 16 & 255;
                        green += argb >> 8 & 255;
                        blue += argb & 255;
                        count++;
                    }
                }
            }
            if (count == 0) {
                return -1;
            }
            return (int) (red / count) << 16 | (int) (green / count) << 8 | (int) (blue / count);
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
