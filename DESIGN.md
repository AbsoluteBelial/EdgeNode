---
version: alpha
name: EdgeNode Android Console
description: >-
  Porcelain-blue light engineering design system for EdgeNode (OnePlus 12 native JDK 17 Android
  View console, zero third-party UI libraries). Integrates audited design standards from
  google-labs-code/stitch-skills, Leonxlnx/taste-skill, emilkowalski/skills, and native Android
  motion adaptations from motiondivision/motion.
---

# Design System: EdgeNode Android Console

> 本文件是 `op12-workstation/android-app`（EdgeNode Android 控制台，纯 JDK 17 + Android SDK 原生 View，零第三方 UI 框架依赖）的单一视觉与交互规范事实源（遵循 Google `DESIGN.md` `alpha` 规范）。
> **单位映射约定**：规范内 YAML `Dimension` 遵循 `DESIGN.md` 标准写作 `px`，在原生 Android 中 **1:1 映射为 `dp`（布局/圆角/间距/控件）或 `sp`（字号）**，并精确对应 `src/com/op12/workstation/ui/DesignSystem.java` 与 `Motion.java` 常量。

## Overview

EdgeNode 面向 OnePlus 12 专用本地工作站栈的日常运维、服务检索与工作流调度（W01–W04），整体视觉气质定位于**明亮清透、克制对称、高信噪比的工程控制台**（Porcelain-Blue Light Engineering）：

- **视觉密度与信息层级**：日常应用均衡密度（Daily App Balanced），采用 3 Tab（遥测 / 服务 / 调度）+ Master-Detail 渐进展开结构，单屏确立唯一主焦点（概览首屏优先呈现真实系统健康状态与待办 + 对称 W01–W04 入口，遥测图表居次级），拒绝单页长滚动堆砌卡片与假绿灯。
- **对称与呼吸留白**：两侧入口对称摆放，保留清晰页边距（`16dp / 24dp / 32dp`）不贴屏边，重要状态与主按钮永不被遮挡。
- **防 AI 模板化底线**：零 AI 紫/蓝霓虹发光、零纯黑 `#000000`、零三层套卡、零装饰性 emoji / ALL-CAPS kicker / `01/02` 编号前缀 / 虚构 SLA 指标，所有状态与阻塞路径严格忠于真实运行态。

## Colors

色彩体系基于中性冷瓷白画布（Porcelain-Blue Neutrals）与单一核心蓝绿强调色（Cerulean-Teal Accent），辅以三组高对比度功能语义色（`OK` / `WARN` / `ERR`）以及仅限概览 Hero 卡背景使用的克制微粒色域。

- **Porcelain Canvas (`#F5F8FC`, `DesignSystem.BG`)**：全局页面画布底色，同时配置于 `res/values/styles.xml`（`windowBackground`、`colorBackground`、`statusBarColor`），柔和清透、无纯白刺眼感。
- **Pure Surface (`#FFFFFF`, `DesignSystem.SURFACE` / `NAV_BG`)**：主卡片容器与底部导航栏表面，与画布自然分层。
- **Elevated Porcelain (`#EEF4FB`, `DesignSystem.SURFACE_ELEVATED`)** 与 **Pressed Wash (`#E2ECF8`, `DesignSystem.SURFACE_PRESSED`)**：次级按钮、分段轨道、按压反馈与禁用态底色。
- **Hairline (`#E1E9F4`, `DesignSystem.HAIRLINE`)** 与 **Subtle Border (`#CCD9EA`, `DesignSystem.BORDER_SUBTLE`)**：`1dp` 列表分隔线与容器轮廓线（装饰性分隔；交互焦点边框须使用 `FOCUS_RING` 或 `ACCENT` 满足非文本对比度 `>= 3:1`）。
- **Deep Slate Ink (`#0F1C2E`, `DesignSystem.TEXT_PRIMARY`)**：主标题与核心正文墨色（禁用 `#000000`），在纯白卡上对比度 `17.13:1`。
- **Muted Slate (`#3B4E68`, `DesignSystem.TEXT_SECONDARY`)** 与 **Steel Caption (`#50647F`, `DesignSystem.TEXT_TERTIARY`)**：次级说明、辅助元数据与非选中导航态，在所有承载底色上均 `>= 5.47:1`。
- **Edge Cerulean (`#0C629B`, `DesignSystem.ACCENT`)** / **Deep Cerulean (`#0A5385`, `ACCENT_DEEP`)** / **Pressed Cerulean (`#084169`, `ACCENT_PRESSED`)** / **Cerulean Mist (`#E6F2FC`, `ACCENT_TINT`)**：全应用唯一主强调色家族，仅用于主 CTA、当前选中项与焦环（`FOCUS_RING #1A8CD8`，对比度 `3.63:1`）。
- **Functional States**：健康绿（`OK #13734B` / `OK_TINT #E6F6EE` / `OK_BORDER #A7DFC4`）、告警琥珀（`WARN #8C5200` / `WARN_TINT #FEF4E2` / `WARN_BORDER #F0CE8E`）、故障与高风险红（`ERR #BE201D` / `ERR_TINT #FCEBE9` / `ERR_BORDER #F2B8B5`）。
- **Console Surface**：浅色只读命令/日志框（`CONSOLE_BG #F1F5FA`、`CONSOLE_TEXT #172538`、`CONSOLE_BORDER #D5E0EE`，对比度 `14.12:1`）。
- **Scoped Hero Energy Palette**：`HERO_START #EAF4FF`、`HERO_MID #E6F7F5`、`HERO_END #F1EEFF` 与低透明微粒轨道色 `ENERGY_BLUE #1A73E8`、`ENERGY_CYAN #00ACC1`、`ENERGY_VIOLET #7C6FF6`——仅限 `NodeEnergyBackdropView` 右侧装饰氛围区使用，严禁溢出至按钮、卡片外发光或正文背景。

```yaml
colors:
  primary: "#0C629B"
  primary-deep: "#0A5385"
  primary-pressed: "#084169"
  primary-tint: "#E6F2FC"
  on-primary: "#FFFFFF"
  focus-ring: "#1A8CD8"
  secondary: "#3B4E68"
  tertiary: "#50647F"
  neutral: "#F5F8FC"
  surface: "#FFFFFF"
  surface-elevated: "#EEF4FB"
  surface-pressed: "#E2ECF8"
  nav-surface: "#FFFFFF"
  on-surface: "#0F1C2E"
  hairline: "#E1E9F4"
  border-subtle: "#CCD9EA"
  ok: "#13734B"
  ok-tint: "#E6F6EE"
  ok-border: "#A7DFC4"
  warn: "#8C5200"
  warn-tint: "#FEF4E2"
  warn-border: "#F0CE8E"
  error: "#BE201D"
  error-tint: "#FCEBE9"
  error-border: "#F2B8B5"
  console-bg: "#F1F5FA"
  console-text: "#172538"
  console-border: "#D5E0EE"
  hero-start: "#EAF4FF"
  hero-mid: "#E6F7F5"
  hero-end: "#F1EEFF"
  energy-blue: "#1A73E8"
  energy-cyan: "#00ACC1"
  energy-violet: "#7C6FF6"
```

### 已核验 WCAG 2.1 对比度矩阵（实算）

| 前景 / 背景组合 | 色值 | 实算对比度 | 门槛 |
| --- | --- | --- | --- |
| `TEXT_PRIMARY` on `SURFACE` / `BG` | `#0F1C2E` on `#FFFFFF` / `#F5F8FC` | `17.13:1` / `16.08:1` | 正文 `>= 4.5:1` PASS |
| `TEXT_SECONDARY` on `SURFACE` / `BG` | `#3B4E68` on `#FFFFFF` / `#F5F8FC` | `8.48:1` / `7.96:1` | 正文 `>= 4.5:1` PASS |
| `TEXT_TERTIARY` on `SURFACE` / `BG` / `SURFACE_ELEVATED` | `#50647F` on `#FFFFFF` / `#F5F8FC` / `#EEF4FB` | `6.05:1` / `5.68:1` / `5.47:1` | 正文 `>= 4.5:1` PASS |
| `ACCENT` on `SURFACE` / `ACCENT_TINT` | `#0C629B` on `#FFFFFF` / `#E6F2FC` | `6.49:1` / `5.71:1` | 正文 `>= 4.5:1` PASS |
| `ACCENT_DEEP` on `ACCENT_TINT` | `#0A5385` on `#E6F2FC` | `7.13:1` | 正文 `>= 4.5:1` PASS |
| `ON_ACCENT` on `ACCENT` / `ERR` | `#FFFFFF` on `#0C629B` / `#BE201D` | `6.49:1` / `6.15:1` | 按钮文字 `>= 4.5:1` PASS |
| `OK` on `SURFACE` / `OK_TINT` | `#13734B` on `#FFFFFF` / `#E6F6EE` | `5.86:1` / `5.24:1` | 语义文字 `>= 4.5:1` PASS |
| `WARN` on `SURFACE` / `WARN_TINT` | `#8C5200` on `#FFFFFF` / `#FEF4E2` | `6.32:1` / `5.80:1` | 语义文字 `>= 4.5:1` PASS |
| `ERR` on `SURFACE` / `ERR_TINT` | `#BE201D` on `#FFFFFF` / `#FCEBE9` | `6.15:1` / `5.33:1` | 语义文字 `>= 4.5:1` PASS |
| `CONSOLE_TEXT` on `CONSOLE_BG` | `#172538` on `#F1F5FA` | `14.12:1` | 等宽文本 `>= 4.5:1` PASS |
| `FOCUS_RING` on `SURFACE` | `#1A8CD8` on `#FFFFFF` | `3.63:1` | 图形/焦环 `>= 3.0:1` PASS |

## Typography

遵循系统无衬线字体优先（零外置字体包体积，天然适配中文 Noto Sans CJK 与拉丁字符光学尺寸与系统字体缩放），在控制台场景严格禁配衬线体与装饰斜体：

- **字号底线与梯级**：全站最小可见 UI 字号锁定 `13sp`（`TYPE_CAPTION` / `TYPE_CODE`），常规正文 `14sp`（`TYPE_BODY`），次级标题 `16sp`（`TYPE_H2`），KPI 数字 `18sp`（`TYPE_KPI`），页面主标题 `20sp`（`TYPE_H1`）。
- **等宽与表格数字（`tnum`）**：一切动态数值、百分比、计数、耗时、版本与中英混排指标必须开启 `fontFeatureSettings("tnum")`（`DesignSystem.tnum()`），防止遥测刷新时字符宽度抖动；命令片段、文件路径、日志输出使用 `Typeface.MONOSPACE` + `tnum`（`DesignSystem.mono()`）。
- **字重克制**：单屏仅使用 Regular (`400`) 与 Bold (`700`) 两档字重，通过字重与墨色层级（而非无限放大字号）拉开主次；大字体（最高 200% `fontScale`）下禁止固定行高裁切或强行截断数字与主动作。

```yaml
typography:
  headline-lg:
    fontFamily: sans-serif
    fontSize: 20px
    fontWeight: 700
    lineHeight: 28px
    letterSpacing: -0.015em
  kpi-md:
    fontFamily: sans-serif
    fontSize: 18px
    fontWeight: 700
    lineHeight: 24px
    fontFeature: '"tnum"'
  headline-md:
    fontFamily: sans-serif
    fontSize: 16px
    fontWeight: 700
    lineHeight: 24px
  body-md:
    fontFamily: sans-serif
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
  body-strong:
    fontFamily: sans-serif
    fontSize: 14px
    fontWeight: 700
    lineHeight: 20px
  code-sm:
    fontFamily: monospace
    fontSize: 13px
    fontWeight: 400
    lineHeight: 20px
    fontFeature: '"tnum"'
  label-sm:
    fontFamily: sans-serif
    fontSize: 13px
    fontWeight: 700
    lineHeight: 20px
    fontFeature: '"tnum"'
```

## Layout

采用单一 `4dp` 原子标尺 + `8dp` 布局节奏（`DesignSystem.SPACE_*`），结合 Material 3 窗口宽度断点（`COMPACT < 600dp`、`MEDIUM 600–839dp`、`EXPANDED >= 840dp`）与 24 列自适应网格（`DesignSystem.gridRow24` / `populateAdaptiveGrid`）：

- **对称页边距与最大宽度约束**：`COMPACT` `16dp`、`MEDIUM` `24dp`、`EXPANDED` `32dp`；表单/详情最大宽度 `840dp`（`MAX_WIDTH_FORM_DP`），总览仪表盘最大宽度 `1120dp`（`MAX_WIDTH_DASHBOARD_DP`），底部导航轨道居中限制 `640dp`（`BottomNavBar.NAV_MAX_WIDTH_DP`）。
- **两层容器上限（源自 `taste-skill/cards.md`）**：结构仅允许「页面画布 -> 卡片 -> 内容」，严禁三层嵌套盒子。列表项与重复行直接置于单卡内，用 `1dp` `HAIRLINE` 与垂直留白分隔。
- **触控与极端数据防崩（源自 `emilkowalski/break-ui`）**：所有主交互控件高度 `>= 48dp`（`TOUCH_MIN_DP` / `CONTROL_MD_DP`），紧凑次级芯片/分段 `>= 40dp` 且保证 `48dp` 最小宽度；窄屏单列塌陷零横向滚动，长文件路径/日志支持合理换行或中间截断，数字与计数永不截断。

```yaml
spacing:
  none: 0px
  hairline: 1px
  nudge: 2px
  xs: 4px
  sm: 8px
  md: 12px
  base: 16px
  lg: 24px
  xl: 32px
  touch-min: 48px
  control-sm: 40px
  control-md: 48px
  sm-bp:
    margin: 16px
    gutter: 16px
    card-padding: 16px
  md-bp:
    margin: 24px
    gutter: 16px
    card-padding: 16px
  lg-bp:
    margin: 32px
    gutter: 24px
    card-padding: 24px
```

## Elevation & Depth

层次依靠**色调分层 + `1dp` 轻细边框 + 克制微抬升（`2dp` elevation）**实现，而非厚重投影或毛玻璃叠加：

- **第 0 层（画布）**：`#F5F8FC`（`BG`），承接页面留白与区块标题。
- **第 1 层（卡片与导航栏）**：`#FFFFFF`（`SURFACE` / `NAV_BG`），配 `1dp` `HAIRLINE (#E1E9F4)` 边框与 `2dp`（`SPACE_05`）轻微阴影；卡片内次级分组不加新卡片，仅用 `HAIRLINE` 或 `SURFACE_ELEVATED (#EEF4FB)` 轻底区分。
- **第 2 层（瞬态浮层）**：Toast 反馈胶囊（`toastPill`）与二次确认对话框，高于主页面层级，关闭后立即移除/不可聚焦。

## Shapes

圆角收束为 4 级固定标尺（`DesignSystem.RADIUS_*`），并严格执行**同心圆角嵌套原则**（`r_inner = r_outer - padding`）：

- **`RADIUS_SM` (`4dp`)**：分段控件内部选中滑块（外框 `8dp` − 内距 `4dp` = `4dp`）。
- **`RADIUS_MD` (`8dp`)**：主/次/危险按钮、输入框、分段控件外轨道、浅色日志终端框。
- **`RADIUS_LG` (`12dp`)**：页面卡片、Hero 状态卡。
- **`RADIUS_FULL` (`999dp`)**：底部导航选中胶囊、筛选芯片、Toast 胶囊、状态指示圆点。

```yaml
rounded:
  sm: 4px
  md: 8px
  lg: 12px
  full: 999px
```

## Motion & Micro-interaction

动效规范融合 `emilkowalski/skills`（`emil-design-eng`、`improve-animations`、`apple-design`）的工程交互纪律，以及基于 `motiondivision/motion` 真实源码提炼的**原生 Android 临界阻尼适配**（零 JS 库依赖，全部映射到 `Motion.java` 与 `NodeEnergyBackdropView.java`）：

1. **频率门禁**：100+/日高频操作零动画；所有常规 UI 过渡严格控制在 `< 300ms`，退出略快于进入。
2. **曲线纪律**：**严禁 UI 使用 `ease-in` 与 `scale(0)`**。入场与退场统一强减速 `ease-out`（`cubic-bezier(0.23, 1, 0.32, 1)`，兼容现有 `Motion.DECEL = PathInterpolator(0.22f, 1f, 0.36f, 1f)`）；屏内平移/形态变化使用 `ease-in-out`（`cubic-bezier(0.77, 0, 0.175, 1)`）。
3. **临界阻尼原生映射（`motiondivision/motion` 原生适配）**：
   - `motion` 源码 `default-transitions.ts` 对 `scale` 采用临界阻尼（`stiffness=550, damping=2*sqrt(550)≈46.9`, `bounce=0`）消除过冲；EdgeNode 控制台的所有点击/切换/详情进出均保持**零过冲临界阻尼体感**，不给非手势按钮加弹跳。
   - 按压反馈在 `ACTION_DOWN` 即时缩至 `0.97f`（`100–160ms`），`ACTION_UP`/`ACTION_CANCEL` 无论中途是否禁用都必复位 `1.0f`。
4. **仅动画合成属性 + 必可打断**：只动画 `translationX/Y`、`scaleX/Y`、`alpha`（及 `ProgressBar.progress`），严禁动画 `width/height/padding/margin`；任何启动前先调用 `animate().cancel()` 从当前展示值续跑，绝不锁死用户输入。
5. **减动效、省电与离屏闭环**：实时检查 `Settings.Global.ANIMATOR_DURATION_SCALE == 0`（`Motion.isReducedMotion`）与 `PowerManager.isPowerSaveMode()`；离屏/隐藏/detach 立即 `cancel()` 复位；`NodeEnergyBackdropView` 仅在首次挂载或状态切换时运行单次有界脉冲（`1150ms`）后完全静置，严禁永久后台帧循环。

```yaml
motion:
  press-feedback:
    duration: 140ms
    delay: 0ms
    timingFunction: cubic-bezier(0.23, 1, 0.32, 1)
  state-change:
    duration: 160ms
    delay: 0ms
    timingFunction: cubic-bezier(0.23, 1, 0.32, 1)
  tab-switch:
    duration: 200ms
    delay: 0ms
    timingFunction: cubic-bezier(0.23, 1, 0.32, 1)
  surface-enter:
    duration: 230ms
    delay: 0ms
    timingFunction: cubic-bezier(0.23, 1, 0.32, 1)
  surface-exit:
    duration: 160ms
    delay: 0ms
    timingFunction: cubic-bezier(0.23, 1, 0.32, 1)
  on-screen-move:
    duration: 200ms
    delay: 0ms
    timingFunction: cubic-bezier(0.77, 0, 0.175, 1)
  hero-settle-once:
    duration: 1150ms
    delay: 0ms
    timingFunction: cubic-bezier(0.22, 1, 0.36, 1)
```

## Voice & Content Strategy

融合 `taste-copywriting` 与 EdgeNode 双语（中/英 `I18n.t`）工程原则：

- **语气与客观性**：简明、冷静、直陈事实；禁止感叹号堆砌、空洞营销词（如“极致/无缝/赋能”）与 AI 模板套话。
- **按钮与操作标签**：2–4 词动宾短语直指动作与对象（如“重启代理”、“清空搜索”、“打开配置”），禁用模糊的“确定/提交”；清晰分离「常用安全操作」与「高风险操作（必保留二次确认）」。
- **诚实状态与阻塞指引**：绝不凑绿灯、绝不假定操作成功；缺少 `/sdcard/Workstation/samples`、未配置 `notes_scope` 或缺少授权时，在前置摘要区写出精确路径与最小安全下一步，严禁擅自创建目录或将备份信息冒充真实恢复。
- **空态与筛选一致**：搜索/筛选无命中时明确说明当前筛选条件并提供一键清空/重置；显示计数必须与当前可见条目数实时一致。
- **数值与时间格式**：所有动态计数/百分比/耗时配 `tnum`；缺失或过期数据明确标为 `—` 或“待验证/过期”，绝不以 `0` 或假成功填充。

## Components

所有组件原子均对应 `DesignSystem.java`、`BottomNavBar.java`、`SegmentedControl.java` 与页面 View 实现，严格保持既有 `public` / package 签名向后兼容：

- **Buttons (`DesignSystem.btn`)**：`PRIMARY`（实心蓝绿 `ACCENT` + 白字，每屏/每区最多一个主操作）、`SECONDARY`（`SURFACE_ELEVATED` + `BORDER_SUBTLE`）、`TINTED`（`ACCENT_TINT` + `ACCENT`）、`DANGER`（实心 `ERR` + 白字，高风险动作必配二次确认）。最小高 `48dp`，最多两行换行不截断，挂 `Motion.attachPress`。
- **Cards (`DesignSystem.card` / `cardFlat`)**：`SURFACE` + `1dp HAIRLINE` + `RADIUS_LG (12dp)` + `2dp` 微阴影；不嵌套二层/三层边框卡片。
- **Inputs (`DesignSystem.input`)**：`BG` 底色 + `BORDER_SUBTLE`（聚焦切 `2dp FOCUS_RING`）+ `RADIUS_MD (8dp)` + `48dp` 最小高；搜索框配一键清除按钮，周期遥测刷新期间严禁重建输入控件或丢失光标/焦点/滚动位。
- **Chips & Filter Bar (`DesignSystem.chip`)**：`RADIUS_FULL`，高 `>= 40dp`、宽 `>= 48dp`，与搜索框联动更新计数。
- **Segmented Control (`SegmentedControl`)**：外轨道 `SURFACE_ELEVATED` + `RADIUS_MD (8dp)` + `4dp` 内距，内滑块 `SURFACE` + `RADIUS_SM (4dp)` 同心嵌套，平滑 `Motion.glidePill` 切换。
- **Bottom Navigation (`BottomNavBar`)**：3 等分对称布局（遥测 / 服务 / 调度），`NAV_BG` + 顶部 `1dp HAIRLINE`，选中态 `ACCENT_TINT` 胶囊 + `ACCENT` 图标 + `ACCENT_DEEP` 粗体标签，服务异常徽标点仅在真实告警时显示。
- **Status Readouts (`DesignSystem.statusPill`)**：无边框克制排版态读数（`tnum` + 语义墨色），把边框形状留给可交互控件；仅瞬态提示使用 `toastPill`。

```yaml
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    typography: "{typography.body-strong}"
    rounded: "{rounded.md}"
    padding: "{spacing.base}"
    height: "{spacing.control-md}"
  button-secondary:
    backgroundColor: "{colors.surface-elevated}"
    textColor: "{colors.on-surface}"
    typography: "{typography.body-strong}"
    rounded: "{rounded.md}"
    padding: "{spacing.base}"
    height: "{spacing.control-md}"
  button-tinted:
    backgroundColor: "{colors.primary-tint}"
    textColor: "{colors.primary}"
    typography: "{typography.body-strong}"
    rounded: "{rounded.md}"
    padding: "{spacing.base}"
    height: "{spacing.control-md}"
  button-danger:
    backgroundColor: "{colors.error}"
    textColor: "{colors.on-primary}"
    typography: "{typography.body-strong}"
    rounded: "{rounded.md}"
    padding: "{spacing.base}"
    height: "{spacing.control-md}"
  card-default:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.on-surface}"
    rounded: "{rounded.lg}"
    padding: "{spacing.base}"
  input-field:
    backgroundColor: "{colors.neutral}"
    textColor: "{colors.on-surface}"
    typography: "{typography.body-md}"
    rounded: "{rounded.md}"
    padding: "{spacing.md}"
    height: "{spacing.control-md}"
  chip-filter:
    backgroundColor: "{colors.surface-elevated}"
    textColor: "{colors.secondary}"
    typography: "{typography.label-sm}"
    rounded: "{rounded.full}"
    padding: "{spacing.md}"
    height: "{spacing.control-sm}"
  console-box:
    backgroundColor: "{colors.console-bg}"
    textColor: "{colors.console-text}"
    typography: "{typography.code-sm}"
    rounded: "{rounded.md}"
    padding: "{spacing.md}"
```

## Do's and Don'ts

- **Do** 保持明亮清透中性浅色画布与单一蓝绿主强调色，所有正文 `>= 4.5:1`、焦点环与必要图形 `>= 3:1`。
- **Do** 坚守“最多两层容器”，用留白与 `1dp HAIRLINE` 替代多余嵌套边框和静态状态胶囊。
- **Do** 为每个可点击按钮提供 `ACTION_DOWN` 即时 `scale(0.97)` 按压反馈，并保证任何过渡动画可打断、遵循减动效与省电模式。
- **Do** 在列表、搜索、表单与长详情页中保证刷新不丢输入/光标/滚动位，并在极端长文本、200% 大字体、中英双语和空结果场景下维持可恢复交互。
- **Don't** 使用 AI 紫/蓝霓虹发光、纯黑 `#000000`、三层套卡、装饰性 emoji、ALL-CAPS kicker、`01/02` 编号或虚构性能指标。
- **Don't** 在 UI 动效中使用 `ease-in`、`scale(0)`、触发布局重算的 `width/height/padding` 动画或永不停止的后台帧循环。
- **Don't** 引入任何第三方 UI AAR、JS/npm 运行库或未审查的自动执行 hook 脚本；不削弱任何二次确认、权限降级与隐私脱敏门禁。

## Iconography

基于 `taste-skill`（`subskills/brand-mark/SKILL.md`、`references/icons.md`、`references/craft.md`）与 Android Adaptive Icon 规范：

- **启动图标（Adaptive Icon）**：
  - `108dp × 108dp` 全画布，核心前景严格居中在 `66dp` 安全圆内，兼容圆形 / Squircle / 圆角矩形 / 方形系统遮罩。
  - 原创蓝绿深浅实底 + 有呼吸感负空间的折线 E / 互联节点几何标记，构图对称，**剪影优先**（填纯黑仍一眼可辨，1–3 条几何路径，去掉小尺寸会糊成噪点的细点）；严禁纯文字字标，严禁“方框套圆角方框”。
  - 兼容 `minSdk 31` / `targetSdk 36`：API 31–32 提供 `background + foreground`，API 33+ 提供真正的单色剪影 `monochrome` 层以支持 Material You Themed Icons。
  - 保留独立的 Quick Settings Tile 图标（`res/drawable/ic_nav_control.xml`），保持兼容不产生旧引用断链。
- **界面线性图标**：统一单色（选中态 `ACCENT`，非选中态 `TEXT_TERTIARY`），统一 `24dp` 视口与 `1.75–2dp` 圆角线宽；禁止给列表/入口逐项配多色彩虹底块。

## Upstream Design Sources & Mapping

本规范与工作区技能均基于 **2026-12-31** 只读浅克隆至临时审计目录（`S\skills\`）的四个真实 GitHub 仓库逐项核验（严禁盲跑安装脚本、严禁 npm/pip 安装、严禁上传代码、严禁修改全局技能目录）：

| # | 上游仓库 | 核验 Commit SHA | 许可证 | 仓库性质与安全审计结论 | 落地到 EdgeNode 的方式 |
| --- | --- | --- | --- | --- | --- |
| 1 | `https://github.com/google-labs-code/stitch-skills` | `5f0a59a4b58fd4e1eac60b95447bfb8005412902` | Apache-2.0 | 官方 Agent Skills 集合（16 个技能）。本机全局已装 `stitch::extract-design-md` 与 `enhance-prompt`（**不覆写不碰全局**）；排除 React/Vite/Remotion/代码上传类技能；纯 Markdown 的 `taste-design` 与 `design-md` 通过安全审计（零脚本/零 hook）。 | 工作区原版安装 `taste-design`、`design-md`（含各自参考文件与 Apache-2.0 `LICENSE`）；其色彩克制、防 AI 模板化与 `DESIGN.md` 规范映射到本文全章。 |
| 2 | `https://github.com/motiondivision/motion` | `4a149e2eb8cefef2336191655e98ad809673872d` | MIT | **Web/JS/React/Vue 动画代码库**（非 UI 设计 Agent Skill；仓内 `.agents/skills/{fix,improve}` 仅为该库自身修 PR/代码审查工具）。**严禁安装 JS/TS/npm 运行库**。 | 诚实区分为 **原生适配**：基于真实源码 `packages/motion-dom/src/animation/generators/spring.ts` 与 `default-transitions.ts` 编写纯 Markdown 技能 `motion-android-native`（附 MIT `LICENSE`），把临界阻尼与减动效规则映射至 `Motion.java` / `NodeEnergyBackdropView.java`。 |
| 3 | `https://github.com/Leonxlnx/taste-skill` | `033b4aa63209158a6a8dd90c8a20bc2e782efbca` | MIT | 主技能 `skills/taste-skill/SKILL.md` 含自动执行 `hooks.Stop` Shell 命令（`gate.mjs`）及 218 MB Node 22 / Chromium 网页脚本资产——**安全审计拒绝安装其 `hooks.Stop` 与网页脚本**。纯 Markdown 的 `taste-copywriting`（30 行，零脚本零 hook）直接通过审计。 | 工作区原版安装 `taste-copywriting`（含 MIT `LICENSE`）；另以 **Hook-Free 原生适配** 方式从 `cards.md`、`craft.md`、`icons.md`、`subskills/brand-mark/SKILL.md` 提炼纯文本技能 `taste-android-craft`（零 hook、零脚本，附 MIT `LICENSE`），映射至两层容器、同心圆角、剪影图标与任务先行文案规范。 |
| 4 | `https://github.com/emilkowalski/skills` | `3ee2f065beba5b627beba0217d79d17b9c2a8423` | MIT | 纯 Markdown 设计工程技能集合（17 个技能），内置提示注入防护（明确代码库内容仅作数据），零 hook、零可执行脚本。精选与原生 Android UI 强相关的 4 个技能通过全量内容审计。 | 工作区原版安装 `emil-design-eng`、`improve-animations`、`apple-design`、`break-ui`（含全部同目录参考 `.md` 与 MIT `LICENSE`），映射至频率门禁、`<300ms` 时序、禁 `ease-in`/`scale(0)`、可打断性与极端数据韧性。 |

## Workspace Skill Installation, Verification & Uninstall

### 1. 三家工具工作区发现路径与最小去重架构

按用户偏好（“装开源 skill 时 Claude、Codex、Antigravity 三家一起装，默认装工作区”）及本仓库既有约定（原已存在 `design-principles`、`project-goals` 两项）：

- **Claude Code**：读取工作区实体目录 `P\.claude\skills\<skill>\SKILL.md`。
- **Codex**：读取工作区 `P\.agents\skills\<skill>\SKILL.md`。
- **Antigravity**：依据内置 `agy-customizations/SKILL.md`（L41–54、L94–98），工作区技能自动发现路径即为 `P\.agents\skills\<skill>\SKILL.md`（并通过解析后真实路径自动去重）；`~/.gemini/config/skills/` 为机器全局路径，本次按约束**完全不触碰**，且不创建非标准冗余的 `P\.gemini\skills`。
- **最小去重方式**：9 个新增设计技能实体文件统一存放于 `P\.claude\skills\<skill>\`，并在 `P\.agents\skills\<skill>` 建立同名 **NTFS Directory Junction** 指向前者（与本仓原有的 `design-principles`、`project-goals` 完全一致），实现单份源文件同时覆盖 Claude Code、Codex、Antigravity 三家工作区发现，零内容重复与零全局污染。

### 2. 已安装工作区设计技能清单（共 9 项新增，保留原有 2 项不动）

| 技能名（目录 & `name`） | 来源与模式 | 许可证 | Claude 实体路径（相对 `P`） | Codex & Antigravity 链接路径（相对 `P`） |
| --- | --- | --- | --- | --- |
| `taste-design` | `stitch-skills@5f0a59a4`（原版） | Apache-2.0 | `.claude/skills/taste-design/` | `.agents/skills/taste-design` (Junction) |
| `design-md` | `stitch-skills@5f0a59a4`（原版） | Apache-2.0 | `.claude/skills/design-md/` | `.agents/skills/design-md` (Junction) |
| `taste-copywriting` | `taste-skill@033b4aa6`（原版） | MIT | `.claude/skills/taste-copywriting/` | `.agents/skills/taste-copywriting` (Junction) |
| `taste-android-craft` | `taste-skill@033b4aa6`（**原生适配 / Hook-Free**） | MIT | `.claude/skills/taste-android-craft/` | `.agents/skills/taste-android-craft` (Junction) |
| `emil-design-eng` | `emilkowalski/skills@3ee2f065`（原版） | MIT | `.claude/skills/emil-design-eng/` | `.agents/skills/emil-design-eng` (Junction) |
| `improve-animations` | `emilkowalski/skills@3ee2f065`（原版） | MIT | `.claude/skills/improve-animations/` | `.agents/skills/improve-animations` (Junction) |
| `apple-design` | `emilkowalski/skills@3ee2f065`（原版） | MIT | `.claude/skills/apple-design/` | `.agents/skills/apple-design` (Junction) |
| `break-ui` | `emilkowalski/skills@3ee2f065`（原版） | MIT | `.claude/skills/break-ui/` | `.agents/skills/break-ui` (Junction) |
| `motion-android-native` | `motion@4a149e2e`（**原生适配 / 非 JS 库**） | MIT | `.claude/skills/motion-android-native/` | `.agents/skills/motion-android-native` (Junction) |

> 原有项目技能 `design-principles` 与 `project-goals` 以及用户全局目录（`~/.agents/skills`、`~/.claude/skills`、`~/.gemini/config/skills`）均**零修改、零覆写**。

### 3. 静态发现校验与热加载边界说明

- **静态文件发现校验**（落盘后以脚本验证）：
  1. 9 项技能在 `.claude/skills/<name>/SKILL.md` 与 `.agents/skills/<name>/SKILL.md` 均可静态读取，且 `.agents/skills/<name>` 均为指向 `.claude/skills/<name>` 的有效 NTFS Junction；
  2. 所有 `SKILL.md` YAML frontmatter 合法，包含非空 `name`（与目录名一致）与 `description`，且均随附完整 `LICENSE`；
  3. 全部 Markdown 内部相对链接逐条解析存在（零断链）；
  4. 9 项 `name` 与项目原有技能及用户全局目录零同名冲突；
  5. 零 `hooks.Stop` 自动执行命令、零可执行脚本、零 `.js`/`.ts`/`package.json`/`node_modules` 污染；
  6. 本文 `DESIGN.md` YAML frontmatter 与内嵌 YAML 块无重复顶级键、无重复 `##` 标题、全部 `{path.to.token}` 引用均可解析。
- **静态发现 vs 当前会话热加载（重要区分）**：
  - 上述校验证明的是**静态文件系统发现结构合规**（任何在 `P` 目录下新启动的 Claude Code、Codex 或 Antigravity 会话均会自动扫描并列出这 9 个工作区技能）。
  - **已启动的当前会话不会自动热重载**会话开始前已经固化的可用技能索引；如需在当前工具中通过自动触发列表直接调用新装技能，请以 `P` 为工作目录开启新会话（或手动重载技能索引）。

### 4. 一键卸载方法（PowerShell 5.1，安全保留原有项目技能）

以下卸载命令仅移除本次新增的 9 个工作区 Junction 与实体目录，不触碰 `design-principles`、`project-goals` 或用户全局目录；卸载后同样需重启会话以刷新已缓存的技能列表：

```powershell
$P = (Get-Location).Path
$names = @(
  'taste-design', 'design-md', 'taste-copywriting', 'taste-android-craft',
  'emil-design-eng', 'improve-animations', 'apple-design', 'break-ui',
  'motion-android-native'
)
foreach ($n in $names) {
  $link = Join-Path $P (".agents\skills\$n")
  if (Test-Path -LiteralPath $link) { cmd /c rmdir "$link" }
  $dir = Join-Path $P (".claude\skills\$n")
  if (Test-Path -LiteralPath $dir) { Remove-Item -LiteralPath $dir -Recurse -Force }
}
```

如需连同本规范文档一并移除，可再删除项目根目录下的 `DESIGN.md`。
