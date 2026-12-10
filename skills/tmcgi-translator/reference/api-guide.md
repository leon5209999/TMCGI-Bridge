# API guide

Written for **TMCGI API v3** (skill version v3).

Every primitive of `dev.leon.tmcgiue.api` (API v1 to v3; the v2 and v3 ones are marked): when to use it, what it costs, its limits, a minimal snippet. Exact signatures and full contracts are in the Javadoc of each file (linked). All objects are made from the `Translator` you get at registration.

Source: https://github.com/leon5209999/TMCGI-Bridge/tree/main/common/src/main/java/dev/leon/tmcgiue/api

General rules:
- All methods may be called from any thread unless noted; changes show from the next frame. Exception: `Translator.texture(String)` on the client's render thread.
- Objects made by key (`model`, `light`, `rig`, `rigInstance`, `view`, in v2 `effect`, `dynamicTexture`, `screenBuffer`, in v3 `cloth`) are this translator's own: the same key returns the same object; `remove()` frees the key.
- Objects show in every frame until hidden or removed; nothing has to be re-sent per frame.
- While the translator is switched off, inactive or paused, its claims do not count and its content is not shown; TMCGI captures that content again.

---

## Registration — `TmcgiTranslator`, `TmcgiRegistrar`, `Translator`
[TmcgiTranslator.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/TmcgiTranslator.java) · [TmcgiRegistrar.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/TmcgiRegistrar.java) · [Translator.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Translator.java) · [TmcgiApi.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/TmcgiApi.java)

```java
Translator t = registrar.translator("example_tmcgi:example", "v3+").targets("example").priority(0);
```
[ApiRange.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/ApiRange.java)
- Entry point `"tmcgi"` in `fabric.mod.json`, type `TmcgiTranslator`; called once on the client thread after all mods started.
- API range (`ApiRange`): `"vN+"` (vN and later) or `"vN-vM"`. **New translators declare `"v3+"`**; the v2 and v3 primitives below exist only from their version (calling one on an older TMCGI throws `LinkageError`). When it does not overlap the running TMCGI's `supportedApi()` the translator is registered but inactive (logged, a yellow chat line once per game start, state `inactive` or `outdated`). `translator(id, int)` is the same as `"vN+"`.
- `targets(...)`: informational (settings page, inspect).
- `active()`, `rendererShowing()`, `owns()`, `claimant()`: state queries for deciding whether to skip the target mod's drawing.
- `onFrame(Runnable)`: per-frame work on the render thread; its time is the translator's `frame_ms`. Above about 2 ms on average TMCGI logs `event=slow`.
- `reportError(Throwable)`: pause after a caught error (10 s, doubling, max 5 min).

## Claims — `disableChannel`, `claimMod`, `claim`, `claimRenderType`
[Channel.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Channel.java)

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
[PartHook.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/PartHook.java) · [CapturedPart.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/CapturedPart.java) · [ParticleHook.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/ParticleHook.java) · [CapturedParticle.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/CapturedParticle.java)

```java
t.hookParts(Channel.ENTITIES, part -> {
    if ("eyes".equals(part.renderType())) part.emissive(true);
}, "example:golem");
t.hookParticles(p -> p.emissive(true), "example:spark");
```
- **When**: Adjust rows — captured fine, shown wrong. The cheapest fix.
- **Can**: read type, entity id, block position, kind (`model`, `mesh`, `flame`, `label`), render type, texture, drawing class, colour; set `color`, `emissive`, `guide(lighting)`, `glass(thickness)` (v3), `castShadow`, `hide`. Particles: `size`, `color`, `emissive`, `hide`.
- **Cost**: render thread, many calls per frame. No allocation, no lookups that scan. The objects are reused: do not keep them.

## Visibility — `entityVisibility`, `blockEntityVisibility`
[Visibility.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Visibility.java)

```java
t.entityVisibility(entity.getId(), Visibility.HIDDEN_IN_RENDERER);
```
- `SHOWN` (reset), `HIDDEN_IN_RENDERER`, `HIDDEN_IN_MINECRAFT`, `HIDDEN`. One thing at a time; kept until changed or the thing is gone.

## Block and fluid looks — `blockLook`, `fluidLook`, `blockLightColor`
[BlockLook.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/BlockLook.java) · [FluidLook.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/FluidLook.java)

```java
t.blockLook("#example:crystals", BlockLook.glass().glow(6));
t.fluidLook("example:oil", FluidLook.plain());
t.blockLightColor("example:pylon", 0x40A0FF);
```
- **Block looks**: `auto` (TMCGI decides from what Minecraft says), `plain` (no glass effects), `glass` (refraction, coloured light through it), `hidden` (TMCGI draws nothing: you show it). `glow(0..15)`: picture only, not the light around.
- **Fluid looks**: `auto` (by tags: water → TMCGI water, lava → glowing lava, others as Minecraft draws them), `water`, `lava`, `plain`, `hidden`. `glow(0..15)` for `lava` and `plain`; lava glows at 8 by default. A resource pack's labPBR emission for the fluid's texture adds to that glow.
- **Cost**: every change re-sends the whole loaded world. Settings only, never animation.
- Ids or tags (`#namespace:path`); an id wins over a tag; highest priority wins between translators. `null` releases.

## Textures — `texture(String)`, `texture(String key, Surface)`
[Surface.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Surface.java)

```java
int stone = t.texture("minecraft:block/stone");                    // block atlas sprite (render thread)
int skin  = t.texture("example:textures/entity/golem.png");        // texture file (render thread)
int metal = t.texture("golem_metal", Surface.of("example:textures/entity/golem.png")
        .roughness(0.25f).metallic(1)
        .emission("example:textures/entity/golem_glow.png"));     // own PBR material (any thread)
```
- **Sprite / file**: animated sprites play (their `.mcmeta`). From v3 also a texture Minecraft loaded without a file (a downloaded cape or skin: its id, e.g. `skin.cape().texturePath().toString()`); null until the download is done. A resource pack's labPBR `_n`/`_s` images next to a file are used with `OPAQUE`.
- **`Surface`**: your own PBR material, no naming convention: base colour (resource or PNG bytes) plus per-channel image or constant — `normal` (green down by default; `normalGreenUp(true)` for OpenGL/Blender maps), `roughness` (0 mirror … 1 matte, default 1), `metallic` (≥ 0.5 is metal; no partial metal), `specular` (F0 of non-metals, default 0.04), `emission` (0–1), `occlusion` (1 none). Grey images are read from their stored value. Channel images are sampled at the base image's size. Re-submitting under the same key replaces it everywhere (same id).
- **Limits**: images are scaled down to at most 1024 px per side; a `Surface` whose base is an animated strip does not animate; a missing image → `event=surface_failed` and `/tmcgi missed` failure.

## Models — `model`, `Mesh`, `Material`
[Model.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Model.java) · [Mesh.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Mesh.java) · [Material.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Material.java)

```java
Mesh mesh = new Mesh()
    .quad(stone, new float[]{0,0,0, 0,1,  1,0,0, 1,1,  1,1,0, 1,0,  0,1,0, 0,0})   // x y z u v per corner, CCW from the front
    .box(0, 0, 0, 1, 1, 1, 0xFF40FF40);                                         // 12 outline lines
Model m = t.model("pylon/" + id).mesh(mesh).at(x, y, z).material(Material.OPAQUE)
    .emissive(false).maxDistance(256);
```
- **Mesh**: quads (texture id or `NO_TEXTURE`, corners relative to the model's origin in blocks, optional ARGB per corner) and line segments (ARGB per end, constant screen width, no lighting). Build, hand over, do not change it afterwards.
- **Model**: `mesh`, `at` (world blocks), `transform(float[16])` (column-major, about the origin; cheap per frame), `material`, `color` (ARGB multiplies), `lighting` (GUIDE: 0 unlit … 1 lit), `emissive`, `visible`, `castShadow`, `lineWidth` (px), `throughBlocks` (lines seen through walls), `maxDistance`, `attachToRig`, `remove`.
- **Materials**: `OPAQUE` — lit, alpha-tested, two-sided, casts shadows, PBR maps. `GUIDE` — translucent by alpha, one-sided, no shadow, no PBR, `lighting` share; for ghosts, previews, overlays. `GLASS` (v3) — the blocks' glass material: thin translucent, what is seen through it takes the texture's colour, refraction as through a slab of `glassThickness` (default 2/16, a pane), texels of alpha 0.75+ solid; one-sided; its shadow is a cut-out (no coloured light behind it, unlike glass blocks); for windows, bottles, visors. The opacity is texture alpha × colour alpha: an opaque texture is see-through only with a colour alpha of about 0.4 (the body of vanilla stained glass). A part hook makes a captured part glass with `part.glass(thickness)` (with `part.color` for tint and alpha); a rig layer can use it too.
- **Cost**: the renderer makes one component per texture of a model's mesh (split above 16384 quads). Changing the mesh re-sends all of it. Keep textures per model few, merge nearby things into one model (a 16³ section is a good unit), hide far ones. At most 65536 models per translator.

## Rigs — `rig`, `rigInstance`
[Rig.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Rig.java) · [RigInstance.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/RigInstance.java)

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
[Light.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Light.java)

```java
t.light("pylon/" + id).kind(Light.Kind.POINT).color(0x40A0FF).brightness(1).radius(12)
 .attachToModel(m, 0.5, 1.2, 0.5);
```
- Kinds: `POINT`, `SPOT` (`cone`), `AREA` (`size`). Brightness 1 = a level-15 block light, scaled by the player's block light setting. Colours sRGB.
- Attach to an entity (`attachToEntity`), a model (`attachToModel`) or a rig socket/bone (`attachToRig`); they follow every frame.
- **Lamp housings**: a model or bone with a light attached casts no shadow by default, so it does not trap its own light. Override with `castShadow(true)` only deliberately (logged).
- **Cost**: shadows are expensive (default off; without shadows light passes through walls within the radius). At most 64 lights per translator are shown, nearest first.

## Weather — `weather`, `lightning`
[WeatherProvider.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/WeatherProvider.java) · [Weather.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Weather.java)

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
[View.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/View.java) · [ViewFilter.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/ViewFilter.java)

```java
View cam = t.view("camera/" + id).size(256, 256).rate(10).fov(70)
    .camera(x, y, z, yaw, pitch, 0)
    .feature("LumenReflections", false).feature("VolumetricFog", false)
    .filter(ViewFilter.hide().entity(player.getId()));
Identifier tex = Identifier.parse(cam.textureId());   // draw it with Minecraft's own rendering (or ResourceLocation, whichever your Minecraft has)
```
- The renderer draws the world from another camera into a texture Minecraft can draw (screens, mirrors, portals, maps).
- **Cost**: each update is about one more rendering of the main picture (Lumen included) plus a copy back a frame later. Keep it small (256–512 px), around 10 updates per second, `paused(true)` while unseen, `remove()` when done, switch off features it does not need.
- `filter`: `ViewFilter.hide()` or `ViewFilter.only()` with layers (`BLOCKS`, `FAR_TERRAIN`, `ENTITIES`, `BLOCK_ENTITIES`, `MODELS`, `PARTICLES`, `HAND`), Minecraft entity ids, and your own models and rig instances. Sky, sun, clouds and fog are features, not objects.
- Picture size 16–2048 px each side, rate 0.1–60 per second.
- Screen buffers (v2, below) are views without a camera of their own: they share the views' limits and count as `views` in `/tmcgi translators`.

## Particle effects — `effect` (API v2)
[Effect.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Effect.java)

```java
Effect torch = t.effect("torch/" + id).at(x, y, z);            // or attachToEntity / attachToModel / attachToRig
torch.emitter("flame").rate(25).blend(Effect.Blend.ADDITIVE).sprite(t.texture("minecraft:textures/particle/flame.png"))
     .lifetime(0.6f, 0.9f).sphere(0.08f, false).velocityCone(0, 1, 0, 8, 0.6f, 1).rotation(0, 360)
     .sizeCurve(new float[]{0, 0.2f, 1}, new float[]{0.1f, 0.3f, 0.05f}, 1)
     .colorOverLife(4, 2, 1, 1, 1.5f, 0.3f, 0.05f, 0);         // colour above 1 glows
torch.light(1, 0.65f, 0.35f, 1, 10).lightFlicker(0.7f);
```
- **When**: a mod's particles TMCGI does not capture or captures flat, effects of the mod's own (fire, smoke, sparks, magic, muzzle flashes, trails, rain), or something the translator adds. The renderer simulates and draws the particles on its GPU (Niagara): nothing per particle and nothing per frame goes over the connection.
- **Structure** (Niagara's): an effect has up to 8 emitters; each spawns (`rate`, `burst` at each start or `trigger()`), sets every new particle's first values (init modules: `lifetime`, `sphere` / `box`, `velocityCone` / `velocityOutward`, `size`, `color`, `rotation`, `subUvFrame`), changes particles every frame (update modules: `acceleration`, `drag`, `colorOverLife` / `colorCurve`, `sizeOverLife` / `sizeCurve`, `spin`, `vortex`, `attractor`, `subUvPlay` / `subUvOverLife`, `collide`) and draws them (`sprite(texture)` or `ribbon(texture)`, `subUv(columns, rows)` for a flipbook, `blend` TRANSLUCENT lit or ADDITIVE unlit, `worldSpace`). Modules run in call order; the same module twice adds up. Up to 32 modules per emitter; `clear()` starts its list again.
- **Units**: blocks, seconds, Minecraft's axes, positions relative to the effect. Colours linear 0–1; above 1 glows.
- **Light**: one light per effect (`light`, `lightFlash`, `lightFlicker`, `lightShadows`), not per particle.
- **Realistic smoke (v3)**: `sprite(Effect.SMOKE)` is the renderer's smoke flipbook (8 x 8 puffs, set automatically); pick a random puff with `subUvFrame(0, 63)`, add `rotation(0, 360)`, a growing `sizeCurve` and a fading `colorCurve`, and `softEdge(about the size)` so puffs do not cut hard lines into the ground. Translucent smoke is lit by the world; additive with a hot colour (above 1) makes exhaust and fire. Example: `examples/manpads-tmcgi` (missile trails).
- **Limits and cost**: at most 64 effects per translator are shown (nearest first), 8 emitters each. An effect is culled as a whole with a fixed box around its place, 20 blocks each way by default; `reach(blocks)` (v3, 1 to 512) sets it for long trails (speed times lifetime) and big explosions (their radius). `collide` uses the renderer's scene (distance fields, then the screen's depth). Changing an emitter re-sends its definition; set it up once, then only move the effect or `trigger` / `active` it.
- **Rule 5**: when the renderer is not showing, effects are not drawn: Minecraft draws the mod's own particles then. Cancel the mod's particles only while `rendererShowing()`.

## Cloth — `cloth`, `Cloth`, `ClothMesh` (API v3)
[Cloth.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/Cloth.java) · [ClothMesh.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/ClothMesh.java)

```java
ClothMesh mesh = ClothMesh.grid(10/16f, 1, 10, 16, u0, v0, u1, v1).pinAbove(0);   // a sheet hanging from its top edge, front +z
Cloth cape = t.cloth("cape/" + id).mesh(mesh).texture(t.texture(capeTexture)).fabric(Cloth.Fabric.CLOTH)
    .capsule(0, -0.05f, -0.15f, 0, -0.7f, -0.15f, 0.14f)                          // the body, in the cloth's axes
    .attachToEntity(id, 0, 1.5, -0.15).rotation(180, crouched ? -28 : 0, 0);        // per frame: cheap
```
- Simulated by the renderer (Chaos Cloth) and drawn only there: Minecraft's picture does not show it, nothing in the game collides with it. Hide what the mod draws itself with a part hook while the cloth stands in.
- **Axes**: the cloth's own: x left, y up, z forward. Attached to an entity: its body's (body yaw for living entities), then `rotation`. Attached to a model: the model's. Free (`at`): the world's, then `rotation`.
- **Mesh**: shared vertices (one connected sheet), triangles CCW from the front, a rest shape (hanging straight). Each vertex has a freedom (blocks it may move from its place; 0 pins it to the attachment). A cloth needs pinned vertices. `OPAQUE` draws both sides (the same texture), `GUIDE`/`GLASS` the front only.
- **Physics**: `fabric(SILK|CLOTH|CANVAS|LEATHER)` or `density`, `stiffness(stretch, bend)`, `damping`, `drag`, `gravity`; `wind(x, y, z)` blocks a second plus `weatherWind(share)` of the renderer's weather wind.
- **Colliders**: `sphere`, `capsule` in the cloth's axes, moving with it (at most 16).
- **Cost**: a new mesh, new colliders or a new density rebuild the cloth (milliseconds, the simulation restarts from rest); look, other physics, placement and wind are cheap. CPU simulation per cloth: keep vertices to a few hundred, at most 32 cloths per translator are shown (the nearest). `reset()` after a teleport; jumps over 4 blocks reset by themselves.
- **Stability**: stretch is limited from the pinned vertices outwards, so pin a whole edge. The renderer feels at most about 6 blocks a second of the attachment's motion (fast flight does not fling the cloth) and restarts a cloth that blew up from rest.
- Example: `examples/cape-cloth-tmcgi` (players' capes); its section in examples.md lists the pitfalls met and their fixes.

## Dynamic textures — `dynamicTexture` (API v2)
[DynamicTexture.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/DynamicTexture.java)

```java
DynamicTexture screen = t.dynamicTexture("monitor/" + id, 192, 144);
t.model("monitor/" + id).mesh(new Mesh().quad(screen.id(), corners)).at(x, y, z).emissive(true);
// whenever the mod's screen changes (any thread):
screen.fill(0, 0, 192, 16, 0xFF203040).pixels(x0, y0, w, h, argb, offset, stride);
```
- **When**: in-world screens, monitors, displays, maps, terminals: anything whose picture the mod changes while it is shown. The translator writes the pixels; what is shown and how the player uses it stay the mod's own logic in Minecraft.
- **Pixels**: ARGB ints (sRGB, straight alpha), rows from the top left; a new texture is transparent black. `pixel`, `fill`, `pixels(rect)`, `pixels(all)`, `read`, `linear(true)` for smooth filtering (default sharp pixels).
- **Cost**: the writes of one frame are merged into the rectangle around them, and only that rectangle goes to the renderer (raw pixels, written in place). Up to 1024 × 1024; all dynamic textures together send at most 4 MB a frame, the rest follows in the next frames (the newest pixels always arrive). A texture no shown model uses is not sent. Write only what changed: a cursor or one line of text costs almost nothing, a full 1024² repaint every frame costs 4 MB a frame.
- The same key and size return the same texture; another size starts it anew under the same id. `remove()` frees it; the id stays the key's.

## Screen buffers — `screenBuffer` (API v2)
[ScreenBuffer.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/common/src/main/java/dev/leon/tmcgiue/api/ScreenBuffer.java)

```java
ScreenBuffer heat = t.screenBuffer("thermal", ScreenBuffer.Kind.MASK)
    .size(320, 180).rate(30).throughWalls(true);              // the window's aspect, for square pixels
heat.mark(entity.getId(), 255).mark(model, 128);              // 0 unmarks
Identifier tex = Identifier.parse(heat.textureId());          // draw it in the mod's HUD (or ResourceLocation)
```
- **When**: overlays that need the world's depth or where certain things are on screen: thermal or night vision, scanners, mobs highlighted through walls. The buffer is read from the renderer's main picture itself (no other camera renders anything) and comes back as a Minecraft texture; the mod draws with it in its HUD, and TMCGI shows the HUD over its picture.
- **Kinds**: `DEPTH` — distance along the view direction ÷ `far` (default 256 blocks) in 24 bits (r high byte, then g, b); `DEPTH_GRAY` — 8-bit grey, white near, black at `far`; `MASK` — each marked entity, model or rig instance in its value (1–255) as grey, everything else black, only where seen unless `throughWalls(true)`. Translucent parts are not in the mask.
- **Cost**: one pass over the picture at the buffer's size plus the copy back; a mask also draws the marked objects once more (custom depth). Small sizes (a quarter of the window is plenty), `paused(true)` while unused, `remove()` when done.
- **Timing**: it arrives a frame or two after the picture it was read from; the overlay trails a little while the camera turns.
