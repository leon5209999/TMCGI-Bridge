package dev.leon.tmcgiue.api;

/** The "tmcgi" entry point of a translator mod (see {@link TmcgiApi}). */
@FunctionalInterface
public interface TmcgiTranslator {
    /** Called once, on the client's main thread, after TMCGI has started. Register the translator and its claims here. */
    void register(TmcgiRegistrar registrar);
}
