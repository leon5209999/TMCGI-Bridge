# Step 2 — Investigate

For every triage row whose verdict is **Translate** (and Adjust rows whose hook needs more than a type id), find out how the target mod draws it, and where the translator can get the data. The output is a **hook point list**.

Look and Adjust rows that only need ids (an entity type, a block id, a render type name) need no investigation: note the ids and go to step 3.

## Input

The triage table, the target mod's jar, a JDK (`javap` is enough; a full decompiler is optional).

## 2.1 Find the drawing code

1. Start from the evidence: the class named in `/tmcgi missed` (`direct_draws[].class`) or in `/tmcgi inspect` (the submitting class, the render types, the textures).
2. Print the class without decompiling:
   ```sh
   unzip -o mod.jar 'com/example/client/BeamRenderer*.class' -d /tmp/mod
   javap -c -p -v -cp /tmp/mod com.example.client.BeamRenderer | less
   ```
   `-p` shows private members, `-c` the bytecode, `-v` the constant pool (string constants, method references such as `RenderTypes::eyes`).
3. Read the superclass and interfaces first. They usually tell you the drawing path before any method does.

## 2.2 Identify the drawing path

The table is written for the submit model. For a version with the buffer model ([versions.md](../reference/versions.md)), read "submits through the submit system" as "draws into the `MultiBufferSource` it is given", "`submitCustomGeometry`" as "writes its own vertices into a `VertexConsumer` from that buffer source", and "own pipeline / direct draws" as `Tesselator`, `BufferUploader`, `RenderSystem`, its own `VertexBuffer` or GL calls ([capture.md](../reference/capture.md), buffer model). There the class prefix of custom geometry is the entity's or block entity's renderer class.

| Path | How to recognise it | What TMCGI sees | Typical translator approach |
|---|---|---|---|
| Entity / block entity renderer submitting models through Minecraft's submit system | extends Minecraft's entity or block entity renderer; calls `submitModel`, `submitCustomGeometry`, item/block submit methods | Captured as parts (`inspect` shows records) | Usually nothing, or `hookParts` |
| Custom geometry through a `VertexConsumer` | `submitCustomGeometry` with a lambda writing vertices | Captured per frame as meshes | `hookParts` with the drawing class prefix; or claim + model if it is large and static |
| Library models (GeckoLib, Azurelib and similar) | renderer extends the library's base renderer | Captured as custom geometry, re-sent every frame, animation by vertex positions | Claim + `rig` (see the GeckoLib example) |
| Own render pipeline / direct GPU draws | own `RenderPipeline`, `GpuBuffer`, `RenderPass`, `BufferBuilder` uploads, or GL/Vulkan calls | Nothing (appears in `missed` as a suspect direct draw) | Take the data at its source, submit `model`s |
| Cached / instanced geometry (built once, drawn many times) | builds buffers on a worker thread, draws them each frame | Nothing, or only part | Hook the *build* (data source), not the draw; submit `model`s per section/chunk |
| Particles | particle classes, particle providers | Captured as quads, or as a stand-in entity when not quads; dropped ones are listed in `/tmcgi missed` → `particles_dropped` | `hookParticles`; or claim the particle type and show an `effect` (v2) instead |
| World-space overlays (lines, outlines, boxes) | debug-line style pipelines, `LINES` render types | Often nothing | `Mesh.line` + `Material.GUIDE` |

## 2.3 Choose the hook point

Prefer, in this order:

1. **No hook at all**: the API alone does it (a look, a claim, a part hook, a weather provider).
2. **Public events or APIs of the target mod** (its own callbacks, Fabric events it fires).
3. **Fabric API events** (client tick, world render events).
4. **A mixin into the target mod**, at the place where the data is *built*, not drawn: a build method sees each object once; a draw method sees it every frame.
5. A mixin into Minecraft.

Do not mixin into TMCGI Bridge (see [design.md](../reference/design.md#conventions)).

For each mixin target, record:

- **Class and method** (with descriptor, from `javap`).
- **Every return path.** Read the whole method's bytecode. Methods often return early (cancelled task, empty section, disabled setting). A hook only at the final `RETURN` can publish an empty result and wipe what was shown. Inject at `HEAD` and check the state, or at every `RETURN`, deliberately.
- **Thread.** Which thread runs it (render thread, a worker of the mod, the server thread in single player). API calls are allowed from any thread, but Minecraft's client state is not.
- **Frequency.** Once per object, once per change, or once per frame.
- **Arguments you need** and their types. For classes of an optional mod, use `@Pseudo`, string targets and `@Coerce Object` so the translator compiles and loads without that mod's jar on the classpath.
- **How you will know it fired.** `@Pseudo` + `require = 0` keep the game running when the mod changes, but a hook that silently never fires makes the translator do nothing. Count hits and log once when a hook that should have fired has not (see [pitfalls.md](../reference/pitfalls.md)).

## 2.4 Collect the data each row needs

- **Geometry**: positions in world blocks (or relative to an origin you choose), UVs over the texture or sprite, winding (counter-clockwise from the front).
- **Textures**: atlas sprite names (`minecraft:block/stone`) or texture file names (`modid:textures/entity/thing.png`); for PBR, which images or constants (see `Surface` in [api-guide.md](../reference/api-guide.md)).
- **Colour**: per object (`Model.color`) or per corner (Mesh corner colours).
- **Animation**: bone hierarchy and per-frame matrices (rigs), or per-frame transforms of whole models (`Model.transform`).
- **Lifetime**: when it appears, changes, and disappears (world change, chunk unload, entity removal, the mod's own reset).
- **Settings of the target mod** that change what is shown (visibility toggles, transparency): read them, by reflection if needed, with a safe default and one log line when reading fails.

## Output: the hook point list

Add a section to the triage file:

```markdown
## Hook points
| Row | Path | Hook | Thread / frequency | Data | Lifetime | Notes |
|---|---|---|---|---|---|---|
| 3 | own pipeline | mixin BeamRenderer.render(Lcom/example/Beam;F)V HEAD | render / per frame | endpoints, colour | Beam.isRemoved | skip the mod's draw only per rule 5 |
| 4 | — | none: light attached to the pylon model | — | pylon pos | pylon block removed | |
```
