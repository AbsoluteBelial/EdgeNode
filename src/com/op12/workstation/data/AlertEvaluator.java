package com.op12.workstation.data;

import com.op12.workstation.model.AlertItem;
import com.op12.workstation.model.TelemetrySnapshot;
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

        if (s.thermalThrottled || s.shellTempC >= HIGH_SHELL_TEMP_C) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.CRITICAL,
                    "THERMAL_THROTTLE",
                    I18n.t("温控软限频已触发", "Thermal Guard Soft-Throttle Active"),
                    String.format(Locale.US, I18n.t("壳温 %.1f°C / 电池 %.1f°C（X4 超大核已让路）",
                            "Shell %.1fC / Batt %.1fC (CPU P7 capped)"), s.shellTempC, s.battTempC),
                    "guard"
            ));
        }

        if (!s.guardRunning) {
            alerts.add(new AlertItem(
                    AlertItem.Severity.CRITICAL,
                    "GUARD_STOPPED",
                    I18n.t("温控与旁路守护已停止", "Thermal & Charge Guard Stopped"),
                    I18n.t("oplus_charge_guard 未运行（80% 旁路 / 43.5°C 保护失效）",
                            "oplus_charge_guard is inactive (80% bypass / 43.5C cap off)"),
                    "guard"
            ));
        }

        if (!s.usbClean) {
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
        if (!stoppedDaemons.isEmpty()) {
            String firstSvc = !s.sshdRunning ? "sshd" : (!s.syncthingRunning ? "syncthing" : "op12_auto");
            alerts.add(new AlertItem(
                    AlertItem.Severity.WARNING,
                    "DAEMON_STOPPED",
                    I18n.t("核心守护进程离线", "Core Daemon Offline"),
                    I18n.t("已停止：", "Offline: ") + String.join(", ", stoppedDaemons),
                    firstSvc
            ));
        }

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

    private static List<String> collectStoppedDaemons(TelemetrySnapshot s) {
        List<String> stopped = new ArrayList<>(3);
        if (!s.sshdRunning) stopped.add("sshd");
        if (!s.syncthingRunning) stopped.add("syncthing");
        if (!s.autoRunning) stopped.add("op12_auto");
        return stopped;
    }
}
