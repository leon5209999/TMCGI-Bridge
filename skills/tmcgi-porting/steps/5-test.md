# Stage 5 — Test

Check the port in game, on every platform it will be released for. The output is the platform columns of `CHECKLIST.md`: every row passed, failed (with what was seen) or not run.

## Input

A build of the port, and a game of the target version with Fabric API and the renderer. Installing a build into a player's game, and starting or stopping the game or the renderer, are the maintainer's to allow; often they run the game and you read the log.

## 5.1 How to test without seeing the screen

Read `latest.log` (TMCGI lines, warnings, errors, mixin failures), `/tmcgi inspect`, `/tmcgi missed` and `/tmcgi translators` output (written under `<game dir>/tmcgi/`). For what only eyes can judge, tell the tester exactly where to stand, what to do and what correct looks like, and ask.

## 5.2 The checklist

Test every row of `CHECKLIST.md` in game, on each platform, and fill its platform columns. The checklist was built from the main Bridge (stage 1.0), so it has every function a player can use and everything the Bridge captures and sends; nothing is tested from memory.

- **Functions:** end to end. Change the setting or use the button, see what the renderer (or Minecraft) does, restart, see that it was kept. A cycling button is clicked through every value and back to the first.
- **Features:** with content that uses them. For capture, use vanilla content of every kind the feature covers and at least one mod's (a mod's entity, block, particle, tinted block, first-person model); for resource packs, a pack with its own models, animated textures and labPBR maps, and a change of packs in a running game.
- **Protocol and API:** with an example translator (or the maintainer's): it loads, its content shows, `/tmcgi translators`, `inspect` and `missed` give what the translator skill promises.
- **In game only rows:** each platform, each applicable lesson, each compatibility mod, window modes and switching, pausing with entities, the hand and particles moving, frame rate and GPU work with and without the renderer.

A row the target Minecraft cannot have is marked "limitation", not skipped silently. A row the machine cannot do is "not available here" and must pass on one that can.

## 5.3 Failures

A failed check goes back to stage 3 with what was seen and the log lines. Fix, rebuild, and run the check again; then run the checks the fix could affect.

## Output

- The platform columns of `CHECKLIST.md` filled: per row and platform, passed / failed / not run / limitation / not available here, with the date and the build (jar hash); a summary in `PORT-STATUS.md`.
- Status block: stage 5/6; release status PREVIEW ONLY while any row is failed or not run.
