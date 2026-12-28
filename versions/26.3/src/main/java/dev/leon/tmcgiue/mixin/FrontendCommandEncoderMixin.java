package dev.leon.tmcgiue.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Proxy;

/**
 * While the world's draw calls are dropped (TmcgiUeBridgeClient.discardDraws) a render pass that Minecraft asks for is not made either. Every pass
 * costs the graphics card its setup and the loading, clearing and storing of its full size attachments even when nothing is drawn in it, and the renderer's own frames
 * (the same card) took longer for it. The code that asks gets a pass that does nothing, and every call on it is dropped.
 * PORTING SHEET: CommandEncoder.createRenderPass(RenderPassDescriptor), the one that all the other overloads call, and the RenderPass interface (all its methods return nothing).
 */
@Mixin(FrontendCommandEncoder.class)
public abstract class FrontendCommandEncoderMixin {
    private static final RenderPass NOTHING = (RenderPass) Proxy.newProxyInstance(FrontendCommandEncoderMixin.class.getClassLoader(), new Class<?>[]{RenderPass.class},
        (proxy, method, args) -> switch (method.getName()) {
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TMCGI no-op render pass";
            default -> {
                // /tmcgi missed counts the draws that would have been made (DrawWatch).
                dev.leon.tmcgiue.DrawWatch.onPassCall(method.getName(), args);
                yield null;
            }
        });

    @Inject(method = "createRenderPass(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;)Lcom/mojang/renderpearl/api/commands/RenderPass;", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$noPass(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> cir) {
        if (TmcgiUeBridgeClient.discardDraws) {
            cir.setReturnValue(NOTHING);
        }
    }
}
