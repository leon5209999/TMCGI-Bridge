package dev.leon.tmcgiue.mixin;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.20.1: the keyboard callbacks GLFW calls are private (26.3: public, with event records). */
@Mixin(KeyboardHandler.class)
public interface KeyboardHandlerInvoker {
    @Invoker("charTyped")
    void tmcgiue$charTyped(long window, int codePoint, int modifiers);
}
