package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow @Final private ScreenEffectRenderer screenEffectRenderer;
    @Shadow @Final private SubmitNodeStorage submitNodeStorage;
    @Shadow @Final private FeatureRenderDispatcher featureRenderDispatcher;
    @Shadow @Final private RenderBuffers renderBuffers;

    /** 1.21.11 PORT: Minecraft clears its frame to transparent itself (Minecraft.runTick); 26.2 has to be told to while the renderer shows the world (clearColorOverride). */
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void tmcgiue$beforeRender(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
        // Never left on from an earlier frame (an error in the drawing of the world would otherwise leave the interface undrawn).
        TmcgiUeBridgeClient.discardDraws = false;
        TmcgiUeBridgeClient.worldDrawsDropped = false;
        dev.leon.tmcgiue.EntityCensus.head(((GameRenderer) (Object) this).getLevelRenderState());
    }

    /**
     * Minecraft draws its world as usual, so that the code of the other mods that draws with it runs and the camera's bobbing is worked out (tmcgiue$captureBobbing).
     * The draw calls are dropped: the picture is thrown away, so the graphics card is not asked for it (see tmcgiue$replaceWorldPicture).
     */
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At("HEAD"))
    private void tmcgiue$discardWorld(DeltaTracker deltaTracker, CallbackInfo ci) {
        TmcgiUeBridgeClient.discardDraws = true;
        TmcgiUeBridgeClient.worldDrawsDropped = true;
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_BEFORE_WORLD);
        TmcgiUeBridgeClient.onWorldStart();
    }

    /**
     * The bobbing of the camera (bobHurt, bobView): Minecraft works it out on an empty pose stack and multiplies it into its projection matrix. It is copied here as it
     * is, before the multiplication, and goes to the renderer with the camera's pose, which turns its camera by it. The projection matrix is not read: it has the
     * bobbing in it.
     */
    @ModifyArg(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;mul(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;", ordinal = 0), require = 0)
    private Matrix4fc tmcgiue$captureBobbing(Matrix4fc bobbing) {
        TmcgiUeBridgeClient.captureBobbing(bobbing);
        return bobbing;
    }

    /**
     * The world is drawn, and its picture goes. Where the renderer's window shows the world, the frame holds only the interface (and is sent as it is):
     * the target is made transparent again. Where the renderer's frame is shown in this window, the frame is written over the picture, as it is when the drawing is skipped.
     */
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At("TAIL"))
    private void tmcgiue$replaceWorldPicture(DeltaTracker deltaTracker, CallbackInfo ci) {
        TmcgiUeBridgeClient.discardDraws = false;
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_WORLD);
        // The camera of this frame is known now: its pose goes before the interface is drawn.
        TmcgiUeBridgeClient.onWorldDrawn((GameRenderer) (Object) this);
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_POSE);
        var target = Minecraft.getInstance().getMainRenderTarget();
        if (TmcgiUeBridgeClient.overlayActive()) {
            var texture = target.getColorTexture();
            if (texture != null && !texture.isClosed()) {
                com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture, 0);
            }
        } else {
            TmcgiUeBridgeClient.drawSharedFrame(target);
            dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_PICTURE);
        }
        tmcgiue$drawScreenEffects(deltaTracker);
    }

    /**
     * What lies on the screen and not in the world (the player on fire, a block around the head, the totem's item): Minecraft draws it at the end of the world, with its draws dropped.
     * It is submitted and drawn once more here, on the renderer's picture, or in the interface when the picture is in the renderer's window, as GameRenderer.renderLevel does it. The
     * projection is still the one that method set. The water overlay stays out (ScreenEffectRendererMixin): the renderer has its own look under water.
     * PORTING SHEET: GameRenderer.renderLevel, the part after profiler "screenEffects" (26.3: render3dHud).
     */
    private void tmcgiue$drawScreenEffects(DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        // 1.21.11 PORT: 1.0 is the far end of the depth (26.2 turned it over: 0.0).
        RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(minecraft.getMainRenderTarget().getDepthTexture(), 1.0);
        boolean sleeping = minecraft.getCameraEntity() instanceof LivingEntity living && living.isSleeping();
        TmcgiUeBridgeClient.skipWaterOverlay = true;
        try {
            // It asks the options itself for the first person camera and a hidden HUD.
            screenEffectRenderer.renderScreenEffect(sleeping, deltaTracker.getGameTimeDeltaPartialTick(true), submitNodeStorage);
        } finally {
            TmcgiUeBridgeClient.skipWaterOverlay = false;
        }
        // The block and the fire go through the buffer source, the totem's item is submitted.
        featureRenderDispatcher.renderAllFeatures();
        renderBuffers.bufferSource().endBatch();
    }

    /**
     * The outline of glowing entities is drawn into its own target with the world, and laid over the frame after it. With the world's draws dropped that target is never
     * cleared or drawn: what was in its memory was laid over the renderer's picture (on macOS all of it magenta, wherever a glowing entity was in view; in the renderer's
     * own window it tinted the interface). It is not laid over then.
     * PORTING SHEET: GameRenderer.render calls LevelRenderer.doEntityOutline() after renderLevel, before the post effect (26.3: blitEntityOutline).
     */
    @Redirect(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V"), require = 0)
    private void tmcgiue$entityOutline(net.minecraft.client.renderer.LevelRenderer levelRenderer) {
        if (!TmcgiUeBridgeClient.worldDrawsDropped) {
            levelRenderer.doEntityOutline();
        }
    }

    /** After the frame: the interface is drawn, and goes to the renderer with what else this frame changed. */
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("TAIL"))
    private void tmcgiue$afterRender(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_INTERFACE);
        // Input from the renderer's window goes to Minecraft's handlers here, once per frame, and not in the middle of one: leaving the world (the Save and Quit
        // button) clears the level and the game mode, and the frame that was already extracted would draw the player's hand without a game mode.
        TmcgiUeBridgeClient.drainInput();
        TmcgiUeBridgeClient.onFrameRendered((GameRenderer) (Object) this);
    }
}
