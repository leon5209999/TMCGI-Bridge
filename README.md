# TMCGI Bridge

TMCGI Bridge is the Fabric mod that connects Minecraft to the TMCGI renderer, a separate program built on Unreal Engine. The Bridge captures what Minecraft draws (block sections, fluids, entities, block entities, particles, lights, the interface) and sends it to the renderer over a local connection on the same machine; the renderer's picture is shown in Minecraft's window.

This repository holds:

| Path | What |
|---|---|
| `src/` | The Bridge mod, including the translator API (`dev.leon.tmcgiue.api`) |
| `examples/` | Example translators: `litematica-tmcgi`, `geckolib-tmcgi`, `lamp-housing-test` (an API test suite) |
| `skills/tmcgi-translator/` | An AI skill for writing translators (for TMCGI API v1), packed as a zip with each release |
| `tools/package-skill.sh` | Packs the skill into `dist/tmcgi-translator-skill-vN.zip` |

The TMCGI renderer itself is not part of this repository; see [RENDERER-NOTICE.md](RENDERER-NOTICE.md).

## Download

**Players:** download TMCGI (the Bridge mod and the renderer, packaged together) from **[itch.io](https://leon-520-9999.itch.io/tmcgi-unrealengine-render)**. You do not need anything from this repository to play.

**Translator authors:** the translator skill (`tmcgi-translator-skill-vN.zip`) is attached to each release on the [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) page.

## Adapting other mods (translators)

Most mods need nothing: the Bridge captures what Minecraft draws, so blocks, fluids, entities, block entities and particles of other mods usually show up in the renderer as they are. Some mods draw in ways the Bridge cannot capture or capture badly: their own render pipelines, direct GPU calls, cached buffers, special effects, custom lights. These show up missing or wrong in the renderer.

A **translator** fills that gap. It is a small, separate Fabric mod that tells TMCGI how to show another mod's content, using only the Bridge's public API (`dev.leon.tmcgiue.api`). It never changes the other mod or TMCGI. A translator can:

- adjust what the Bridge captures: hooks on captured parts, visibility, block and fluid looks (glow, plain or hidden water and glass, light colours);
- take content over and submit it itself: models with meshes and materials (including PBR surfaces), skeletal rigs, lights, weather, extra camera views ("picture-in-picture" screens);
- claim content (by entity type, mod, render type) so the Bridge stops capturing it, and fall back to the Bridge's capture whenever the translator is switched off or fails.

It cannot change the renderer: no new shaders or materials, only the fixed materials and parameters the API offers.

**Is a mod a candidate?** Play with the mod and TMCGI. If something is missing or looks wrong, look at it and run `/tmcgi missed 10`: it lists what the mod drew that the Bridge did not capture. `/tmcgi inspect` shows what was captured of the thing you look at. Both write JSON to `<game dir>/tmcgi/`.

Translators may use any licence and are published as normal mods. Conventions: mod id `<mod>_tmcgi`, TMCGI and the target mod as `suggests` (never `depends`), the API range declared (`"v1+"`) and written in the description ("Requires TMCGI API v1+").

### Writing a translator with an AI

The translator skill (`skills/tmcgi-translator`) is a step-by-step guide written for AI coding agents: it makes the AI first decide what in the mod needs translating and with which API (triage), then investigate how the mod draws it, scaffold the project, implement one item at a time and verify in game. It is packed as a zip for each release.

**1. Get the skill.** Download `tmcgi-translator-skill-vN.zip` from the [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) page. `vN` is the API version it was written for: use the one matching your TMCGI (`/tmcgi inspect` writes `tmcgi_api_supported`). A skill for an older API version still works on newer TMCGI (the API is backward compatible); it just does not know the newest features. You can also pack it yourself from this repository: `tools/package-skill.sh`.

**2. Give it to your AI.** The zip holds one folder, `tmcgi-translator/`, with `SKILL.md` at its top.

| AI | How |
|---|---|
| Claude apps (claude.ai, desktop) | In the Skills settings, upload the zip as it is (code execution must be on). Then ask for a translator; Claude loads the skill by itself. |
| Claude Code | Unzip into `~/.claude/skills/` (all projects) or `<your project>/.claude/skills/` (one project), so that `.claude/skills/tmcgi-translator/SKILL.md` exists. |
| Other coding agents (Codex, Cursor, Copilot, Gemini CLI, ...) | Unzip into your translator project, e.g. `skills/tmcgi-translator/`, and tell the agent to read `skills/tmcgi-translator/SKILL.md` first and follow its steps. Agents that read `AGENTS.md` can be pointed there once: add the line "For TMCGI translators, follow skills/tmcgi-translator/SKILL.md". |
| Chat assistants without files or tools | Upload the zip (or `SKILL.md` and the `steps/` and `reference/` files) and ask it to follow `SKILL.md`. It cannot build or run anything: you do that and paste back the output it asks for. |

**3. Give it what it needs.**

- The target mod: its jar (and its source, if it is open source), and the mod's version.
- The TMCGI Bridge jar, to compile against (put it in the translator's `libs/`, as the [examples](examples) do).
- Java 25 and Gradle 9, or let the agent set up the build.
- A game instance with Fabric, TMCGI (Bridge and renderer), the target mod and, later, the translator. The AI will ask you to run commands in game and to look at things it cannot see; give it the game's `logs/latest.log` and the JSON files in `<game dir>/tmcgi/` when it asks.
- Internet access to this repository helps: the skill links to the API's Javadoc and the examples here. Without it, give the AI this repository's `src/main/java/dev/leon/tmcgiue/api` folder and `examples/` too.

**4. Ask.** For example:

> Use the tmcgi-translator skill to write a TMCGI translator for the mod "Example Mod" 2.4.1 (jar attached, Minecraft 26.3, Fabric). Its laser beams and machine screens are missing in the TMCGI renderer. Start with step 1 (triage) and show me the triage table before writing code.

**5. What to expect.** The AI first returns a triage table: every visible thing of the mod, whether it needs translating, and which API it would use. Check it: it is the plan. It then builds the translator one row at a time and asks you to check each in game. A finished translator shows up in `/tmcgi translators` as `state=active`, and the AI ends with a report: what is translated, what is not possible and why, the API range and the mod versions tested.

If the AI concludes that the API lacks something a mod needs, please open an [issue](https://github.com/leon5209999/TMCGI-Bridge/issues) with its report rather than patching TMCGI.

### Sharing your translator

- **Tag your repository** with the topic `tmcgi-translator` (on your repository page: the gear next to "About" → Topics). Every tagged repository is listed at [github.com/topics/tmcgi-translator](https://github.com/topics/tmcgi-translator).
- **Announce it** in the [Translators](https://github.com/leon5209999/TMCGI-Bridge/discussions) category of Discussions: which mod and versions, the API range, where to download it, what is and is not translated. Ask for help or request a translator for a mod there too.
- Publish the jar where players get mods (your repository's releases, Modrinth, CurseForge). This repository links to translators; it does not host them.

### Writing a translator by hand

Start with the API's Javadoc ([`src/main/java/dev/leon/tmcgiue/api`](src/main/java/dev/leon/tmcgiue/api)), the [examples](examples) and the design and conventions in [`skills/tmcgi-translator/reference/design.md`](skills/tmcgi-translator/reference/design.md). The skill's steps read well as a checklist for people too.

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
- The TMCGI renderer of the same version as the Bridge ([itch.io](https://leon-520-9999.itch.io/tmcgi-unrealengine-render))

## Licence

TMCGI Bridge, its API, the example translators and the skill: [MIT](LICENSE).
Translators you write may use any licence.
The TMCGI renderer: proprietary, all rights reserved ([RENDERER-NOTICE.md](RENDERER-NOTICE.md)).
