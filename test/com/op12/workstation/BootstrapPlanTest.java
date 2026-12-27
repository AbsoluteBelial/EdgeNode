package com.op12.workstation;

import com.op12.workstation.data.RuntimeLocator;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.MirrorMode;
import com.op12.workstation.domain.BootstrapPlan.PreflightReport;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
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

            String hw = "# comment\nHW_MODEL=\"PJD110\"\nHW_SOC=\"pineapple\"\nBYPASS_NODE=\"/sys/class/oplus_chg/battery/mmi_charging_enable\"\n";
            Map<String, String> parsed = BootstrapPlan.parseHardwareEnv(hw);
            TestRunner.assertEquals("PJD110", parsed.get("HW_MODEL"), "hwModel");
            TestRunner.assertEquals("pineapple", parsed.get("HW_SOC"), "hwSoc");
        });

        TestRunner.run("PreflightReport readiness and RuntimeLocator dual-stack routing work cleanly", () -> {
            PreflightReport ok = new PreflightReport("arm64-v8a", true, "16", true, "APatch", 120.5,
                    StackMode.NONE, true, true, true, "", "");
            PreflightReport noRoot = new PreflightReport("arm64-v8a", true, "16", false, "Denied", 120.5,
                    StackMode.NONE, false, false, false, "", "");
            TestRunner.assertTrue(ok.readyToDeploy(), "readyOk");
            TestRunner.assertFalse(noRoot.readyToDeploy(), "noRootBlocked");

            RuntimeLocator.setDetected(StackMode.LEGACY_OP12);
            TestRunner.assertEquals(RuntimeLocator.LEGACY_CTL, RuntimeLocator.ctlBin(), "legacyCtl");
            RuntimeLocator.setDetected(StackMode.EDGENODE);
            TestRunner.assertEquals(RuntimeLocator.EDGENODE_CTL, RuntimeLocator.ctlBin(), "universalCtl");
            RuntimeLocator.setDetected(StackMode.LEGACY_OP12);
        });
    }
}
