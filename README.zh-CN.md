# EdgeNode

**当前包版本字段：`v4.9.1`（`versionCode=22`）· `v4.9.2` 开发候选验收进行中（暂未正式发布）**

已有专用环境（`LEGACY_OP12`）的本地脚本与验收台账独立存放于本机（不纳入公开仓库）；本仓设计系统规范与已审计工作区设计技能见 [DESIGN.md](DESIGN.md)。

简体中文 | [English](README.md)

**EdgeNode** 是一款轻量（约 1.2 MB）、零第三方依赖的原生 Android ARM64 边缘工作站控制台与部署引擎，支持三种相互隔离的运行栈，并执行默认隐私脱敏与 fail-closed 安全边界。

## 三种运行栈与能力边界

| 运行栈 | 目录与提权模式 | 支持能力 | 明确限制与互斥保护 |
|---|---|---|---|
| **`LEGACY_OP12`（专用栈）** | `/data/adb/ap`（Root） | 既有 OnePlus 12 专用脚本栈、私有挂载命名空间（`private_holder`）Debian、工作流队列（W01–W04）与耐久观测 | 检测到专用栈时，通用部署与通用清理一律拒绝执行；宿主直接挂卸入口受控 |
| **`EDGENODE`（通用 Root 栈）** | `/data/adb/edgenode`（APatch / KernelSU / Magisk） | 按需私有命名空间 Debian 13 ARM64（`exec`/`enter`/`sshd-run`）、仅公钥受管 OpenSSH（`:8022`）、Syncthing（`127.0.0.1:8384`）、Tailscale 文件网关（`:8088`）、本地只读遥测（`127.0.0.1:18081`）、温控限充与自适应调度 | 通用栈禁用宿主手工 `mount`/`umount`，每次命令与 `sshd` 在独立 `unshare -m --propagation private` 空间执行；`provision` 阶段安装 OpenSSH 前对既有 `/usr/sbin/policy-rc.d` 实行 fail-closed 保护 |
| **`SHIZUKU_SHELL`（免 Root 栈）** | `/data/local/tmp/edgenode`（Shizuku v13 / ADB `uid=2000`） | 尝试调整 Android 12+ 幽灵进程限制（`max_phantom_processes=2147483647`，受 ROM 权限影响、不保证全部生效）、本地只读遥测（`127.0.0.1:18081`）、Syncthing、文件网关与软件高温降载守护（`edgenode_soft_guard`） | **不支持** Debian chroot、受管 OpenSSH、硬件限充与 Root 调度；当非 Root SELinux 限制读取 `/proc/net/tcp*` 或 `fd` 时，按明确告警降级为已核验 PID + 监听检查 |

> **跨设备实测边界声明**：通用 `EDGENODE` / `SHIZUKU_SHELL` 运行栈的进程身份校验（`edgenode_lib.sh`）、按需隔离 Debian、安全清理、服务检索与详情分区逻辑目前已完成本地 JDK 17 单元测试（100/100）与合成/模拟回归（`test/test_universal_scripts.py` 63/63 + 部署模拟 10/10），**尚未在全新非专用机型上完成完整实机部署验收**。

## 核心架构与安全特性

- **内置核心资产（`assets/bootstrap/`）**
  - 内置静态编译 `busybox-arm64`（带 SHA-256 清单校验）与 **15 个去重通用脚本**（Root 栈安装 12 个、Shizuku 栈安装 4 个，共用 `edgenode_lib.sh`）。
  - `extractAssetsTo` 对目标根目录、`.managed`、`bin` 及逐个脚本执行非符号链接门禁，任一文件复制或赋权失败即刻中止。
  - 离线归档需附同名追加 `.sha256` 的校验文件（首列为 64 位小写十六进制），请从可信来源独立核对摘要。
- **Fail-Closed 进程身份与安全清理**
  - 所有通用托管服务与守护统一经 `edgenode_lib.sh` 校验非链接 `.pid`/`.meta`、`PID`、启动 `TICKS`、`UID`、`MATCH`，并仅对具备监听端口的服务核验套接字 inode 归属（受管 `sshd` 另验 `ROOTFS` 与非 PID 1 的 `mnt` 命名空间）；`TERM` 前复验，进程未退出不删元数据。
  - 安全卸载（`CleanupPlan`）校验用户归属、目录标记与专用栈互斥，先停守护与服务，核对挂载与进程引用并改名复验后再移除运行目录，严格保留 `/sdcard/Workstation` 用户数据。
- **默认隐私脱敏**
  - 遥测、服务摘要、诊断快照与剪贴板默认不暴露具体硬件代号、设备序列号、裸 Tailscale IP 与 Syncthing 设备 ID；敏感命令不写入收藏夹并对自定义标签脱敏。
- **明亮 Google AI 风格界面与节能动效**
  - 3 标签（`遥测` / `服务` / `调度`）+ 服务详情工作台，支持中英双语切换与快捷磁贴（`EdgeNodeTileService`）。
  - 浅色通透配色、自适应 + Android 13+ 真单色主题图标（`mipmap-anydpi-v26` / `v33`）与背景能量微粒（`NodeEnergyBackdropView`）已通过静态对比度审计（正文 ≥5.24:1、必要图形/焦环 ≥3.03:1）及省电/减少动效/窄屏/大字号静态门禁，设计令牌与来源见 [DESIGN.md](DESIGN.md)。
  - 服务页新增 10 项服务本地检索、状态组合过滤与刷新保态（`ServiceFilter`）；详情页前置状态/阻塞/下一步摘要，提供分段跳转与原地展开（`DetailSectionPlanner`），并对 W01–W04 缺样本/缺范围场景提供仅剪贴板复制的安全准备指令。

## 零 Gradle 构建与验证（JDK 17 + Android SDK 36）

环境要求：**JDK 17+** 与 **Android SDK 36**（`build-tools;36.0.0`、`platforms;android-36`）；保留原有发布签名密钥库时请务必使用 `-RequireExistingKeystore`。

```powershell
# 1. 运行 JDK 17 单元测试（-Xlint:all -Werror）
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -TestOnly

# 2. 使用既有原签名密钥构建 APK（仅构建，不自动装机）
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -RequireExistingKeystore

# 3. 通用脚本与共享库本地合成回归（需 Python 3 与 Git Bash）
python .\test\test_universal_scripts.py

# 4. 仅在明确授权后安装到主用户 0（兼容双开/Island）
# adb install -r --user 0 .\build\edgenode-console.apk
```

## 开源协议

[MIT](LICENSE)
