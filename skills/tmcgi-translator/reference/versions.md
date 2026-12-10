# Minecraft versions

TMCGI Bridge is made for many Minecraft versions: the main Bridge follows Minecraft's newest release, and ports bring it to older ones. **The translator API is the same code in every Bridge**: the same `dev.leon.tmcgiue.api` package, the same API version (`TmcgiApi.VERSION`), the same behaviour of every primitive. What differs is Minecraft itself, and therefore how the Bridge captures what Minecraft draws.

So a translator is written once against the API and built once per Minecraft version it supports. Its API code does not change between versions; the code that touches Minecraft and the target mod (mixins, hook points, reading the mod's state) is adapted per version, like any Fabric mod.

This page does not list rules per version number. It lists the **traits** in which Minecraft versions differ, and how to tell which one your version has. Work them out for each version you target, before step 1, and write them down: every later step refers to them.

## Find out which Bridge you have

- The Minecraft version is the game's (title screen, `latest.log`). The Bridge's `fabric.mod.json` names the one it is made for (its `"minecraft"` range); a port's jar name carries it too (`tmcgi-ue-bridge-mc<version>-...`).
- `/tmcgi inspect` writes `tmcgi_api_version` and `tmcgi_api_supported`: the API, the same on every Minecraft version of the same Bridge release.
- In the source: the API and the version-free core are shared (`common/`); each Minecraft version's Bridge has its own platform code (the main one, and each port in `versions/<minecraft>/`). In a port, every place that differs from the main Bridge is marked `<minecraft> PORT` and says what it does instead. **That port's source is the authority for its version**; where it and this skill disagree, the source wins.

## The traits

| Trait | Values | How to tell for your version | What it changes for a translator |
|---|---|---|---|
| **Capture model** | *submit*: renderers submit models, items, text and custom geometry to a `SubmitNodeCollector`, and the Bridge records the submits. *buffer*: renderers draw at once into the `MultiBufferSource` they are given, and the Bridge records what goes into it. | Does Minecraft have `SubmitNodeCollector` (and renderers with `submit(...)` methods)? Then *submit*; if renderers have `render(..., MultiBufferSource, ...)`, *buffer*. The Bridge's `EntityCapture` says which it records. | Which drawing is captured by itself: [capture.md](capture.md) has one section per model. Also which class a `CUSTOM_GEOMETRY` claim prefix matches (below). |
| **Run-time names** | *Mojang names* (no obfuscation) or *intermediary* (`class_310`, `method_1735`, `field_1690`) | The Bridge's or an example's `build.gradle`: a `mappings loom.officialMojangMappings()` line (or Yarn) means the game is obfuscated at run time; a crash log full of `class_NNNN` confirms it. | Loom remaps your mixins and calls, **not strings**: on intermediary versions, reflection by a Mojang name (`getDeclaredField("cubes")`) finds nothing at run time, though it works in the development environment. Use an access widener or a mixin accessor for Minecraft's private members. Reflection into the target mod's own classes is fine. |
| **Java** | What that Minecraft requires (17, 21, 25…) | The Bridge's `build.gradle` (`options.release`) | No newer language features or APIs. Code shared between versions compiles with the lowest. |
| **Resource ids** | `Identifier` or `ResourceLocation` (and their factory methods) | Which class Minecraft has | API strings (`textureId()`, ids) are the same; only your Minecraft calls change. |
| **Partial tick** | A `DeltaTracker` (`getGameTimeDeltaPartialTick(false)`) or an older getter on `Minecraft` (`getFrameTime()` and similar) | Which exists; then check with `javap -c` what that getter returns **while a single player game is paused**, against what `Minecraft` passes to `GameRenderer.render` then | Anything you place per frame (a model following an entity, a light on a projectile, an effect on a moving part) must use the partial tick the game draws with. An older getter can keep running while paused (the game then draws with a separate paused value): use the paused value while `isPaused()`, or what you place twitches on the pause screen. |
| **Drawing API** | Render passes on a GPU device (`RenderPass`, `RenderPipeline`, `GpuBuffer`), or older OpenGL wrappers (`VertexBuffer`, `BufferUploader`, `Tesselator`, `RenderSystem`) | Which classes Minecraft has | What "the mod draws past the Bridge" looks like in its code ([capture.md](capture.md)), and what `/tmcgi missed` counts as direct draws. |
| **Port limits** | What a port does not have (yet) | The port's `<minecraft> PORT` notes and its release notes | Typical ones: no block light tint of Minecraft's own; block models that change by place exported only as their quads at no place. Plan around them; do not report them as the target mod's fault. |

Everything else — channels, claims, looks, hooks, models, rigs, lights, effects, views, screen buffers, dynamic textures, cloth, weather, visibility, the status and diagnostics commands — behaves the same on every Bridge.

### `CUSTOM_GEOMETRY` claims and the capture model

A claim id of `Channel.CUSTOM_GEOMETRY` is a prefix of the class that draws the geometry. Which class that is follows from the capture model:

- *submit*: the class of the code given to `submitCustomGeometry` (often a helper deep in the mod).
- *buffer*: the renderer of the entity or block entity that drew it into the buffers. Geometry drawn with the first-person hand or by a particle has no mod class there: claim it by render type (`claimRenderType`), or claim the entity.

Check with `/tmcgi inspect` (it names the drawing class and its mod) before writing a prefix.

## The Bridges so far

A lookup, filled in as Bridges are made. The traits above are what matters; check them yourself for a version that is not here, or when a row looks wrong.

| Minecraft | Capture model | Run-time names | Java | Resource ids | Partial tick | Drawing API |
|---|---|---|---|---|---|---|
| 26.x (main Bridge) | submit | Mojang | 25 | `Identifier` | `DeltaTracker` (frozen while paused) | render passes |
| 1.20.1 (port) | buffer | intermediary | 17 | `ResourceLocation` | `getFrameTime()` keeps running while paused: use `pausePartialTick` then | OpenGL wrappers |

## Building for several versions

- One project per Minecraft version, or one Gradle project with a subproject per version that shares the API code and keeps the Minecraft-facing code per version.
- Compile each against the Bridge jar **of that Minecraft version** (`compileOnly`), and against the target mod's build for that version.
- `fabric.mod.json` of each: that version's `"minecraft"` range, Fabric Loader and Fabric API (take them from that Bridge's `gradle.properties` and `fabric.mod.json`), the same `tmcgi` entry point, the same `"vN+"` range in `registrar.translator`.
- Name the jars with the Minecraft version: `<target>-tmcgi-mc<minecraft>-<version>.jar`.
- Check each version in its own game (step 5): hook points of the target mod often differ between its builds for different Minecraft versions.

## When the target mod draws differently on another version

Do step 1 (triage) and step 2 (investigate) again for each Minecraft version: a thing captured on one may not be on another, because the capture model differs ([capture.md](capture.md)), and because the mod's own builds differ. The triage table gets one column of verdicts per version.
