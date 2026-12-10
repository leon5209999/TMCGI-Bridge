package dev.leon.tmcgiue.api;

/** What a translator's entry point gets to register itself with. */
public interface TmcgiRegistrar {
    /** {@link TmcgiApi#VERSION} of the TMCGI that runs (it can be newer than the one the translator was built against). */
    int apiVersion();

    /** The API versions the TMCGI that runs provides ({@link TmcgiApi#SUPPORTED} of that TMCGI, not of the one the translator was built against). */
    ApiRange supportedApi();

    /** The id of the mod whose entry point this is. */
    String modId();

    /**
     * Registers a translator. id: unique, by convention "translatormod:target" (lower case, a-z 0-9 _ . - :). apiRange: the API versions the translator works
     * with, "vN+" (vN and later; the usual choice, as the API stays backward compatible) or "vN-vM" (only those), see {@link ApiRange}. When it does not overlap
     * {@link #supportedApi()} the translator is registered but stays inactive (and the log and the settings say why: TMCGI too old, or the translator too old for
     * this TMCGI), so nothing it claims goes missing from the picture. Registering the same id twice returns the first one.
     *
     * @throws IllegalArgumentException for an id that does not match, or a range that cannot be read
     */
    Translator translator(String id, String apiRange);

    /** {@code translator(id, "v" + minApiVersion + "+")}: the translator works with minApiVersion and every later version. */
    Translator translator(String id, int minApiVersion);
}
