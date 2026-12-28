package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.TmcgiUeBridgeClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.21.1 PORT, Sodium 0.6 and later (net.caffeinemc; 0.5 for 1.20.1 is me.jellysquid): Sodium draws the terrain with its own OpenGL call (DefaultChunkRenderer.executeDrawBatch -> glMultiDrawElementsBaseVertex), not through
 * VertexBuffer, so VertexBufferMixin does not drop it and the graphics card would draw the whole terrain for a picture that is thrown away. The batch is dropped here
 * while TmcgiUeBridgeClient.discardDraws is set; Sodium still builds its meshes and lists as usual. Its clouds, sky, entities and particles go through VertexBuffer.
 * Without Sodium this mixin is skipped (@Pseudo); a Sodium without this method is left alone (require = 0).
 * NOT CHECKED against a Sodium jar for 1.21.1 yet: that the method has this name and is static.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer", remap = false)
public abstract class SodiumChunkRendererMixin {
    @Inject(method = "executeDrawBatch", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void tmcgiue$dropTerrainDraw(CallbackInfo ci) {
        if (TmcgiUeBridgeClient.discardDraws) {
            dev.leon.tmcgiue.DrawWatch.onPassCall("sodiumTerrain", null);
            ci.cancel();
        }
    }
}
