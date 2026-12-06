package dev.leon.tmcgi.geckolib.mixin;

import com.geckolib.renderer.base.RenderPassInfo;
import dev.leon.tmcgi.geckolib.GeckoRigs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GeckoLib's render pass: performRenderPass calls captureModelRenderPose right before it submits the model (submitRenderTasks), after the pose of the object is set
 * and every bone updater (animation, render layers) is added. That is where the translator reads the pose of every bone (GeoRenderer is an interface, which mixins
 * cannot inject into; RenderPassInfo is a class).
 */
@Pseudo
@Mixin(targets = "com.geckolib.renderer.base.RenderPassInfo", remap = false)
public abstract class RenderPassInfoMixin {
    @Inject(method = "captureModelRenderPose", at = @At("RETURN"), require = 0)
    private void geckolibTmcgi$posed(CallbackInfo ci) {
        GeckoRigs.posed((RenderPassInfo<?>) (Object) this);
    }
}
