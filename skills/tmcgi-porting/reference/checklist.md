# The port's checklist, built from the main Bridge

There is no fixed list of the Bridge's features in this skill: one written by hand goes out of date with the next feature. Each port builds its own checklist, `versions/<minecraft>/CHECKLIST.md`, from the source of the main Bridge it ports, by the fixed rules below, and records which source that was. The audit (stage 4), the tests (stage 5) and the release decision (stage 6) all work from that file.

## 1. Get the main Bridge

The main Bridge is published at **https://github.com/leon5209999/TMCGI-Bridge**.

- **`main` is always the main Bridge, for the newest Minecraft it supports.** That can change any day: one morning `main` may be the Bridge for a newer Minecraft than yesterday's. Never assume which Minecraft `main` is for; read it (its `gradle.properties`, `minecraft_version`).
- **Older main Bridges** are kept only as **Releases**: each release has a tag (such as `v0.3.0`) whose source archive is that Bridge.
- **Which one to port from:** the newest `main`, unless the maintainer names a release (a port that must match a Bridge already released for players uses that release's source). A port's API version, protocol and handshake version must be those of the source it was built from.
- **Fetch it** into a new, empty folder outside the port's tree (`git clone --depth 1 https://github.com/leon5209999/TMCGI-Bridge`, or the release's source archive). Downloading needs the maintainer's consent if it was not given. Read it; do not run its scripts.
- **Record the source** at the top of `CHECKLIST.md` and in `PORT-STATUS.md`: repository, commit hash or release tag, date fetched, and from its files the main Bridge's Minecraft version, its release label (`mod_version`), its handshake version (`core.BridgeVersion.VERSION` or its successor) and its API version (`TmcgiApi.VERSION`).
- If the maintainer has you port from a source tree of their own that is ahead of GitHub, record that instead (no local paths: "the maintainer's tree, <date>"), and sync to GitHub's `main` once it is published (section 4).

## 2. Rows from fixed sources

Each source below gives rows by a rule, so that two people building the checklist from the same commit get the same rows. Names in brackets are what the source is called today; if it was renamed, find what plays that part. A source you cannot find is itself a finding: say so in `PORT-STATUS.md`.

| Part | Source in the main Bridge | One row per |
|---|---|---|
| **Functions** (what a player can use) | The English language file of the mod (`assets/<mod id>/lang/en_us.json`) | Key with a player-facing prefix (`option.`, `button.`, `screen.`, `chat.`, `toast.`, and any new prefix of the same kind). The values of one setting (`option.x.y`) are sub-checks of the setting's row. |
| | The settings that are saved (`TmcgiSettings`: the keys it writes) | Saved key. Row: changing it reaches the renderer or Minecraft, and survives a restart. |
| | The mod's commands (`/tmcgi` and its subcommands) | Subcommand. |
| **Features** (what the Bridge does) | The main Bridge's platform code: every class outside the shared API and core, mixins included, with its `PORTING SHEET` comment where there is one | Class. Row: the port's counterpart, or why there is none. |
| | The mixin configuration (`*.mixins.json`) | Mixin. Row: the port's injection point for the same purpose. |
| | What the export reads from resource packs (the block, item, texture and particle export classes) | Kind of resource (block models, item models, textures with `.mcmeta`, `_n` / `_s` maps, fluids, tints, particle atlas, fonts, …). |
| **Protocol** | The protocol class (`core.BridgeProtocol`) | Frame type the main Bridge sends (it has a caller in platform code) and frame type it handles from the renderer. Row: the port sends or handles it the same way. |
| **API** | The translator registry (`core.TranslatorRegistry`) | Public method that platform code calls, with the number of call sites in the main Bridge. Row: the port's call sites (a different count is explained). |
| | The API's channels and diagnostics (`api.Channel`, `/tmcgi inspect`, `missed`, `translators`) | Channel and diagnostic. Row: it works on the port's capture model. |

Add these rows, which the source cannot show:

- **Every platform** the release is for (macOS, Windows, …): each row is tested on each.
- **Each applicable lesson** of [lessons.md](lessons.md) (stage 1.4).
- **Each compatibility mod** of [compat-mods.md](compat-mods.md) that exists for the target Minecraft.
- **Window modes and switching** between them, **pausing** with things moving, **frame rate and GPU work** with and without the renderer.

Do not drop rows by judgement. A row the target Minecraft cannot have stays, marked *limitation* with the reason; a row the port lacks stays, marked *gap*.

**Completeness check:** for each source, the number of rows equals the number of items the rule finds in it (count both and write the counts down). A script may build the rows; the counts are checked by hand.

## 3. The file

```markdown
# Checklist — Minecraft <version> port

Built from: https://github.com/leon5209999/TMCGI-Bridge <commit or tag>, fetched <date>
Main Bridge: Minecraft <version>, <mod_version>, handshake <x.x.x>, API v<N>
Counts: <source>: <items> items, <rows> rows; …

## Functions
| # | Row | Source | Port: where | Audit | macOS | Windows |

## Features
| # | Row | Source | Port: where | Audit | macOS | Windows |

## Protocol
## API
## In game only (platforms, lessons, compatibility mods, window modes, pause, performance)
```

- **Audit** (stage 4): done / done differently / limitation / gap.
- **Platform columns** (stage 5): passed / failed / not run / limitation / not available here, with the build's jar hash and the date. "Not available here" is for a row the machine cannot do (an upscaler of another GPU maker); it must pass on a machine that can.

## 4. When the main Bridge moves on

When `main` has changed since the commit the checklist was built from (new features, fixes, or a newer Minecraft):

1. Fetch the new `main` as in section 1.
2. Compare the recorded commit with the new one (`git diff --stat <old>..<new>`, then the changed files; for release archives, compare the two trees).
3. For every changed item of a section 2 source: add, change or remove its rows, and set their audit and test columns to "not run". A port's earlier "passed" does not carry over to a changed row.
4. Port the changes (stage 3), audit them (stage 4), test them (stage 5).
5. Record the new commit at the top of `CHECKLIST.md` and in `PORT-STATUS.md`.

That `main` moved to a newer Minecraft does not change what the port does: the port follows the main Bridge's features, not its Minecraft version.
