# Port status — Minecraft 1.20.1

Stage: 4/6 Audit (synced with Beta0.3.1-patch2 and audited 2026-12-13: no gap; its checklist not run in game)
Release status: PREVIEW ONLY
Build: tmcgi-ue-bridge-mc1.20.1-Beta0.3.1-patch2.jar, sha256 810dbdb1…, 2026-12-13 (handshake 0.3.1, API v4; compiled, unit tests passed). The exposure settings need the renderer Beta0.3.1-patch2. Installed on macOS 2026-12-13, not run yet; nothing of 0.3.1 on Windows yet.
Main Bridge source: GitHub `main` at Beta0.3.1-patch2, 2026-12-13 (Minecraft 26.3, handshake 0.3.1, API v4). Every change of the main Bridge since a23604e (Beta0.3.1) was compared with this port; nothing to sync.
Checklist: CHECKLIST.md — 437 rows; audit 437/437 (done 397, done differently 35, limitation 5, gap 0); tested macOS 0/437, Windows 0/437. Results of earlier builds do not carry over.

## Blocking official release
- Untested: Minecraft window (shared frame) mode and switching modes; held items and blocks; enchantment glint (armour); fog in each biome kind; tinted blocks after the tint fix; pause with moving entities, hand and particles after the partial tick fix; `/tmcgi inspect` call list; Sodium 0.5 with the terrain drop; translators on this port; models that change by place with Create casings and with Continuity on Sodium + Indium (Continuity on Fabric's own renderer passed, below).
- Windows: started, connected and the settings buttons checked; everything else not run there (Minecraft window mode with JNA shared memory and frame sharing never run).
- API v4 (V2 forms, attachments, scene queries): compiled and covered by unit tests of the shared code only; never run in game on this Minecraft.
- CHECKLIST.md (437 rows): test every row on macOS and Windows (stage 5); none run on Beta0.3.1-patch2 yet. New there: the exposure view (the HUD left out behind it in both window modes, live preview, kept after a restart).

## Traits (stage 1)
| Trait | Value | Evidence |
|---|---|---|
| Capture model | buffer | no `SubmitNodeCollector`; renderers take a `MultiBufferSource` |
| Run-time names | intermediary | Loom with `officialMojangMappings` |
| Java | 17 | Minecraft 1.20.1 |
| Resource ids | `ResourceLocation` | |
| Partial tick | `getFrameTime()` keeps running while paused; `pausePartialTick` used then | `javap` of `Minecraft.getFrameTime` |
| Drawing API / drop point | `VertexBuffer.draw` / `drawWithShader` | `VertexBufferMixin` |
| Block models | `BakedModel` + FRAPI; per place: `emitBlockQuads` into the port's own `RenderContext` (no geometry key: taken per block, on the section threads) | `javap` of fabric-renderer-api-v1 3.2.2 |
| Block tints | `BlockColor` providers | `BlockColors` id mapper |
| Fluids | Fabric `FluidRenderHandler` | |
| Particles | per `ParticleRenderType`, `Particle.render` | |
| Borderless fullscreen | none in the game: the port's own | `BorderlessWindowMixin` |
| Text input area | none | |

## Features (stages 3–4)
All rows of the feature checklist are done or done differently, except:
- Limitation: no block light tint of the dimension (not in this Minecraft).
- Limitation: no text input area for input methods (not in this Minecraft); typing works.
- Limitation: Minecraft's vignette (and the world border warning) is not shown in the renderer's window mode (its blend would black out the interface readback).
- Not needed: graphics backend notice (OpenGL only), unfocused frame rate limit (not in this Minecraft).

## API wiring (stage 4)
API version from `common/` unchanged (v4). V2 forms and scene queries are shared code; the port gives them its partial tick, entity positions, body yaw, the two messages from the renderer and the two settings, as the main Bridge does (`ApiFrame`, `RendererMessages`, `TmcgiSettings`, `TmcgiTranslatorsScreen`). Every `TranslatorRegistry` method called by the main Bridge is called by the port; `Translators.java` is identical. `CUSTOM_GEOMETRY` prefixes match the entity's or block entity's renderer class (buffer model; described in the translator skill). `/tmcgi inspect` lists drawing calls (added 2026-12-09, untested).

## Names and compatibility (stage 4)
- Glint texture sent under the renderer's name; Fabric convention tags v1 names; renderer's string-matched block names all exist.
- Sodium 0.5.13: terrain drawn by its own GL call — dropped by `SodiumChunkRendererMixin` (untested in game). Its fast paths fall back for the Bridge's consumers.

## Tests (stage 5)
| Check | macOS | Windows |
|---|---|---|
| Start, connect, renderer window mode, borderless fullscreen | passed | not run |
| World, entities, particles, interface readback (one session) | passed | not run |
| Models that change by place: Continuity 3.0.0 default connected textures on glass (outline joined, no faces between blocks) | passed 2026-12-09 | not run |
| Start and connect (renderer next to the jar, renderer's own window) | passed | passed 2026-12-09 |
| Settings buttons that cycle (anti-aliasing, window mode and 12 more): stuck after one click, fixed 2026-12-09 (CycleButtons) | not run since fix | passed 2026-12-09 |
| Maintainer's overall check, 2026-12-13: "no problem" (no results per row). Last run in the logs: 22:56–23:00 with the build before this one and the renderer Beta0.3.1-patch2, MTR and its translator (API v4) loaded, no error of the Bridge | no problem reported | not run |
| Every row of CHECKLIST.md | 0 of 437 recorded | 0 of 437 recorded |

## Limitations (not in this Minecraft)
See "Features".

## Release decision (stage 6)
Not reached. Current verdict: PREVIEW ONLY.
