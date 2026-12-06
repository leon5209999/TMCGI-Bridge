# GeckoLib for TMCGI

A TMCGI translator: shows every GeckoLib entity in the TMCGI renderer as a skeleton (TMCGI's rig API). The meshes are sent once, then only the bones' matrices every frame. It changes nothing in GeckoLib or TMCGI while TMCGI's renderer is not shown.

- The entry point (`tmcgi`) does not touch GeckoLib's classes, so it loads without GeckoLib (and then registers nothing).
- It claims nothing: TMCGI keeps capturing held items, armour, name tags and fire. For the entities it shows as rigs it skips GeckoLib's cubes while the renderer is shown. An entity type another translator claimed is left alone.
- Glow masks: any `TextureLayerGeoLayer` drawn with the `eyes` render type on the same texture is treated as emission (recognised by kind, not by class name).

Requires TMCGI API v1+ (TMCGI 0.3.0 or newer), GeckoLib 5.5.7+, Minecraft 26.3, Fabric Loader 0.19.5+.

Build: put the TMCGI Bridge jar (`tmcgi-ue-bridge-<version>.jar`, built from this repository's root or taken from a release) and the GeckoLib jar (`geckolib-fabric-26.3-<version>.jar`) in `libs/`, then run `gradle build`. Neither is bundled.
