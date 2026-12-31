package com.op12.workstation.domain;

import com.op12.workstation.data.AlertEvaluator;
import com.op12.workstation.model.AlertItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.List;
import java.util.Locale;

public final class DiagnosticsFormatter {
    private DiagnosticsFormatter() {}

    public static String format(TelemetrySnapshot s) {
        if (s == null) {
            return I18n.t("EdgeNode 诊断：暂无遥测快照", "EdgeNode Diagnostics: no telemetry snapshot");
        }
        List<AlertItem> alerts = AlertEvaluator.evaluate(s);
        StringBuilder sb = new StringBuilder(512);
        sb.append("=== EdgeNode Diagnostics ===\n");
        String androidPart = s.androidVersion.isEmpty() ? "Android" : "Android " + redact(s.androidVersion);
        sb.append(String.format(Locale.US, "Node: %s | Up: %dm\n",
                androidPart, s.uptimeSec / 60L));
        sb.append(String.format(Locale.US, "Profile: %s (lock=%s, leases=%s)\n",
                redact(s.perfMode),
                s.perfLock.isEmpty() ? "auto" : redact(s.perfLock),
                s.activeLeases.isEmpty() ? "none" : redact(String.join(",", s.activeLeases))));
        sb.append(String.format(Locale.US, "Thermal: shell=%s batt=%s throttled=%s guard=%s\n",
                fmtDouble(s.shellTempC, "%.1f", "C"), fmtDouble(s.battTempC, "%.1f", "C"),
                s.thermalThrottled ? "YES" : "no", s.guardRunning ? "ON" : "OFF"));
        sb.append(String.format(Locale.US, "Power: %s (%s) | USB: %s\n",
                fmtInt(s.batteryCap, "%"), redact(s.batteryStatus),
                s.usbClean ? "charge-only" : redact(s.usbFunction)));
        sb.append(String.format(Locale.US, "Compute: Prime max=%s Perf max=%s GPU=%s | RAM=%.1f/%.0fG | Storage=%s free\n",
                fmtDouble(s.p7MaxGhz, "%.2f", "G"), fmtDouble(s.p2MaxGhz, "%.2f", "G"), fmtInt(s.gpuCurMhz, "M"),
                s.ramUsedMb / 1024.0, s.ramTotalMb / 1024.0, redact(s.ufsAvail)));
        if (s.metrics != null && s.metrics.v2) {
            sb.append(String.format(Locale.US, "CPU GHz (now/max): P0 %s/%s P2 %s/%s P5 %s/%s P7 %s/%s%n",
                    fmtDouble(s.metrics.p0Ghz, "%.2f", ""), fmtDouble(s.p0MaxGhz, "%.2f", ""),
                    fmtDouble(s.metrics.p2Ghz, "%.2f", ""), fmtDouble(s.p2MaxGhz, "%.2f", ""),
                    fmtDouble(s.metrics.p5Ghz, "%.2f", ""), fmtDouble(s.p5MaxGhz, "%.2f", ""),
                    fmtDouble(s.metrics.p7Ghz, "%.2f", ""), fmtDouble(s.p7MaxGhz, "%.2f", "")));
            sb.append(String.format(Locale.US, "SoC=%s sensor=%s GPU load=%s ZRAM physical=%s PSI=%s%n",
                    fmtDouble(s.metrics.socC, "%.1f", "C"), redact(s.metrics.shellSensor),
                    fmtInt(s.metrics.gpuBusy, "%"),
                    fmtDouble(s.metrics.zramGiB, "%.2f", " GiB"),
                    fmtDouble(s.metrics.psiMemory, "%.2f", "%")));
            sb.append(String.format(Locale.US, "Vault: ready=%s Markdown=%d conflicts=%s | Service age=%s storage=%s%n",
                    s.metrics.vaultReady, s.obsidianFiles, fmtInt(s.metrics.conflicts, ""),
                    fmtInt(s.metrics.serviceAge, "s"), fmtInt(s.metrics.storageAge, "s")));
        }
        boolean servicesFresh = s.metrics == null || s.metrics.servicesFresh;
        String activeNodes = servicesFresh
                ? (ServiceCatalogMapper.countOnline(s) + "/9")
                : "N/A (stale)";
        sb.append(String.format(Locale.US, "Network: Tailscale=%s | Active Nodes: %s\n",
                s.tailscaleIp.isEmpty() ? "offline" : "connected",
                activeNodes));
        if (servicesFresh) {
            boolean debMountedOnline = (s.metrics != null && s.metrics.debian != null && s.metrics.debian.capable)
                    ? s.metrics.debian.isMountedOnline()
                    : s.debianMounted;
            sb.append(String.format(Locale.US, "Daemons: debian=%s sshd=%s syncthing=%s fileshare=%s auto=%s\n",
                    debMountedOnline ? "mounted" : "idle",
                    s.sshdRunning ? "on" : "off",
                    s.syncthingRunning ? "on" : "off",
                    s.fileshareRunning ? "on" : "off",
                    s.autoRunning ? "on" : "off"));
        } else {
            sb.append("Daemons: stale (refreshing)\n");
        }
        if (s.metrics != null && s.metrics.debian != null && s.metrics.debian.capable) {
            String nsPart = s.metrics.debian.nsMode.isEmpty() ? "" : (" ns=" + redact(s.metrics.debian.nsMode));
            sb.append(String.format(Locale.US, "Debian: ver=%s state=%s%s core=%d ws=%d vault=%d active=%s own=%s reason=%s\n",
                    redact(s.metrics.debian.version), redact(s.metrics.debian.state), nsPart,
                    s.metrics.debian.coreReady ? 1 : 0,
                    s.metrics.debian.workspaceReady ? 1 : 0,
                    s.metrics.debian.vaultReady ? 1 : 0,
                    fmtInt(s.metrics.debian.activeProcs, ""),
                    redact(s.metrics.debian.ownership),
                    redact(s.metrics.debian.reason)));
        }
        if (s.metrics != null && s.metrics.debianTasks != null && s.metrics.debianTasks.capable) {
            sb.append(String.format(Locale.US, "DebianTasks: worker=%s state=%s tpl=%s run=%s queue=%s wait=%s done=%s fail=%s fresh=%d\n",
                    s.metrics.debianTasks.workerAlive ? "on" : "idle",
                    redact(s.metrics.debianTasks.activeState),
                    s.metrics.debianTasks.activeTemplate.isEmpty() ? "-" : redact(s.metrics.debianTasks.activeTemplate),
                    fmtInt(s.metrics.debianTasks.running, ""),
                    fmtInt(s.metrics.debianTasks.queued, ""),
                    fmtInt(s.metrics.debianTasks.waiting, ""),
                    fmtInt(s.metrics.debianTasks.done, ""),
                    fmtInt(s.metrics.debianTasks.failed, ""),
                    s.metrics.debianTasks.fresh ? 1 : 0));
        }
        if (s.metrics != null && s.metrics.watchdog != null && s.metrics.watchdog.capable) {
            sb.append(String.format(Locale.US, "Watchdog: alive=%s enabled=%s mode=%s age=%s cycles=%s\n",
                    s.metrics.watchdog.daemonAlive ? "yes" : "no",
                    s.metrics.watchdog.enabled ? "yes" : "no",
                    redact(s.metrics.watchdog.mode),
                    fmtInt(s.metrics.watchdog.ageSec, "s"),
                    fmtInt(s.metrics.watchdog.cycles, "")));
        }
        if (s.metrics != null && s.metrics.transcode != null && s.metrics.transcode.capable) {
            sb.append(String.format(Locale.US, "TranscodeQueue: worker=%s state=%s run=%s queue=%s wait=%s done=%s fail=%s intr=%s\n",
                    s.metrics.transcode.workerAlive ? "on" : "idle",
                    redact(s.metrics.transcode.activeState),
                    fmtInt(s.metrics.transcode.running, ""),
                    fmtInt(s.metrics.transcode.queued, ""),
                    fmtInt(s.metrics.transcode.waiting, ""),
                    fmtInt(s.metrics.transcode.done, ""),
                    fmtInt(s.metrics.transcode.failed, ""),
                    fmtInt(s.metrics.transcode.interrupted, "")));
        }
        if (s.metrics != null && s.metrics.endurance != null && s.metrics.endurance.capable) {
            sb.append(String.format(Locale.US, "Endurance: active=%s elapsed=%s seg=%s(%s,cov=%s) samples=%s maxGap=%s reboots=%s err=%s peak=%s L02=%s L03=%s\n",
                    s.metrics.endurance.active ? "on" : "off",
                    fmtLong(s.metrics.endurance.elapsedSec, "s"),
                    fmtInt(s.metrics.endurance.segId, ""),
                    fmtLong(s.metrics.endurance.segElapsedSec, "s"),
                    s.metrics.endurance.segCoverageBp < 0
                            ? "N/A"
                            : String.format(Locale.US, "%.2f%%", s.metrics.endurance.segCoverageBp / 100.0),
                    fmtInt(s.metrics.endurance.samples, ""),
                    fmtInt(s.metrics.endurance.maxGapSec, "s"),
                    fmtInt(s.metrics.endurance.reboots, ""),
                    fmtInt(s.metrics.endurance.errors, ""),
                    s.metrics.endurance.peakSkinMc < 0
                            ? "N/A"
                            : String.format(Locale.US, "%.1fC", s.metrics.endurance.peakSkinMc / 1000.0),
                    redact(s.metrics.endurance.l02Status),
                    redact(s.metrics.endurance.l03Status)));
        }
        if (alerts.isEmpty()) {
            sb.append("Alerts: NONE (healthy)");
        } else {
            sb.append("Alerts (").append(alerts.size()).append("):\n");
            for (AlertItem a : alerts) {
                // Redact alert fields defensively in case free-text fields carry unexpected telemetry tokens.
                String title = redact(a.title);
                String detail = redact(a.detail);
                String code = redact(a.code);
                sb.append("  - [").append(a.severity).append("] ").append(code).append(": ")
                        .append(detail.isEmpty() ? title : detail).append('\n');
            }
        }
        return PrivacyRedactor.redactText(sb.toString()).trim();
    }

    private static String redact(String raw) {
        return PrivacyRedactor.redactText(raw);
    }

    private static String fmtDouble(double value, String pattern, String unit) {
        if (!Double.isFinite(value) || value < 0.0) {
            return "N/A";
        }
        return String.format(Locale.US, pattern, value) + unit;
    }

    private static String fmtInt(int value, String unit) {
        return value < 0 ? "N/A" : value + unit;
    }

    private static String fmtLong(long value, String unit) {
        return value < 0L ? "N/A" : value + unit;
    }
}
