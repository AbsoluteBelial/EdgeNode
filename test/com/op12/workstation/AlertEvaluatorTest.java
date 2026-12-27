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
        });
    }
}
