package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.MissedReport;

/**
 * Platform side of the missed report's direct draws: while /tmcgi missed has a window open, every draw of the world pass (they all reach the no-op render pass of
 * CommandEncoderMixin) is counted by its pipeline and by the first class outside Minecraft, its graphics library, Fabric and TMCGI that called it. Such a
 * class is a mod that draws itself, past the submit system: TMCGI never sees what it draws. (A mod that draws with OpenGL or Vulkan directly, not through
 * Minecraft's render passes, is not seen here either.)
 *
 * <p>PORTING SHEET: the pipeline's name (RenderPipeline.getLocation() in 26.2, FrontendRenderPipeline.name() from 26.3 on).
 */
public final class DrawWatch {
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final String[] OURS = {"net.minecraft.", "com.mojang.", "net.fabricmc.", "dev.leon.tmcgiue.", "java.", "jdk.", "sun.", "org.spongepowered.",
        "org.lwjgl.", "it.unimi.", "com.google.", "jdk.proxy"};
    /** The pipeline of the no-op pass's last setPipeline (render thread). */
    private static String pipeline = "?";

    private DrawWatch() {
    }

    /** The world pass's no-op render pass (NoRenderPass) is given a pipeline. */
    public static void onPipeline(com.mojang.blaze3d.pipeline.RenderPipeline next) {
        if (MissedReport.INSTANCE.collectingDraws()) {
            pipeline = next == null ? "?" : next.getLocation().toString();
        }
    }

    /** A draw on it. */
    public static void onDraw() {
        if (!MissedReport.INSTANCE.collectingDraws()) {
            return;
        }
        Class<?> caller = WALKER.walk(frames -> frames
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
