package com.op12.workstation.data;

import com.op12.workstation.model.AlertItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.TranscodeSummary;
import com.op12.workstation.model.WatchdogStatus;
import com.op12.workstation.model.WatchdogStatus.ServiceSupervision;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class AlertEvaluator {
    private static final int LOW_BATTERY_THRESHOLD = 20;
    private static final double HIGH_SHELL_TEMP_C = 43.5;

    private AlertEvaluator() {}

    public static List<AlertItem> evaluate(TelemetrySnapshot s) {
        if (s == null) {
            return Collections.emptyList();
        }
        List<AlertItem> alerts = new ArrayList<>(4);

        if (s.metrics.v2 && s.shellTempC <= 0) {
            alerts.add(new AlertItem(AlertItem.Severity.WARNING, "SENSOR_MISSING",
                    I18n.t("壳温传感器不可用", "Shell sensor unavailable"),
                    I18n.t("请检查系统热传感器", "Check thermal sensors"), "guard"));
        }
        if (s.thermalThrottled) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.CRITICAL,
                    "THERMAL_THROTTLE",
                    I18n.t("温控软限频已触发", "Thermal Guard Soft-Throttle Active"),
                    String.format(Locale.US, I18n.t("壳温 %.1f°C / 电池 %.1f°C（超大核已限频让路）",
                            "Shell %.1fC / Batt %.1fC (CPU prime core capped)"), s.shellTempC, s.battTempC),
                    "guard"
            ));
        }

        if (!s.thermalThrottled && (s.shellTempC >= HIGH_SHELL_TEMP_C || s.battTempC >= 42.0)) {
            alerts.add(new AlertItem(AlertItem.Severity.WARNING, "TEMP_HIGH",
                    I18n.t("温度预警", "Temperature warning"),
                    I18n.t("温度达到阈值，尚未检测到限频", "Threshold crossed, no confirmed cap"), "guard"));
        }
        if (!s.guardRunning) {
            boolean legacy = s.reportedStack == com.op12.workstation.domain.BootstrapPlan.StackMode.LEGACY_OP12;
            alerts.add(new AlertItem(
                    AlertItem.Severity.CRITICAL,
                    "GUARD_STOPPED",
                    I18n.t("温控与电源守护已停止", "Thermal & Power Guard Stopped"),
                    legacy
                            ? I18n.t("温控与限充守护未运行（保护已失效）", "Thermal & charge guard is inactive")
                            : I18n.t("温控守护未运行，高温保护暂未生效", "Thermal guard daemon is inactive"),
                    "guard"
            ));
        }

        if (!s.metrics.servicesFresh || !s.metrics.storageFresh || !s.metrics.usbFresh) {
            alerts.add(new AlertItem(AlertItem.Severity.WARNING, "CACHE_STALE",
                    I18n.t("后台数据待更新", "Refreshing cached readings"),
                    I18n.t("硬件实时采样，服务与存储状态待确认", "Hardware live, service or storage data pending"), ""));
        }
        if (s.metrics.v2 && s.metrics.storageFresh && (!s.metrics.vaultReady || s.metrics.conflicts > 0)) {
            alerts.add(new AlertItem(AlertItem.Severity.WARNING, "VAULT",
                    I18n.t("笔记镜像需要检查", "Check vault mirror"),
                    s.metrics.vaultReady ? I18n.t("冲突文件 ", "Conflict files ") + s.metrics.conflicts
                            : I18n.t("镜像目录不可用", "Mirror unavailable"), "obsidian"));
        }
        if (s.metrics.usbFresh && !s.usbClean) {
            String fn = s.usbFunction.isEmpty() ? "ncm0" : s.usbFunction;
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "USB_DRIFT",
                    I18n.t("USB 偏离纯充电模式", "USB Drifted from No Data Transfer"),
                    I18n.t("当前功能：" + fn + "（点击可一键复位）", "Active function: " + fn + " (tap to reset)"),
                    "usb_reset"
            ));
        }

        List<String> stoppedDaemons = collectStoppedDaemons(s);
        if (s.metrics.servicesFresh && !stoppedDaemons.isEmpty()) {
            String firstSvc = stoppedDaemons.contains("sshd") ? "sshd"
                    : (stoppedDaemons.contains("syncthing") ? "syncthing" : "op12_auto");
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "DAEMON_STOPPED",
                    I18n.t("核心守护进程离线", "Core Daemon Offline"),
                    I18n.t("已停止：", "Offline: ") + String.join(", ", stoppedDaemons),
                    firstSvc
            ));
        }

        evaluateWatchdogAlerts(s, alerts);
        evaluateTranscodeAlerts(s, alerts);

        if (s.batteryCap > 0 && s.batteryCap <= LOW_BATTERY_THRESHOLD) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "LOW_BATTERY",
                    I18n.t("电量偏低 (" + s.batteryCap + "%)", "Low Battery (" + s.batteryCap + "%)"),
                    I18n.t("自适应调度器将优先切入节能档", "Adaptive engine will prefer powersave unless locked"),
                    "op12_auto"
            ));
        }

        return Collections.unmodifiableList(alerts);
    }

    private static void evaluateWatchdogAlerts(TelemetrySnapshot s, List<AlertItem> alerts) {
        WatchdogStatus w = s.metrics.watchdog;
        if (w == null || !w.capable) return;
        if (w.enabled && !w.daemonAlive) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "WATCH_OFFLINE",
                    I18n.t("服务巡检守护离线", "Service Watchdog Offline"),
                    I18n.t("op12_watch 未运行，App 退出后无法自动巡检", "op12_watch is not running"),
                    "op12_auto"
            ));
        } else if (w.daemonAlive && !w.fresh) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "WATCH_STALE",
                    I18n.t("巡检摘要已过期", "Watchdog Summary Stale"),
                    I18n.t("超过 180 秒未更新巡检结果，请核查日志", "Supervision summary older than 180s"),
                    "op12_auto"
            ));
        }
        if (!w.fresh) return;
        for (ServiceSupervision sv : w.services.values()) {
            if (!sv.isAttentionState()) continue;
            String targetId = switch (sv.key) {
                case "ssh" -> "sshd";
                case "sync" -> "syncthing";
                default -> "op12_auto";
            };
            AlertItem.Severity sev = "PAUSED".equals(sv.state) || "PORT_CONFLICT".equals(sv.actual)
                    ? AlertItem.Severity.CRITICAL : AlertItem.Severity.WARNING;
            String code = "PAUSED".equals(sv.state) ? "WATCH_PAUSED_" + sv.key.toUpperCase(Locale.US)
                    : "WATCH_DEGRADED_" + sv.key.toUpperCase(Locale.US);
            alerts.add(new AlertItem(
                    sev,
                    code,
                    sv.key + " · " + sv.stateLabel(),
                    sv.reasonLabel(),
                    targetId
            ));
        }
    }

    private static void evaluateTranscodeAlerts(TelemetrySnapshot s, List<AlertItem> alerts) {
        TranscodeSummary tc = s.metrics.transcode;
        if (tc == null || !tc.capable) return;
        if (tc.waiting > 0) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "TCQ_WAITING",
                    I18n.t("转码队列等待条件 (" + tc.waiting + ")", "Transcode Queue Waiting (" + tc.waiting + ")"),
                    TranscodeSummary.reasonLabel(tc.activeReason),
                    "mediacodec"
            ));
        }
        if (tc.interrupted > 0) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "TCQ_INTERRUPTED",
                    I18n.t("存在已中断的转码任务 (" + tc.interrupted + ")", "Interrupted Transcode Jobs (" + tc.interrupted + ")"),
                    I18n.t("打开媒体队列确认后可手动重试", "Inspect MediaCodec queue to explicitly retry"),
                    "mediacodec"
            ));
        }
        if (tc.failed > 0) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "TCQ_FAILED",
                    I18n.t("存在失败的转码任务 (" + tc.failed + ")", "Failed Transcode Jobs (" + tc.failed + ")"),
                    I18n.t("打开媒体队列查看失败原因并重试", "Inspect error details and retry in MediaCodec queue"),
                    "mediacodec"
            ));
        }
    }

    private static List<String> collectStoppedDaemons(TelemetrySnapshot s) {
        List<String> stopped = new ArrayList<>(3);
        // Shizuku non-Root stack does not manage sshd or root adaptive scheduler; avoid false alarms.
        if (s.reportedStack == com.op12.workstation.domain.BootstrapPlan.StackMode.SHIZUKU_SHELL) {
            return stopped;
        }
        WatchdogStatus w = s.metrics.watchdog;
        boolean universalRoot = s.reportedStack == com.op12.workstation.domain.BootstrapPlan.StackMode.EDGENODE;
        if (!universalRoot || (s.debianVersion != null && !s.debianVersion.isEmpty() && !"not installed".equals(s.debianVersion))) {
            if (!s.sshdRunning && !isIntentionallyOff(w, "sshd")) stopped.add("sshd");
        }
        if (!universalRoot && !s.syncthingRunning && !isIntentionallyOff(w, "syncthing")) stopped.add("syncthing");
        if (!s.autoRunning && !isIntentionallyOff(w, "op12_auto")) stopped.add("op12_auto");
        return stopped;
    }

    private static boolean isIntentionallyOff(WatchdogStatus w, String uiId) {
        if (w == null || !w.capable || !w.fresh) return false;
        ServiceSupervision sv = w.forUiServiceId(uiId);
        return sv != null && (sv.isIntentionallyOff() || "WAIT_UNLOCK".equals(sv.state));
    }
}
