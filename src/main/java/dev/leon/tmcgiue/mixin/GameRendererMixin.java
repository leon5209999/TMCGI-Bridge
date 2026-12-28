package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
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
    @Shadow @Final private SubmitNodeStorage handAndScreenSubmitNodeStorage;

    /** While the renderer shows the world, the frame holds only the interface: clear it to transparent instead of the usual colour. */
    @Inject(method = "render()V", at = @At("HEAD"))
    private void tmcgiue$beforeRender(CallbackInfo ci) {
        // Never left on from an earlier frame (an error in the drawing of the world would otherwise leave the interface undrawn).
        TmcgiUeBridgeClient.discardDraws = false;
        TmcgiUeBridgeClient.worldDrawsDropped = false;
        dev.leon.tmcgiue.EntityCensus.head(((GameRenderer) (Object) this).gameRenderState().levelRenderState);
        if (TmcgiUeBridgeClient.overlayActive()) {
            ((GameRenderer) (Object) this).gameRenderState().guiRenderState.clearColorOverride = new Vector4f(0.0f, 0.0f, 0.0f, 0.0f);
        }
    }

    /**
     * Minecraft draws its world as usual, so that the code of the other mods that draws with it runs and the camera's bobbing is worked out (tmcgiue$captureBobbing).
     * The draw calls are dropped: the picture is thrown away, so the graphics card is not asked for it (see tmcgiue$replaceWorldPicture).
     */
    @Inject(method = "renderLevel()V", at = @At("HEAD"))
    private void tmcgiue$discardWorld(CallbackInfo ci) {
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
    @ModifyArg(method = "renderLevel()V", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;mul(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;", ordinal = 0), require = 0)
    private Matrix4fc tmcgiue$captureBobbing(Matrix4fc bobbing) {
        TmcgiUeBridgeClient.captureBobbing(bobbing);
        return bobbing;
    }

    /**
     * The world is drawn, and its picture goes. Where the renderer's window shows the world, the frame holds only the interface (and is sent as it is):
     * the target is made transparent again. Where the renderer's frame is shown in this window, the frame is written over the picture, as it is when the drawing is skipped.
     */
    @Inject(method = "renderLevel()V", at = @At("TAIL"))
    private void tmcgiue$replaceWorldPicture(CallbackInfo ci) {
        TmcgiUeBridgeClient.discardDraws = false;
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_WORLD);
        // The camera of this frame is known now: its pose goes before the interface is drawn.
        TmcgiUeBridgeClient.onWorldDrawn((GameRenderer) (Object) this);
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_POSE);
        var target = ((GameRenderer) (Object) this).mainRenderTarget();
        if (TmcgiUeBridgeClient.overlayActive()) {
            var texture = target.getColorTexture();
            if (texture != null && !texture.isClosed()) {
                com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture, new Vector4f(0.0f, 0.0f, 0.0f, 0.0f));
            }
        } else {
            if (!TmcgiUeBridgeClient.drawSharedFrame(target)) {
                // No picture to show (yet). Since 26.4 Minecraft clears the target only in frames without a world, and leaves it to the world's own passes otherwise, which
                // are dropped: the last frame's interface would stay in it.
                var texture = target.getColorTexture();
                if (texture != null && !texture.isClosed()) {
                    com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture, new Vector4f(0.0f, 0.0f, 0.0f, 1.0f));
                }
            }
            dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_PICTURE);
        }
        tmcgiue$drawScreenEffects();
    }

    /**
     * What lies on the screen and not in the world (the player on fire, a block around the head, the totem's item): Minecraft draws it at the end of the world, with its draws dropped.
     * It is submitted and drawn once more here, on the renderer's picture, or in the interface when the picture is in the renderer's window, as GameRenderer.render3dHud does it. The
     * projection is still the one that method set. The water overlay stays out: the renderer has its own look under water.
     * PORTING SHEET: GameRenderer.render3dHud, the part after profiler "screenEffects".
     */
    private void tmcgiue$drawScreenEffects() {
        GameRenderer self = (GameRenderer) (Object) this;
        var state = self.gameRenderState();
        var player = state.levelRenderState.playerRenderState;
        var water = player.waterOverlay;
        player.waterOverlay = null;
        try {
            screenEffectRenderer.submit(state.levelRenderState.worldPartialTicks, handAndScreenSubmitNodeStorage, player, state.levelRenderState.cameraRenderState, state.guiRenderState.isHudHidden);
        } finally {
            player.waterOverlay = water;
        }
        try (FeatureRenderDispatcher.PreparedFrame frame = self.featureRenderDispatcher().prepareFrame(handAndScreenSubmitNodeStorage)) {
            if (frame.isEmpty()) {
                return;
            }
            var target = self.mainRenderTarget();
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.clearDepthTexture(target.getDepthTexture(), 0.0);
            try (RenderPass pass = encoder.createRenderPass(() -> "TMCGI screen effects", net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH, target.getColorTextureView(), java.util.Optional.empty(), target.getDepthTextureView(), java.util.OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                FeatureRenderDispatcher.renderAllFeatures(pass, frame);
            }
        }
    }

    /**
     * The outline of glowing entities is drawn into its own target with the world, and laid over the frame after it. With the world's draws dropped that target is never
     * cleared or drawn: what was in its memory was laid over the renderer's picture (on macOS all of it magenta, wherever a glowing entity was in view; in the renderer's
     * own window it tinted the interface). It is not laid over then.
     * PORTING SHEET: GameRenderer.render() calls LevelRenderer.blitEntityOutline() after renderLevel, before applyPostEffects.
     */
    @Redirect(method = "render()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;blitEntityOutline()V"), require = 0)
    private void tmcgiue$entityOutline(net.minecraft.client.renderer.LevelRenderer levelRenderer) {
        if (!TmcgiUeBridgeClient.worldDrawsDropped) {
            levelRenderer.blitEntityOutline();
        }
    }

    /** After the frame: the interface is drawn, and goes to the renderer with what else this frame changed. */
    @Inject(method = "render()V", at = @At("TAIL"))
    private void tmcgiue$afterRender(CallbackInfo ci) {
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_INTERFACE);
        // Input from the renderer's window goes to Minecraft's handlers here, once per frame, and not in the middle of one: leaving the world (the Save and Quit
        // button) clears the level and the game mode, and the frame that was already extracted would draw the player's hand without a game mode.
        TmcgiUeBridgeClient.drainInput();
        TmcgiUeBridgeClient.onFrameRendered((GameRenderer) (Object) this);
    }
}
