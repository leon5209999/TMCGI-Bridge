# Port status — Minecraft 1.21.11

Stage: 5/6 Test (short list: macOS tested by the maintainer on 2026-12-28, no fault, no result per item; Windows covered by 1.20.1 and 26.3)
Release status: PREVIEW ONLY
Release standard: the maintainer decided on 2026-12-28 that a short list (about 16 checks on macOS and those of this version's own code) takes the place of testing every row of CHECKLIST.md before a release. Windows is not tested version by version: 7 checks on 1.20.1 (GLFW) and on 26.3 (SDL) stand for all, because the only code of a port for Windows alone reads the window's handle and finds the renderer's program; the shared memory is in common/. The rows' own test columns stay as they are.
State on 2026-12-28: build 68eee1db… (handshake 0.3.3, API v4) installed on macOS. macOS: a short list passed on 2026-12-27 (build e737d7b8…); tested again by the maintainer on 2026-12-28 with this build: no fault. The log of that session (06:00, about 15 seconds in the world) has no error of the Bridge. Translators: not tested on this Minecraft, and not required for a release (maintainer, 2026-12-28): the API is in common/, and `Translators.java` is the same file as in the 26.3 port, where translators run without errors. Windows: not installed. No feature of the main Bridge for 26.4.1 found missing (texts, classes, frames and settings compared by script). Where the lines below say otherwise about runs, this line is the newer one.
Source since that build (2026-12-28): the setup wizard, the licence page and their texts moved from this folder to common/, and a port can name its porter on the wizard's first page (`port.properties`; this port names nobody). Compared file by file, the jar built from it (abf2e693…) differs from the one above in the wizard's page and its two text files only. It was not run in the game yet.
Build: tmcgi-ue-bridge-mc1.21.11-Beta0.3.3.jar, sha256 e737d7b8…, 2026-12-27 (handshake 0.3.3, API v4; built in the Debian VM for Fabric Loader 0.19.3 or newer and Fabric API 0.141.7+1.21.11; installed on macOS 2026-12-27 with `renderer.path` set to the renderer of 26.4.1). New in it: the particles of blocks and items send a picture for each sprite (`SpriteIndex`), not the whole atlas. Needs the renderer Beta0.3.3.
Main Bridge source: the maintainer's tree at Beta0.3.3, 2026-12-27 (Minecraft 26.4.1, handshake 0.3.3, API v4). Made from the 26.2 port; windows and fullscreen from the 1.21.1 port.
Checklist: CHECKLIST.md — 460 rows; audit 453/460 (done 421, done differently 25, limitation 7, gap 0, not run 7); tested macOS 0/460, Windows 0/460

## Blocking official release
- Windows: not run.
- macOS: the short list below passed; the 460 rows of CHECKLIST.md were not gone through one by one (their test columns still say not run).

Sodium and Distant Horizons for 1.21.11 were not checked. They do not block a release (maintainer, 2026-12-26).

## Traits (stage 1)
| Trait | Value | Evidence |
|---|---|---|
| Capture model | submit | `SubmitNodeCollector`, one shared `SubmitNodeStorage`; `submitModelPart`, `submitBlock` and `submitBlockModel` are kinds of their own |
| Run-time names | intermediary | no name of a class, method or field is compared or read by reflection; 22 access widener entries |
| Java | 21 | Minecraft's version file |
| Resource ids | `Identifier` | |
| Partial tick | `DeltaTracker`, frozen while paused | |
| Drawing API / drop point | blaze3d's `RenderPass`, an interface; OpenGL only | `CommandEncoderMixin` (`GlCommandEncoder`), `RenderPassMixin` (`GlRenderPass`) |
| Enchantment glint | an argument of `submitModelPart` and the item's foil; a model of its own over armour and shields | `EquipmentLayerRenderer`, `BannerRenderer` |
| Block models, tints, fluids | `BlockStateModel` with FRAPI, `BlockColor` (one provider for all tint indices), `FluidRenderHandler` | |
| Particles | `QuadParticleRenderState`, emptied inside `LevelRenderer.renderLevel` | |
| Window | GLFW (LWJGL 3.3.3) | |
| Borderless fullscreen | none: the port's own | `BorderlessWindowMixin` |
| Text input area | none | |

## Features (stages 3–4)
No gap. Done differently, all with a `1.21.11 PORT` comment or a class comment:
- **Capture of entities**: a class that implements `SubmitNodeCollector` (26.x: a `Proxy`, which goes by method names; porting skill, lesson 34).
- **Particles**: extracted again for the capture and reset afterwards (lesson 35).
- **Items**: 1.21.11 draws every item that is not a block with a translucent render type; see-through is decided per sprite (lesson 29).
- **Dying dragon's rays**: the second drawing, which writes depth only, is left out (lesson 31).
- **Vignette**: `RenderPipelinesMixin` keeps the alpha of the interface's picture, which 1.21.11's vignette sets to zero.
- **Window**: choosing the renderer's window puts Minecraft into borderless fullscreen; Minecraft's own window gets 1.21.11's exclusive one back.

## API wiring (stage 4)
Every registry method and frame type is used as often as in the main Bridge (counted by script), but for `BLOCK_LIGHT`, which is not sent.

## Names and compatibility (stage 4)
- The finished jar loaded by Fabric Loader 0.20.1 outside the game with the original client jar: 336 classes, 0 failures (338 for the build e737d7b8…, with the instance's own libraries); the mixins of all 24 target classes applied. This found one wrong argument list (`BlockEntityRenderDispatcherMixin`, lesson 36), fixed in this build.
- 8 biome tags and the glass tags found in 1.21.11 or its Fabric API.
- No constant, default, saved setting or text differs from the main Bridge (compared by script).
- Saved chunks: the layout from data version 2529 on.

## Tests (stage 5)
- 2026-12-27, build e737d7b8…, macOS, Fabric Loader 0.20.1, Fabric API 0.141.7: the maintainer went through a short list and found no fault: start and picture; blocks, glass, water, lava, placing and breaking; entities (skins, capes, mobs, armour trims, enchantment glint, leashes); held items (hand, tools, glass, maps); particles (torches, campfires, explosions); interface (inventory, chat, the TMCGI pages) in both window modes; signs, chests, beacons, rain, the Nether and the End, far terrain. The log has no error of the Bridge.
- Not run: Windows, translators, the rows of CHECKLIST.md one by one.

## Limitations (not in this Minecraft)
- No block light tint of the dimension: `BLOCK_LIGHT` is not sent.
- No text input area for input methods, as on 1.21.1.
- OpenGL only: no notice about the graphics backend.
- 26.4's run-time textures and atlases (3 rows): 1.21.11 has none. Nothing is missing for the player.

## Release decision (stage 6)
Not reached.
