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
- `/tmcgieffect sparks|fire|smoke|magic|boom|torch|flipbook|bounce|rain|trail|trigger|off|on|clear` — particle effects (API v2).
- `/tmcgiscreen place|remove` — a block screen drawn with a dynamic texture: clock, bar and wave (API v2).
- `/tmcgithermal mask|seen|depth|off` — screen buffers as a thermal overlay: a mask of marked entities, through walls or only where seen, and depth (API v2).
- `/tmcgitest status`, `/tmcgitest reset`.

Requires TMCGI API v1+ (TMCGI 0.3.0 or newer); the effect, screen and thermal commands need API v2, Minecraft 26.3, Fabric Loader 0.19.5+.

Build: put the TMCGI Bridge jar (`tmcgi-ue-bridge-<version>.jar`, built from this repository's root or taken from a release) in `libs/`, then run `gradle build`.
