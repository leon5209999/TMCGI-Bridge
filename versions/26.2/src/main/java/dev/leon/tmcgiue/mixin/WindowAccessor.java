package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 26.2: "fullscreen" is what was asked for, "actuallyFullscreen" what the window is (26.3: fullscreenRequested and fullscreen); "exclusiveFullscreen" is the setting the game started with. */
@Mixin(Window.class)
public interface WindowAccessor {
    @Accessor("actuallyFullscreen")
    boolean tmcgiue$fullscreen();

    @Accessor("fullscreen")
    boolean tmcgiue$fullscreenRequested();

    @Accessor("exclusiveFullscreen")
    boolean tmcgiue$exclusiveFullscreen();
}
