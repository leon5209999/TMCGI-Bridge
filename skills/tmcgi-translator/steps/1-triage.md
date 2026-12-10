# Step 1 — Triage

Decide, for everything the target mod shows, whether it needs a translator at all, and if so which API. The output is the **triage table**; every later step works from it.

## Input

- The Minecraft version(s) the translator is for, and the target mod's jar for each (and its docs or wiki, if any). Read [versions.md](../reference/versions.md) first.
- For each version, a game with that version's TMCGI Bridge, the TMCGI renderer and the target mod installed, in a world where the mod's content is present: spawn its entities, place its blocks and machines, run them, trigger its effects, fill its fluids, wait for its weather.

If you cannot run the game yourself, ask the user to set this world up and to run the commands below; tell them exactly what to spawn and where to stand.

## 1.0 Know what the Bridge already does

Before you list, classify or estimate anything, read [capture.md](../reference/capture.md) — the section for the capture model of each Minecraft version you work on — and check its capture paths in that Bridge's source. The Bridge runs Minecraft's normal rendering code with a recording collector (submit model) or recording buffers (buffer model), so a mod's entities, block entities, held items (first person too), custom geometry, particles and blocks are usually captured without any translator. Most rows end as "no translation" or "adjust"; only content that leaves the capture paths needs translating.

Do not tell the user how hard an adaptation is until every row has been checked against the capture paths (1.2). An estimate made from the mod's feature list alone is wrong: it counts work the Bridge already does.

## 1.1 List everything visible

Make one row per visible thing. Sources:

- **The mod's registrations.** List the jar: `jar tf mod.jar`. Look for entity types, block entity types, blocks, fluids, particle types (registry calls, `assets/<modid>/` folders: `models/`, `textures/entity/`, `particles/`, `blockstates/`).
- **The mod's renderers.** Classes named `*Renderer`, `*Layer`, `*Model`, `*RenderState`, anything implementing Minecraft's entity, block entity or particle renderer interfaces, and any class that uses `VertexConsumer`, `RenderType`/`RenderPipeline`, `BufferBuilder` or direct GL/Vulkan calls.
- **What you see in game**, including things with no registry entry: beams, outlines, overlays drawn in the world, lights, sky or weather changes, in-world screens.

Do not list things that are not in the world: inventory screens, HUD, tooltips, menus. Minecraft draws those on the interface layer, which TMCGI shows as it is.

## 1.2 Gather evidence per row

For each row, collect at least one piece of evidence (see [diagnostics.md](../reference/diagnostics.md)). Start with the source:

0. **Trace the drawing code** to where it ends and match it against the capture paths of that Minecraft version ([capture.md](../reference/capture.md), "How to check a mod"). Submit model: a `SubmitNodeCollector.submit*` call the Bridge records, `submitCustomGeometry`, the first-person hand renderer, or the mod's own pass/pipeline/GL (not captured). Buffer model: a `VertexConsumer` from the given `MultiBufferSource` (captured), or `Tesselator` / `BufferUploader` / `RenderSystem` / GL (not captured). Write down the path for the row, per version: the same mod can draw differently in its builds for different Minecraft versions.

1. **`/tmcgi missed 10`** while the mod's content is on screen. In `direct_draws`, an entry with `"suspect": true` and the mod's id or class means the mod draws past what the Bridge captures (submit model: the submit system; buffer model: the buffer source): TMCGI never receives it. `drew_nothing` lists types whose drawing produced nothing. `unhandled_calls` lists submit calls TMCGI does not record.
2. **`/tmcgi inspect`** with the crosshair on the thing: which class submitted it, with which render types and textures, whether TMCGI captured it or a translator claimed it, and how many records went to the renderer.
3. **Look**: compare the renderer's picture with Minecraft's own. Minecraft draws the world itself only while the renderer is not connected, so compare with the same scene in a game without TMCGI Bridge (or screenshots/videos of the mod). Note what differs: missing, wrong colour, not glowing, wrong transparency, shadow where there should be none, broken animation, flicker.
4. **Logs**: other translators' `[TMCGI API] event=claim` lines for this mod (someone may already handle it), and the mod's own warnings.

## 1.3 Classify each row

Use the first row of this table that matches. "API" names the primitives; [api-guide.md](../reference/api-guide.md) explains each.

| What you observe | Verdict | API |
|---|---|---|
| The renderer shows it as Minecraft does | **No translation** | — |
| Its drawing ends in a capture path ([capture.md](../reference/capture.md)): entity/block entity renderer, held or first-person item, custom geometry, particle | **No translation** until the picture shows a problem; then usually **Adjust** | — |
| Only in screens, HUD or tooltips | **No translation** (interface layer) | — |
| A sound | **Not TMCGI's** — Minecraft plays it as always | — |
| Captured, but looks wrong: should glow, should be translucent, should cast no shadow, should not show | **Adjust** | `hookParts`, `hookParticles` (`CapturedPart.emissive / guide / castShadow / color / hide`) |
| A captured part should look like glass (a visor, a bottle, a lantern's pane, a glass mob) | **Adjust** (v3) | `hookParts` + `CapturedPart.glass(thickness)`, with `color` for the tint and an alpha of about 0.4 when the texture is opaque; for submitted models `Material.GLASS` |
| One entity or block entity must be hidden or shown only in one of the two pictures | **Adjust** | `entityVisibility`, `blockEntityVisibility` |
| A block is treated as something it is not (taken for glass, glows wrongly, must not refract) | **Look** | `blockLook` (`auto / plain / glass / hidden`, `glow`) |
| A block's emitted light has the wrong colour | **Look** | `blockLightColor` |
| A fluid is wrong (drawn as water when it is not, or should keep its own textures, or must be drawn by the translator) | **Look** | `fluidLook` (`water / lava / plain / hidden`, `glow`) |
| Missing: a `suspect` direct draw of the mod, or `drew_nothing`, or simply absent | **Translate** (take over and submit) | `model` + `Mesh` + `texture` / `Surface`; for its own drawing to be skipped see rule 5 |
| Captured but broken as a whole: an animated model that tears, flickers or is re-sent every frame | **Translate** | `claim` / `claimMod` + `rig` + `rigInstance` |
| Outlines, selection boxes, markers, guides, ghost blocks | **Translate** | `Mesh.line` / `Mesh.box`, `Material.GUIDE` |
| It gives light in Minecraft's picture but not in the renderer (a held lamp, a machine's glow on its surroundings), or in the wrong place | **Translate** | `light` (`attachToEntity / attachToModel / attachToRig`) |
| It changes weather, fog, clouds or sky, or strikes lightning | **Translate** | `weather` (`WeatherProvider`), `lightning` |
| A screen, camera, mirror or portal showing another view of the world | **Translate** | `view` + `ViewFilter` |
| Particle effects the mod draws past the capture, or captured flat where a real effect is wanted (fire, smoke, sparks, magic, muzzle flashes, trails, rain of its own) | **Translate** (v2) | `effect` (`Effect`: emitters with spawn, init and update modules, sprite or ribbon, optional light); claim the particle type, or cancel its spawn only per rule 5 |
| An in-world screen, monitor, display, map or terminal whose picture changes (the mod draws its content into a texture of its own) | **Translate** (v2) | `dynamicTexture` + `model` (a quad with its `id()`), `Model.emissive` for a glowing screen. What it shows and how it is used stay the mod's logic in Minecraft |
| Something that should hang and swing as cloth: a cape, a flag, a banner, a curtain, a sail, a cloak (captured stiff, or swinging by a fixed angle) | **Translate** (v3) | `cloth` (`Cloth`, `ClothMesh.grid` + `pinAbove`, a `Fabric`, colliders) attached to the entity or model; hide the captured stiff one with a part hook |
| A screen effect that needs the world's depth or where certain things are on screen (thermal or night vision, scanners, highlighting mobs through walls, depth fog of its own) | **Translate** (v2) | `screenBuffer` (`DEPTH`, `DEPTH_GRAY`, `MASK` + `mark`), drawn by the mod in its HUD; TMCGI shows the HUD over its picture |
| A custom shader effect (distortion, a special glow, a post-process) | **Approximate or impossible**: try `Surface` (emission, roughness, metallic), `emissive`, `GUIDE`, an `Effect`, or a HUD overlay built from a `screenBuffer`; else record as impossible | `Surface`, `Model.emissive`, `Material.GUIDE`, `effect`, `screenBuffer` |
| Needs something the API does not offer | **Impossible (for now)** — record what is missing | — |

### Judgement rules

- **Check the capture path first.** A row whose drawing ends in a capture path is not "translate" because the mod is big or its rendering is unusual. First-person weapons, animated item models, block entity animations and entity layers are captured like vanilla ones.
- **Least change first.** If a hook fixes it, do not take it over. If a look fixes it, do not submit a model.
- **Recognise by kind, not by name.** Classify by the renderer's superclass, the render type and the drawing pattern, not by the mod's class names. A rule written that way also covers other mods that use the same library or pattern (example: any GeckoLib `TextureLayerGeoLayer` drawn with an `eyes` render type is a glow mask, whichever mod it is in).
- **Taking over means the translator owns the result.** A claim stops TMCGI from capturing that thing; the translator must then submit everything the player expects to see of it (including held items, armour, name tags, fire), or leave those parts to TMCGI's capture.
- **One row may need several APIs** (a lantern mob: a rig for the body and a light attached to the rig). List them all.
- **Already translated?** If another installed translator claims it (`/tmcgi translators`, `event=claim` lines), coordinate by `priority` instead of duplicating.

## Output: the triage table

Write it to a file (for example `TRIAGE.md` in the translator project) and show it to the user before step 2. One row per visible thing:

```markdown
| # | Thing | Capture path / evidence | Verdict | API | Priority | Notes |
|---|---|---|---|---|---|---|
| 1 | Crystal golem (entity) | entity renderer → submitModel; inspect: captured, 34 records; looks right | No translation | — | — | |
| 1b | Crystal staff, first person | item renderer inside FirstPersonHandsAndItemsRenderer → submitCustomGeometry; inspect on the hand: captured | No translation | — | — | |
| 2 | Crystal golem eye glow | Minecraft glows, renderer does not; layer uses RenderType eyes | Adjust | hookParts → emissive | High | match by render type "eyes" |
| 3 | Beam between pylons | missed: suspect direct draw, class com.example.BeamRenderer | Translate | model + Mesh, Material.GUIDE, emissive | High | skip the mod's draw only per rule 5 |
| 4 | Pylon light | glowing block, no light around it in renderer | Translate | light attachToModel | Medium | |
| 5 | Oil (fluid) | drawn as TMCGI water | Look | fluidLook("#c:oil", plain()) | High | |
| 5b | Pylon sparks (mod particles) | own particle pipeline; missed: suspect direct draw | Translate (v2) | effect + emitter (additive sprites), light | Medium | claim the particle type |
| 5c | Control panel screen | text drawn into the mod's own texture each tick; renderer shows it frozen | Translate (v2) | dynamicTexture + model quad, emissive | High | the mod's own input handling stays as it is |
| 6 | Portal distortion shader | custom post-process | Impossible | — | — | tell the user |
```

Priority: **High** = missing or clearly wrong in normal play; **Medium** = noticeable; **Low** = cosmetic or rare.

Steps 2–4 handle only the rows whose verdict is Translate, Adjust or Look. Rows marked Impossible go into the final report (step 5).
