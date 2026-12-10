# Stage 2 — Set up

Make `versions/<minecraft>/` a project that builds, starts the game and connects to the renderer, before any feature is ported.

## Input

The trait sheet (stage 1).

## 2.1 The project

`versions/<minecraft>/` is its own Gradle project (its own `settings.gradle`; `rootProject.name = 'tmcgi-ue-bridge-mc<minecraft>'`). Copy the nearest existing port's build files and change only what the traits require:

- `gradle.properties`: `minecraft_version`, `loader_version`, `loom_version`, `fabric_api_version` of the target; `mod_version` as the maintainer decides (rule 8); `archives_base_name=tmcgi-ue-bridge-mc<minecraft>`.
- `build.gradle`:
  - `srcDir '../../common/src/main/java'` in the main source set: the shared API and core, never a copy.
  - Run-time names *intermediary*: `mappings loom.officialMojangMappings()`, and `accessWidenerPath` (Minecraft's private members are read through the access widener, never by reflection with Mojang names).
  - `options.release` and `sourceCompatibility` at the Java the target Minecraft runs on.
- `src/main/resources/fabric.mod.json`: the same mod id, entry points and metadata as the main Bridge; `"minecraft"` and `fabricloader` for the target.
- `src/main/resources/tmcgi_ue_bridge.mixins.json` with the target's `compatibilityLevel`; mixins in `dev.leon.tmcgiue.mixin` only (no other classes in that package: see lessons).
- Language files `assets/tmcgi_ue_bridge/lang/*.json`: every language of the main Bridge, every key (stage 4 checks).

## 2.2 First code

Port, in this order, only what is needed to start and connect: the client entry point (`TmcgiUeBridgeClient`), settings and config (`TmcgiSettings`, `BridgeConfig`), the renderer launcher and window (`RendererLauncher`, `RendererWindow`, frame sharing `FrameShare`), and the camera pose. Everything else may be absent or stubbed — but a stub is marked `<minecraft> PORT TODO` and listed in `PORT-STATUS.md`, never left silent.

## 2.3 Check

- The project builds (`gradle build`), and the main Bridge still builds with its checks (`commonJava17Check`, the core tests) if `common/` was touched.
- The game starts with the jar alone, and with Fabric API only; no mixin errors in the log.
- With the renderer: it launches and connects, the camera moves in the renderer's picture.

## Output

- The project, building.
- `versions/<minecraft>/PORT-STATUS.md` created from [../reference/status.md](../reference/status.md), with the trait sheet and port sheet from stage 1.
- Status block: stage 2/6, release status NOT RELEASABLE.
