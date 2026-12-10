package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.leon.tmcgiue.EntityCapture;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1 PORT: a model part drawn into EntityCapture's buffers is recorded as its cubes and not drawn (26.3: the SubmitNodeCollector's submitModel gave the model).
 * The outermost part of a call takes its children with it.
 */
@Mixin(ModelPart.class)
public abstract class ModelPartMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$capture(PoseStack stack, VertexConsumer consumer, int light, int overlay, float red, float green, float blue, float alpha, CallbackInfo ci) {
        if (EntityCapture.modelPart((ModelPart) (Object) this, stack, consumer, overlay, red, green, blue, alpha)) {
            ci.cancel();
        }
    }
}
