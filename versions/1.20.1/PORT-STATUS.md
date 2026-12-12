# Port status — Minecraft 1.20.1

Stage: 4/6 Audit (API v4 and scene queries added and audited 2026-12-11: no gap; nothing of them tested in game)
Release status: PREVIEW ONLY
Build: none yet for Beta0.3.1 (handshake 0.3.1, renderer 0.3.1 up to before 0.3.2; API v4): compiled and unit tests passed 2026-12-11, no jar installed. Last installed: tmcgi-ue-bridge-mc1.20.1-Beta0.3.0-patch2.jar (macOS sha256 f45567b9…, Windows d85fdd67…), API v3.
Main Bridge source: the maintainer's tree, 2026-12-11 (Minecraft 26.3, Beta0.3.1, handshake 0.3.1, API v4), ahead of GitHub's ca4b979. To do once it is published: compare with `main` and record its commit.
Checklist: CHECKLIST.md — 414 rows; audit 414/414 (done 376, done differently 33, limitation 5, gap 0); tested macOS 0/414, Windows 0/414. On the 0.3.0-patch2 build 12 rows had passed on macOS; results do not carry over to a new build.

## Blocking official release
- Untested: Minecraft window (shared frame) mode and switching modes; held items and blocks; enchantment glint (armour); fog in each biome kind; tinted blocks after the tint fix; pause with moving entities, hand and particles after the partial tick fix; `/tmcgi inspect` call list; Sodium 0.5 with the terrain drop; translators on this port; models that change by place with Create casings and with Continuity on Sodium + Indium (Continuity on Fabric's own renderer passed, below).
- Windows: started, connected and the settings buttons checked; everything else not run there (Minecraft window mode with JNA shared memory and frame sharing never run).
- API v4 (V2 forms, attachments, scene queries): compiled and covered by unit tests of the shared code only; never run in game on this Minecraft.
- CHECKLIST.md (414 rows): test every row on macOS and Windows (stage 5); none run on Beta0.3.1 yet.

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
| Every row of CHECKLIST.md | not built | not built |

## Limitations (not in this Minecraft)
See "Features".

## Release decision (stage 6)
Not reached. Current verdict: PREVIEW ONLY.
