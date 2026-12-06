package dev.leon.tmcgi.litematica.mixin;

import dev.leon.tmcgi.litematica.SchematicSections;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Litematica's schematic renderer: renderBlock and renderFluid are called for exactly the blocks Litematica decided to show (its render mode: missing blocks only,
 * wrong state, the layer range...), so reading their arguments gives the projection as the player sees it, without copying Litematica's rules. Its own types
 * (the block model renderer, the output) are taken as Object (@Coerce): this mod is not compiled against Litematica.
 */
@Pseudo
@Mixin(targets = "fi.dy.masa.litematica.render.schematic.WorldRendererSchematic", remap = false)
public abstract class WorldRendererSchematicMixin {
    @Inject(method = "renderBlock", at = @At("HEAD"), require = 0)
    private void litematicaTmcgi$block(@Coerce Object renderer, BlockAndTintGetter view, BlockState state, BlockPos pos, Vec3 offset, @Coerce Object output,
                                       CallbackInfoReturnable<Boolean> cir) {
        SchematicSections.shown(state, pos, false);
    }

    @Inject(method = "renderFluid", at = @At("HEAD"), require = 0)
    private void litematicaTmcgi$fluid(@Coerce Object renderer, BlockAndTintGetter view, BlockState state, FluidState fluid, BlockPos pos, @Coerce Object output,
                                       float offset, CallbackInfoReturnable<Boolean> cir) {
        SchematicSections.shown(fluid.createLegacyBlock(), pos, true);
    }

    @Inject(method = "setWorldAndLoadRenderers", at = @At("HEAD"), require = 0)
    private void litematicaTmcgi$newWorld(CallbackInfo ci) {
        SchematicSections.resetAll();
    }
}
