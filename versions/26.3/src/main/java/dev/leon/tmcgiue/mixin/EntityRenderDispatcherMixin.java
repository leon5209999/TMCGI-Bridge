package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.core.VisibilityStore;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An entity a translator hid in Minecraft (Visibility.HIDDEN_IN_MINECRAFT or HIDDEN) is not drawn by Minecraft. TMCGI's capture does not ask shouldRender. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void tmcgiue$hidden(Entity entity, Frustum culler, double camX, double camY, double camZ, float partialTicks, CallbackInfoReturnable<Boolean> cir) {
        if (!VisibilityStore.INSTANCE.isEmpty() && VisibilityStore.INSTANCE.entityHiddenInMinecraft(entity.getId())) {
            cir.setReturnValue(false);
        }
    }
}
