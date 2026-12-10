# Stage 4 — Audit

Prove the port is complete by comparison, not by memory. The outputs are the **parity table**, the **API wiring table**, the names check and the compatibility check.

## Input

The ported code and `PORT-STATUS.md`.

## 4.1 Parity table

1. **Files.** List the main Bridge's platform classes and the port's. For each main class without a port counterpart, write why (folded into another class, not in this Minecraft, gap). For each port-only class, write what it stands in for.
2. **Markers.** `grep -rn "PORT TODO"` in the port: each one is a gap in `PORT-STATUS.md`.
3. **Checklist.** Fill the Audit column of every row of `CHECKLIST.md` (Functions, Features, Protocol, API): done, done differently, limitation (not in this Minecraft), or gap, with the class that does it. If the main Bridge has moved on since the checklist was built, sync first ([../reference/checklist.md](../reference/checklist.md), section 4).
4. **Resource packs.** Block models, item models, textures and their `.mcmeta`, labPBR `_n` / `_s` maps, fluids, tints and their providers, a change of resource packs in a running game: read the port's export against what the target Minecraft does with the same resources.

## 4.2 API wiring table

The API code is shared, so the API exists; what can be missing is the port's wiring into Minecraft.

1. `TmcgiApi.VERSION` and `SUPPORTED` are `common/`'s (not overridden).
2. For every API row of `CHECKLIST.md` (each registry method the main Bridge's platform code calls, with its call count), count the call sites in the port. Different counts: find out why. A method the main Bridge calls and the port does not is a gap.
3. Each API channel works on the port's capture model: `ENTITIES`, `BLOCK_ENTITIES`, `CUSTOM_GEOMETRY` (which class a prefix matches), `PARTICLES`; claims by render type; hooks of parts and particles.
4. Diagnostics give translator authors the same information: `/tmcgi inspect` lists the target's drawing calls with their records, `/tmcgi missed` its direct draws and dropped particles, `/tmcgi translators` the status line.
5. The translator skill describes this port's capture model and traits correctly. If the port introduces a new capture model or trait value, update the translator skill (its versions page and capture page) — trait-based, not per version — and the "Bridges so far" table.

**Any missing API part blocks an official release.** A translator that declares the API version must work on every Bridge that provides it.

## 4.3 Names across versions

String literals that name Minecraft content must exist in the target version, on both sides:

- The Bridge: ids, texture paths, tags (`grep -rn '"minecraft:\|"c:\|textures/'` in the port). Look each up in the target's jar and its Fabric API (convention tags were renamed between Fabric API versions).
- The renderer matches some block names by string (water, lava, air, fire, glass, ice, kelp…, the dimension ids): each must exist in the target, or the port must send the renderer's name.
- Where the target names a thing differently (a texture renamed between versions), the port sends the renderer's name, with a `PORT` comment.

## 4.4 Compatibility mods

For each mod in [../reference/compat-mods.md](../reference/compat-mods.md) that exists for the target version: read its jar for draws past the port's drop point and for fast paths that replace the calls the port captures. Fix or record each finding.

## Output

- The Audit column of `CHECKLIST.md` filled; parity table, API wiring table, names check, compatibility check in `PORT-STATUS.md`.
- Every gap and limitation in `PORT-STATUS.md`.
- Status block: stage 4/6; release status PREVIEW ONLY if any gap or missing API part remains, else unchanged until stage 6.
