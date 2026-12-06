package dev.leon.tmcgi.geckolib;

import dev.leon.tmcgiue.api.TmcgiRegistrar;
import dev.leon.tmcgiue.api.TmcgiTranslator;
import dev.leon.tmcgiue.api.Translator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The TMCGI translator for GeckoLib: every GeckoLib entity becomes a rig instance of TMCGI's API (GeckoRigs). The entry point does not touch GeckoLib's classes, so
 * that it loads without GeckoLib (then it registers nothing).
 *
 * <p>It claims nothing: TMCGI goes on capturing everything as before. For the entities it shows as rigs it skips GeckoLib's cubes itself while TMCGI's renderer is
 * shown, so TMCGI's capture of their custom geometry is empty, and their held items, armour, name tags and fire are captured as they always were. A GeckoLib
 * entity type that another translator claimed is left alone.
 */
public final class GeckoLibTranslator implements TmcgiTranslator {
    static final Logger LOGGER = LoggerFactory.getLogger("GeckoLib-TMCGI");

    @Override
    public void register(TmcgiRegistrar registrar) {
        if (!FabricLoader.getInstance().isModLoaded("geckolib")) {
            LOGGER.info("GeckoLib is not installed: nothing to translate");
            return;
        }
        Translator translator = registrar.translator("geckolib_tmcgi:geckolib", "v1+").targets("geckolib");
        GeckoRigs.start(translator);
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> GeckoRigs.tick(minecraft));
        LOGGER.info("GeckoLib entities go to TMCGI as rigs");
    }
}
