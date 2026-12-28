# Port status — Minecraft 1.20.1

Stage: 5/6 Test (short list: macOS: 1 of 5 confirmed, 4 left, Windows 0 of 7)
Release status: PREVIEW ONLY
Release standard: the maintainer decided on 2026-12-28 that a short list (about 16 checks on macOS and those of this version's own code) takes the place of testing every row of CHECKLIST.md before a release. Windows is not tested version by version: 7 checks on 1.20.1 (GLFW) and on 26.3 (SDL) stand for all, because the only code of a port for Windows alone reads the window's handle and finds the renderer's program; the shared memory is in common/. The rows' own test columns stay as they are.
State on 2026-12-28: build 23a3abd8… (handshake 0.3.3, API v4) installed on macOS and Windows. macOS: in regular use, with two translators on API v4 (no errors in the logs); last run 2026-12-28. The warden: confirmed in game by the maintainer (2026-12-28). Left: the glint of worn armour, pausing, both window modes, the licence page. Windows: one run of about two minutes on 2026-12-27, no fault. No feature of the main Bridge for 26.4.1 found missing (texts, classes, frames and settings compared by script). Where the lines below say otherwise about runs, this line is the newer one.
Source since that build (2026-12-28): the setup wizard, the licence page and their texts moved from this folder to common/, and a port can name its porter on the wizard's first page (`port.properties`; this port names nobody). Compared file by file, the jar built from it (569fb535…) differs from the one above in the wizard's page and its two text files only. It was not run in the game yet.
Build: tmcgi-ue-bridge-mc1.20.1-Beta0.3.3.jar, sha256 cabe63a3…, 2026-12-26 (handshake 0.3.3, API v4; compiled; installed on macOS 2026-12-26, not started yet; an earlier build, fd962d6f…, was run there: terrain preloading made 4099 chunks with 0 failures). New in it: the enchantment glint of worn armour, which this Minecraft draws as the armour a second time, is a flag of the armour (`EntityRecords.markModel`, porting skill, lesson 32); before, by the code, an opaque dark shell over it. Not looked at in game yet. New in it: the background of the end poem in the Unreal window mode (`WinScreenMixin`, not looked at in game yet). New in it: Terrain preloading waits until no worldgen thread is working on a chunk before it saves it (porting skill, lesson 28); without it the game could end by itself while preloading, as 1.21.1 did. Items are see-through only where their texture is (porting skill, lesson 29): no more pane of glass around held items. Needs the renderer Beta0.3.3. New, the same in both versions: a chunk is sent once the four beside it are there (SectionTracker), exposure and sun defaults (0.0 / 0.60 / 0.60 / 240 lux). New since 3cbbad24…: the table of save formats (SAVE_FORMAT 47, `LodManager`), synced from the main Bridge; a renderer built before 2026-12-26 ignores it with one warning in its log for each connection. Its protocol row is not in CHECKLIST.md yet: it comes with the next full sync. New in this build: leashes and the fishing line (`core.Strips`, lesson 27 of the porting skill); not tested in game.
Main Bridge source: GitHub `main` at Beta0.3.1-patch2, 2026-12-13 (Minecraft 26.3, handshake 0.3.1, API v4). Every change of the main Bridge since a23604e (Beta0.3.1) was compared with this port; nothing to sync.
Checklist: CHECKLIST.md — 437 rows; audit 437/437 (done 397, done differently 35, limitation 5, gap 0); tested macOS 0/437, Windows 0/437. Results of earlier builds do not carry over.

## Blocking official release
- Fixed 2026-12-26, confirmed in game by the maintainer on 2026-12-28: `ModelPart.skipDraw` (each glowing layer of the warden was drawn with every part of the model; found in the audit of 1.21.1).
- Confirmed in game by the maintainer on 2026-12-26 (macOS, build fd962d6f…): no pane of glass around held items, leashes, the fishing line, terrain preloading.
- Untested: Minecraft window (shared frame) mode and switching modes; held items and blocks; enchantment glint (armour, changed 2026-12-26: lesson 32); fog in each biome kind; tinted blocks after the tint fix; pause with moving entities, hand and particles after the partial tick fix; `/tmcgi inspect` call list; Sodium 0.5 with the terrain drop; translators on this port; models that change by place with Create casings and with Continuity on Sodium + Indium (Continuity on Fabric's own renderer passed, below).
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
| Maintainer's overall check, 2026-12-13: "no problem" (no results per row). Last run in the logs: 22:56–23:00 with the build before this one and the renderer Beta0.3.1-patch2, another mod and its translator (API v4) loaded, no error of the Bridge | no problem reported | not run |
| Every row of CHECKLIST.md | 0 of 437 recorded | 0 of 437 recorded |

## Limitations (not in this Minecraft)
See "Features".

## Release decision (stage 6)
Not reached. Current verdict: PREVIEW ONLY.
