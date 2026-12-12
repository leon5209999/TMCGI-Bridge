package dev.leon.tmcgiue.api;

/**
 * The TMCGI translator API. Translators are mods that read what another mod draws and hand it to TMCGI; they use only this package, never TMCGI's other classes
 * (those change between versions and between Minecraft ports).
 *
 * <p>Nothing in this package refers to a Minecraft class: ids are strings ("namespace:path"), so a translator's TMCGI side ports with TMCGI.
 *
 * <p>How a translator is found: an entry point named "tmcgi" in its fabric.mod.json, of type {@link TmcgiTranslator}. TMCGI calls it once, after its own start.
 * Declare TMCGI as "suggests" (not "depends") so that the translator still loads without it; the entry point is then never called.
 */
public final class TmcgiApi {
    /**
     * This API's version, v1, v2, ...: a plain number that goes up by one with each release that adds to the API. It is separate from the mod's and the renderer's
     * x.x.x versions (a mod release that adds nothing keeps it).
     *
     * <p>The API stays backward compatible: a translator written for vN works with every later version. Nothing public is removed, renamed, or given another
     * meaning or signature; interfaces translators implement get new methods only as default methods; enums only get new constants (translators must not assume
     * they know them all). What is replaced is marked deprecated and keeps working. A translator says the range of versions it works with ({@link ApiRange}:
     * "v1+" or "v1-v3"); TMCGI leaves it inactive when that range and {@link #SUPPORTED} do not overlap.
     *
     * <p>v1 (0.3.0): registration, channel switches, claims, hooks, textures, surfaces and models (opaque and guide materials, transform), rigs, lights, weather,
     * extra views (with filters), block and fluid looks.
     * <br>v2: particle effects ({@link Translator#effect}, {@link Effect}), dynamic textures ({@link Translator#dynamicTexture}), screen buffers
     * ({@link Translator#screenBuffer}).
     * <br>v3: effects: the culling box ({@link Effect#reach}), the renderer's smoke texture ({@link Effect#SMOKE}), soft edges ({@link Effect.Emitter#softEdge}); glass on models, rigs and
     * captured parts ({@link Material#GLASS}); cloth simulated by the renderer ({@link Translator#cloth}, {@link Cloth}, {@link ClothMesh}).
     * <br>v4: the V2 space ({@link SpaceV2}: Unreal's axes, centimetres), rotators, transforms and attachments that follow the whole transform, for lights, effects,
     * cloth, models, rigs, views and screen buffers ({@link Translator#lightV2} and the other methods with V2 in their names; the same objects as without it); scene
     * queries ({@link Translator#sceneQueryV2}, {@link SceneQueryV2}); no limit of lights per translator (the player's light limit counts them).
     */
    public static final int VERSION = 4;

    /**
     * The API versions this TMCGI provides: from the oldest it still supports to {@link #VERSION}: v1 to v4. As the API stays backward compatible the
     * oldest normally stays v1; it moves up only if TMCGI ever has to drop an old version, and translators whose range ends before it are then inactive.
     * A translator is active when its range ({@link TmcgiRegistrar#translator(String, String)}) overlaps this one.
     */
    public static final ApiRange SUPPORTED = ApiRange.of(1, VERSION);

    private TmcgiApi() {
    }
}
