package dev.leon.tmcgiue.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 26.2: the mouse callbacks GLFW calls are private (26.3: public). */
@Mixin(MouseHandler.class)
public interface MouseHandlerInvoker {
    @Invoker("onButton")
    void tmcgiue$onButton(long window, MouseButtonInfo button, int action);

    @Invoker("onScroll")
    void tmcgiue$onScroll(long window, double x, double y);

    @Invoker("onMove")
    void tmcgiue$onMove(long window, double x, double y);
}
