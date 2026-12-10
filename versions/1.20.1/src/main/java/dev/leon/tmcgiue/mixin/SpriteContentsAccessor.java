package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 1.20.1 PORT: the sprite's picture, which 26.3 reads by reflection on "originalImage". On 1.20.1 the game runs with intermediary names (class_7764.field_40538), so
 * reflection by the Mojang name finds nothing at runtime: an accessor is remapped by Loom and works.
 */
@Mixin(SpriteContents.class)
public interface SpriteContentsAccessor {
    @Accessor("originalImage")
    NativeImage tmcgiue$originalImage();
}
