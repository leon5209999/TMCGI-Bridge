---
name: tmcgi-porting
description: Port TMCGI Bridge to another Minecraft version (Fabric), older or newer than the main Bridge, and decide whether the port may be released. Use when asked to port, backport or update the Bridge for a Minecraft version, to finish or check an existing port, or when a port draws, captures or performs wrong.
---

# Porting TMCGI Bridge

TMCGI shows Minecraft through an Unreal Engine renderer. TMCGI Bridge is the Fabric mod that captures what Minecraft draws and sends it to the renderer, and that hosts **translators** (other mods' adaptations) through a public API. The main Bridge follows Minecraft's newest release; a **port** brings the same Bridge to another Minecraft version. There will be many ports. This skill is written for all of them: it describes Minecraft's differences as **traits** of a version, not as rules for one version number. Versions appear only as examples and in lookup tables.

- Main Bridge: published at https://github.com/leon5209999/TMCGI-Bridge. Its `main` branch is always the main Bridge, for the newest Minecraft it supports, and may move to a newer Minecraft any day; older main Bridges are kept only as Releases (the source archive of each release tag). In the repository: `src/` (platform code for the main Minecraft version).
- Shared by every Bridge: `common/` — the translator API (`dev.leon.tmcgiue.api`) and the version-free core (`dev.leon.tmcgiue.core`: protocol, connection, stores, meshes).
- Ports: `versions/<minecraft>/`, each a Gradle project that compiles `common/` as a source folder plus its own platform code.
- The renderer is closed source and the same for every port. A port never changes it; it sends what the main Bridge sends.

## Hard rules

1. **Same API, same protocol.** A port provides exactly the main Bridge's API version (`TmcgiApi.VERSION`, `TmcgiApi.SUPPORTED`) and speaks the same renderer protocol. Never fork `common/`: changes to it are made once, for every Bridge, and must compile at the lowest Java of all Bridges (`commonJava17Check`).
2. **No Minecraft classes and no newer Java in `common/`.** Per-version code stays in that version's folder.
3. **Mark every difference.** Each place where the port's platform code differs from the main Bridge carries a `<minecraft> PORT` comment that says what the main Bridge does there and what the port does instead. Unfinished places carry `<minecraft> PORT TODO`. The main Bridge's `PORTING SHEET` comments list what each platform class depends on.
4. **A gap is either "not in this Minecraft" or "not implemented".** Something the game itself does not have (a feature added in a later version) is a *limitation*: documented, not a defect. Something the game has but the port does not do yet is a *gap*. Gaps block an official release (rule 7).
5. **Check, do not assume.** Every trait and every Minecraft name is confirmed in that version's jar (`javap -c -p` on Loom's mapped jar), every behaviour in game. A lesson from another port is a hint where to look, not a fact for this one.
6. **Port from the published main Bridge, and say which.** Fetch the main Bridge from GitHub (`main`, or the release the maintainer names) before surveying, build the port's checklist from its source ([reference/checklist.md](reference/checklist.md)), and record its commit or tag. Compare against that source, never against a remembered Bridge. When `main` moves on, sync from the recorded commit.
7. **Release standard.** A port is an **official release** only when every feature of the main Bridge that exists in that Minecraft is implemented, the full API protocol is provided and wired, and the test checklist passed ([steps/6-release.md](steps/6-release.md)). Anything less is a **preview** at most: labelled as one, given only to testers, never published or announced as an official release, never replacing an official download.
8. **The maintainer decides.** Version numbers, jar names, publishing, uploads, commits to version control and installing into anyone's game are the maintainer's decisions. Propose; do not do them unasked.

## Tell the porter where they are — every time

The person you port with must always know **which stage the port is in and whether it may be released**. Start every report to them (end of a work session, a question, a finished step) with the status block, and keep the same facts in `versions/<minecraft>/PORT-STATUS.md` ([reference/status.md](reference/status.md)):

```
Port: Minecraft <version> — stage <N>/6 <name> (<done> of <total> items of this stage)
Release status: NOT RELEASABLE | PREVIEW ONLY | OFFICIAL RELEASE READY
Blocking official release: <each gap, missing API part, failed or untested check — or "nothing">
Next: <the next step>
```

Never let a porter believe a port is releasable when it is not. When they ask to ship a preview, say plainly that it is a preview, list what it lacks, and say what the label and the notes must say.

## The stages

Work through the stages in order. Each has an input and a written output; the next starts from that output. Read the stage's file before doing it. Going back is normal (a test in stage 5 sends you to stage 3); the status block then shows the stage you are working in.

| Stage | File | Input | Output |
|---|---|---|---|
| 1. Survey | [steps/1-survey.md](steps/1-survey.md) | The target Minecraft version | The main Bridge fetched from GitHub and recorded; **`CHECKLIST.md`** built from it; **trait sheet** and **port sheet**: every platform class of the main Bridge → its counterpart in that version (or "not in this Minecraft") |
| 2. Set up | [steps/2-setup.md](steps/2-setup.md) | Trait sheet | `versions/<minecraft>/` that builds, starts the game and connects, with `PORT-STATUS.md` |
| 3. Port | [steps/3-port.md](steps/3-port.md) | Port sheet | Platform code for every feature, in dependency order, each place marked |
| 4. Audit | [steps/4-audit.md](steps/4-audit.md) | The ported code | Audit column of `CHECKLIST.md`, **API wiring table**, names-across-versions check, compatibility mods checked; every gap classified |
| 5. Test | [steps/5-test.md](steps/5-test.md) | A build in game | Platform columns of `CHECKLIST.md`: every row passed, failed or not run, on every platform |
| 6. Release decision | [steps/6-release.md](steps/6-release.md) | `CHECKLIST.md` and `PORT-STATUS.md` | **Release verdict** with reasons, release notes, and what the maintainer must decide |

## Reference (read when a stage points to it)

- [../tmcgi-translator/reference/versions.md](../tmcgi-translator/reference/versions.md) — the traits in which Minecraft versions differ, how to tell, and the Bridges made so far. The porting traits extend it: [reference/traits.md](reference/traits.md).
- [reference/checklist.md](reference/checklist.md) — getting the main Bridge from GitHub, building the port's `CHECKLIST.md` from its source by fixed rules (functions, features, protocol, API, in-game rows), and syncing when `main` moves on. The skill keeps no fixed feature list: the checklist always comes from the Bridge being ported.
- [reference/lessons.md](reference/lessons.md) — what went wrong in earlier ports and how it was found. Check each against your version.
- [reference/compat-mods.md](reference/compat-mods.md) — rendering mods that players use with the Bridge (Sodium and others) and what to check for each.
- [reference/status.md](reference/status.md) — `PORT-STATUS.md` and the status block.
- The translator skill ([../tmcgi-translator/SKILL.md](../tmcgi-translator/SKILL.md)) — what translator authors rely on. A port must keep every promise made there; when a port's capture model differs, the translator skill must describe it (stage 4).
