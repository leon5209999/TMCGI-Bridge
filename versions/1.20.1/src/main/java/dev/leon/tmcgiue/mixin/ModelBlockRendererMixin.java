package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.leon.tmcgiue.EntityCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1 PORT: a block drawn into EntityCapture's buffers is recorded as cube parts of its model's quads (26.3: submitBlockModel, submitMovingBlock). renderModel is
 * the single block (BlockRenderDispatcher.renderSingleBlock: one colour for the tinted quads); tesselateBlock is a block in the world (a falling block, one a piston
 * moves), tinted by the world at its place and moved by its offset. Faces are not culled against the neighbours.
 */
@Mixin(ModelBlockRenderer.class)
public abstract class ModelBlockRendererMixin {
    @Inject(method = "renderModel", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$single(PoseStack.Pose pose, VertexConsumer consumer, BlockState state, BakedModel model, float red, float green, float blue, int light,
                                int overlay, CallbackInfo ci) {
        int color = 0xFF000000 | Math.round(Mth.clamp(red, 0.0f, 1.0f) * 255.0f) << 16 | Math.round(Mth.clamp(green, 0.0f, 1.0f) * 255.0f) << 8
            | Math.round(Mth.clamp(blue, 0.0f, 1.0f) * 255.0f);
        if (EntityCapture.block(model, state, 42L, pose.pose(), overlay, consumer, tint -> color)) {
            ci.cancel();
        }
    }

    @Inject(method = "tesselateBlock", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$inWorld(BlockAndTintGetter level, BakedModel model, BlockState state, BlockPos pos, PoseStack stack, VertexConsumer consumer, boolean cull,
                                 RandomSource random, long seed, int overlay, CallbackInfo ci) {
        Vec3 offset = state.getOffset(level, pos);
        Matrix4f pose = new Matrix4f(stack.last().pose()).translate((float) offset.x, (float) offset.y, (float) offset.z);
        var colors = Minecraft.getInstance().getBlockColors();
        if (EntityCapture.block(model, state, seed, pose, overlay, consumer, tint -> {
            int rgb = colors.getColor(state, level, pos, tint);
            return rgb == -1 ? -1 : rgb | 0xFF000000;
        })) {
            ci.cancel();
        }
    }
}
