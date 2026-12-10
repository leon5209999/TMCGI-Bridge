# Pitfalls

Mistakes real translators made, roughly by how much damage they did. Check your translator against each.

## Loading and dependencies

1. **API classes loaded without TMCGI.** A mixin or a `client` entry point that references `dev.leon.tmcgiue.api` crashes the game when TMCGI is not installed. Mixins feed a collector that only knows Minecraft and target-mod types; only code reached from the `tmcgi` entry point uses the API.
2. **Target-mod classes in the entry point.** If the target mod is optional, the entry point class must load without it: check `FabricLoader.isModLoaded(...)` first and keep its classes in other classes.
3. **Registering too early.** The `tmcgi` entry point is called at `CLIENT_STARTED`, after every mod initialised. Do not try to use the API from your own `onInitializeClient`.
4. **Hard dependency on TMCGI.** `depends` instead of `suggests` makes the translator (and the game) refuse to start without TMCGI.

## Hooks into the target mod

5. **Silent mixins.** `@Pseudo`, string targets and `require = 0` keep the game running when the target mod changes, but a hook that never fires makes the translator do nothing, with no error. Count hits; log once when content is on screen and the hook has not fired.
6. **Early returns.** A method may return before doing its work (a cancelled build task, an empty section, a disabled option). Hooking only the final `RETURN` can publish an empty result and wipe what was shown. Read every return path in the bytecode; check the state at `HEAD` or handle each `RETURN`.
7. **Hooking the draw instead of the build.** A draw method runs every frame; a build method runs once per change. Hook builds, cache, and submit only what changed.
8. **Order between neighbours.** When culling faces between neighbouring units (sections), a unit built later does not update the faces of one built earlier. Rebuild already-published neighbours when a unit is published.
9. **Reading the target mod's settings.** Toggles and transparency are often in config classes read by reflection. Fall back to a safe default and log once if reading fails.

## Coordinates, colours, textures

10. **Coordinates.** The API uses Minecraft world coordinates in blocks (x east, y up, z south); mesh corners are relative to the model's origin. Do not send camera-relative positions; do not convert to centimetres.
11. **Winding.** A quad's front is where its corners run counter-clockwise. `GUIDE` is one-sided: a quad with the wrong winding is invisible from the expected side.
12. **Colours.** ARGB, sRGB, alpha first (`0xAARRGGBB`). An alpha of 0 makes a `GUIDE` model invisible. `blockLightColor` and `Light.color` are `0xRRGGBB`.
13. **Normal maps.** `Surface` expects green pointing down the image (DirectX convention) unless `normalGreenUp(true)`. Blender and most OpenGL tools export green up: bumps then look dented.
14. **Grey maps.** Use the stored grey value you mean (roughness 0.5 → 128). Do not gamma-convert grey maps.
15. **`texture(String)` off the render thread.** It may resolve the texture immediately; call it on the client thread. `texture(key, Surface)` is safe anywhere.
16. **Textures per model.** Each texture of a model is one renderer component. A section of blocks with ten textures is ten components; thousands of sections become tens of thousands. Use atlas sprites, merge, hide far things.

## Lifetime

17. **Leaks on world change.** Models, lights, rigs, views stay until removed. Remove everything on world or dimension change and when the target mod resets; check that `/tmcgi translators` counts drop.
18. **Unstable keys.** Keys must stay the same for the same thing across frames; a key made from an object's hash or a frame counter creates a new model every frame.
19. **Changing rigs per frame.** A rig change rebuilds every instance. Change poses (`pose` + `commit`), not bones or meshes.
20. **Look changes as animation.** `blockLook` / `fluidLook` re-send the whole world. Only for settings.

## Behaviour and ownership

21. **Cancelling without checking.** Skipping the target mod's drawing while the renderer is not connected leaves Minecraft's picture without it; skipping something another translator owns breaks that translator. See hard rule 5.
22. **Claiming too much.** A claim stops TMCGI's capture of everything matching it (including held items, armour, name tags, fire for entity claims). `claimRenderType` also skips vanilla content with that render type. A claimed particle type is not created at all.
23. **Expecting sound.** The renderer is silent. Anything that should be heard (thunder for `lightning`) is played in Minecraft by the translator.
24. **Expecting Minecraft's lighting.** The renderer lights everything physically: a translucent overlay that was nearly full-bright in Minecraft can be dark in a cave. For overlays use `GUIDE` with `lighting(0)`.
25. **No fallback reason.** Every case left to TMCGI's capture needs one log line with the reason; otherwise "nothing happened" cannot be told apart from "not handled on purpose".
26. **Status without your primitives.** If the translator uses something, make sure its counts appear in `/tmcgi translators`; otherwise "all zeros" means nothing. Models, lights, views (screen buffers included) and rigs are counted there; effects, dynamic textures and cloths are not yet: log your own counts for them.

## API v2 and v3

27a. **Newer calls behind an older range.** A translator declared `"v1+"` that calls `effect`, `dynamicTexture` or `screenBuffer`, or declared `"v2+"` that uses `Material.GLASS`, `CapturedPart.glass`, `cloth`, `Effect.reach`, `Effect.SMOKE` or `Emitter.softEdge`, throws `LinkageError` on an older TMCGI. Declare `"v3+"` (the default for new translators).
27b. **Effects that outgrow their bounds.** An effect is culled as a whole with a fixed box around its place, 20 blocks each way by default: when the box leaves the view, all its particles go, also those outside the box. A world space trail behind something fast (a missile's smoke) or a big explosion pops out of view. Set `effect.reach(blocks)` (API v3, 1 to 512) to as far as the particles go: speed times lifetime for a trail, the radius for an explosion. Not larger than needed: the effect is then drawn whenever any part of its box is in view.
27c. **Rebuilding an emitter every frame.** Each change to an emitter's modules re-sends its definition. Set emitters up once; per frame only move the effect, or `trigger()` / `active()` it.
27d. **Cancelling particles without checking.** Effects are drawn only while the renderer shows; cancel the mod's own particles only per hard rule 5, or they vanish when the renderer is closed.
27e. **Repainting a whole dynamic texture.** Writes are merged into one rectangle per frame; a full repaint of a large texture every frame uses the whole 4 MB budget and delays the others. Write only what changed.
27f. **Glass that stays solid.** `GLASS` takes its opacity from texture alpha × colour alpha, and texels of 0.75 and up are drawn solid. An opaque entity texture made glass stays opaque: give the part or model a colour alpha of about 0.4 (`part.color(0x66RRGGBB)`).
27g. **Cloth that stretches, sinks into the body or is rebuilt every frame.** Pin a whole edge (stretch is limited from the pinned vertices), put colliders in the cloth's axes (after `rotation`), and change only look, physics other than density, placement and wind per frame: a new mesh, colliders or density rebuild it and restart it from rest. Follow the body's pose yourself when it is not upright (swimming, crawling). Details: the cape example's pitfalls in [examples.md](examples.md).
27h. **Screen buffers in another aspect.** A buffer covers the whole picture: give it the window's aspect, or its pixels are stretched. Expect it a frame or two late, and remember translucent things are not in a mask.

## Minecraft versions

33. **One jar for every Minecraft version.** A translator jar is built against one Minecraft version and one Bridge (its `fabric.mod.json` `"minecraft"` range). Build one per version, each against that version's Bridge jar and the target mod's build for it ([versions.md](versions.md)).
34. **Reflection by Mojang names on obfuscated versions.** Versions that run with intermediary names ([versions.md](versions.md), "Run-time names"): `getDeclaredField("someMinecraftField")` or `getMethod("someMinecraftMethod")` finds nothing at run time, though it works in the development environment. Use an access widener or a mixin accessor for Minecraft's private members. (Reflection into the target mod's own classes, pitfall 9, is unaffected.)
35. **Interpolating with the wrong partial tick.** On some versions the partial tick getter keeps running while a single player game is paused, but the game draws with a separate paused value (1.20.1: `Minecraft.getFrameTime()` vs `pausePartialTick`). Anything placed per frame with it (a model following an entity, a light on a projectile, an effect on a moving part) twitches back and forth on the pause screen. Check your version ([versions.md](versions.md), "Partial tick") and use what the game draws with.
36. **Assuming a capture verdict holds on another version.** The capture paths differ ([capture.md](capture.md)): an entity renderer that draws with `Tesselator` is not captured on a buffer-model version, while the same mod's build for a submit-model version, drawing through the submit system, is. Triage each version.
37. **Custom geometry claims by helper class on buffer-model versions.** There the class prefix of `CUSTOM_GEOMETRY` is the entity's or block entity's renderer class, not the helper that writes the vertices; geometry drawn with the hand or by a particle has none. Claim by render type there, or claim the entity.

## Performance

27. **Allocating in hooks.** Part and particle hooks run many times per frame. No string building, no boxing, no lambdas created per call.
28. **Unbounded per-frame work.** Build meshes within a time budget per tick (a few milliseconds), carrying the rest over.
29. **Views left running.** An unseen view still costs a full render per update. Pause it.
30. **Shadowed lights everywhere.** Shadows multiply a light's cost; use them only where needed.

## Assessment

31. **Estimating from the feature list.** An assessment of a gun mod counted its first-person weapons, animations and attachments as work to rebuild, but TMCGI already captures first-person hands and held items through Minecraft's own first-person renderer, custom geometry included. Trace each thing's drawing code to where it ends and check it against [capture.md](capture.md) (and the Bridge's source) before saying how hard an adaptation is.
32. **Mistaking "complex" for "not captured".** Big models, many animated parts, Bedrock/GeckoLib-style models and block entity animations are captured when they go through the submit system (submit model) or the buffer source they are given (buffer model). What decides it is where the drawing ends (submit call, custom geometry, or the mod's own pass), not how elaborate it is.
