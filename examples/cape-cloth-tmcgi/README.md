# Cape Cloth for TMCGI

Players' capes as simulated cloth in the TMCGI renderer: a worked example of the cloth API (API v3).

In game: wear a cape (or look at a player who does). In the renderer's picture the cape hangs from the shoulders as cloth: it swings as the player walks, runs, jumps, turns and crouches, and with the weather's wind. Minecraft's own picture keeps its stiff cape.

What it shows:

- **A cloth per player** (`Translator.cloth`): a `ClothMesh.grid` of the cape's size (10 x 16 pixels) with the cape's texture region, pinned along its top edge (`pinAbove(0)`), with the `CLOTH` fabric. Made when a cape shows, removed when it does not (no cape, cape turned off in the skin settings, invisible, wings worn).
- **A downloaded texture**: the cape's texture is one Minecraft downloaded; `Translator.texture` takes it by the id Minecraft gives it.
- **Attached to the body**: `attachToEntity` places the cloth on the player's body (its body yaw); `rotation(180, ...)` turns the sheet's front backwards; crouching moves the top and tilts it; swimming and crawling turn it with the lying body.
- **Water**: under water the cape is buoyant and slowed by the water (gravity, damping and drag changed per frame, no rebuild).
- **Colliders**: four capsules for the body and the legs, in the cloth's axes, keep the cape off the player.
- **Hiding only what is replaced**: a part hook leaves Minecraft's cape out of the renderer's picture, only for players that have a cloth.

## Pitfalls and fixes

Hit while building it:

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

Limits: one sheet, so both sides show the cape's outer side; the colliders do not follow the swinging legs.

Requires TMCGI API v3+, Minecraft 26.3, Fabric Loader 0.19.5+.

Build: put the TMCGI Bridge jar (`tmcgi-ue-bridge-<version>.jar`, built from this repository's root or taken from a release) in `libs/`, then run `gradle build`.
