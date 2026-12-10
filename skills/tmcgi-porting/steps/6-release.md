# Stage 6 — Release decision

Decide, with reasons, what the port may be released as, and hand the decision to the maintainer.

## Input

`CHECKLIST.md` with its audit and platform columns, and `PORT-STATUS.md` with the names and compatibility checks (stage 4).

## 6.1 The verdict

**OFFICIAL RELEASE READY** — all of these hold:

1. **Features complete.** Every feature of the main Bridge that exists in the target Minecraft is done or done differently. No gap, no `PORT TODO` left. Limitations (things the game does not have) are allowed and listed.
2. **API protocol complete.** The port provides `common/`'s API version unchanged, every API wiring row is done, every channel works on the port's capture model, and the diagnostics translator authors rely on work. The translator skill describes the port's traits.
3. **Tested.** Every row of `CHECKLIST.md` passed on every platform the release is for (rows marked "not available here" passed on a machine that has the function). "Not run" counts as not passed.
4. **Up to date.** `CHECKLIST.md` was built from the main Bridge the release claims to match (its commit or release tag is recorded), and the main Bridge has not gained features since that the port lacks; if it has, sync ([../reference/checklist.md](../reference/checklist.md), section 4) or name the main Bridge version the port matches in the release notes.
5. **Builds clean** from a clean checkout: the port, and the main Bridge with its checks.

**PREVIEW ONLY** — the port starts, connects and shows the world, but any of 1–5 fails. It may go to testers who know it is a preview:

- labelled as a preview in its version or name, in a form the maintainer chooses (never the official release's label);
- with notes that list every gap, every missing API part and every untested area;
- never published or announced as an official release, never in place of an official download, never described to players as complete.

**NOT RELEASABLE** — it does not build, crashes, cannot connect, or breaks the player's game or world.

Say the verdict in the status block and in plain words. When the porter or maintainer wants a release the verdict does not allow, say so, and say what would have to be done for it.

## 6.2 Release notes

Write them for players and translator authors, from `PORT-STATUS.md`:

- The Minecraft, Fabric Loader and Fabric API versions; the API version provided; the main Bridge version (commit or release) the port matches.
- Limitations (what this Minecraft lacks, so the Bridge cannot have).
- For a preview: every gap and missing API part, and what was not tested.
- Compatibility notes (mods tested, known issues).
- No local paths, e-mail addresses or private details.

## 6.3 What the maintainer decides

Present, do not do: the version number and jar name (a release of the Bridge alone may keep the handshake version so that it works with the released renderer, changing only its label: the maintainer's call), publishing (uploads, a public repository, announcements), committing to version control, installing into players' games. Give them the verdict, the notes, the jar's hash, and the list of decisions.

## Output

- Verdict with reasons in `PORT-STATUS.md`.
- Release notes.
- The maintainer's list of decisions.
- Status block: stage 6/6 with the verdict.
