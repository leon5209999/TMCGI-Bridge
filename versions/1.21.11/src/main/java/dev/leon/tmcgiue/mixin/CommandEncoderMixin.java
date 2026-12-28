package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import dev.leon.tmcgiue.platform.NoRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * While the world's draw calls are dropped (TmcgiUeBridgeClient.discardDraws) a render pass that Minecraft asks for is not made either. Every pass
 * costs the graphics card its setup and the loading, clearing and storing of its full size attachments even when nothing is drawn in it, and the renderer's own frames
 * (the same card) took longer for it. The code that asks gets a pass that does nothing (NoRenderPass), and every call on it is dropped.
 * PORTING SHEET: createRenderPass, the one that all the other overloads call. 1.21.11 PORT: CommandEncoder is an interface here, GlCommandEncoder is the only one
 * Minecraft makes; there is no RenderPassDescriptor, and the overload with a depth texture is the one the other calls.
 */
@Mixin(GlCommandEncoder.class)
public abstract class CommandEncoderMixin {
    @Inject(method = "createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalInt;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;",
        at = @At("HEAD"), cancellable = true)
    private void tmcgiue$noPass(Supplier<String> label, GpuTextureView color, OptionalInt clearColor, GpuTextureView depth, OptionalDouble clearDepth,
                                CallbackInfoReturnable<RenderPass> cir) {
        if (TmcgiUeBridgeClient.discardDraws) {
            cir.setReturnValue(NoRenderPass.INSTANCE);
        }
    }
}
