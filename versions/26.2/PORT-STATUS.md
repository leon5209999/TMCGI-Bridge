# Port status — Minecraft 26.2

Stage: 5/6 Test (short list: macOS tested by the maintainer on 2026-12-28, no fault, no result per item; Windows covered by 1.20.1 and 26.3)
Release status: PREVIEW ONLY
Release standard: the maintainer decided on 2026-12-28 that a short list (about 16 checks on macOS and those of this version's own code) takes the place of testing every row of CHECKLIST.md before a release. Windows is not tested version by version: 7 checks on 1.20.1 (GLFW) and on 26.3 (SDL) stand for all, because the only code of a port for Windows alone reads the window's handle and finds the renderer's program; the shared memory is in common/. The rows' own test columns stay as they are.
State on 2026-12-28: build f515bbed… (handshake 0.3.3, API v4) installed on macOS. macOS: starts, connects, shows the world; tested by the maintainer on 2026-12-28 with this build: no fault. The logs of that day (two short sessions, about half a minute in the world, Minecraft's window) have no error of the Bridge; they show no block broken and no change of dimension. Translators: not tested on this Minecraft, and not required for a release (maintainer, 2026-12-28): the API is in common/, and `Translators.java` is the same file as in the 26.3 port, where translators run without errors. Windows: not installed. No feature of the main Bridge for 26.4.1 found missing (texts, classes, frames and settings compared by script). Where the lines below say otherwise about runs, this line is the newer one.
Source since that build (2026-12-28): the setup wizard, the licence page and their texts moved from this folder to common/, and a port can name its porter on the wizard's first page (`port.properties`; this port names nobody). Compared file by file, the jar built from it (141a4565…) differs from the one above in the wizard's page and its two text files only. It was not run in the game yet.
Build: tmcgi-ue-bridge-mc26.2-Beta0.3.3.jar, sha256 33a0e74c… (section titles in the middle; before: 4b90b318…), 2026-12-26 (handshake 0.3.3, API v4; built in the Debian VM; installed on macOS 2026-12-26 with `renderer.path` set to the renderer of 26.4.1; the build before it was started and played). Needs the renderer Beta0.3.3.
Main Bridge source: the maintainer's tree at Beta0.3.3, 2026-12-26 (Minecraft 26.4.1, handshake 0.3.3, API v4). Made from the 26.3 port of the same day.
Checklist: CHECKLIST.md — 453 rows; audit 446/453 (done 423, done differently 20, limitation 3, gap 0, not run 7); tested macOS 0/453, Windows 0/453

## Blocking official release
- macOS: tested by the maintainer (see the state above), without a result per item. Windows: nothing run.
- Windows: the game's borderless fullscreen makes its picture one pixel shorter there (read in the code); the shared frame and the renderer's window size have to be checked with it.

Sodium and Distant Horizons for 26.2 were not checked (no jar at hand). They do not block a release (maintainer, 2026-12-26).

## Traits (stage 1)
| Trait | Value | Evidence |
|---|---|---|
| Capture model | submit | `SubmitNodeCollector`; `submitModel` has 10 arguments (26.3: 9), with the crumbling overlay |
| Run-time names | Mojang | nothing remapped |
| Java | 25 | Minecraft's version file |
| Resource ids | `Identifier` | |
| Partial tick | `DeltaTracker`, frozen while paused | |
| Drawing API / drop point | `com.mojang.blaze3d.systems.RenderPass`, a class (26.3: `renderpearl`'s interface) | `CommandEncoderMixin`, `RenderPassMixin` |
| Enchantment glint | a model of its own over armour, tridents and shields (26.3: in the model's render type, but for trimmed armour and patterned shields) | `RenderTypes.armorEntityGlint`, `entityGlint` |
| Block models, tints, fluids | `BlockStateModel`, `BlockTintSource`, `FluidModel` | |
| Particles | `QuadParticleRenderState` | |
| Window | GLFW 3.5 (26.3: SDL) | |
| Borderless fullscreen | the game's; the Exclusive Fullscreen setting counts from the next start of the game | `Window.exclusiveFullscreen` is final |
| Text input area | given to GLFW, not kept | `TextInputManagerMixin` keeps it |

## Features (stages 3–4)
No gap. Done differently, all with a `26.2 PORT` comment or a class comment:
- **Drop point**: `platform/NoRenderPass` stands in for the pass whose draws are dropped.
- **Glint**: the second drawing of a model becomes a flag of the parts under it (`EntityRecords.markModel` in the shared code, porting skill, lesson 32). Checked by `GlintTest` outside the game.
- **Window and input**: GLFW. The renderer's window is always an overlay, so the input that comes from it (key numbers of SDL, not converted) is not in use.
- **Fullscreen**: borderless is decided by what the game started with. After changing Exclusive Fullscreen the game has to be restarted, as Minecraft's own tooltip says.
- **Text display backgrounds** come as custom geometry and are recorded.

## API wiring (stage 4)
Every registry method and frame type is used as often as in the main Bridge (counted by script).

## Names and compatibility (stage 4)
- 8 biome tags and 2 block tags found in 26.2 or its Fabric API; the renderer's block names found in 26.2.
- 25 mixins: every target found, all applied by Fabric Loader 0.19.3 outside the game (329 classes loaded, 0 failures).
- Every string and every field read by name compared between 26.2 and 26.3.
- Saved chunks: the same layout as 26.3.

## Tests (stage 5)
- 2026-12-26, build 4b90b318…: starts, connects, the world is shown, the settings pages open. Found: section titles at the left (26.2's own OptionsList; TmcgiOptionsList draws them as 26.3 does, not looked at in the game yet).
- The rest of the test list: not run.

## Limitations (not in this Minecraft)
- 26.4's run-time textures and atlases (3 rows): 26.2 has none. Nothing is missing for the player.
- As on 26.3: an item of another mod that is drawn from a Fabric mesh shows only its vanilla quads.

## Release decision (stage 6)
Not reached.
