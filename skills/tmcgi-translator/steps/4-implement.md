# Step 4 — Implement

Implement the triage table one row at a time, highest priority first. After each row, build, run, and check that row (step 5's per-row checks) before starting the next. Exact signatures are in the Javadoc of the API package: https://github.com/leon5209999/TMCGI-Bridge/tree/main/common/src/main/java/dev/leon/tmcgiue/api — usage, cost and limits per primitive are in [api-guide.md](../reference/api-guide.md).

## 4.1 By verdict

### Look rows
Call once at registration (or when the user changes a setting), never per frame: each change makes TMCGI send the whole loaded world to the renderer again.
```java
translator.fluidLook("#c:oil", FluidLook.plain())
          .blockLook("example:crystal_glass", BlockLook.glass())
          .blockLightColor("example:pylon", 0x40A0FF);
```
Prefer tags (`#c:...`, `#modid:...`) when the mod tags its blocks: one call covers all of them.

### Adjust rows
- **Part hooks** (`hookParts`) change how TMCGI shows what it already captures: `emissive`, `guide(lighting)`, `castShadow`, `color`, `hide`. Register them for the type ids (or drawing class prefixes) they concern; never for a whole channel unless needed. They run on the render thread many times a frame: compare strings you prepared beforehand, allocate nothing.
- **Particle hooks** (`hookParticles`): `emissive`, `size`, `color`, `hide`.
- **Visibility** (`entityVisibility`, `blockEntityVisibility`): one thing at a time, kept until changed or the thing is gone.

### Translate rows
1. **Stop TMCGI capturing it**, if TMCGI captures anything of it: `claim(channel, id)`, `claimMod(modId)` or `claimRenderType(name)`. What you claim is no longer captured, so you must show all of it — or claim narrowly and leave the rest (held items, armour, name tags, fire) to TMCGI. Things TMCGI never captured (suspect direct draws) need no claim.
2. **Submit it** with the primitives the row lists:
   - Static or rarely changing geometry → `model(key)` + `Mesh` (+ `texture(...)` or `texture(key, Surface)`).
   - Moving as a whole → the same model, moved with `at(...)` and `transform(float[16])` every frame (cheap; the mesh is not re-sent).
   - Animated in parts (bones) → `rig(key)` once, `rigInstance(key, rig)` per object, `pose(...)` + `commit()` per frame.
   - Lines, outlines, ghost blocks → `Mesh.line` / `Mesh.box`, `Material.GUIDE`.
   - Lights → `light(key)` attached to an entity, model or rig socket.
   - Weather/sky → `weather(provider)`, `lightning(x, y, z)`.
   - Screens/cameras → `view(key)` with `filter(ViewFilter...)`, its texture drawn by Minecraft through the texture id it gives.
   - Particle effects (v2) → `effect(key)` placed or attached, its emitters set up once; per frame nothing (the renderer simulates them). `trigger()` restarts bursts, `active(false)` stops spawning.
   - Screens and displays whose content changes (v2) → `dynamicTexture(key, w, h)` on a model quad; write only the pixels that changed, when they change. The mod's own input handling stays as it is.
   - Overlays that need the world's depth or a mask of things on screen (v2) → `screenBuffer(key, kind)`; `mark` what the mask should show; draw its texture in the mod's HUD (TMCGI shows the HUD over its picture).
   - Cloth (v3) → `cloth(key)` per object with a `ClothMesh` (pin the attached edge), a texture, a `Fabric` and colliders, set up once; per frame only `attachToEntity` / `attachToModel` / `at`, `rotation`, `visible`, and physics other than density when the conditions change (in water). Remove it when the object goes. Hide the captured original with a part hook while the cloth stands in.
   - Glass (v3) → `Material.GLASS` (+ `glassThickness`) on models and rig layers; `part.glass(thickness)` in a part hook for captured parts.
3. **Skip the mod's own drawing** only per hard rule 5 (`active()`, `rendererShowing()`, claimant is you or nobody). Skipping is an optimisation and prevents double drawing in captured channels; when the renderer is not connected Minecraft needs the mod's own drawing.

## 4.2 Patterns every translator needs

### Keys and lifetime
- Keys are your own strings, stable for the thing's life: `"beam/" + beamId`, `"section/" + sectionX + "," + sectionY + "," + sectionZ`. The same key returns the same object; `remove()` frees it and the key can be reused.
- Remove what you made when the thing goes away: entity removed, chunk or section unloaded, block broken, the target mod's own reset, **world or dimension change**. Track your keys per owner (a map from section to its model keys) so you can remove them all.
- Hide (`visible(false)`) rather than remove when the thing will be back soon (a toggle).

### Threads
- API calls are allowed from any thread; changes show from the next frame.
- Minecraft's client state (level, entities, models, textures) only on the client/render thread.
- `Translator.texture(String name)` must be called on the client's render thread (it may resolve the name right away). `texture(key, Surface)` may be called from any thread.
- Do heavy work (building meshes for thousands of blocks) in a per-tick budget on the render thread, or on your own worker with only plain data, then hand the result over.

### Per-frame work
- `translator.onFrame(task)` runs on the render thread before TMCGI sends each frame. Its time counts in the translator's health (`frame_ms`, `peak_ms`); over budget TMCGI logs `event=slow`.
- Commit rig poses and move models there. Do not rebuild meshes per frame; change transforms and poses instead.

### Errors
- Wrap your per-tick and per-frame code; on an exception call `translator.reportError(e)`. TMCGI pauses the translator (10 s, doubling up to 5 min), captures its content again meanwhile, and logs `event=paused`. Exceptions thrown out of hooks pause it the same way.
- Never let an exception reach the target mod's or Minecraft's code from a mixin.

### Fallback log lines and health
- Every case you leave to TMCGI's capture gets one log line with the reason, once per type: `[Example-TMCGI] example:golem is left to TMCGI's capture: its renderer has layer com.example.SparkLayer`. Use a fixed prefix so it can be grepped.
- Count your hook hits. If a mixin that should fire (the target mod's content is on screen) has not fired after a while, log once that the hook is not working with this version of the target mod.

### Materials
- `Material.OPAQUE` for real surfaces (lit, casts shadows, PBR maps); `Material.GUIDE` for overlays and ghosts (translucent by alpha, no shadow, lighting share 0–1).
- Glow: `Model.emissive(true)`, or per pixel with `Surface.emission(...)`.
- Your own PBR: `Surface` (base + normal, roughness, metallic, specular, emission, occlusion). No resource-pack naming is needed.

## 4.3 Keep the user informed
After each row: what was done, how it was checked, what the user should look at in game, and anything that turned out impossible.
