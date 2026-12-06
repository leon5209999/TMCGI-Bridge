package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.MissedReport;

import java.util.Set;

/**
 * Platform side of the missed report's direct draws: while /tmcgi missed has a window open, every draw of the world pass (they all reach the no-op render pass of
 * FrontendCommandEncoderMixin) is counted by its pipeline and by the first class outside Minecraft, its graphics library, Fabric and TMCGI that called it. Such a
 * class is a mod that draws itself, past the submit system: TMCGI never sees what it draws. (A mod that draws with OpenGL or Vulkan directly, not through
 * Minecraft's render passes, is not seen here either.)
 *
 * <p>PORTING SHEET: the pipeline's name (FrontendRenderPipeline.name() in 26.x).
 */
public final class DrawWatch {
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final String[] OURS = {"net.minecraft.", "com.mojang.", "net.fabricmc.", "dev.leon.tmcgiue.", "java.", "jdk.", "sun.", "org.spongepowered.",
        "org.lwjgl.", "it.unimi.", "com.google.", "jdk.proxy"};
    private static final Set<String> SKIP_METHODS = Set.of("invoke", "invoke0");
    /** The pipeline of the no-op pass's last setPipeline (render thread). */
    private static String pipeline = "?";

    private DrawWatch() {
    }

    /** A call on the world pass's no-op render pass. */
    public static void onPassCall(String method, Object[] args) {
        if (!MissedReport.INSTANCE.collectingDraws()) {
            return;
        }
        if (method.equals("setPipeline")) {
            pipeline = args != null && args.length > 0 && args[0] instanceof com.mojang.renderpearl.frontend.FrontendRenderPipeline compiled ? compiled.name() : "?";
            return;
        }
        if (!method.startsWith("draw") && !method.startsWith("multiDraw")) {
            return;
        }
        Class<?> caller = WALKER.walk(frames -> frames
            .filter(frame -> !SKIP_METHODS.contains(frame.getMethodName()))
            .map(StackWalker.StackFrame::getDeclaringClass)
            .filter(type -> !ours(type.getName()))
            .findFirst().orElse(null));
        MissedReport.INSTANCE.directDraw(pipeline, caller == null ? null : caller.getName(), caller == null ? null : Translators.modOf(caller));
    }

    private static boolean ours(String name) {
        for (String prefix : OURS) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return name.startsWith("$Proxy") || name.contains("$$Lambda");
    }
}
