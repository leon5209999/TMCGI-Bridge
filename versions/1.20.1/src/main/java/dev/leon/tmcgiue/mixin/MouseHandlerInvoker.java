package dev.leon.tmcgiue.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.20.1: the mouse callbacks GLFW calls are private (26.3: public, with event records). */
@Mixin(MouseHandler.class)
public interface MouseHandlerInvoker {
    @Invoker("onPress")
    void tmcgiue$onPress(long window, int button, int action, int modifiers);

    @Invoker("onScroll")
    void tmcgiue$onScroll(long window, double x, double y);

    @Invoker("onMove")
    void tmcgiue$onMove(long window, double x, double y);
}
