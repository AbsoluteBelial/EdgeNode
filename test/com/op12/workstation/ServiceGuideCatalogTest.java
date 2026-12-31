package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.ServiceGuideCatalog;
import com.op12.workstation.model.DeviceMetrics;
import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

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
            TestRunner.assertTrue(report.contains("Tailscale=connected"), "diagTailscale");
            TestRunner.assertFalse(report.contains("100.64.0.10") || report.contains("Serial:"), "redacted diagnostics");
            TestRunner.assertTrue(report.contains("Alerts: NONE"), "diagHealthy");
        });

        TestRunner.run("ServiceGuideCatalog omits placeholder Tailscale endpoints for fileshare when IP is unavailable", () -> {
            I18n.Lang prev = I18n.get();
            try {
                String[] invalidIps = new String[] { "", "   ", "—" };
                for (I18n.Lang lang : I18n.Lang.values()) {
                    I18n.set(lang);

                    assertFileshareMissingIp(
                            ServiceGuideCatalog.forService("fileshare", null),
                            false, lang, lang + ":null"
                    );

                    for (String ip : invalidIps) {
                        for (boolean running : new boolean[] { false, true }) {
                            TelemetrySnapshot s = snapshotWithTailscaleIp(ip, running);
                            String tag = lang + ":ip='" + ip + "':run=" + running;
                            assertFileshareMissingIp(
                                    ServiceGuideCatalog.forService("fileshare", s),
                                    running, lang, tag
                            );
                        }
                    }
                }
            } finally {
                I18n.set(prev);
            }
        });

        TestRunner.run("ServiceGuideCatalog omits placeholder Tailscale commands for sshd when IP is unavailable", () -> {
            I18n.Lang prev = I18n.get();
            try {
                String[] invalidIps = new String[] { "", "   ", "—" };
                for (I18n.Lang lang : I18n.Lang.values()) {
                    I18n.set(lang);

                    assertSshdMissingIp(
                            ServiceGuideCatalog.forService("sshd", null),
                            false, lang, lang + ":null"
                    );

                    for (String ip : invalidIps) {
                        for (boolean running : new boolean[] { false, true }) {
                            TelemetrySnapshot s = snapshotWithTailscaleIp(ip, running);
                            String tag = lang + ":ip='" + ip + "':run=" + running;
                            assertSshdMissingIp(
                                    ServiceGuideCatalog.forService("sshd", s),
                                    running, lang, tag
                            );
                        }
                    }
                }
            } finally {
                I18n.set(prev);
            }
        });

        TestRunner.run("ServiceGuideCatalog keeps Tailscale URLs and SSH commands when IP is valid", () -> {
            I18n.Lang prev = I18n.get();
            try {
                TelemetrySnapshot s = TelemetryParser.parse(SAMPLE, "loopback", 1000L);
                for (I18n.Lang lang : I18n.Lang.values()) {
                    I18n.set(lang);
                    ServiceGuide fs = ServiceGuideCatalog.forService("fileshare", s);
                    TestRunner.assertTrue(
                            fs.entryActions.stream().anyMatch(a -> a.type == ActionType.OPEN_URL && "http://100.64.0.10:8088".equals(a.target)),
                            lang + ":fileshareValidOpenUrl"
                    );
                    TestRunner.assertTrue(
                            fs.entryActions.stream().anyMatch(a -> a.type == ActionType.COPY_TEXT && "http://100.64.0.10:8088".equals(a.target)),
                            lang + ":fileshareValidCopyUrl"
                    );
                    // Guide prose must NOT display raw Tailscale IP inline while explicit action targets keep it
                    TestRunner.assertFalse(fs.whatItIs.contains("100.64.0.10"), lang + ":fileshareProseRedactsIp");
                    for (String stp : fs.quickStartSteps) {
                        TestRunner.assertFalse(stp.contains("100.64.0.10"), lang + ":fileshareStepRedactsIp");
                    }

                    ServiceGuide sshd = ServiceGuideCatalog.forService("sshd", s);
                    TestRunner.assertTrue(
                            sshd.entryActions.stream().anyMatch(a -> a.type == ActionType.COPY_TEXT && "ssh -p 8022 100.64.0.10".equals(a.target)),
                            lang + ":sshdValidCopyMesh"
                    );
                    for (String stp : sshd.quickStartSteps) {
                        TestRunner.assertFalse(stp.contains("100.64.0.10"), lang + ":sshdStepRedactsIp");
                    }

                    // Shizuku stack must not expose Root-only sshd/auto controls
                    ServiceGuide shzSsh = ServiceGuideCatalog.forService("sshd", s, com.op12.workstation.domain.BootstrapPlan.StackMode.SHIZUKU_SHELL);
                    TestRunner.assertFalse(
                            shzSsh.entryActions.stream().anyMatch(a -> a.target.startsWith("svc:sshd")),
                            lang + ":shizukuNoRootSshdAction"
                    );
                    ServiceGuide shzAuto = ServiceGuideCatalog.forService("op12_auto", s, com.op12.workstation.domain.BootstrapPlan.StackMode.SHIZUKU_SHELL);
                    TestRunner.assertEquals(0, shzAuto.entryActions.size(), lang + ":shizukuNoAutoActions");
                }
            } finally {
                I18n.set(prev);
            }
        });

        TestRunner.run("ServiceGuideCatalog keeps deb:umount action without misleading Safe Unmount label", () -> {
            try {
                TelemetrySnapshot s = TelemetryParser.parse(SAMPLE, "loopback", 1000L);
                for (I18n.Lang lang : I18n.Lang.values()) {
                    I18n.set(lang);
                    ServiceGuide deb = ServiceGuideCatalog.forService("debian", s);
                    EntryAction umount = deb.entryActions.stream()
                            .filter(a -> "deb:umount".equals(a.target))
                            .findFirst()
                            .orElse(null);
                    TestRunner.assertTrue(umount != null, lang + ":hasDebUmount");
                    if (umount != null) {
                        TestRunner.assertFalse(umount.label.contains("安全卸载"), lang + ":noMisleadingZhLabel");
                        TestRunner.assertFalse(umount.label.contains("Safe Unmount"), lang + ":noMisleadingEnLabel");
                    }
                }
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });
    }

    private static TelemetrySnapshot snapshotWithTailscaleIp(String tailscaleIp, boolean running) {
        return new TelemetrySnapshot(
                1000L, "loopback", "TEST0001", "PJD110", "16", 7200L,
                "", true, tailscaleIp,
                running, true, running, true, true, "EXAMPLE-TEST-ID",
                "daily", "", Collections.emptyList(), false,
                0.0, 0.0, 0.0, 0.0, 0, 0, 0, "0.00", false, "0",
                31.0, 32.5, 80, "Not charging", "13.3", true, true,
                false, false, 16000, 4000, 4096, 0, "1000G", "200G", "800G", 20, 359, 0, 0,
                new DeviceMetrics(Collections.emptyMap())
        );
    }

    private static void assertFileshareMissingIp(ServiceGuide fs, boolean running, I18n.Lang lang, String tag) {
        assertNoBrokenFileshareUrl(fs.whatItIs, tag + ":whatItIs");
        assertNoBrokenFileshareUrl(fs.whenToUse, tag + ":whenToUse");
        for (int i = 0; i < fs.quickStartSteps.size(); i++) {
            assertNoBrokenFileshareUrl(fs.quickStartSteps.get(i), tag + ":step" + i);
        }
        for (EntryAction action : fs.entryActions) {
            assertNoBrokenFileshareUrl(action.label, tag + ":actionLabel");
            assertNoBrokenFileshareUrl(action.target, tag + ":actionTarget");
        }

        TestRunner.assertFalse(
                fs.entryActions.stream().anyMatch(a -> a.type == ActionType.OPEN_URL),
                tag + ":noInvalidOpenUrl"
        );
        TestRunner.assertFalse(
                fs.entryActions.stream().anyMatch(a -> a.type == ActionType.COPY_TEXT
                        && (a.target.trim().isEmpty() || a.target.contains("—") || a.target.contains(":8088") || a.target.contains("http://"))),
                tag + ":noInvalidCopyUrl"
        );

        String copy = fs.whatItIs + "\n" + fs.whenToUse + "\n" + String.join("\n", fs.quickStartSteps);
        TestRunner.assertTrue(containsTailscaleWaitingPrompt(copy, lang), tag + ":waitTailscalePrompt");

        String expectedSvc = running ? "svc:fileshare-stop" : "svc:fileshare-start";
        TestRunner.assertTrue(
                fs.entryActions.stream().anyMatch(a -> a.type == ActionType.ROOT_ACTION && expectedSvc.equals(a.target)),
                tag + ":fileshareSvcAction"
        );
        TestRunner.assertTrue(
                fs.entryActions.stream().anyMatch(a -> a.type == ActionType.ROOT_ACTION && "fileshare:list".equals(a.target)),
                tag + ":fileshareListAction"
        );
    }

    private static void assertSshdMissingIp(ServiceGuide sshd, boolean running, I18n.Lang lang, String tag) {
        assertNoBrokenSshCommand(sshd.whatItIs, tag + ":whatItIs");
        assertNoBrokenSshCommand(sshd.whenToUse, tag + ":whenToUse");
        for (int i = 0; i < sshd.quickStartSteps.size(); i++) {
            assertNoBrokenSshCommand(sshd.quickStartSteps.get(i), tag + ":step" + i);
        }
        for (EntryAction action : sshd.entryActions) {
            assertNoBrokenSshCommand(action.label, tag + ":actionLabel");
            assertNoBrokenSshCommand(action.target, tag + ":actionTarget");
        }

        TestRunner.assertFalse(
                sshd.entryActions.stream().anyMatch(a -> a.type == ActionType.COPY_TEXT
                        && a.target.startsWith("ssh -p 8022")
                        && !"ssh -p 8022 127.0.0.1".equals(a.target)),
                tag + ":noInvalidWirelessCopy"
        );

        String copy = sshd.whatItIs + "\n" + sshd.whenToUse + "\n" + String.join("\n", sshd.quickStartSteps);
        TestRunner.assertTrue(containsTailscaleWaitingPrompt(copy, lang), tag + ":waitTailscalePrompt");

        TestRunner.assertTrue(
                sshd.entryActions.stream().anyMatch(a -> a.type == ActionType.COPY_TEXT
                        && ("op12-ctl ssh".equals(a.target) || "ssh -p 8022 127.0.0.1".equals(a.target))),
                tag + ":localOrUsbAction"
        );
        String expectedSvc = running ? "svc:sshd-restart" : "svc:sshd-start";
        TestRunner.assertTrue(
                sshd.entryActions.stream().anyMatch(a -> a.type == ActionType.ROOT_ACTION && expectedSvc.equals(a.target)),
                tag + ":sshdSvcAction"
        );
        TestRunner.assertTrue(
                sshd.entryActions.stream().anyMatch(a -> a.type == ActionType.ROOT_ACTION && "svc:sshd-stop".equals(a.target)),
                tag + ":sshdStopAction"
        );
    }

    private static void assertNoBrokenFileshareUrl(String text, String label) {
        TestRunner.assertFalse(text.contains("http://—:8088"), label + ":placeholderUrl");
        TestRunner.assertFalse(text.contains(":8088"), label + ":colon8088");
        TestRunner.assertFalse(text.contains("http://"), label + ":httpScheme");
    }

    private static void assertNoBrokenSshCommand(String text, String label) {
        TestRunner.assertFalse(text.contains("ssh -p 8022 —"), label + ":placeholderSsh");
        TestRunner.assertFalse(text.matches("(?s).*ssh -p 8022\\s*[。.].*"), label + ":blankHostSshPunct");
        TestRunner.assertFalse(text.trim().endsWith("ssh -p 8022"), label + ":trailingBlankSsh");
    }

    private static boolean containsTailscaleWaitingPrompt(String text, I18n.Lang lang) {
        if (!text.toLowerCase(Locale.ROOT).contains("tailscale")) {
            return false;
        }
        if (lang == I18n.Lang.ZH) {
            return text.contains("等待") || text.contains("暂未") || text.contains("未分配") || text.contains("未获取");
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("wait") || lower.contains("pending") || lower.contains("unavailable");
    }
}
