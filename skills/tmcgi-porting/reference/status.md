# Port status

Every port keeps `versions/<minecraft>/PORT-STATUS.md`, and every report to the porter starts with the status block. Both say the same thing: which stage the port is in, and whether it may be released.

## The status block

```
Port: Minecraft <version> — stage <N>/6 <name> (<done> of <total> items of this stage)
Release status: NOT RELEASABLE | PREVIEW ONLY | OFFICIAL RELEASE READY
Blocking official release: <each gap, missing API part, failed or untested check — or "nothing">
Next: <the next step>
```

- **NOT RELEASABLE**: does not build, crashes, cannot connect, or harms the game or world. Stages 1–2, and stage 3 until the world shows.
- **PREVIEW ONLY**: runs and shows the world, but a feature gap, a missing API part, a failed check or an untested check remains. Testers only, labelled as a preview, with notes listing what it lacks. Never published or announced as an official release.
- **OFFICIAL RELEASE READY**: the criteria of [../steps/6-release.md](../steps/6-release.md) all hold. Only stage 6 can give it.

"Blocking official release" is never empty unless the status is OFFICIAL RELEASE READY. Say the release status in plain words too when the porter talks about shipping.

## `PORT-STATUS.md`

```markdown
# Port status — Minecraft <version>

Stage: <N>/6 <name>
Release status: <...>
Build: <jar name>, sha256 <hash>, <date>
Main Bridge source: https://github.com/leon5209999/TMCGI-Bridge <commit or tag>, fetched <date> (Minecraft <version>, <mod_version>, API v<N>)
Checklist: CHECKLIST.md — <rows> rows; audit <done>/<rows>; tested macOS <passed>/<rows>, Windows <passed>/<rows>

## Blocking official release
- <gap / missing API part / failed or untested check>

## Traits (stage 1)
| Trait | Value | Evidence |

## Port sheet (stage 1)
| Main Bridge class | Depends on | Counterpart | Kind |

## Features (stages 3–4)
The rows and their audit are in CHECKLIST.md. Here: every gap and every "done differently", with where.

## API wiring (stage 4)
| Registry method or channel | Main call sites | Port call sites | Status |

## Names and compatibility (stage 4)

## Tests (stage 5)
The results are in CHECKLIST.md's platform columns. Here: totals per platform, failures with what was seen, and what was not run.

## Limitations (not in this Minecraft)

## Release decision (stage 6)
```

Update it at the end of every work session and whenever a status changes. It holds no local paths, e-mail addresses or private details: it may be published with the port.
