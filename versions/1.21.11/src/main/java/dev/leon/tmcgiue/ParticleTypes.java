package dev.leon.tmcgiue;

import net.minecraft.client.particle.SingleQuadParticle;

import java.util.List;

/**
 * The particle type of every quad Minecraft extracts, for the translators' particle hooks (only while one is registered: recording). A particle gets its type id when
 * the engine makes it (ParticleEngineMixin, through ParticleTypes.Holder on Particle); while it extracts its quads that id is current, and each quad the render state
 * adds takes it (QuadParticleRenderStateMixin), in the order buildLayer gives the quads back. A particle a mod made itself (new, then ParticleEngine.add) has none.
 */
public final class ParticleTypes {
    /** Set on the render thread before Minecraft extracts the particles (see ParticleCapture): true while a translator hooks particles. */
    public static volatile boolean recording;
    /** The type id of the particle that is extracting now, or null. Render thread. */
    public static String current;

    private ParticleTypes() {
    }

    /** Added to Particle by a mixin. */
    public interface Holder {
        String tmcgiue$type();

        void tmcgiue$setType(String type);
    }

    /** Added to QuadParticleRenderState by a mixin: the type ids of a layer's quads in order (null entries where not known), or null when none were recorded. */
    public interface Recorded {
        List<String> tmcgiue$types(SingleQuadParticle.Layer layer);
    }
}
