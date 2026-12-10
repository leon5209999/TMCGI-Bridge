# Compatibility mods

Rendering mods that players use with the Bridge. For each that exists for the target version, check in stage 4 (by reading its jar) and stage 5 (in game):

1. **Draws past the drop point.** `javap -c` its classes for `glDraw*`, `glMultiDraw*`, `ngl*` calls, or draws through objects the port's drop point does not cover. Each such draw is GPU work for a picture that is thrown away.
2. **Fast paths that replace what the port captures.** `@Inject` at `HEAD` with `cancellable` (or `@Overwrite`) on the methods the port hooks (model parts, items, block models, particles). Find out what they do with the port's recording consumers.
3. **Its own mixins on the same methods** as the port's: order and cancellation.

Fixes into another mod are mixins with `@Pseudo`, `remap = false`, `require = 0` and handlers that take only `CallbackInfo`, so the Bridge loads without that mod and survives its changes.

## Sodium

| Sodium (Minecraft) | Terrain draw | Extra GPU cost without a fix | Fix |
|---|---|---|---|
| 0.5.x (1.20.1), package `me.jellysquid.mods.sodium` | `DefaultChunkRenderer.executeDrawBatch` → `GL32C.nglMultiDrawElementsBaseVertex`, its own GL call | **Yes**: the whole terrain is drawn and thrown away | `@Pseudo` mixin cancelling `executeDrawBatch` while `discardDraws` (`versions/1.20.1/.../mixin/SodiumChunkRendererMixin.java`) |
| 0.6.x–0.8.x, package `net.caffeinemc.mods.sodium` | not checked yet | not checked yet | the same idea with that version's classes |
| 0.9.4 (26.3) | `RenderPass.multiDrawIndexed` / `drawIndexedIndirect` inside the render pass Minecraft opened (Sodium replaces `ChunkSectionsToRender`) | **No**: the render pass drop covers it | none |

- Sodium's clouds, sky, entities, block entities and particles went through Minecraft's draw path in the versions checked, so they are dropped as usual.
- Sodium's CPU work (meshing, culling) keeps running, as Minecraft's does without it. Intended.
- Its fast paths for model parts, items, block models and billboard particles first convert the `VertexConsumer` to its own writer. The Bridge's recording consumers cannot be converted, so Sodium falls back to Minecraft's code and the Bridge still sees the call. Sodium logs a one-off warning per unknown consumer class: harmless.
- Iris builds on Sodium and is not supported by TMCGI.

## Others to check

Distant Horizons (the Bridge reads its LOD data: check its API version for the target), and any mod the maintainer names. Add a section here for each mod checked, with the versions.
