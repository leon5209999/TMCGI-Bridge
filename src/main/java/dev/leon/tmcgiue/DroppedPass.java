package dev.leon.tmcgiue;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * The render pass that Minecraft gets while the world's draws are dropped (FrontendCommandEncoderMixin): every call on it does nothing. Only its layout is real: since 26.4
 * Minecraft asks the pass for the subpass it is in, and compiles its pipelines for that one.
 */
public final class DroppedPass implements InvocationHandler {
    private final RenderPassLayout layout;
    private int subpass;

    private DroppedPass(RenderPassLayout layout) {
        this.layout = layout;
    }

    public static RenderPass of(RenderPassDescriptor descriptor) {
        return (RenderPass) Proxy.newProxyInstance(DroppedPass.class.getClassLoader(), new Class<?>[]{RenderPass.class}, new DroppedPass(descriptor.layout()));
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "hashCode":
                return System.identityHashCode(proxy);
            case "equals":
                return proxy == args[0];
            case "toString":
                return "TMCGI no-op render pass";
            case "layout":
                return layout;
            case "activeSubpass":
                return layout.subpass(subpass);
            case "nextSubpass":
                subpass++;
                return null;
            default:
                // /tmcgi missed counts the draws that would have been made (DrawWatch).
                DrawWatch.onPassCall(method.getName(), args);
                return null;
        }
    }
}
