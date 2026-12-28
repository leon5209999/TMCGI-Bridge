package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.leon.tmcgiue.EntityCapture;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.21.1 PORT: while EntityCapture draws an entity, the flames on it are recorded as 26.3's submitFlame gave them, and its shadow is not drawn (the renderer
 * casts its own). Into Minecraft's own buffers both are drawn as always. An entity a translator hid in Minecraft is not drawn by Minecraft (TMCGI's capture does not ask
 * shouldRender). The census counts the entities, flames and shadows Minecraft draws (EntityCensus).
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Shadow
    public Camera camera;

    /** The census (EntityCensus): an entity Minecraft draws. */
    @Inject(method = "render", at = @At("HEAD"))
    private void tmcgiue$census(Entity entity, double x, double y, double z, float yaw, float partialTick, PoseStack stack, MultiBufferSource source, int light,
                                CallbackInfo ci) {
        if (dev.leon.tmcgiue.EntityCensus.ENABLED) {
            dev.leon.tmcgiue.EntityCensus.entity(entity, ((net.minecraft.client.renderer.entity.EntityRenderDispatcher) (Object) this).getRenderer(entity), source);
        }
    }

    @Inject(method = "renderFlame", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$flame(PoseStack stack, MultiBufferSource source, Entity entity, org.joml.Quaternionf turn, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.call("flame", source);
        if (EntityCapture.flame(stack, source, entity, camera.getYRot())) {
            ci.cancel();
        }
    }

    @Inject(method = "renderShadow", at = @At("HEAD"), cancellable = true)
    private static void tmcgiue$shadow(PoseStack stack, MultiBufferSource source, Entity entity, float strength, float partialTick, LevelReader level, float radius,
                                       CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.call("shadow", source);
        if (EntityCapture.capturing(source)) {
            ci.cancel();
        }
    }

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void tmcgiue$hidden(Entity entity, Frustum culler, double camX, double camY, double camZ, CallbackInfoReturnable<Boolean> cir) {
        if (!dev.leon.tmcgiue.core.VisibilityStore.INSTANCE.isEmpty() && dev.leon.tmcgiue.core.VisibilityStore.INSTANCE.entityHiddenInMinecraft(entity.getId())) {
            cir.setReturnValue(false);
        }
    }
}
