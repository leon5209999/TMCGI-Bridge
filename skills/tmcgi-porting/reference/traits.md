# Porting traits

The traits every translator author meets (capture model, run-time names, Java, resource ids, partial tick, drawing API, port limits) are in [../../tmcgi-translator/reference/versions.md](../../tmcgi-translator/reference/versions.md). A port meets more of Minecraft. These are the further traits; work out each for the target version in stage 1, with evidence.

| Trait | Values seen | How to tell | What the port does |
|---|---|---|---|
| **Drop point for the world's draws** | Render pass draw methods (`FrontendRenderPass.draw*`) / `VertexBuffer.draw` and `drawWithShader` | Which class every world draw goes through (follow `LevelRenderer` to the GL call) | Cancel the draws there while `discardDraws`; count them for `/tmcgi missed` (`DrawWatch`). Check compatibility mods for draws past it. |
| **Block models** | `BlockStateModel` with parts and `emitQuads` by place / `BakedModel.getQuads(state, side, random)` plus Fabric's `FabricBakedModel` | Which model class `ModelManager` gives for a state | Export the quads; models that change by place exported per place (by the model's own emit with a level and position). A version where that needs a render context of Fabric's must still do it, or it is a gap. |
| **Block tints** | `BlockTintSource` per tint index (state-only vs `colorInWorld`) / one `BlockColor` provider per block | `BlockColors`' content | Tell "tinted" from "not tinted" by whether a provider is registered; world tints are sent per block, called with the real level and position. See lessons. |
| **Fluid models** | Minecraft's `FluidModel` / Fabric's `FluidRenderHandler` | Whether `ModelManager` has fluid models | Sprites, colour and translucency from whichever exists. |
| **Particles** | A render state filled by the particle engine (`QuadParticleRenderState`) / particles drawn per `ParticleRenderType` with `Particle.render` | The particle engine's render method | Read the quads; for a mod's render type find its texture (its `begin` binds it: run it once on a scratch buffer and catch the texture). Particles that are not quads go through the entity capture as stand-ins. |
| **Window and fullscreen** | The game has borderless fullscreen / only exclusive fullscreen | `Window`'s modes and the video options | Where the game has no borderless mode, the port makes one for the renderer's window mode and turns it on itself; the player-facing hints say which applies. |
| **Text input for input methods** | A text input area manager (`TextInputManager`) / none | Whether the class exists | Send the text field's place where possible; otherwise turn the renderer window's own input area off (a limitation). |
| **Graphics backend choice** | OpenGL and Vulkan selectable / OpenGL only | The video options | A notice about the backend only where there is a choice. |
| **Frame rate when unfocused** | An inactivity frame rate limit / none | `FramerateLimitTracker` or similar | Keep Minecraft's frame rate while the player uses the renderer's window (it is never focused then). |
| **Vignette and full-screen overlays** | Blends that keep the frame's alpha / blends that write alpha 1 | Read `Gui`'s overlay code for `blendFuncSeparate` | In the renderer's window mode, an overlay that writes alpha 1 blacks out the interface readback: skip it there (a limitation for the player). See lessons. |

## The Bridges so far

| Minecraft | Drop point | Block models | Block tints | Fluids | Particles | Borderless | Text input |
|---|---|---|---|---|---|---|---|
| 26.x (main) | render pass | `BlockStateModel` | `BlockTintSource` | `FluidModel` | render state | the game's | `TextInputManager` |
| 1.20.1 (port) | `VertexBuffer` | `BakedModel` + FRAPI (`RenderContext` of its own for models by place) | `BlockColor` providers | `FluidRenderHandler` | per render type | the port's own | none |

Add a row when a port is made; add a column when a new trait is found.
