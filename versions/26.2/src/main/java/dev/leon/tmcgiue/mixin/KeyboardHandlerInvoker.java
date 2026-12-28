package dev.leon.tmcgiue.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.PreeditEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 26.2: the keyboard callbacks GLFW calls are private (26.3: public). */
@Mixin(KeyboardHandler.class)
public interface KeyboardHandlerInvoker {
    @Invoker("keyPress")
    void tmcgiue$keyPress(long window, int action, KeyEvent event);

    @Invoker("charTyped")
    void tmcgiue$charTyped(long window, CharacterEvent event);

    @Invoker("preeditCallback")
    void tmcgiue$preedit(long window, PreeditEvent event);
}
