package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.20.1: the address of an image's pixels is private (26.3: NativeImage.getPointer()). */
@Mixin(NativeImage.class)
public interface NativeImageAccessor {
    @Accessor("pixels")
    long tmcgiue$pixels();
}
