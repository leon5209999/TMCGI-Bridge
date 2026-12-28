# Checklist — Minecraft 1.21.11 port

Built from: the maintainer's tree (Beta0.3.3), 2026-12-27
Main Bridge: Minecraft 26.4.1, Beta0.3.3, handshake 0.3.3, API v4
Rows: 460. Built by the porting skill's rules (reference/checklist.md, section 2), by a script; the counts below were checked by hand.

Counts:
- lang en_us.json: 235 keys = 191 in 109 rows (kinds screen, button, option, chat, toast, perf, inspect, translators, hud) + 37 setting values (preset, quality, upscalerMode, fog, cloud, farMode, distance: sub-checks of their setting rows) + 7 section labels (`header.*`: checked with their screen)
- TmcgiSettings (keys it writes): 55 keys, 55 rows
- BridgeConfig (keys it writes; the other saved settings file): 14 keys, 14 rows (its 15th setProperty is store(key, value), which no code calls: no key of its own)
- Commands (/tmcgi): 3 subcommands, 3 rows
- Platform classes (outside api/core, mixin package counted under mixins): 70 classes, 70 rows
- Start arguments of the renderer (RendererLauncher): 12 arguments, 12 rows
- Mixins (tmcgi_ue_bridge.mixins.json): 23 mixins, 23 rows (the port has 27; the extra ones are mapped in the audit)
- Resource kinds the export reads: 15 kinds, 15 rows (each found in the main source: the class is in the Source column)
- Protocol (core.BridgeProtocol; UeInput for the window input frames): 47 frame types sent + 16 handled + 7 input frames handled = 70 rows (constants that are not frame types left out: EMPTY_AIR, EMPTY_BURIED, FLUID_TINT_INDEX, GRID, OVERLAY_FOCUSED, OVERLAY_MINIMIZED, OVERLAY_SHOWN, VERSION)
- API: TranslatorRegistry public members called by platform code: 26 public members, 22 called by platform code = 22 rows (not called by platform code: claimantId, translators, isActive, fail)
- API: the two forms (Translator methods): 10 with V2, 10 rows; 9 of them have an older form, 9 rows; the 23 others have no axes, rotation or length
- API channels and diagnostics: 4 channels + 3 diagnostics = 7 rows
- In game only (lessons, compatibility mods, window modes, pause, performance): 36 lessons + 5 others = 41 rows; every row is tested on each platform (macOS, Windows)

Columns: **Port: where** is what the script found in the port (a lead, not a verdict). **Audit** (stage 4): done / done differently / limitation / gap. **macOS**, **Windows** (stage 5): passed / failed / not run / limitation / not available here, with the jar hash and the date. Earlier test results (PORT-STATUS.md) were on other builds and do not carry over: every row starts "not run".

## Functions

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 1 | `button.open` "TMCGI Renderer Settings..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 2 | `screen.main` "TMCGI Renderer Settings" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 3 | `screen.render` "Render Settings" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 4 | `screen.weather` "Weather/Exposure Settings" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 5 | `screen.unreal` "Unreal Engine/Bridge Settings" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 6 | `option.preset` "Global Preset" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 7 | `button.weather` "Weather/Exposure Settings..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 8 | `button.render` "Render Settings..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 9 | `button.unreal` "Unreal Engine/Bridge Settings..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 10 | `button.reset` "Reset All to Defaults" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 11 | `option.resolution` "Resolution" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 12 | `option.viewDistance` "View Distance" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 13 | `option.antiAliasingQuality` "Anti-Aliasing Quality" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 14 | `option.shadows` "Shadows" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 15 | `option.globalIllumination` "Global Illumination" (+3 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 16 | `option.reflections` "Reflections" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 17 | `option.postProcessing` "Post Processing" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 18 | `option.textures` "Textures" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 19 | `option.effects` "Effects" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 20 | `option.shading` "Shading" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 21 | `option.antiAliasingMode` "Anti-Aliasing Mode" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 22 | `option.lumen` "Lumen GI" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 23 | `option.megaLights` "MegaLights" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 24 | `option.hardwareRayTracing` "Hardware Ray Tracing" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 25 | `option.restartToApply` "%s (restart to apply)" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 26 | `option.motionBlur` "Motion Blur" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 27 | `option.dynamicLights` "Dynamic Lights" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 28 | `option.translucentLightResolution` "Translucent Light Color" (+4 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 29 | `option.blockLightIntensity` "Block Light Intensity: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 30 | `option.lightLimit` "Light Count Limit" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 31 | `option.lightLimitCount` "Light Count: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 32 | `option.lightShadowCount` "Lights with Shadows: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 33 | `option.lightShadowDistance` "Shadow Cull Distance: %s" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 34 | `option.waitForRenderer` "Frame Sync" (+4 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 35 | `option.rayTracingDistance` "Ray Tracing Distance" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 36 | `option.rayLighting` "Lighting and Reflections" (+5 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 37 | `option.bakeThreads` "Terrain Build Threads: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 38 | `button.restartRenderer` "Restart Renderer (needed for Hardware Ray Tracing)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 39 | `option.clouds` "Volumetric Cloud Quality" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 40 | `option.volumetricFog` "Volumetric Fog" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 41 | `button.exposure` "Exposure Settings..." (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 42 | `option.fogWeather` "Fog Weather" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 43 | `option.fogChance` "Fog Chance" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 44 | `option.statUnit` "Stat Unit (top right)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 45 | `option.engineWarnings` "Engine Warnings (top left)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 46 | `option.bakingDebug` "Baking Debug (top left)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 47 | `option.showFrameRate` "Frame Rate (bottom right)" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 48 | `hud.nativeFps` "Native %s FPS" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 49 | `hud.generatedFps` "Generated %s FPS" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 50 | `button.hideAll` "Hide All" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 51 | `chat.settingsRestart` "[TMCGI] Settings changed: restarting the renderer to apply them..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 52 | `chat.settingsManual` "[TMCGI] Settings changed: the renderer was not started by Minecraft…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 53 | `chat.packsRestart` "[TMCGI] Resource packs changed: restarting the renderer to load the…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 54 | `chat.packsManual` "[TMCGI] Resource packs changed: the renderer was not started by Min…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 55 | `chat.restarting` "[TMCGI] Restarting the renderer..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 56 | `chat.ueWindowNeedsBorderless` "[TMCGI] The Unreal Engine game window works in borderless fullscree…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 57 | `chat.ueWindowNeedsBorderlessManual` "[TMCGI] The Unreal Engine game window works in borderless fullscree…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 58 | `chat.frameMemoryFailed` "[TMCGI] No picture from the renderer: switch "Game window" to Unrea…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 59 | `chat.restartManual` "[TMCGI] The renderer was not started by Minecraft, please restart i…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 60 | `chat.rendererNotFound` "[TMCGI] The Unreal Engine renderer was not found. Please check that…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 61 | `chat.rendererStartFailed` "[TMCGI] The Unreal Engine renderer could not be started. Please che…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 62 | `chat.translatorTooNew` "[TMCGI] Translator %s (%s) needs a newer TMCGI: it needs API %s, th…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 63 | `chat.translatorTooOld` "[TMCGI] Translator %s (%s) is outdated: it was made for API %s, thi…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 64 | `chat.rendererStopped` "[TMCGI] The Unreal Engine renderer stopped unexpectedly. Please che…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 65 | `chat.noRayTracing` "[TMCGI] Hardware ray tracing is not enabled: this system or hardwar…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 66 | `chat.noMegaLights` "[TMCGI] MegaLights cannot be enabled: hardware ray tracing is not i…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 67 | `chat.softwareMegaLights` "[TMCGI] You are using MegaLights in software tracing mode. The resu…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 68 | `option.upscalerQuality` "Upscaling Quality" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 69 | `option.denoiser` "DLSS Ray Reconstruction" (+5 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 70 | `option.frameGeneration` "Frame Generation" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 71 | `option.ueWindow` "Game Window" (+4 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 72 | `toast.openGl` "TMCGI: Minecraft is using OpenGL" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 73 | `button.perfRecord` "Record Performance" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 74 | `perf.start` "Go back to the game now: performance recording starts in 5 seconds …" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 75 | `perf.countdown` "%s..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 76 | `perf.cpu` "Recording started (CPU part, %s seconds). Keep walking and looking …" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 77 | `perf.gpu` "CPU part recorded. Recording the GPU part (%s seconds). Keep walkin…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 78 | `perf.writing` "Recording finished. Writing and packing the files, please wait..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 79 | `perf.done` "Performance recording finished: %s" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 80 | `perf.failed` "Performance recording failed: %s" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 81 | `perf.aborted` "Performance recording stopped: %s" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 82 | `perf.busy` "A performance recording is already running." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 83 | `perf.noRenderer` "The Unreal Engine renderer is not connected, so performance cannot …" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 84 | `perf.noTrace` "This renderer build cannot record a trace; the CPU part records fra…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 85 | `perf.noGpuStats` "This renderer build cannot record the GPU's passes; the GPU part re…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 86 | `perf.reason` "you left the world" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 87 | `button.postProcess` "Post Processing & Effects..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 88 | `screen.postProcess` "Post Processing & Effects" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 89 | `button.lut` "Picture Filter..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 90 | `screen.terrain` "Terrain / Far Terrain Settings" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 91 | `button.terrain` "Terrain / Far Terrain Settings..." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 92 | `option.farMode` "Far Terrain" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 93 | `option.farDistance` "Far Terrain Distance: %s chunks" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 94 | `option.farThreads` "Far Terrain Threads: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 95 | `option.farLightIntensity` "Far Light Brightness: %s" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 96 | `option.farPreload` "Allow Terrain Preloading" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 97 | `inspect.written` "Written: %s" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 98 | `inspect.failed` "Could not write the report: %s" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 99 | `inspect.missed_started` "Collecting what TMCGI does not capture for %s s…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 100 | `inspect.no_translators` "No translator is registered." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 101 | `button.translators` "Translators..." (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 102 | `screen.translators` "Translators" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 103 | `translators.none` "No translator mod is installed." | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 104 | `translators.state` "On" (+4 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 105 | `translators.health` "%s ms a frame (peak %s), models %s/%s, parts %s, lights %s, views %…" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 106 | `translators.lastError` "Last error: %s" | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 107 | `toast.version` "TMCGI: mod and renderer versions do not match" (+2 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 108 | `option.sceneQueries` "Scene queries" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 109 | `option.sceneQueryBudget` "Scene query budget: %sk segments a frame" (+1 sub-checks: tooltip, values or parts) | lang en_us | keys in both lang files | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 110 | Saved setting `weather.cloudMode`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 111 | Saved setting `weather.volumetricFog`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 112 | Saved setting `weather.sunIntensity`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 113 | Saved setting `weather.highlightContrast`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 114 | Saved setting `weather.shadowContrast`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 115 | Saved setting `weather.exposureCompensation`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 116 | Saved setting `weather.fogTrigger`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 117 | Saved setting `weather.fogChance`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 118 | Saved setting `api.translatorsOff`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 119 | Saved setting `api.sceneQueries`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 120 | Saved setting `api.sceneQueryBudget`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 121 | Saved setting `render.resolutionQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 122 | Saved setting `render.viewDistanceQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 123 | Saved setting `render.antiAliasingQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 124 | Saved setting `render.shadowQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 125 | Saved setting `render.globalIlluminationQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 126 | Saved setting `render.reflectionQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 127 | Saved setting `render.postProcessQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 128 | Saved setting `render.textureQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 129 | Saved setting `render.effectsQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 130 | Saved setting `render.shadingQuality`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 131 | Saved setting `render.antiAliasingMethod`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 132 | Saved setting `render.upscaler`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 133 | Saved setting `render.upscalerMode`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 134 | Saved setting `render.frameGeneration`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 135 | Saved setting `render.denoiser`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 136 | Saved setting `render.lumen`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 137 | Saved setting `render.megaLights`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 138 | Saved setting `render.lightLimit`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 139 | Saved setting `SETTINGS_VERSION_KEY`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 140 | Saved setting `render.lightLimitCount`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 141 | Saved setting `render.lightShadowCount`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 142 | Saved setting `render.lightShadowDistance`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 143 | Saved setting `render.motionBlur`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 144 | Saved setting `render.translucentLight`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 145 | Saved setting `render.dynamicLights`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 146 | Saved setting `render.frameSync`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 147 | Saved setting `render.blockLightIntensity`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 148 | Saved setting `render.hardwareRayTracing`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 149 | Saved setting `render.ueWindow`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 150 | Saved setting `render.rendererLaunch`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 151 | Saved setting `render.rayTracingDistance`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 152 | Saved setting `render.rayLighting`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 153 | Saved setting `render.bakeThreads`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 154 | Saved setting `far.distance`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 155 | Saved setting `far.threads`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 156 | Saved setting `far.lightIntensity`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 157 | Saved setting `far.preload`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 158 | Saved setting `far.mode`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 159 | Saved setting `post.lut`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 160 | Saved setting `post.lutIntensity`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 161 | Saved setting `ue.statUnit`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 162 | Saved setting `ue.engineWarnings`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 163 | Saved setting `ue.bakingDebug`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 164 | Saved setting `ue.showFrameRate`: changed in its screen, reaches the renderer or Minecraft, kept after a restart | TmcgiSettings | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 165 | Config key `enabled` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 166 | Config key `host` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 167 | Config key `port` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 168 | Config key `radiusChunks` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 169 | Config key `radius.follow` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 170 | Config key `radius.max` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 171 | Config key `launch` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 172 | Config key `renderer.path` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 173 | Config key `renderer.arguments` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 174 | Config key `particles.hidden` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 175 | Config key `lod` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 176 | Config key `capture.customGeometry` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 177 | Config key `lod.maxChunks` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 178 | Config key `farLights` (tmcgi-ue-bridge.properties): read at start, used, kept | BridgeConfig | written | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 179 | Command `/tmcgi inspect` | Inspector | registered | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 180 | Command `/tmcgi missed` [seconds] | Inspector | registered | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 181 | Command `/tmcgi translators` | Inspector | registered | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |

## Features

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 182 | Class `ApiFrame` | platform code | ApiFrame.java | done — same file as the 26.2 port | not run | not run |
| 183 | Class `BackendNotice` | platform code | no class of this name: map in the audit | limitation — 1.21.11 draws with OpenGL only: there is no backend to warn about | not run | not run |
| 184 | Class `BlockBreakExport` | platform code | BlockBreakExport.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 185 | Class `BlockExport` | platform code | BlockExport.java | done differently — BlockColor, BlockStateModel with FRAPI's emitQuads, FluidRenderHandler; originalImage by access widener | not run | not run |
| 186 | Class `BlockStateNames` | platform code | BlockStateNames.java | done — same file as the 26.2 port | not run | not run |
| 187 | Class `BridgeConfig` | platform code | BridgeConfig.java | done — same file as the 26.2 port | not run | not run |
| 188 | Class `ChunkCache` | platform code | ChunkCache.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 189 | Class `ChunkPreloader` | platform code | ChunkPreloader.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 190 | Class `CycleButtons` | platform code | CycleButtons.java | done — same file as the 26.2 port | not run | not run |
| 191 | Class `DhLodSource` | platform code | DhLodSource.java | done — same file as the 26.2 port | not run | not run |
| 192 | Class `DhProbe` | platform code | DhProbe.java | done — same file as the 26.2 port | not run | not run |
| 193 | Class `DhSupport` | platform code | DhSupport.java | done — same file as the 26.2 port | not run | not run |
| 194 | Class `DrawWatch` (has PORTING SHEET) | platform code | DrawWatch.java | done differently — fed by NoRenderPass and RenderPassMixin; compares pipelines by their location | not run | not run |
| 195 | Class `DroppedPass` | platform code | no class of this name: map in the audit | done differently — platform/NoRenderPass: 1.21.11's RenderPass is an interface; every method implemented (compiler) | not run | not run |
| 196 | Class `DynamicLights` | platform code | DynamicLights.java | done — same file as the 26.2 port | not run | not run |
| 197 | Class `EmitterColor` | platform code | EmitterColor.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 198 | Class `EntityCapture` (has PORTING SHEET) | platform code | EntityCapture.java | done differently — a class that implements SubmitNodeCollector in place of the Proxy (method names are intermediary); model parts, blocks and block models are submit kinds of their own; the glint an argument or a second model | not run | not run |
| 199 | Class `EntityCensus` | platform code | EntityCensus.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 200 | Class `ExtraViews` | platform code | ExtraViews.java | done — same file as the 26.2 port | not run | not run |
| 201 | Class `FarLights` | platform code | FarLights.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 202 | Class `FogWeather` | platform code | FogWeather.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 203 | Class `FrameRateHud` | platform code | FrameRateHud.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 204 | Class `FrameShare` | platform code | FrameShare.java | done differently — OpenGL texture and buffer classes behind blaze3d's interfaces | not run | not run |
| 205 | Class `HiddenParticles` | platform code | HiddenParticles.java | done — same file as the 26.2 port | not run | not run |
| 206 | Class `Inspector` (has PORTING SHEET) | platform code | Inspector.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 207 | Class `JfrProfile` | platform code | JfrProfile.java | done — same file as the 26.2 port | not run | not run |
| 208 | Class `LabelExport` | platform code | LabelExport.java | done — same file as the 26.2 port | not run | not run |
| 209 | Class `LatencyProbe` | platform code | LatencyProbe.java | done — same file as the 26.2 port | not run | not run |
| 210 | Class `LodColors` | platform code | LodColors.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 211 | Class `LodManager` | platform code | LodManager.java | done — same file as the 26.2 port | not run | not run |
| 212 | Class `LodPalette` | platform code | LodPalette.java | done — same file as the 26.2 port | not run | not run |
| 213 | Class `MacActivity` | platform code | MacActivity.java | done differently — also hides the menu bar for the port's borderless fullscreen | not run | not run |
| 214 | Class `McUiScreen` | platform code | McUiScreen.java | done differently — GuiGraphics and 1.21.11's input events | not run | not run |
| 215 | Class `ParticleCapture` | platform code | ParticleCapture.java | done differently — extracts the particles again: the level renderer empties its particle state before it returns | not run | not run |
| 216 | Class `ParticleTypes` | platform code | ParticleTypes.java | done — same file as the 26.2 port | not run | not run |
| 217 | Class `PerfRecording` | platform code | PerfRecording.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 218 | Class `RendererLauncher` | platform code | RendererLauncher.java | done differently — the window follows the mode (code of the 1.21.1 port) | not run | not run |
| 219 | Class `RendererMessages` | platform code | RendererMessages.java | done — same file as the 26.2 port | not run | not run |
| 220 | Class `RendererWindow` | platform code | RendererWindow.java | done differently — GLFW and the port's own borderless fullscreen (code of the 1.21.1 port); no text input area | not run | not run |
| 221 | Class `RuntimeTextures` | platform code | no class of this name: map in the audit | limitation — not needed: textures keep their pixels up to 26.3 (lesson 20) | not run | not run |
| 222 | Class `SectionTracker` | platform code | SectionTracker.java | done differently — tints from BlockColor and FluidRenderHandler (26.2: BlockTintSource) | not run | not run |
| 223 | Class `TextureScaler` | platform code | TextureScaler.java | done — same file as the 26.2 port | not run | not run |
| 224 | Class `TmcgiExposure` | platform code | TmcgiExposure.java | done — same file as the 26.2 port | not run | not run |
| 225 | Class `TmcgiLutPicker` | platform code | TmcgiLutPicker.java | done — same file as the 26.2 port | not run | not run |
| 226 | Class `TmcgiPostProcessScreen` | platform code | TmcgiPostProcessScreen.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 227 | Class `TmcgiRenderScreen` | platform code | TmcgiRenderScreen.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 228 | Class `TmcgiSettings` | platform code | TmcgiSettings.java | done differently — ueWindowSetting for the borderless fullscreen; every key and default compared: the same | not run | not run |
| 229 | Class `TmcgiSettingsScreen` | platform code | TmcgiSettingsScreen.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 230 | Class `TmcgiTerrainScreen` | platform code | TmcgiTerrainScreen.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 231 | Class `TmcgiTranslatorsScreen` | platform code | TmcgiTranslatorsScreen.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 232 | Class `TmcgiUeBridgeClient` | platform code | TmcgiUeBridgeClient.java | done differently — no block light tint in 1.21.11 (limitation); partial tick from DeltaTracker; particles reset after the capture | not run | not run |
| 233 | Class `TmcgiUnrealEngineScreen` | platform code | TmcgiUnrealEngineScreen.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 234 | Class `TmcgiWeatherScreen` | platform code | TmcgiWeatherScreen.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 235 | Class `TranslatorNotice` | platform code | TranslatorNotice.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 236 | Class `Translators` (has PORTING SHEET) | platform code | Translators.java | done — same file as the 26.2 port | not run | not run |
| 237 | Class `UeInput` | platform code | UeInput.java | done differently — GLFW callbacks through invokers (this path is not in use: the renderer's window is an overlay) | not run | not run |
| 238 | Class `UiCapture` | platform code | UiCapture.java | done differently — OpenGL texture and buffer classes behind blaze3d's interfaces | not run | not run |
| 239 | Class `VersionNotice` | platform code | VersionNotice.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 240 | Class `platform/CustomGeometryRecorder` (has PORTING SHEET) | platform code | platform/CustomGeometryRecorder.java | done — the 26.2 port's code with 1.21.11's names of the same calls (diff read) | not run | not run |
| 241 | Class `platform/RecordingVertexConsumer` (has PORTING SHEET) | platform code | platform/RecordingVertexConsumer.java | done differently — no third texture coordinate in VertexConsumer | not run | not run |
| 242 | Class `ui/ExposureModel` | platform code | ui/ExposureModel.java | done — same file as the 26.2 port | not run | not run |
| 243 | Class `ui/ExposureView` | platform code | ui/ExposureView.java | done — same file as the 26.2 port | not run | not run |
| 244 | Class `ui/LutPickerModel` | platform code | ui/LutPickerModel.java | done — same file as the 26.2 port | not run | not run |
| 245 | Class `ui/LutPickerView` | platform code | ui/LutPickerView.java | done — same file as the 26.2 port | not run | not run |
| 246 | Class `ui/UiCanvas` | platform code | ui/UiCanvas.java | done — same file as the 26.2 port | not run | not run |
| 247 | Class `ui/UiHost` | platform code | ui/UiHost.java | done — same file as the 26.2 port | not run | not run |
| 248 | Class `ui/UiKey` | platform code | ui/UiKey.java | done — same file as the 26.2 port | not run | not run |
| 249 | Class `ui/UiText` | platform code | ui/UiText.java | done — same file as the 26.2 port | not run | not run |
| 250 | Class `ui/UiTextField` | platform code | ui/UiTextField.java | done — same file as the 26.2 port | not run | not run |
| 251 | Class `ui/UiView` | platform code | ui/UiView.java | done — same file as the 26.2 port | not run | not run |
| 252 | The renderer is started with `-windowed` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 253 | The renderer is started with `-TMCGIOverlay` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 254 | The renderer is started with `-ResX=` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 255 | The renderer is started with `-ResY=` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 256 | The renderer is started with `-TMCGIBridgeFrameShare` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 257 | The renderer is started with `-RenderOffScreen` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 258 | The renderer is started with `-NoSound` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 259 | The renderer is started with `-TMCGIParentPid=` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 260 | The renderer is started with `-noraytracing` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 261 | The renderer is started with `-ini:Engine:[SystemSettings]:Metal.Bindless.ResourceDescriptorHeapSize=16777216` (macOS only) | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 262 | The renderer is started with `-rhiparallel` (macOS only) | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 263 | The renderer is started with `-traceautostart=0` | RendererLauncher | RendererLauncher | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 264 | Mixin `LevelChunkMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same file as the 26.2 port, applied by the loader | not run | not run |
| 265 | Mixin `GameRendererMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | same name | done differently — 1.21.11's own signatures of the frame, the level and the screen effects | not run | not run |
| 266 | Mixin `HudMixin`: the port's injection point for the same purpose | mixins.json | same name | done — the 26.2 port's code with 1.21.11's names (diff read), applied by the loader | not run | not run |
| 267 | Mixin `MinecraftMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — Minecraft.runTick clears and presents by itself; the focus is asked here | not run | not run |
| 268 | Mixin `InputConstantsMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same file as the 26.2 port, applied by the loader | not run | not run |
| 269 | Mixin `SubmitNodeStorageMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — submitParticleGroup, and 1.21.11's submit kinds | not run | not run |
| 270 | Mixin `ParticleEngineMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same file as the 26.2 port, applied by the loader | not run | not run |
| 271 | Mixin `OptionsScreenMixin`: the port's injection point for the same purpose | mixins.json | same name | done — the 26.2 port's code with 1.21.11's names (diff read), applied by the loader | not run | not run |
| 272 | Mixin `FrontendRenderPassMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — RenderPassMixin on GlRenderPass | not run | not run |
| 273 | Mixin `FrontendCommandEncoderMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | done differently — CommandEncoderMixin on GlCommandEncoder gives NoRenderPass | not run | not run |
| 274 | Mixin `WindowAccessor`: the port's injection point for the same purpose | mixins.json | same name | done differently — 1.21.11's names of the fullscreen fields | not run | not run |
| 275 | Mixin `WindowMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — updateDisplay and updateFullscreen (code of the 1.21.1 port), with BorderlessWindowMixin and WindowInvoker | not run | not run |
| 276 | Mixin `TextInputManagerAccessor`: the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | limitation — 1.21.11 has no text input area | not run | not run |
| 277 | Mixin `ChunkMapInvoker`: the port's injection point for the same purpose | mixins.json | same name | done — same file as the 26.2 port, applied by the loader | not run | not run |
| 278 | Mixin `ProtoChunkTicksMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same file as the 26.2 port, applied by the loader | not run | not run |
| 279 | Mixin `FramerateLimitTrackerMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same file as the 26.2 port, applied by the loader | not run | not run |
| 280 | Mixin `ParticleMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same file as the 26.2 port, applied by the loader | not run | not run |
| 281 | Mixin `SingleQuadParticleMixin`: the port's injection point for the same purpose | mixins.json | same name | done — the 26.2 port's code with 1.21.11's names (diff read), applied by the loader | not run | not run |
| 282 | Mixin `QuadParticleRenderStateMixin`: the port's injection point for the same purpose | mixins.json | same name | done — the 26.2 port's code with 1.21.11's names (diff read), applied by the loader | not run | not run |
| 283 | Mixin `EntityRenderDispatcherMixin`: the port's injection point for the same purpose | mixins.json | same name | done — same file as the 26.2 port, applied by the loader | not run | not run |
| 284 | Mixin `BlockEntityRenderDispatcherMixin`: the port's injection point for the same purpose | mixins.json | same name | done differently — tryExtractRenderState has three arguments | not run | not run |
| 285 | Mixin `TextureAtlasMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | limitation — not needed: 26.4's run-time atlases (lesson 20) | not run | not run |
| 286 | Mixin `FrontendGpuDeviceMixin` (has PORTING SHEET): the port's injection point for the same purpose | mixins.json | no mixin of this name: map in the audit | limitation — not needed: 26.4's run-time textures (lesson 20) | not run | not run |
| 287 | Resources: Block models: the quads of every block state, models that change by place included | export: BlockExport, EntityCapture, LodManager | BlockExport, EntityCapture, LodManager +2 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 288 | Resources: Block textures with their `.mcmeta` animation | export: EntityCapture | BlockExport, EntityCapture, LodManager +2 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 289 | Resources: labPBR normal maps `_n` | export: BlockExport, EntityCapture | BlockExport, EntityCapture, LodManager +2 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 290 | Resources: labPBR specular maps `_s` | export: BlockExport, EntityCapture | BlockExport, EntityCapture, LodManager +2 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 291 | Resources: Atlas sources (`atlases/*.json`): sprites not at `textures/<name>.png` | export: EntityCapture | EntityCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 292 | Resources: Item models drawn by entities, block entities and the hand | export: EntityCapture, SubmitNodeStorageMixin | EntityCapture, NoSubmits, SubmitNodeStorageMixin | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 293 | Resources: Entity textures (`textures/...png`) | export: BlockExport, EntityCapture | ApiFrame, BlockBreakExport, BlockEntityRenderDispatcherMixin +6 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 294 | Resources: Particle textures and atlases, a mod particle's own texture | export: EntityCapture, ParticleCapture, ParticleTypes | EntityCapture, ParticleCapture, ParticleTypes +1 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 295 | Resources: Fluid sprites and colour | export: BlockExport, DynamicLights, EntityCapture | BlockExport, EntityCapture, LodManager +2 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 296 | Resources: Block tints (tinted or not, world tint per block) | export: BlockExport, EmitterColor, EntityCapture | BlockExport, EntityCapture, LodManager +2 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 297 | Resources: Block breaking textures `destroy_stage_*` | export: BlockBreakExport | BlockBreakExport, TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 298 | Resources: Fire textures (`fire_0`, `fire_1`) | export: EntityCapture | EntityCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 299 | Resources: Fonts: text and name tags made into images | export: EntityCapture, LabelExport | EntityCapture, LabelExport | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 300 | Resources: Emitter colour from a block's sprite pixels | export: DynamicLights, EmitterColor, FarLights | DynamicLights, EmitterColor, FarLights +2 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 301 | Resources: A change of resource packs in a running game: everything above sent again | export: ChunkCache, ChunkMapInvoker, ChunkPreloader | ChunkCache, ChunkMapInvoker, ChunkPreloader +8 | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |

## Protocol

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 302 | Sends `HELLO` (1) — written by BridgeProtocol.hello | BridgeProtocol; main: VersionNotice | VersionNotice | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 303 | Sends `SECTION` (2) — written by BridgeProtocol.section | BridgeProtocol; main: SectionTracker | SectionTracker | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 304 | Sends `SECTION_REMOVE` (3) — written by BridgeProtocol.sectionRemove | BridgeProtocol; main: SectionTracker | SectionTracker | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 305 | Sends `POSE` (4) — written by BridgeProtocol.pose | BridgeProtocol; main: EntityCapture, TmcgiUeBridgeClient | EntityCapture, TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 306 | Sends `CHUNK_REMOVE` (5) — written by BridgeProtocol.chunkRemove | BridgeProtocol; main: SectionTracker | SectionTracker | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 307 | Sends `CLEAR` (6) — written by BridgeProtocol.clear | BridgeProtocol; main: LodManager, SectionTracker | LodManager, SectionTracker | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 308 | Sends `UI` (7) — written by BridgeProtocol.ui | BridgeProtocol; main: UiCapture | UiCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 309 | Sends `CURSOR` (8) — written by BridgeProtocol.cursor | BridgeProtocol; main: TmcgiUeBridgeClient | TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 310 | Sends `RESOLUTION` (9) — written by BridgeProtocol.resolution | BridgeProtocol; main: TmcgiUeBridgeClient | TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 311 | Sends `CUBE` (10) | BridgeProtocol; main: EntityCapture | EntityCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 312 | Sends `TEXTURE` (11) | BridgeProtocol; main: EntityCapture | EntityCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 313 | Sends `ENTITIES` (12) | BridgeProtocol; main: EntityCapture, Inspector, TmcgiUeBridgeClient | EntityCapture, Inspector, TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 314 | Sends `WEATHER` (13) — written by BridgeProtocol.weather | BridgeProtocol; main: FogWeather, TmcgiUeBridgeClient | FogWeather, TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 315 | Sends `LIGHTNING` (14) — written by BridgeProtocol.lightning | BridgeProtocol; main: ApiFrame, EntityCapture | ApiFrame, EntityCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 316 | Sends `EMISSION` (15) — written by BridgeProtocol.emission | BridgeProtocol; main: SectionTracker | SectionTracker | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 317 | Sends `BLOCK_LIGHT` (16) — written by BridgeProtocol.blockLight | BridgeProtocol; main: TmcgiUeBridgeClient | TmcgiUeBridgeClient | limitation — 1.21.11 has no block light tint | not run | not run |
| 318 | Sends `HEIGHTMAP` (17) — written by BridgeProtocol.heightmap | BridgeProtocol; main: SectionTracker | SectionTracker | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 319 | Sends `BLOCK_TEXTURE` (18) — written by BridgeProtocol.blockTexture | BridgeProtocol; main: BlockBreakExport, BlockExport | BlockBreakExport, BlockExport | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 320 | Sends `BLOCK_MODEL` (19) — written by BridgeProtocol.blockModel | BridgeProtocol; main: BlockExport | BlockExport | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 321 | Sends `PARTICLES` (20) | BridgeProtocol; main: HiddenParticles, ParticleCapture | HiddenParticles, ParticleCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 322 | Sends `ATLAS` (21) | BridgeProtocol; main: ParticleCapture | ParticleCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 323 | Sends `BLOCK_BREAK` (23) — written by BridgeProtocol.blockBreak | BridgeProtocol; main: BlockBreakExport | BlockBreakExport | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 324 | Sends `SETTINGS` (22) — written by BridgeProtocol.settings | BridgeProtocol; main: TmcgiExposure, TmcgiSettings, TmcgiUeBridgeClient | TmcgiExposure, TmcgiSettings, TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 325 | Sends `LOD_PALETTE` (24) | BridgeProtocol; main: LodPalette | LodPalette | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 326 | Sends `LOD_TILE` (25) — written by BridgeProtocol.lodTile, BridgeProtocol.lodTileRemove | BridgeProtocol; main: LodManager | LodManager | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 327 | Sends `LOD_VIEW` (26) — written by BridgeProtocol.lodView | BridgeProtocol; main: LodManager, TmcgiSettings, TmcgiTerrainScreen | LodManager, TmcgiSettings, TmcgiTerrainScreen | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 328 | Sends `LOD_TEXTURES` (27) | BridgeProtocol; main: LodPalette | LodPalette | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 329 | Sends `DYNAMIC_LIGHTS` (28) — written by BridgeProtocol.dynamicLights | BridgeProtocol; main: DynamicLights | DynamicLights | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 330 | Sends `TEXT_INPUT` (29) — written by BridgeProtocol.textInput | BridgeProtocol; main: RendererWindow | RendererWindow | limitation — always sent as off: 1.21.11 has no text input area | not run | not run |
| 331 | Sends `WINDOW_MODE` (30) — written by BridgeProtocol.windowMode | BridgeProtocol; main: RendererWindow | RendererWindow | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 332 | Sends `WINDOW_FRONT` (31) — written by BridgeProtocol.windowFront | BridgeProtocol; main: RendererWindow | RendererWindow | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 333 | Sends `PERF` (32) — written by BridgeProtocol.perf | BridgeProtocol; main: PerfRecording | PerfRecording | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 334 | Sends `DIMENSION` (33) — written by BridgeProtocol.dimension | BridgeProtocol; main: ChunkPreloader, TmcgiUeBridgeClient | ChunkPreloader, TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 335 | Sends `OVERLAY` (34) — written by BridgeProtocol.overlay | BridgeProtocol; main: RendererWindow | RendererWindow | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 336 | Sends `FAR_LIGHTS` (35) — written by BridgeProtocol.farLights, BridgeProtocol.farLightsClear | BridgeProtocol; main: FarLights | FarLights | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 337 | Sends `LOD_NAMES` (36) — written by BridgeProtocol.lodNames | BridgeProtocol; main: LodManager | LodManager | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 338 | Sends `FAR_WORLD` (37) — written by BridgeProtocol.farWorld | BridgeProtocol; main: ChunkCache, LodManager | ChunkCache, LodManager | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 339 | Sends `GEN_STATE` (38) — written by BridgeProtocol.genState | BridgeProtocol; main: ChunkPreloader | ChunkPreloader | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 340 | Sends `BIOME_COLORS` (39) — written by BridgeProtocol.biomeColors | BridgeProtocol; main: LodColors, LodManager | LodColors, LodManager | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 341 | Sends `SAVE_FORMAT` (47) — written by BridgeProtocol.saveFormat | BridgeProtocol; main: LodManager | LodManager | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 342 | Sends `API_LIGHTS` (40) — written by LightStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 343 | Sends `VIEWS` (41) — written by ViewStore.frame | BridgeProtocol; main: ApiFrame, ExtraViews | ApiFrame, ExtraViews | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 344 | Sends `BLOCK_INFO` (42) — written by BridgeProtocol.blockInfo | BridgeProtocol; main: BlockExport, LodManager, SectionTracker | BlockExport, LodManager, SectionTracker | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 345 | Sends `EFFECTS` (43) — written by EffectStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 346 | Sends `CLOTH` (45) — written by ClothStore.frame | BridgeProtocol; main: ApiFrame | ApiFrame | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 347 | Sends `SCENE_QUERY` (46) — written by BridgeProtocol.sceneQuery | BridgeProtocol; main: core only | core only (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 348 | Sends `DYNAMIC_TEXTURE` (44) — written by BridgeProtocol.dynamicTextureDefine, BridgeProtocol.dynamicTexturePixels, BridgeProtocol.dynamicTextureRemove | BridgeProtocol; main: EntityCapture | EntityCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 349 | Handles `LOOK_REQUEST` (0x98) from the renderer | BridgeProtocol | LodManager, RendererMessages | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 350 | Handles `GEN_REQUEST` (0x99) from the renderer | BridgeProtocol | ChunkPreloader, RendererMessages | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 351 | Handles `BIOME_REQUEST` (0x9A) from the renderer | BridgeProtocol | LodManager, RendererMessages | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 352 | Handles `SCENE_RESULT` (0x9E) from the renderer | BridgeProtocol | RendererMessages | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 353 | Handles `VIEW_MEMORY` (0x9C) from the renderer | BridgeProtocol | ExtraViews, RendererMessages | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 354 | Handles `WINDOW` (0x80) from the renderer | BridgeProtocol | RendererLauncher, RendererWindow | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 355 | Handles `STATUS` (0x91) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 356 | Handles `SECTIONS_HANDLED` (0x92) from the renderer | BridgeProtocol | core (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 357 | Handles `FRAME_RATES` (0x93) from the renderer | BridgeProtocol | FrameRateHud, RendererMessages | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 358 | Handles `FRAME_MEMORY` (0x94) from the renderer | BridgeProtocol | FrameShare, RendererMessages | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 359 | Handles `PERF_STATE` (0x95) from the renderer | BridgeProtocol | PerfRecording, RendererMessages | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 360 | Handles `LUTS` (0x96) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 361 | Handles `PRESENTED` (0x97) from the renderer | BridgeProtocol | LatencyProbe, RendererMessages, TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 362 | Handles `POSE_TAKEN` (0x9B) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings, TmcgiUeBridgeClient | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 363 | Handles `CAPABILITIES` (0x90) from the renderer | BridgeProtocol | RendererMessages, TmcgiSettings | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 364 | Handles `RENDERER_HELLO` (0x9D) from the renderer | BridgeProtocol | RendererMessages, VersionNotice | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 365 | Handles the renderer window's input `KEY` (0x81) | UeInput | UeInput | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 366 | Handles the renderer window's input `CHAR` (0x82) | UeInput | UeInput | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 367 | Handles the renderer window's input `BUTTON` (0x83) | UeInput | UeInput | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 368 | Handles the renderer window's input `MOVE` (0x84) | UeInput | UeInput | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 369 | Handles the renderer window's input `SCROLL` (0x85) | UeInput | UeInput | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 370 | Handles the renderer window's input `TEXT` (0x86) | UeInput | UeInput | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 371 | Handles the renderer window's input `PREEDIT` (0x87) | UeInput | UeInput | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |

## API

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 372 | `TranslatorRegistry.blockColors`: called at 4 place(s) in the main Bridge | TranslatorRegistry | 4 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 373 | `TranslatorRegistry.refreshBlockColors`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 374 | `TranslatorRegistry.looks`: called at 5 place(s) in the main Bridge | TranslatorRegistry | 5 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 375 | `TranslatorRegistry.refreshLooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 376 | `TranslatorRegistry.rendererShowing`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 377 | `TranslatorRegistry.isEmpty`: called at 5 place(s) in the main Bridge | TranslatorRegistry | 5 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 378 | `TranslatorRegistry.register`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 379 | `TranslatorRegistry.setEnabled`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 380 | `TranslatorRegistry.statuses`: called at 2 place(s) in the main Bridge | TranslatorRegistry | 2 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 381 | `TranslatorRegistry.apiMismatches`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 382 | `TranslatorRegistry.describe`: called at 3 place(s) in the main Bridge | TranslatorRegistry | 3 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 383 | `TranslatorRegistry.claimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 384 | `TranslatorRegistry.geometryClaimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 385 | `TranslatorRegistry.renderTypeClaimant`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 386 | `TranslatorRegistry.hasPartHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 387 | `TranslatorRegistry.runPartHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 388 | `TranslatorRegistry.hasParticleHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 389 | `TranslatorRegistry.runParticleHooks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 390 | `TranslatorRegistry.runFrameTasks`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 391 | `TranslatorRegistry.hasWeatherProviders`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 392 | `TranslatorRegistry.blendWeather`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 393 | `TranslatorRegistry.endFrame`: called at 1 place(s) in the main Bridge | TranslatorRegistry | 1 place(s) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 394 | Channel `ENTITIES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture, Inspector | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 395 | Channel `BLOCK_ENTITIES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture, Inspector | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 396 | Channel `CUSTOM_GEOMETRY`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | EntityCapture | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 397 | Channel `PARTICLES`: captured, claimed, switched off and hooked on the port's capture model | api.Channel | HiddenParticles | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 398 | Diagnostic `/tmcgi inspect` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 399 | Diagnostic `/tmcgi missed` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 400 | Diagnostic `/tmcgi translators` gives what the translator skill promises (diagnostics page) | Inspector | Inspector | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |

## API: V2 (Unreal axes, centimetres, full attachment)

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 401 | `Translator.lightV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 402 | `Translator.effectV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 403 | `Translator.clothV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 404 | `Translator.modelV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 405 | `Translator.rigV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 406 | `Translator.rigInstanceV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 407 | `Translator.viewV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 408 | `Translator.screenBufferV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 409 | `Translator.lightningV2`: placed, turned and attached in game as the same thing by the old form | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 410 | `Translator.sceneQueryV2`: works in game | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |

## API: before V2 (Minecraft axes, blocks)

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 411 | `Translator.light`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 412 | `Translator.effect`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 413 | `Translator.cloth`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 414 | `Translator.model`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 415 | `Translator.rig`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 416 | `Translator.rigInstance`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 417 | `Translator.view`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 418 | `Translator.screenBuffer`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |
| 419 | `Translator.lightning`: unchanged since API v3 | api.Translator | common (shared) | done — the main Bridge's own code or the 26.2 port's (compared by script) | not run | not run |

## In game only

| # | Row | Source | Port: where | Audit | macOS | Windows |
|---|---|---|---|---|---|---|
| 420 | Lesson 1: Reflection by Mojang names on obfuscated versions | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — no reflection on Minecraft's classes left; 22 access widener entries, all found | not run | not run |
| 421 | Lesson 2: Mixin targets | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — every mixin applied by Fabric Loader 0.20.1 outside the game (336 classes, 0 failures); this found one wrong argument list | not run | not run |
| 422 | Lesson 3: A non-mixin class in the mixin package | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — the mixin package holds mixins only | not run | not run |
| 423 | Lesson 4: Version strings | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — same label as the other ports | not run | not run |
| 424 | Lesson 5: Texture names | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — the glint textures come from ItemRenderer's own fields; found in 1.21.11 | not run | not run |
| 425 | Lesson 6: Fabric convention tags | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — 8 biome tags and the glass tags found in 1.21.11 or its Fabric API | not run | not run |
| 426 | Lesson 7: The renderer's string matches | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — the block names looked up in 1.21.11's jar | not run | not run |
| 427 | Lesson 8: Asking a tint provider without a level | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — blocks drawn on their own are asked without a level the way BlockRenderDispatcher.renderSingleBlock does; far terrain has its own colours | not run | not run |
| 428 | Lesson 9: Models that change by place | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — BlockStateModel.emitQuads by place (FRAPI) | not run | not run |
| 429 | Lesson 10: Partial tick while paused | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — DeltaTracker, frozen while paused | not run | not run |
| 430 | Lesson 11: Overlays that write alpha 1 | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | not run | not run | not run |
| 431 | Lesson 12: Borderless fullscreen | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done differently — the port's own borderless fullscreen (code of the 1.21.1 port) | not run | not run |
| 432 | Lesson 13: Builder calls whose order matters | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — screens compile; order of the calls read | not run | not run |
| 433 | Lesson 14: Inspect without its call list | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — notes come from noteCall in the recorder class | not run | not run |
| 434 | Lesson 15: Rendering mods that draw past the drop point | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | not run | not run | not run |
| 435 | Lesson 16: Hiding the HUD behind a screen | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — HudMixin | not run | not run |
| 436 | Lesson 17: The renderer's start arguments | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — the arguments are the main Bridge's (compared) | not run | not run |
| 437 | Lesson 18: Chunks sent before the chunks beside them | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — SectionTracker is the main Bridge's but for the tints | not run | not run |
| 438 | Lesson 19: Defaults and limits in platform code | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — compared by script: no constant or default differs | not run | not run |
| 439 | Lesson 20: Textures without pixels, and atlases that are not textures | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — not in this Minecraft | not run | not run |
| 440 | Lesson 21: A dropped render pass must still answer questions | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — NoRenderPass implements the whole interface | not run | not run |
| 441 | Lesson 22: Who clears the frame | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — Minecraft.runTick clears the main target itself | not run | not run |
| 442 | Lesson 23: The renderer reads saved chunks itself | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — SAVE_FORMAT sent; the layout from data version 2529 on | not run | not run |
| 443 | Lesson 24: Telling worlds behind one server address apart | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — BiomeManagerAccessor reads the seed | not run | not run |
| 444 | Lesson 25: The camera's rotation turned by 180 degrees | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — the rotation read in 1.21.11's Camera: as in 26.2 | not run | not run |
| 445 | Lesson 26: Drawing before `Screen.render` | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — screens of the 26.2 port | not run | not run |
| 446 | Lesson 27: Leashes and the fishing line | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — leashes from the submit call, the line as custom geometry | not run | not run |
| 447 | Lesson 28: Never save a chunk without the game's own check | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — ChunkMapInvoker; save copies the block data first (SerializableChunkData.copyOf), as in 26.3 | not run | not run |
| 448 | Lesson 29: Items drawn as translucent although their texture is not | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — partlyTransparent per sprite: 1.21.11 draws every item that is not a block with a translucent render type | not run | not run |
| 449 | Lesson 30: `ModelPart.skipDraw` | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — skipDraw honoured in the walk over the parts | not run | not run |
| 450 | Lesson 31: Render types that write depth only | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — a render type that writes no colour is left out (the dragon's rays, found in this audit) | not run | not run |
| 451 | Lesson 32: The enchantment glint as a model of its own | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — a second model with armorEntityGlint or entityGlint becomes a flag of the parts under it; the glint argument too | not run | not run |
| 452 | Lesson 33: A proxy that counts arguments | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — no argument counting: the recorder implements the interface, so the compiler checks it | not run | not run |
| 453 | Lesson 34: A proxy that goes by method names, on a version with intermediary names | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — found in this port | not run | not run |
| 454 | Lesson 35: Render states emptied before the level renderer returns | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — found in this port | not run | not run |
| 455 | Lesson 36: Compiling and comparing names does not prove a mixin | lessons.md | to check (the port is made from 26.2's code, its windows from 1.21.1's) | done — found in this port | not run | not run |
| 456 | Compatibility mod: Sodium for 1.21.11 (terrain draws dropped with the render pass) | compat-mods.md |  | not run | not run | not run |
| 457 | Compatibility mod: Distant Horizons for 1.21.11 (its LOD data, far terrain) | compat-mods.md |  | not run | not run | not run |
| 458 | Window modes: renderer window, Minecraft window (shared frame), fullscreen, and switching between them | checklist.md |  | not run | not run | not run |
| 459 | Pausing a single player game with entities, the hand and particles moving | checklist.md |  | not run | not run | not run |
| 460 | Frame rate and GPU work with and without the renderer | checklist.md |  | not run | not run | not run |
