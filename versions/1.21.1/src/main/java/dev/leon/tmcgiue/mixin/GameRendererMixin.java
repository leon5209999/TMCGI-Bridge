package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.21.1 PORT of 26.3's GameRendererMixin. 1.21.1: render(DeltaTracker, boolean) and renderLevel(DeltaTracker); the bobbing is multiplied into the projection
 * matrix that resetProjectionMatrix gets (26.3: Matrix4f.mul in renderLevel); the hand and the screen effects are drawn inside renderLevel (renderItemInHand), so their
 * draws are dropped with the world's and the screen effects are drawn again at its end; the entity outline is LevelRenderer.doEntityOutline.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    @Final
    private Camera mainCamera;

    @Shadow
    protected abstract double getFov(Camera camera, float partialTick, boolean useFovSetting);

    @Shadow
    public abstract Matrix4f getProjectionMatrix(double fov);

    @Unique
    private float tmcgiue$partialTick;

    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void tmcgiue$beforeRender(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.inLevel = false;
        // Never left on from an earlier frame (an error in the drawing of the world would otherwise leave the interface undrawn).
        TmcgiUeBridgeClient.discardDraws = false;
        TmcgiUeBridgeClient.worldDrawsDropped = false;
    }

    /**
     * Minecraft draws its world as usual, so that the code of the other mods that draws with it runs and the camera's bobbing is worked out (tmcgiue$captureBobbing).
     * The draw calls are dropped (VertexBufferMixin): the picture is thrown away, so the graphics card is not asked for it.
     */
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At("HEAD"))
    private void tmcgiue$discardWorld(DeltaTracker deltaTracker, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.inLevel = true;
        // As renderLevel takes it for the field of view.
        tmcgiue$partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        TmcgiUeBridgeClient.discardDraws = true;
        TmcgiUeBridgeClient.worldDrawsDropped = true;
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_BEFORE_WORLD);
        TmcgiUeBridgeClient.onWorldStart();
    }

    /**
     * The bobbing of the camera (bobHurt, bobView, and the nausea's turn): Minecraft multiplies it into its projection matrix on a pose stack. It is the projection's
     * inverse times what resetProjectionMatrix gets, and goes to the renderer with the camera's pose, which turns its camera by it.
     */
    @ModifyArg(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;resetProjectionMatrix(Lorg/joml/Matrix4f;)V", ordinal = 0), require = 0)
    private Matrix4f tmcgiue$captureBobbing(Matrix4f projectionWithBobbing) {
        Matrix4f projection = getProjectionMatrix(getFov(mainCamera, tmcgiue$partialTick, true));
        TmcgiUeBridgeClient.captureBobbing(projection.invert(new Matrix4f()).mul(projectionWithBobbing));
        return projectionWithBobbing;
    }

    /**
     * The world is drawn, and its picture goes. Where the renderer's window shows the world, the frame holds only the interface: the target is made transparent again.
     * Where the renderer's frame is shown in this window, the frame is written over the picture.
     */
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At("TAIL"))
    private void tmcgiue$replaceWorldPicture(DeltaTracker deltaTracker, CallbackInfo ci) {
        dev.leon.tmcgiue.EntityCensus.inLevel = false;
        TmcgiUeBridgeClient.discardDraws = false;
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_WORLD);
        // The camera of this frame is known now: its pose goes before the interface is drawn.
        TmcgiUeBridgeClient.onWorldDrawn((GameRenderer) (Object) this);
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_POSE);
        var target = minecraft.getMainRenderTarget();
        if (TmcgiUeBridgeClient.overlayActive()) {
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(false);
        } else {
            TmcgiUeBridgeClient.drawSharedFrame(target);
            dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_PICTURE);
        }
        tmcgiue$drawScreenEffects();
    }

    /**
     * What lies on the screen and not in the world (the player on fire, a block around the head): Minecraft draws it in renderItemInHand, with the world's draws dropped.
     * It is drawn once more here, as ScreenEffectRenderer.renderScreenEffect does, with the hand's projection that renderItemInHand left. The water overlay stays out:
     * the renderer has its own look under water.
     * PORTING SHEET: GameRenderer.renderItemInHand, the renderScreenEffect call (first person, not sleeping).
     */
    @Unique
    private void tmcgiue$drawScreenEffects() {
        var player = minecraft.player;
        boolean sleeping = minecraft.getCameraEntity() instanceof net.minecraft.world.entity.LivingEntity living && living.isSleeping();
        if (player == null || !minecraft.options.getCameraType().isFirstPerson() || sleeping) {
            return;
        }
        PoseStack stack = new PoseStack();
        if (!player.noPhysics) {
            var state = ScreenEffectRendererInvoker.tmcgiue$viewBlockingState(player);
            if (state != null) {
                ScreenEffectRendererInvoker.tmcgiue$renderTex(minecraft.getBlockRenderer().getBlockModelShaper().getParticleIcon(state), stack);
            }
        }
        if (!player.isSpectator() && player.isOnFire()) {
            ScreenEffectRendererInvoker.tmcgiue$renderFire(minecraft, stack);
        }
    }

    /**
     * The outline of glowing entities is drawn into its own target with the world, and laid over the frame after it. With the world's draws dropped that target is never
     * drawn: what was in it was laid over the renderer's picture. It is not laid over then.
     */
    @Redirect(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V"), require = 0)
    private void tmcgiue$entityOutline(net.minecraft.client.renderer.LevelRenderer levelRenderer) {
        if (!TmcgiUeBridgeClient.worldDrawsDropped) {
            levelRenderer.doEntityOutline();
        }
    }

    /** After the frame: the interface is drawn, and goes to the renderer with what else this frame changed. */
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("TAIL"))
    private void tmcgiue$afterRender(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        dev.leon.tmcgiue.LatencyProbe.mark(dev.leon.tmcgiue.LatencyProbe.PHASE_INTERFACE);
        // Input from the renderer's window goes to Minecraft's handlers here, once per frame, and not in the middle of one.
        TmcgiUeBridgeClient.drainInput();
        TmcgiUeBridgeClient.onFrameRendered((GameRenderer) (Object) this);
    }
}
