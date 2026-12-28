package dev.leon.tmcgiue;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/**
 * Once each time the game starts, when Minecraft draws with OpenGL: a notice that the bridge works worse with it (the interface readback and the upload of the
 * renderer's pictures stall Minecraft's frame there, and with frame sync the renderer's too), and which of Minecraft's own video settings switches to Vulkan.
 * Shown on the title screen, or in the world when the game goes straight into one.
 */
final class BackendNotice {
    private static final SystemToast.SystemToastId ID = new SystemToast.SystemToastId(15_000L);
    private static boolean done;

    private BackendNotice() {
    }

    /** End of each client tick. */
    static void tick(Minecraft client) {
        if (done || !(client.gui.screen() instanceof TitleScreen) && client.level == null) {
            return;
        }
        done = true;
        String backend = RenderSystem.getDevice().getDeviceInfo().backendName();
        if (!"OpenGL".equalsIgnoreCase(backend)) {
            return;
        }
        TmcgiUeBridgeClient.LOGGER.warn("Minecraft draws with OpenGL: the TMCGI renderer works worse with it than with Vulkan");
        // Minecraft's own names of the setting and of its Vulkan choice, as its video settings show them.
        SystemToast.add(client.gui.toastManager(), ID, TmcgiSettingsScreen.t("toast.openGl.title"),
            TmcgiSettingsScreen.t("toast.openGl", Component.translatable("options.graphicsApi"), Component.translatable("options.graphicsApi.vulkan")));
    }
}
