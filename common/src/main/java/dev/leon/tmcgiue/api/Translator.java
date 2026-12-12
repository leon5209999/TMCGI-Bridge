package dev.leon.tmcgiue.api;

/**
 * A registered translator: what it takes over from TMCGI's own capture, and what it shows instead (models). All methods may be called at any time from any thread; the claims count from the next
 * frame. The methods return this translator, to chain them.
 *
 * <p>When the translator is switched off in the settings, is inactive (its API range does not fit this TMCGI, see ApiRange) or is paused after an error, its channel switches and claims do not count: TMCGI
 * captures that content again, so the picture does not lose it.
 *
 * <p>Several translators can claim the same thing; the one with the highest priority wins (equal: the first registered), and the conflict is logged.
 */
public interface Translator {
    String id();

    /** Higher wins over lower when two translators claim the same thing. Default 0. */
    Translator priority(int priority);

    /** The mod ids this translator is for (shown in the settings and the inspect output; changes nothing else). */
    Translator targets(String... modIds);

    /** Switches TMCGI's own capture of a whole channel off: everything of it comes from translators. */
    Translator disableChannel(Channel channel);

    /**
     * Takes over everything of a mod: its entities, block entities, particles (by the namespace of their type ids) and the custom geometry drawn by its classes
     * (by the jar the drawing class is in).
     */
    Translator claimMod(String modId);

    /** Takes over one thing of a channel: an entity type, a block entity type, a particle type, or a class name prefix for custom geometry (see {@link Channel}). */
    Translator claim(Channel channel, String id);

    /** Takes over everything drawn with a render type of this name (the name Minecraft gives it, e.g. "entity_translucent"), in entities and custom geometry. */
    Translator claimRenderType(String name);

    /**
     * A texture for meshes: a sprite of the block atlas by its name ("minecraft:block/stone", what a quad's sprite is called), or else a texture file
     * ("mymod:textures/entity/thing.png"), or else a texture Minecraft has loaded without a file (a downloaded skin or cape, by the id Minecraft gives it; API v3).
     * An animated sprite plays as in Minecraft (its .mcmeta; the uv cover the first frame). Call it on the client's main (render) thread; the id stays valid.
     */
    int texture(String name);

    /**
     * A texture of the translator's own PBR material (see {@link Surface}): base colour, normal, roughness, metallic, specular, emission and occlusion, each an image
     * or a constant. TMCGI packs them into its PBR pipeline's maps; no resource pack naming is needed. The key is the translator's own; giving a surface again under
     * the same key replaces it everywhere it is used (the id stays). Any thread; the images are read and packed on a worker.
     *
     * @throws IllegalArgumentException for a null key or surface
     */
    int texture(String key, Surface surface);

    /**
     * The dynamic texture of this key (see {@link DynamicTexture}), made when it does not exist yet (keys are this translator's own): a texture whose pixels the
     * translator writes at any time, for screens and displays. Asked again with the same size it is the same texture; with another size it starts anew (transparent
     * black) at that size, under the same id.
     *
     * @throws IllegalArgumentException for a null key, or a width or height below 1 or above {@link DynamicTexture#MAX_SIZE}
     * @since API v2 (declare "v2+": on a TMCGI with API v1 this method does not exist)
     */
    DynamicTexture dynamicTexture(String key, int width, int height);

    /** The model of this key, made when it does not exist yet (keys are this translator's own). It shows nothing until it has a mesh. */
    Model model(String key);

    /**
     * Overrides the emitted light colour of every emitting state of a namespaced block id (0xRRGGBB, sRGB).
     * Use -1 to release this translator's override. Brightness still comes from the block state.
     * Active translators are considered by descending priority, with registration order breaking ties.
     * The winner overrides the configured or derived block colour. Changes are applied on a client tick and
     * affected loaded sections are refreshed within the section budget. Use for settings, not per-frame animation.
     */
    Translator blockLightColor(String blockId, int rgb);

    /**
     * How TMCGI draws a block (see {@link BlockLook}): all states of a namespaced block id ("mymod:crystal_glass"), or of a block tag ("#mymod:crystals", "#c:glass_blocks").
     * An id wins over a tag; among translators the highest priority wins (equal: the first registered). null releases this translator's look. A change makes the
     * renderer take the world anew (every section is sent again): use it for settings, not for animation.
     *
     * @throws IllegalArgumentException for an id that is neither "namespace:path" nor "#namespace:path"
     */
    Translator blockLook(String blockIdOrTag, BlockLook look);

    /**
     * How TMCGI draws a fluid (see {@link FluidLook}): by its namespaced id ("mymod:oil", the still fluid's id; its flowing form goes with it) or a fluid tag
     * ("#c:oil"). As {@link #blockLook} otherwise.
     */
    Translator fluidLook(String fluidIdOrTag, FluidLook look);

    /** The rig (skeleton) of this key, made when it does not exist yet (keys are this translator's own). See {@link Rig}. */
    Rig rig(String key);

    /**
     * The rig instance of this key, made for the rig when it does not exist yet (keys are this translator's own). An existing instance keeps its rig.
     *
     * @throws IllegalArgumentException if the rig is not one of this translator's
     */
    RigInstance rigInstance(String key, Rig rig);

    /**
     * The id of the translator whose claim on a thing is the one that counts now (see the class comment), or null when nobody's does and TMCGI captures it. id:
     * for ENTITIES, BLOCK_ENTITIES and PARTICLES the type id ("namespace:path"); for CUSTOM_GEOMETRY the id of the drawing mod (as in {@link #claimMod}) or the
     * drawing class's name (as in {@link #claim}).
     */
    String claimant(Channel channel, String id);

    /**
     * True when this translator's claim on a thing is the one that counts now: ask it before cancelling anything of another mod, so that a translator that lost to
     * one of higher priority (or is switched off or paused) leaves the mod as it is. See {@link #claimant}.
     */
    boolean owns(Channel channel, String id);

    /**
     * True while TMCGI's renderer is connected and its picture is what the player sees. Cancel a mod's own drawing only then: otherwise Minecraft draws the world
     * itself and needs it.
     */
    boolean rendererShowing();

    /** The light of this key, made when it does not exist yet (keys are this translator's own). */
    Light light(String key);

    /**
     * The particle effect of this key, made when it does not exist yet (keys are this translator's own). See {@link Effect}.
     *
     * @since API v2 (declare "v2+": on a TMCGI with API v1 this method does not exist)
     */
    Effect effect(String key);

    /**
     * The cloth of this key, made when it does not exist yet (keys are this translator's own). See {@link Cloth}.
     *
     * @since API v3 (declare "v3+": on a TMCGI with API v1 or v2 this method does not exist)
     */
    Cloth cloth(String key);

    /** The extra view of this key, made when it does not exist yet (keys are this translator's own). See {@link View} for its cost. */
    View view(String key);

    /**
     * The screen buffer of this key (see {@link ScreenBuffer}): the main picture's depth, or a mask of chosen entities and models, as a texture Minecraft knows.
     * Made when it does not exist yet (keys are this translator's own, apart from the views'); asked again with another kind, it changes to that kind.
     *
     * @throws IllegalArgumentException for a null key or kind
     * @since API v2 (declare "v2+": on a TMCGI with API v1 this method does not exist)
     */
    ScreenBuffer screenBuffer(String key, ScreenBuffer.Kind kind);

    /**
     * Sees every part TMCGI captures of a channel (ENTITIES, BLOCK_ENTITIES or CUSTOM_GEOMETRY) before it is sent, and may change how it is shown or leave it out:
     * for a mod whose things TMCGI captures well but should look different (glowing, translucent, without a shadow, hidden). ids: the type ids (or, for custom
     * geometry, prefixes of the drawing class's name) it is for; none for all of the channel. Render thread, many calls a frame: keep it short.
     */
    Translator hookParts(Channel channel, PartHook hook, String... ids);

    /** Sees every particle TMCGI captures (of these type ids; none for all) before it is sent. */
    Translator hookParticles(ParticleHook hook, String... typeIds);

    /** Adds a weather provider (see {@link WeatherProvider}); it mixes in by this translator's priority. */
    Translator weather(WeatherProvider provider);

    /** A lightning flash in the renderer's sky at a place (blocks). Light only: no bolt entity and no thunder (the sound is Minecraft's; play it yourself if wanted). */
    void lightning(double x, double y, double z);

    /**
     * The light of this key in the V2 space (see {@link LightV2}), made when it does not exist yet. It is the same light as {@link #light} of the same key: one
     * light with two handles, where what was set last counts, through either. Removing it through one removes it for both. The same goes for every method below and
     * the one of its name without V2.
     *
     * <p>Attached through the old handle an object follows the place only, as before API v4; attached through the V2 one it follows the whole transform. The last
     * attachment counts.
     *
     * @since API v4 (declare "v4+": on a TMCGI with an older API this method does not exist)
     */
    LightV2 lightV2(String key);

    /** The particle effect of this key in the V2 space: the same object as {@link #effect} of the key (see {@link #lightV2}). @since API v4 */
    EffectV2 effectV2(String key);

    /** The cloth of this key in the V2 space: the same object as {@link #cloth} of the key (see {@link #lightV2}). @since API v4 */
    ClothV2 clothV2(String key);

    /** The model of this key in the V2 space: the same object as {@link #model} of the key (see {@link #lightV2}). @since API v4 */
    ModelV2 modelV2(String key);

    /** The rig of this key in the V2 space: the same object as {@link #rig} of the key (see {@link #lightV2}). @since API v4 */
    RigV2 rigV2(String key);

    /**
     * The rig instance of this key in the V2 space: the same object as {@link #rigInstance} of the key (see {@link #lightV2}). An existing instance keeps its rig.
     *
     * @throws IllegalArgumentException if the rig is not one of this translator's
     * @since API v4
     */
    RigInstanceV2 rigInstanceV2(String key, RigV2 rig);

    /** The extra view of this key in the V2 space: the same object as {@link #view} of the key (see {@link #lightV2}). @since API v4 */
    ViewV2 viewV2(String key);

    /**
     * The screen buffer of this key in the V2 space: the same object as {@link #screenBuffer} of the key (see {@link #lightV2}); asked again with another kind, it
     * changes to that kind.
     *
     * @throws IllegalArgumentException for a null key or kind
     * @since API v4
     */
    ScreenBufferV2 screenBufferV2(String key, ScreenBuffer.Kind kind);

    /** As {@link #lightning}, at a place of the V2 space (centimetres, Unreal's axes). @since API v4 */
    void lightningV2(double x, double y, double z);

    /**
     * Asks the renderer about its scene's geometry: rays and distances (see {@link SceneQueryV2}). Always the same object, also while no renderer is there.
     *
     * @since API v4
     */
    SceneQueryV2 sceneQueryV2();

    /** Shows or hides one entity (Minecraft's entity id); SHOWN removes what was set. Kept until changed, or the entity is gone. */
    Translator entityVisibility(int entityId, Visibility visibility);

    /** Shows or hides one block entity (its block position); SHOWN removes what was set. */
    Translator blockEntityVisibility(int x, int y, int z, Visibility visibility);

    /**
     * Runs every frame on the render thread, before TMCGI sends the frame: the place for a translator's per frame work (moving models and lights, building meshes
     * within a budget). Its time counts in the translator's health (inspect, settings).
     */
    Translator onFrame(Runnable task);

    /** True while the claims count (not switched off, not inactive, not paused). */
    boolean active();

    /**
     * Pauses this translator after an error it caught itself: its claims stop counting for a while (TMCGI captures the content again), then come back. Errors
     * thrown out of TMCGI's calls into the translator pause it the same way.
     */
    void reportError(Throwable error);
}
