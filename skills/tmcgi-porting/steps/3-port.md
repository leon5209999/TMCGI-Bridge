# Stage 3 — Port

Port every feature, in the order below, from the port sheet. One feature at a time: port it, build, check it in game, mark it in `PORT-STATUS.md`, then the next.

## Input

The port sheet (stage 1) and the project from stage 2.

## 3.1 Order

Later features depend on earlier ones; port the rows of `CHECKLIST.md` area by area, in this order (areas, not a list of features: the features are the checklist's rows):

1. Connection, frame sharing, renderer window and window modes, input.
2. Camera pose, bobbing, FOV, the **partial tick** (trait: it must be the one the game draws with, also while paused).
3. Dropping Minecraft's world draws (trait: drawing API). Without it the graphics card draws the world twice.
4. Terrain: sections, chunk cache and preloading, block export (models, textures, `.mcmeta`, labPBR maps, shapes, tints, fluids), block breaking, far terrain (LOD, Distant Horizons).
5. Entities, block entities, first-person hand, held and entity-drawn items and blocks, text, name tags, flames, glint (trait: capture model).
6. Particles (their atlases, mod particle types, particles that are not quads).
7. Lights (block light colours, dynamic lights, far lights), fog and weather.
8. Interface capture and readback, the Minecraft UI screens inside the renderer's window.
9. Settings screens, notices, language files.
10. Translators: every hook of the API into Minecraft (claims, hooks, visibility, views, screen buffers, dynamic textures, weather providers, per-frame calls).
11. Diagnostics: `/tmcgi inspect`, `/tmcgi missed`, `/tmcgi translators`, performance recording.

## 3.2 How to port a class

- Start from the template (the nearest port, or the main Bridge). Keep structure, names and comments; change only what the target needs. A reader must be able to diff the port's class against the main one and see only real differences.
- Every difference gets a `<minecraft> PORT` comment: what the main Bridge does, what the port does instead, why. A place not done yet gets `<minecraft> PORT TODO` and a line in `PORT-STATUS.md`.
- Behaviour must match the main Bridge: the renderer receives the same frames with the same meaning. If the target cannot produce some data, send what the renderer treats as "absent" (as the main Bridge does when it lacks it), never a guess that looks real.
- Read Minecraft's own code for the target before reproducing what it does (placement, colours, conditions). Copy its conditions, not the main version's.
- Check each lesson of [../reference/lessons.md](../reference/lessons.md) that touches the feature.
- `common/` changes only for something every Bridge needs, made version-free and Java-17 clean, with the main Bridge rebuilt and tested.

## 3.3 Classify what you cannot port

For each feature that cannot be ported as it is:

- **Not in this Minecraft**: the game has no such thing (e.g. a dimension's block light tint added in a later version). Limitation: write it in `PORT-STATUS.md` and the release notes. Does not block release.
- **Not implemented**: the game has it, the port does not do it (yet). Gap: `<minecraft> PORT TODO`, a line in `PORT-STATUS.md`. **Blocks an official release** (rule 7), whatever its size.
- **Done differently**: the port reaches the same result another way (e.g. its own borderless fullscreen where the game has none). Not a gap; mark it and test it.

Ask the maintainer before deciding to leave a gap for later; tell them it blocks an official release.

## Output

- Platform code for every feature, each difference marked.
- `PORT-STATUS.md` with every feature: done, done differently, limitation, or gap.
- Status block: stage 3/6, items done of total; release status NOT RELEASABLE until the stage ends, then PREVIEW ONLY at best until stages 4–6 pass.
