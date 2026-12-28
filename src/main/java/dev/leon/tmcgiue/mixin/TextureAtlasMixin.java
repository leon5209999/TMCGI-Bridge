package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.RuntimeTextures;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Which atlas is behind a texture name: the texture manager holds only the atlas's texture since 26.4, not the atlas (RuntimeTextures). Mods' own atlases too.
 * PORTING SHEET: TextureAtlas.upload and clearTextureData (upload calls it first). Not needed where TextureManager returns the TextureAtlas itself.
 */
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasMixin {
    @Inject(method = "upload", at = @At("TAIL"))
    private void tmcgiue$uploaded(SpriteLoader.Preparations preparations, CallbackInfo ci) {
        RuntimeTextures.atlasUploaded((TextureAtlas) (Object) this);
    }

    @Inject(method = "clearTextureData", at = @At("HEAD"))
    private void tmcgiue$cleared(CallbackInfo ci) {
        RuntimeTextures.atlasCleared((TextureAtlas) (Object) this);
    }
}
