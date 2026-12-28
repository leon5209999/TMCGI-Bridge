# TMCGI Bridge

[中文说明](#中文说明)

TMCGI Bridge is the Fabric mod that connects Minecraft to the TMCGI renderer, a separate program built on Unreal Engine. The Bridge captures what Minecraft draws (block sections, fluids, entities, block entities, particles, lights, the interface) and sends it to the renderer over a local connection on the same machine; the renderer's picture is shown in Minecraft's window.

This repository holds:

| Path | What |
|---|---|
| `src/` | The main Bridge: the mod for the newest Minecraft it supports (now 26.4.1) |
| `common/` | Code shared by every Bridge: the translator API (`dev.leon.tmcgiue.api`) the version-free core (`dev.leon.tmcgiue.core`: protocol, connection, stores), and the mod's own pages (`dev.leon.tmcgiue.ui`: setup wizard, licences and copyright) with their texts |
| `versions/<minecraft>/` | Ports of the Bridge to other Minecraft versions, each with its `PORT-STATUS.md`. Now: 26.3, 26.2, 1.21.11, 1.21.1 and 1.20.1, all **previews** for testers, not official releases |
| `examples/` | Example translators: `litematica-tmcgi`, `geckolib-tmcgi`, `lamp-housing-test` (an API test suite), `manpads-tmcgi` (realistic Niagara missile smoke trails, API v3), `cape-cloth-tmcgi` (players' capes as simulated cloth, API v3), `ray-ring-tmcgi` (the smallest use of scene queries, API v4) |

The TMCGI renderer itself is not part of this repository; see [RENDERER-NOTICE.md](RENDERER-NOTICE.md).

The AI skills are not in this repository either: each release carries the skills that match it, as zips on its [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) page — the translator skill (`tmcgi-translator-skill-vN-<release>.zip`: writing translators, for TMCGI API vN, every Minecraft version the Bridge is made for) and the porting skill (`tmcgi-porting-skill-<release>.zip`: porting the Bridge to another Minecraft version and deciding whether a port may be released).

## Download

**Players:** download TMCGI (the Bridge mod and the renderer, packaged together) from **[itch.io](https://leon-520-9999.itch.io/tmcgi-unrealengine-render)**. You do not need anything from this repository to play.

**Translator authors:** the translator skill (`tmcgi-translator-skill-vN-<release>.zip`) is attached to each release on the [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) page.

## Adapting other mods (translators)

Most mods need nothing: the Bridge captures what Minecraft draws, so blocks, fluids, entities, block entities and particles of other mods usually show up in the renderer as they are. Some mods draw in ways the Bridge cannot capture or capture badly: their own render pipelines, direct GPU calls, cached buffers, special effects, custom lights. These show up missing or wrong in the renderer.

A **translator** fills that gap. It is a small, separate Fabric mod that tells TMCGI how to show another mod's content, using only the Bridge's public API (`dev.leon.tmcgiue.api`). It never changes the other mod or TMCGI. A translator can:

- adjust what the Bridge captures: hooks on captured parts (glow, translucency, glass, shadows), visibility, block and fluid looks (glow, plain or hidden water and glass, light colours);
- take content over and submit it itself: models with meshes and materials (including PBR surfaces and glass), skeletal rigs, lights, weather, extra camera views ("picture-in-picture" screens);
- add what Minecraft cannot draw: GPU particle effects (smoke, fire, sparks, trails), in-world screens whose pixels the translator writes (dynamic textures), the renderer's depth or a mask of chosen things for overlays such as thermal vision (screen buffers), and cloth simulated by the renderer (capes, flags, curtains);
- claim content (by entity type, mod, render type) so the Bridge stops capturing it, and fall back to the Bridge's capture whenever the translator is switched off or fails.

It cannot change the renderer: no new shaders or materials, only the fixed materials and parameters the API offers.

**Is a mod a candidate?** Play with the mod and TMCGI. If something is missing or looks wrong, look at it and run `/tmcgi missed 10`: it lists what the mod drew that the Bridge did not capture. `/tmcgi inspect` shows what was captured of the thing you look at. Both write JSON to `<game dir>/tmcgi/`.

Translators may use any licence and are published as normal mods. Conventions: mod id `<mod>_tmcgi`, TMCGI and the target mod as `suggests` (never `depends`), the API range declared (`"v4+"` for a new translator) and written in the description ("Requires TMCGI API v4+").

### Writing a translator with an AI

The translator skill is a step-by-step guide written for AI coding agents: it makes the AI first decide what in the mod needs translating and with which API (triage), then investigate how the mod draws it, scaffold the project, implement one item at a time and verify in game. It is packed as a zip for each release.

**1. Get the skill.** Download `tmcgi-translator-skill-vN-<release>.zip` from the [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) page, from the release of the TMCGI you use. `vN` is the API version it was written for (`/tmcgi inspect` writes `tmcgi_api_supported`). A skill for an older API version still works on newer TMCGI (the API is backward compatible); it just does not know the newest features. The skill has the AI clone this repository first and read the latest source from that clone.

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
- Internet access to this repository: the skill has the AI clone it first, for the latest API Javadoc and the examples. Without internet, give the AI a copy of this repository (download it as a zip) and tell it to use that as its clone.

**4. Ask.** For example:

> Use the tmcgi-translator skill to write a TMCGI translator for the mod "Example Mod" 2.4.1 (jar attached, Minecraft 26.3, Fabric). Its laser beams and machine screens are missing in the TMCGI renderer. Start with step 1 (triage) and show me the triage table before writing code.

**5. What to expect.** The AI first returns a triage table: every visible thing of the mod, whether it needs translating, and which API it would use. Check it: it is the plan. It then builds the translator one row at a time and asks you to check each in game. A finished translator shows up in `/tmcgi translators` as `state=active`, and the AI ends with a report: what is translated, what is not possible and why, the API range and the mod versions tested.

If the AI concludes that the API lacks something a mod needs, please open an [issue](https://github.com/leon5209999/TMCGI-Bridge/issues) with its report rather than patching TMCGI.

### Sharing your translator

- **Tag your repository** with the topic `tmcgi-translator` (on your repository page: the gear next to "About" → Topics). Every tagged repository is listed at [github.com/topics/tmcgi-translator](https://github.com/topics/tmcgi-translator).
- **Announce it** in the [Translators](https://github.com/leon5209999/TMCGI-Bridge/discussions) category of Discussions: which mod and versions, the API range, where to download it, what is and is not translated. Ask for help or request a translator for a mod there too.
- Publish the jar where players get mods (your repository's releases, Modrinth, CurseForge). This repository links to translators; it does not host them.

### Writing a translator by hand

Start with the API's Javadoc ([`common/src/main/java/dev/leon/tmcgiue/api`](common/src/main/java/dev/leon/tmcgiue/api)), the [examples](examples) and the design and conventions in the translator skill's `reference/design.md` (in its zip on the Releases page). The skill's steps read well as a checklist for people too.

## Porting the Bridge to another Minecraft version

The porting skill (`tmcgi-porting-skill-<release>.zip` on the [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) page; install it as the translator skill) guides an AI coding agent through a port: it clones this repository, builds a checklist from the main Bridge's source, ports, audits and tests every row, and ends with a verdict — preview, or passed the porting checklist.

### Sharing your port

- **Share it** in the [Version Porting](https://github.com/leon5209999/TMCGI-Bridge/discussions) category of Discussions: the Minecraft, Fabric Loader and Fabric API versions, the Bridge source it was built from, the verdict and checklist results, limitations and gaps, where to download it and its source. The skill writes this post for you.
- Once it has passed the porting checklist, you may also publish it yourself (your fork's releases, Modrinth, CurseForge), as an **unofficial port** with a name and jar name that say so (jar: `tmcgi-ue-bridge-mc<minecraft>-<label>-unofficial.jar`). A preview is only shared, labelled as a preview. Keep the MIT licence and the licence and copyright page, link this repository, and do not bundle the renderer: players get it from TMCGI. You can put your name on the first page of the setup wizard; it takes one small file (the skill says how).
- Only ports taken into this repository are official. If you would like yours taken in, say so in your post.

## Versions

- **API**: v1, v2, v3, … The public API stays backward compatible. A translator declares the API range it works with (`"v3+"` or `"v1-v3"`) and is active when that range overlaps the Bridge's.
- **Bridge and renderer**: x.x.x. A Bridge works with the renderer of the same version; they check each other when they connect. A patch release (`Beta0.3.1-patch2`) keeps that version and changes only the label: any Bridge and renderer of the same version connect, but a new function of a patch may need the renderer of that patch.
- **`main`** is always the Bridge for the newest Minecraft it supports, and may move to a newer Minecraft at any time. It can be ahead of the last release. Older Bridges are kept as [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases).

This version: Bridge `Beta0.3.3` (Bridge version 0.3.3, for the renderer 0.3.3 only), API v4, for Minecraft 26.4.1, with preview ports for 26.3, 26.2, 1.21.11, 1.21.1 and 1.20.1 (same version and API). API v4 adds V2 forms of the objects in Unreal's axes and centimetres with full attachment (`SpaceV2`, `TransformV2`, `ModelV2`, `LightV2`, `RigV2`, `ClothV2`, `EffectV2`, `ViewV2`, `AttachmentRulesV2`), scene queries traced by the renderer (`SceneQueryV2`: rays with hits through and reflections, distances to the nearest surface) and no limit of lights per translator. API v3 added glass for models, rig layers and captured parts (`Material.GLASS`, `CapturedPart.glass`), cloth simulated by the renderer (`Cloth`, `ClothMesh`: capes, flags, curtains), downloaded textures in `Translator.texture`, and for effects a culling reach, a realistic smoke flipbook and soft edges. API v2 added particle effects (`Effect`), dynamic textures (`DynamicTexture`) and screen buffers (`ScreenBuffer`). Translators written for v1 to v3 keep working.

New in `Beta0.3.3`: the main Bridge is for Minecraft 26.4.1, 26.3 continues as a port, and 26.2, 1.21.11 and 1.21.1 are new; a setup wizard at the first start; a page with all licences and copyright notices; a switch for the denoisers of DLSS (Ray Reconstruction) and MetalFX, where the graphics card and the renderer support them; leashes and fishing lines. It does not connect to an older renderer: update the Bridge and the renderer together. The API is unchanged.

## Building

Requires Java 25 and Gradle 9.9 or newer.

```
gradle build
```

The mod jar is written to `build/libs/`. `gradle check` also runs the API tests that need no game (`src/housingCheck`). A port is built in its own folder (`cd versions/1.20.1 && gradle build`; it takes what it shares from `common/`, so keep the whole repository); its jar names the Minecraft version (`tmcgi-ue-bridge-mc1.20.1-…`).

The ports were last built with Gradle 9.9.4 (26.2, 1.21.11, 1.21.1) and Gradle 9.6 (26.3, 1.20.1).

The examples are for Minecraft 26.3. To build one, put the Bridge jar of `versions/26.3` (and, for `geckolib-tmcgi`, the GeckoLib jar) in the example's `libs/` folder and run `gradle build` in the example's folder. See each example's README.

## Requirements to run

- Minecraft with Fabric API for its version, and:

| Minecraft | Fabric Loader | Java | |
|---|---|---|---|
| 26.4.1 | 0.20.0 or newer | 25 | main Bridge |
| 26.3 | 0.19.5 or newer | 25 | preview port ([status](versions/26.3/PORT-STATUS.md)) |
| 26.2 | 0.19.3 or newer | 25 | preview port ([status](versions/26.2/PORT-STATUS.md)) |
| 1.21.11 | 0.19.3 or newer | 21 or newer | preview port ([status](versions/1.21.11/PORT-STATUS.md)) |
| 1.21.1 | 0.14.21 or newer | 21 or newer | preview port ([status](versions/1.21.1/PORT-STATUS.md)) |
| 1.20.1 | 0.14.21 or newer | 17 or newer | preview port ([status](versions/1.20.1/PORT-STATUS.md)) |

  The status pages say what is tested and what is not.
- The TMCGI renderer of the same version as the Bridge ([itch.io](https://leon-520-9999.itch.io/tmcgi-unrealengine-render))

## Licence

TMCGI Bridge, its API, the example translators and the skill: [MIT](LICENSE).
Translators you write may use any licence.
The TMCGI renderer: proprietary, all rights reserved ([RENDERER-NOTICE.md](RENDERER-NOTICE.md)).

---

## 中文说明

> 本节是上文英文说明的中文版本，两者内容一致；如有出入，以英文版为准。

TMCGI Bridge 是一个 Fabric 模组，负责把 Minecraft 连接到 TMCGI 渲染器（一个基于虚幻引擎的独立程序）。Bridge 捕获 Minecraft 绘制的内容（区块分段、流体、实体、方块实体、粒子、光源、界面），通过同一台电脑上的本地连接发送给渲染器；渲染器画出的画面显示在 Minecraft 的窗口里。

本仓库包含：

| 路径 | 内容 |
|---|---|
| `src/` | 主 Bridge：针对它支持的最新 Minecraft（目前是 26.4.1）的模组 |
| `common/` | 所有 Bridge 共用的代码：翻译器 API（`dev.leon.tmcgiue.api`）、与版本无关的核心（`dev.leon.tmcgiue.core`：协议、连接、存储），以及模组自己的页面（`dev.leon.tmcgiue.ui`：设置向导、许可与版权）和它们的文字 |
| `versions/<minecraft>/` | Bridge 到其他 Minecraft 版本的移植版，各带 `PORT-STATUS.md`。目前有 26.3、26.2、1.21.11、1.21.1 和 1.20.1，都是给测试者的**预览版**，不是正式发布 |
| `examples/` | 示例翻译器：`litematica-tmcgi`、`geckolib-tmcgi`、`lamp-housing-test`（API 测试套件）、`manpads-tmcgi`（导弹的写实 Niagara 尾烟，API v3）、`cape-cloth-tmcgi`（玩家披风的布料模拟，API v3）、`ray-ring-tmcgi`（场景查询的最小用法，API v4） |

TMCGI 渲染器本身不在本仓库中，见 [RENDERER-NOTICE.md](RENDERER-NOTICE.md)。

AI Skill 也不在本仓库中：每个版本在它的 [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) 页面附上与之对应的 Skill zip——翻译器 Skill（`tmcgi-translator-skill-vN-<版本>.zip`：编写翻译器，针对 TMCGI API vN，适用于 Bridge 支持的每个 Minecraft 版本）和移植 Skill（`tmcgi-porting-skill-<版本>.zip`：把 Bridge 移植到其他 Minecraft 版本、并判断移植版能否发布）。

### 下载

**玩家：** 请到 **[itch.io](https://leon-520-9999.itch.io/tmcgi-unrealengine-render)** 下载 TMCGI（Bridge 模组和渲染器打包在一起）。游玩不需要本仓库里的任何东西。

**翻译器作者：** 翻译器 Skill（`tmcgi-translator-skill-vN-<版本>.zip`）附在 [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) 页面的每个版本里。

### 适配其他模组（翻译器）

大多数模组不需要任何适配：Bridge 捕获的是 Minecraft 实际绘制的内容，所以其他模组的方块、流体、实体、方块实体和粒子通常会原样出现在渲染器里。有些模组的绘制方式 Bridge 捕获不到或捕获不好：自己的渲染管线、直接调用 GPU、缓存的顶点缓冲、特效、自定义光源。这些内容在渲染器里会缺失或显示错误。

**翻译器**就是用来补上这个缺口的。它是一个独立的小型 Fabric 模组，只通过 Bridge 的公开 API（`dev.leon.tmcgiue.api`）告诉 TMCGI 怎样显示另一个模组的内容，从不修改那个模组或 TMCGI。翻译器可以：

- 调整 Bridge 捕获的内容：对捕获到的部件挂钩子（发光、半透明、玻璃、阴影）、控制可见性、修改方块和流体的外观（发光、把水和玻璃画成普通样式或隐藏、光源颜色）；
- 接管内容并自己提交：带网格和材质的模型（包括 PBR 表面和玻璃）、骨骼动画、光源、天气、附加摄像机视图（“画中画”屏幕）；
- 加上 Minecraft 画不出的东西：GPU 粒子特效（烟、火、火花、尾迹）、由翻译器写像素的游戏内屏幕（动态纹理）、给热成像等叠加层用的渲染器深度或指定物体遮罩（屏幕缓冲），以及由渲染器模拟的布料（披风、旗帜、窗帘）；
- 认领内容（按实体类型、模组、渲染类型），让 Bridge 不再捕获；翻译器被关闭或出错时，自动退回 Bridge 自己的捕获。

翻译器不能修改渲染器：不能添加新的着色器或材质，只能使用 API 提供的固定材质和参数。

**某个模组需不需要适配？** 装上这个模组和 TMCGI 玩一玩。如果有东西缺失或显示不对，看着它运行 `/tmcgi missed 10`：它会列出该模组绘制了但 Bridge 没有捕获的内容。`/tmcgi inspect` 显示你正看着的东西被捕获成了什么。两条命令都会把 JSON 写到 `<游戏目录>/tmcgi/`。

翻译器可以使用任何许可证，像普通模组一样发布。约定：模组 id 为 `<模组>_tmcgi`；TMCGI 和目标模组写在 `suggests` 里（不要写在 `depends`）；声明 API 范围（新翻译器用 `"v4+"`），并在描述里写明（"Requires TMCGI API v4+"）。

#### 用 AI 编写翻译器

翻译器 Skill 是一份写给 AI 编程助手的分步指南：先让 AI 判断模组里哪些东西需要翻译、各用哪个 API（分诊），再调查模组是怎么绘制的、搭建项目、一项一项实现，最后在游戏里验收。每次发布时它都会打包成 zip。

**1. 获取 Skill。** 从 [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) 页面、你所用 TMCGI 对应的版本里下载 `tmcgi-translator-skill-vN-<版本>.zip`。`vN` 是它针对的 API 版本（`/tmcgi inspect` 会写出 `tmcgi_api_supported`）。针对旧 API 版本的 Skill 在新版 TMCGI 上仍然可用（API 向下兼容），只是不了解最新的功能。Skill 会让 AI 先克隆本仓库，再从克隆里读取最新源码。

**2. 交给你的 AI。** zip 里只有一个文件夹 `tmcgi-translator/`，`SKILL.md` 在它的最上层。

| AI | 用法 |
|---|---|
| Claude 应用（claude.ai、桌面版） | 在 Skills 设置里直接上传这个 zip（需要开启代码执行）。之后让它写翻译器，Claude 会自己加载这个 Skill。 |
| Claude Code | 解压到 `~/.claude/skills/`（所有项目可用）或 `<你的项目>/.claude/skills/`（仅该项目），确保存在 `.claude/skills/tmcgi-translator/SKILL.md`。 |
| 其他编程助手（Codex、Cursor、Copilot、Gemini CLI 等） | 解压到你的翻译器项目里，例如 `skills/tmcgi-translator/`，告诉它先读 `skills/tmcgi-translator/SKILL.md` 并按其中的步骤做。支持 `AGENTS.md` 的助手可以一次性写进去：加一行 "For TMCGI translators, follow skills/tmcgi-translator/SKILL.md"。 |
| 不能读文件、不能执行操作的聊天助手 | 上传 zip（或 `SKILL.md` 以及 `steps/`、`reference/` 里的文件），让它按 `SKILL.md` 做。它不能编译或运行任何东西：由你来做，再把它要的输出贴回给它。 |

**3. 准备好它需要的东西。**

- 目标模组：它的 jar（如果开源，再加上源码）和版本号。
- TMCGI Bridge 的 jar，用来编译（放进翻译器的 `libs/`，和[示例](examples)一样）。
- Java 25 和 Gradle 9，或者让 AI 自己配置编译环境。
- 一个装好 Fabric、TMCGI（Bridge 和渲染器）、目标模组、之后再加上翻译器的游戏。AI 会请你在游戏里运行命令，并替它看它看不到的画面；它需要时，把游戏的 `logs/latest.log` 和 `<游戏目录>/tmcgi/` 里的 JSON 文件给它。
- 让 AI 能访问本仓库：Skill 会让 AI 先克隆本仓库，读取最新的 API Javadoc 和示例。如果不能联网，把本仓库下载成 zip 给它，告诉它用这份代替克隆。

**4. 提出需求。** 例如：

> 用 tmcgi-translator 这个 Skill，为模组 "Example Mod" 2.4.1 写一个 TMCGI 翻译器（jar 已附上，Minecraft 26.3，Fabric）。它的激光束和机器屏幕在 TMCGI 渲染器里看不到。从第 1 步（分诊）开始，写代码之前先把分诊表给我看。

**5. 预期过程。** AI 会先给出一张分诊表：模组里每个看得见的东西、需不需要翻译、打算用哪个 API。请检查这张表，它就是整个计划。之后 AI 一行一行地实现，每完成一项都会请你在游戏里检查。完成的翻译器在 `/tmcgi translators` 里显示为 `state=active`，AI 最后会给出一份报告：翻译了什么、哪些做不到以及原因、API 范围和测试过的模组版本。

如果 AI 发现 API 缺少某个模组需要的功能，请带上它的报告提一个 [issue](https://github.com/leon5209999/TMCGI-Bridge/issues)，不要去修改 TMCGI。

#### 分享你的翻译器

- **给你的仓库加上标签** `tmcgi-translator`（在你的仓库页面，点 "About" 旁边的齿轮 → Topics）。所有加了这个标签的仓库都会列在 [github.com/topics/tmcgi-translator](https://github.com/topics/tmcgi-translator)。
- **在 Discussions 的 [Translators](https://github.com/leon5209999/TMCGI-Bridge/discussions) 分类里发布**：适配的模组和版本、API 范围、下载地址、翻译了什么和没翻译什么。也可以在那里求助，或请求别人为某个模组写翻译器。
- 把 jar 发布到玩家获取模组的地方（你自己仓库的 Releases、Modrinth、CurseForge）。本仓库只放翻译器的链接，不托管翻译器。

#### 手动编写翻译器

从 API 的 Javadoc（[`common/src/main/java/dev/leon/tmcgiue/api`](common/src/main/java/dev/leon/tmcgiue/api)）、[示例](examples)和翻译器 Skill 的 `reference/design.md`（在 Releases 页面的 Skill zip 里）中的设计与规范看起。Skill 的各个步骤也很适合人当作检查清单来用。

### 把 Bridge 移植到其他 Minecraft 版本

移植 Skill（[Releases](https://github.com/leon5209999/TMCGI-Bridge/releases) 页面上的 `tmcgi-porting-skill-<版本>.zip`，安装方法同翻译器 Skill）带着 AI 编程助手完成一次移植：先克隆本仓库，从主 Bridge 的源码生成检查清单，再移植、审核、逐项测试，最后给出结论——预览版，或通过移植检查清单。

#### 分享你的移植版

- **在 Discussions 的 [Version Porting](https://github.com/leon5209999/TMCGI-Bridge/discussions) 分类里发布**：Minecraft、Fabric Loader 和 Fabric API 版本，基于哪份 Bridge 源码，结论和检查清单结果，限制和缺口，下载地址和源码地址。这篇帖子 Skill 会帮你写好。
- 通过移植检查清单后，也可以自己发布（你的 fork 的 Releases、Modrinth、CurseForge），作为**非官方移植版**，名字和 jar 名都要标明（jar 名：`tmcgi-ue-bridge-mc<minecraft>-<标签>-unofficial.jar`）。预览版只能分享，并标明是预览版。保留 MIT 许可证以及许可与版权页面、链接本仓库，不要附带渲染器：玩家从 TMCGI 获取渲染器。你可以在设置向导的第一页署名，只需要一个小文件（写法见 Skill）。
- 只有收进本仓库的移植版才是官方的。如果你希望被收录，在帖子里说明即可。

### 版本

- **API**：v1、v2、v3……公开 API 保持向下兼容。翻译器声明自己支持的 API 范围（`"v3+"` 或 `"v1-v3"`），与 Bridge 提供的范围有交集时才会启用。
- **Bridge 和渲染器**：x.x.x 格式。Bridge 只与同版本的渲染器配合使用，两者连接时会互相检查。补丁版（如 `Beta0.3.1-patch2`）保持这个版本号，只改发布标签：版本号相同的 Bridge 和渲染器都能连接，但补丁版的新功能可能需要同一补丁版的渲染器。
- **`main`** 永远是针对最新 Minecraft 的 Bridge，随时可能换成更新的 Minecraft，也可能比最近一次发布更新。旧版 Bridge 保留在 [Releases](https://github.com/leon5209999/TMCGI-Bridge/releases)。

当前版本：Bridge `Beta0.3.3`（Bridge 版本 0.3.3，只能配渲染器 0.3.3），API v4，适用于 Minecraft 26.4.1，另有 26.3、26.2、1.21.11、1.21.1 和 1.20.1 的预览移植版（版本和 API 相同）。API v4 新增按 Unreal 坐标轴和厘米表示、可完整附着的 V2 写法（`SpaceV2`、`TransformV2`、`ModelV2`、`LightV2`、`RigV2`、`ClothV2`、`EffectV2`、`ViewV2`、`AttachmentRulesV2`），由渲染器追踪的场景查询（`SceneQueryV2`：可穿透、可反射的射线，以及到最近表面的距离），并取消了每个翻译器的光源数量上限。API v3 新增了模型、骨骼图层和捕获部件的玻璃材质（`Material.GLASS`、`CapturedPart.glass`），由渲染器模拟的布料（`Cloth`、`ClothMesh`：披风、旗帜、窗帘），`Translator.texture` 支持下载的贴图，以及特效的剔除范围、写实烟雾序列帧和软边。API v2 新增了粒子特效（`Effect`）、动态纹理（`DynamicTexture`）和屏幕缓冲（`ScreenBuffer`）。为 v1 到 v3 写的翻译器照常可用。

`Beta0.3.3` 新增：主 Bridge 改为针对 Minecraft 26.4.1，26.3 转为移植版继续维护，新增 26.2、1.21.11 和 1.21.1；首次启动时的设置向导；列出全部许可与版权声明的页面；DLSS（光线重建）和 MetalFX 的降噪开关（需要显卡和渲染器支持）；拴绳和钓鱼线。它不能连接旧版渲染器，请同时更新 Bridge 和渲染器。API 没有变化。

### 编译

需要 Java 25 和 Gradle 9.9 或更新版本。

```
gradle build
```

模组 jar 生成在 `build/libs/`。`gradle check` 还会运行不需要启动游戏的 API 测试（`src/housingCheck`）。移植版在各自的文件夹里编译（`cd versions/1.20.1 && gradle build`；共用部分取自 `common/`，所以要保留整个仓库），jar 名里带 Minecraft 版本（`tmcgi-ue-bridge-mc1.20.1-…`）。

各移植版最近一次编译用的是 Gradle 9.9.4（26.2、1.21.11、1.21.1）和 Gradle 9.6（26.3、1.20.1）。

示例针对 Minecraft 26.3。编译示例时，把 `versions/26.3` 的 Bridge jar（`geckolib-tmcgi` 还需要 GeckoLib 的 jar）放进该示例的 `libs/` 文件夹，然后在示例文件夹里运行 `gradle build`。详见各示例的 README。

### 运行要求

- Minecraft 和对应版本的 Fabric API，以及：

| Minecraft | Fabric Loader | Java | |
|---|---|---|---|
| 26.4.1 | 0.20.0 或更新 | 25 | 主 Bridge |
| 26.3 | 0.19.5 或更新 | 25 | 预览移植版（[状态](versions/26.3/PORT-STATUS.md)） |
| 26.2 | 0.19.3 或更新 | 25 | 预览移植版（[状态](versions/26.2/PORT-STATUS.md)） |
| 1.21.11 | 0.19.3 或更新 | 21 或更新 | 预览移植版（[状态](versions/1.21.11/PORT-STATUS.md)） |
| 1.21.1 | 0.14.21 或更新 | 21 或更新 | 预览移植版（[状态](versions/1.21.1/PORT-STATUS.md)） |
| 1.20.1 | 0.14.21 或更新 | 17 或更新 | 预览移植版（[状态](versions/1.20.1/PORT-STATUS.md)） |

  哪些测过、哪些没测过，见各自的状态页面。
- 与 Bridge 同版本的 TMCGI 渲染器（[itch.io](https://leon-520-9999.itch.io/tmcgi-unrealengine-render)）

### 许可证

TMCGI Bridge、它的 API、示例翻译器和 Skill：[MIT](LICENSE)。
你编写的翻译器可以使用任何许可证。
TMCGI 渲染器：专有软件，保留所有权利（[RENDERER-NOTICE.md](RENDERER-NOTICE.md)）。
