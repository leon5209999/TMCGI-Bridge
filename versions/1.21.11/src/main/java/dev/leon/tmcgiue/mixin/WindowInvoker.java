package dev.leon.tmcgiue.mixin;

import com.mojang.blaze3d.TracyFrameCapture;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.21.11: Window.updateFullscreen and setMode are private; WindowMixin and the Exclusive Fullscreen setting call them. */
@Mixin(Window.class)
public interface WindowInvoker {
    @Invoker("updateFullscreen")
    void tmcgiue$updateFullscreen(boolean vsync, TracyFrameCapture tracy);

    /** 1.21.11 borderless fullscreen: the mode made again after TMCGI's Exclusive Fullscreen setting changed (BorderlessWindowMixin decides). */
    @Invoker("setMode")
    void tmcgiue$setMode();
}
