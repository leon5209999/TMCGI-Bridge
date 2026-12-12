# TMCGI API Test Suite

A test translator that exercises every TMCGI API primitive in game: models, meshes and materials, surfaces (PBR), transforms, lights and lamp housings, rigs, particle filters, particle effects, dynamic textures, screen buffers, block and fluid looks, weather, extra views and view filters, part hooks and visibility. It is a fixture for checking TMCGI, not a translator for any mod.

Client commands (each prints what to look for):

- `/tmcgilamp place|shadow|open|move|hide|show|clear` — a closed lamp housing with an attached light.
- `/tmcgilamp particles` — a 10 s particle filter test (flames and smoke; smoke hidden for the second half).
- `/tmcgitest part|visibility <action>` — part hooks and visibility on the mob or chest you aim at (`select` first).
- `/tmcgitest blockcolor blue|off` — block light colour of torches.
- `/tmcgitest light follow|spot|area|off` — API lights.
- `/tmcgitest mesh show|opaque|through|pbr|pbrmaps|spin|still|off` — models, materials, surfaces (PBR) and transforms.
- `/tmcgitest weather rain|snow|fog|cloud|wind|dust|lightning|off` — the weather override.
- `/tmcgitest view start|pause|resume|hideme|hideblocks|onlypanel|onlyentities|all|off` — an extra view and its filters.
- `/tmcgitest rig show|hide|unhide|headoff|off` — a rig with an attached light and model.
- `/tmcgitest look waterplain|waterhidden|lavanoglow|glassplain|glasshidden|stoneglow|off` — block and fluid looks.
- `/tmcgieffect sparks|fire|smoke|magic|boom|torch|flipbook|bounce|rain|trail|missile|missile20|trigger|off|on|clear` — particle effects (API v2). `missile` flies off leaving a long smoke trail with a culling box of 160 blocks (`reach`); `missile20` uses the default 20 for comparison.
- `/tmcgiscreen place|remove` — a block screen drawn with a dynamic texture: clock, bar and wave (API v2).
- `/tmcgithermal mask|seen|depth|off` — screen buffers as a thermal overlay: a mask of marked entities, through walls or only where seen, and depth (API v2).
- `/tmcgiquery check hardware|software|snap` — 2000 rays around the player, traced by the renderer and by Minecraft: on whole blocks the distance, the block and the face must agree (API v4).
- `/tmcgiquery through hardware|software`, `distance`, `limits` — penetrating rays, the distance field, and the limit of queries under way (API v4).
- `/tmcgiquery bench [heavy] hardware|software|mixed` — what a sound-engine-like load costs the renderer: 4096-ray queries (8 under way) through 2 hits with 3 diffuse bounces within 2 chunks, kept filling the budget for 6 s, against 3 s without; prints the renderer's frame time with and without, rays and segments per second (API v4). `heavy`: 8192 rays through 4 hits with 15 bounces, 64 segments a ray, to stress a budget raised to 256k. Keep still; run it in a cave and in the open.
- `/tmcgiv2 axes|arm|same|follow|lights|clear` — the V2 forms: axes, chains of attachments, one object by both forms, entities, 400 lights (API v4; the player's Light Count Limit counts them with the block lights, the nearest first).
- `/tmcgitest status`, `/tmcgitest reset`.

Requires TMCGI API v1+ (TMCGI 0.3.0 or newer); the effect, screen and thermal commands need API v2, the query and V2 commands API v4; Minecraft 26.3, Fabric Loader 0.19.5+.

Build: put the TMCGI Bridge jar (`tmcgi-ue-bridge-<version>.jar`, built from this repository's root or taken from a release) in `libs/`, then run `gradle build`.

## Test map for the scene queries

In a superflat creative world (cheats on), stand on the ground and run:

```
/fill ~-6 ~-1 ~-6 ~6 ~4 ~6 minecraft:stone outline
/fill ~-5 ~ ~-5 ~5 ~ ~-5 minecraft:glass
/fill ~4 ~ ~-4 ~4 ~2 ~4 minecraft:ice
/setblock ~3 ~ ~-3 minecraft:oak_fence
/setblock ~-3 ~ ~3 minecraft:stone_slab
```

A closed stone room of 13 x 13 x 6 blocks: every ray must hit something. Wait two seconds, then run `/tmcgiquery check hardware`, `check software`, `check snap`, `through hardware` and `distance`. Expected: no ray missed; HARDWARE and snapped SOFTWARE within 2 cm. (Rays that meet the fence or the slab are not compared: they are not whole blocks.)
