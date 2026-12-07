# Example translators

Three working translators in the repository, each showing a different part of the API. Read the one closest to your triage table before writing code.

All examples: https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples

## Litematica — submitting geometry the Bridge never sees

https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/litematica-tmcgi

**Problem (triage):** Litematica's schematic projection (ghost blocks) and its selection boxes are drawn through its own buffers. `/tmcgi missed` lists them as suspect direct draws; TMCGI captures none of it. Verdict: Translate. Nothing to claim (TMCGI never had it).

**What it shows:**
- **Hooking the build, not the draw.** `@Pseudo` mixins with string targets on Litematica's chunk builder (`rebuildChunk`, head and tail) bracket one 16³ section rebuild; mixins on its `renderBlock` / `renderFluid` see each block Litematica decided to show (already filtered by its display mode). No Litematica jar on the compile classpath (`@Coerce Object` for its types).
- **Every return path.** The rebuild returns early when its task was cancelled; publishing at that return would wipe the section. It checks the task state first.
- **Worker thread → render thread.** Blocks are collected on Litematica's worker, published per section; the translator turns changed sections into models within a 4 ms budget per tick.
- **Models per section and tint**, `Material.GUIDE` with Litematica's ghost alpha, faces between neighbouring projected blocks culled, already-published neighbours rebuilt when a section is published.
- **Lines**: selection and placement boxes as `Mesh.box` line models (`SelectionOutlines`), mirrored even while Litematica's own overlay is hidden.
- **Reading the target's settings** by reflection (visibility toggle, translucency), with a safe default and one warning.
- **Lifetime**: sections leaving range and world reloads remove their models.

Files: `LitematicaTranslator` (entry point, per-tick building), `SchematicSections` (collector fed by mixins; no API classes), `SelectionOutlines`, `mixin/`.

## GeckoLib — rigs instead of re-sent meshes

https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/geckolib-tmcgi

**Problem (triage):** GeckoLib entities are captured as custom geometry, re-sent every frame with animation baked into vertex positions: costly, and features like glow layers are lost. Verdict: Translate with rigs; one translator for the library covers every mod built on it.

**What it shows:**
- **A library translator**: it targets `geckolib`, not a specific mod; any GeckoLib entity becomes a rig.
- **Rig per model, instance per entity**: bones and their cube meshes sent once (`Rig`), each frame only bone matrices (`RigInstance.poseModel` from GeckoLib's own pose stack) and `commit()`.
- **Mixins on the library's render path** (`RenderPassInfo.captureModelRenderPose` at RETURN, `CuboidGeoBone.render` at HEAD) to read bone matrices and skip GeckoLib's cubes for handled entities.
- **Skipping drawing correctly without claiming**: it claims nothing, so held items, armour, name tags and fire stay captured by TMCGI. It skips GeckoLib's cubes only for entities it shows, only while `active()` and `rendererShowing()`, and leaves an entity type alone when another translator is its claimant.
- **Recognising by kind**: any `TextureLayerGeoLayer` drawn with the `eyes` render type on the same texture is treated as a glow mask (rig layer 1, emissive), whichever mod it is in. A layer drawn another way makes that renderer fall back to TMCGI's capture, with one log line giving the reason.

Files: `GeckoLibTranslator` (entry point; no GeckoLib classes), `GeckoRigs` (rigs, instances, fallback decisions), `mixin/`.

## API test fixture — one minimal use of every primitive

https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/lamp-housing-test

A test translator, not an adaptation: client commands (`/tmcgitest ...`) that exercise each primitive in isolation. Use it as a cookbook of short, correct calls:

| Command group | Shows |
|---|---|
| `part`, `visibility` | `hookParts` on a selected entity; `entityVisibility` / `blockEntityVisibility` modes |
| `blockcolor` | `blockLightColor` |
| `light` | point light attached to the player; spot and area lights |
| `mesh` | quads with corner colours and line borders (`GUIDE`, `OPAQUE`), lines through walls, `Surface` from constants (`pbr`) and from PNG bytes made in code (`pbrmaps`), `Model.transform` rotation and scale (`spin`) |
| `weather` | a `WeatherProvider` for rain, snow, fog, clouds, wind, dust; `lightning` |
| `view` | an extra view drawn on the HUD; `ViewFilter` hide/only by entity, layer and model |
| `rig` | a small rig with bones, hidden bones and removal |
| `look` | `fluidLook` and `blockLook` variants |

API v2 commands (each with its own translator declared `"v2+"`, inactive on a v1 TMCGI):

| Command | Shows |
|---|---|
| `/tmcgieffect sparks\|fire\|smoke\|magic\|boom\|torch\|flipbook\|bounce\|rain\|trail` (`trigger`, `off`, `on`, `clear`) | `Effect`: emitters, init and update modules, additive and translucent sprites, curves, flipbooks, collision, a ribbon and world-space particles following the player, effect lights (`EffectDemo`) |
| `/tmcgiscreen place\|remove` | `DynamicTexture` on a glowing model quad: a clock redrawn each second, a bar and a wave redrawn each frame, only changed pixels written (`ScreenDemo`) |
| `/tmcgithermal mask\|seen\|depth\|off` | `ScreenBuffer`: a mask of living things through walls or only where seen, and the depth as grey, drawn in the HUD over the renderer's picture (`ScreenBufferDemo`) |

Also `/tmcgilamp place|shadow|open|move|hide|show|clear`: a lamp housing (a model with a light attached via `attachToModel`; the housing casts no shadow unless forced).

Files: `LampTest` (entry point, lamp housing commands), `ApiTests` (`/tmcgitest` commands), `RigFixture`, `ParticleTest` (`hookParticles`), `EffectDemo`, `ScreenDemo`, `ScreenBufferDemo` (API v2), `MonitorHud` (draws the view's texture and the screen buffer).
