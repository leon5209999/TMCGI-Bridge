# What the Bridge already captures

Read this before you estimate anything. TMCGI Bridge captures a lot on its own, and it does so by running Minecraft's (and therefore every mod's) normal rendering code with a recording collector: a mod's content is usually captured even though nobody wrote anything for that mod. A translator is needed only where a mod's drawing leaves those paths. Assessments that skip this check overestimate the work (they plan to rebuild things the Bridge already shows, such as a gun mod's first-person weapon) and miss the real gaps.

This page lists the capture paths of the Bridge for API v3. **It is a map, not the authority: confirm in the Bridge's source** (links below), which is what the running Bridge does. If the source and this page disagree, the source wins.

Source: https://github.com/leon5209999/TMCGI-Bridge/tree/main/src/main/java/dev/leon/tmcgiue

## The capture paths

| Content | How the Bridge gets it | Captured from mods automatically when | Source |
|---|---|---|---|
| **Blocks** (terrain sections) | The baked quads of each block state's model (`BlockStateModel.collectParts`), its shape, and its textures with their `.mcmeta` animation | The block has a normal block model (vanilla JSON, Fabric model API, resource packs). Models that differ by position are handled for the common cases | [SectionTracker.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/SectionTracker.java), [BlockExport.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/BlockExport.java) |
| **Fluids** | Fluid states in the sections, with their sprites and tint; water gets TMCGI's water material | Any fluid in the world. Mod fluids that should not look like water are a *look* (`fluidLook`), not a takeover | BlockExport.java |
| **Entities** | Every entity within 96 blocks goes through Minecraft's `EntityRenderDispatcher` extract + submit with a recording `SubmitNodeCollector` | Its renderer submits through the collector (see the submit calls below). Mod entities, their layers, armour, held items, name tags and fire are all captured this way | [EntityCapture.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/EntityCapture.java) (`recorder()`) |
| **Block entities** | Re-extracted from the loaded chunks around the camera (`BlockEntityRenderDispatcher`) into the same collector | Same as entities: chests, signs, machines, animated parts drawn by a block entity renderer | EntityCapture.java (`recordBlockEntities`) |
| **First-person hands and held items** | Minecraft's own `FirstPersonHandsAndItemsRenderer.submitHandsWithItems`, posed as `GameRenderer.renderItemInHand` does, into the same collector; the renderer's camera applies the view bobbing | The mod's first-person rendering runs inside that renderer: item models, special item renderers, custom geometry submitted for the held item, and mixins that change the arm or item pose there. Gun, tool and weapon mods that render their first-person model this way are captured, including their animations | EntityCapture.java (the first-person hand method calling `submitHandsWithItems`) |
| **Third-person held items** | Through the holder's entity renderer (entity path) | Always, when the holder's renderer submits them | EntityCapture.java |
| **Custom geometry** | `submitCustomGeometry`: the mod's own vertex code runs against a recording `VertexConsumer`; the mesh becomes a shape + a place. Texture and flags come from the render type. A mesh that changes every frame is re-sent every frame (up to a limit) | The mod submits it through the collector (most modern mods' "draw my own quads" code does). On by default (`capture.customGeometry`) | EntityCapture.java (`recordCustomGeometry`), [core/MeshCache.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/core/MeshCache.java) |
| **Particles** | Every textured quad Minecraft puts into `QuadParticleRenderState` (position, uv, colour); glow from the light the particle asks for. A quad group drawn with a texture of its own (not an atlas) gets it as an atlas of one picture. Particle groups that are not quads (models, custom geometry) are drawn through the same recording collector as entities, as stand-in entities | Any particle, vanilla or mod. What is left out (no such texture, texture not readable, more quads than a frame carries, a non-quad group that made nothing) is listed in `/tmcgi missed` → `particles_dropped` | [ParticleCapture.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/ParticleCapture.java), EntityCapture.java (`recordParticleGroups`) |
| **Block light** | Each block's light level, coloured by [EmitterColor.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/EmitterColor.java) (translator override, config, vanilla table, else the brightest pixels of the block's sprite) | Any light-emitting block, mods' included. Wrong colour → `blockLightColor` |  |
| **Held and dropped light sources** | [DynamicLights.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/DynamicLights.java): a held or dropped item whose block gives light | The item places a light-emitting block. Non-block items (a glowing gun, a flashlight item) give no light → `light` |  |
| **Name tags, text** | `submitNameTag`, `submitText` → images ([LabelExport.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/LabelExport.java)) | Always |  |
| **Block breaking cracks** | [BlockBreakExport.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/BlockBreakExport.java) | Always |  |
| **Weather** | Minecraft's rain, snow and thunder state, plus TMCGI's own fog weather | Vanilla weather. A mod's own weather system is not seen → `weather` |  |
| **Interface** | The finished interface layer (HUD, screens, inventories, tooltips, overlays drawn in the GUI pass) shown over the renderer's picture | Everything drawn in the GUI pass, including a mod's scope overlay, crosshair or HUD | [UiCapture.java](https://github.com/leon5209999/TMCGI-Bridge/blob/main/src/main/java/dev/leon/tmcgiue/UiCapture.java) |

**The submit calls the collector records** (entities, block entities and first-person hands): `submitModel`, `submitItem`, `submitBlockModel`, `submitMovingBlock`, `submitNameTag`, `submitText`, `submitFlame`, `submitCustomGeometry`. Any other submit call is not recorded: it is logged once and listed in `/tmcgi missed` → `unhandled_calls`. Check the current list in `recorder()` in EntityCapture.java.

## What is not captured

- **Drawing past the submit system**: a mod that records its own render passes or pipelines for the world (its own `RenderPipeline` drawn directly, a level render event that draws immediately, cached GPU buffers drawn by itself). While the renderer runs, Minecraft's world draw calls are dropped, so such drawing simply vanishes. `/tmcgi missed` lists it as a `suspect` direct draw with the mod's class.
- **Raw OpenGL or Vulkan** calls outside Minecraft's render passes (not even counted by `/tmcgi missed`).
- **Custom shaders and post-processing** (distortion, bloom, scope blur, screen effects in the world): the renderer has its own shading; only the API's fixed materials and parameters exist.
- **Particles drawn past Minecraft's particle system** (the mod's own particle engine or pipeline): not captured; they show as `suspect` direct draws in `/tmcgi missed`. Particles that are captured but dropped in a frame are in `particles_dropped`. A captured particle is drawn as flat quads: a mod's effect that should look like a real effect can be replaced with an `Effect` (v2). A muzzle flash or similar effect is often not a particle at all but part of the weapon's model (captured with the hand): check that first.
- **The content of in-world screens** drawn by a mod into a texture of its own that changes in place (`DynamicTexture` of Minecraft): the Bridge reads such a texture once, so the renderer shows it frozen → `dynamicTexture` (v2).
- **Light from non-block things**: a muzzle flash, a glowing projectile, a laser, a lamp entity. They are drawn (if captured) but give no light → `light`.
- **A mod's own sky, fog or weather** systems.
- **Content outside the capture ranges**: entities and block entities beyond 96 blocks.

## How to check a mod against this (before any estimate)

For each visible thing of the target mod:

1. **Follow its drawing code to where it ends.** In the mod's source (or decompiled jar: `javap -c -p`, or a decompiler), from the renderer class to the call that actually draws:
   - ends in a `SubmitNodeCollector.submit*` call from the list above → **captured**; at most an *adjust* or *look* is needed;
   - ends in `submitCustomGeometry` with a `VertexConsumer` → **captured** as custom geometry (check it is not changing every frame in a way that costs too much);
   - runs inside `FirstPersonHandsAndItemsRenderer` (first-person item, arm, weapon) → **captured** with the hand;
   - ends in the mod's own render pass, pipeline, GPU buffer or GL call, or in a level render event that draws at once → **not captured** → *translate*.
2. **Find out what the mod hooks.** List its mixins (`<modid>.mixins.json`) and render events. A mixin into `ItemInHandRenderer`, `FirstPersonHandsAndItemsRenderer`, `ItemRenderer` or an entity renderer usually keeps the drawing inside a captured path; a mixin into `LevelRenderer` / `GameRenderer` that adds drawing usually does not.
3. **Confirm in game**, because reading code can be wrong: `/tmcgi missed 10` with the thing on screen (is it a `suspect` direct draw?), `/tmcgi inspect` looking at it (what was captured, how many records). Ask the user to look at the renderer's picture.
4. **Only then** classify the row (step 1.3) and estimate.

When you give the user an estimate of difficulty or effort, state for each row which capture path you checked and how (source, `missed`, `inspect`, the user's eyes). Rows you could not check are "unknown", not "needs translation".
