package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.ParticleTypes;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Notes the type id of every quad added while the translators hook particles (ParticleTypes), in the order of the layer's storage. */
@Mixin(QuadParticleRenderState.class)
public abstract class QuadParticleRenderStateMixin implements ParticleTypes.Recorded {
    @Unique
    private final Map<SingleQuadParticle.Layer, List<String>> tmcgiue$types = new HashMap<>();

    @Inject(method = "add", at = @At("HEAD"), require = 0)
    private void tmcgiue$add(SingleQuadParticle.Layer layer, float x, float y, float z, float xRot, float yRot, float zRot, float wRot, float scale, float u0, float u1,
                             float v0, float v1, int color, int lightCoords, CallbackInfo ci) {
        if (ParticleTypes.recording) {
            tmcgiue$types.computeIfAbsent(layer, ignored -> new ArrayList<>()).add(ParticleTypes.current);
        }
    }

    @Inject(method = "clear", at = @At("HEAD"), require = 0)
    private void tmcgiue$clear(CallbackInfo ci) {
        tmcgiue$types.values().forEach(List::clear);
    }

    @Override
    public List<String> tmcgiue$types(SingleQuadParticle.Layer layer) {
        return tmcgiue$types.get(layer);
    }
}
