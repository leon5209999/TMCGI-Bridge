package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Minecraft's window is never focused while the player uses the renderer's window: its frame rate must not drop as if the player had left. */
@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {
    @Inject(method = "getThrottleReason()Lcom/mojang/blaze3d/platform/FramerateLimitTracker$FramerateThrottleReason;", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$noThrottle(CallbackInfoReturnable<FramerateLimitTracker.FramerateThrottleReason> cir) {
        if (TmcgiUeBridgeClient.rendererWindow()) {
            cir.setReturnValue(FramerateLimitTracker.FramerateThrottleReason.NONE);
        }
    }
}
