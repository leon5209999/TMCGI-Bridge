package dev.leon.tmcgiue;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * The renderer's frame rates in the bottom right corner of the interface. Drawn by Minecraft in both windows: in the renderer's own window the interface goes there with them.
 * A changed number sends the whole interface again (UiCapture), so the renderer says them only twice a second.
 */
final class FrameRateHud {
    /** A renderer that has said nothing for this long is gone (or restarting). */
    private static final long STALE_NANOS = 3_000_000_000L;
    private static final int MARGIN = 2;
    private static final int WHITE = 0xFFFFFFFF;

    private static volatile float nativeRate;

    /** The renderer's last said frame rates: drawn, and with frame generation (0 without). */
    static float[] rates() {
        return new float[] {nativeRate, generatedRate};
    }
    private static volatile float generatedRate;
    private static volatile long saidAt;
    private static volatile boolean said;

    private FrameRateHud() {
    }

    static void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("tmcgi_ue_bridge", "frame_rate"), FrameRateHud::draw);
    }

    /** The renderer's FRAME_RATES frame, on the connection's reader thread. */
    static void onFrameRates(float nativeFps, float generatedFps) {
        nativeRate = nativeFps;
        generatedRate = generatedFps;
        saidAt = System.nanoTime();
        said = true;
    }

    private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (!TmcgiSettings.showFrameRate || !said || System.nanoTime() - saidAt > STALE_NANOS) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int y = graphics.guiHeight() - MARGIN - font.lineHeight;
        float generated = generatedRate;
        if (generated > 0.0f) {
            line(graphics, font, Component.translatable("tmcgi_ue_bridge.hud.generatedFps", Math.round(generated)), y);
            y -= font.lineHeight + 1;
        }
        line(graphics, font, Component.translatable("tmcgi_ue_bridge.hud.nativeFps", Math.round(nativeRate)), y);
    }

    private static void line(GuiGraphicsExtractor graphics, Font font, Component text, int y) {
        graphics.text(font, text, graphics.guiWidth() - MARGIN - font.width(text), y, WHITE, true);
    }
}
