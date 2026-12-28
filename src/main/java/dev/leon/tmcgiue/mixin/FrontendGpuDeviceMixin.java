package dev.leon.tmcgiue.mixin;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Pictures that are only uploaded and drawn with (skins, capes, maps, mods' pictures) may be read back too: since 26.4 Minecraft keeps no pixels of them in memory, and the
 * graphics card has the only copy (RuntimeTextures). Render targets, atlases and cube maps have other usages and stay as they are.
 * PORTING SHEET: the createTexture that all the other overloads call. Not needed where a DynamicTexture keeps its pixels.
 */
@Mixin(FrontendGpuDevice.class)
public abstract class FrontendGpuDeviceMixin {
    private static final int PICTURE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;

    @ModifyVariable(method = "createTexture(Ljava/lang/String;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;",
        at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int tmcgiue$readable(int usage) {
        return usage == PICTURE ? usage | GpuTexture.USAGE_COPY_SRC : usage;
    }
}
