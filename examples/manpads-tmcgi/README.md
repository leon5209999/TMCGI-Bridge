# MANPADS for TMCGI

A translator for the MANPADS mod: realistic smoke trails behind its missiles in the TMCGI renderer, instead of the vanilla smoke and flame particles the mod sends along each missile. It is a worked example of the Niagara effect API (API v3).

In game: fire a MANPADS missile. Its trail is a lit, soft-edged smoke flipbook that grows and fades over seconds, with a bright flickering exhaust and an orange light. The smoke stays where it was spawned (world space) and thins out after the missile hits or burns out.

What it shows:

- **Recognising an effect source the client only half sees.** MANPADS turns arrows into missiles on the server; the client sees an arrow plus `minecraft:smoke` and `minecraft:flame` each tick. A moving arrow with those particles along its recent path is a missile. Those particles are hidden from the renderer's picture with `hookParticles`, and the arrow gets an effect with `attachToEntity`.
- **A realistic smoke emitter (v3).** `sprite(Effect.SMOKE)` (the renderer's built-in 8×8 smoke flipbook), `softEdge` (no hard lines where puffs meet geometry), random frame and rotation, spin, drag, buoyancy, size and colour curves (orange glow near the nozzle, then grey, then gone). The spawn rate follows the missile's speed so the trail stays closed.
- **Culling reach (v3).** `reach` is set from the speed times the smoke's lifetime, so a trail hundreds of blocks long is not culled when its effect's origin goes out of view.
- **Following a missile past the arrow's tracking range.** The client drops arrows beyond 4 chunks, but MANPADS sends the trail particles as long-distance particles. A missile whose arrow leaves becomes a ghost: the effect is detached (`at`) and moved to its newest particles, and extrapolated between them or while they are out of view.
- **Stopping at the right moment.** An arrow that vanishes near the player was removed (it exploded); a ghost in view whose particles stop has exploded. In either case the effect stops spawning at once (`active(false)`), drops its light, and is removed when its last smoke is gone.

## The MANPADS mod

`target-mod/MANPADS-1.1.4-Fabric-26.3.jar` is the MANPADS mod this translator was made for ("MANPADS Crossbow Guidance" 1.1.4, ported to Fabric 26.3; MIT licence as declared in its `fabric.mod.json`). Put it in the game's `mods` folder with Fabric API to try the translator: load a crossbow and fire at a target.

Requires TMCGI API v3+, Minecraft 26.3, Fabric Loader 0.19.5+. MANPADS itself is not needed to compile (no MANPADS classes are used).

Build: put the TMCGI Bridge jar (`tmcgi-ue-bridge-<version>.jar`, built from this repository's root or taken from a release) in `libs/`, then run `gradle build`.
