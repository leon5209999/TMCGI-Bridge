package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeVersion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * The renderer's answer to HELLO (BridgeProtocol.RENDERER_HELLO): logged, and when the mod and the renderer do not work together (the renderer then closes the
 * connection) a notice to the player, once per renderer version and game start (the mod keeps trying to connect).
 */
final class VersionNotice {
    // 1.20.1 has a fixed set of toast ids (26.3: any id with its own display time).
    private static final SystemToast.SystemToastIds ID = SystemToast.SystemToastIds.PERIODIC_NOTIFICATION;
    private static final Set<String> SHOWN = new HashSet<>();

    /** The version the renderer said it has, null before it did; and whether it does not work with this mod. */
    static volatile String renderer;
    static volatile boolean mismatch;

    private VersionNotice() {
    }

    /** Connection thread. */
    static void onRendererHello(ByteBuffer buffer) {
        String version = string(buffer), min = string(buffer), below = string(buffer);
        int verdict = buffer.remaining() >= 1 ? buffer.get() & 0xFF : 1;
        renderer = version;
        mismatch = verdict != 0;
        if (verdict == 0) {
            TmcgiUeBridgeClient.LOGGER.info("Renderer {} (takes mods {} to below {}); this mod {}", version, min, below, BridgeVersion.VERSION);
            return;
        }
        TmcgiUeBridgeClient.LOGGER.error("Renderer {} (takes mods {} to below {}) and this mod {} (takes renderers {} to below {}) do not work together: verdict {}",
            version, min, below, BridgeVersion.VERSION, BridgeVersion.RENDERER_MIN, BridgeVersion.RENDERER_BELOW, verdict);
        String key = verdict >= 3 ? "toast.version.renderer" : "toast.version.mod";
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            synchronized (SHOWN) {
                if (!SHOWN.add(version + "|" + verdict)) {
                    return;
                }
            }
            // The renderer's version and the mod versions it takes, or this mod's version and the renderer versions it takes.
            SystemToast.add(client.getToasts(), ID, TmcgiSettingsScreen.t("toast.version.title"), verdict >= 3
                ? TmcgiSettingsScreen.t(key, version, BridgeVersion.VERSION, BridgeVersion.RENDERER_MIN, BridgeVersion.RENDERER_BELOW)
                : TmcgiSettingsScreen.t(key, BridgeVersion.VERSION, version, min, below));
        });
    }

    private static String string(ByteBuffer buffer) {
        if (buffer.remaining() < 2) {
            return "?";
        }
        int length = Math.min(buffer.getShort() & 0xFFFF, buffer.remaining());
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
