package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDeviceBackend;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import dev.leon.tmcgiue.platform.NoRenderPass;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While the world's draw calls are dropped (TmcgiUeBridgeClient.discardDraws) a render pass that Minecraft asks for is not made either. Every pass
 * costs the graphics card its setup and the loading, clearing and storing of its full size attachments even when nothing is drawn in it, and the renderer's own frames
 * (the same card) took longer for it. The code that asks gets a pass that does nothing (NoRenderPass), and every call on it is dropped.
 * PORTING SHEET: CommandEncoder.createRenderPass(RenderPassDescriptor), the one that all the other overloads call.
 */
@Mixin(CommandEncoder.class)
public abstract class CommandEncoderMixin {
    @Shadow
    @Final
    private GpuDeviceBackend device;

    @Inject(method = "createRenderPass(Lcom/mojang/blaze3d/systems/RenderPassDescriptor;)Lcom/mojang/blaze3d/systems/RenderPass;", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$noPass(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> cir) {
        if (TmcgiUeBridgeClient.discardDraws) {
            cir.setReturnValue(NoRenderPass.of(device));
        }
    }
}
