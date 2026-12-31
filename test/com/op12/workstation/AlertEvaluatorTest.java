package com.op12.workstation;

import com.op12.workstation.data.AlertEvaluator;
import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.model.AlertItem;
import com.op12.workstation.model.TelemetrySnapshot;
import java.util.List;

public final class AlertEvaluatorTest {
    private static final String HEALTHY_PAYLOAD = String.join("\n",
            "SERIAL=TEST0001",
            "USB_FUNC=",
            "NCM0=",
            "D_SSHD=101",
            "D_SYNCTHING=102",
            "D_AUTO=103",
            "D_GUARD=104",
            "THROTTLED=0",
            "BATT_CAP=78",
            "BATT_TEMP=310",
            "SHELL_TEMP=32000",
            "BATT_STAT=Not charging"
    );

    public static void registerAll() {
        TestRunner.run("AlertEvaluator returns empty list for healthy baseline snapshot", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(HEALTHY_PAYLOAD, "loopback", 1000L);
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertEquals(0, alerts.size(), "healthyAlerts");
        });

        TestRunner.run("AlertEvaluator emits CRITICAL alert when thermal guard throttles CPU", () -> {
            String raw = HEALTHY_PAYLOAD.replace("THROTTLED=0", "THROTTLED=1")
                    .replace("SHELL_TEMP=32000", "SHELL_TEMP=44200");
            TelemetrySnapshot s = TelemetryParser.parse(raw, "loopback", 1000L);
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertTrue(
                    alerts.stream().anyMatch(a -> a.severity == AlertItem.Severity.CRITICAL && "THERMAL_THROTTLE".equals(a.code)),
                    "thermalThrottleAlert"
            );
        });

        TestRunner.run("A warm skin reading alone is not a confirmed policy cap", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(HEALTHY_PAYLOAD + "\nSHELL_TEMP=45000\nTHROTTLED=0", "x", 2000);
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertTrue(alerts.stream().anyMatch(a -> "TEMP_HIGH".equals(a.code)), "skin warning");
            TestRunner.assertFalse(alerts.stream().anyMatch(a -> "THERMAL_THROTTLE".equals(a.code)), "not capped yet");
        });

        TestRunner.run("AlertEvaluator emits WARNING when USB drifts from No data transfer", () -> {
            String raw = HEALTHY_PAYLOAD.replace("USB_FUNC=", "USB_FUNC=ncm");
            TelemetrySnapshot s = TelemetryParser.parse(raw, "loopback", 1000L);
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertTrue(
                    alerts.stream().anyMatch(a -> a.severity == AlertItem.Severity.WARNING && "USB_DRIFT".equals(a.code)),
                    "usbDriftAlert"
            );
        });

        TestRunner.run("AlertEvaluator flags stopped critical daemons and low battery", () -> {
            String raw = HEALTHY_PAYLOAD
                    .replace("D_GUARD=104", "D_GUARD=")
                    .replace("D_SSHD=101", "D_SSHD=")
                    .replace("BATT_CAP=78", "BATT_CAP=18");
            TelemetrySnapshot s = TelemetryParser.parse(raw, "loopback", 1000L);
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertTrue(
                    alerts.stream().anyMatch(a -> "GUARD_STOPPED".equals(a.code)),
                    "guardStopped"
            );
            TestRunner.assertTrue(
                    alerts.stream().anyMatch(a -> "DAEMON_STOPPED".equals(a.code)),
                    "daemonStopped"
            );
            TestRunner.assertTrue(
                    alerts.stream().anyMatch(a -> "LOW_BATTERY".equals(a.code)),
                    "lowBattery"
            );
            AlertItem guardAlert = alerts.stream().filter(a -> "GUARD_STOPPED".equals(a.code)).findFirst().orElse(null);
            TestRunner.assertTrue(guardAlert != null && !guardAlert.detail.contains("oplus_charge_guard"), "neutralGuardAlert");
        });

        TestRunner.run("AlertEvaluator avoids false sshd/auto offline alerts on Shizuku non-Root stack", () -> {
            String shizukuRaw = String.join("\n",
                    "STACK=SHIZUKU_SHELL",
                    "USB_FUNC=",
                    "NCM0_UP=0",
                    "D_SSHD=",
                    "D_SYNCTHING=",
                    "D_AUTO=",
                    "D_GUARD=501",
                    "THROTTLED=0",
                    "BATT_CAP=82",
                    "BATT_TEMP=300",
                    "SHELL_TEMP=31000",
                    "BATT_STAT=Charging"
            );
            TelemetrySnapshot s = TelemetryParser.parse(shizukuRaw, "loopback", 2000L);
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertFalse(alerts.stream().anyMatch(a -> "DAEMON_STOPPED".equals(a.code)), "noFalseDaemonAlarmOnShizuku");
        });
    }
}
