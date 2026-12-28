# Port status — Minecraft 1.21.1

Stage: 5/6 Test (short list: macOS tested by the maintainer on 2026-12-28, no fault, no result per item; Windows covered by 1.20.1 and 26.3)
Release status: PREVIEW ONLY
Release standard: the maintainer decided on 2026-12-28 that a short list (about 16 checks on macOS and those of this version's own code) takes the place of testing every row of CHECKLIST.md before a release. Windows is not tested version by version: 7 checks on 1.20.1 (GLFW) and on 26.3 (SDL) stand for all, because the only code of a port for Windows alone reads the window's handle and finds the renderer's program; the shared memory is in common/. The rows' own test columns stay as they are.
State on 2026-12-28: build 271c4d2e… (handshake 0.3.3, API v4) installed on macOS. macOS: a short list passed on 2026-12-26 but for two faults, of which one was fixed and one was no fault of the port; tested again by the maintainer on 2026-12-28 with this build: no fault. The log of that session (about a minute in the world, the renderer's window, blocks broken, an armadillo summoned) has no error of the Bridge; it shows no change of dimension or window mode. Translators: not tested on this Minecraft, and not required for a release (maintainer, 2026-12-28): the API is in common/, and `Translators.java` is the same file as in the 1.20.1 port, where translators run without errors. Windows: not installed. No feature of the main Bridge for 26.4.1 found missing (texts, classes, frames and settings compared by script). Where the lines below say otherwise about runs, this line is the newer one.
Source since that build (2026-12-28): the setup wizard, the licence page and their texts moved from this folder to common/, and a port can name its porter on the wizard's first page (`port.properties`; this port names nobody). Compared file by file, the jar built from it (722974e4…) differs from the one above in the wizard's page and its two text files only. It was not run in the game yet.
Build: tmcgi-ue-bridge-mc1.21.1-Beta0.3.3.jar, sha256 7545cad3…, 2026-12-26 (handshake 0.3.3, API v4; installed on macOS 2026-12-26, not started yet; the build before it, e3710d8f…, was run there, no errors of the Bridge in the log). New in it: the enchantment glint of worn armour, which this Minecraft draws as the armour a second time, is a flag of the armour (`EntityRecords.markModel`, porting skill, lesson 32); before, by the code, an opaque dark shell over it. Not looked at in game yet. New in it: the background of the end poem in the Unreal window mode (`WinScreenMixin`, confirmed in game by the maintainer, macOS). New in the build before it: the two gaps of the audit (see below). New in it: Terrain preloading waits until no worldgen thread is working on a chunk before it saves it (porting skill, lesson 28). Items are see-through only where their texture is (porting skill, lesson 29): no more pane of glass around held items. Built with Loom 1.20.2 and Gradle 9.9.4; Needs the renderer Beta0.3.3. New in this build: leashes and the fishing line (`core.Strips`, lesson 27 of the porting skill); not tested in game.
Main Bridge source: the maintainer's tree, 2026-12-26 (Minecraft 26.4.1, Beta0.3.3, handshake 0.3.3, API v4). The code was made from the 1.20.1 port of the same day.
Checklist: CHECKLIST.md — 449 rows; audit 446/449 (done 401, done differently 40, limitation 5, gap 0; not checked 3); tested macOS 0/449, Windows 0/449. The script's own comparison: every settings key, text, command, class, mixin, frame and API call is found in the port, except `option.ueWindow.needsBorderless` (not needed: the port makes its own borderless fullscreen, as on 1.20.1) and `BLOCK_LIGHT` (limitation below).

## Blocking official release
- First start (macOS, 2026-12-26, build 8d897acf…): the game started, connected to the renderer, made a world, showed frames and restarted the renderer after changes of settings. It then ended by itself two seconds after terrain preloading began (a chunk was saved while a worldgen thread wrote into it). Fixed: the next build (dcdf7884…) made 2029 chunks with 0 failures.
- Second session (macOS, 2026-12-26, build dcdf7884…): the maintainer went through a short list (preloading, leashes, fishing line, name tags, flames, the hand, particles, menus, settings, blocks, lights, weather, dimensions, window modes, resource packs) and found it fine but for two things: the pane of glass around held items (fixed in the build above; the maintainer confirmed in game that it is gone), and normal maps that were hard to see with one pack (no fault of the port found; not compared with another version yet).
- Entities, interface, settings and everything else: not checked row by row.
- Fixed after the audit: `ModelPart.skipDraw` (the glowing layers of the warden: confirmed in game by the maintainer on 2026-12-26, macOS, together with a renderer fix for their flicker; the body of a rolled up armadillo), and render types that write depth only (`dragon_rays_depth`, the rays of a dying ender dragon). The logs of that day show no armadillo and no ender dragon: those two are not proven in game.
- Audit of CHECKLIST.md: 446 of 449 rows; the 3 left are Sodium, Continuity and Distant Horizons.
- Look at first in game: name tags (not mirrored, right height), flames on entities, the hand, camera bobbing, particles, the TMCGI pages and their button in the Options screen, the picture with a menu open (this Minecraft blurs the background), the vignette, entities while paused, terrain preloading, fog by biome.
- Continuity on this port: not run.
- Windows: nothing run.

- Enchanted armour (helmet, chestplate, leggings and boots, some enchanted and some not): fixed after the audit, not looked at in game.

## Not checked, does not block a release
Sodium and Distant Horizons are not required targets (maintainer, 2026-12-26).
- Sodium for 1.21.1: the mixin that drops its terrain draws was written without that mod's jar; the class and method names, and that the method is static, are not checked. If the method is not static the game may fail to start with Sodium installed.
- Distant Horizons: not run.

## Traits (stage 1)
| Trait | Value | Evidence |
|---|---|---|
| Capture model | buffer | renderers take a `MultiBufferSource`; no `SubmitNodeCollector` |
| Run-time names | intermediary | Loom with `officialMojangMappings` |
| Java | 21 | the game's version file |
| Resource ids | `ResourceLocation`, private constructor | `fromNamespaceAndPath`, `parse` |
| Partial tick | `DeltaTracker` from `Minecraft.getTimer()`, frozen while paused | `javap` of `DeltaTracker$Timer` |
| Drawing API / drop point | `VertexBuffer.draw` / `drawWithShader` | `VertexBufferMixin`; `BufferUploader` goes through it |
| Block models | `BakedModel` + FRAPI; per place: `emitBlockQuads` into the port's own `RenderContext` | as 1.20.1 |
| Block tints | `BlockColor` providers | |
| Fluids | Fabric `FluidRenderHandler` | |
| Particles | per `ParticleRenderType`; `begin` takes the `Tesselator` and gives the buffer | |
| Camera rotation | looks along -z (1.20.1: +z) | `javap` of `Camera.setRotation` |
| Borderless fullscreen | none in the game: the port's own | `BorderlessWindowMixin` |
| Text input area | none | |

## Changed from the 1.20.1 port
- Vertices: `addVertex`, `setColor`…, no `endVertex` (`RecordingVertexConsumer`, `ParticleCapture`); model part colour as one int.
- Name tags: placed at the entity's `NAME_TAG` attachment plus half a block, x scale not negated (the camera's rotation is turned by 180 degrees in this version).
- `GameRendererMixin`, `GuiHudMixin`, `FrameRateHud`: `DeltaTracker` in place of the partial tick.
- Leashes are counted in `EntityRendererMixin` (any entity can be leashed); `MobRendererMixin` is gone.
- Terrain preloading: `ChunkResult`, the ticket level from `ChunkLevel.byStatus`, tick time in nanoseconds.
- Settings pages: `Screen.render` first, then the title; the button in the Options screen is a row under the grid, as on 26.3.
- Biome fog: Fabric convention tags v2, as the main Bridge.

## Tests
| Check | Result |
|---|---|
| Loom build | passed |
| Fabric Loader 0.20.1 + Fabric API 0.116.19 loads all 31 target classes of the mixins with this jar (classes only, the game is not started); every injected handler has its call | passed |
| Anything in game | not run |

## Limitations (not in this Minecraft)
- No block light tint of the dimension.
- No text input area for input methods; typing works on 1.20.1 the same way.
- Minecraft's vignette (and the world border warning) is not shown in the renderer's window mode, as on 1.20.1.

- Missing explosion particles were a fault of the renderer (groups of particles with the same atlas replaced each other); fixed there on 2026-12-26 and confirmed in game by the maintainer (macOS). The Bridge sends them as before.

## Release decision (stage 6)
Not reached.
