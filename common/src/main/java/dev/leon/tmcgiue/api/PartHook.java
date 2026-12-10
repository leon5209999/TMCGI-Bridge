package dev.leon.tmcgiue.api;

/**
 * Sees every part TMCGI captures of what it was registered for, before the part is sent (see {@link Translator#hookParts}). Called on the render thread, many times a
 * frame: keep it short. An exception pauses the translator (its hooks too), like its other errors.
 */
@FunctionalInterface
public interface PartHook {
    void part(CapturedPart part);
}
