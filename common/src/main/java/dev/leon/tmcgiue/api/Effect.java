package dev.leon.tmcgiue.api;

/**
 * A particle effect a translator adds to TMCGI's world (API v2): the renderer simulates and draws its particles on the GPU, so an effect costs the game nothing per
 * particle and nothing has to be sent per frame. Use it for what a mod draws as its own particles, or for effects of its own (muzzle flashes, sparks, smoke,
 * magic). Translators that call it declare the range "v2+" ({@link ApiRange}).
 *
 * <p>The structure is Niagara's: an effect (a system) has emitters ({@link #emitter}); each emitter spawns particles ({@link Emitter#rate}, {@link Emitter#burst}),
 * gives every new particle its first values (the init modules), changes the particles every frame (the update modules) and draws them (the render settings). The
 * init and update modules run <b>in the order they are called</b>, and the same module may be called more than once (two velocities add up). The velocity moves
 * the particle once a frame, after all update modules.
 *
 * <p>Units: blocks, seconds, Minecraft's axes (y up). Positions of the shapes, attractors etc. are relative to the effect's place. Colours are linear 0 to 1 per
 * channel, alpha the opacity; a channel above 1 glows (it adds that much light as emission).
 *
 * <p>The particles are simulated in the effect's own space and follow it when it moves, unless the emitter is {@link Emitter#worldSpace} (then they stay where they
 * were born: smoke behind a moving thing) or a {@link Emitter#ribbon}. They are culled with fixed bounds around the effect's place, {@link #REACH} blocks each
 * way by default: the whole effect is drawn while that box is in view, and not at all when it is out of view (also its particles outside the box). An effect
 * whose particles go farther (a missile's smoke trail, a big explosion) sets a larger {@link #reach}.
 *
 * <p>An effect can also give light ({@link #light}): one light for the whole effect, not one per particle (the renderer's particles run on the GPU, where Unreal's
 * particle lights cannot be used).
 *
 * <p>All methods may be called from any thread; changes show from the next frame. The methods return this effect, to chain them.
 *
 * <p>Cost: each emitter is a Niagara component of the renderer. TMCGI keeps at most {@link #MAX_PER_TRANSLATOR} effects per translator (past that, the farthest
 * from the camera are left out), at most {@link #MAX_EMITTERS} emitters per effect and {@link Emitter#MAX_MODULES} modules per emitter. When the renderer is not
 * showing, nothing is drawn: Minecraft draws its own particles then (cancel a mod's particles only while {@link Translator#rendererShowing()}).
 *
 * @since API v2
 */
public interface Effect {
    int MAX_PER_TRANSLATOR = 64;
    int MAX_EMITTERS = 8;
    /** The default {@link #reach}: how far from the effect's place (blocks, each axis) its culling box goes, see the class comment. */
    int REACH = 20;
    /** The largest {@link #reach}. @since API v3 */
    int MAX_REACH = 512;
    /**
     * A texture of the renderer for {@link Emitter#sprite}: realistic smoke, a flipbook of 8 x 8 puffs (sprite sets {@link Emitter#subUv} 8, 8 for it; pick
     * the pictures with {@link Emitter#subUvFrame} or play them with {@link Emitter#subUvOverLife}). White, alpha the density: tint it with the colour. With
     * {@link Blend#TRANSLUCENT} it is lit by the world; give it a {@link Emitter#softEdge}.
     *
     * @since API v3 (declare "v3+")
     */
    int SMOKE = -2;

    /** How an emitter's particles mix with what is behind them. */
    enum Blend {
        /** Covers what is behind by its opacity, and is lit by the world's light (smoke, dust, leaves). */
        TRANSLUCENT,
        /** Adds its colour to what is behind, unlit (fire, sparks, magic, glows). */
        ADDITIVE
    }

    String key();

    /** The world position (blocks). With an attachment, the offset given there is used instead; this place is kept for when it is detached. */
    Effect at(double x, double y, double z);

    /** Follows an entity (Minecraft's entity id) at its interpolated position plus (dx, dy, dz); -1 detaches. While the entity is not loaded the effect is off. */
    Effect attachToEntity(int entityId, double dx, double dy, double dz);

    /**
     * Follows this translator's model at its origin plus (dx, dy, dz) in the model's space (as {@link Light#attachToModel}); null detaches. A hidden or removed
     * model turns the effect off.
     *
     * @throws IllegalArgumentException if the non-null model is not one of this translator's
     */
    Effect attachToModel(Model model, double dx, double dy, double dz);

    /**
     * Follows a socket or bone of this translator's rig instance plus (dx, dy, dz) in rig space (as {@link Light#attachToRig}); null detaches.
     *
     * @throws IllegalArgumentException if the instance is not one of this translator's, or the rig has no socket or bone of this name
     */
    Effect attachToRig(RigInstance instance, String socketOrBone, double dx, double dy, double dz);

    /**
     * The emitter of this name, made when it does not exist yet (at most {@link #MAX_EMITTERS}). A new emitter spawns nothing until it has a {@link Emitter#rate}
     * or a {@link Emitter#burst}.
     *
     * @throws IllegalStateException when the effect already has {@link #MAX_EMITTERS} emitters
     */
    Emitter emitter(String name);

    /** Removes an emitter (its particles go at once). Its name can be used again afterwards. */
    Effect removeEmitter(String name);

    /** On (the default) the emitters spawn; off they stop spawning and the particles already there live out their lives. */
    Effect active(boolean active);

    /** Starts the effect again from its beginning: the bursts fire again. For shots, hits and explosions: set it up once, then trigger it each time. */
    Effect trigger();

    /**
     * The size of the effect's culling box: this many blocks each way from its place, {@link #REACH} (20) by default, 1 to {@link #MAX_REACH}. Set it as far
     * as the particles go: a world space smoke trail as long as it gets (its speed times the particles' lifetime), an explosion its radius. Larger than needed
     * costs a little: the effect is drawn also when only the far edge of its box is in view. A change sends the definition again (set it once, not every frame).
     *
     * @since API v3 (declare "v3+": on a TMCGI with API v2 this method does not exist)
     */
    Effect reach(float blocks);

    /** Removes the effect and its particles. The key can be used again afterwards. */
    void remove();

    // Light: one for the whole effect, at its place

    /**
     * Gives the effect a light at its place: colour 0 to 1, brightness 1 is a light level 15 block (as {@link Light#brightness}), radius in blocks. It shines while
     * the effect is active; see {@link #lightFlash} for shots and explosions.
     */
    Effect light(float r, float g, float b, float brightness, float radius);

    /** The light flashes: full when the effect starts (and on every {@link #trigger}), then fades out over this many seconds. 0 (the default): it stays on. */
    Effect lightFlash(float seconds);

    /** The light flickers like a flame, 0 (the default, steady) to 1 (strong). */
    Effect lightFlicker(float amount);

    /** Whether the light casts shadows. Default false: shadows cost much more, keep them for a few big lights. */
    Effect lightShadows(boolean shadows);

    /** Removes the light. */
    Effect removeLight();

    /**
     * One emitter of an effect. The init and update modules are added in call order (see {@link Effect}); {@link #clear} starts the list again. Changing them sends
     * the emitter's definition again (a few hundred bytes): fine on a change, not every frame.
     */
    interface Emitter {
        int MAX_MODULES = 32;

        String name();

        // Spawn

        /** Particles per second, spawned all the time while the effect is active. Default 0. */
        Emitter rate(float perSecond);

        /** Particles spawned at once when the effect starts (and on every {@link Effect#trigger}). Default 0. */
        Emitter burst(int count);

        // Init: each new particle, in call order

        /** How long a particle lives, seconds, random between min and max. Default 5. */
        Emitter lifetime(float min, float max);

        /** Places the particle in a sphere (or on its surface), randomly. */
        Emitter sphere(float radius, boolean surfaceOnly);

        /** Places the particle in a box of these half sizes, randomly. */
        Emitter box(float halfX, float halfY, float halfZ);

        /** Adds a velocity in a cone around an axis (any length), at a random angle up to halfAngleDegrees, with a speed (blocks a second) between min and max. */
        Emitter velocityCone(float axisX, float axisY, float axisZ, float halfAngleDegrees, float minSpeed, float maxSpeed);

        /** Adds a velocity outward from the effect's place (through the particle's position), speed between min and max. */
        Emitter velocityOutward(float minSpeed, float maxSpeed);

        /** The particle's size (blocks), random between min and max; aspect is height / width (1 square). Default 0.5, square. */
        Emitter size(float min, float max, float aspect);

        /** The particle's colour (see {@link Effect} for colours). Default white. */
        Emitter color(float r, float g, float b, float a);

        /** The particle's colour, random between two colours. */
        Emitter color(float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2);

        /** The sprite's turn, degrees, random between min and max. */
        Emitter rotation(float minDegrees, float maxDegrees);

        /**
         * The first frame of the texture's flipbook ({@link #subUv}), random between min and max (counted from 0, left to right, then top to bottom). Default 0.
         */
        Emitter subUvFrame(int min, int max);

        // Update: every particle, every frame, in call order

        /** Adds an acceleration (blocks a second a second): gravity (0, -20, 0) is about Minecraft's, wind. */
        Emitter acceleration(float x, float y, float z);

        /** Slows the particle: its velocity loses this share per second (1 about two thirds a second). */
        Emitter drag(float perSecond);

        /** The colour goes from the first at birth to the second at death (replaces the colour set at init). */
        Emitter colorOverLife(float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2);

        /** The size goes from birth to death (blocks); aspect height / width. */
        Emitter sizeOverLife(float atBirth, float atDeath, float aspect);

        /** Turns the sprite, degrees a second. */
        Emitter spin(float degreesPerSecond);

        /**
         * Swirls the particles around an axis through the effect's place (any length, right-handed: counterclockwise seen from its tip): each second the velocity
         * gains strength times the distance from the axis, across it. Strength 1 to 10 is a gentle to a strong swirl.
         */
        Emitter vortex(float axisX, float axisY, float axisZ, float strength);

        /** Pulls the particles toward a point (relative to the effect) within a radius, strength in blocks a second a second (negative pushes). */
        Emitter attractor(float x, float y, float z, float strength, float radius);

        /**
         * The colour follows a curve over the particle's life (replaces the colour set at init): times from 0 (birth) to 1 (death), increasing, and per time four
         * values r, g, b, a; at most 8 points, linear between them, the first and last colour held before and after.
         *
         * @throws IllegalArgumentException if there are no points, more than 8, or rgba is not four values per time
         */
        Emitter colorCurve(float[] times, float[] rgba);

        /**
         * The size (blocks) follows a curve over the particle's life, as {@link #colorCurve}: one size per time, at most 8 points; aspect height / width.
         *
         * @throws IllegalArgumentException if there are no points, more than 8, or not one size per time
         */
        Emitter sizeCurve(float[] times, float[] sizes, float aspect);

        /** Plays the texture's flipbook ({@link #subUv}) at this many frames a second from the particle's first frame; loop or stop at the last frame. */
        Emitter subUvPlay(float framesPerSecond, boolean loop);

        /** Plays the texture's flipbook once over the particle's life: the first frame at birth, the last at death (as Minecraft's own animated particles). */
        Emitter subUvOverLife();

        /**
         * The particles collide with the world: bounce 0 (stops) to 1 (keeps its speed), friction 0 to 1 (how much of the sliding speed a hit takes),
         * killOnHit removes a particle at its first hit (rain, sparks that die). Call it after the forces. The renderer collides with what it can see on screen
         * and, where it has them, with its distance fields; particles out of sight may pass through.
         */
        Emitter collide(float bounce, float friction, boolean killOnHit);

        // Render

        /**
         * Draws each particle as a camera facing sprite with this texture (an id from {@link Translator#texture}, or the renderer's {@link Effect#SMOKE}); -1
         * (the default) is a soft round dot. The texture is drawn whole, times the particle's colour.
         */
        Emitter sprite(int texture);

        /**
         * Draws the particles as one ribbon, a band through them from the oldest to the newest (trails, tracers, magic streaks), with this texture (-1 plain)
         * stretched along it; the particle's size is the band's width, its colour the colour there. A ribbon is always simulated in world space. Spawn its
         * particles with {@link #rate} at the place that moves (at most one ribbon per emitter).
         */
        Emitter ribbon(int texture);

        /**
         * The texture is a flipbook: a grid of columns times rows pictures (each 1 to 16), left to right, then top to bottom; see {@link #subUvFrame},
         * {@link #subUvPlay}, {@link #subUvOverLife}. 1, 1 (the default): one picture.
         */
        Emitter subUv(int columns, int rows);

        /**
         * True: the particles are simulated in the world, they stay where they were born when the effect moves (smoke behind a moving thing). False (the default
         * for sprites): they move with the effect. Shapes, the vortex and attractors stay relative to the effect's current place either way.
         */
        Emitter worldSpace(boolean worldSpace);

        /** How the particles mix with what is behind them. Default TRANSLUCENT. */
        Emitter blend(Blend blend);

        /**
         * Soft edges (soft particles): a particle fades out where it is closer than this many blocks in front of what is behind it, instead of cutting a hard
         * line into the ground and walls. 0 (the default) off; smoke and dust look best with about the particles' size (0.5 to 2).
         *
         * @since API v3 (declare "v3+": on a TMCGI with API v2 this method does not exist)
         */
        Emitter softEdge(float blocks);

        /** Removes all init and update modules (the spawn and render settings stay). */
        Emitter clear();
    }
}
