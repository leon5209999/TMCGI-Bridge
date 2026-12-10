# Step 3 — Scaffold

Create a translator project that builds, loads with and without TMCGI and the target mod, registers itself, and logs. No translation yet.

## Input

The triage table and hook point list (steps 1–2).

## 3.1 Project layout

A plain Fabric mod (Loom). Copy the shape of an example: https://github.com/leon5209999/TMCGI-Bridge/tree/main/examples/litematica-tmcgi

```
<target>-tmcgi/
  build.gradle
  gradle.properties
  settings.gradle
  src/main/java/<package>/
    <Target>Translator.java        — the "tmcgi" entry point (TmcgiTranslator)
    ...                            — your translation code (uses the API)
    mixin/                         — mixins into the target mod / Minecraft (no API classes)
  src/main/resources/
    fabric.mod.json
    <modid>.mixins.json
  README.md
```

**Naming.** Mod id `<target>_tmcgi`, jar `<target>-tmcgi`, translator id `<target>_tmcgi:<what>` (lower case, `a-z 0-9 _ . - :`).

## 3.2 Build

Build once per Minecraft version the translator supports ([versions.md](../reference/versions.md), "Building for several versions"). For each:

`gradle.properties` — the Minecraft, Loader and Fabric API versions **that version's** TMCGI Bridge is built for (its `gradle.properties`: the main Bridge's, or the port's own under `versions/<minecraft>/`).

`build.gradle` — compile against that version's TMCGI Bridge jar and the target mod's build for the same Minecraft version, bundle neither:

```groovy
dependencies {
    minecraft "com.mojang:minecraft:${project.minecraft_version}"
    // Versions obfuscated at run time (see versions.md, "Run-time names"): Mojang's names at compile time, remapped by Loom.
    // mappings loom.officialMojangMappings()
    implementation "net.fabricmc:fabric-loader:${project.loader_version}"
    implementation "net.fabricmc.fabric-api:fabric-api:${project.fabric_api_version}"
    // Only the api package (dev.leon.tmcgiue.api) is used. Not bundled: TMCGI is optional at run time.
    compileOnly files('libs/tmcgi-ue-bridge-<version>.jar')   // the ports: tmcgi-ue-bridge-mc<minecraft>-<version>.jar
    // The target mod, compiled against but not bundled. Leave it out entirely if the mixins use @Pseudo string targets only.
    compileOnly files('libs/<target-mod>.jar')
}
```

Java: what that Bridge uses (its `build.gradle`, `options.release`). Code shared between versions must compile with the lowest.

## 3.3 `fabric.mod.json`

```json
{
  "schemaVersion": 1,
  "id": "example_tmcgi",
  "version": "${version}",
  "name": "Example for TMCGI",
  "description": "Shows Example's beams and pylon lights in the TMCGI renderer. Requires TMCGI API v3+.",
  "license": "MIT",
  "environment": "client",
  "entrypoints": {
    "tmcgi": ["com.you.example.tmcgi.ExampleTranslator"]
  },
  "mixins": ["example_tmcgi.mixins.json"],
  "depends": {
    "fabricloader": ">=0.19.5",
    "minecraft": "~<minecraft version>",
    "fabric-api": "*"
  },
  "suggests": {
    "tmcgi_ue_bridge": "*",
    "example": "*"
  }
}
```

- `"minecraft"` — the version this build is for, as that Bridge's own `fabric.mod.json` writes it (`"~26.3"`, `"~1.20.1"`…), with the matching `fabricloader` minimum. One jar per Minecraft version; name it with the version (`example-tmcgi-mc<minecraft>-1.0.0.jar`).
- `"environment": "client"` — translators are client only.
- TMCGI (`tmcgi_ue_bridge`) and the target mod go in **`suggests`**, never `depends`.
- The description states the required API version (hard rule 2).
- Only the `tmcgi` entry point uses the API. If you need a `client` entry point too, it must not touch API classes.

Mixin config: `"required": false` and `"injectors": { "defaultRequire": 0 }`, so a changed target mod disables a hook instead of crashing the game. Then you must detect hooks that never fire yourself (step 4, health).

## 3.4 The entry point

```java
public final class ExampleTranslator implements TmcgiTranslator {
    static final Logger LOGGER = LoggerFactory.getLogger("Example-TMCGI");

    @Override
    public void register(TmcgiRegistrar registrar) {
        // Called once on the client thread, after TMCGI and the other mods have started (CLIENT_STARTED).
        if (!FabricLoader.getInstance().isModLoaded("example")) {
            LOGGER.info("Example is not installed: nothing to translate");
            return;
        }
        Translator translator = registrar.translator("example_tmcgi:example", "v3+")  // API versions it works with: start new translators at v3
            .targets("example");
        LOGGER.info("Example goes to TMCGI (TMCGI provides API {})", registrar.supportedApi());
        // Step 4 adds the claims, looks, hooks and per-frame work here.
    }
}
```

- The range: `"v3+"` for "API v3 and later" — the normal choice for a new translator (hard rule 2). `"v2+"` or `"v1+"` only when the user wants older TMCGI supported and no primitive newer than that is used; `"v2-v4"` only when you know the translator must not run on later versions. If the range does not overlap what the running TMCGI provides, the translator stays inactive (`event=inactive ... reason=api_too_old` or `reason=translator_too_old` in the log). Nothing it claims goes missing; it just does nothing.
- Keep the entry point free of target-mod classes if the target mod is optional, so the class loads without it.

## 3.5 Bridge from mixins to the translator

Mixins run without TMCGI. Give them a small collector class that only touches Minecraft and target-mod types (plain fields, queues). The translator, once registered, drains the collector on the render thread (`translator.onFrame(...)`) or a client tick and calls the API. If TMCGI is absent the collector fills nothing useful and is never drained, so keep it bounded (or disabled until the translator registers).

## 3.6 Check before step 4

- Builds, for every Minecraft version it supports.
- In each of those games, the game starts with: translator only; translator + target mod; translator + TMCGI; all three. No crash, no `ClassNotFoundException`.
- With all three, the log has your registration line and TMCGI's `[TMCGI API] event=registered translator=<your id> ...`, and `/tmcgi translators` lists it as `state=active`.
