# Port status — Minecraft 26.3

A former main Bridge: the main Bridge up to Beta0.3.3 was for Minecraft 26.3, and continues here as a port while the main Bridge moves to a newer Minecraft.

Stage: 5/6 Test (short list: macOS tested by the maintainer on 2026-12-28, no fault, no result per item; Windows 0 of 7)
Release status: PREVIEW ONLY
Release standard: the maintainer decided on 2026-12-28 that a short list (about 16 checks on macOS and those of this version's own code) takes the place of testing every row of CHECKLIST.md before a release. Windows is not tested version by version: 7 checks on 1.20.1 (GLFW) and on 26.3 (SDL) stand for all, because the only code of a port for Windows alone reads the window's handle and finds the renderer's program; the shared memory is in common/. The rows' own test columns stay as they are.
State on 2026-12-28: build 2d510121… (handshake 0.3.3, API v4) installed on macOS and Windows. macOS: in regular use; tested by the maintainer on 2026-12-28 with this build: no fault. The log of that session (06:00, about 5 seconds in the world) has no error of the Bridge, and its translators are active with errors=0. Windows: one run on 2026-12-28 with the build before this one, connected, no error. No feature of the main Bridge for 26.4.1 found missing (texts, classes, frames and settings compared by script). Where the lines below say otherwise about runs, this line is the newer one.
Source since that build (2026-12-28): the setup wizard, the licence page and their texts moved from this folder to common/, and a port can name its porter on the wizard's first page (`port.properties`; this port names nobody). Compared file by file, the jar built from it (2540770e…) differs from the one above in the wizard's page and its two text files only. It was not run in the game yet.
Build: tmcgi-ue-bridge-mc26.3-Beta0.3.3.jar, sha256 c9c59bb4…, 2026-12-26 (handshake 0.3.3, API v4; compiled; installed on macOS 2026-12-26 with the renderer of the same day, not run yet). New in it: the glint of enchanted armour with a trim and of enchanted shields with a pattern is a flag of the parts under it (`EntityRecords.markModel`, porting skill, lesson 32); not looked at in game. Needs the renderer Beta0.3.3. New since a160ff9d…: the table of save formats (SAVE_FORMAT 47, `LodManager`), synced from the main Bridge; a renderer built before 2026-12-26 ignores it with one warning in its log for each connection. New in this build: leashes and the fishing line (`core.Strips`, lesson 27 of the porting skill); not tested in game.
Main Bridge source: the maintainer's tree at Beta0.3.3, 2026-12-26 (Minecraft 26.3, handshake 0.3.3, API v4). Synced since: SAVE_FORMAT. Not in CHECKLIST.md yet: its protocol row comes with the next full sync, which rebuilds the list against the main Bridge for 26.4.1.
Checklist: CHECKLIST.md — 438 rows; audit 436/438 (done 436, gap 0, not run 2); tested macOS 0/438, Windows 0/438

## The move (2026-12-26)
The platform code and resources were copied unchanged; only the build files differ (their place in the repository, the project's name, the jar's name). Both projects were built from the same source and their jars compared: 330 files each, every class and resource the same. The only difference is the name of the licence file, which follows the jar's name. The jar of the main Bridge built that day is the same file as the Beta0.3.3 jar in use since 2026-12-21.

The checks of the shared code (the core tests, `commonJava17Check`) stay in the main project's build.

## Blocking official release
- CHECKLIST.md (438 rows): no row recorded as tested on macOS or Windows (stage 5). The main Bridge was used in game on 26.3 all along, but without results per row.
- Not audited: the current Distant Horizons and Create builds for 26.3 (stage 4, compatibility mods).

- Known gap, also in the main Bridge: the background of text displays (`submitTextBackground`) is not recorded.

## Traits (stage 1)
| Trait | Value | Evidence |
|---|---|---|
| Capture model | submit | `SubmitNodeCollector` |
| Run-time names | Mojang | no `mappings` line, nothing remapped |
| Java | 25 | Minecraft's version file |
| Resource ids | `Identifier` | |
| Partial tick | `DeltaTracker`, frozen while paused | |
| Drawing API / drop point | render passes, `FrontendRenderPass.draw*` | `FrontendRenderPassMixin` |
| Block models | `BlockStateModel` | |
| Block tints | `BlockTintSource` | |
| Fluids | `FluidModel` | |
| Particles | `QuadParticleRenderState` | |
| Borderless fullscreen | the game's | |
| Text input area | `TextInputManager` | |

## Port sheet (stage 1)
Every class is the main Bridge's own: *same*, all rows.

## Features (stages 3–4)
No gap and nothing done differently. No `26.3 PORT` comments yet: they come with the first sync after the main Bridge has moved on.

## API wiring (stage 4)
The same call sites as the main Bridge at Beta0.3.3.

## Names and compatibility (stage 4)
- Names: the renderer's string matches were made for this Minecraft.
- Sodium 0.9.4: covered by the render pass drop, no fix needed.

## Tests (stage 5)
None recorded on this build.

## Limitations (not in this Minecraft)
None known.

## Release decision (stage 6)
Not reached.
