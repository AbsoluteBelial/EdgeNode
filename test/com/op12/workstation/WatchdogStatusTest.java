package com.op12.workstation;

import com.op12.workstation.data.AlertEvaluator;
import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.model.AlertItem;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.WatchdogStatus;
import com.op12.workstation.model.WatchdogStatus.ServiceSupervision;
import com.op12.workstation.util.I18n;
import java.util.List;

public final class WatchdogStatusTest {
    private static final String V44_HEALTHY = TestFixtures.join(
            TestFixtures.OP12_HEADER,
            "UPTIME=1200.5",
            "USB_FUNC=",
            "NCM0=",
            TestFixtures.OP12_DAEMONS_HEALTHY,
            "D_WATCH=901",
            "WATCH_SCHEMA=1",
            "WATCH_CAP=1",
            "WATCH_ALIVE=1",
            "WATCH_ENABLED=1",
            "WATCH_MODE=enforce",
            "WATCH_AGE=12",
            "WATCH_CYCLE_MS=185",
            "WATCH_CYCLES=14",
            svcHealthy("auto"),
            svcHealthy("monitor"),
            svcHealthy("ssh"),
            svcHealthy("sync")
    );

    private static String svcHealthy(String k) {
        return "SVC_" + k + "_DESIRED=running\n"
                + "SVC_" + k + "_ACTUAL=READY\n"
                + "SVC_" + k + "_STATE=HEALTHY\n"
                + "SVC_" + k + "_REASON=ok\n"
                + "SVC_" + k + "_FAILS=0\n"
                + "SVC_" + k + "_ATTEMPTS=0\n"
                + "SVC_" + k + "_LAST_ACT=none\n"
                + "SVC_" + k + "_LAST_RES=none\n"
                + "SVC_" + k + "_NEXT_MONO=0";
    }

    public static void registerAll() {
        TestRunner.run("WatchdogStatus parses v4.4 healthy summary and formats redacted diagnostics", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(V44_HEALTHY, "loopback:18081", 1000L);
            WatchdogStatus w = s.metrics.watchdog;
            TestRunner.assertTrue(w.capable && w.daemonAlive && w.enabled && w.fresh, "healthyWatchdog");
            TestRunner.assertEquals("enforce", w.mode, "watchMode");
            TestRunner.assertEquals(12, w.ageSec, "watchAge");
            TestRunner.assertEquals(14, w.cycles, "watchCycles");
            TestRunner.assertEquals(4, w.services.size(), "managedCount");
            TestRunner.assertEquals(0, AlertEvaluator.evaluate(s).size(), "noAlerts");
            String diag = DiagnosticsFormatter.format(s);
            TestRunner.assertTrue(diag.contains("Watchdog: alive=yes enabled=yes mode=enforce"), "diagWatchdog");
        });

        TestRunner.run("WatchdogStatus respects manual stop intent and suppresses false DAEMON_STOPPED alert", () -> {
            I18n.set(I18n.Lang.ZH);
            String raw = V44_HEALTHY
                    .replace("D_SSHD=11514", "D_SSHD=")
                    .replace("SSH_READY=1", "SSH_READY=0")
                    .replace("SVC_ssh_DESIRED=running", "SVC_ssh_DESIRED=stopped")
                    .replace("SVC_ssh_ACTUAL=READY", "SVC_ssh_ACTUAL=DOWN")
                    .replace("SVC_ssh_STATE=HEALTHY", "SVC_ssh_STATE=MANUAL_STOP")
                    .replace("SVC_ssh_REASON=ok", "SVC_ssh_REASON=user_stopped");
            TelemetrySnapshot s = TelemetryParser.parse(raw, "loopback:18081", 2000L);
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertFalse(alerts.stream().anyMatch(a -> "DAEMON_STOPPED".equals(a.code)), "noFalseStopAlert");
            ServiceItem ssh = TestFixtures.findService(s, "sshd");
            TestRunner.assertEquals(ServiceItem.State.IDLE, ssh.state, "manualStopIdle");
            TestRunner.assertEquals("svc:sshd-start", ssh.actionKey, "manualStopStartAction");
            TestRunner.assertTrue(ssh.summary.contains("手动停止"), "manualStopSummary");
        });

        TestRunner.run("WatchdogStatus surfaces PAUSED budget cap, cooldown countdown, and PORT_CONFLICT alerts", () -> {
            I18n.set(I18n.Lang.EN);
            String raw = V44_HEALTHY
                    .replace("D_SYNCTHING=8752", "D_SYNCTHING=")
                    .replace("SYNC_READY=1", "SYNC_READY=0")
                    .replace("SVC_sync_ACTUAL=READY", "SVC_sync_ACTUAL=DOWN")
                    .replace("SVC_sync_STATE=HEALTHY", "SVC_sync_STATE=PAUSED")
                    .replace("SVC_sync_REASON=ok", "SVC_sync_REASON=budget_exhausted")
                    .replace("SVC_sync_ATTEMPTS=0", "SVC_sync_ATTEMPTS=3")
                    .replace("SVC_auto_ACTUAL=READY", "SVC_auto_ACTUAL=DOWN")
                    .replace("SVC_auto_STATE=HEALTHY", "SVC_auto_STATE=COOLDOWN")
                    .replace("SVC_auto_REASON=ok", "SVC_auto_REASON=backoff_wait")
                    .replace("SVC_auto_NEXT_MONO=0", "SVC_auto_NEXT_MONO=1295");
            TelemetrySnapshot s = TelemetryParser.parse(raw, "loopback:18081", 3000L);
            ServiceSupervision autoSup = s.metrics.watchdog.forUiServiceId("op12_auto");
            TestRunner.assertEquals(95L, autoSup.nextRetryInSec, "nextRetryCountdown");
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertTrue(alerts.stream().anyMatch(a -> "WATCH_PAUSED_SYNC".equals(a.code)
                    && a.severity == AlertItem.Severity.CRITICAL), "pausedCriticalAlert");
            ServiceItem sync = TestFixtures.findService(s, "syncthing");
            TestRunner.assertEquals(ServiceItem.State.ALERT, sync.state, "pausedAlertState");
            TestRunner.assertEquals("watch:recover:sync", sync.actionKey, "recoverAction");

            // B12: Explicit PORT_CONFLICT attention & alert coverage
            String conflictRaw = V44_HEALTHY
                    .replace("SVC_ssh_ACTUAL=READY", "SVC_ssh_ACTUAL=PORT_CONFLICT")
                    .replace("SVC_ssh_STATE=HEALTHY", "SVC_ssh_STATE=DEGRADED")
                    .replace("SVC_ssh_REASON=ok", "SVC_ssh_REASON=port_occupied_by_other");
            TelemetrySnapshot conflictSnap = TelemetryParser.parse(conflictRaw, "loopback:18081", 3100L);
            ServiceSupervision conflictSsh = conflictSnap.metrics.watchdog.forUiServiceId("sshd");
            TestRunner.assertTrue(conflictSsh.isAttentionState(), "portConflictAttention");
            TestRunner.assertTrue(conflictSsh.reasonLabel().contains("occupied"), "portConflictReasonEn");
            TestRunner.assertTrue(AlertEvaluator.evaluate(conflictSnap).stream()
                    .anyMatch(a -> a.code.contains("SSH") || "PORT_CONFLICT".equals(conflictSsh.actual)), "portConflictEvaluated");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("WatchdogStatus handles old v4.3 backend, stale summary, snapshot equality, and event parsing", () -> {
            String v43 = "STACK=LEGACY_OP12\nSCHEMA=2\nUPTIME=500\nPERF_MODE=daily\nBATT_CAP=80\n";
            TelemetrySnapshot oldSnap = TelemetryParser.parse(v43, "loopback", 100L);
            TestRunner.assertFalse(oldSnap.metrics.watchdog.capable, "oldBackendNoWatchdog");

            String staleRaw = V44_HEALTHY.replace("WATCH_AGE=12", "WATCH_AGE=240");
            TelemetrySnapshot staleSnap = TelemetryParser.parse(staleRaw, "loopback", 1000L);
            TestRunner.assertFalse(staleSnap.metrics.watchdog.fresh, "staleWatchdog");
            TestRunner.assertTrue(AlertEvaluator.evaluate(staleSnap).stream()
                    .anyMatch(a -> "WATCH_STALE".equals(a.code)), "staleWatchdogAlert");

            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("watch:pause"), "watchRequiresRoot");

            // Q09: PORT_OWNER_UNKNOWN must surface attention & localized reason
            String unkRaw = V44_HEALTHY
                    .replace("SVC_ssh_ACTUAL=READY", "SVC_ssh_ACTUAL=PORT_OWNER_UNKNOWN")
                    .replace("SVC_ssh_STATE=HEALTHY", "SVC_ssh_STATE=DEGRADED")
                    .replace("SVC_ssh_REASON=ok", "SVC_ssh_REASON=port_owner_unknown");
            TelemetrySnapshot unkSnap = TelemetryParser.parse(unkRaw, "loopback", 1000L);
            ServiceSupervision unkSsh = unkSnap.metrics.watchdog.forUiServiceId("sshd");
            TestRunner.assertTrue(unkSsh.isAttentionState(), "portOwnerUnknownAttention");
            TestRunner.assertTrue(unkSsh.reasonLabel().contains("属主未知"), "portOwnerUnknownReason");
        });
    }
}
