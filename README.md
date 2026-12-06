# TMCGI Bridge

TMCGI Bridge is the Fabric mod that connects Minecraft to the TMCGI renderer, a separate program built on Unreal Engine. The Bridge captures what Minecraft draws (block sections, fluids, entities, block entities, particles, lights, the interface) and sends it to the renderer over a local connection on the same machine; the renderer's picture is shown in Minecraft's window.

This repository holds:

| Path | What |
|---|---|
| `src/` | The Bridge mod, including the translator API (`dev.leon.tmcgiue.api`) |
| `examples/` | Example translators: `litematica-tmcgi`, `geckolib-tmcgi`, `lamp-housing-test` (an API test suite) |
| `skills/tmcgi-translator/` | An AI skill for writing translators (for TMCGI API v1) |

The TMCGI renderer itself is not part of this repository; see [RENDERER-NOTICE.md](RENDERER-NOTICE.md).

## Translators

A translator is a small Fabric mod that tells TMCGI how to show another mod's content: it adjusts what the Bridge captures, or submits models, rigs, lights, weather and extra views itself through the API. Start with:

- the API's Javadoc: [`src/main/java/dev/leon/tmcgiue/api`](src/main/java/dev/leon/tmcgiue/api)
- the examples: [`examples/`](examples)
- the design and conventions: [`skills/tmcgi-translator/reference/design.md`](skills/tmcgi-translator/reference/design.md)
- the step-by-step guide (written for AI agents, readable by people): [`skills/tmcgi-translator/SKILL.md`](skills/tmcgi-translator/SKILL.md)

## Versions

- **API**: v1, v2, … The public API stays backward compatible. A translator declares the API range it works with (`"v1+"` or `"v1-v3"`) and is active when that range overlaps the Bridge's.
- **Bridge and renderer**: x.x.x. A Bridge works with the renderer of the same version; they check each other when they connect.

This version: Bridge 0.3.0 (`Beta0.3.0`), API v1, for Minecraft 26.3.

## Building

Requires Java 25 and Gradle 9.

```
gradle build
```

The mod jar is written to `build/libs/`. `gradle check` also runs the API tests that need no game (`src/housingCheck`).

To build an example, put the Bridge jar (and, for `geckolib-tmcgi`, the GeckoLib jar) in the example's `libs/` folder and run `gradle build` in the example's folder. See each example's README.

## Requirements to run

- Minecraft 26.3, Fabric Loader 0.19.5 or newer, Fabric API
- The TMCGI renderer of the same version as the Bridge

## Licence

TMCGI Bridge, its API, the example translators and the skill: [MIT](LICENSE).
Translators you write may use any licence.
The TMCGI renderer: proprietary, all rights reserved ([RENDERER-NOTICE.md](RENDERER-NOTICE.md)).
