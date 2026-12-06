package dev.leon.tmcgi.geckolib.mixin;

import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.renderer.base.RenderPassInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.leon.tmcgi.geckolib.GeckoRigs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * One bone of a GeckoLib model being drawn: the pose stack holds the bone's matrix (GeoBone.positionAndRender applied the animation just before), and the method
 * draws the bone's cubes, vertex by vertex. The translator reads the matrix here, and skips the cubes of the objects it shows as rigs while TMCGI's renderer is shown.
 */
@Pseudo
@Mixin(targets = "com.geckolib.cache.model.cuboid.CuboidGeoBone", remap = false)
public abstract class CuboidGeoBoneMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void geckolibTmcgi$bone(RenderPassInfo<?> info, PoseStack poseStack, VertexConsumer consumer, int light, int overlay, int color, CallbackInfo ci) {
        if (GeckoRigs.bone((CuboidGeoBone) (Object) this, info, poseStack)) {
            ci.cancel();
        }
    }
}
