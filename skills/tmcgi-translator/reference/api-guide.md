# API guide

Written for **TMCGI API v1**.

Every primitive of `dev.leon.tmcgiue.api` (API v1): when to use it, what it costs, its limits, a minimal snippet. Exact signatures and full contracts are in the Javadoc of each file (linked). All objects are made from the `Translator` you get at registration.

Source: https://github.com/leon5209999/TMCGI-Bridge/tree/main/src/main/java/dev/leon/tmcgiue/api

General rules:
- All methods may be called from any thread unless noted; changes show from the next frame. Exception: `Translator.texture(String)` on the client's render thread.
- Objects made by key (`model`, `light`, `rig`, `rigInstance`, `view`) are this translator's own: the same key returns the same object; `remove()` frees the key.
- Objects show in every frame until hidden or removed; nothing has to be re-sent per frame.
- While the translator is switched off, inactive or paused, its claims do not count and its content is not shown; TMCGI captures that content again.

---

## Registration — `TmcgiTranslator`, `TmcgiRegistrar`, `Translator`
[TmcgiTranslator.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/TmcgiTranslator.java) · [TmcgiRegistrar.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/TmcgiRegistrar.java) · [Translator.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Translator.java) · [TmcgiApi.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/TmcgiApi.java)

```java
Translator t = registrar.translator("example_tmcgi:example", "v1+").targets("example").priority(0);
```
[ApiRange.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/ApiRange.java)
- Entry point `"tmcgi"` in `fabric.mod.json`, type `TmcgiTranslator`; called once on the client thread after all mods started.
- API range (`ApiRange`): `"vN+"` (vN and later) or `"vN-vM"`. When it does not overlap the running TMCGI's `supportedApi()` the translator is registered but inactive (logged; state `inactive` or `outdated`). `translator(id, int)` is the same as `"vN+"`.
- `targets(...)`: informational (settings page, inspect).
- `active()`, `rendererShowing()`, `owns()`, `claimant()`: state queries for deciding whether to skip the target mod's drawing.
- `onFrame(Runnable)`: per-frame work on the render thread; its time is the translator's `frame_ms`. Above about 2 ms on average TMCGI logs `event=slow`.
- `reportError(Throwable)`: pause after a caught error (10 s, doubling, max 5 min).

## Claims — `disableChannel`, `claimMod`, `claim`, `claimRenderType`
[Channel.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Channel.java)

```java
t.claim(Channel.ENTITIES, "example:golem");                  // one entity type
t.claim(Channel.CUSTOM_GEOMETRY, "com.example.client.beam."); // a drawing class prefix
t.claimMod("example");                                       // everything of the mod
t.claimRenderType("example_hologram");                       // a render type, everywhere
```
- **When**: a Translate row whose thing TMCGI captures (badly). Not needed for things TMCGI never captured.
- **Effect**: not captured any more; you must show it. Claim as narrowly as possible.
- **Limits**: a claimed particle type is not created at all (claim particles only if you replace them completely). `claimRenderType` also skips vanilla content drawn with that render type. Conflicts are resolved by priority.

## Part and particle hooks — `hookParts`, `hookParticles`
[PartHook.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/PartHook.java) · [CapturedPart.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/CapturedPart.java) · [ParticleHook.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/ParticleHook.java) · [CapturedParticle.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/CapturedParticle.java)

```java
t.hookParts(Channel.ENTITIES, part -> {
    if ("eyes".equals(part.renderType())) part.emissive(true);
}, "example:golem");
t.hookParticles(p -> p.emissive(true), "example:spark");
```
- **When**: Adjust rows — captured fine, shown wrong. The cheapest fix.
- **Can**: read type, entity id, block position, kind (`model`, `mesh`, `flame`, `label`), render type, texture, drawing class, colour; set `color`, `emissive`, `guide(lighting)`, `castShadow`, `hide`. Particles: `size`, `color`, `emissive`, `hide`.
- **Cost**: render thread, many calls per frame. No allocation, no lookups that scan. The objects are reused: do not keep them.

## Visibility — `entityVisibility`, `blockEntityVisibility`
[Visibility.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Visibility.java)

```java
t.entityVisibility(entity.getId(), Visibility.HIDDEN_IN_RENDERER);
```
- `SHOWN` (reset), `HIDDEN_IN_RENDERER`, `HIDDEN_IN_MINECRAFT`, `HIDDEN`. One thing at a time; kept until changed or the thing is gone.

## Block and fluid looks — `blockLook`, `fluidLook`, `blockLightColor`
[BlockLook.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/BlockLook.java) · [FluidLook.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/FluidLook.java)

```java
t.blockLook("#example:crystals", BlockLook.glass().glow(6));
t.fluidLook("example:oil", FluidLook.plain());
t.blockLightColor("example:pylon", 0x40A0FF);
```
- **Block looks**: `auto` (TMCGI decides from what Minecraft says), `plain` (no glass effects), `glass` (refraction, coloured light through it), `hidden` (TMCGI draws nothing: you show it). `glow(0..15)`: picture only, not the light around.
- **Fluid looks**: `auto` (by tags: water → TMCGI water, lava → glowing lava, others as Minecraft draws them), `water`, `lava`, `plain`, `hidden`.
- **Cost**: every change re-sends the whole loaded world. Settings only, never animation.
- Ids or tags (`#namespace:path`); an id wins over a tag; highest priority wins between translators. `null` releases.

## Textures — `texture(String)`, `texture(String key, Surface)`
[Surface.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Surface.java)

```java
int stone = t.texture("minecraft:block/stone");                    // block atlas sprite (render thread)
int skin  = t.texture("example:textures/entity/golem.png");        // texture file (render thread)
int metal = t.texture("golem_metal", Surface.of("example:textures/entity/golem.png")
        .roughness(0.25f).metallic(1)
        .emission("example:textures/entity/golem_glow.png"));     // own PBR material (any thread)
```
- **Sprite / file**: animated sprites play (their `.mcmeta`). A resource pack's labPBR `_n`/`_s` images next to a file are used with `OPAQUE`.
- **`Surface`**: your own PBR material, no naming convention: base colour (resource or PNG bytes) plus per-channel image or constant — `normal` (green down by default; `normalGreenUp(true)` for OpenGL/Blender maps), `roughness` (0 mirror … 1 matte, default 1), `metallic` (≥ 0.5 is metal; no partial metal), `specular` (F0 of non-metals, default 0.04), `emission` (0–1), `occlusion` (1 none). Grey images are read from their stored value. Channel images are sampled at the base image's size. Re-submitting under the same key replaces it everywhere (same id).
- **Limits**: images are scaled down to at most 1024 px per side; a `Surface` whose base is an animated strip does not animate; a missing image → `event=surface_failed` and `/tmcgi missed` failure.

## Models — `model`, `Mesh`, `Material`
[Model.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Model.java) · [Mesh.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Mesh.java) · [Material.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Material.java)

```java
Mesh mesh = new Mesh()
    .quad(stone, new float[]{0,0,0, 0,1,  1,0,0, 1,1,  1,1,0, 1,0,  0,1,0, 0,0})   // x y z u v per corner, CCW from the front
    .box(0, 0, 0, 1, 1, 1, 0xFF40FF40);                                         // 12 outline lines
Model m = t.model("pylon/" + id).mesh(mesh).at(x, y, z).material(Material.OPAQUE)
    .emissive(false).maxDistance(256);
```
- **Mesh**: quads (texture id or `NO_TEXTURE`, corners relative to the model's origin in blocks, optional ARGB per corner) and line segments (ARGB per end, constant screen width, no lighting). Build, hand over, do not change it afterwards.
- **Model**: `mesh`, `at` (world blocks), `transform(float[16])` (column-major, about the origin; cheap per frame), `material`, `color` (ARGB multiplies), `lighting` (GUIDE: 0 unlit … 1 lit), `emissive`, `visible`, `castShadow`, `lineWidth` (px), `throughBlocks` (lines seen through walls), `maxDistance`, `attachToRig`, `remove`.
- **Materials**: `OPAQUE` — lit, alpha-tested, two-sided, casts shadows, PBR maps. `GUIDE` — translucent by alpha, one-sided, no shadow, no PBR, `lighting` share; for ghosts, previews, overlays.
- **Cost**: the renderer makes one component per texture of a model's mesh (split above 16384 quads). Changing the mesh re-sends all of it. Keep textures per model few, merge nearby things into one model (a 16³ section is a good unit), hide far ones. At most 65536 models per translator.

## Rigs — `rig`, `rigInstance`
[Rig.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Rig.java) · [RigInstance.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/RigInstance.java)

```java
Rig rig = t.rig("golem");
int body = rig.bone("body", -1), head = rig.bone("head", body);
rig.pivot(head, 0, 1.5f, 0).mesh(body, 0, bodyMesh).mesh(head, 0, headMesh)
   .layer(1, Material.OPAQUE, true);                // layer 1: glow mask
RigInstance g = t.rigInstance("golem/" + entity.getId(), rig).attachToEntity(entity.getId());
// every frame:
g.pose(head, 0, 0, 0, pitch, yaw, 0, 1, 1, 1).commit();
```
- **When**: animated models (bones). The meshes go to the renderer once; per frame only one matrix per bone.
- **Limits**: 256 bones, 4 layers (layer 0 = the model, others drawn over it with their own material), 1024 rigs and 4096 instances per translator. Rigid bones only (no vertex skinning). Do not change a rig per frame; change poses.
- Poses: `pose` (local matrix or parts: `T(pivot+t)·Rz·Ry·Rx·S·T(−pivot)`), `poseModel` (whole matrix relative to the instance), `hidden`, `childrenHidden`; shown together on `commit()`.
- Instances: `attachToEntity` (follows it, hidden with it, shadow only in first person for the camera's own entity) or `at`; `transform`, `texture(layer, id)`, `color`, `overlay` (white flash, hurt red), `castShadow`, `visible`.
- `Model.attachToRig(instance, socketOrBone, matrix)` hangs a model on a bone (held items); `Rig.socket` names attachment points.

## Lights — `light`
[Light.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Light.java)

```java
t.light("pylon/" + id).kind(Light.Kind.POINT).color(0x40A0FF).brightness(1).radius(12)
 .attachToModel(m, 0.5, 1.2, 0.5);
```
- Kinds: `POINT`, `SPOT` (`cone`), `AREA` (`size`). Brightness 1 = a level-15 block light, scaled by the player's block light setting. Colours sRGB.
- Attach to an entity (`attachToEntity`), a model (`attachToModel`) or a rig socket/bone (`attachToRig`); they follow every frame.
- **Lamp housings**: a model or bone with a light attached casts no shadow by default, so it does not trap its own light. Override with `castShadow(true)` only deliberately (logged).
- **Cost**: shadows are expensive (default off; without shadows light passes through walls within the radius). At most 64 lights per translator are shown, nearest first.

## Weather — `weather`, `lightning`
[WeatherProvider.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/WeatherProvider.java) · [Weather.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/Weather.java)

```java
t.weather((x, y, z, dimension, biome, out) -> {
    if (stormActive) { out.rain = 1; out.thunder = 0.6f; out.clouds = 1; out.strength = fade; }
});
t.lightning(x, y, z);
```
- Asked about ten times a second on the client thread for the camera's position. Values left NaN are not changed; `strength` blends your values over lower priorities.
- Fields: rain, thunder, snow, fog, clouds, wind, windDirection, dust.
- `lightning` is light only: no bolt entity, **no sound** — play the thunder in Minecraft yourself.

## Extra views — `view`, `ViewFilter`
[View.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/View.java) · [ViewFilter.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/api/ViewFilter.java)

```java
View cam = t.view("camera/" + id).size(256, 256).rate(10).fov(70)
    .camera(x, y, z, yaw, pitch, 0)
    .feature("LumenReflections", false).feature("VolumetricFog", false)
    .filter(ViewFilter.hide().entity(player.getId()));
Identifier tex = Identifier.parse(cam.textureId());   // draw it with Minecraft's own rendering
```
- The renderer draws the world from another camera into a texture Minecraft can draw (screens, mirrors, portals, maps).
- **Cost**: each update is about one more rendering of the main picture (Lumen included) plus a copy back a frame later. Keep it small (256–512 px), around 10 updates per second, `paused(true)` while unseen, `remove()` when done, switch off features it does not need.
- `filter`: `ViewFilter.hide()` or `ViewFilter.only()` with layers (`BLOCKS`, `FAR_TERRAIN`, `ENTITIES`, `BLOCK_ENTITIES`, `MODELS`, `PARTICLES`, `HAND`), Minecraft entity ids, and your own models and rig instances. Sky, sun, clouds and fog are features, not objects.
- Picture size 16–2048 px each side, rate 0.1–60 per second.
