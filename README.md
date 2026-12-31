# EdgeNode

**v4.9.1** (`versionCode=22`) · Existing dedicated runtime (`LEGACY_OP12`) stays isolated from generic provisioning and removal. Offline archives require an adjacent `.sha256` file with an independently verified lowercase checksum. Design tokens & native skill mapping live in [DESIGN.md](DESIGN.md).

[简体中文](README.zh-CN.md) | English

**EdgeNode** is a lightweight (~1 MB), zero-dependency native Android ARM64 edge workstation console and **one-tap service provisioner** supporting both **Root (APatch / KernelSU / Magisk)** and **Non-Root Shizuku / ADB (`uid=2000`)**.

- **Shizuku Non-Root Mode (`v4.1+`)**: Zero-dependency native Shizuku v13 Binder IPC (`ShizukuBridge` + `EdgeShizukuProvider`), dedicated `/data/local/tmp/edgenode` shell stack (`SHIZUKU_SHELL`), automatic Android 12+ Phantom Process Killer bypass (`max_phantom_processes=2147483647`), and software thermal load-shedding guard (`edgenode_soft_guard`: auto-pauses heavy `ffmpeg`/`syncthing` workloads at `>=43.5°C` and resumes `<=40.0°C`).

Install one APK on any rooted ARM64 Android phone (Android 12–16), grant Root, and deploy a full self-hosted Linux + sync + media + thermal-guarded edge workstation in one tap.

## Key Capabilities

- **One-Tap Fresh-Device Provisioning (`DeployWizardView` + `ProvisioningEngine`)**
  - Bundles a static `busybox-arm64` binary and 15 cross-device POSIX scripts directly inside the APK (`assets/bootstrap/`).
  - **Hardware Auto-Discovery (`edgenode_hwprobe`)**: Automatically scans CPU `cpufreq/policy*` clusters, Adreno/Mali GPU devfreq, skin/shell thermal sensors, and OEM 80% charge limit nodes into `/data/adb/edgenode/etc/hardware.env`.
  - **8-Step Idempotent Pipeline**: Extracts core runtime, probes hardware, initializes `/sdcard/Workstation`, launches loopback telemetry (`127.0.0.1:18081`), starts thermal & adaptive profile daemons, downloads & SHA-256 verifies **Syncthing ARM64** and **Debian 13 (`trixie`) ARM64** (supporting China mirrors, official upstream, or local offline `.tar.xz`), configures pubkey-only **OpenSSH (`:8022`)**, and installs a universal `/data/adb/service.d/edgenode_autostart.sh` boot hook.
  - **Safe Clean Uninstall**: 2-tap removal of `/data/adb/edgenode` while preserving `/sdcard/Workstation` user files.
- **Zero-Clutter Engineering UI & 120Hz Motion**
  - 3 symmetrical tabs (**Telemetry** / **Services** / **Control**) + Master-Detail per-service workspaces.
  - Adaptive launcher icon (API 31–32) + true silhouette monochrome icon (API 33+ Themed Icons), 10-service local search & filter (`ServiceFilter`), sectioned service detail & workflow blocker guidance (`DetailSectionPlanner`), and native Android **Quick Settings Tile** (`EdgeNodeTileService`).
- **Interactive Ops & Diagnostics**
  - Built-in **Debian Interactive Lab** (6 presets, persistent pinned command snippets, command history, Base64-safe custom runner with automatic timeout protection).
  - **Node Doctor**, **CPU-sorted Top & Listening Ports**, and 1-tap **Diagnostics Snapshot** clipboard export (`DiagnosticsFormatter`).
  - **Zero-Termux Core Stack** (optional dynamic Termux bridge for MediaCodec hardware video transcoding).

## Managed Services

| Group | Services |
|---|---|
| **Core Runtime** | Debian 13 ARM64 Runtime, OpenSSH Daemon (`:8022`), Display Stream (`scrcpy`) |
| **Data & Media Pipelines** | Syncthing Mesh Sync (`:8384` / `:22000`), Obsidian Vault Node, Tailscale File Gateway (`:8088`), MediaCodec Hardware Transcoder |
| **System Governance** | Adaptive Profile Engine (30s lease-aware scheduler), Thermal & 80% Charge Limit Guard (`43.5°C` soft cap), Edge Inference Slot (`:8080`) |

## Build (Zero Gradle — Pure JDK 17 + Android SDK)

Prerequisites: **JDK 17+** (`JAVA_HOME`) and **Android SDK 36** (`ANDROID_HOME`, with `build-tools;36.0.0` and `platforms;android-36`).

```powershell
# Run JDK 17 unit tests (-Xlint:all -Werror)
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -TestOnly

# Build, sign, install (--user 0 dual-space safe), and launch via ADB
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -Install -Launch
```

## Architecture Overview

- `assets/bootstrap/`: Bundled static `busybox-arm64`, universal cross-device shell stack (`edgenode_*`), and mirror `manifest.json`.
- `src/com/op12/workstation/model/`: Immutable telemetry, alert, service, and guide models.
- `src/com/op12/workstation/domain/`: `ServiceCatalogMapper`, `ServiceGuideCatalog`, `ServiceActionPolicy`, `ServiceFilter`, `DetailSectionPlanner`, `WorkflowReadiness`, `NotesAccess`, `PrivacyRedactor`, `CleanupPlan`, `DiagnosticsFormatter`, `BootstrapPlan`.
- `src/com/op12/workstation/data/`: `TelemetryParser`, `AlertEvaluator`, `RuntimeLocator`, `TelemetryRepository`, `ProvisioningEngine`.
- `src/com/op12/workstation/ui/`: `DesignSystem`, `Motion`, `NodeEnergyBackdropView`, `SparklineView`, `SegmentedControl`, `ConsoleOutputCard`, `BottomNavBar`, `OverviewView`, `ServicesView`, `ServiceDetailView`, `ControlView`, `DeployWizardView`.
- `src/com/op12/workstation/tile/`: `EdgeNodeTileService` (Quick Settings Tile).
- `test/com/op12/workstation/`: Standalone zero-framework JDK 17 unit test suite.

## License

[MIT](LICENSE)
