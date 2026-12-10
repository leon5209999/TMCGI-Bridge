package dev.leon.tmcgiue.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.20.1: the field of view the world is drawn with is worked out by a private method (26.3: Camera.getFov()). */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
    @Invoker("getFov")
    double tmcgiue$fov(Camera camera, float partialTick, boolean useFovSetting);
}
