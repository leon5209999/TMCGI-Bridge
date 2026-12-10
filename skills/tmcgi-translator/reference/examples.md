# Example translators

Five working translators in the repository, each showing a different part of the API. Read the one closest to your triage table before writing code.

All examples: https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples

The examples are built for the main Bridge's Minecraft version. Their API code works unchanged on every Bridge; for another version their mixins, hook points and Minecraft calls follow that version's traits ([versions.md](versions.md): capture model, run-time names, Java, resource ids, partial tick).

## Litematica — submitting geometry the Bridge never sees

https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/litematica-tmcgi

**Problem (triage):** Litematica's schematic projection (ghost blocks) and its selection boxes are drawn through its own buffers. `/tmcgi missed` lists them as suspect direct draws; TMCGI captures none of it. Verdict: Translate. Nothing to claim (TMCGI never had it).

**What it shows:**
- **Hooking the build, not the draw.** `@Pseudo` mixins with string targets on Litematica's chunk builder (`rebuildChunk`, head and tail) bracket one 16³ section rebuild; mixins on its `renderBlock` / `renderFluid` see each block Litematica decided to show (already filtered by its display mode). No Litematica jar on the compile classpath (`@Coerce Object` for its types).
- **Every return path.** The rebuild returns early when its task was cancelled; publishing at that return would wipe the section. It checks the task state first.
- **Worker thread → render thread.** Blocks are collected on Litematica's worker, published per section; the translator turns changed sections into models within a 4 ms budget per tick.
- **Models per section and tint**, `Material.GUIDE` with Litematica's ghost alpha, faces between neighbouring projected blocks culled, already-published neighbours rebuilt when a section is published.
- **Lines**: selection and placement boxes as `Mesh.box` line models (`SelectionOutlines`), mirrored even while Litematica's own overlay is hidden.
- **Reading the target's settings** by reflection (visibility toggle, translucency), with a safe default and one warning.
- **Lifetime**: sections leaving range and world reloads remove their models.

Files: `LitematicaTranslator` (entry point, per-tick building), `SchematicSections` (collector fed by mixins; no API classes), `SelectionOutlines`, `mixin/`.

## GeckoLib — rigs instead of re-sent meshes

https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/geckolib-tmcgi

**Problem (triage):** GeckoLib entities are captured as custom geometry, re-sent every frame with animation baked into vertex positions: costly, and features like glow layers are lost. Verdict: Translate with rigs; one translator for the library covers every mod built on it.

**What it shows:**
- **A library translator**: it targets `geckolib`, not a specific mod; any GeckoLib entity becomes a rig.
- **Rig per model, instance per entity**: bones and their cube meshes sent once (`Rig`), each frame only bone matrices (`RigInstance.poseModel` from GeckoLib's own pose stack) and `commit()`.
- **Mixins on the library's render path** (`RenderPassInfo.captureModelRenderPose` at RETURN, `CuboidGeoBone.render` at HEAD) to read bone matrices and skip GeckoLib's cubes for handled entities.
- **Skipping drawing correctly without claiming**: it claims nothing, so held items, armour, name tags and fire stay captured by TMCGI. It skips GeckoLib's cubes only for entities it shows, only while `active()` and `rendererShowing()`, and leaves an entity type alone when another translator is its claimant.
- **Recognising by kind**: any `TextureLayerGeoLayer` drawn with the `eyes` render type on the same texture is treated as a glow mask (rig layer 1, emissive), whichever mod it is in. A layer drawn another way makes that renderer fall back to TMCGI's capture, with one log line giving the reason.

Files: `GeckoLibTranslator` (entry point; no GeckoLib classes), `GeckoRigs` (rigs, instances, fallback decisions), `mixin/`.

## MANPADS — a realistic Niagara smoke trail (API v3)

https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/manpads-tmcgi

**Problem (triage):** MANPADS turns arrows into missiles on the server. The client sees an arrow and, each tick, `minecraft:smoke` and `minecraft:flame` sent as long-distance particles just behind it. TMCGI captures them as vanilla particles: a dotted trail. Verdict: Translate the particles into one effect per missile. No MANPADS classes are needed.

**What it shows:**
- **Recognising the source from what the client sees**: a moving arrow with smoke or flame along its recent path is a missile. `hookParticles` hides those particles (renderer only) and the arrow gets an effect with `attachToEntity`.
- **A realistic smoke emitter**: `sprite(Effect.SMOKE)` (built-in 8×8 flipbook, `subUvFrame(0, 63)`), `worldSpace(true)`, `softEdge`, random rotation and spin, drag, slight buoyancy, `sizeCurve` growing over seconds, `colorCurve` from an orange glow (values above 1) to grey to transparent. The rate follows the speed (about six puffs a block) so the trail stays closed. A short additive exhaust emitter and a flickering effect light sit at the nozzle.
- **`reach` sized to the trail**: speed × smoke lifetime, so a long trail is not culled with its origin.
- **Beyond the entity's tracking range**: the client drops the arrow at 4 chunks while its particles keep coming. The missile becomes a ghost: the effect is detached (`attachToEntity(-1, ...)`, `at(...)`), moved to its newest particle each time one arrives and extrapolated between them and while they are out of view (TMCGI only captures particles in view).
- **Ending on time**: an arrow that vanishes near the player was removed (it exploded). A ghost in view whose particles stop for 0.3 s has exploded. Either way: `active(false)`, `removeLight()`, and `remove()` once the last smoke has lived out its lifetime. Its last vanilla particles stay hidden while its path is kept.

Files: `ManpadsTmcgi` (the whole translator, one class).

## Cape cloth — players' capes as simulated cloth (API v3)

https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/cape-cloth-tmcgi

**Problem (triage):** Minecraft draws a cape as a stiff board that tilts by an angle. Captured, it is exactly that. Verdict: Translate into a `Cloth`; hide the captured cape with a part hook.

**What it shows:**
- **A cloth per player**, made when a cape shows and removed when it does not (no cape, hidden in the skin settings, invisible, wings on the chest): `ClothMesh.grid` of the cape's size and texture region, `pinAbove(0)` for the shoulders, `Fabric.CLOTH`.
- **A downloaded texture**: `translator.texture(cape.texturePath().toString())` takes a texture Minecraft loaded without a file.
- **Attached to the body**: `attachToEntity` follows the body yaw; `rotation(180, …)` turns the sheet's front backwards; crouching moves the top and tilts it; swimming and crawling turn it with the lying body.
- **Water**: buoyant and slowed under water by cheap physics changes (gravity, damping, drag), no rebuild.
- **Colliders**: four capsules (body and legs) in the cloth's axes keep the cape off the player.
- **Hiding the original only when replaced**: the part hook compares the part's texture with the cape texture of a player that has a cloth.
- **First person**: the own cape is hidden (`visible(false)`), the camera being inside the player.

**Pitfalls and fixes** (hit while building it):

| Symptom | Cause | Fix |
|---|---|---|
| Two capes in the renderer's picture | The captured vanilla cape is still drawn | `hookParts(Channel.ENTITIES, …, "minecraft:player")` and `part.hide()` when `part.texture()` is that player's cape texture. Hide it only for players that have a cloth, or the cape vanishes for players out of the cloth's range. |
| The cape stretches far below the feet | Too few pinned vertices: the renderer limits stretch from the pinned vertices outwards (long range attachments) | Pin the whole attached edge (`pinAbove(0)`), not one or two corners. Keep `stiffness` stretch at 1 for cloth that must not stretch. |
| The cape hangs in front of the body or inside it | The sheet's front is +z (the entity's forward) | `rotation(180, …)` to hang it on the back, with the attachment `dz` negative (behind the body). |
| The texture is mirrored | `grid` puts `u0` at the cloth's -x, which `rotation(180)` turns to the entity's left, as seen from behind | Keep `u0 < u1` for a back-hung sheet. If it still reads mirrored, swap `u0` and `u1`; do not flip an axis. |
| The cape turns with the head | Using the head's yaw for the pose | `attachToEntity` already follows the body yaw. Do not place it yourself from `getYRot()`. |
| The cape cuts into the body | Collider coordinates in the wrong frame or sign: they are in the cloth's axes after `rotation`, so the entity's forward is the cloth's -z when turned 180 | Put the body capsules at the same `z` as the sheet's `dz`, a little wider than the body (2.2 px for a 2 px half-width), since the cloth has a thickness. |
| The cape cuts into the leaning body when crouching | The body leans forward and drops | While `isCrouching()`: lower the attachment, move it further back and tip it (`rotation(180, -28, 0)`). |
| The own cape fills the screen in first person | The camera is inside the player | `visible(false)` for the own player in first person. |
| A cape on a player with wings, invisible or with capes turned off | Not checking vanilla's conditions | Only make a cloth when `skin.cape() != null`, `isModelPartShown(CAPE)`, `!isInvisible()` and the chest item has no `DataComponents.GLIDER` (covers modded gliders, unlike `Items.ELYTRA`). |
| No texture on the cape | Capes are downloaded textures without a file | `translator.texture(cape.texturePath().toString())` (API v3 takes downloaded textures). `cape()` is null until the download finishes: try again next frame. |
| Cloths pile up, or old capes stay | Cloths live until `remove()` | Track cloths per entity id: remove those not seen this frame, all of them when the level is gone, and rebuild when the cape texture changes. Limit the range (64 blocks here): at most 32 cloths per translator are shown. |
| The cape flies out when flying fast | (Handled by the renderer) | The renderer feels at most about 6 blocks a second and 40 blocks a second squared of the attachment's motion, and restarts a cloth that blew up from rest. Moves over 4 blocks in a frame reset by themselves; call `reset()` after a respawn or a dimension change. |
| The cape floats above the player when swimming or crawling | `attachToEntity` follows the body's yaw only; Minecraft also pitches the whole body about the feet (`AvatarRenderer.setupRotations`) | Compute the body pitch as Minecraft does: `lerp(getSwimAmount(pt), 0, isInWater() ? 90 + getXRot(pt) : 90)`; when `isVisuallySwimming()`, move the hang point by (0, -1, -0.3) in the body's axes first. Turn the hang point by that pitch about the feet (`y' = y cos - z sin`, `z' = y sin + z cos`) and subtract the pitch from the cloth's own: `rotation(180, tilt - bodyPitch, 0)` (a pitch before a 180 turn is the opposite pitch after it). The colliders, in the cloth's axes, follow. |
| The cape swings in water as in air | Physics are set once | Switch cheaply when the player is under water or swimming: `gravity(0.15)` (buoyancy), `damping(0.15)`, `drag(1)`, `weatherWind(0)`; restore the fabric's damping and drag, gravity 1 and weather wind 1 when out. Set only on a change, and do not touch `density` or the mesh (those rebuild the cloth). |
| Legs poke through when running | The colliders are fixed capsules; the legs swing | Acceptable for a cape. For tight clothing, move the colliders with the limbs each frame (cheap) or use fewer, larger ones. |

Files: `CapeCloth` (the whole translator, one class).

## API test fixture — one minimal use of every primitive

https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/lamp-housing-test

A test translator, not an adaptation: client commands (`/tmcgitest ...`) that exercise each primitive in isolation. Use it as a cookbook of short, correct calls:

| Command group | Shows |
|---|---|
| `part`, `visibility` | `hookParts` on a selected entity; `entityVisibility` / `blockEntityVisibility` modes |
| `blockcolor` | `blockLightColor` |
| `light` | point light attached to the player; spot and area lights |
| `mesh` | quads with corner colours and line borders (`GUIDE`, `OPAQUE`), lines through walls, `Surface` from constants (`pbr`) and from PNG bytes made in code (`pbrmaps`), `Model.transform` rotation and scale (`spin`) |
| `weather` | a `WeatherProvider` for rain, snow, fog, clouds, wind, dust; `lightning` |
| `view` | an extra view drawn on the HUD; `ViewFilter` hide/only by entity, layer and model |
| `rig` | a small rig with bones, hidden bones and removal |
| `look` | `fluidLook` and `blockLook` variants |

API v2 commands (each with its own translator declared `"v2+"`, inactive on a v1 TMCGI):

| Command | Shows |
|---|---|
| `/tmcgieffect sparks\|fire\|smoke\|magic\|boom\|torch\|flipbook\|bounce\|rain\|trail` (`trigger`, `off`, `on`, `clear`) | `Effect`: emitters, init and update modules, additive and translucent sprites, curves, flipbooks, collision, a ribbon and world-space particles following the player, effect lights (`EffectDemo`) |
| `/tmcgiscreen place\|remove` | `DynamicTexture` on a glowing model quad: a clock redrawn each second, a bar and a wave redrawn each frame, only changed pixels written (`ScreenDemo`) |
| `/tmcgithermal mask\|seen\|depth\|off` | `ScreenBuffer`: a mask of living things through walls or only where seen, and the depth as grey, drawn in the HUD over the renderer's picture (`ScreenBufferDemo`) |

Also `/tmcgilamp place|shadow|open|move|hide|show|clear`: a lamp housing (a model with a light attached via `attachToModel`; the housing casts no shadow unless forced).

Files: `LampTest` (entry point, lamp housing commands), `ApiTests` (`/tmcgitest` commands), `RigFixture`, `ParticleTest` (`hookParticles`), `EffectDemo`, `ScreenDemo`, `ScreenBufferDemo` (API v2), `MonitorHud` (draws the view's texture and the screen buffer).
