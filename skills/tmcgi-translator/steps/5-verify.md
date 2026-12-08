# Step 5 — Verify

Check the translator against this list in a real game, then write the report for the user. Things you cannot judge yourself (how something looks) go to the user as precise instructions: where to stand, what to do, what correct looks like.

## 5.1 Per triage row

| Verdict | Check |
|---|---|
| Look | The block/fluid looks as intended after the world is re-sent (a few seconds); far terrain follows too (far water hidden or plain). |
| Adjust | `/tmcgi inspect` on the thing shows your hook's effect; the picture shows it. |
| Translate | `/tmcgi missed 10` with the thing on screen no longer lists the mod's suspect direct draw (or it is listed but you show the content — say which); `/tmcgi translators` shows the counts you expect (`models`, `shown`, `parts`, `quads`, `lights`, `views` — screen buffers count as views —, `rigs`, `rig_instances`, `rig_shown`); the user confirms it looks right. Effects, dynamic textures and cloths have no count there yet: log your own (how many you made and removed). |
| Translate (v2 effect) | The user sees the particles where expected, moving with what they follow; they stop or go when the effect is switched off or removed; with the renderer closed, the mod's own particles show (rule 5). |
| Translate (v2 dynamic texture) | The screen's content changes in the renderer when it changes in Minecraft, without a visible delay beyond a frame; a large screen that changes every frame keeps the frame rate. |
| Translate (v3 cloth) | It hangs from the right place on the back or pole and does not stretch; it swings with walking, running, turning, crouching and the weather's wind; it stays off the body; poses that are not upright (swimming, crawling) carry it along; fast motion and teleports do not leave it broken; it is gone when its owner is. |
| Adjust / Translate (v3 glass) | What is behind is seen through it, tinted; solid parts stay solid; nothing that should be clear is opaque (colour alpha). |
| Translate (v2 screen buffer) | The overlay lines up with the picture (a frame or two of lag while turning is expected); marked things show, unmarked ones not; it is paused or removed while unused. |
| Impossible | Written in the report with the reason. |

## 5.2 Whole translator

- [ ] **API range declared**: `registrar.translator(id, "v3+")` for a new translator (or another `"vN+"` / `"vN-vM"` with a reason), the same range written for players in `fabric.mod.json` and the README, and `/tmcgi translators` shows `api=` with it and `state=active`. A translator declared below v3 calls no primitive newer than its range.
- [ ] **Soft dependencies**: the game starts with the translator alone, with only the target mod, with only TMCGI, and with all three.
- [ ] **Registered**: `[TMCGI API] event=registered translator=<id>` in the log; `/tmcgi translators` shows `state=active`, `errors=0`.
- [ ] **No double drawing**: nothing appears twice (once captured by TMCGI, once submitted by you).
- [ ] **Switching off works**: switch the translator off in TMCGI's settings (Translators page). TMCGI captures the content again; the picture keeps it (perhaps less well), nothing vanishes. Switch it on again: your version comes back.
- [ ] **Renderer not connected**: with the TMCGI renderer closed, Minecraft draws the world itself and the target mod looks exactly as without the translator (rule 5).
- [ ] **Cleanup**: change dimension, leave and rejoin the world, unload the area (fly away). `/tmcgi translators` counts go back down; nothing stays floating where it was.
- [ ] **Cost**: `frame_ms` and `peak_ms` in `/tmcgi translators` stay low (well under 1 ms in normal play); no `event=slow` lines. Models: few textures per model, nearby things merged, far things hidden (`maxDistance`). Views: small, slow, paused when unseen. Effects: few emitters, removed when their source is gone. Dynamic textures: small, only changed pixels written. Screen buffers: small, paused when unused. Cloths: a few hundred vertices, only near the camera, physics that rebuild (mesh, colliders, density) not changed per frame.
- [ ] **Errors**: no `event=paused` during normal play. Force an error path if you can (remove a target object mid-use) and confirm the translator recovers.
- [ ] **Fallback lines**: every case left to TMCGI's capture logs one line with a reason, once.
- [ ] **Hook health**: every mixin you rely on has fired at least once in the test (your hit counters / log).
- [ ] **No TMCGI internals**: only `dev.leon.tmcgiue.api` is imported; no mixins into TMCGI Bridge.

## 5.3 The report

Give the user:

1. **What is translated**, per triage row: verdict, API used, how it was checked (command output, or what they confirmed).
2. **What to look at** in game to confirm the rows only a person can judge.
3. **What is not possible** and why (renderer limits, API gaps). Suggest what the API would need, if anything.
4. **Requirements**: TMCGI API range (e.g. v3+), target mod version range tested, Minecraft version.
5. **Known risks**: hooks that depend on the target mod's internals (class/method names) and will need checking when it updates.
