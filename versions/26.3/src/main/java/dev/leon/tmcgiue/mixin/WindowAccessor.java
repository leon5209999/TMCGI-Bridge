package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Window.class)
public interface WindowAccessor {
    @Accessor("fullscreen")
    boolean tmcgiue$fullscreen();

    @Accessor("fullscreenRequested")
    boolean tmcgiue$fullscreenRequested();
}
