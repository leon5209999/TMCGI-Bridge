package dev.leon.tmcgiue;

import dev.leon.tmcgiue.api.TmcgiApi;
import dev.leon.tmcgiue.core.TranslatorRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;

/**
 * Once each time the game starts, when the player is first in a world: a chat line, in yellow, for each translator that stays inactive because its API range does
 * not overlap this TMCGI's (it needs a newer TMCGI, or this TMCGI no longer provides the versions it was made for). Otherwise the player only sees it in the
 * translator settings and the log. In Minecraft's language (the mod has English and Chinese).
 */
final class TranslatorNotice {
    private static boolean done;

    private TranslatorNotice() {
    }

    /** End of each client tick. */
    static void tick(Minecraft client) {
        if (done || client.level == null || client.gui == null) {
            return;
        }
        done = true;
        for (TranslatorRegistry.ApiMismatch mismatch : TranslatorRegistry.INSTANCE.apiMismatches()) {
            String mod = FabricLoader.getInstance().getModContainer(mismatch.mod()).map(container -> container.getMetadata().getName()).orElse(mismatch.mod());
            client.gui.hud.getChat().addClientSystemMessage(TmcgiSettingsScreen.t(mismatch.tooNew() ? "chat.translatorTooNew" : "chat.translatorTooOld",
                mismatch.id(), mod, mismatch.needs().toString(), TmcgiApi.SUPPORTED.toString()).withStyle(ChatFormatting.YELLOW));
        }
    }
}
