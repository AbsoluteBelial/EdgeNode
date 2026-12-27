# EdgeNode v4.0 Technical Specification

## Objective
Provide a zero-dependency native Android ARM64 edge workstation console and one-tap cross-device service provisioner (`com.op12.workstation`) compatible with APatch, KernelSU, and Magisk.

## Architecture
- `assets/bootstrap/`: Bundled static `busybox-arm64`, 11 universal POSIX scripts (`edgenode_*`), and mirror `manifest.json`.
- `util/`: `I18n` (O(1) bilingual ZH/EN switcher).
- `model/`: Immutable `TelemetrySnapshot`, `AlertItem`, `ServiceItem`, `ServiceGuide`.
- `domain/`: `ServiceCatalogMapper`, `ServiceGuideCatalog`, `DiagnosticsFormatter`, `BootstrapPlan`.
- `data/`: `TelemetryParser`, `AlertEvaluator`, `RuntimeLocator` (dual-stack detection), `TelemetryRepository`, `ProvisioningEngine`.
- `controller/`: `MonitorController` (decoupled poll & root-action executors).
- `ui/`: `DesignSystem`, `Motion`, `SparklineView`, `BottomNavBar`, `OverviewView`, `ServicesView`, `ServiceDetailView`, `ControlView`, `DeployWizardView`.
- `tile/`: `EdgeNodeTileService` (Quick Settings Tile).

## Build & Verification
- Unit Tests: `powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -TestOnly`
- Build & Install: `powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -Install -Launch`
