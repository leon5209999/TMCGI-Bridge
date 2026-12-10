package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.20.1 PORT: the parts of ScreenEffectRenderer.renderScreenEffect other than the water, drawn again by GameRendererMixin (26.3: ScreenEffectRenderer.submit). */
@Mixin(ScreenEffectRenderer.class)
public interface ScreenEffectRendererInvoker {
    @Invoker("getViewBlockingState")
    static BlockState tmcgiue$viewBlockingState(Player player) {
        throw new AssertionError();
    }

    @Invoker("renderTex")
    static void tmcgiue$renderTex(TextureAtlasSprite sprite, PoseStack stack) {
        throw new AssertionError();
    }

    @Invoker("renderFire")
    static void tmcgiue$renderFire(Minecraft minecraft, PoseStack stack) {
        throw new AssertionError();
    }
}
