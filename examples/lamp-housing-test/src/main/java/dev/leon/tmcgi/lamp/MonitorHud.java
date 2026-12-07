package dev.leon.tmcgi.lamp;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;

/** Register during client initialization; the optional TMCGI entrypoint supplies the drawing code later. */
public final class MonitorHud implements ClientModInitializer {
    static HudElement draw;
    /** The screen buffer demo's layer (ScreenBufferDemo). */
    static HudElement thermal;

    @Override
    public void onInitializeClient() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("tmcgi_lamp_test", "monitor"), (graphics, time) -> {
            if (draw != null) draw.extractRenderState(graphics, time);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("tmcgi_lamp_test", "thermal"), (graphics, time) -> {
            if (thermal != null) thermal.extractRenderState(graphics, time);
        });
    }
}
