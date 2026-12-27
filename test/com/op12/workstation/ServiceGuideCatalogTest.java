package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.ServiceGuideCatalog;
import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.List;

public final class ServiceGuideCatalogTest {
    private static final String SAMPLE = String.join("\n",
            "SERIAL=TEST0001",
            "MODEL=PJD110",
            "ANDROID=16",
            "UPTIME=7200",
            "TS_IP=100.64.0.10",
            "D_SSHD=11514",
            "D_SYNCTHING=8752",
            "D_FILESHARE=",
            "D_AUTO=686",
            "D_GUARD=588",
            "ST_ID=EXAMPLE-TEST-ID",
            "PERF_MODE=daily",
            "THROTTLED=0",
            "BATT_CAP=80",
            "BATT_STAT=Not charging",
            "SHELL_TEMP=32500",
            "BATT_TEMP=310",
            "DEB_VER=13.3",
            "DEB_MOUNTED=1",
            "DEB_SHM=1",
            "OBS_FILES=359"
    );

    public static void registerAll() {
        TestRunner.run("ServiceGuideCatalog covers all 10 services in both ZH and EN", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(SAMPLE, "loopback", 1000L);
            for (I18n.Lang lang : I18n.Lang.values()) {
                I18n.set(lang);
                List<ServiceItem> items = ServiceCatalogMapper.map(s);
                for (ServiceItem item : items) {
                    ServiceGuide guide = ServiceGuideCatalog.forService(item.id, s);
                    TestRunner.assertEquals(item.id, guide.serviceId, lang + ":serviceId:" + item.id);
                    TestRunner.assertEquals(item.name, guide.title, lang + ":titleSync:" + item.id);
                    TestRunner.assertTrue(!guide.whatItIs.isEmpty(), lang + ":whatItIs:" + item.id);
                    TestRunner.assertTrue(guide.quickStartSteps.size() >= 2, lang + ":steps:" + item.id);
                }
            }
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("ServiceGuideCatalog provides 6 Debian presets including net/ports and Termux launch", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(SAMPLE, "loopback", 1000L);
            ServiceGuide deb = ServiceGuideCatalog.forService("debian", s);
            TestRunner.assertTrue(deb.supportsCustomDebian, "supportsCustomDebian");
            TestRunner.assertEquals(6, deb.presetCommands.size(), "debianPresets");
            TestRunner.assertTrue(
                    deb.presetCommands.stream().anyMatch(a -> "deb:net".equals(a.target)),
                    "debianNetPreset"
            );
            TestRunner.assertTrue(
                    deb.entryActions.stream().anyMatch(a -> a.type == ActionType.OPEN_APP && "com.termux".equals(a.target)),
                    "openTermuxAction"
            );
        });

        TestRunner.run("ServiceGuideCatalog exposes Syncthing log/restart, FileShare list, and SSHD restart", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(SAMPLE, "loopback", 1000L);
            ServiceGuide st = ServiceGuideCatalog.forService("syncthing", s);
            TestRunner.assertTrue(
                    st.entryActions.stream().anyMatch(a -> a.type == ActionType.OPEN_URL && "http://127.0.0.1:8384".equals(a.target)),
                    "syncthingWebUrl"
            );
            TestRunner.assertTrue(
                    st.entryActions.stream().anyMatch(a -> "log:syncthing".equals(a.target)),
                    "syncthingLog"
            );
            TestRunner.assertTrue(
                    st.entryActions.stream().anyMatch(a -> "svc:syncthing-restart".equals(a.target)),
                    "syncthingRestart"
            );

            ServiceGuide fs = ServiceGuideCatalog.forService("fileshare", s);
            TestRunner.assertTrue(
                    fs.entryActions.stream().anyMatch(a -> "fileshare:list".equals(a.target)),
                    "fileshareList"
            );

            ServiceGuide sshd = ServiceGuideCatalog.forService("sshd", s);
            TestRunner.assertTrue(
                    sshd.entryActions.stream().anyMatch(a -> "svc:sshd-restart".equals(a.target)),
                    "sshdRestart"
            );
        });

        TestRunner.run("I18n toggles cleanly between ZH and EN with localized profile labels", () -> {
            I18n.set(I18n.Lang.ZH);
            TestRunner.assertEquals("性能站", I18n.perfMode("workstation"), "zhPerf");
            TestRunner.assertEquals(I18n.Lang.EN, I18n.toggle(), "toggleToEn");
            TestRunner.assertEquals("Workstation", I18n.perfMode("workstation"), "enPerf");
            TestRunner.assertEquals(I18n.Lang.ZH, I18n.toggle(), "toggleBackZh");
        });

        TestRunner.run("DiagnosticsFormatter formats structured ServerBox-style health snapshot", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(SAMPLE, "loopback", 1000L);
            String report = DiagnosticsFormatter.format(s);
            TestRunner.assertTrue(report.contains("EdgeNode Diagnostics"), "diagHeader");
            TestRunner.assertTrue(report.contains("100.64.0.10"), "diagTailscale");
            TestRunner.assertTrue(report.contains("Alerts: NONE"), "diagHealthy");
        });
    }
}
