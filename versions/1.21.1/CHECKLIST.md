# Checklist — Minecraft 1.21.1 port

Built from: the maintainer's tree, 2026-12-26
Main Bridge: Minecraft 26.4.1, Beta0.3.3, handshake 0.3.3, API v4
Rows: 449. Built by the porting skill's rules (reference/checklist.md, section 2), by a script; the counts below were checked by hand.

Audit (stage 4): 446 of 449 rows, read in the code of both Bridges and in the bytecode of Minecraft 1.21.1 on 2026-12-26 — done 401, done differently 40, limitation 5, gap 0 (2 gaps found and fixed the same day); 3 rows (compatibility mods) not checked, their jars are needed. Rows whose code is the 1.20.1 port's keep that audit's wording after a comparison by script (texts, settings, defaults, constants, start arguments, frames, API calls, methods of every class) and a reading of all lines that differ.

Counts:
- lang en_us.json: 229 keys = 185 in 108 rows (kinds screen, button, option, chat, toast, perf, inspect, translators, hud) + 37 setting values (preset, quality, upscalerMode, fog, cloud, farMode, distance: sub-checks of their setting rows) + 7 section labels (`header.*`: checked with their screen)
- TmcgiSettings (keys it writes): 54 keys, 54 rows
- BridgeConfig (keys it writes; the other saved settings file): 14 keys, 14 rows (its 15th setProperty is store(key, value), which no code calls: no key of its own)
- Commands (/tmcgi): 3 subcommands, 3 rows
- Platform classes (outside api/core, mixin package counted under mixins): 70 classes, 70 rows
- Start arguments of the renderer (RendererLauncher): 12 arguments, 12 rows
- Mixins (tmcgi_ue_bridge.mixins.json): 23 mixins, 23 rows (the port has 38; the extra ones are mapped in the audit)
- Resource kinds the export reads: 15 kinds, 15 rows (each found in the main source: the class is in the Source column)
- Protocol (core.BridgeProtocol; UeInput for the window input frames): 47 frame types sent + 16 handled + 7 input frames handled = 70 rows (constants that are not frame types left out: EMPTY_AIR, EMPTY_BURIED, FLUID_TINT_INDEX, GRID, OVERLAY_FOCUSED, OVERLAY_MINIMIZED, OVERLAY_SHOWN, VERSION)
- API: TranslatorRegistry public members called by platform code: 26 public members, 22 called by platform code = 22 rows (not called by platform code: claimantId, translators, isActive, fail)
- API: the two forms (Translator methods): 10 with V2, 10 rows; 9 of them have an older form, 9 rows; the 23 others have no axes, rotation or length
- API channels and diagnostics: 4 channels + 3 diagnostics = 7 rows
- In game only (lessons, compatibility mods, window modes, pause, performance): 26 lessons + 6 others = 32 rows; every row is tested on each platform (macOS, Windows)

Columns: **Port: where** is what the script found in the port (a lead, not a verdict). **Audit** (stage 4): done / done differently / limitation / gap. **macOS**, **Windows** (stage 5): passed / failed / not run / limitation / not available here, with the jar hash and the date. Earlier test results (PORT-STATUS.md) were on other builds and do not carry over: every row starts "not run".

## Functions

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 1 | `button.open` "TMCGI Renderer Settings..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 2 | `screen.main` "TMCGI Renderer Settings" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 3 | `screen.render` "Render Settings" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 4 | `screen.weather` "Weather/Exposure Settings" | lang en_us | keys in both lang files | done — same keys and texts in en_us and zh_cn, used as by the main Bridge | not run | not run |
| 5 | `screen.unreal` "Unreal Engine/Bridge Settings" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 6 | `option.preset` "Global Preset" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 7 | `button.weather` "Weather/Exposure Settings..." | lang en_us | keys in both lang files | done — same keys and texts in en_us and zh_cn, used as by the main Bridge | not run | not run |
| 8 | `button.render` "Render Settings..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 9 | `button.unreal` "Unreal Engine/Bridge Settings..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 10 | `button.reset` "Reset All to Defaults" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 11 | `option.resolution` "Resolution" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 12 | `option.viewDistance` "View Distance" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 13 | `option.antiAliasingQuality` "Anti-Aliasing Quality" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 14 | `option.shadows` "Shadows" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 15 | `option.globalIllumination` "Global Illumination" (+3 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 4 key(s) used by the port as by the main Bridge | not run | not run |
| 16 | `option.reflections` "Reflections" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 17 | `option.postProcessing` "Post Processing" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 18 | `option.textures` "Textures" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 19 | `option.effects` "Effects" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 20 | `option.shading` "Shading" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 21 | `option.antiAliasingMode` "Anti-Aliasing Mode" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 22 | `option.lumen` "Lumen GI" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 23 | `option.megaLights` "MegaLights" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 24 | `option.hardwareRayTracing` "Hardware Ray Tracing" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 25 | `option.restartToApply` "%s (restart to apply)" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 26 | `option.motionBlur` "Motion Blur" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 27 | `option.dynamicLights` "Dynamic Lights" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 28 | `option.translucentLightResolution` "Translucent Light Color" (+4 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 5 key(s) used by the port as by the main Bridge | not run | not run |
| 29 | `option.blockLightIntensity` "Block Light Intensity: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 30 | `option.lightLimit` "Light Count Limit" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 31 | `option.lightLimitCount` "Light Count: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 32 | `option.lightShadowCount` "Lights with Shadows: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 33 | `option.lightShadowDistance` "Shadow Cull Distance: %s" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 3 key(s) used by the port as by the main Bridge | not run | not run |
| 34 | `option.waitForRenderer` "Frame Sync" (+4 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 5 key(s) used by the port as by the main Bridge | not run | not run |
| 35 | `option.rayTracingDistance` "Ray Tracing Distance" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 36 | `option.rayLighting` "Lighting and Reflections" (+5 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 6 key(s) used by the port as by the main Bridge | not run | not run |
| 37 | `option.bakeThreads` "Terrain Build Threads: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 38 | `button.restartRenderer` "Restart Renderer (needed for Hardware Ray Tracing)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 39 | `option.clouds` "Volumetric Cloud Quality" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 40 | `option.volumetricFog` "Volumetric Fog" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 41 | `button.exposure` "Exposure Settings..." (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — same keys and texts in en_us and zh_cn, used as by the main Bridge | not run | not run |
| 42 | `option.fogWeather` "Fog Weather" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 43 | `option.fogChance` "Fog Chance" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 44 | `option.statUnit` "Stat Unit (top right)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 45 | `option.engineWarnings` "Engine Warnings (top left)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 46 | `option.bakingDebug` "Baking Debug (top left)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 47 | `option.showFrameRate` "Frame Rate (bottom right)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 48 | `hud.nativeFps` "Native %s FPS" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 49 | `hud.generatedFps` "Generated %s FPS" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 50 | `button.hideAll` "Hide All" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 51 | `chat.settingsRestart` "[TMCGI] Settings changed: restarting the renderer to apply them..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 52 | `chat.settingsManual` "[TMCGI] Settings changed: the renderer was not started by Minecraft…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 53 | `chat.packsRestart` "[TMCGI] Resource packs changed: restarting the renderer to load the…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 54 | `chat.packsManual` "[TMCGI] Resource packs changed: the renderer was not started by Min…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 55 | `chat.restarting` "[TMCGI] Restarting the renderer..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 56 | `chat.ueWindowNeedsBorderless` "[TMCGI] The Unreal Engine game window works in borderless fullscree…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 57 | `chat.ueWindowNeedsBorderlessManual` "[TMCGI] The Unreal Engine game window works in borderless fullscree…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 58 | `chat.frameMemoryFailed` "[TMCGI] No picture from the renderer: switch "Game window" to Unrea…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 59 | `chat.restartManual` "[TMCGI] The renderer was not started by Minecraft, please restart i…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 60 | `chat.rendererNotFound` "[TMCGI] The Unreal Engine renderer was not found. Please check that…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 61 | `chat.rendererStartFailed` "[TMCGI] The Unreal Engine renderer could not be started. Please che…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 62 | `chat.translatorTooNew` "[TMCGI] Translator %s (%s) needs a newer TMCGI: it needs API %s, th…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 63 | `chat.translatorTooOld` "[TMCGI] Translator %s (%s) is outdated: it was made for API %s, thi…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 64 | `chat.rendererStopped` "[TMCGI] The Unreal Engine renderer stopped unexpectedly. Please che…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 65 | `chat.noRayTracing` "[TMCGI] Hardware ray tracing is not enabled: this system or hardwar…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 66 | `chat.noMegaLights` "[TMCGI] MegaLights cannot be enabled: hardware ray tracing is not i…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 67 | `chat.softwareMegaLights` "[TMCGI] You are using MegaLights in software tracing mode. The resu…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 68 | `option.upscalerQuality` "Upscaling Quality" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 69 | `option.frameGeneration` "Frame Generation" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 3 key(s) used by the port as by the main Bridge | not run | not run |
| 70 | `option.ueWindow` "Game Window" (+4 sub-checks: tooltip, values or parts) | lang en_us | missing: option.ueWindow.needsBorderless | done differently — option and values present; `needsBorderless` unused: the port makes its own borderless fullscreen, the button is always choosable (PORT note, TmcgiRenderScreen) | not run | not run |
| 71 | `toast.openGl` "TMCGI: Minecraft is using OpenGL" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | limitation — goes with BackendNotice: 1.21.1 draws with OpenGL only, no backend to switch to | not run | not run |
| 72 | `button.perfRecord` "Record Performance" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 73 | `perf.start` "Go back to the game now: performance recording starts in 5 seconds …" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 74 | `perf.countdown` "%s..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 75 | `perf.cpu` "Recording started (CPU part, %s seconds). Keep walking and looking …" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 76 | `perf.gpu` "CPU part recorded. Recording the GPU part (%s seconds). Keep walkin…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 77 | `perf.writing` "Recording finished. Writing and packing the files, please wait..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 78 | `perf.done` "Performance recording finished: %s" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 79 | `perf.failed` "Performance recording failed: %s" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 80 | `perf.aborted` "Performance recording stopped: %s" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 81 | `perf.busy` "A performance recording is already running." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 82 | `perf.noRenderer` "The Unreal Engine renderer is not connected, so performance cannot …" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 83 | `perf.noTrace` "This renderer build cannot record a trace; the CPU part records fra…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 84 | `perf.noGpuStats` "This renderer build cannot record the GPU's passes; the GPU part re…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 85 | `perf.reason` "you left the world" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 3 key(s) used by the port as by the main Bridge | not run | not run |
| 86 | `button.postProcess` "Post Processing & Effects..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 87 | `screen.postProcess` "Post Processing & Effects" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 88 | `button.lut` "Picture Filter..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 89 | `screen.terrain` "Terrain / Far Terrain Settings" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 90 | `button.terrain` "Terrain / Far Terrain Settings..." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 91 | `option.farMode` "Far Terrain" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 3 key(s) used by the port as by the main Bridge | not run | not run |
| 92 | `option.farDistance` "Far Terrain Distance: %s chunks" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 93 | `option.farThreads` "Far Terrain Threads: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 94 | `option.farLightIntensity` "Far Light Brightness: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 95 | `option.farPreload` "Allow Terrain Preloading" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 96 | `inspect.written` "Written: %s" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 97 | `inspect.failed` "Could not write the report: %s" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 98 | `inspect.missed_started` "Collecting what TMCGI does not capture for %s s…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 99 | `inspect.no_translators` "No translator is registered." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 100 | `button.translators` "Translators..." (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 2 key(s) used by the port as by the main Bridge | not run | not run |
| 101 | `screen.translators` "Translators" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 102 | `translators.none` "No translator mod is installed." | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 103 | `translators.state` "On" (+4 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 5 key(s) used by the port as by the main Bridge | not run | not run |
| 104 | `translators.health` "%s ms a frame (peak %s), models %s/%s, parts %s, lights %s, views %…" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 105 | `translators.lastError` "Last error: %s" | lang en_us | keys in both lang files | done — 1 key(s) used by the port as by the main Bridge | not run | not run |
| 106 | `toast.version` "TMCGI: mod and renderer versions do not match" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — 3 key(s) used by the port as by the main Bridge | not run | not run |
| 107 | `option.sceneQueries` "Scene queries" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — TmcgiTranslatorsScreen, as the main Bridge | not run | not run |
| 108 | `option.sceneQueryBudget` "Scene query budget: %sk segments a frame" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — TmcgiTranslatorsScreen, as the main Bridge | not run | not run |
| 109 | Saved setting `weather.cloudMode`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 110 | Saved setting `weather.volumetricFog`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 111 | Saved setting `weather.sunIntensity`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — read, written and sent by the same code (`TmcgiSettings`, `TmcgiExposure`) | not run | not run |
| 112 | Saved setting `weather.highlightContrast`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — read, written and sent by the same code (`TmcgiSettings`, `TmcgiExposure`) | not run | not run |
| 113 | Saved setting `weather.shadowContrast`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — read, written and sent by the same code (`TmcgiSettings`, `TmcgiExposure`) | not run | not run |
| 114 | Saved setting `weather.exposureCompensation`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — read, written and sent by the same code (`TmcgiSettings`, `TmcgiExposure`) | not run | not run |
| 115 | Saved setting `weather.fogTrigger`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 116 | Saved setting `weather.fogChance`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 117 | Saved setting `api.translatorsOff`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 118 | Saved setting `api.sceneQueries`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — TmcgiSettings reads, writes and sends it, as the main Bridge | not run | not run |
| 119 | Saved setting `api.sceneQueryBudget`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — TmcgiSettings reads, writes and sends it, as the main Bridge | not run | not run |
| 120 | Saved setting `render.resolutionQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 121 | Saved setting `render.viewDistanceQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 122 | Saved setting `render.antiAliasingQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 123 | Saved setting `render.shadowQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 124 | Saved setting `render.globalIlluminationQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 125 | Saved setting `render.reflectionQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 126 | Saved setting `render.postProcessQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 127 | Saved setting `render.textureQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 128 | Saved setting `render.effectsQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 129 | Saved setting `render.shadingQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 130 | Saved setting `render.antiAliasingMethod`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 131 | Saved setting `render.upscaler`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 132 | Saved setting `render.upscalerMode`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 133 | Saved setting `render.frameGeneration`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 134 | Saved setting `render.lumen`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 135 | Saved setting `render.megaLights`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 136 | Saved setting `render.lightLimit`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 137 | Saved setting `SETTINGS_VERSION_KEY`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read (settings migration) | not run | not run |
| 138 | Saved setting `render.lightLimitCount`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 139 | Saved setting `render.lightShadowCount`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 140 | Saved setting `render.lightShadowDistance`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 141 | Saved setting `render.motionBlur`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 142 | Saved setting `render.translucentLight`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 143 | Saved setting `render.dynamicLights`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 144 | Saved setting `render.frameSync`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 145 | Saved setting `render.blockLightIntensity`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 146 | Saved setting `render.hardwareRayTracing`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 147 | Saved setting `render.ueWindow`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 148 | Saved setting `render.rendererLaunch`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 149 | Saved setting `render.rayTracingDistance`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 150 | Saved setting `render.rayLighting`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 151 | Saved setting `render.bakeThreads`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 152 | Saved setting `far.distance`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 153 | Saved setting `far.threads`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 154 | Saved setting `far.lightIntensity`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 155 | Saved setting `far.preload`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 156 | Saved setting `far.mode`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 157 | Saved setting `post.lut`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 158 | Saved setting `post.lutIntensity`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 159 | Saved setting `ue.statUnit`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 160 | Saved setting `ue.engineWarnings`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 161 | Saved setting `ue.bakingDebug`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 162 | Saved setting `ue.showFrameRate`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — written and read by TmcgiSettings | not run | not run |
| 163 | Config key `enabled` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 164 | Config key `host` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 165 | Config key `port` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 166 | Config key `radiusChunks` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 167 | Config key `radius.follow` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 168 | Config key `radius.max` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 169 | Config key `launch` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 170 | Config key `renderer.path` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 171 | Config key `renderer.arguments` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 172 | Config key `particles.hidden` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 173 | Config key `lod` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 174 | Config key `capture.customGeometry` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 175 | Config key `lod.maxChunks` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 176 | Config key `farLights` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — read and written by BridgeConfig | not run | not run |
| 177 | Command `/tmcgi inspect` | Inspector | registered | done — registered (Inspector) | not run | not run |
| 178 | Command `/tmcgi missed` [seconds] | Inspector | registered | done — registered (Inspector) | not run | not run |
| 179 | Command `/tmcgi translators` | Inspector | registered | done — registered (Inspector) | not run | not run |

## Features

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 180 | Class `ApiFrame` | platform code | ApiFrame.java | done — ApiFrame (same as the main Bridge) | not run | not run |
| 181 | Class `BackendNotice` | platform code | no class of this name: map in the audit | limitation — notice about OpenGL vs Vulkan; 1.21.1 draws with OpenGL only (trait: graphics backend choice) | not run | not run |
| 182 | Class `BlockBreakExport` | platform code | BlockBreakExport.java | done — BlockBreakExport (same as the main Bridge) | not run | not run |
| 183 | Class `BlockExport` | platform code | BlockExport.java | done differently — see the 1.21.1 PORT notes in BlockExport | not run | not run |
| 184 | Class `BlockStateNames` | platform code | BlockStateNames.java | done — BlockStateNames (same as the main Bridge) | not run | not run |
| 185 | Class `BridgeConfig` | platform code | BridgeConfig.java | done — BridgeConfig (same as the main Bridge) | not run | not run |
| 186 | Class `ChunkCache` | platform code | ChunkCache.java | done — ChunkCache (same as the main Bridge) | not run | not run |
| 187 | Class `ChunkPreloader` | platform code | ChunkPreloader.java | done — ChunkPreloader (same as the main Bridge) | not run | not run |
| 188 | Class `CycleButtons` | platform code | CycleButtons.java | done differently — see the 1.21.1 PORT notes in CycleButtons | not run | not run |
| 189 | Class `DhLodSource` | platform code | DhLodSource.java | done — DhLodSource (same as the main Bridge) | not run | not run |
| 190 | Class `DhProbe` | platform code | DhProbe.java | done — DhProbe (same as the main Bridge) | not run | not run |
| 191 | Class `DhSupport` | platform code | DhSupport.java | done — DhSupport (same as the main Bridge) | not run | not run |
| 192 | Class `DrawWatch` (has PORTING SHEET) | platform code | DrawWatch.java | done — DrawWatch (same as the main Bridge) | not run | not run |
| 193 | Class `DroppedPass` | platform code | no class of this name: map in the audit | done differently — `VertexBufferMixin` drops the draws; there are no render passes in 1.21.1 that a stand-in must answer for (lesson 21) | not run | not run |
| 194 | Class `DynamicLights` | platform code | DynamicLights.java | done — DynamicLights (same as the main Bridge) | not run | not run |
| 195 | Class `EmitterColor` | platform code | EmitterColor.java | done — EmitterColor (same as the main Bridge) | not run | not run |
| 196 | Class `EntityCapture` (has PORTING SHEET) | platform code | EntityCapture.java | done differently — PORT notes: each entity drawn into capture buffers. Gap fixed 2026-12-26 (build d6dde846…): `ModelPart.skipDraw` was not looked at (armadillo, warden) | not run | not run |
| 197 | Class `EntityCensus` | platform code | EntityCensus.java | done differently — EntityCensus (1.21.1): counts Minecraft's own calls of the world's drawing at their start, EntityCapture's run left out (PORT note) | not run | not run |
| 198 | Class `ExtraViews` | platform code | ExtraViews.java | done — ExtraViews (same as the main Bridge) | not run | not run |
| 199 | Class `FarLights` | platform code | FarLights.java | done — FarLights (same as the main Bridge) | not run | not run |
| 200 | Class `FogWeather` | platform code | FogWeather.java | done — same tags (Fabric convention tags v2) as the main Bridge; all seven are in Fabric API 0.116.19 | not run | not run |
| 201 | Class `FrameRateHud` | platform code | FrameRateHud.java | done — FrameRateHud (same as the main Bridge) | not run | not run |
| 202 | Class `FrameShare` | platform code | FrameShare.java | done — FrameShare (same as the main Bridge) | not run | not run |
| 203 | Class `HiddenParticles` | platform code | HiddenParticles.java | done — HiddenParticles (same as the main Bridge) | not run | not run |
| 204 | Class `Inspector` (has PORTING SHEET) | platform code | Inspector.java | done — Inspector (same as the main Bridge) | not run | not run |
| 205 | Class `JfrProfile` | platform code | JfrProfile.java | done — the same as the main Bridge; JFR in Java 17; owners by jar and by package (net.minecraft. also with intermediary names); thread names "Render thread", "Server thread" as on 1.21.1 | not run | not run |
| 206 | Class `LabelExport` | platform code | LabelExport.java | done — LabelExport (same as the main Bridge) | not run | not run |
| 207 | Class `LatencyProbe` | platform code | LatencyProbe.java | done — LatencyProbe (same as the main Bridge) | not run | not run |
| 208 | Class `LodColors` | platform code | LodColors.java | done differently — see the 1.21.1 PORT notes in LodColors | not run | not run |
| 209 | Class `LodManager` | platform code | LodManager.java | done — LodManager (same as the main Bridge) | not run | not run |
| 210 | Class `LodPalette` | platform code | LodPalette.java | done — LodPalette (same as the main Bridge) | not run | not run |
| 211 | Class `MacActivity` | platform code | MacActivity.java | done — MacActivity (same as the main Bridge) | not run | not run |
| 212 | Class `McUiScreen` | platform code | McUiScreen.java | done — McUiScreen (same as the main Bridge) | not run | not run |
| 213 | Class `ParticleCapture` | platform code | ParticleCapture.java | done differently — see the 1.21.1 PORT notes in ParticleCapture | not run | not run |
| 214 | Class `ParticleTypes` | platform code | ParticleTypes.java | done — ParticleTypes (same as the main Bridge) | not run | not run |
| 215 | Class `PerfRecording` | platform code | PerfRecording.java | done — diff with the main Bridge: 5 lines, 1.21.1 API names only (setScreen, screen, getName, ClickEvent, addMessage); frame time from Minecraft.getFrameTimeNs (checked in the 1.21.1 jar) | not run | not run |
| 216 | Class `RendererLauncher` | platform code | RendererLauncher.java | done differently — see the 1.21.1 PORT notes in RendererLauncher | not run | not run |
| 217 | Class `RendererMessages` | platform code | RendererMessages.java | done — RendererMessages (same as the main Bridge) | not run | not run |
| 218 | Class `RendererWindow` | platform code | RendererWindow.java | done differently — see the 1.21.1 PORT notes in RendererWindow | not run | not run |
| 219 | Class `RuntimeTextures` | platform code | no class of this name: map in the audit | done differently — skins, capes and maps keep their pixels in 1.21.1 (`DynamicTexture.getPixels`, a downloaded skin its file): EntityCapture reads them directly (lesson 20) | not run | not run |
| 220 | Class `SectionTracker` | platform code | SectionTracker.java | done — SectionTracker (same as the main Bridge) | not run | not run |
| 221 | Class `TextureScaler` | platform code | TextureScaler.java | done — TextureScaler (same as the main Bridge) | not run | not run |
| 222 | Class `TmcgiExposure` | platform code | TmcgiExposure.java | done — same file in both | not run | not run |
| 223 | Class `TmcgiLutPicker` | platform code | TmcgiLutPicker.java | done — TmcgiLutPicker (same as the main Bridge) | not run | not run |
| 224 | Class `TmcgiPostProcessScreen` | platform code | TmcgiPostProcessScreen.java | done — TmcgiPostProcessScreen (same as the main Bridge) | not run | not run |
| 225 | Class `TmcgiRenderScreen` | platform code | TmcgiRenderScreen.java | done differently — see the 1.21.1 PORT notes in TmcgiRenderScreen | not run | not run |
| 226 | Class `TmcgiSettings` | platform code | TmcgiSettings.java | done differently — see the 1.21.1 PORT notes in TmcgiSettings | not run | not run |
| 227 | Class `TmcgiSettingsScreen` | platform code | TmcgiSettingsScreen.java | done — TmcgiSettingsScreen (same as the main Bridge) | not run | not run |
| 228 | Class `TmcgiTerrainScreen` | platform code | TmcgiTerrainScreen.java | done — TmcgiTerrainScreen (same as the main Bridge) | not run | not run |
| 229 | Class `TmcgiTranslatorsScreen` | platform code | TmcgiTranslatorsScreen.java | done — TmcgiTranslatorsScreen (same as the main Bridge) | not run | not run |
| 230 | Class `TmcgiUeBridgeClient` | platform code | TmcgiUeBridgeClient.java | done differently — see the 1.21.1 PORT notes in TmcgiUeBridgeClient | not run | not run |
| 231 | Class `TmcgiUnrealEngineScreen` | platform code | TmcgiUnrealEngineScreen.java | done — TmcgiUnrealEngineScreen (same as the main Bridge) | not run | not run |
| 232 | Class `TmcgiWeatherScreen` | platform code | TmcgiWeatherScreen.java | done — TmcgiWeatherScreen (same as the main Bridge) | not run | not run |
| 233 | Class `TranslatorNotice` | platform code | TranslatorNotice.java | done — TranslatorNotice (same as the main Bridge) | not run | not run |
| 234 | Class `Translators` (has PORTING SHEET) | platform code | Translators.java | done — Translators (same as the main Bridge) | not run | not run |
| 235 | Class `UeInput` | platform code | UeInput.java | done differently — no text composition event in 1.21.1. The key numbers of the frames are SDL's, which 1.21.1 does not know; it does not matter, as the renderer's window is always an overlay and Minecraft reads the keyboard itself (the note in the code gives another, wrong reason) | not run | not run |
| 236 | Class `UiCapture` | platform code | UiCapture.java | done — UiCapture (same as the main Bridge) | not run | not run |
| 237 | Class `VersionNotice` | platform code | VersionNotice.java | done — VersionNotice (same as the main Bridge) | not run | not run |
| 238 | Class `platform/CustomGeometryRecorder` (has PORTING SHEET) | platform code | no class of this name: map in the audit | done differently — EntityCapture records vertices drawn into its buffers as meshes per render type (flushMeshes, core MeshCache). Gap fixed 2026-12-26 (build d6dde846…): render types that write depth only (`dragon_rays_depth`) are left out | not run | not run |
| 239 | Class `platform/RecordingVertexConsumer` (has PORTING SHEET) | platform code | platform/RecordingVertexConsumer.java | done — platform/RecordingVertexConsumer (same as the main Bridge) | not run | not run |
| 240 | Class `ui/ExposureModel` | platform code | ui/ExposureModel.java | done — same file in both | not run | not run |
| 241 | Class `ui/ExposureView` | platform code | ui/ExposureView.java | done — same file in both | not run | not run |
| 242 | Class `ui/LutPickerModel` | platform code | ui/LutPickerModel.java | done — ui/LutPickerModel (same as the main Bridge) | not run | not run |
| 243 | Class `ui/LutPickerView` | platform code | ui/LutPickerView.java | done — ui/LutPickerView (same as the main Bridge) | not run | not run |
| 244 | Class `ui/UiCanvas` | platform code | ui/UiCanvas.java | done — ui/UiCanvas (same as the main Bridge) | not run | not run |
| 245 | Class `ui/UiHost` | platform code | ui/UiHost.java | done — ui/UiHost (same as the main Bridge) | not run | not run |
| 246 | Class `ui/UiKey` | platform code | ui/UiKey.java | done — ui/UiKey (same as the main Bridge) | not run | not run |
| 247 | Class `ui/UiText` | platform code | ui/UiText.java | done — ui/UiText (same as the main Bridge) | not run | not run |
| 248 | Class `ui/UiTextField` | platform code | ui/UiTextField.java | done — ui/UiTextField (same as the main Bridge) | not run | not run |
| 249 | Class `ui/UiView` | platform code | ui/UiView.java | done — ui/UiView (same as the main Bridge) | not run | not run |
| 250 | The renderer is started with `-windowed` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 251 | The renderer is started with `-TMCGIOverlay` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 252 | The renderer is started with `-ResX=` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 253 | The renderer is started with `-ResY=` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 254 | The renderer is started with `-TMCGIBridgeFrameShare` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 255 | The renderer is started with `-RenderOffScreen` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 256 | The renderer is started with `-NoSound` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 257 | The renderer is started with `-TMCGIParentPid=` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 258 | The renderer is started with `-noraytracing` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 259 | The renderer is started with `-ini:Engine:[SystemSettings]:Metal.Bindless.ResourceDescriptorHeapSize=16777216` (macOS only) | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 260 | The renderer is started with `-rhiparallel` (macOS only) | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 261 | The renderer is started with `-traceautostart=0` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 262 | Mixin `LevelChunkMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target LevelChunk.class; injection points of this Minecraft | not run | not run |
| 263 | Mixin `GameRendererMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | same name | done differently — same target GameRenderer.class; injection points of this Minecraft; PORT notes | not run | not run |
| 264 | Mixin `HudMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — `GuiHudMixin` at `Gui.render`: 1.21.1 draws the HUD and the debug screen there | not run | not run |
| 265 | Mixin `MinecraftMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — frame start only; isWindowActive in MinecraftFocusMixin; 26.3's window surface handling (GpuSurface) has no counterpart on OpenGL 1.21.1 (PORT note) | not run | not run |
| 266 | Mixin `InputConstantsMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — grabOrReleaseMouse (one method on 1.21.1) and isKeyDown | not run | not run |
| 267 | Mixin `SubmitNodeStorageMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — census injections in EntityRenderDispatcherMixin, BlockEntityRenderDispatcherMixin, EntityRendererMixin, ItemRendererMixin, FontMixin, ParticleEngineMixin, and the new MobRendererMixin, BlockRenderDispatcherMixin (no custom geometry call on 1.21.1) | not run | not run |
| 268 | Mixin `ParticleEngineMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target ParticleEngine.class; injection points of this Minecraft | not run | not run |
| 269 | Mixin `OptionsScreenMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target OptionsScreen.class; injection points of this Minecraft | not run | not run |
| 270 | Mixin `FrontendRenderPassMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — VertexBufferMixin (drop point: VertexBuffer.draw / drawWithShader); Sodium: SodiumChunkRendererMixin | not run | not run |
| 271 | Mixin `FrontendCommandEncoderMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — VertexBufferMixin (1.21.1 has no render passes to skip) | not run | not run |
| 272 | Mixin `WindowAccessor`: the port's injection point for the same purpose | mixins.json | same name | done — same target Window.class; injection points of this Minecraft | not run | not run |
| 273 | Mixin `WindowMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — same target Window.class; injection points of this Minecraft | not run | not run |
| 274 | Mixin `TextInputManagerAccessor`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | limitation — 1.21.1 has no TextInputManager (trait: text input); typing works | not run | not run |
| 275 | Mixin `ChunkMapInvoker`: the port's injection point for the same purpose | mixins.json | same name | done — same target ChunkMap.class; injection points of this Minecraft | not run | not run |
| 276 | Mixin `ProtoChunkTicksMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — same target ProtoChunkTicks.class; injection points of this Minecraft; PORT notes | not run | not run |
| 277 | Mixin `FramerateLimitTrackerMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | limitation — 1.21.1 has no inactivity frame rate limit (trait); pause on lost focus handled by MinecraftFocusMixin | not run | not run |
| 278 | Mixin `ParticleMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target Particle.class; injection points of this Minecraft | not run | not run |
| 279 | Mixin `SingleQuadParticleMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — ParticleEngineMixin + ParticleMixin give each particle its type; ParticleCapture uses it while drawing per render type | not run | not run |
| 280 | Mixin `QuadParticleRenderStateMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — no QuadParticleRenderState; ParticleCapture records per particle (ParticleTypes.Holder) | not run | not run |
| 281 | Mixin `EntityRenderDispatcherMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — same target EntityRenderDispatcher.class; injection points of this Minecraft; PORT notes | not run | not run |
| 282 | Mixin `BlockEntityRenderDispatcherMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target BlockEntityRenderDispatcher.class; injection points of this Minecraft | not run | not run |
| 283 | Mixin `TextureAtlasMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — not needed: in 1.21.1 `TextureManager.getTexture` gives the `TextureAtlas` itself (lesson 20) | not run | not run |
| 284 | Mixin `FrontendGpuDeviceMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — not needed: textures need no COPY_SRC usage with OpenGL, and their pixels are in memory (lesson 20) | not run | not run |
| 285 | Resources: Block models: the quads of every block state, models that change by place included | export: BlockExport, EntityCapture, LodManager | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done differently — BlockExport: BakedModel.getQuads, models by place through FabricBakedModel.emitBlockQuads into PlacedContext (+ ForwardingBakedModelMixin) | not run | not run |
| 286 | Resources: Block textures with their `.mcmeta` animation | export: EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done — BlockExport, EntityCapture, TextureScaler read `.mcmeta` | not run | not run |
| 287 | Resources: labPBR normal maps `_n` | export: BlockExport, EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done — BlockExport, EntityCapture | not run | not run |
| 288 | Resources: labPBR specular maps `_s` | export: BlockExport, EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done — BlockExport, EntityCapture | not run | not run |
| 289 | Resources: Atlas sources (`atlases/*.json`): sprites not at `textures/<name>.png` | export: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 290 | Resources: Item models drawn by entities, block entities and the hand | export: EntityCapture, SubmitNodeStorageMixin | EntityCapture, EntityCensus, ItemRendererMixin | done differently — ItemRendererMixin (renderModelLists into the capture buffers) instead of submitItem | not run | not run |
| 291 | Resources: Entity textures (`textures/...png`) | export: BlockExport, EntityCapture | ApiFrame, BlockBreakExport, BlockEntityRenderDispatcherMixin +13 | done — EntityCapture, BlockExport, BlockBreakExport | not run | not run |
| 292 | Resources: Particle textures and atlases, a mod particle's own texture | export: EntityCapture, ParticleCapture, ParticleTypes | EntityCapture, ParticleCapture, ParticleTypes +2 | done differently — ParticleCapture: atlases, and a mod render type's texture found by running its begin (RenderSystemMixin) | not run | not run |
| 293 | Resources: Fluid sprites and colour | export: BlockExport, DynamicLights, EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done differently — Fabric FluidRenderHandler (BlockExport, SectionTracker) instead of FluidModel | not run | not run |
| 294 | Resources: Block tints (tinted or not, world tint per block) | export: BlockExport, EmitterColor, EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done differently — BlockColor providers, tinted = a provider registered (BlockExport, SectionTracker; lesson 8) | not run | not run |
| 295 | Resources: Block breaking textures `destroy_stage_*` | export: BlockBreakExport | BlockBreakExport, TmcgiUeBridgeClient | done — BlockBreakExport | not run | not run |
| 296 | Resources: Fire textures (`fire_0`, `fire_1`) | export: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 297 | Resources: Fonts: text and name tags made into images | export: EntityCapture, LabelExport | EntityCapture, LabelExport | done differently — FontMixin (Font.drawInBatch into the buffers) + LabelExport, instead of submitText | not run | not run |
| 298 | Resources: Emitter colour from a block's sprite pixels | export: DynamicLights, EmitterColor, FarLights | DynamicLights, EmitterColor, FarLights +2 | done — EmitterColor (DynamicLights, SectionTracker, LodManager, FarLights) | not run | not run |
| 299 | Resources: A change of resource packs in a running game: everything above sent again | export: ChunkCache, ChunkMapInvoker, ChunkPreloader | ChunkCache, ChunkMapInvoker, ChunkPreloader +8 | done — resource reload handled (TmcgiUeBridgeClient, ChunkPreloader, LodManager) | not run | not run |

## Protocol

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 300 | Sends `HELLO` (1) — written by BridgeProtocol.hello | BridgeProtocol; main: VersionNotice | VersionNotice | done — VersionNotice | not run | not run |
| 301 | Sends `SECTION` (2) — written by BridgeProtocol.section | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 302 | Sends `SECTION_REMOVE` (3) — written by BridgeProtocol.sectionRemove | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 303 | Sends `POSE` (4) — written by BridgeProtocol.pose | BridgeProtocol; main: EntityCapture, TmcgiUeBridgeClient | EntityCapture, TmcgiUeBridgeClient | done — EntityCapture, TmcgiUeBridgeClient | not run | not run |
| 304 | Sends `CHUNK_REMOVE` (5) — written by BridgeProtocol.chunkRemove | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 305 | Sends `CLEAR` (6) — written by BridgeProtocol.clear | BridgeProtocol; main: LodManager, SectionTracker | LodManager, SectionTracker | done — LodManager, SectionTracker | not run | not run |
| 306 | Sends `UI` (7) — written by BridgeProtocol.ui | BridgeProtocol; main: UiCapture | UiCapture | done — UiCapture | not run | not run |
| 307 | Sends `CURSOR` (8) — written by BridgeProtocol.cursor | BridgeProtocol; main: TmcgiUeBridgeClient | TmcgiUeBridgeClient | done — TmcgiUeBridgeClient | not run | not run |
| 308 | Sends `RESOLUTION` (9) — written by BridgeProtocol.resolution | BridgeProtocol; main: TmcgiUeBridgeClient | TmcgiUeBridgeClient | done — TmcgiUeBridgeClient | not run | not run |
| 309 | Sends `CUBE` (10) | BridgeProtocol; main: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 310 | Sends `TEXTURE` (11) | BridgeProtocol; main: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 311 | Sends `ENTITIES` (12) | BridgeProtocol; main: EntityCapture, Inspector, TmcgiUeBridgeClient | EntityCapture, Inspector, TmcgiUeBridgeClient | done — EntityCapture, Inspector, TmcgiUeBridgeClient | not run | not run |
| 312 | Sends `WEATHER` (13) — written by BridgeProtocol.weather | BridgeProtocol; main: FogWeather, TmcgiUeBridgeClient | FogWeather, TmcgiUeBridgeClient | done — FogWeather, TmcgiUeBridgeClient | not run | not run |
| 313 | Sends `LIGHTNING` (14) — written by BridgeProtocol.lightning | BridgeProtocol; main: ApiFrame, EntityCapture | ApiFrame, EntityCapture | done — ApiFrame, EntityCapture | not run | not run |
| 314 | Sends `EMISSION` (15) — written by BridgeProtocol.emission | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 315 | Sends `BLOCK_LIGHT` (16) — written by BridgeProtocol.blockLight | BridgeProtocol; main: TmcgiUeBridgeClient | not sent: PORT note in TmcgiUeBridgeClient (1.21.1 has no block light tint; a limitation in PORT-STATUS.md) | limitation — 1.21.1 has no block light tint of the dimension (PORT note, TmcgiUeBridgeClient) | not run | not run |
| 316 | Sends `HEIGHTMAP` (17) — written by BridgeProtocol.heightmap | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 317 | Sends `BLOCK_TEXTURE` (18) — written by BridgeProtocol.blockTexture | BridgeProtocol; main: BlockBreakExport, BlockExport | BlockBreakExport, BlockExport | done — BlockBreakExport, BlockExport | not run | not run |
| 318 | Sends `BLOCK_MODEL` (19) — written by BridgeProtocol.blockModel | BridgeProtocol; main: BlockExport | BlockExport | done — BlockExport | not run | not run |
| 319 | Sends `PARTICLES` (20) | BridgeProtocol; main: HiddenParticles, ParticleCapture | HiddenParticles, ParticleCapture | done — HiddenParticles, ParticleCapture | not run | not run |
| 320 | Sends `ATLAS` (21) | BridgeProtocol; main: ParticleCapture | ParticleCapture | done — ParticleCapture | not run | not run |
| 321 | Sends `BLOCK_BREAK` (23) — written by BridgeProtocol.blockBreak | BridgeProtocol; main: BlockBreakExport | BlockBreakExport | done — BlockBreakExport | not run | not run |
| 322 | Sends `SETTINGS` (22) — written by BridgeProtocol.settings | BridgeProtocol; main: TmcgiExposure, TmcgiSettings, TmcgiUeBridgeClient | TmcgiExposure, TmcgiSettings, TmcgiUeBridgeClient | done — `TmcgiExposure`, `TmcgiSettings`, `TmcgiUeBridgeClient` | not run | not run |
| 323 | Sends `LOD_PALETTE` (24) | BridgeProtocol; main: LodPalette | LodPalette | done — LodPalette | not run | not run |
| 324 | Sends `LOD_TILE` (25) — written by BridgeProtocol.lodTile, BridgeProtocol.lodTileRemove | BridgeProtocol; main: LodManager | LodManager | done — LodManager | not run | not run |
| 325 | Sends `LOD_VIEW` (26) — written by BridgeProtocol.lodView | BridgeProtocol; main: LodManager, TmcgiSettings, TmcgiTerrainScreen | LodManager, TmcgiSettings, TmcgiTerrainScreen | done — LodManager, TmcgiSettings, TmcgiTerrainScreen | not run | not run |
| 326 | Sends `LOD_TEXTURES` (27) | BridgeProtocol; main: LodPalette | LodPalette | done — LodPalette | not run | not run |
| 327 | Sends `DYNAMIC_LIGHTS` (28) — written by BridgeProtocol.dynamicLights | BridgeProtocol; main: DynamicLights | DynamicLights | done — DynamicLights | not run | not run |
| 328 | Sends `TEXT_INPUT` (29) — written by BridgeProtocol.textInput | BridgeProtocol; main: RendererWindow | RendererWindow | done — RendererWindow | not run | not run |
| 329 | Sends `WINDOW_MODE` (30) — written by BridgeProtocol.windowMode | BridgeProtocol; main: RendererWindow | RendererWindow | done — RendererWindow | not run | not run |
| 330 | Sends `WINDOW_FRONT` (31) — written by BridgeProtocol.windowFront | BridgeProtocol; main: RendererWindow | RendererWindow | done — RendererWindow | not run | not run |
| 331 | Sends `PERF` (32) — written by BridgeProtocol.perf | BridgeProtocol; main: PerfRecording | PerfRecording | done — PerfRecording | not run | not run |
| 332 | Sends `DIMENSION` (33) — written by BridgeProtocol.dimension | BridgeProtocol; main: ChunkPreloader, TmcgiUeBridgeClient | ChunkPreloader, TmcgiUeBridgeClient | done — ChunkPreloader, TmcgiUeBridgeClient | not run | not run |
| 333 | Sends `OVERLAY` (34) — written by BridgeProtocol.overlay | BridgeProtocol; main: RendererWindow | RendererWindow | done — RendererWindow | not run | not run |
| 334 | Sends `FAR_LIGHTS` (35) — written by BridgeProtocol.farLights, BridgeProtocol.farLightsClear | BridgeProtocol; main: FarLights | FarLights | done — FarLights | not run | not run |
| 335 | Sends `LOD_NAMES` (36) — written by BridgeProtocol.lodNames | BridgeProtocol; main: LodManager | LodManager | done — LodManager | not run | not run |
| 336 | Sends `FAR_WORLD` (37) — written by BridgeProtocol.farWorld | BridgeProtocol; main: ChunkCache, LodManager | ChunkCache, LodManager | done — ChunkCache, LodManager | not run | not run |
| 337 | Sends `GEN_STATE` (38) — written by BridgeProtocol.genState | BridgeProtocol; main: ChunkPreloader | ChunkPreloader | done — ChunkPreloader | not run | not run |
| 338 | Sends `BIOME_COLORS` (39) — written by BridgeProtocol.biomeColors | BridgeProtocol; main: LodColors, LodManager | LodColors, LodManager | done — LodColors, LodManager | not run | not run |
| 339 | Sends `SAVE_FORMAT` (47) — written by BridgeProtocol.saveFormat | BridgeProtocol; main: LodManager | LodManager | done — LodManager sends the shared table (`core.SaveFormat`) on every connection, as the main Bridge | not run | not run |
| 340 | Sends `API_LIGHTS` (40) — written by LightStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — ApiFrame | not run | not run |
| 341 | Sends `VIEWS` (41) — written by ViewStore.frame | BridgeProtocol; main: ApiFrame, ExtraViews | ApiFrame, ExtraViews | done — ApiFrame, ExtraViews | not run | not run |
| 342 | Sends `BLOCK_INFO` (42) — written by BridgeProtocol.blockInfo | BridgeProtocol; main: BlockExport, LodManager, SectionTracker | BlockExport, LodManager, SectionTracker | done — BlockExport, LodManager, SectionTracker | not run | not run |
| 343 | Sends `EFFECTS` (43) — written by EffectStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — ApiFrame | not run | not run |
| 344 | Sends `CLOTH` (45) — written by ClothStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — ApiFrame | not run | not run |
| 345 | Sends `SCENE_QUERY` (46) — written by BridgeProtocol.sceneQuery | BridgeProtocol; main: core only | core only (shared) | done — core's SceneQueryStore through the link ApiFrame sets, as the main Bridge | not run | not run |
| 346 | Sends `DYNAMIC_TEXTURE` (44) — written by BridgeProtocol.dynamicTextureDefine, BridgeProtocol.dynamicTexturePixels, BridgeProtocol.dynamicTextureRemove | BridgeProtocol; main: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 347 | Handles `LOOK_REQUEST` (0x98) from the renderer | BridgeProtocol | LodManager, RendererMessages | done — LodManager, RendererMessages | not run | not run |
| 348 | Handles `GEN_REQUEST` (0x99) from the renderer | BridgeProtocol | ChunkPreloader, RendererMessages | done — ChunkPreloader, RendererMessages | not run | not run |
| 349 | Handles `BIOME_REQUEST` (0x9A) from the renderer | BridgeProtocol | LodManager, RendererMessages | done — LodManager, RendererMessages | not run | not run |
| 350 | Handles `SCENE_RESULT` (0x9E) from the renderer | BridgeProtocol | RendererMessages | done — RendererMessages; callbacks at ApiFrame and the client tick, as the main Bridge | not run | not run |
| 351 | Handles `VIEW_MEMORY` (0x9C) from the renderer | BridgeProtocol | ExtraViews, RendererMessages | done — ExtraViews, RendererMessages | not run | not run |
| 352 | Handles `WINDOW` (0x80) from the renderer | BridgeProtocol | RendererLauncher, RendererWindow | done — RendererLauncher, RendererWindow | not run | not run |
| 353 | Handles `STATUS` (0x91) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — RendererMessages, TmcgiSettings | not run | not run |
| 354 | Handles `SECTIONS_HANDLED` (0x92) from the renderer | BridgeProtocol | core (shared) | done — core (shared) | not run | not run |
| 355 | Handles `FRAME_RATES` (0x93) from the renderer | BridgeProtocol | FrameRateHud, RendererMessages | done — FrameRateHud, RendererMessages | not run | not run |
| 356 | Handles `FRAME_MEMORY` (0x94) from the renderer | BridgeProtocol | FrameShare, RendererMessages | done — FrameShare, RendererMessages | not run | not run |
| 357 | Handles `PERF_STATE` (0x95) from the renderer | BridgeProtocol | PerfRecording, RendererMessages | done — PerfRecording, RendererMessages | not run | not run |
| 358 | Handles `LUTS` (0x96) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — RendererMessages, TmcgiSettings | not run | not run |
| 359 | Handles `PRESENTED` (0x97) from the renderer | BridgeProtocol | LatencyProbe, RendererMessages, TmcgiUeBridgeClient | done — LatencyProbe, RendererMessages, TmcgiUeBridgeClient | not run | not run |
| 360 | Handles `POSE_TAKEN` (0x9B) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings, TmcgiUeBridgeClient | done — RendererMessages, TmcgiSettings, TmcgiUeBridgeClient | not run | not run |
| 361 | Handles `CAPABILITIES` (0x90) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — RendererMessages, TmcgiSettings | not run | not run |
| 362 | Handles `RENDERER_HELLO` (0x9D) from the renderer | BridgeProtocol | RendererMessages, VersionNotice | done — RendererMessages, VersionNotice | not run | not run |
| 363 | Handles the renderer window's input `KEY` (0x81) | UeInput | UeInput | done — UeInput | not run | not run |
| 364 | Handles the renderer window's input `CHAR` (0x82) | UeInput | UeInput | done — UeInput | not run | not run |
| 365 | Handles the renderer window's input `BUTTON` (0x83) | UeInput | UeInput | done — UeInput | not run | not run |
| 366 | Handles the renderer window's input `MOVE` (0x84) | UeInput | UeInput | done — UeInput | not run | not run |
| 367 | Handles the renderer window's input `SCROLL` (0x85) | UeInput | UeInput | done — UeInput | not run | not run |
| 368 | Handles the renderer window's input `TEXT` (0x86) | UeInput | UeInput | done — UeInput | not run | not run |
| 369 | Handles the renderer window's input `PREEDIT` (0x87) | UeInput | UeInput | done — UeInput | not run | not run |

## API

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 370 | `TranslatorRegistry.blockColors`: called at 4 place(s) in the main Bridge | TranslatorRegistry | 4 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 371 | `TranslatorRegistry.refreshBlockColors`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 372 | `TranslatorRegistry.looks`: called at 5 place(s) in the main Bridge | TranslatorRegistry | 5 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 373 | `TranslatorRegistry.refreshLooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 374 | `TranslatorRegistry.rendererShowing`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 375 | `TranslatorRegistry.isEmpty`: called at 5 place(s) in the main Bridge | TranslatorRegistry | 5 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 376 | `TranslatorRegistry.register`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 377 | `TranslatorRegistry.setEnabled`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 378 | `TranslatorRegistry.statuses`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 379 | `TranslatorRegistry.apiMismatches`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 380 | `TranslatorRegistry.describe`: called at 3 place(s) in the main Bridge | TranslatorRegistry | 3 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 381 | `TranslatorRegistry.claimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 382 | `TranslatorRegistry.geometryClaimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 383 | `TranslatorRegistry.renderTypeClaimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 384 | `TranslatorRegistry.hasPartHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 385 | `TranslatorRegistry.runPartHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 386 | `TranslatorRegistry.hasParticleHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 387 | `TranslatorRegistry.runParticleHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 388 | `TranslatorRegistry.runFrameTasks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 389 | `TranslatorRegistry.hasWeatherProviders`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 390 | `TranslatorRegistry.blendWeather`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 391 | `TranslatorRegistry.endFrame`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at as many places as in the main Bridge (counted by script) | not run | not run |
| 392 | Channel `ENTITIES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture, Inspector | done — EntityCapture, Inspector | not run | not run |
| 393 | Channel `BLOCK_ENTITIES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture, Inspector | done — EntityCapture, Inspector | not run | not run |
| 394 | Channel `CUSTOM_GEOMETRY`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture | done — EntityCapture | not run | not run |
| 395 | Channel `PARTICLES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | HiddenParticles | done — HiddenParticles | not run | not run |
| 396 | Diagnostic `/tmcgi inspect` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — Inspector | not run | not run |
| 397 | Diagnostic `/tmcgi missed` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — Inspector | not run | not run |
| 398 | Diagnostic `/tmcgi translators` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — Inspector | not run | not run |

## API: V2 (Unreal axes, centimetres, full attachment)

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 399 | `Translator.lightV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 400 | `Translator.effectV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 401 | `Translator.clothV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 402 | `Translator.modelV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 403 | `Translator.rigV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 404 | `Translator.rigInstanceV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 405 | `Translator.viewV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 406 | `Translator.screenBufferV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 407 | `Translator.lightningV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 408 | `Translator.sceneQueryV2`: works in game | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |

## API: before V2 (Minecraft axes, blocks)

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 409 | `Translator.light`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 410 | `Translator.effect`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 411 | `Translator.cloth`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 412 | `Translator.model`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 413 | `Translator.rig`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 414 | `Translator.rigInstance`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 415 | `Translator.view`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 416 | `Translator.screenBuffer`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 417 | `Translator.lightning`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |

## In game only

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 418 | Lesson 1: Reflection by Mojang names on obfuscated versions | lessons.md | to check (the port is made from 1.20.1's code) | done — no reflection on Minecraft's classes (only on Distant Horizons' API, whose names are not remapped); private members through the access widener and accessors | not run | not run |
| 419 | Lesson 2: Mixin targets | lessons.md | to check (the port is made from 1.20.1's code) | done — all 31 target classes loaded with the mixins applied; the targets that may fail silently (`require = 0`) read in the game's bytecode: all there | not run | not run |
| 420 | Lesson 3: A non-mixin class in the mixin package | lessons.md | to check (the port is made from 1.20.1's code) | done — `BorderlessWindowAccess` is outside the mixin package | not run | not run |
| 421 | Lesson 4: Version strings | lessons.md | to check (the port is made from 1.20.1's code) | done — handshake 0.3.3, as the main Bridge | not run | not run |
| 422 | Lesson 5: Texture names | lessons.md | to check (the port is made from 1.20.1's code) | done — `enchanted_glint_entity.png` is sent under the main version's name | not run | not run |
| 423 | Lesson 6: Fabric convention tags | lessons.md | to check (the port is made from 1.20.1's code) | done — v2 names, all in Fabric API 0.116.19 | not run | not run |
| 424 | Lesson 7: The renderer's string matches | lessons.md | to check (the port is made from 1.20.1's code) | done — every block name the renderer matches has a block state file in 1.21.1 | not run | not run |
| 425 | Lesson 8: Asking a tint provider without a level | lessons.md | to check (the port is made from 1.20.1's code) | done — tinted = a provider is registered; asked only with the level and the place | not run | not run |
| 426 | Lesson 9: Models that change by place | lessons.md | to check (the port is made from 1.20.1's code) | done differently — `emitBlockQuads` into the port's own `RenderContext`; not run with Continuity (row 445) | not run | not run |
| 427 | Lesson 10: Partial tick while paused | lessons.md | to check (the port is made from 1.20.1's code) | done — one helper, `DeltaTracker.getGameTimeDeltaPartialTick(false)`, as the main Bridge | not run | not run |
| 428 | Lesson 11: Overlays that write alpha 1 | lessons.md | to check (the port is made from 1.20.1's code) | done — `GuiVignetteMixin`: `renderVignette` is there and still blends separately for alpha; `WinScreenMixin` keeps the alpha under the vignette of the end poem (missed at first, found in game) | not run | not run |
| 429 | Lesson 12: Borderless fullscreen | lessons.md | to check (the port is made from 1.20.1's code) | done differently — `BorderlessWindowMixin`, the port's own | not run | not run |
| 430 | Lesson 13: Builder calls whose order matters | lessons.md | to check (the port is made from 1.20.1's code) | done — `CycleButtons.of` gives the values first | not run | not run |
| 431 | Lesson 14: Inspect without its call list | lessons.md | to check (the port is made from 1.20.1's code) | done — every capture point notes its call | not run | not run |
| 432 | Lesson 15: Rendering mods that draw past the drop point | lessons.md | to check (the port is made from 1.20.1's code) | done — `SodiumChunkRendererMixin`; its names are not checked (row 444) | not run | not run |
| 433 | Lesson 16: Hiding the HUD behind a screen | lessons.md | to check (the port is made from 1.20.1's code) | done differently — `GuiHudMixin` | not run | not run |
| 434 | Lesson 17: The renderer's start arguments | lessons.md | to check (the port is made from 1.20.1's code) | done — compared argument by argument, `-rhiparallel` included | not run | not run |
| 435 | Lesson 18: Chunks sent before the chunks beside them | lessons.md | to check (the port is made from 1.20.1's code) | done — `openSides` and the wait of 20 ticks, as the main Bridge | not run | not run |
| 436 | Lesson 19: Defaults and limits in platform code | lessons.md | to check (the port is made from 1.20.1's code) | done — defaults and constants compared value by value by script: no difference but version API | not run | not run |
| 437 | Lesson 20: Textures without pixels, and atlases that are not textures | lessons.md | to check (the port is made from 1.20.1's code) | done — does not apply: textures keep their pixels and `getTexture` gives the atlas | not run | not run |
| 438 | Lesson 21: A dropped render pass must still answer questions | lessons.md | to check (the port is made from 1.20.1's code) | done — does not apply: no render passes | not run | not run |
| 439 | Lesson 22: Who clears the frame | lessons.md | to check (the port is made from 1.20.1's code) | done — does not apply: `Minecraft.runTick` clears the frame itself | not run | not run |
| 440 | Lesson 23: The renderer reads saved chunks itself | lessons.md | to check (the port is made from 1.20.1's code) | done — `SAVE_FORMAT` sent; `ChunkPreloader`, `FarLights` and `ChunkCache` use `Status` and biomes per 4 x 4 x 4, as 1.21.1 saves them | not run | not run |
| 441 | Lesson 24: Telling worlds behind one server address apart | lessons.md | to check (the port is made from 1.20.1's code) | done — does not apply: 1.21.1 still gets the seed, and `ChunkCache` uses it | not run | not run |
| 442 | Lesson 25: The camera's rotation turned by 180 degrees | lessons.md | to check (the port is made from 1.20.1's code) | done — name tag constants equal the game's (0.025, -0.025, 0.025; `NAME_TAG` attachment plus 0.5); the rest uses yaw and pitch | not run | not run |
| 443 | Lesson 26: Drawing before `Screen.render` | lessons.md | to check (the port is made from 1.20.1's code) | done — `Screen.render` first, then the title | not run | not run |
| 444 | Compatibility mod: Sodium 0.8 for 1.21.1 (terrain draws dropped, fast paths fall back) | compat-mods.md |  | not checked — needs the jar of Sodium for 1.21.1: class and method name of `SodiumChunkRendererMixin` (wrong names: the terrain is drawn for nothing, only slower; a method that is not static: the game may fail when the class loads). Not a required target (maintainer, 2026-12-26): does not block a release | not run | not run |
| 445 | Compatibility mod: Continuity for 1.21 (models by place), alone and with Sodium | compat-mods.md, lesson 9 |  | not checked — needs the mod's jar; the code is 1.20.1's | not run | not run |
| 446 | Compatibility mod: Distant Horizons for 1.21.1 (its LOD data, far terrain) | compat-mods.md |  | not checked — needs the mod's jar; the code is the main Bridge's. Not a required target (maintainer, 2026-12-26): does not block a release | not run | not run |
| 447 | Window modes: renderer window, Minecraft window (shared frame), fullscreen, and switching between them | checklist.md |  | done differently — RendererWindow + the port's own borderless fullscreen (BorderlessWindowMixin) | not run | not run |
| 448 | Pausing a single player game with entities, the hand and particles moving | checklist.md |  | done — lesson 10 | not run | not run |
| 449 | Frame rate and GPU work with and without the renderer | checklist.md |  | done — drop point VertexBufferMixin, PerfRecording present | not run | not run |
