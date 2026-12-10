package dev.leon.tmcgiue.mixin;

import java.util.function.Supplier;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1 PORT: a model that wraps another (Continuity's connected textures, Create's casings) hands it the render context. When the wrapped one is a vanilla model,
 * Fabric's renderer (Indigo, and Indium likewise) takes the context for its own class, which BlockExport's PlacedContext is not: the quads of a vanilla model go to
 * the context directly instead, as that renderer would have them, and the wrapper's transforms still apply to them.
 */
@Mixin(value = ForwardingBakedModel.class, remap = false)
public abstract class ForwardingBakedModelMixin {
    @Shadow
    protected BakedModel wrapped;

    @Inject(method = "emitBlockQuads", at = @At("HEAD"), cancellable = true, remap = false)
    private void tmcgiue$vanillaIntoPlacedContext(BlockAndTintGetter level, BlockState state, BlockPos pos, Supplier<RandomSource> random, RenderContext context,
        CallbackInfo ci) {
        if (context instanceof dev.leon.tmcgiue.BlockExport.PlacedContext placed && wrapped.isVanillaAdapter()) {
            placed.acceptVanilla(wrapped, state);
            ci.cancel();
        }
    }
}
