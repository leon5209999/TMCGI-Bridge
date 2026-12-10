package dev.leon.tmcgiue;

import dev.leon.tmcgiue.api.Channel;
import dev.leon.tmcgiue.api.TmcgiApi;
import dev.leon.tmcgiue.api.TmcgiRegistrar;
import dev.leon.tmcgiue.api.TmcgiTranslator;
import dev.leon.tmcgiue.api.Translator;
import dev.leon.tmcgiue.core.TranslatorRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Platform side of the translator API: finds the translators (the "tmcgi" entry points, Fabric) and answers, for the capture code, whether a translator took a
 * thing over. Which mod a class belongs to is found from the jar it was loaded from.
 *
 * <p>PORTING SHEET: FabricLoader.getEntrypointContainers, ModContainer.getOrigin().getPaths(), Class.getProtectionDomain().getCodeSource().
 */
final class Translators {
    private static final TranslatorRegistry REGISTRY = TranslatorRegistry.INSTANCE;
    private static final Map<Class<?>, String> MOD_OF_CLASS = new ConcurrentHashMap<>();
    private static final String NO_MOD = "";
    private static volatile Map<Path, String> modOfPath;

    private Translators() {
    }

    /** Calls every translator's entry point once (client start, after TMCGI's own). */
    static void load() {
        for (EntrypointContainer<TmcgiTranslator> container : FabricLoader.getInstance().getEntrypointContainers("tmcgi", TmcgiTranslator.class)) {
            String mod = container.getProvider().getMetadata().getId();
            TmcgiRegistrar registrar = new TmcgiRegistrar() {
                @Override
                public int apiVersion() {
                    return TmcgiApi.VERSION;
                }

                @Override
                public String modId() {
                    return mod;
                }

                @Override
                public dev.leon.tmcgiue.api.ApiRange supportedApi() {
                    return TmcgiApi.SUPPORTED;
                }

                @Override
                public Translator translator(String id, String apiRange) {
                    return REGISTRY.register(mod, id, dev.leon.tmcgiue.api.ApiRange.parse(apiRange));
                }

                @Override
                public Translator translator(String id, int minApiVersion) {
                    return REGISTRY.register(mod, id, dev.leon.tmcgiue.api.ApiRange.from(minApiVersion));
                }
            };
            try {
                container.getEntrypoint().register(registrar);
            } catch (Throwable e) {
                TmcgiUeBridgeClient.LOGGER.warn("[TMCGI API] event=register_failed mod={} (its translators stay as far as they got)", mod, e);
            }
        }
        for (String off : TmcgiSettings.translatorsOff.split(",")) {
            if (!off.isBlank()) {
                REGISTRY.setEnabled(off.trim(), false);
            }
        }
        for (String line : REGISTRY.describe()) {
            TmcgiUeBridgeClient.LOGGER.info("[TMCGI API] {}", line);
        }
    }

    /** Switches a translator on or off from the settings page, and keeps the choice. */
    static void setEnabled(String id, boolean enabled) {
        REGISTRY.setEnabled(id, enabled);
        java.util.Set<String> off = new java.util.TreeSet<>();
        for (TranslatorRegistry.Status status : REGISTRY.statuses()) {
            if (!status.enabled()) {
                off.add(status.id());
            }
        }
        TmcgiSettings.translatorsOff = String.join(",", off);
        TmcgiSettings.changedLocal();
    }

    /** True when any translator is registered: without one every question below is false (asked first, so that nothing is looked up for nothing). */
    static boolean any() {
        return !REGISTRY.isEmpty();
    }

    /** True when a translator took over this thing of a channel (id "namespace:path", or null). */
    static boolean claimed(Channel channel, String id) {
        return claim(channel, id) != null;
    }

    /** Who took over this thing of a channel, or null. */
    static TranslatorRegistry.Claim claim(Channel channel, String id) {
        if (REGISTRY.isEmpty()) {
            return null;
        }
        String namespace = id == null || id.indexOf(':') < 0 ? null : id.substring(0, id.indexOf(':'));
        return REGISTRY.claimant(channel, namespace, id);
    }

    /** Who took over custom geometry drawn by this code with this render type (its name, or null); null: nobody. */
    static TranslatorRegistry.Claim geometryClaim(Class<?> drawer, String renderType) {
        if (REGISTRY.isEmpty()) {
            return null;
        }
        return REGISTRY.geometryClaimant(drawer.getName(), modOf(drawer), renderType);
    }

    /** True when a translator took over what is drawn with this render type (its name, or null). */
    static boolean renderTypeClaimed(String renderType) {
        return !REGISTRY.isEmpty() && REGISTRY.renderTypeClaimant(renderType) != null;
    }

    /** The id of the mod whose jar (or folder) the class was loaded from, or null. */
    static String modOf(Class<?> type) {
        String mod = MOD_OF_CLASS.computeIfAbsent(type, Translators::findMod);
        return mod.isEmpty() ? null : mod;
    }

    private static String findMod(Class<?> type) {
        try {
            CodeSource source = type.getProtectionDomain().getCodeSource();
            if (source == null || source.getLocation() == null) {
                return NO_MOD;
            }
            Path path = Path.of(source.getLocation().toURI()).toAbsolutePath().normalize();
            String mod = paths().get(path);
            return mod == null ? NO_MOD : mod;
        } catch (URISyntaxException | RuntimeException e) {
            return NO_MOD;
        }
    }

    private static Map<Path, String> paths() {
        Map<Path, String> map = modOfPath;
        if (map == null) {
            map = new HashMap<>();
            for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
                try {
                    for (Path path : container.getOrigin().getPaths()) {
                        map.putIfAbsent(path.toAbsolutePath().normalize(), container.getMetadata().getId());
                    }
                } catch (UnsupportedOperationException e) {
                    // A mod nested in another one's jar has no paths of its own: its classes count as the outer mod's.
                }
            }
            modOfPath = map;
        }
        return map;
    }
}
