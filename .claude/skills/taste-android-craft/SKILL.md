---
name: taste-android-craft
description: >-
  Hook-free native Android View design craft, anti-slop visual hierarchy, card discipline, and
  silhouette-first iconography distilled from Leonxlnx/taste-skill. Use when designing or reviewing
  Android layouts, cards, service lists, detail screens, adaptive icons, or eliminating generic AI
  UI templates in EdgeNode without web/Node scripts or Claude Stop hooks.
license: MIT
metadata:
  adaptation: native-android-view-hook-free
  upstream_repo: https://github.com/Leonxlnx/taste-skill
  upstream_commit: 033b4aa63209158a6a8dd90c8a20bc2e782efbca
  excluded_from_upstream:
    - Claude hooks.Stop shell command (scripts/gate.mjs)
    - Node 22+ and headless Chrome web automation scripts
    - Web demo assets and media files
  upstream_sources:
    - skills/taste-skill/SKILL.md
    - skills/taste-skill/references/cards.md
    - skills/taste-skill/references/craft.md
    - skills/taste-skill/references/icons.md
    - skills/taste-skill/subskills/brand-mark/SKILL.md
---

# Taste Craft — 原生 Android 视觉工艺与防模板化指南（Hook-Free 原生适配）

> **来源与安全审计声明**：本 Skill 提炼自 `Leonxlnx/taste-skill`（commit `033b4aa63209158a6a8dd90c8a20bc2e782efbca`，MIT，见同目录 [LICENSE](LICENSE)）。原仓库主技能 `skills/taste-skill/SKILL.md` 包含自动触发执行的 Claude `hooks.Stop` Shell 命令及 218 MB 的 Node 22 / Chromium 网页脚本资产，不适合零依赖原生 Android Java 工程且不符合最小权限安全审计；本工作区已剔除全部 `hooks.Stop`、脚本与 Web 资产，仅保留纯文本验证通过的设计工艺原则并映射至原生 Android View。纯文本写作规范见同工作区原版安装的 `taste-copywriting`。

## 1. 视觉层次与防套卡（源自 `references/cards.md` & `SKILL.md`）

1. **最多两层，绝不三层（Two levels, never three）**
   - 容器结构仅允许「页面画布 -> 卡片 -> 内容」，严禁「卡片套带底纹面板再套白色内卡」。
   - 重复列表项（如服务目录、运行历史、键值对）直接落在单一容器内，用留白与 `1dp` 细线（`HAIRLINE #E1E9F4`）分隔，不给每一行再套边框或独立小卡片。
2. **同心圆角嵌套（Nested radii）**
   - 内层圆角严格等于「外层圆角 − 间距」，使视觉弧度同心统一（例：外框 `RADIUS_MD 8dp` − 内距 `SPACE_1 4dp` = 滑块 `RADIUS_SM 4dp`）。
3. **单视觉焦点与构图对称**
   - 每屏确立唯一主焦点（如概览首屏为真实健康摘要与待办，其次为对称 W01–W04 快捷入口，遥测图表居次级）。
   - 对称摆放两侧入口，保持页边距不贴屏边，所有文字与控件拥有清晰独立空间区，严禁文字与装饰图形重叠。
4. **仪表盘任务先行（Dashboard rules）**
   - 从任务本身开场，把状态、阻塞原因与可执行下一步放在首屏最前，控件紧贴其影响的结果。
   - 筛选或搜索后，结果计数与可见项总数严格一致；不给空列表留死胡同，必提供一键清空/重置。

## 2. 色彩与防 AI 模板化（源自 `SKILL.md` & `references/craft.md`）

- **克制单强调色**：全界面仅以单一蓝绿主强调色（`#0C629B` / `#0A5385`）标示当前选中、主操作与焦环；其余结构靠深浅中性墨色与语义色分级，绝不把强调色涂满所有标签和芯片。
- **反 AI 模板清单（严禁出现）**：
  - 禁止 AI 紫/蓝霓虹发光、玻璃拟态滥用、网格/点阵装饰衬底。
  - 禁止纯黑 `#000000`；主文本用深青墨 `#0F1C2E`，保证正文 `>= 4.5:1`、图形 `>= 3:1`。
  - 禁止装饰性 emoji、ALL-CAPS 英文 kicker、`01 / 02` 装饰编号前缀、`LABEL // YEAR` 写法、虚构 SLA/假绿灯/空洞营销词。
  - 禁止“一排彩虹小图块”：UI 线性图标统一单色（主色或次级墨色）与统一线宽（`24dp` 下 `1.75–2dp` 圆角端点）。

## 3. 图标与品牌标记工艺（源自 `subskills/brand-mark/SKILL.md` & `references/icons.md, craft.md`）

1. **剪影优先（Silhouette first）**：把图形填成纯黑，若无法一眼辨识即先改外轮廓；绝不用“首字母套方框”或“方框套圆角方框”。
2. **极简几何与清晰负空间**：用 `1–3` 条填充路径构建标志，依靠明确的负空间开口表达互联/节点结构；在小尺寸（`24dp` / `48dp`）下检查负空间开口是否清晰可辨，清除会糊成噪点的孤立小点、细描边与多余装饰切口。
3. **Android Adaptive Icon 适配**：`108dp` 全画布内核心前景严格居中于 `66dp` 安全圆，确保圆/Squircle/圆角矩形/方形遮罩下均对称不裁切；API 33+ `monochrome` 层必须是真正的单色纯剪影，不得依赖色彩区分层次。
4. **保持静止**：品牌标记与图标在任何动效设置下均保持静止，不加无意义旋转或呼吸循环。

## 4. 自查清单

- 检查是否出现三层嵌套盒子或无意义的彩色胶囊徽章。
- 检查主焦点是否唯一，次级数据是否使用等宽或 `tnum` 避免跳动。
- 检查窄屏（360dp）与 200% 大字体下是否留足边距、不截断数字与主动作按钮。
- 检查文案是否只陈述真实系统状态，绝不伪造成功或隐瞒阻塞路径。
