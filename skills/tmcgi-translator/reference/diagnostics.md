# Diagnostics

You usually cannot see the renderer's picture. These give machine-readable feedback. All commands are client commands; each writes JSON to `<game dir>/tmcgi/` (a timestamped file and `latest-<kind>.json`) and puts a clickable path in chat.

## `/tmcgi inspect`

Aim the crosshair at an entity, a block (with or without a block entity), or near particles, then run it.

- **Entity**: id, type, owning mod, entity class and renderer class (with their mods), position, distance, which translator claims it and by which rule. On the next frame TMCGI records that entity in full and lists every submit call: method, arguments (render type and texture, model class, for custom geometry the drawing class and its mod) and how many records TMCGI produced from it. On a buffer-model Bridge there are no submit calls: the list names the place the Bridge took each drawing instead (`modelPart`, `item`, `block`, `vertices` for everything else drawn into the buffers, with the class that drew it, `flame`, `nameTag`, `text`).
- **Block**: id, state, mod, block class, render shape, light level, fluid; with a block entity, its submit calls as above.
- If no entity frame arrives within 2 seconds (renderer not connected), the file is still written and says why.

Use it to answer: *Is it captured? By which call? With which render type and texture? Is someone already claiming it?*

## `/tmcgi missed [seconds]`

Default 5 seconds, 1–60. Keep the target content on screen while it runs.

- `direct_draws`: GPU draws in Minecraft's world pass during the window, grouped by pipeline and by the first calling class outside Minecraft, rendering libraries, Fabric and TMCGI. An entry with a `mod` and `class` and `"suspect": true` is a mod drawing past what the Bridge captures (submit model: the submit system; buffer model: the buffer source it was given) — **TMCGI never sees it**; a translator must take it over. Entries of mod `minecraft` are expected. A mod drawing with raw OpenGL/Vulkan outside Minecraft's render passes is not visible here at all.
- `unhandled_calls`: submit methods TMCGI does not record, per entity or block entity type. Submit model only: a buffer-model Bridge has no submit calls, so this stays empty there; what it cannot capture shows in `direct_draws`.
- `drew_nothing`: types whose drawing produced no record in some frame (may be harmless for one frame — e.g. a mob out of view; repeated counts matter).
- `particles_dropped`: particles left out, by texture, particle type and reason: `texture_missing` (no such texture), `texture_not_ready` (could not be read for 2 s), `over_limit` (more quads than one frame carries), `drew_nothing` (a particle group that is not quads made no record).
- `failures`: the first error of each kind (capture errors, vertex limits, a translator's `Surface` that could not be read: `translator_surface ...`, a texture name that does not exist: `translator_texture ...`).

The lists other than `direct_draws` accumulate since game start (up to 2000 entries each).

## `/tmcgi translators`

One status line per translator, for example:

```
translator=example_tmcgi:example mod=example_tmcgi state=active api=v3+ priority=0 errors=0 frame_ms=0.012 peak_ms=0.090 hook_calls=1520 models=12 shown=9 parts=14 quads=3400 lights=3 views=0 rigs=1 rig_instances=4 rig_shown=4 rig_parts=36 targets=example
```

- `state`: `active`, `off` (switched off in settings), `paused` (after errors), `inactive(api v3+ not in v1-v2)` (TMCGI too old for the translator's range), `outdated(api v1-v1 not in v2-v3)` (the translator's range is older than what TMCGI provides).
- `api`: the translator's declared range.
- `frame_ms` / `peak_ms`: time in your hooks and frame tasks per frame (average / peak).
- Counts of the primitives: use them to confirm things exist and are shown, and that they go back down after cleanup. Screen buffers are counted in `views`. Effects and dynamic textures have no count here yet: log your own.

## Log lines

The Bridge writes `[TMCGI API] event=<name> key=value ...` lines (grep for `event=`):

| Event | Meaning |
|---|---|
| `registered` | a translator registered (`api=` its range, `has=` what TMCGI provides) |
| `inactive` | ranges do not overlap: `reason=api_too_old` (TMCGI too old) or `reason=translator_too_old`, `needs=` / `has=` |
| `claim`, `conflict` | claims; two translators claimed the same thing (`winner=`) |
| `hook`, `weather_provider`, `view`, `looks` | registrations and changes |
| `paused` | a translator errored and is paused (`seconds=`) |
| `slow` | a translator's frame time is above about 2 ms on average |
| `light_housing_shadow` | a lamp housing was forced to cast shadows |
| `surface_failed`, `models_failed`, `rigs_failed`, `register_failed`, `view_memory_failed` | failures, with the reason |

Your translator should add its own lines with a fixed prefix (`[Example-TMCGI]`), one per fallback reason.

The game log is `<game dir>/logs/latest.log`.

## Reading a mod's code without decompiling

```sh
jar tf mod.jar | grep -i render                       # find renderer classes
unzip -o mod.jar 'com/example/client/*.class' -d /tmp/mod
javap -p -cp /tmp/mod com.example.client.BeamRenderer        # members
javap -c -p -v -cp /tmp/mod com.example.client.BeamRenderer  # bytecode + constant pool
```

What to look for: the superclass and interfaces; method references in the constant pool (render type factories such as `RenderTypes.eyes`, pipelines); string constants (texture paths); every `return` in a method you plan to hook; which thread calls it (look at the caller).
