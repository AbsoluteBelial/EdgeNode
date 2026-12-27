package com.op12.workstation;

import com.op12.workstation.data.RuntimeLocator;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.MirrorMode;
import com.op12.workstation.domain.BootstrapPlan.PreflightReport;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.ReleaseChecker;
import com.op12.workstation.domain.ReleaseChecker.ReleaseInfo;
import java.util.List;
import java.util.Map;

public final class BootstrapPlanTest {
    public static void registerAll() {
        TestRunner.run("BootstrapPlan orders all 8 transactional deployment steps", () -> {
            TestRunner.assertEquals(8, BootstrapPlan.orderedSteps().size(), "stepCount");
            TestRunner.assertEquals(BootstrapPlan.StepId.EXTRACT_CORE, BootstrapPlan.orderedSteps().get(0), "firstStep");
            TestRunner.assertEquals(BootstrapPlan.StepId.AUTOSTART_VERIFY, BootstrapPlan.orderedSteps().get(7), "lastStep");
        });

        TestRunner.run("BootstrapPlan selects mirror lists accurately for AUTO, CN, GLOBAL, and OFFLINE", () -> {
            List<String> auto = BootstrapPlan.debianMirrorUrls(MirrorMode.AUTO);
            List<String> cn = BootstrapPlan.debianMirrorUrls(MirrorMode.CN_MIRROR);
            List<String> global = BootstrapPlan.debianMirrorUrls(MirrorMode.GITHUB);
            List<String> local = BootstrapPlan.debianMirrorUrls(MirrorMode.LOCAL_OFFLINE);
            TestRunner.assertEquals(3, auto.size(), "autoMirrors");
            TestRunner.assertEquals(2, cn.size(), "cnMirrors");
            TestRunner.assertEquals(1, global.size(), "globalMirrors");
            TestRunner.assertEquals(0, local.size(), "localMirrors");
        });

        TestRunner.run("BootstrapPlan parses LXC timestamp, SHA256SUMS, Syncthing JSON, and hardware.env", () -> {
            String html = "<a href=\"20261224_05:24/\">20261224_05:24/</a>\n<a href=\"20261226_05:24/\">20261226_05:24/</a>";
            TestRunner.assertEquals("20261226_05:24/", BootstrapPlan.parseLatestLxcTimestamp(html), "latestTs");

            String sums = "abcdef0123456789  meta.tar.xz\n9988776655443322  *rootfs.tar.xz\n";
            TestRunner.assertEquals("9988776655443322", BootstrapPlan.parseSha256ForFile(sums, "rootfs.tar.xz"), "sha256");

            String gh = "{\"assets\":[{\"browser_download_url\":\"https://github.com/syncthing/syncthing/releases/download/v2.0.0/syncthing-linux-arm64-v2.0.0.tar.gz\"}]}";
            TestRunner.assertTrue(BootstrapPlan.parseSyncthingAssetUrl(gh).contains("syncthing-linux-arm64"), "stUrl");

            String hw = "# comment\nHW_MODEL=\"PJD110\"\nHW_SOC=\"pineapple\"\n";
            Map<String, String> parsed = BootstrapPlan.parseHardwareEnv(hw);
            TestRunner.assertEquals("PJD110", parsed.get("HW_MODEL"), "hwModel");
            TestRunner.assertEquals("pineapple", parsed.get("HW_SOC"), "hwSoc");
        });

        TestRunner.run("PrivilegeMode, Shizuku readiness, root-only gating, and 3-stack RuntimeLocator work cleanly", () -> {
            PreflightReport rootOk = new PreflightReport("arm64-v8a", true, "16", PrivilegeMode.ROOT, false, "APatch", 120.5,
                    StackMode.NONE, true, true, true, "", "");
            PreflightReport shizukuOk = new PreflightReport("arm64-v8a", true, "16", PrivilegeMode.SHIZUKU, true, "Shizuku", 80.0,
                    StackMode.NONE, false, true, false, "", "");
            PreflightReport none = new PreflightReport("arm64-v8a", true, "16", PrivilegeMode.NONE, false, "None", 80.0,
                    StackMode.NONE, false, false, false, "", "");
            TestRunner.assertTrue(rootOk.readyToDeploy(), "rootReady");
            TestRunner.assertTrue(shizukuOk.readyToDeploy(), "shizukuReady");
            TestRunner.assertFalse(none.readyToDeploy(), "noneBlocked");

            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("deb:sysinfo"), "debNeedsRoot");
            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("perf:workstation"), "perfNeedsRoot");
            TestRunner.assertFalse(BootstrapPlan.requiresRootOnly("usb:reset"), "usbWorksShizuku");
            TestRunner.assertFalse(BootstrapPlan.requiresRootOnly("svc:fileshare-start"), "fileshareWorksShizuku");
            TestRunner.assertFalse(BootstrapPlan.requiresRootOnly("sys:fix-phantom"), "phantomWorksShizuku");

            RuntimeLocator.setDetected(StackMode.LEGACY_OP12);
            TestRunner.assertEquals(RuntimeLocator.LEGACY_CTL, RuntimeLocator.ctlBin(), "legacyCtl");
            RuntimeLocator.setDetected(StackMode.EDGENODE);
            TestRunner.assertEquals(RuntimeLocator.EDGENODE_CTL, RuntimeLocator.ctlBin(), "rootCtl");
            RuntimeLocator.setDetected(StackMode.SHIZUKU_SHELL);
            TestRunner.assertEquals(RuntimeLocator.SHIZUKU_CTL, RuntimeLocator.ctlBin(), "shizukuCtl");
            TestRunner.assertEquals(RuntimeLocator.SHIZUKU_PROBE, RuntimeLocator.probeBin(), "shizukuProbe");
            RuntimeLocator.setDetected(StackMode.LEGACY_OP12);
        });

        TestRunner.run("ReleaseChecker parses GitHub latest release JSON, SHA-256 digest, and SemVer order", () -> {
            TestRunner.assertTrue(ReleaseChecker.isNewer("v4.2.0", "4.1.0"), "minorNewer");
            TestRunner.assertTrue(ReleaseChecker.isNewer("v4.10.0", "4.2.0"), "doubleDigitMinor");
            TestRunner.assertFalse(ReleaseChecker.isNewer("v4.2.0", "4.2.0"), "equalVersion");
            TestRunner.assertFalse(ReleaseChecker.isNewer("v4.1.9", "4.2.0"), "olderVersion");

            String json = "{\"tag_name\":\"v4.3.0\",\"html_url\":\"https://github.com/AbsoluteBelial/EdgeNode/releases/tag/v4.3.0\","
                    + "\"body\":\"Adds OTA updates\\n- SHA256 check\","
                    + "\"assets\":[{\"name\":\"edgenode-console.apk\","
                    + "\"digest\":\"sha256:c5c80b40093bf3fc0d28dae7699668d258f89f2a40dd3a67dc4c22e357fe9429\","
                    + "\"browser_download_url\":\"https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/edgenode-console.apk\"}]}";
            ReleaseInfo info = ReleaseChecker.parseLatestRelease(json, "4.2.0");
            TestRunner.assertTrue(info.updateAvailable, "updateAvailable");
            TestRunner.assertEquals("v4.3.0", info.tagName, "tagName");
            TestRunner.assertTrue(info.apkUrl.endsWith("edgenode-console.apk"), "apkUrl");
            TestRunner.assertEquals("c5c80b40093bf3fc0d28dae7699668d258f89f2a40dd3a67dc4c22e357fe9429", info.sha256, "sha256");
            TestRunner.assertEquals("Adds OTA updates", info.summary, "summary");
        });
    }
}
