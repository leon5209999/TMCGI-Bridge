package dev.leon.tmcgi.litematica.mixin;

import dev.leon.tmcgi.litematica.SchematicSections;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Litematica's builder of one schematic section (16 x 16 x 16): the start and the end of a rebuild bracket the blocks it renders (WorldRendererSchematicMixin), and
 * releasing it means the section left Litematica's range. String target and @Pseudo: nothing of Litematica is needed to build this, and without Litematica (or with
 * a version that renamed these) the mixin is skipped instead of failing.
 */
@Pseudo
@Mixin(targets = "fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo", remap = false)
public abstract class ChunkRendererSchematicMixin {
    @Inject(method = "rebuildChunk", at = @At("HEAD"), require = 0)
    private void litematicaTmcgi$beginRebuild(CallbackInfo ci) {
        SchematicSections.beginRebuild();
    }

    /** task is Litematica's ChunkRenderTaskSchematic: rebuildChunk returns at once, having built nothing, when the task is no longer compiling (cancelled). */
    @Inject(method = "rebuildChunk", at = @At("RETURN"), require = 0)
    private void litematicaTmcgi$endRebuild(@Coerce Object task, @Coerce Object buffers, CallbackInfo ci) {
        SchematicSections.endRebuild(this, task);
    }

    @Inject(method = "deleteGlResources", at = @At("HEAD"), require = 0)
    private void litematicaTmcgi$released(CallbackInfo ci) {
        SchematicSections.released(this);
    }
}
