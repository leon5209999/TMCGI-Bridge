package dev.leon.tmcgiue.api;

/** Sees every particle TMCGI captures, before it is sent (see {@link Translator#hookParticles}). Render thread, many times a frame: keep it short. */
@FunctionalInterface
public interface ParticleHook {
    void particle(CapturedParticle particle);
}
