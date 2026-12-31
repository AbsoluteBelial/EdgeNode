# EdgeNode v4.5 Technical Specification

## Objective
Provide a zero-dependency native Android ARM64 edge workstation console and one-tap cross-device service provisioner (`com.op12.workstation`) compatible with APatch, KernelSU, and Magisk.

## Dedicated OP12 runtime

The OP12 probe returns SCHEMA=2 over the existing localhost bridge. It reads CPU/GPU, thermal, battery and memory data on demand. Shell collectors refresh slower groups atomically under a nonblocking file lock. AGE_services, AGE_storage and AGE_usb are expressed in seconds of uptime. The bridge omits serial and pairing ID. The owner app reads the ID once through its privileged transport. A failed or expired snapshot blocks write commands until refresh, while read-only watchdog diagnostics remain available to Owner Root when the bridge is offline.

### v4.4 Service Supervision & Bounded Self-Healing
- Unified read-only evaluator (`op12_health`) covers `auto`, `monitor`, `ssh`, and `sync` with explicit anomaly states (`WAIT_UNLOCK`, `UID_UNKNOWN`, `PORT_CONFLICT`, `UNRESPONSIVE`, `DOWN`, `READY`).
- Single-instance low-frequency supervisor (`op12_watch`, 60s interval, 3 consecutive confirmed failures, 60s/120s per-service backoff, max 3 attempts per rolling 30m window using monotonic uptime + boot_id) operates independently after App exit.
- User stop intents in `/data/adb/ap/etc/op12_watch.conf` (`0600 root:root`) take strict precedence over self-healing and persist across reboots; serialized with manual `op12_ws` start/stop/restart operations via `/data/adb/ap/run/watch/op12_svc.lock`.
- Hot-path `/status` only reads the bounded atomic `summary.env` and `D_WATCH` PID without triggering synchronous health checks.

### v4.5 Persistent Transcode Queue
- Persistent FIFO job queue and on-demand single-instance Termux-UID worker (`op12_tcq`) decoupled from Android UI, SSH, and ADB lifecycles.
- Private root-only state store (`/data/adb/ap/tcq/`), atomic per-job state files, corrupt file quarantine, idempotent submission, frozen batch manifests, and per-job validated leases (`transcode-<jobId>`).
- Non-root encoding as verified Termux UID, base64 filename passing, same-directory temp output with `ffprobe` verification and non-overwriting publish, identity-verified cancellation (boot_id + UID + PID + starttime + cmdline, never `pkill ffmpeg`), and thermal/disk/battery/PC-lease dispatch guards.
### v4.5.2 File Safety, Atomic Queue, Stop-Intent Propagation & UI Hardening
- Atomic no-overwrite publish probes target filesystem capability (`link(2)` atomic no-overwrite on ext4/f2fs/tmpfs; kernel-atomic exclusive `mkdir` per-job directory with `.tcq_complete` marker on Android `/dev/fuse`); conflicts preserve temp files without overwriting any existing file.
- Unified device-side queue mutex & isolated per-request `/sdcard/Workstation/media/inbox/<reqId>/` staging across App, ADB, and Tailscale (`op12-transcode.ps1`), with verified download SHA-256 and scoped `ack-cleanup` (no fallback to unlocked direct encoding).
- Two-phase atomic batch submission (`COMMITTED=0/1`), parameter-fingerprint idempotency conflict rejection, client-persisted request IDs, input digest validation before encode, strict output verification (duration tolerance, codec, scaled dimensions, sampled tail decode), cancel-vs-publish serialization, SHA-256 reconciled publish recovery, conditional `WAITING` auto-wakeup via `op12_watch` / `lease-release` (zero idle wakeup), O(active) summary indexing (`active.list` + `counters.env`), and 12 KiB byte-budget pagination with `END=1` sentinel.
- Strict stop-intent persistence error propagation (`op12_ws` + `op12_watch` read-back check under `SVC_LOCK`) and unified `PORT_OWNER_UNKNOWN` alert-only classification across `op12_health`, `op12_ws_autostart.sh`, and `op12_mon_probe`.
- Non-auto-selecting media picker in `ServiceDetailView`, explicit stale/error display vs empty queue, and confirmation summary before batch submission.

### v4.6.0 Debian Lifecycle Controller & Verified Management UI
- Dedicated OP12 Debian controller (`op12/op12_debian`) with lifecycle `flock` locking, 7-point `/proc/self/mountinfo` + `dev:inode` verification (`proc`, `sys`, `dev`, `dev/pts`, `dev/shm`, `mnt/workstation`, `mnt/obsidian`), per-namespace ownership tracking (rollback on failure & preserving user manual mounts), single-batch `stat` process counting, strictly read-only `doctor`/`status`/`status-refresh`, `--core-only` partial mount mode, and strict non-lazy reverse unmount.
- Backward-compatible `DEB_STATUS_V=1` telemetry (`DEB_STATE`, `DEB_CORE_READY`, `DEB_WORKSPACE_READY`, `DEB_VAULT_READY`, `DEB_ACTIVE`, `DEB_REASON`, `DEB_AGE_SEC`) read from bounded `/data/adb/ap/run/debian/summary.env` on the hot path; legacy controllers display `UNVERIFIED` without fabricated bind text.
- `ServiceDetailView` renders live Debian 7-point status and disables actions whose required mounts are unavailable.

### v4.6.1 Unprivileged Debian Task Runner & Controlled Data Bridge
- Whitelisted daily task runner (`op12/op12_deb_task`) strictly separates automated tasks from manual Root shell maintenance.
- Each task executes inside an isolated private mount namespace (`unshare -m --propagation private`) with trimmed `/dev`, read-only `/work/in` snapshot copies (canonical path, symlink/hidden-dir rejection, input quota, before/after SHA-256 copy verification), isolated writable `/work/out`, zero parent workspace aliasing, dedicated non-root identity (UID/GID 60100), cleared supplementary groups, explicitly zeroed Linux capabilities (`CapEff/CapPrm/CapInh/CapAmb=0`), `NoNewPrivs=1`, and mandatory `/proc/self/status` self-verification (aborts with exit 97 on any mismatch; never falls back to Root).
- Output quota enforcement, exclusive per-task output publish (`mkdir` + `.task_complete`), per-task `debian-<taskId>` lease isolation, idempotency, timeout & live cancellation, and thermal/battery/disk/unlock dispatch guards with conditional auto-wakeup.

## Architecture
- `assets/bootstrap/`: Bundled static `busybox-arm64`, 11 universal POSIX scripts (`edgenode_*`), and mirror `manifest.json`.
- `util/`: `I18n` (O(1) bilingual ZH/EN switcher).
- `model/`: Immutable `TelemetrySnapshot`, `DeviceMetrics`, `WatchdogStatus`, `TranscodeSummary`, `AlertItem`, `ServiceItem`, `ServiceGuide`.
- `domain/`: `ServiceCatalogMapper`, `ServiceGuideCatalog`, `DiagnosticsFormatter`, `BootstrapPlan`, `CleanupPlan`, `ReleaseChecker`.
- `data/`: `TelemetryParser`, `AlertEvaluator`, `RuntimeLocator` (dual-stack detection), `TelemetryRepository`, `ProvisioningEngine`, `AppUpdater`.
- `controller/`: `MonitorController` (decoupled poll & root-action executors + offline read-only diagnostics).
- `ui/`: `DesignSystem`, `Motion`, `SparklineView`, `BottomNavBar`, `OverviewView`, `ServicesView`, `ServiceDetailView`, `ControlView`, `DeployWizardView`.
- `tile/`: `EdgeNodeTileService` (Quick Settings Tile).

## Build & Verification
- Unit Tests: `powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -TestOnly`
- Build & Install: `powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -Install -Launch`

## v4.7.0 — Practical Debian & Media Workflows (A01 / A02 / A03)
- **A01 Notes Search & Incremental Index** (`notes_index`, `notes_query`, `notes-clear`): Authorized directory scan (`--scan-md`) excluding `.obsidian`/`.stfolder`/`.stversions`/`.git`/hidden/symlinks, incremental SQLite FTS5 trigram (`>=3` chars) + parameterized `instr` short-term (`1-2` chars) search, duplicate title & broken `[[wikilink]]` reporting, zero writes to real vault.
- **A02 Media Report** (`op12_tcq probe-manifest` + `media_report`): Termux UID MediaCodec encoding + `ffprobe -count_frames` metadata export -> Debian JSON & Markdown manifest with resolution, codec, frame counts, duration, bitrate, size, SHA-256 duplicates, and failure reasons.
- **A03 Offline Compute** (`csv_summary`, `json_validate`, `sqlite_query`): Deterministic allowlisted templates with 64 MiB input / 32 MiB output caps, read-only SQLite `SELECT`-only enforcement, task history with Preview/Retry/Cancel in App UI, and background completion independent of App/ADB.

## v4.7.1 — PC & Home Server Connection + One-Way Versioned Backup (R01 / R02 / R03)
- **R01 / R02 Remote Queue Recovery** (`op12_tcq find-key`, `../op12-transcode.ps1`): Reconnects by persisted `requestId` without re-uploading or re-encoding; verifies upload & download SHA-256; exits `75` (`RETRY_PENDING`) on prolonged link drop without premature cleanup; preserves `KeepRemote` and existing same-name files on both ends.
- **R03 One-Way Versioned Incremental Backup** (`op12/op12_backup`, `../op12-backup.ps1`): Diff preview (`preview`), Termux `rsync` + Debian `backup_manifest` versioned snapshots (`run`, strictly zero delete propagation), SHA-256 integrity/corruption detection (`verify`), and empty-target verified restore (`restore`).

## v4.8.0 — Cross-Queue Resource Scheduling & Long-Term Observation (L01 / L02 / L03)
- **Single-Heavy-Task Mutual Exclusion**: Shared `$RUN/heavy_task.lock` + `$RUN/heavy_task.owner` across `op12_tcq` and `op12_deb_task` prevents concurrent heavy transcodes and heavy Debian indexing/compute; peer queue automatically wakes via `wake-if-ready` on release.
- **Interactive Query Priority & Pressure Deferral**: `notes_query` and `selftest` execute ahead of heavy queued Debian tasks and remain responsive during active transcoding; heavy tasks defer cleanly under `memory_pressure`, `thermal_throttled`, `low_battery`, or `perf_locked_powersave` while preserving `skin-msm-therm` (`43.5C/42C -> 39.5C/38C`) thresholds.
- **Bounded Endurance Observer (`op12_endurance`)**: Piggybacks on `op12_watch` 60s patrol with zero extra wakeups, bounded CSV rotation (`<=10,000` rows), real gap/reboot/error/peak-temp/disk-delta tracking, and honest `OBSERVING` status until true 24h/72h wall-clock completion.

## v4.8.1 — Data Privacy, Publish Integrity, Backup Consistency & Mount Isolation (F01–F04)
- **F02 Publish Integrity**: Pre-publish allowlist/required-file/SHA-256 manifest, strict copy & ENOSPC failure detection, read-back size+SHA-256 check, atomic verified `.task_complete` commit, cancel-vs-publish guard, and verified result/fetch/export readers with `TRUNCATED=0|1`.
- **F01 Private Storage**: `notes_index`, `notes_query`, `media_report`, and `backup_manifest` publish exclusively into `0700/0600` `$STORE/private/tasks/`, with per-scope generational notes indexes, concurrency-safe `clear_epoch` invalidation on `notes-clear`, explicit `export`, and trusted `fetch-artifact` (>12 KiB).
- **F03 Backup Consistency**: Shared content-digest manifest across `preview` and `run`, Termux `rsync --checksum --ignore-times` + fallback verified copy (catches same-size same-mtime updates), per-destination mutex, hidden staging until verified commit, three-way post-copy & source-mutation check.
- **F04 Mount Isolation**: Non-recursive `mount --bind $ROOTFS $W/root` + empty read-only `tmpfs` over `/mnt`, fail-closed read-only `/proc` & `/sys`, `CapBnd=0` verification, and production-mode rejection of test-only templates (`sleep_test`/`quota_test`/`ro_escape_test`).

## v4.8.2 — Lifecycle Ownership, Cross-Boot Reconciliation, Strict Heavy Mutex & Segmented Endurance (F05–F08)
- **F05 Mount Ownership & Atomic Umount**: `op12_debian` records full V2 mount identity (`boot_id`, `mnt_ns`, `mount_id`, `parent_id`, `dev`, `fstype`, `root`, `target`, `opts`, `src_dev_ino`, `batch`), registers session leases inside the lifecycle lock, runs full pre-flight ownership/stacking/chroot/cwd/open-FD/lease verification BEFORE any unmount (0 partial unmounts on refusal; legacy path-only entries treated as `ownership_unknown`), and re-verifies identity before each reverse unmount.
- **F06 Cross-Boot Telemetry & Reconciliation**: `op12_mon_probe` emits `DEBTASK_CAP=1`, `DEBTASK_FRESH=0|1`, `DEBTASK_AGE`, and bounded reason without leaking stale counts across reboots; `op12_deb_task reconcile` verifies `(boot_id, CHILD_PID, /proc/<pid>/stat start_ticks)` and F02 `.task_complete` manifests (recovering committed jobs to `SUCCEEDED`, transitioning dead jobs to `INTERRUPTED`/`CANCELLED`, never killing recycled PIDs), hooked into `op12_ws_autostart.sh`, `op12_watch`, and worker startup; `MainActivity` persists pending Debian task request ID + parameter signature.
- **F07 Unbypassable Cross-Queue Heavy Lock**: `op12_tcq` and `op12_deb_task` acquire `$RUN/heavy_task.lock` outside `QUEUE_LOCK` and hold the flock across heavy execution (`8>&-` closed for children); busy lock transitions jobs to `WAITING (heavy_task_busy)` without ever invoking executors; `op12_backup` releases heavy lock between copy and `backup_manifest` to prevent self-deadlock.
- **F08 Monotonic Segmented Endurance**: `op12_endurance` tracks single-boot monotonic segments, 60s time-bucket deduplication, >=99% full-bucket coverage (`1426/1440` for 24h, `4277/4320` for 72h), `max_gap <= 180s`, desired-state service & required-field validation, automatic segment splitting, and non-destructive `new-segment` history archiving.

## v4.9.0 — Four Daily Workflows (W01 / W02 / W03 / W04)
- **Daily Hub & Separation**: `OverviewView` surfaces dedicated entries for Notes Search, Media Workstation, Offline Compute, and Backup & Restore with live availability and waiting reasons, separated from Admin Terminal controls.
- **W01 Offline Notes Search**: Authorized scope picker (`obsidian_mirror/<subdir>` + sample `notes_scope`), pre-submit `inspect-scope` summary, default Incremental Update vs confirmed Full Rebuild, and extended link parser supporting Markdown relative links (`%20` decoding, `#anchor`), `[[wikilinks]]`, duplicate-title & ambiguous-link reporting while skipping fenced/inline code blocks and external URLs.
- **W02 Mobile Media Workstation**: Request-bound verified `media_meta_<reqId>.json` snapshots (eliminating fixed single-file overwrites), distinct Encode / Report / Transfer status indicators, AV1 disabled, and persisted `requestId` recovery.
- **W03 Offline Compute Node**: Authorized file picker + read-only `inspect-file` (CSV headers & SQLite table/column schema without body dump), engine-level SQLite `set_authorizer` read-only + `set_progress_handler` deadline + 500-row cap, explicit `missing_column`, and preview clearly distinguishing task completion (`SUCCEEDED`) from invalid input JSON (`valid=false`).
- **W04 Local Versioned Backup & Gated Remote Transfer**: Explicit separation of control channel (`ADB`/`Tailscale`/`Local`) vs storage target (`phone_local:<path>`), persisted verify/restore audit timestamps, no-delete preservation, empty-target verified restore, and remote server transfer explicitly gated (`disabled_unconfigured`) unless authorized target & directory are configured.

## v4.9.1 — DemoLab Craft Refinement & Post-Reboot Endurance Hardening
- **Android UI DemoLab Refinement (`DesignSystem`, `Motion`, `OverviewView`, `ServiceDetailView`, `ControlView`, `DeployWizardView`, `MainActivity`)**: Raised above-the-fold typography floor from `12sp` to `13sp` (`13/14/16sp` unified body/UI scale), boosted `TEXT_TERTIARY` contrast to `#92A4B8` (`>= 5.7:1` WCAG AA across dark surfaces), removed ALL-CAPS tracked English kickers and decorative `W01`/`W03`/`W04`/`1.`/`2.`/`3.` prefixes in favor of sentence-case headings, replaced inline decorative non-interactive status pill capsules and recessed nested KPI boxes with quiet typographic status readouts (retaining elevated `toastPill` strictly for transient feedback), and unified `Motion.EXIT` onto ease-out `cubic-bezier(0.22, 1, 0.36, 1)` within `140ms–230ms`.
- **PC Web Dashboard (`../dashboard/index.html`, `../dashboard/server.mjs`)**: Direct workspace obsidian-cyan redesign with zero decorative tags/pills, zero nested card-in-card borders, strict `13px` minimum font floor, `tabular-nums` telemetry, `<= 1` primary CTA per panel, explicit CSS transitions + `prefers-reduced-motion`, live v4.9 watchdog/TCQ/debtask/endurance status readouts, removal of unsupported AV1 option and hardcoded Tailscale IP, visually verified at `1440x900` and `390x844` (`scrollWidth === innerWidth`, zero JS errors).
- **Post-Reboot Endurance Pre-Unlock Fix (`op12/op12_endurance`)**: Prevents early-boot FBE `WAIT_UNLOCK` samples (`SSH_READY=0`/`SYNC_READY=0` before first user unlock) from falsely poisoning a post-reboot segment as `FAIL_SEG` while still refusing to credit pre-unlock samples as valid uptime buckets; anchors the clean segment start on the first valid post-unlock sample.
