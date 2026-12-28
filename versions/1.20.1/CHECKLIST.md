# Checklist — Minecraft 1.20.1 port

Built from: the maintainer's tree, 2026-12-13
Main Bridge: Minecraft 26.3, Beta0.3.1-patch2, handshake 0.3.1, API v4
Rows: 437. Built by the porting skill's rules (reference/checklist.md, section 2), by a script; the counts below were checked by hand.

Audit (stage 4): 437 of 437 rows — done 397, done differently 35, limitation 5, gap 0 (one in `EntityCapture` found and fixed 2026-12-26). The 26 rows new or changed since 2026-12-11 (exposure view, its settings, the HUD left out behind it, the renderer's start arguments, two lessons) were audited by reading both sources on 2026-12-13; the others keep their audit.

Counts:
- lang en_us.json: 229 keys = 185 in 108 rows (kinds screen, button, option, chat, toast, perf, inspect, translators, hud) + 37 setting values (preset, quality, upscalerMode, fog, cloud, farMode, distance: sub-checks of their setting rows) + 7 section labels (`header.*`: checked with their screen)
- TmcgiSettings (keys it writes): 54 keys, 54 rows
- BridgeConfig (keys it writes; the other saved settings file): 14 keys, 14 rows (its 15th setProperty is store(key, value), which no code calls: no key of its own)
- Commands (/tmcgi): 3 subcommands, 3 rows
- Platform classes (outside api/core, mixin package counted under mixins): 68 classes, 68 rows
- Start arguments of the renderer (RendererLauncher): 12 arguments, 12 rows
- Mixins (tmcgi_ue_bridge.mixins.json): 22 mixins, 22 rows (the port has 39; the extra ones are mapped in the audit)
- Resource kinds the export reads: 15 kinds, 15 rows (each found in the main source: the class is in the Source column)
- Protocol (core.BridgeProtocol; UeInput for the window input frames): 46 frame types sent + 16 handled + 7 input frames handled = 69 rows (constants that are not frame types left out: EMPTY_AIR, EMPTY_BURIED, FLUID_TINT_INDEX, GRID, OVERLAY_FOCUSED, OVERLAY_MINIMIZED, OVERLAY_SHOWN, VERSION)
- API: TranslatorRegistry public members called by platform code: 26 public members, 22 called by platform code = 22 rows (not called by platform code: claimantId, translators, isActive, fail)
- API: the two forms (Translator methods): 10 with V2, 10 rows; 9 of them have an older form, 9 rows; the 23 others have no axes, rotation or length
- API channels and diagnostics: 4 channels + 3 diagnostics = 7 rows
- In game only (lessons, compatibility mods, window modes, pause, performance): 17 lessons + 7 others = 24 rows; every row is tested on each platform (macOS, Windows)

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
| 71 | `toast.openGl` "TMCGI: Minecraft is using OpenGL" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | limitation — goes with BackendNotice: 1.20.1 draws with OpenGL only, no backend to switch to | not run | not run |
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
| 180 | Class `ApiFrame` | platform code | ApiFrame.java | done — ApiFrame (133 lines; main 133) | not run | not run |
| 181 | Class `BackendNotice` | platform code | no class of this name: map in the audit | limitation — notice about OpenGL vs Vulkan; 1.20.1 draws with OpenGL only (trait: graphics backend choice) | not run | not run |
| 182 | Class `BlockBreakExport` | platform code | BlockBreakExport.java | done — BlockBreakExport (64 lines; main 64) | not run | not run |
| 183 | Class `BlockExport` | platform code | BlockExport.java | done differently — BlockExport: 3 1.20.1 PORT note(s) | not run | not run |
| 184 | Class `BlockStateNames` | platform code | BlockStateNames.java | done — BlockStateNames (46 lines; main 46) | not run | not run |
| 185 | Class `BridgeConfig` | platform code | BridgeConfig.java | done — BridgeConfig (117 lines; main 117) | not run | not run |
| 186 | Class `ChunkCache` | platform code | ChunkCache.java | done — ChunkCache (268 lines; main 269) | not run | not run |
| 187 | Class `ChunkPreloader` | platform code | ChunkPreloader.java | done — ChunkPreloader (584 lines; main 581) | not run | not run |
| 188 | Class `CycleButtons` | platform code | CycleButtons.java | done differently — CycleButtons: 1 1.20.1 PORT note(s) | not run | not run |
| 189 | Class `DhLodSource` | platform code | DhLodSource.java | done — DhLodSource (320 lines; main 320) | not run | not run |
| 190 | Class `DhProbe` | platform code | DhProbe.java | done — DhProbe (345 lines; main 345) | not run | not run |
| 191 | Class `DhSupport` | platform code | DhSupport.java | done — DhSupport (66 lines; main 66) | not run | not run |
| 192 | Class `DrawWatch` (has PORTING SHEET) | platform code | DrawWatch.java | done — DrawWatch (54 lines; main 54) | not run | not run |
| 193 | Class `DynamicLights` | platform code | DynamicLights.java | done — DynamicLights (135 lines; main 137) | not run | not run |
| 194 | Class `EmitterColor` | platform code | EmitterColor.java | done — EmitterColor (253 lines; main 265) | not run | not run |
| 195 | Class `EntityCapture` (has PORTING SHEET) | platform code | EntityCapture.java | done differently — EntityCapture: 3 1.20.1 PORT note(s). Gap fixed 2026-12-26 (build f6ea390d…): `ModelPart.skipDraw` was not looked at (warden) | not run | not run |
| 196 | Class `EntityCensus` | platform code | EntityCensus.java | done differently — EntityCensus (1.20.1): counts Minecraft's own calls of the world's drawing at their start, EntityCapture's run left out (PORT note) | not run | not run |
| 197 | Class `ExtraViews` | platform code | ExtraViews.java | done — ExtraViews (162 lines; main 162) | not run | not run |
| 198 | Class `FarLights` | platform code | FarLights.java | done — FarLights (405 lines; main 404) | not run | not run |
| 199 | Class `FogWeather` | platform code | FogWeather.java | done differently — FogWeather: 1 1.20.1 PORT note(s) | not run | not run |
| 200 | Class `FrameRateHud` | platform code | FrameRateHud.java | done — FrameRateHud (61 lines; main 63) | not run | not run |
| 201 | Class `FrameShare` | platform code | FrameShare.java | done — FrameShare (349 lines; main 328) | not run | not run |
| 202 | Class `HiddenParticles` | platform code | HiddenParticles.java | done — HiddenParticles (38 lines; main 38) | not run | not run |
| 203 | Class `Inspector` (has PORTING SHEET) | platform code | Inspector.java | done — Inspector (248 lines; main 248) | not run | not run |
| 204 | Class `JfrProfile` | platform code | JfrProfile.java | done — the same as the main Bridge; JFR in Java 17; owners by jar and by package (net.minecraft. also with intermediary names); thread names "Render thread", "Server thread" as on 1.20.1 | not run | not run |
| 205 | Class `LabelExport` | platform code | LabelExport.java | done — LabelExport (225 lines; main 225) | not run | not run |
| 206 | Class `LatencyProbe` | platform code | LatencyProbe.java | done — LatencyProbe (328 lines; main 328) | not run | not run |
| 207 | Class `LodColors` | platform code | LodColors.java | done differently — LodColors: 2 1.20.1 PORT note(s) | not run | not run |
| 208 | Class `LodManager` | platform code | LodManager.java | done — LodManager (1088 lines; main 1088) | not run | not run |
| 209 | Class `LodPalette` | platform code | LodPalette.java | done — LodPalette (118 lines; main 118) | not run | not run |
| 210 | Class `MacActivity` | platform code | MacActivity.java | done — MacActivity (100 lines; main 83) | not run | not run |
| 211 | Class `McUiScreen` | platform code | McUiScreen.java | done — McUiScreen (266 lines; main 276) | not run | not run |
| 212 | Class `ParticleCapture` | platform code | ParticleCapture.java | done differently — ParticleCapture: 1 1.20.1 PORT note(s) | not run | not run |
| 213 | Class `ParticleTypes` | platform code | ParticleTypes.java | done — ParticleTypes (31 lines; main 32) | not run | not run |
| 214 | Class `PerfRecording` | platform code | PerfRecording.java | done — diff with the main Bridge: 5 lines, 1.20.1 API names only (setScreen, screen, getName, ClickEvent, addMessage); frame time from Minecraft.getFrameTimeNs (checked in the 1.20.1 jar) | not run | not run |
| 215 | Class `RendererLauncher` | platform code | RendererLauncher.java | done differently — RendererLauncher: 1 1.20.1 PORT note(s) | not run | not run |
| 216 | Class `RendererMessages` | platform code | RendererMessages.java | done — RendererMessages (57 lines; main 57) | not run | not run |
| 217 | Class `RendererWindow` | platform code | RendererWindow.java | done differently — RendererWindow: 1 1.20.1 PORT note(s) | not run | not run |
| 218 | Class `SectionTracker` | platform code | SectionTracker.java | done — SectionTracker (1198 lines; main 1191) | not run | not run |
| 219 | Class `TextureScaler` | platform code | TextureScaler.java | done — TextureScaler (101 lines; main 101) | not run | not run |
| 220 | Class `TmcgiExposure` | platform code | TmcgiExposure.java | done — same file in both | not run | not run |
| 221 | Class `TmcgiLutPicker` | platform code | TmcgiLutPicker.java | done — TmcgiLutPicker (68 lines; main 68) | not run | not run |
| 222 | Class `TmcgiPostProcessScreen` | platform code | TmcgiPostProcessScreen.java | done — TmcgiPostProcessScreen (32 lines; main 33) | not run | not run |
| 223 | Class `TmcgiRenderScreen` | platform code | TmcgiRenderScreen.java | done differently — TmcgiRenderScreen: 1 1.20.1 PORT note(s) | not run | not run |
| 224 | Class `TmcgiSettings` | platform code | TmcgiSettings.java | done differently — TmcgiSettings: 1 1.20.1 PORT note(s) | not run | not run |
| 225 | Class `TmcgiSettingsScreen` | platform code | TmcgiSettingsScreen.java | done — TmcgiSettingsScreen (147 lines; main 148) | not run | not run |
| 226 | Class `TmcgiTerrainScreen` | platform code | TmcgiTerrainScreen.java | done — TmcgiTerrainScreen (137 lines; main 138) | not run | not run |
| 227 | Class `TmcgiTranslatorsScreen` | platform code | TmcgiTranslatorsScreen.java | done — TmcgiTranslatorsScreen (54 lines; main 55) | not run | not run |
| 228 | Class `TmcgiUeBridgeClient` | platform code | TmcgiUeBridgeClient.java | done differently — TmcgiUeBridgeClient: 1 1.20.1 PORT note(s) | not run | not run |
| 229 | Class `TmcgiUnrealEngineScreen` | platform code | TmcgiUnrealEngineScreen.java | done — TmcgiUnrealEngineScreen (47 lines; main 48) | not run | not run |
| 230 | Class `TmcgiWeatherScreen` | platform code | TmcgiWeatherScreen.java | done — TmcgiWeatherScreen (44 lines; main 45) | not run | not run |
| 231 | Class `TranslatorNotice` | platform code | TranslatorNotice.java | done — TranslatorNotice (32 lines; main 32) | not run | not run |
| 232 | Class `Translators` (has PORTING SHEET) | platform code | Translators.java | done — Translators (163 lines; main 163) | not run | not run |
| 233 | Class `UeInput` | platform code | UeInput.java | done differently — UeInput: 1 1.20.1 PORT note(s) | not run | not run |
| 234 | Class `UiCapture` | platform code | UiCapture.java | done — UiCapture (168 lines; main 134) | not run | not run |
| 235 | Class `VersionNotice` | platform code | VersionNotice.java | done — VersionNotice (59 lines; main 58) | not run | not run |
| 236 | Class `platform/CustomGeometryRecorder` (has PORTING SHEET) | platform code | no class of this name: map in the audit | done differently — EntityCapture records vertices drawn into its buffers as meshes per render type (flushMeshes, core MeshCache) | not run | not run |
| 237 | Class `platform/RecordingVertexConsumer` (has PORTING SHEET) | platform code | platform/RecordingVertexConsumer.java | done — platform/RecordingVertexConsumer (100 lines; main 68) | not run | not run |
| 238 | Class `ui/ExposureModel` | platform code | ui/ExposureModel.java | done — same file in both | not run | not run |
| 239 | Class `ui/ExposureView` | platform code | ui/ExposureView.java | done — same file in both | not run | not run |
| 240 | Class `ui/LutPickerModel` | platform code | ui/LutPickerModel.java | done — ui/LutPickerModel (33 lines; main 33) | not run | not run |
| 241 | Class `ui/LutPickerView` | platform code | ui/LutPickerView.java | done — ui/LutPickerView (560 lines; main 560) | not run | not run |
| 242 | Class `ui/UiCanvas` | platform code | ui/UiCanvas.java | done — ui/UiCanvas (61 lines; main 61) | not run | not run |
| 243 | Class `ui/UiHost` | platform code | ui/UiHost.java | done — ui/UiHost (29 lines; main 29) | not run | not run |
| 244 | Class `ui/UiKey` | platform code | ui/UiKey.java | done — ui/UiKey (11 lines; main 11) | not run | not run |
| 245 | Class `ui/UiText` | platform code | ui/UiText.java | done — ui/UiText (49 lines; main 49) | not run | not run |
| 246 | Class `ui/UiTextField` | platform code | ui/UiTextField.java | done — ui/UiTextField (153 lines; main 153) | not run | not run |
| 247 | Class `ui/UiView` | platform code | ui/UiView.java | done — ui/UiView (67 lines; main 67) | not run | not run |
| 248 | The renderer is started with `-windowed` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 249 | The renderer is started with `-TMCGIOverlay` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 250 | The renderer is started with `-ResX=` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 251 | The renderer is started with `-ResY=` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 252 | The renderer is started with `-TMCGIBridgeFrameShare` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 253 | The renderer is started with `-RenderOffScreen` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 254 | The renderer is started with `-NoSound` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 255 | The renderer is started with `-TMCGIParentPid=` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 256 | The renderer is started with `-noraytracing` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 257 | The renderer is started with `-ini:Engine:[SystemSettings]:Metal.Bindless.ResourceDescriptorHeapSize=16777216` (macOS only) | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 258 | The renderer is started with `-rhiparallel` (macOS only) | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 259 | The renderer is started with `-traceautostart=0` | RendererLauncher | RendererLauncher | done — same argument under the same condition (both `RendererLauncher` read line by line) | not run | not run |
| 260 | Mixin `LevelChunkMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target LevelChunk.class; injection points 1 (main 1) | not run | not run |
| 261 | Mixin `GameRendererMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | same name | done differently — same target GameRenderer.class; injection points 6 (main 6); PORT notes | not run | not run |
| 262 | Mixin `HudMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — `GuiHudMixin` at `Gui.render`: 1.20.1 draws the HUD and the debug screen there | not run | not run |
| 263 | Mixin `MinecraftMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — frame start only; isWindowActive in MinecraftFocusMixin; 26.3's window surface handling (GpuSurface) has no counterpart on OpenGL 1.20.1 (PORT note) | not run | not run |
| 264 | Mixin `InputConstantsMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — grabOrReleaseMouse (one method on 1.20.1) and isKeyDown | not run | not run |
| 265 | Mixin `SubmitNodeStorageMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — census injections in EntityRenderDispatcherMixin, BlockEntityRenderDispatcherMixin, EntityRendererMixin, ItemRendererMixin, FontMixin, ParticleEngineMixin, and the new MobRendererMixin, BlockRenderDispatcherMixin (no custom geometry call on 1.20.1) | not run | not run |
| 266 | Mixin `ParticleEngineMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target ParticleEngine.class; injection points 2 (main 2) | not run | not run |
| 267 | Mixin `OptionsScreenMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target OptionsScreen.class; injection points 1 (main 1) | not run | not run |
| 268 | Mixin `FrontendRenderPassMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — VertexBufferMixin (drop point: VertexBuffer.draw / drawWithShader); Sodium: SodiumChunkRendererMixin | not run | not run |
| 269 | Mixin `FrontendCommandEncoderMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — VertexBufferMixin (1.20.1 has no render passes to skip) | not run | not run |
| 270 | Mixin `WindowAccessor`: the port's injection point for the same purpose | mixins.json | same name | done — same target Window.class; injection points 2 (main 2) | not run | not run |
| 271 | Mixin `WindowMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — same target Window.class; injection points 2 (main 3) | not run | not run |
| 272 | Mixin `TextInputManagerAccessor`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | limitation — 1.20.1 has no TextInputManager (trait: text input); typing works | not run | not run |
| 273 | Mixin `BiomeManagerAccessor`: the port's injection point for the same purpose | mixins.json | same name | done — same target BiomeManager.class; injection points 1 (main 1) | not run | not run |
| 274 | Mixin `ChunkMapInvoker`: the port's injection point for the same purpose | mixins.json | same name | done — same target ChunkMap.class; injection points 1 (main 1) | not run | not run |
| 275 | Mixin `ProtoChunkTicksMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — same target ProtoChunkTicks.class; injection points 1 (main 1); PORT notes | not run | not run |
| 276 | Mixin `FramerateLimitTrackerMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | limitation — 1.20.1 has no inactivity frame rate limit (trait); pause on lost focus handled by MinecraftFocusMixin | not run | not run |
| 277 | Mixin `ParticleMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target Particle.class; injection points 0 (main 0) | not run | not run |
| 278 | Mixin `SingleQuadParticleMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — ParticleEngineMixin + ParticleMixin give each particle its type; ParticleCapture uses it while drawing per render type | not run | not run |
| 279 | Mixin `QuadParticleRenderStateMixin`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — no QuadParticleRenderState; ParticleCapture records per particle (ParticleTypes.Holder) | not run | not run |
| 280 | Mixin `EntityRenderDispatcherMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — same target EntityRenderDispatcher.class; injection points 3 (main 1); PORT notes | not run | not run |
| 281 | Mixin `BlockEntityRenderDispatcherMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same target BlockEntityRenderDispatcher.class; injection points 1 (main 1) | not run | not run |
| 282 | Resources: Block models: the quads of every block state, models that change by place included | export: BlockExport, EntityCapture, LodManager | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done differently — BlockExport: BakedModel.getQuads, models by place through FabricBakedModel.emitBlockQuads into PlacedContext (+ ForwardingBakedModelMixin) | not run | not run |
| 283 | Resources: Block textures with their `.mcmeta` animation | export: EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done — BlockExport, EntityCapture, TextureScaler read `.mcmeta` | not run | not run |
| 284 | Resources: labPBR normal maps `_n` | export: BlockExport, EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done — BlockExport, EntityCapture | not run | not run |
| 285 | Resources: labPBR specular maps `_s` | export: BlockExport, EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done — BlockExport, EntityCapture | not run | not run |
| 286 | Resources: Atlas sources (`atlases/*.json`): sprites not at `textures/<name>.png` | export: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 287 | Resources: Item models drawn by entities, block entities and the hand | export: EntityCapture, SubmitNodeStorageMixin | EntityCapture, EntityCensus, ItemRendererMixin | done differently — ItemRendererMixin (renderModelLists into the capture buffers) instead of submitItem | not run | not run |
| 288 | Resources: Entity textures (`textures/...png`) | export: BlockExport, EntityCapture | ApiFrame, BlockBreakExport, BlockEntityRenderDispatcherMixin +13 | done — EntityCapture, BlockExport, BlockBreakExport | not run | not run |
| 289 | Resources: Particle textures and atlases, a mod particle's own texture | export: EntityCapture, ParticleCapture, ParticleTypes | EntityCapture, ParticleCapture, ParticleTypes +2 | done differently — ParticleCapture: atlases, and a mod render type's texture found by running its begin (RenderSystemMixin) | not run | not run |
| 290 | Resources: Fluid sprites and colour | export: BlockExport, DynamicLights, EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done differently — Fabric FluidRenderHandler (BlockExport, SectionTracker) instead of FluidModel | not run | not run |
| 291 | Resources: Block tints (tinted or not, world tint per block) | export: BlockExport, EmitterColor, EntityCapture | BlockExport, EntityCapture, ForwardingBakedModelMixin +3 | done differently — BlockColor providers, tinted = a provider registered (BlockExport, SectionTracker; lesson 8) | not run | not run |
| 292 | Resources: Block breaking textures `destroy_stage_*` | export: BlockBreakExport | BlockBreakExport, TmcgiUeBridgeClient | done — BlockBreakExport | not run | not run |
| 293 | Resources: Fire textures (`fire_0`, `fire_1`) | export: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 294 | Resources: Fonts: text and name tags made into images | export: EntityCapture, LabelExport | EntityCapture, LabelExport | done differently — FontMixin (Font.drawInBatch into the buffers) + LabelExport, instead of submitText | not run | not run |
| 295 | Resources: Emitter colour from a block's sprite pixels | export: DynamicLights, EmitterColor, FarLights | DynamicLights, EmitterColor, FarLights +2 | done — EmitterColor (DynamicLights, SectionTracker, LodManager, FarLights) | not run | not run |
| 296 | Resources: A change of resource packs in a running game: everything above sent again | export: ChunkCache, ChunkMapInvoker, ChunkPreloader | ChunkCache, ChunkMapInvoker, ChunkPreloader +8 | done — resource reload handled (TmcgiUeBridgeClient, ChunkPreloader, LodManager) | not run | not run |

## Protocol

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 297 | Sends `HELLO` (1) — written by BridgeProtocol.hello | BridgeProtocol; main: VersionNotice | VersionNotice | done — VersionNotice | not run | not run |
| 298 | Sends `SECTION` (2) — written by BridgeProtocol.section | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 299 | Sends `SECTION_REMOVE` (3) — written by BridgeProtocol.sectionRemove | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 300 | Sends `POSE` (4) — written by BridgeProtocol.pose | BridgeProtocol; main: EntityCapture, TmcgiUeBridgeClient | EntityCapture, TmcgiUeBridgeClient | done — EntityCapture, TmcgiUeBridgeClient | not run | not run |
| 301 | Sends `CHUNK_REMOVE` (5) — written by BridgeProtocol.chunkRemove | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 302 | Sends `CLEAR` (6) — written by BridgeProtocol.clear | BridgeProtocol; main: LodManager, SectionTracker | LodManager, SectionTracker | done — LodManager, SectionTracker | not run | not run |
| 303 | Sends `UI` (7) — written by BridgeProtocol.ui | BridgeProtocol; main: UiCapture | UiCapture | done — UiCapture | not run | not run |
| 304 | Sends `CURSOR` (8) — written by BridgeProtocol.cursor | BridgeProtocol; main: TmcgiUeBridgeClient | TmcgiUeBridgeClient | done — TmcgiUeBridgeClient | not run | not run |
| 305 | Sends `RESOLUTION` (9) — written by BridgeProtocol.resolution | BridgeProtocol; main: TmcgiUeBridgeClient | TmcgiUeBridgeClient | done — TmcgiUeBridgeClient | not run | not run |
| 306 | Sends `CUBE` (10) | BridgeProtocol; main: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 307 | Sends `TEXTURE` (11) | BridgeProtocol; main: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 308 | Sends `ENTITIES` (12) | BridgeProtocol; main: EntityCapture, Inspector, TmcgiUeBridgeClient | EntityCapture, Inspector, TmcgiUeBridgeClient | done — EntityCapture, Inspector, TmcgiUeBridgeClient | not run | not run |
| 309 | Sends `WEATHER` (13) — written by BridgeProtocol.weather | BridgeProtocol; main: FogWeather, TmcgiUeBridgeClient | FogWeather, TmcgiUeBridgeClient | done — FogWeather, TmcgiUeBridgeClient | not run | not run |
| 310 | Sends `LIGHTNING` (14) — written by BridgeProtocol.lightning | BridgeProtocol; main: ApiFrame, EntityCapture | ApiFrame, EntityCapture | done — ApiFrame, EntityCapture | not run | not run |
| 311 | Sends `EMISSION` (15) — written by BridgeProtocol.emission | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 312 | Sends `BLOCK_LIGHT` (16) — written by BridgeProtocol.blockLight | BridgeProtocol; main: TmcgiUeBridgeClient | not sent: PORT note in TmcgiUeBridgeClient (1.20.1 has no block light tint; a limitation in PORT-STATUS.md) | limitation — 1.20.1 has no block light tint of the dimension (PORT note, TmcgiUeBridgeClient) | not run | not run |
| 313 | Sends `HEIGHTMAP` (17) — written by BridgeProtocol.heightmap | BridgeProtocol; main: SectionTracker | SectionTracker | done — SectionTracker | not run | not run |
| 314 | Sends `BLOCK_TEXTURE` (18) — written by BridgeProtocol.blockTexture | BridgeProtocol; main: BlockBreakExport, BlockExport | BlockBreakExport, BlockExport | done — BlockBreakExport, BlockExport | not run | not run |
| 315 | Sends `BLOCK_MODEL` (19) — written by BridgeProtocol.blockModel | BridgeProtocol; main: BlockExport | BlockExport | done — BlockExport | not run | not run |
| 316 | Sends `PARTICLES` (20) | BridgeProtocol; main: HiddenParticles, ParticleCapture | HiddenParticles, ParticleCapture | done — HiddenParticles, ParticleCapture | not run | not run |
| 317 | Sends `ATLAS` (21) | BridgeProtocol; main: ParticleCapture | ParticleCapture | done — ParticleCapture | not run | not run |
| 318 | Sends `BLOCK_BREAK` (23) — written by BridgeProtocol.blockBreak | BridgeProtocol; main: BlockBreakExport | BlockBreakExport | done — BlockBreakExport | not run | not run |
| 319 | Sends `SETTINGS` (22) — written by BridgeProtocol.settings | BridgeProtocol; main: TmcgiExposure, TmcgiSettings, TmcgiUeBridgeClient | TmcgiExposure, TmcgiSettings, TmcgiUeBridgeClient | done — `TmcgiExposure`, `TmcgiSettings`, `TmcgiUeBridgeClient` | not run | not run |
| 320 | Sends `LOD_PALETTE` (24) | BridgeProtocol; main: LodPalette | LodPalette | done — LodPalette | not run | not run |
| 321 | Sends `LOD_TILE` (25) — written by BridgeProtocol.lodTile, BridgeProtocol.lodTileRemove | BridgeProtocol; main: LodManager | LodManager | done — LodManager | not run | not run |
| 322 | Sends `LOD_VIEW` (26) — written by BridgeProtocol.lodView | BridgeProtocol; main: LodManager, TmcgiSettings, TmcgiTerrainScreen | LodManager, TmcgiSettings, TmcgiTerrainScreen | done — LodManager, TmcgiSettings, TmcgiTerrainScreen | not run | not run |
| 323 | Sends `LOD_TEXTURES` (27) | BridgeProtocol; main: LodPalette | LodPalette | done — LodPalette | not run | not run |
| 324 | Sends `DYNAMIC_LIGHTS` (28) — written by BridgeProtocol.dynamicLights | BridgeProtocol; main: DynamicLights | DynamicLights | done — DynamicLights | not run | not run |
| 325 | Sends `TEXT_INPUT` (29) — written by BridgeProtocol.textInput | BridgeProtocol; main: RendererWindow | RendererWindow | done — RendererWindow | not run | not run |
| 326 | Sends `WINDOW_MODE` (30) — written by BridgeProtocol.windowMode | BridgeProtocol; main: RendererWindow | RendererWindow | done — RendererWindow | not run | not run |
| 327 | Sends `WINDOW_FRONT` (31) — written by BridgeProtocol.windowFront | BridgeProtocol; main: RendererWindow | RendererWindow | done — RendererWindow | not run | not run |
| 328 | Sends `PERF` (32) — written by BridgeProtocol.perf | BridgeProtocol; main: PerfRecording | PerfRecording | done — PerfRecording | not run | not run |
| 329 | Sends `DIMENSION` (33) — written by BridgeProtocol.dimension | BridgeProtocol; main: ChunkPreloader, TmcgiUeBridgeClient | ChunkPreloader, TmcgiUeBridgeClient | done — ChunkPreloader, TmcgiUeBridgeClient | not run | not run |
| 330 | Sends `OVERLAY` (34) — written by BridgeProtocol.overlay | BridgeProtocol; main: RendererWindow | RendererWindow | done — RendererWindow | not run | not run |
| 331 | Sends `FAR_LIGHTS` (35) — written by BridgeProtocol.farLights, BridgeProtocol.farLightsClear | BridgeProtocol; main: FarLights | FarLights | done — FarLights | not run | not run |
| 332 | Sends `LOD_NAMES` (36) — written by BridgeProtocol.lodNames | BridgeProtocol; main: LodManager | LodManager | done — LodManager | not run | not run |
| 333 | Sends `FAR_WORLD` (37) — written by BridgeProtocol.farWorld | BridgeProtocol; main: ChunkCache, LodManager | ChunkCache, LodManager | done — ChunkCache, LodManager | not run | not run |
| 334 | Sends `GEN_STATE` (38) — written by BridgeProtocol.genState | BridgeProtocol; main: ChunkPreloader | ChunkPreloader | done — ChunkPreloader | not run | not run |
| 335 | Sends `BIOME_COLORS` (39) — written by BridgeProtocol.biomeColors | BridgeProtocol; main: LodColors, LodManager | LodColors, LodManager | done — LodColors, LodManager | not run | not run |
| 336 | Sends `API_LIGHTS` (40) — written by LightStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — ApiFrame | not run | not run |
| 337 | Sends `VIEWS` (41) — written by ViewStore.frame | BridgeProtocol; main: ApiFrame, ExtraViews | ApiFrame, ExtraViews | done — ApiFrame, ExtraViews | not run | not run |
| 338 | Sends `BLOCK_INFO` (42) — written by BridgeProtocol.blockInfo | BridgeProtocol; main: BlockExport, LodManager, SectionTracker | BlockExport, LodManager, SectionTracker | done — BlockExport, LodManager, SectionTracker | not run | not run |
| 339 | Sends `EFFECTS` (43) — written by EffectStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — ApiFrame | not run | not run |
| 340 | Sends `CLOTH` (45) — written by ClothStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — ApiFrame | not run | not run |
| 341 | Sends `SCENE_QUERY` (46) — written by BridgeProtocol.sceneQuery | BridgeProtocol; main: core only | core only (shared) | done — core's SceneQueryStore through the link ApiFrame sets, as the main Bridge | not run | not run |
| 342 | Sends `DYNAMIC_TEXTURE` (44) — written by BridgeProtocol.dynamicTextureDefine, BridgeProtocol.dynamicTexturePixels, BridgeProtocol.dynamicTextureRemove | BridgeProtocol; main: EntityCapture | EntityCapture | done — EntityCapture | not run | not run |
| 343 | Handles `LOOK_REQUEST` (0x98) from the renderer | BridgeProtocol | LodManager, RendererMessages | done — LodManager, RendererMessages | not run | not run |
| 344 | Handles `GEN_REQUEST` (0x99) from the renderer | BridgeProtocol | ChunkPreloader, RendererMessages | done — ChunkPreloader, RendererMessages | not run | not run |
| 345 | Handles `BIOME_REQUEST` (0x9A) from the renderer | BridgeProtocol | LodManager, RendererMessages | done — LodManager, RendererMessages | not run | not run |
| 346 | Handles `SCENE_RESULT` (0x9E) from the renderer | BridgeProtocol | RendererMessages | done — RendererMessages; callbacks at ApiFrame and the client tick, as the main Bridge | not run | not run |
| 347 | Handles `VIEW_MEMORY` (0x9C) from the renderer | BridgeProtocol | ExtraViews, RendererMessages | done — ExtraViews, RendererMessages | not run | not run |
| 348 | Handles `WINDOW` (0x80) from the renderer | BridgeProtocol | RendererLauncher, RendererWindow | done — RendererLauncher, RendererWindow | not run | not run |
| 349 | Handles `STATUS` (0x91) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — RendererMessages, TmcgiSettings | not run | not run |
| 350 | Handles `SECTIONS_HANDLED` (0x92) from the renderer | BridgeProtocol | core (shared) | done — core (shared) | not run | not run |
| 351 | Handles `FRAME_RATES` (0x93) from the renderer | BridgeProtocol | FrameRateHud, RendererMessages | done — FrameRateHud, RendererMessages | not run | not run |
| 352 | Handles `FRAME_MEMORY` (0x94) from the renderer | BridgeProtocol | FrameShare, RendererMessages | done — FrameShare, RendererMessages | not run | not run |
| 353 | Handles `PERF_STATE` (0x95) from the renderer | BridgeProtocol | PerfRecording, RendererMessages | done — PerfRecording, RendererMessages | not run | not run |
| 354 | Handles `LUTS` (0x96) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — RendererMessages, TmcgiSettings | not run | not run |
| 355 | Handles `PRESENTED` (0x97) from the renderer | BridgeProtocol | LatencyProbe, RendererMessages, TmcgiUeBridgeClient | done — LatencyProbe, RendererMessages, TmcgiUeBridgeClient | not run | not run |
| 356 | Handles `POSE_TAKEN` (0x9B) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings, TmcgiUeBridgeClient | done — RendererMessages, TmcgiSettings, TmcgiUeBridgeClient | not run | not run |
| 357 | Handles `CAPABILITIES` (0x90) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — RendererMessages, TmcgiSettings | not run | not run |
| 358 | Handles `RENDERER_HELLO` (0x9D) from the renderer | BridgeProtocol | RendererMessages, VersionNotice | done — RendererMessages, VersionNotice | not run | not run |
| 359 | Handles the renderer window's input `KEY` (0x81) | UeInput | UeInput | done — UeInput | not run | not run |
| 360 | Handles the renderer window's input `CHAR` (0x82) | UeInput | UeInput | done — UeInput | not run | not run |
| 361 | Handles the renderer window's input `BUTTON` (0x83) | UeInput | UeInput | done — UeInput | not run | not run |
| 362 | Handles the renderer window's input `MOVE` (0x84) | UeInput | UeInput | done — UeInput | not run | not run |
| 363 | Handles the renderer window's input `SCROLL` (0x85) | UeInput | UeInput | done — UeInput | not run | not run |
| 364 | Handles the renderer window's input `TEXT` (0x86) | UeInput | UeInput | done — UeInput | not run | not run |
| 365 | Handles the renderer window's input `PREEDIT` (0x87) | UeInput | UeInput | done — UeInput | not run | not run |

## API

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 366 | `TranslatorRegistry.blockColors`: called at 4 place(s) in the main Bridge | TranslatorRegistry | 4 place(s) | done — called at 4 place(s), as in the main Bridge | not run | not run |
| 367 | `TranslatorRegistry.refreshBlockColors`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 368 | `TranslatorRegistry.looks`: called at 5 place(s) in the main Bridge | TranslatorRegistry | 5 place(s) | done — called at 5 place(s), as in the main Bridge | not run | not run |
| 369 | `TranslatorRegistry.refreshLooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 370 | `TranslatorRegistry.rendererShowing`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 371 | `TranslatorRegistry.isEmpty`: called at 5 place(s) in the main Bridge | TranslatorRegistry | 5 place(s) | done — called at 5 place(s), as in the main Bridge | not run | not run |
| 372 | `TranslatorRegistry.register`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — called at 2 place(s), as in the main Bridge | not run | not run |
| 373 | `TranslatorRegistry.setEnabled`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — called at 2 place(s), as in the main Bridge | not run | not run |
| 374 | `TranslatorRegistry.statuses`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — called at 2 place(s), as in the main Bridge | not run | not run |
| 375 | `TranslatorRegistry.apiMismatches`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 376 | `TranslatorRegistry.describe`: called at 3 place(s) in the main Bridge | TranslatorRegistry | 3 place(s) | done — called at 3 place(s), as in the main Bridge | not run | not run |
| 377 | `TranslatorRegistry.claimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 378 | `TranslatorRegistry.geometryClaimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 379 | `TranslatorRegistry.renderTypeClaimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 380 | `TranslatorRegistry.hasPartHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 381 | `TranslatorRegistry.runPartHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 382 | `TranslatorRegistry.hasParticleHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 383 | `TranslatorRegistry.runParticleHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 384 | `TranslatorRegistry.runFrameTasks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 385 | `TranslatorRegistry.hasWeatherProviders`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 386 | `TranslatorRegistry.blendWeather`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 387 | `TranslatorRegistry.endFrame`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — called at 1 place(s), as in the main Bridge | not run | not run |
| 388 | Channel `ENTITIES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture, Inspector | done — EntityCapture, Inspector | not run | not run |
| 389 | Channel `BLOCK_ENTITIES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture, Inspector | done — EntityCapture, Inspector | not run | not run |
| 390 | Channel `CUSTOM_GEOMETRY`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture | done — EntityCapture | not run | not run |
| 391 | Channel `PARTICLES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | HiddenParticles | done — HiddenParticles | not run | not run |
| 392 | Diagnostic `/tmcgi inspect` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — Inspector | not run | not run |
| 393 | Diagnostic `/tmcgi missed` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — Inspector | not run | not run |
| 394 | Diagnostic `/tmcgi translators` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — Inspector | not run | not run |

## API: V2 (Unreal axes, centimetres, full attachment)

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 395 | `Translator.lightV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 396 | `Translator.effectV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 397 | `Translator.clothV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 398 | `Translator.modelV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 399 | `Translator.rigV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 400 | `Translator.rigInstanceV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 401 | `Translator.viewV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 402 | `Translator.screenBufferV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 403 | `Translator.lightningV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 404 | `Translator.sceneQueryV2`: works in game | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |

## API: before V2 (Minecraft axes, blocks)

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 405 | `Translator.light`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 406 | `Translator.effect`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 407 | `Translator.cloth`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 408 | `Translator.model`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 409 | `Translator.rig`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 410 | `Translator.rigInstance`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 411 | `Translator.view`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 412 | `Translator.screenBuffer`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |
| 413 | `Translator.lightning`: unchanged since API v3 | api.Translator | common (shared) | done — shared code; ApiFrame gives it this port's partial tick, positions and body yaw | not run | not run |

## In game only

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 414 | Lesson 1: Reflection by Mojang names on obfuscated versions | lessons.md | applies (found on 1.20.1) | done — access widener for Minecraft members; no reflection by Mojang name (the two unused helpers in EntityCapture removed 2026-12-09) | not run | not run |
| 415 | Lesson 2: Mixin targets | lessons.md | applies (found on 1.20.1) | done — mixins remapped by Loom; mod targets with remap = false (SodiumChunkRendererMixin, ForwardingBakedModelMixin) | not run | not run |
| 416 | Lesson 3: A non-mixin class in the mixin package | lessons.md | applies (found on 1.20.1) | done — the mixin package holds exactly the 38 classes of the mixin config | not run | not run |
| 417 | Lesson 4: Version strings | lessons.md | applies (found on 1.20.1) | done — label Beta0.3.0-patch2 set by the maintainer (not SemVer: Fabric Loader warns); handshake 0.3.0 kept | not run | not run |
| 418 | Lesson 5: Texture names | lessons.md | applies (found on 1.20.1) | done — EntityCapture sends the glint as enchanted_glint_armor | not run | not run |
| 419 | Lesson 6: Fabric convention tags | lessons.md | applies (found on 1.20.1) | done — FogWeather uses the v1 names (c:caves, c:climate_dry, …) with a PORT note | not run | not run |
| 420 | Lesson 7: The renderer's string matches | lessons.md | applies (found on 1.20.1) | done — names checked in stage 4 (PORT-STATUS, Names and compatibility) | not run | not run |
| 421 | Lesson 8: Asking a tint provider without a level | lessons.md | applies (found on 1.20.1) | done — BlockExport decides "tinted" by a registered BlockColor provider | not run | not run |
| 422 | Lesson 9: Models that change by place | lessons.md | applies (found on 1.20.1) | done — BlockExport.PlacedContext + ForwardingBakedModelMixin; faces culled with skipRendering | not run | not run |
| 423 | Lesson 10: Partial tick while paused | lessons.md | applies (found on 1.20.1) | done — one partial tick helper using pausePartialTick while paused (TmcgiUeBridgeClient) | not run | not run |
| 424 | Lesson 11: Overlays that write alpha 1 | lessons.md | applies (found on 1.20.1) | done — GuiVignetteMixin skips the vignette while the renderer's window shows the world (a limitation for the player); `WinScreenMixin` keeps the alpha under the vignette of the end poem (missed at first, found in game) | not run | not run |
| 425 | Lesson 12: Borderless fullscreen | lessons.md | applies (found on 1.20.1) | done — BorderlessWindowMixin; switched on with the renderer's window mode | not run | not run |
| 426 | Lesson 13: Builder calls whose order matters | lessons.md | applies (found on 1.20.1) | done — CycleButtons.of (withValues before withInitialValue), all 14 buttons | not run | not run |
| 427 | Lesson 14: Inspect without its call list | lessons.md | applies (found on 1.20.1) | done — EntityCapture notes every capture point's call for /tmcgi inspect (noteCall) | not run | not run |
| 428 | Lesson 15: Rendering mods that draw past the drop point | lessons.md | applies (found on 1.20.1) | done — SodiumChunkRendererMixin drops Sodium 0.5's terrain draw | not run | not run |
| 429 | Lesson 16: Hiding the HUD behind a screen | lessons.md | applies (found on 1.20.1) | done differently — `GuiHudMixin` | not run | not run |
| 430 | Lesson 17: The renderer's start arguments | lessons.md | applies (found on 1.20.1) | done — launchers compared argument by argument 2026-12-13 | not run | not run |
| 431 | Compatibility mod: Sodium 0.5 (terrain draws dropped, fast paths fall back) | compat-mods.md |  | done — SodiumChunkRendererMixin; fast paths fall back for the recording consumers | not run | not run |
| 432 | Compatibility mod: Sodium 0.5 + Indium with Continuity (models by place) | compat-mods.md, lesson 9 |  | done — models by place go through Fabric's renderer API, which Indium provides with Sodium | not run | not run |
| 433 | Compatibility mod: Distant Horizons for 1.20.1 (its LOD data, far terrain) | compat-mods.md |  | done — DhSupport, DhProbe, DhLodSource present; check the DH API version for 1.20.1 in the test | not run | not run |
| 434 | Compatibility mod: Create (casings and moving parts: models by place, custom geometry) | maintainer |  | done — casings: models by place (ForwardingBakedModelMixin); moving parts: buffer capture | not run | not run |
| 435 | Window modes: renderer window, Minecraft window (shared frame), fullscreen, and switching between them | checklist.md |  | done differently — RendererWindow + the port's own borderless fullscreen (BorderlessWindowMixin) | not run | not run |
| 436 | Pausing a single player game with entities, the hand and particles moving | checklist.md |  | done — lesson 10 | not run | not run |
| 437 | Frame rate and GPU work with and without the renderer | checklist.md |  | done — drop point VertexBufferMixin, PerfRecording present | not run | not run |
