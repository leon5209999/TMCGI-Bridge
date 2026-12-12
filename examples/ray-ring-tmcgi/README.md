# TMCGI Ray Ring

The smallest example of TMCGI's scene queries (API v4): 360 level rays from the player's eyes, 64 blocks long, and what they hit counted in the chat.

- `/tmcgirays hardware` or `/tmcgirays software` — the first hit of each ray. A method this machine does not have is said to be unavailable; no other is used in its place.
- `... through` — through everything, at most 8 hits a ray (entering and leaving count one each).
- `... reflect` — up to 3 mirrored bounces.
- `/tmcgirays distance` — the distance from the eyes to the nearest surface, from the distance field.

Requires TMCGI 0.3.1 or newer (API v4), Minecraft 26.3, Fabric Loader 0.19.5+.

Build: put the TMCGI Bridge jar (`tmcgi-ue-bridge-<version>.jar`) in `libs/`, then run `gradle build`.
