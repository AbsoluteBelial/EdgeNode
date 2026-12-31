---
name: motion-android-native
description: >-
  Native Android View (Java 17, zero third-party libraries) motion adaptation distilled from
  motiondivision/motion spring physics and default transitions. Use when designing, tuning, or
  reviewing Android ValueAnimator, ViewPropertyAnimator, PathInterpolator, tab/detail transitions,
  press feedback, reduced-motion, or power-save motion gates in EdgeNode.
license: MIT
metadata:
  adaptation: native-android-view
  upstream_repo: https://github.com/motiondivision/motion
  upstream_commit: 4a149e2eb8cefef2336191655e98ad809673872d
  upstream_type: web-js-animation-library-not-agent-skill
  upstream_sources:
    - packages/motion-dom/src/animation/generators/spring.ts
    - packages/motion-dom/src/animation/utils/default-transitions.ts
---

# Motion — 原生 Android View 动效适配（Native Adaptation）

> **来源声明（诚实区分）**：上游仓库 `motiondivision/motion`（commit `4a149e2eb8cefef2336191655e98ad809673872d`，MIT，见同目录 [LICENSE](LICENSE)）是面向 JavaScript / React / Vue 的 Web 动画运行库，**不是**可直接安装的 Agent Skill（其仓库内 `.agents/skills/{fix,improve}` 仅为该库自身修 PR 与代码巡检工具）。本工作区**未安装**任何 JS/TS/npm 运行库；本 Skill 为基于其真实源码提炼的 **EdgeNode 原生 Android View（JDK 17 零依赖）动效适配规范**。

## 1. 上游源码核心物理参数（真实核验）

源自 `motion/packages/motion-dom/src/animation/generators/spring.ts` 与 `animation/utils/default-transitions.ts`：

| 上游预设 / 规则 | 源码真实数值 | 物理含义 | EdgeNode 原生 Android 映射 |
| --- | --- | --- | --- |
| `criticallyDampedSpring`（`scale` 默认） | `stiffness: 550`, `damping: 2*sqrt(550) ≈ 46.9`（向 0 收敛）或 `30`, `restSpeed: 10` | 临界阻尼（`bounce = 0`, `dampingRatio = 1.0`），快速到位且**零过冲** | 常规按钮按压、详情进出、滑块平移默认零过冲；使用 `PathInterpolator(0.23f, 1f, 0.32f, 1f)` 或既有 `Motion.DECEL (0.22f, 1f, 0.36f, 1f)` |
| `underDampedSpring`（`transform` 位移默认） | `stiffness: 500`, `damping: 25`, `restSpeed: 10` | 轻欠阻尼，带轻微弹性回弹（`dampingRatio ≈ 0.56`） | **工程控制台克制收紧**：仅手势/拖拽释放允许微欠阻尼（`bounce 0.1–0.2`，对应 `dampingRatio 0.8–0.9`）；非手势控件禁止回弹 |
| `bounceToDampingRatio` | `bounce >= 0 ? max(1 - bounce, 0.05) : 1 / max(1 + bounce, 0.05)` | 用直觉化 `bounce`（0 = 临界阻尼）替代原始三元组 | 优先按“是否由手势动量触发”选 `bounce = 0`（静态点击）或 `0.1–0.2`（拖拽释放） |
| `ease`（非 transform 默认缓动） | `ease: [0.25, 0.1, 0.35, 1]`, `duration: 0.3s` | 略浅于浏览器默认的平滑减速曲线 | 颜色/不透明度/进度条等非位移变化：`140–230ms` + 强 `ease-out` |
| 休止阈值（Rest thresholds） | `restDeltaDefault: 0.5`, `restSpeedDefault: 2`, `maxDuration: 10.0s` | 避免无限拖尾帧循环，到达阈值立即收敛静止 | 任何 `ValueAnimator` 必须有界时长并在 `onAnimationEnd` / `cancel` 时精准落到目标值 |

## 2. EdgeNode 原生 Java 17 落地方案（零依赖约束）

EdgeNode 保持零第三方 AAR（无 `androidx.dynamicanimation`、无 Lottie、无 JS 运行时），全部使用 Android Framework 原生 API（`ViewPropertyAnimator`、`ObjectAnimator`、`ValueAnimator`、`PathInterpolator`）：

1. **属性白名单（GPU 合成层优先）**
   - 只动画 `translationX`、`translationY`、`scaleX`、`scaleY`、`alpha`（及 `ProgressBar.progress` 整数属性）。
   - 严禁在逐帧动画中修改 `width`、`height`、`padding`、`margin` 或触发 `requestLayout()`。
   - 长位移过渡可短暂启用 `View.LAYER_TYPE_HARDWARE`，并在 `withEndAction` 与取消路径中**必还原** `View.LAYER_TYPE_NONE`。
2. **时序预算（克制工程风）**
   - 按钮按压反馈（`Motion.attachPress`）：`ACTION_DOWN` 即时缩至 `0.97f`（`100–160ms`），`ACTION_UP` / `ACTION_CANCEL` 无论控件是否中途被禁用都必恢复至 `1.0f`。
   - Tab / 分段滑块（`switchTab` / `glidePill`）：`140–200ms`，强 `ease-out`。
   - 详情页进出（`pushDetail` / `popDetail`）：进 `200–230ms`，出 `140–160ms`（退出快于进入），同路径进出（右进右出），底层壳层仅轻缩至 `0.985f`（严禁 `scale(0)`）。
   - Toast 浮层（`showToastPill` / `hideToastPill`）：底进底出，`200ms` 进 / `160ms` 出。
   - 能量背景微粒（`NodeEnergyBackdropView`）：仅在首次 attach 或状态切换时跑单次有界收敛脉冲（`<= 1150ms`），完成后完全静置为静态构图；**严禁永久后台帧循环**。
3. **可打断性（Interruptibility）**
   - 每次启动新过渡前必须先调用 `view.animate().cancel()`（或取消旧 `ValueAnimator`/`ObjectAnimator`），直接从当前屏幕展示值（presentation value）向新目标平滑续跑，绝不硬重置到起点造成闪跳。
   - 严禁在过渡动画期间锁定用户输入。
4. **减少动效、省电与生命周期门禁（必随动画一同交付）**
   - `Motion.isReducedMotion(ctx)`：读取 `Settings.Global.ANIMATOR_DURATION_SCALE == 0f`。
   - 省电模式：`PowerManager.isPowerSaveMode()`。
   - 离屏/隐藏/销毁：在 `onDetachedFromWindow`、`onVisibilityChanged(!= VISIBLE)`、`onWindowVisibilityChanged(!= VISIBLE)` 立即 `cancel()` 并将进度/变换归位到最终静态态。
   - 减少动效触发时直接直达目标态（保留颜色/文字等语义反馈，消除位移与缩放眩晕）。

## 3. 审查红线（Never Ship）

- 禁止引入 `motion` / `framer-motion` npm 包或 WebView 模拟动画。
- 禁止在 UI 入场或退场使用 `ease-in`（起手延迟）或 `scale(0)`。
- 禁止未调用 `cancel()` 叠加多个并行动画器或遗留未释放的 `LAYER_TYPE_HARDWARE`。
- 禁止在 `onDraw` 中分配对象或启动无限循环 `ValueAnimator.INFINITE`。
