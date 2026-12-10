---
name: tmcgi-translator
metadata:
  tmcgi-api: v3
description: (TMCGI API v3; every Minecraft version TMCGI Bridge is made for) Write a TMCGI translator — a small Fabric mod that makes another Minecraft mod's visuals (entities, machines, particle effects, lights, fluids, weather, outlines, in-world screens and displays, picture-in-picture views, thermal or night vision overlays, glass parts, capes, flags and other cloth) show correctly in the TMCGI Unreal Engine renderer, using only TMCGI's public API. Use when asked to adapt, support, port or fix a mod "for TMCGI", or when something a mod draws is missing or wrong in the TMCGI renderer.
---

# TMCGI translator

> **Skill version v3 — written for TMCGI API protocol v3.** Check the running TMCGI's API (`/tmcgi inspect` writes `tmcgi_api_version` and `tmcgi_api_supported`, or `TmcgiApi.VERSION` in the source). If it is newer than v3, this skill may not know the newest primitives — read the API's Javadoc for what was added; everything written here still holds, as the API is backward compatible.
>
> **New in API v2** (all marked `@since API v2` in the Javadoc): particle effects simulated on the renderer's GPU (`Translator.effect`, `Effect`), textures whose pixels the translator writes (`Translator.dynamicTexture`, `DynamicTexture`: screens, monitors, displays), and buffers of the renderer's main picture, its depth or a mask of chosen objects (`Translator.screenBuffer`, `ScreenBuffer`: thermal vision, scanners). The Bridge's own capture also improved: particles with a texture of their own and particles that are not quads are now captured (see [reference/capture.md](reference/capture.md)).
>
> **New in API v3** (`@since API v3`): for effects, the culling box (`Effect.reach`), the renderer's realistic smoke flipbook (`Effect.SMOKE` for `sprite`) and soft edges (`Emitter.softEdge`); glass as the blocks' on models, rig layers and captured parts (`Material.GLASS`, `Model.glassThickness`, `CapturedPart.glass`); cloth simulated by the renderer (`Translator.cloth`, `Cloth`, `ClothMesh`: capes, flags, banners, curtains); `Translator.texture` also takes a texture Minecraft loaded without a file (a downloaded cape or skin). New translators declare `"v3+"` (hard rule 2).

TMCGI shows Minecraft through an Unreal Engine renderer. The TMCGI Bridge mod captures what Minecraft draws and sends it to the renderer. Most mods work without help; some draw in ways the Bridge cannot capture, or capture badly. A **translator** is a separate Fabric mod that fills that gap through the Bridge's public API (`dev.leon.tmcgiue.api`). It never changes the target mod or TMCGI.

**One skill for every Minecraft version.** TMCGI Bridge is made for many Minecraft versions: the main Bridge for Minecraft's newest release, and ports for older ones, with more to come. The API is the same code in all of them, so everything this skill says about the API holds everywhere. Minecraft itself differs, and so does what the Bridge captures by itself: this skill describes those differences as **traits** of a version (capture model, run-time names, Java, resource ids, partial tick, drawing API, port limits), not as rules per version number. **Before step 1, work out the traits of each Minecraft version the translator is for, with [reference/versions.md](reference/versions.md).** Where a page shows Minecraft code or capture paths, it says which trait they depend on.

- Bridge source (MIT): https://github.com/leon5209999/TMCGI-Bridge
- API package: https://github.com/leon5209999/TMCGI-Bridge/tree/main/common/src/main/java/dev/leon/tmcgiue/api — the Javadoc there is the source of truth for every signature. This skill explains *when* and *why*; read the Javadoc for *exactly how*.
- Example translators: https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples
- The renderer is closed source. You cannot change it, add shaders or materials to it, or read its code. Everything goes through the API.

## Hard rules

1. **Only the `api` package.** Never import other TMCGI classes (`dev.leon.tmcgiue.core`, `dev.leon.tmcgiue.*`): they change between versions and Minecraft ports.
2. **Declare the API version range — `"v3+"` for a new translator.** Register with `registrar.translator(id, "v3+")` — the range of API versions the translator works with: `"vN+"` (vN and every later version; the normal choice, as the API is backward compatible) or `"vN-vM"` (only vN to vM, when you know it must not run on later ones). TMCGI checks the range against the versions it provides and leaves the translator inactive when they do not overlap. **Start every new translator at v3** (`"v3+"`): this skill is written for v3, v3 is what current TMCGI provides, and any v3 primitive (`Effect.reach`, `Effect.SMOKE`, `Emitter.softEdge`, `Material.GLASS`, `Model.glassThickness`, `CapturedPart.glass`, `cloth`) needs it — a translator declared lower that calls one fails with a `LinkageError` on an older TMCGI. Declare a lower range only when the user asks for support of older TMCGI, and then use no primitive newer than it: `"v2+"` allows effects, dynamic textures and screen buffers, `"v1+"` none of these. Write the same range for players in `fabric.mod.json`'s description and the README ("Requires TMCGI API v3+"). Do not declare TMCGI x.x.x versions.
3. **Soft dependency.** TMCGI goes in `suggests`, never `depends`. The translator must load and do nothing when TMCGI (or the target mod) is absent.
4. **Layering.** Mixins and anything that runs before the `tmcgi` entry point touch only Minecraft and the target mod. API classes are used only after TMCGI has called the entry point.
5. **Do not cancel what you do not own.** Skip the target mod's own drawing only while `translator.active()` and `translator.rendererShowing()` are both true, and only for things whose claimant (`translator.claimant(channel, id)`) is this translator or nobody. Otherwise a translator of higher priority, a paused or switched-off translator, or Minecraft's own picture (used whenever the renderer is not connected) loses it.
6. **Fail loud, fall back quietly.** Every case the translator leaves to TMCGI's own capture gets one grep-able log line with the reason. Catch errors and pass them to `translator.reportError(e)` — TMCGI then pauses the translator and captures its content again.
7. **Prefer not to translate.** TMCGI's automatic capture is the fallback; a translator is an enhancement. Do the least that fixes the picture (a hook before a takeover, a look before a model).
8. **Check before you estimate.** Never judge how much work a mod needs from its feature list. First trace each visible thing's drawing code to where it ends and compare it with the Bridge's capture paths ([reference/capture.md](reference/capture.md), confirmed in the Bridge's source and with `/tmcgi missed` / `/tmcgi inspect`). Only content that leaves those paths needs translating.
9. **Avoid mixins into TMCGI Bridge** (recommended, not required). Hook the target mod or Minecraft, not TMCGI. If the API lacks something, report it rather than patching TMCGI.

## The process

Work through the steps in order. Each step has an input and a written output; the next step starts from that output. Read the step's file before doing it.

| Step | File | Input | Output |
|---|---|---|---|
| 1. Triage | [steps/1-triage.md](steps/1-triage.md) | The target mod (jar, docs), the Minecraft version(s), and a game with TMCGI + the mod for each | **Triage table**: every visible thing → no translation / adjust / look / translate / impossible, with the API to use (one verdict per Minecraft version) |
| 2. Investigate | [steps/2-investigate.md](steps/2-investigate.md) | The "translate" rows | Per row: how the mod draws it, and the hook point (class, method, every return path) |
| 3. Scaffold | [steps/3-scaffold.md](steps/3-scaffold.md) | Hook points | A building translator project that registers and logs |
| 4. Implement | [steps/4-implement.md](steps/4-implement.md) | Triage table + hook points | Code, one triage row at a time |
| 5. Verify | [steps/5-verify.md](steps/5-verify.md) | The built translator in game | Passed checklist and a report for the user |

Do not skip step 1, and do not estimate difficulty before it. Most failed adaptations translate things TMCGI already shows, or miss the things it does not. Step 1 starts by checking what the Bridge captures by itself ([reference/capture.md](reference/capture.md)) against the Bridge's source: entities, block entities, first-person hands and held items, custom geometry, particles and blocks of any mod are usually captured with no translator.

## Reference (read when a step points to it)

- [reference/versions.md](reference/versions.md) — the Minecraft versions TMCGI supports, what differs between them for a translator, and how to build one translator for several. **Read first.**
- [reference/capture.md](reference/capture.md) — what the Bridge captures by itself on each Minecraft version, what it cannot, and how to check a mod against it. **Read before any estimate.**
- [reference/design.md](reference/design.md) — how TMCGI and translators fit together, and the adaptation conventions.
- [reference/api-guide.md](reference/api-guide.md) — every primitive (v1 to v3): when to use it, cost, limits, a minimal snippet, link to its source.
- [reference/renderer.md](reference/renderer.md) — what each primitive becomes in the renderer, and what the renderer cannot do.
- [reference/diagnostics.md](reference/diagnostics.md) — `/tmcgi inspect`, `/tmcgi missed`, `/tmcgi translators`, log lines, `javap`.
- [reference/pitfalls.md](reference/pitfalls.md) — mistakes real translators made.
- [reference/examples.md](reference/examples.md) — the five example translators, what each shows.

## Working without seeing the screen

You usually cannot see the renderer's picture. Rely on machine-readable feedback: the JSON from `/tmcgi inspect` and `/tmcgi missed` (written to `<game dir>/tmcgi/latest-*.json`), the translator status line from `/tmcgi translators`, and `[TMCGI API] event=...` log lines. When something can only be judged by eye (colour, glow, shape), say exactly what the user should look at and what correct looks like, then ask.
