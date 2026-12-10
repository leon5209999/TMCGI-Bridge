package dev.leon.tmcgiue;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The particle types that are not made at all (config: particles.hidden), so that neither Minecraft nor the renderer ever gets them. */
public final class HiddenParticles {
    private static final Set<String> HIDDEN = ConcurrentHashMap.newKeySet();

    private HiddenParticles() {
    }

    static void set(String commaSeparated) {
        HIDDEN.clear();
        for (String id : commaSeparated.split(",")) {
            String trimmed = id.trim();
            if (!trimmed.isEmpty()) {
                HIDDEN.add(trimmed.contains(":") ? trimmed : "minecraft:" + trimmed);
            }
        }
    }

    /** Hidden by the config, or taken over by a translator (the API: it shows the particle itself, see Channel.PARTICLES). */
    public static boolean isHidden(ParticleOptions options) {
        if (options == null || (HIDDEN.isEmpty() && dev.leon.tmcgiue.core.TranslatorRegistry.INSTANCE.isEmpty())) {
            return false;
        }
        var key = BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
        if (key == null) {
            return false;
        }
        String id = key.toString();
        return HIDDEN.contains(id) || Translators.claimed(dev.leon.tmcgiue.api.Channel.PARTICLES, id);
    }
}
