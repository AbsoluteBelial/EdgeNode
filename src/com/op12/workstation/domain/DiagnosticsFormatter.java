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
        sb.append(String.format(Locale.US, "Host: %s (Android %s) | Serial: %s | Up: %dm\n",
                s.model, s.androidVersion, s.serial, s.uptimeSec / 60L));
        sb.append(String.format(Locale.US, "Profile: %s (lock=%s, leases=%s)\n",
                s.perfMode,
                s.perfLock.isEmpty() ? "auto" : s.perfLock,
                s.activeLeases.isEmpty() ? "none" : String.join(",", s.activeLeases)));
        sb.append(String.format(Locale.US, "Thermal: shell=%.1fC batt=%.1fC throttled=%s guard=%s\n",
                s.shellTempC, s.battTempC, s.thermalThrottled ? "YES" : "no", s.guardRunning ? "ON" : "OFF"));
        sb.append(String.format(Locale.US, "Power: %d%% (%s) | USB: %s\n",
                s.batteryCap, s.isBypassActive() ? "80% bypass" : s.batteryStatus,
                s.usbClean ? "charge-only" : s.usbFunction));
        sb.append(String.format(Locale.US, "Compute: X4=%.2fG A720=%.2fG GPU=%dM | RAM=%.1f/%.0fG | UFS=%s free\n",
                s.p7MaxGhz, s.p2MaxGhz, s.gpuCurMhz,
                s.ramUsedMb / 1024.0, s.ramTotalMb / 1024.0, s.ufsAvail));
        sb.append(String.format(Locale.US, "Network: Tailscale=%s | Active Nodes: %d/9\n",
                s.tailscaleIp.isEmpty() ? "offline" : s.tailscaleIp,
                ServiceCatalogMapper.countOnline(s)));
        sb.append(String.format(Locale.US, "Daemons: debian=%s sshd=%s syncthing=%s fileshare=%s auto=%s\n",
                s.debianMounted ? "mounted" : "idle",
                s.sshdRunning ? "on" : "off",
                s.syncthingRunning ? "on" : "off",
                s.fileshareRunning ? "on" : "off",
                s.autoRunning ? "on" : "off"));
        if (alerts.isEmpty()) {
            sb.append("Alerts: NONE (healthy)");
        } else {
            sb.append("Alerts (").append(alerts.size()).append("):\n");
            for (AlertItem a : alerts) {
                sb.append("  - [").append(a.severity).append("] ").append(a.code).append(": ").append(a.detail).append('\n');
            }
        }
        return sb.toString().trim();
    }
}
