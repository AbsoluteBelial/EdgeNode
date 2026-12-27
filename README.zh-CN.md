# EdgeNode

简体中文 | [English](README.md)

**EdgeNode** 是一款极致轻量（约 1 MB）、零第三方依赖的原生 Android ARM64 边缘工作站控制台与**全新手机一键部署引擎**，同时支持 **Root（APatch / KernelSU / Magisk）** 与 **免 Root Shizuku / ADB 提权模式（`uid=2000`）**。

- **Shizuku 免 Root 提权模式（`v4.1+`）**：零 AAR 依赖原生 Shizuku v13 Binder IPC（`ShizukuBridge` + `EdgeShizukuProvider`），独立 `/data/local/tmp/edgenode` 运行栈（`SHIZUKU_SHELL`），部署自动解除 Android 12+ 幽灵进程查杀限制（`max_phantom_processes=2147483647`），内置软件级高温降载守护（`edgenode_soft_guard`：`>=43.5°C` 自动挂起 `ffmpeg`/`syncthing` 并推送系统通知，`<=40.0°C` 自动恢复）。

在任意已 Root 的 ARM64 Android 手机（Android 12–16）上安装单个 APK 并授予 Root，即可一键自动探测硬件并部署完整的本地 Linux、分布式同步、私有文件网关、温控旁路与自适应性能调度栈。

## 核心特性

- **全新手机一键开箱部署 (`DeployWizardView` + `ProvisioningEngine`)**
  - APK 直接内置静态编译 `busybox-arm64` 与 11 个跨机型通用脚本（`assets/bootstrap/`），离线秒装核心栈。
  - **硬件拓扑自动探测 (`edgenode_hwprobe`)**：自动扫描 CPU `cpufreq/policy*` 集群与合法频点、Adreno/Mali GPU 节点、壳温传感器及多厂商 80% 充电旁路节点，生成 `/data/adb/edgenode/etc/hardware.env`；无旁路节点机型自动优雅降级为 `43.5°C` 软限频保护。
  - **8 步幂等流水线**：释放核心工具 -> 硬件探测 -> 初始化 `/sdcard/Workstation` 与 USB 纯充电锁 -> 启动本地只读遥测桥接 (`127.0.0.1:18081`) -> 启动温控与调度守护 -> 自动拉取并校验 **Syncthing ARM64** 与 **Debian 13 ARM64**（支持清华/中科大国内镜像、官方源与本地 `.tar.xz` 离线导入）-> 配置仅公钥认证的 **OpenSSH (`:8022`)** -> 写入 `/data/adb/service.d/edgenode_autostart.sh` 通用开机自启。
  - **安全卸载**：二段确认清理 `/data/adb/edgenode`，严格保留 `/sdcard/Workstation` 用户数据。
- **高效率极简交互与 120Hz 动效**
  - 3 标签结构（`遥测` / `服务` / `调度`）+ Master-Detail 专属服务工作台，支持顶栏/控制页即时 **中英双语切换**。
  - Material 3 硬件加速动效（Shared-Axis X/Z、底部滑块胶囊、进度条平滑插值）、零堆分配热力学曲线 (`SparklineView`)、ViewHolder 零重建服务列表、系统**下拉通知栏快捷开关磁贴 (`EdgeNodeTileService`)**。
- **实用运维工具集**
  - **Debian 快捷实验台**：6 项一键巡检预设、自定义片段收藏夹（单击运行、长按删除）、最近命令历史与超时自动终止保护。
  - **节点全面体检**、**按 CPU 排序的 Top 进程与监听端口**、以及无需 Root 即可执行的**一键复制诊断快照**。
  - 核心守护彻底去 Termux 化；若检测到已安装 Termux 则动态识别 UID 协同 MediaCodec 硬件视频转码。

## 托管服务一览

| 分组 | 服务模块 |
|---|---|
| **核心运行时** | Debian 13 ARM64 容器引擎、OpenSSH 安全终端 (`:8022`)、无线桌面串流引擎 (`scrcpy`) |
| **数据与媒体管线** | Syncthing 分布式同步 (`:8384` / `:22000`)、Obsidian 知识库节点、Tailscale 内网文件网关 (`:8088`)、MediaCodec 硬件转码 |
| **系统治理与预留** | 自适应性能调度器（30s 租约感知）、温控与 80% 旁路守护 (`43.5°C` 软限频)、端侧推理预留槽位 (`:8080`) |

## 零 Gradle 构建（纯 JDK 17 + Android SDK）

环境要求：**JDK 17+**（`JAVA_HOME`）与 **Android SDK 36**（`ANDROID_HOME`，含 `build-tools;36.0.0` 与 `platforms;android-36`）。

```powershell
# 运行 JDK 17 单元测试（19 项测试，-Xlint:all -Werror）
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -TestOnly

# 编译、签名、安装（--user 0 兼容双开/Island）并启动
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -Install -Launch
```

## 开源协议

[MIT](LICENSE)
