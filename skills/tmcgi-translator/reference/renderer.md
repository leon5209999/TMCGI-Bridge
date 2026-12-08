# What the renderer does with your content

The TMCGI renderer is a closed, separate Unreal Engine program. You cannot see its code or change it. This page describes how it treats what a translator sends, so you can predict the result and the cost.

## General

- **Lighting is real.** Everything is lit by the scene: sun, sky, block lights, your lights, bounced light (global illumination) and reflections. Something that looked fine in Minecraft's flat lighting can look dark in a cave or bright in the sun. Use `emissive` / `Surface.emission` for things that shine by themselves, and `Material.GUIDE` with `lighting(0)` for overlays that must look the same everywhere.
- **Shadows are real.** Opaque models and rig layers cast shadows from the sun and from shadow-casting lights. Turn it off per model (`castShadow(false)`) for things that should not (thin effects, lamp housings — lights attached to a model already do this).
- **Fixed materials.** The renderer has a small set of master materials. A translator chooses one (`OPAQUE`, `GUIDE`, `GLASS` from v3, lines) and sets parameters (texture, colour, emission, PBR maps through `Surface`). New materials, shaders or post-process effects cannot be added.
- **No sound.** The renderer plays nothing. All sound stays in Minecraft: play it there (for example the thunder of a `lightning` flash).
- **Coordinates** are Minecraft world coordinates in blocks everywhere in the API (x east, y up, z south). Mesh corners are relative to the model's origin; the renderer converts units and axes.
- **Timing.** Changes show from the next frame the Bridge sends. Content that changes every frame (poses, transforms, light positions) is interpolated by nothing: send it every frame while it moves.

## Per primitive

| Primitive | In the renderer | Notes and cost |
|---|---|---|
| Model (`OPAQUE`) | One mesh component per texture of the model, lit, alpha-tested at 50 %, two-sided, casts shadows, reads PBR maps | Components are the main cost: few textures per model, merged models. Mesh changes re-upload the whole mesh. |
| Model (`GUIDE`) | Translucent (texture alpha × colour alpha), one-sided, no shadow, no PBR; `lighting` 0 = fixed per-face shade like Minecraft's, 1 = lit | For ghosts and overlays. Translucent surfaces are not sorted against each other perfectly; avoid stacking many layers. |
| Model (`GLASS`, v3) | The blocks' thin translucent glass: tints what is seen through it, refracts by `glassThickness`, reflects; texels of alpha 0.75+ drawn solid | One-sided; translucent sorting as `GUIDE`. Its shadow is a cut-out: no coloured light falls behind it. |
| Mesh lines | Camera-facing lines of constant screen width, unlit, optionally seen through walls | Cheap; good for outlines and markers. |
| Corner colours | Multiply the texture and the model colour, blended across the quad | Works with `OPAQUE` and `GUIDE`. |
| `transform` | Moves the model's components; no re-upload | Fine every frame. |
| Rig | Meshes uploaded once per rig; per frame only the bone matrices of each shown instance | Rigid bones only. Many instances cost per instance per frame. |
| `Surface` | Packed into the same PBR maps resource packs use (normal, AO, roughness, F0/metal, emission) | Metal is per pixel on/off. Images capped at 1024 px. |
| Light | A real dynamic light | Shadow-casting lights cost much more. Max 64 per translator shown. |
| Weather | Drives the renderer's sky, clouds, fog, rain/snow, wind | Smoothly blended; values you do not set stay as Minecraft has them. |
| `lightning` | A flash of light in the sky at that place | Light only. |
| View | A second camera rendering the full scene into a texture, copied back to Minecraft about a frame later | Roughly the cost of the main picture per update. |
| Block/fluid look | Changes how the renderer builds the world's sections and far terrain | Re-sends the loaded world on each change. Lava glows at level 8 unless a look sets another (`FluidLook.glow`); a labPBR pack's emission for its texture adds to it. |
| Effect (v2) | Niagara particle systems simulated on the GPU (one component per emitter), sprites or ribbons, translucent lit or additive, soft edges (depth fade, v3); a built-in smoke flipbook (v3); one point light per effect | Nothing per particle or per frame over the connection. Culled as a whole with a fixed box around the effect, 20 blocks each way unless `reach` (v3) sets it (up to 512); at most 64 effects per translator, nearest first. Not drawn while the renderer is not showing. |
| Dynamic texture (v2) | A texture of its own, updated in place with the changed rectangle each frame | Up to 4 MB of pixels a frame for all of them together; the rest follows in the next frames. |
| Cloth (v3) | A Chaos cloth simulated on the CPU, drawn with the model materials (`OPAQUE` both sides); tethers from the pinned vertices keep it from stretching; the attachment's speed felt by the cloth is limited (about 6 blocks a second), and a cloth that blew up restarts from rest | A new mesh, colliders or density rebuild it (milliseconds); look, other physics, placement and wind are cheap. Cost per vertex every frame: keep to a few hundred; at most 32 per translator shown. |
| Screen buffer (v2) | Read from the main picture while it is drawn (depth, or custom depth/stencil of the marked components), shrunk and copied back to Minecraft | No extra rendering of the scene; a pass at the buffer's size, plus the marked objects in the custom depth pass. Arrives a frame or two later. |

## Things the renderer cannot do (today)

- Custom shaders, materials, post-processing, screen-space effects. (Overlays drawn by the mod in Minecraft's HUD are shown; with a screen buffer (v2) such an overlay can use the renderer's depth or a mask of chosen objects.)
- Vertex skinning (soft deformation): rigs are rigid bones. The only soft things are cloths (v3), simulated by the renderer, not posed by the translator.
- Coloured light passing through translucent entities or models (only through blocks drawn as glass).
- Sound.
- Running translator code.

When a triage row needs one of these, mark it **Impossible**, approximate it if the user agrees, and say in the report what would be needed.
