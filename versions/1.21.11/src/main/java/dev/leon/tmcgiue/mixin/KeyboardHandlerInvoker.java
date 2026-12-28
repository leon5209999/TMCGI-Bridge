package dev.leon.tmcgiue.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.21.11: the keyboard callbacks GLFW calls are private (26.3: public). There is none for text being composed (26.2: preeditCallback). */
@Mixin(KeyboardHandler.class)
public interface KeyboardHandlerInvoker {
    @Invoker("keyPress")
    void tmcgiue$keyPress(long window, int action, KeyEvent event);

    @Invoker("charTyped")
    void tmcgiue$charTyped(long window, CharacterEvent event);
}
