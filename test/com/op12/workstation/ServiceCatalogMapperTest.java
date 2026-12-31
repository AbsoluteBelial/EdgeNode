package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.List;
import java.util.Locale;

public final class ServiceCatalogMapperTest {
    private static final String BASELINE = String.join("\n",
            "SERIAL=TEST0001",
            "MODEL=PJD110",
            "ANDROID=16",
            "TS_IP=100.64.0.10",
            "D_SSHD=11514",
            "D_SYNCTHING=8752",
            "D_FILESHARE=",
            "D_AUTO=686",
            "D_GUARD=588",
            "ST_ID=EXAMPLE-TEST",
            "PERF_MODE=daily",
            "THROTTLED=0",
            "BATT_CAP=77",
            "BATT_STAT=Not charging",
            "SHELL_TEMP=31200",
            "BATT_TEMP=301",
            "DEB_VER=13.3",
            "DEB_MOUNTED=1",
            "DEB_SHM=1",
            "VDISP_ACTIVE=0",
            "FFMPEG_ACTIVE=0",
            "OBS_FILES=359",
            "MEDIA_IN=0",
            "MEDIA_OUT=0"
    );

    public static void registerAll() {
        TestRunner.run("ServiceCatalogMapper maps all 10 ported services into 3 professional groups", () -> {
            I18n.set(I18n.Lang.ZH);
            TelemetrySnapshot s = TelemetryParser.parse(BASELINE, "loopback", 1000L);
            List<ServiceItem> items = ServiceCatalogMapper.map(s);
            TestRunner.assertEquals(10, items.size(), "serviceCount");
            long runtime = items.stream().filter(i -> i.group == ServiceItem.Group.RUNTIME).count();
            long pipeline = items.stream().filter(i -> i.group == ServiceItem.Group.PIPELINE).count();
            long governance = items.stream().filter(i -> i.group == ServiceItem.Group.GOVERNANCE).count();
            TestRunner.assertEquals(3L, runtime, "runtimeGroup");
            TestRunner.assertEquals(4L, pipeline, "pipelineGroup");
            TestRunner.assertEquals(3L, governance, "governanceGroup");
            TestRunner.assertEquals(6, ServiceCatalogMapper.countOnline(s), "onlineCount");
        });

        TestRunner.run("ServiceCatalogMapper reflects active scrcpy, ffmpeg, thermal alert, and bilingual names", () -> {
            String activeRaw = BASELINE
                    .replace("VDISP_ACTIVE=0", "VDISP_ACTIVE=1")
                    .replace("FFMPEG_ACTIVE=0", "FFMPEG_ACTIVE=1")
                    .replace("THROTTLED=0", "THROTTLED=1")
                    .replace("D_FILESHARE=", "D_FILESHARE=9001");
            TelemetrySnapshot s = TelemetryParser.parse(activeRaw, "loopback", 2000L);

            I18n.set(I18n.Lang.EN);
            List<ServiceItem> items = ServiceCatalogMapper.map(s);
            ServiceItem desktop = TestFixtures.findService(items, "scrcpy");
            ServiceItem media = TestFixtures.findService(items, "mediacodec");
            ServiceItem guard = TestFixtures.findService(items, "guard");
            ServiceItem fs = TestFixtures.findService(items, "fileshare");

            TestRunner.assertEquals(ServiceItem.State.ACTIVE, desktop.state, "desktopActive");
            TestRunner.assertEquals(ServiceItem.State.ACTIVE, media.state, "mediaActive");
            TestRunner.assertEquals(ServiceItem.State.ALERT, guard.state, "guardAlert");
            TestRunner.assertEquals("svc:fileshare-stop", fs.actionKey, "fileshareStopAction");
            TestRunner.assertEquals("Tailscale File Gateway", fs.name, "englishServiceName");
            TestRunner.assertEquals("CORE RUNTIME", ServiceItem.Group.RUNTIME.title(), "englishGroupTitle");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("ServiceCatalogMapper marks offline daemons STOPPED with start recovery action", () -> {
            String downRaw = BASELINE.replace("D_SSHD=11514", "D_SSHD=");
            TelemetrySnapshot s = TelemetryParser.parse(downRaw, "loopback", 3000L);
            ServiceItem sshd = TestFixtures.findService(s, "sshd");
            TestRunner.assertEquals(ServiceItem.State.STOPPED, sshd.state, "sshdStopped");
            TestRunner.assertEquals("svc:sshd-start", sshd.actionKey, "sshdStartAction");
        });

        TestRunner.run("DiagnosticsFormatter renders N/A for missing v2 sentinels without leaking IP or Serial", () -> {
            I18n.set(I18n.Lang.EN);
            String missingV2Raw = String.join("\n",
                    "SCHEMA=2",
                    "SERIAL=SECRET_SERIAL_99",
                    "MODEL=PJD110",
                    "ANDROID=16",
                    "UPTIME=1200",
                    "TS_IP=100.64.0.99",
                    "PERF_MODE=daily",
                    "BATT_CAP=80",
                    "BATT_STAT=Not charging",
                    "BATT_TEMP=301",
                    "SHELL_TEMP=31200",
                    "P0_MAX=2265600",
                    "P2_MAX=2803200",
                    "P5_MAX=3148800",
                    "P7_MAX=3302400",
                    "MEM_INFO=MemTotal=16777216 MemAvailable=8388608",
                    "UFS_INFO=256G 64G 192G 25%",
                    "OBS_FILES=120",
                    "DEB_VER=13.3",
                    "DEB_MOUNTED=1",
                    "DEB_STATUS_V=1",
                    "DEB_STATE=READY",
                    "DEB_CORE_READY=1",
                    "DEB_WORKSPACE_READY=1",
                    "DEB_VAULT_READY=1",
                    "DEB_REASON=all_7_mounts_verified",
                    "WATCH_CAP=1",
                    "WATCH_ALIVE=1",
                    "WATCH_ENABLED=1",
                    "WATCH_MODE=enforce",
                    "WATCH_CYCLES=5"
            );
            TelemetrySnapshot s = TelemetryParser.parse(missingV2Raw, "loopback", 4000L);
            String report = DiagnosticsFormatter.format(s);
            TestRunner.assertFalse(report.contains("-0.00"), "noNegZeroFloat");
            TestRunner.assertFalse(report.contains("-0.0C"), "noNegZeroTemp");
            TestRunner.assertFalse(report.contains("-1%"), "noNegOnePct");
            TestRunner.assertFalse(report.contains("-1s"), "noNegOneSec");
            TestRunner.assertFalse(report.contains("-1"), "noNegOneSentinel");
            TestRunner.assertTrue(report.contains("N/A"), "usesNaPlaceholder");
            TestRunner.assertFalse(report.contains("100.64.0.99"), "noTailscaleIp");
            TestRunner.assertFalse(report.contains("SECRET_SERIAL_99"), "noSerial");
            TestRunner.assertFalse(report.contains("Serial:"), "noSerialHeader");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("DiagnosticsFormatter preserves valid zero metrics without converting them to N/A", () -> {
            I18n.set(I18n.Lang.EN);
            String zeroV2Raw = String.join("\n",
                    "SCHEMA=2",
                    "SERIAL=TEST0001",
                    "MODEL=PJD110",
                    "ANDROID=16",
                    "UPTIME=600",
                    "PERF_MODE=daily",
                    "BATT_CAP=80",
                    "BATT_STAT=Not charging",
                    "BATT_TEMP=300",
                    "SHELL_TEMP=31000",
                    "P0_CUR=0",
                    "P2_CUR=0",
                    "P5_CUR=0",
                    "P7_CUR=0",
                    "P0_MAX=2265600",
                    "P2_MAX=2803200",
                    "P5_MAX=3148800",
                    "P7_MAX=3302400",
                    "SOC_TEMP=0",
                    "SHELL_SENSOR=skin",
                    "GPU_BUSY=0",
                    "ZRAM_RAM=0",
                    "PSI_MEM=0",
                    "OBS_CONFLICTS=0",
                    "OBS_FILES=0",
                    "VAULT_READY=1",
                    "AGE_services=0",
                    "AGE_storage=0",
                    "DEB_VER=13.3",
                    "DEB_MOUNTED=0",
                    "DEB_STATUS_V=1",
                    "DEB_STATE=IDLE",
                    "DEB_CORE_READY=0",
                    "DEB_WORKSPACE_READY=0",
                    "DEB_VAULT_READY=0",
                    "DEB_ACTIVE=0",
                    "DEB_REASON=unmounted",
                    "WATCH_CAP=1",
                    "WATCH_ALIVE=1",
                    "WATCH_ENABLED=1",
                    "WATCH_MODE=enforce",
                    "WATCH_AGE=0",
                    "WATCH_CYCLES=0"
            );
            TelemetrySnapshot s = TelemetryParser.parse(zeroV2Raw, "loopback", 5000L);
            String report = DiagnosticsFormatter.format(s);
            TestRunner.assertFalse(report.contains("N/A"), "validZerosNotNa");
            TestRunner.assertTrue(report.contains("GPU load=0%"), "zeroGpuLoad");
            TestRunner.assertTrue(report.contains("ZRAM physical=0.00 GiB"), "zeroZram");
            TestRunner.assertTrue(report.contains("PSI=0.00%"), "zeroPsi");
            TestRunner.assertTrue(report.contains("conflicts=0"), "zeroConflicts");
            TestRunner.assertTrue(report.contains("Service age=0s storage=0s"), "zeroAges");
            TestRunner.assertTrue(report.contains("active=0") || report.contains("procs=0"), "zeroDebianProcs");
            String watchdogLine = findLine(report, "Watchdog:");
            TestRunner.assertTrue(watchdogLine != null && watchdogLine.contains("age=0s"), "zeroWatchdogAge");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("ServiceCatalogMapper.countOnline and DiagnosticsFormatter handle fresh vs stale v2 services", () -> {
            I18n.set(I18n.Lang.EN);
            TestRunner.assertEquals(0, ServiceCatalogMapper.countOnline(null), "nullSnapshotCount");

            String v2FreshRaw = String.join("\n",
                    "SCHEMA=2",
                    "SERIAL=TEST0001",
                    "MODEL=PJD110",
                    "ANDROID=16",
                    "TS_IP=100.64.0.10",
                    "D_SSHD=11514",
                    "SSH_READY=1",
                    "D_SYNCTHING=8752",
                    "SYNC_READY=1",
                    "D_FILESHARE=9001",
                    "D_AUTO=686",
                    "D_GUARD=588",
                    "DEB_VER=13.3",
                    "DEB_MOUNTED=1",
                    "DEB_STATUS_V=1",
                    "DEB_STATE=READY",
                    "DEB_CORE_READY=1",
                    "DEB_WORKSPACE_READY=1",
                    "DEB_VAULT_READY=1",
                    "DEB_ACTIVE=0",
                    "VAULT_READY=1",
                    "OBS_FILES=359",
                    "AGE_services=15",
                    "AGE_storage=10"
            );
            TelemetrySnapshot freshSnap = TelemetryParser.parse(v2FreshRaw, "loopback", 6000L);
            TestRunner.assertEquals(7, ServiceCatalogMapper.countOnline(freshSnap), "freshV2OnlineCount");

            String staleAllRaw = v2FreshRaw
                    .replace("AGE_services=15", "AGE_services=16")
                    .replace("AGE_storage=10", "AGE_storage=121");
            TelemetrySnapshot staleAll = TelemetryParser.parse(staleAllRaw, "loopback", 7000L);
            TestRunner.assertEquals(0, ServiceCatalogMapper.countOnline(staleAll), "staleAllZeroOnline");

            String staleSvcFreshVaultRaw = v2FreshRaw
                    .replace("AGE_services=15", "AGE_services=16")
                    .replace("AGE_storage=10", "AGE_storage=5");
            TelemetrySnapshot staleSvcFreshVault = TelemetryParser.parse(staleSvcFreshVaultRaw, "loopback", 8000L);
            TestRunner.assertEquals(1, ServiceCatalogMapper.countOnline(staleSvcFreshVault), "staleServicesCountsOnlyFreshVault");

            String staleReport = DiagnosticsFormatter.format(staleSvcFreshVault);
            String activeNodesLine = findLine(staleReport, "Active Nodes");
            TestRunner.assertTrue(activeNodesLine != null, "hasActiveNodesLine");
            String lowerActive = activeNodesLine.toLowerCase(Locale.US);
            TestRunner.assertTrue(lowerActive.contains("stale") || lowerActive.contains("refresh"), "staleActiveNodesMarker");
            TestRunner.assertFalse(activeNodesLine.contains("4/9") || activeNodesLine.contains("5/9")
                    || activeNodesLine.contains("6/9") || activeNodesLine.contains("7/9"), "noStaleNodeCount");

            String daemonsLine = findLine(staleReport, "Daemons:");
            TestRunner.assertTrue(daemonsLine != null, "hasDaemonsLine");
            String lowerDaemons = daemonsLine.toLowerCase(Locale.US);
            TestRunner.assertTrue(lowerDaemons.contains("stale") || lowerDaemons.contains("refresh"), "staleDaemonsMarker");
            TestRunner.assertFalse(lowerDaemons.contains("mounted"), "noFakeMountedWhenStale");
            TestRunner.assertFalse(lowerDaemons.contains("=on"), "noFakeOnWhenStale");
            TestRunner.assertFalse(lowerDaemons.contains("=off"), "noFakeOffWhenStale");
            TestRunner.assertFalse(lowerDaemons.contains("=up"), "noFakeUpWhenStale");
            TestRunner.assertFalse(lowerDaemons.contains("=down"), "noFakeDownWhenStale");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("ServiceCatalogMapper omits placeholder :8088 endpoint on fileshare when TS_IP is unavailable", () -> {
            try {
                String emptyIpRaw = BASELINE.replace("TS_IP=100.64.0.10", "TS_IP=");
                String dashIpRaw = BASELINE.replace("TS_IP=100.64.0.10", "TS_IP=—");
                for (I18n.Lang lang : I18n.Lang.values()) {
                    I18n.set(lang);
                    ServiceItem fsEmpty = TestFixtures.findService(TelemetryParser.parse(emptyIpRaw, "loopback", 9000L), "fileshare");
                    TestRunner.assertFalse(fsEmpty.summary.contains("—:8088"), lang + ":emptyNoPlaceholderHost");
                    TestRunner.assertFalse(fsEmpty.summary.contains(":8088"), lang + ":emptyNoColon8088");

                    ServiceItem fsDash = TestFixtures.findService(TelemetryParser.parse(dashIpRaw, "loopback", 9100L), "fileshare");
                    TestRunner.assertFalse(fsDash.summary.contains("—:8088"), lang + ":dashNoPlaceholderHost");
                    TestRunner.assertFalse(fsDash.summary.contains(":8088"), lang + ":dashNoColon8088");
                }
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceCatalogMapper aligns scrcpy summary with actual vdisplay and desktop lease signals", () -> {
            try {
                String vdispOnlyRaw = BASELINE.replace("VDISP_ACTIVE=0", "VDISP_ACTIVE=1") + "\nPERF_LEASES=";
                String leaseOnlyRaw = BASELINE + "\nPERF_LEASES=desktop";
                TelemetrySnapshot vdispOnly = TelemetryParser.parse(vdispOnlyRaw, "loopback", 9200L);
                TelemetrySnapshot leaseOnly = TelemetryParser.parse(leaseOnlyRaw, "loopback", 9300L);

                I18n.set(I18n.Lang.ZH);
                ServiceItem zhVdisp = TestFixtures.findService(vdispOnly, "scrcpy");
                TestRunner.assertEquals(ServiceItem.State.ACTIVE, zhVdisp.state, "zhVdispActiveState");
                TestRunner.assertFalse(zhVdisp.summary.contains("已持有工作站租约"), "zhVdispNoFalseLeaseClaim");
                ServiceItem zhLease = TestFixtures.findService(leaseOnly, "scrcpy");
                TestRunner.assertEquals(ServiceItem.State.ACTIVE, zhLease.state, "zhLeaseActiveState");
                TestRunner.assertFalse(zhLease.summary.contains("虚拟屏活跃"), "zhLeaseNoFalseVdispClaim");

                I18n.set(I18n.Lang.EN);
                ServiceItem enVdisp = TestFixtures.findService(vdispOnly, "scrcpy");
                TestRunner.assertEquals(ServiceItem.State.ACTIVE, enVdisp.state, "enVdispActiveState");
                TestRunner.assertFalse(enVdisp.summary.contains("lease held"), "enVdispNoFalseLeaseClaim");
                ServiceItem enLease = TestFixtures.findService(leaseOnly, "scrcpy");
                TestRunner.assertEquals(ServiceItem.State.ACTIVE, enLease.state, "enLeaseActiveState");
                TestRunner.assertFalse(enLease.summary.contains("Virtual display active"), "enLeaseNoFalseVdispClaim");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceCatalogMapper masks raw Tailscale IP and Syncthing ID and respects Shizuku and EDGENODE capabilities", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(BASELINE + "\nSTACK=SHIZUKU_SHELL\nD_SSHD=\nD_AUTO=", "loopback", 9500L);
            List<ServiceItem> items = ServiceCatalogMapper.map(s);
            for (ServiceItem item : items) {
                TestRunner.assertFalse(item.summary.contains("100.64.0.10"), "noRawIpSummary:" + item.id);
                TestRunner.assertFalse(item.detail.contains("100.64.0.10"), "noRawIpDetail:" + item.id);
                TestRunner.assertFalse(item.detail.contains("EXAMPLE-TEST"), "noRawStIdDetail:" + item.id);
            }
            ServiceItem sshd = TestFixtures.findService(items, "sshd");
            TestRunner.assertEquals("app:com.termux", sshd.actionKey, "shizukuSshdManualTermux");
            ServiceItem auto = TestFixtures.findService(items, "op12_auto");
            TestRunner.assertEquals("", auto.actionKey, "shizukuAutoNoRootAction");
            ServiceItem shizDeb = TestFixtures.findService(items, "debian");
            TestRunner.assertEquals(ServiceItem.State.IDLE, shizDeb.state, "shizukuDebIdleNotFault");

            // Universal EDGENODE Debian: on-demand private ns (DEB_MOUNTED=0 is IDLE/ready, not error)
            TelemetrySnapshot edge = TelemetryParser.parse(
                    BASELINE.replace("DEB_MOUNTED=1", "DEB_MOUNTED=0").replace("DEB_SHM=1", "DEB_SHM=0") + "\nSTACK=EDGENODE",
                    "loopback", 9600L);
            ServiceItem edgeDeb = TestFixtures.findService(edge, "debian");
            TestRunner.assertEquals(ServiceItem.State.IDLE, edgeDeb.state, "edgeDebOnDemandIdle");
            TestRunner.assertEquals("detail:debian", edgeDeb.actionKey, "edgeDebManageAction");
        });
    }

    private static String findLine(String text, String needle) {
        for (String line : text.split("\\r?\\n")) {
            if (line.contains(needle)) {
                return line;
            }
        }
        return null;
    }
}
