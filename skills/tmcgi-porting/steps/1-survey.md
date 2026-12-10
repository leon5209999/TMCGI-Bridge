# Stage 1 — Survey

Find out how the target Minecraft version differs from the main Bridge's, before writing code. The output is the **trait sheet** and the **port sheet**; every later stage works from them.

## Input

The target Minecraft version, and its Fabric Loader and Fabric API versions (the newest stable ones for it, unless the maintainer names others).

## 1.0 Get the main Bridge and build the checklist

Fetch the main Bridge from GitHub (`main`, or the release the maintainer names) and build `CHECKLIST.md` from it, as [../reference/checklist.md](../reference/checklist.md) says. Record the commit or tag. Everything below compares against that source, not against a Bridge you remember or a local copy of unknown age.

## 1.1 Get the version's code to read

Set up the stage 2 project far enough for Loom to produce the mapped Minecraft jar (`gradle genSources` or a first build), or reuse an existing Loom cache. Read Minecraft with `javap -c -p -cp <mapped jar> <class>` (or Loom's generated sources). Downloads of game files and libraries need the maintainer's consent if they were not given.

## 1.2 The trait sheet

Work out every trait of [../../tmcgi-translator/reference/versions.md](../../tmcgi-translator/reference/versions.md) and of [../reference/traits.md](../reference/traits.md) for this version: its value, and the evidence (class found or missing, bytecode read, a line of the mapped jar). Write it into `PORT-STATUS.md` (stage 2 creates it; keep the sheet until then). A trait you could not settle is marked "unknown" and settled before stage 3 touches it.

If this version's traits match an existing port's, that port is the template: start from its platform code, not the main Bridge's. Check the "Bridges so far" table and the `versions/` folder.

## 1.3 The port sheet

List every platform class of the main Bridge you fetched (the Features rows of `CHECKLIST.md`, mixins included) and, for each, what it depends on in Minecraft (its `PORTING SHEET` comment, its imports, its mixin targets). For each dependency, find the counterpart in the target version:

| Main Bridge class | Depends on (main version) | Counterpart in the target version | Kind |
|---|---|---|---|
| e.g. `FrontendRenderPassMixin` | `FrontendRenderPass.draw*` | `VertexBuffer.draw` / `drawWithShader` | different API |
| e.g. `TextInputManagerAccessor` | `TextInputManager` | none | not in this Minecraft |

Kinds: *same* (rename at most), *different API* (same purpose, other classes), *not in this Minecraft* (the game lacks the feature: a limitation, rule 4), *unknown* (find out before stage 3).

Every Features row of `CHECKLIST.md` must map to rows of the port sheet.

## 1.4 Check the lessons

Go through [../reference/lessons.md](../reference/lessons.md) and note, per lesson, whether it applies to this version (and how you know). These become stage 3 tasks and stage 5 checks.

## Output

- The main Bridge's source recorded (repository, commit or tag, its Minecraft version), and `CHECKLIST.md` built from it with its counts.
- Trait sheet with evidence.
- Port sheet, every row with a kind; "not in this Minecraft" rows listed as limitations.
- Lessons that apply.
- Status block: stage 1/6, release status NOT RELEASABLE (nothing is built yet).
