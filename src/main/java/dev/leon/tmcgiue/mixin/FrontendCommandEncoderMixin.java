package dev.leon.tmcgiue.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While the world's draw calls are dropped (TmcgiUeBridgeClient.discardDraws) a render pass that Minecraft asks for is not made either. Every pass
 * costs the graphics card its setup and the loading, clearing and storing of its full size attachments even when nothing is drawn in it, and the renderer's own frames
 * (the same card) took longer for it. The code that asks gets a pass that does nothing, and every call on it is dropped.
 * PORTING SHEET: CommandEncoder.createRenderPass(RenderPassDescriptor), the one that all the other overloads call, and the RenderPass interface (DroppedPass: what its methods return).
 */
@Mixin(FrontendCommandEncoder.class)
public abstract class FrontendCommandEncoderMixin {
    @Inject(method = "createRenderPass(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;)Lcom/mojang/renderpearl/api/commands/RenderPass;", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$noPass(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> cir) {
        if (TmcgiUeBridgeClient.discardDraws) {
            cir.setReturnValue(dev.leon.tmcgiue.DroppedPass.of(descriptor));
        }
    }
}
