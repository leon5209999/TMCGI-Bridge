# Design and conventions

How TMCGI, its Bridge and translators fit together, and the conventions translators should follow. Rules marked **required** are checked in step 5; the others are **recommended**.

## Architecture

```
Minecraft (client)
  ├─ TMCGI Bridge (Fabric mod, open source, MIT)
  │    ├─ capture: what Minecraft draws → records (sections, entities, particles, lights, ...)
  │    ├─ api: dev.leon.tmcgiue.api — what translators use
  │    └─ connection → the renderer (local socket + shared memory, same machine)
  ├─ translators (Fabric mods, any licence) → api
  └─ the target mods
TMCGI renderer (Unreal Engine, separate program, closed source)
  └─ draws the world from the Bridge's records; its picture is shown in Minecraft's window
```

- The Bridge captures automatically: sections (blocks, fluids), entities and block entities (through Minecraft's submit system, or through recording buffers on versions without one), the first-person hand and held items (through Minecraft's own first-person renderer), custom geometry drawn through vertex consumers, particles (quads, and other particle groups as stand-in entities), block light, the interface layer. Details and how to check a mod against them: [capture.md](capture.md). Anything a mod draws past that (its own pipelines, direct GPU calls, cached buffers) is not captured.
- A translator adds to that: it adjusts what is captured (hooks, looks, visibility) or takes things over and submits them itself (models, rigs, lights, weather, views; in v2 also particle effects, dynamic textures and screen buffers; in v3 cloth). It never changes the target mod's behaviour beyond skipping its drawing while the renderer shows.
- The renderer is a separate, closed program. Translators cannot extend it with code, shaders or materials; they choose among fixed materials and set parameters.

## Channels, claims and priority

- Captured content comes in channels: `ENTITIES`, `BLOCK_ENTITIES`, `CUSTOM_GEOMETRY`, `PARTICLES`. A translator can switch a channel off, or claim parts of it by type id, by mod, by drawing class prefix, or by render type name.
- Claimed content is no longer captured. The translator must show it (or deliberately leave parts to capture by claiming narrowly).
- When several translators claim the same thing, the highest `priority` wins (equal: the first registered); the conflict is logged (`event=conflict`).
- When a translator is switched off, inactive (API too old) or paused after an error, its claims do not count: TMCGI captures that content again, so the picture never loses it.

## Versions

- **API version** (the API protocol): v1, v2, … (`TmcgiApi.VERSION`). It goes up when the API gains something. The public API stays backward compatible: nothing is removed, renamed or changes meaning; interfaces translators implement only get default methods; enums only get new constants (do not assume you know them all).
- **Ranges on both sides.** TMCGI provides a range of API versions (`TmcgiApi.SUPPORTED`, at run time `registrar.supportedApi()`): from the oldest it still supports to its current one — today `v1` to `v3`. A translator declares the range it works with when it registers: `"vN+"` (open: vN and later) or `"vN-vM"` (closed). TMCGI activates the translator when the two ranges overlap. Otherwise it stays registered but inactive: state `inactive` (TMCGI is older than the translator needs) or `outdated` (TMCGI no longer provides the versions the translator was made for); its claims then do not count and TMCGI captures that content itself.
- **Required**: a translator declares its range (`registrar.translator(id, "v3+")`) and states it for players ("Requires TMCGI API v3+"). It does not declare TMCGI x.x.x versions. Prefer an open range (`vN+`): with backward compatibility it keeps working on every later TMCGI; close it only for a known reason.
- **Recommended: new translators start at v3** (`"v3+"`). It is what current TMCGI provides and what this skill is written for; a v3 primitive (glass, cloth, effect reach, smoke, soft edges) needs it, a v2 one (effect, dynamic texture, screen buffer) at least v2. Go lower only when the user asks for older TMCGI and nothing newer than the declared version is used.
- **Skills** carry the API version they were written for (this one: skill version v3, for API v3).
- The Bridge and the renderer have their own x.x.x versions and only work with their matching counterpart; that is not a translator's concern.

## Licences

- TMCGI Bridge, its API and the example translators: MIT.
- Translators may use any licence.
- The TMCGI renderer is proprietary (all rights reserved) and not part of this repository. Do not decompile, patch or redistribute it.

## Conventions

### Required
1. Only `dev.leon.tmcgiue.api`. No other TMCGI classes.
2. Declare the API version (above).
3. TMCGI and the target mod are soft dependencies (`suggests`).
4. Mixins and early code touch only Minecraft and the target mod; API classes only after the `tmcgi` entry point is called.
5. Skip the target mod's drawing only while `active()` and `rendererShowing()`, for things whose claimant is you or nobody.
6. Errors go to `reportError`; nothing propagates into the target mod or Minecraft.
7. Clean up on world/dimension change and when things go away.

### Recommended
1. **Avoid mixins into TMCGI Bridge.** Hook the target mod or Minecraft. Bridge internals change between versions and ports; a mixin into them breaks silently. If the API lacks something, report it (an issue on the Bridge repository) instead of patching.
2. **Recognise by kind, not by name.** Match superclasses, library base classes, render types and drawing patterns, not the target mod's class names. One rule then covers every mod using the same library or pattern.
3. **Least change.** No translation > hook > look > takeover. TMCGI's capture is the safety net.
4. **One translator per target mod** (or per library), named `<target>_tmcgi`, translator id `<target>_tmcgi:<what>`, log prefix `[<Target>-TMCGI]`.
5. **Hook where data is built, not drawn**: once per change instead of once per frame.
6. **Batch**: few models, few textures per model, merged by area (a 16³ section is a good unit); hide far things (`maxDistance`).
7. **Be observable**: one log line per fallback reason, hook hit counters, a clear message when the target mod version is not supported.
8. **Read the target mod's settings** that change what it shows (toggles, transparency) and follow them.
9. **No per-frame allocation** in hooks and frame tasks.
10. **Document requirements** in the README: TMCGI API version, target mod versions tested, Minecraft version, what is and is not translated.
