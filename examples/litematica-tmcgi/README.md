# Litematica for TMCGI

A TMCGI translator: shows Litematica's schematic projection in the TMCGI renderer. It changes nothing in Litematica or TMCGI.

- Reads what Litematica builds through two mixins on Litematica's classes (string targets, `@Pseudo`, `require = 0`; this mod is not compiled against Litematica).
- Draws area selection and schematic placement outlines with TMCGI lines, using Litematica's visibility settings and transformed boxes.
- Hands it to TMCGI only through `dev.leon.tmcgiue.api` (entry point `tmcgi`).
- Litematica's settings (rendering on/off, ghost block alpha, translucent) are read by reflection.

Requires TMCGI API v1+ (TMCGI 0.3.0 or newer), Minecraft 26.3, Fabric Loader 0.19.5+.

Build: put the TMCGI Bridge jar (`tmcgi-ue-bridge-<version>.jar`, built from this repository's root or taken from a release) in `libs/`, then run `gradle build`. Litematica is not needed to build.

Not shown yet: the coloured overlay of wrong/missing blocks, block entities and entities of the schematic (TMCGI has no submit interception hook yet).
