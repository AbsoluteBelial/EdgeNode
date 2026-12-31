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
            PreflightReport op12 = new PreflightReport("arm64-v8a", true, "16", PrivilegeMode.ROOT, true, "APatch", 120.5,
                    StackMode.LEGACY_OP12, true, true, false, "", "");
            TestRunner.assertFalse(op12.readyToDeploy(), "protect op12 deployment");
            TestRunner.assertFalse(op12.canUninstall(), "protect op12 uninstall");
            TestRunner.assertFalse(rootOk.canUninstall(), "no runtime");
            TestRunner.assertTrue(rootOk.readyToDeploy(), "rootReady");
            TestRunner.assertTrue(shizukuOk.readyToDeploy(), "shizukuReady");
            TestRunner.assertFalse(none.readyToDeploy(), "noneBlocked");

            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("deb:sysinfo"), "debNeedsRoot");
            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("perf:workstation"), "perfNeedsRoot");
            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("svc:sshd-start"), "sshdNeedsRoot");
            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("svc:sshd-stop"), "sshdStopNeedsRoot");
            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("log:auto"), "autoLogNeedsRoot");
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
            TestRunner.assertEquals(null, RuntimeLocator.autoLogPath(StackMode.SHIZUKU_SHELL), "shizukuNoAutoLog");
            TestRunner.assertEquals(null, RuntimeLocator.debianBin(StackMode.SHIZUKU_SHELL), "shizukuNoDebianBin");
            RuntimeLocator.setDetected(StackMode.NONE);
            TestRunner.assertEquals(null, RuntimeLocator.ctlBin(), "noneNoFallbackCtl");
            TestRunner.assertEquals(null, RuntimeLocator.probeBin(), "noneNoFallbackProbe");
            TestRunner.assertEquals(null, RuntimeLocator.debianBin(), "noneNoFallbackDebian");
            RuntimeLocator.setDetected(StackMode.LEGACY_OP12);

            // Multi-ABI array detection, stack probe failure separation, and exact STACK line matching
            TestRunner.assertTrue(BootstrapPlan.supportsArm64(new String[]{"armeabi-v7a", "arm64-v8a"}), "arm64SecondaryEntry");
            TestRunner.assertFalse(BootstrapPlan.supportsArm64(new String[]{"armeabi-v7a", "x86_64"}), "noArm64Rejected");
            TestRunner.assertEquals("arm64-v8a", BootstrapPlan.primaryAbi(new String[]{"armeabi-v7a", "arm64-v8a"}), "primaryPrefersArm64");

            TestRunner.assertFalse(BootstrapPlan.parseStackProbeOutput(false, "NONE").ok, "failedProbeNotNone");
            TestRunner.assertFalse(BootstrapPlan.parseStackProbeOutput(true, "UNKNOWN_STACK").ok, "unknownStackRejected");
            TestRunner.assertFalse(BootstrapPlan.parseStackProbeOutput(true, "NONE\nEDGENODE").ok, "multiLineStackRejected");
            BootstrapPlan.StackProbeResult validNone = BootstrapPlan.parseStackProbeOutput(true, "NONE\n");
            TestRunner.assertTrue(validNone.ok && validNone.stack == StackMode.NONE, "validEmptyStack");

            PreflightReport failedProbe = new PreflightReport("arm64-v8a", true, "16", PrivilegeMode.ROOT, false, "Root", 80.0,
                    StackMode.NONE, false, true, false, false, false, "", "");
            TestRunner.assertFalse(failedProbe.readyToDeploy(), "failedProbeBlocksDeploy");
            PreflightReport secondaryUser = new PreflightReport("arm64-v8a", true, "16", PrivilegeMode.ROOT, false, "Root", 80.0,
                    StackMode.NONE, true, false, false, false, false, "", "");
            TestRunner.assertFalse(secondaryUser.readyToDeploy(), "nonOwnerBlocksDeploy");

            TestRunner.assertTrue(BootstrapPlan.hasExactStackLine("UPTIME=1\nSTACK=EDGENODE\nBATT_CAP=80", StackMode.EDGENODE), "exactStackMatch");
            TestRunner.assertFalse(BootstrapPlan.hasExactStackLine("STACK=EDGENODE\nSTACK=LEGACY_OP12\n", StackMode.EDGENODE), "duplicateConflictingStackRejected");
            TestRunner.assertFalse(BootstrapPlan.hasExactStackLine("NOTE=STACK=EDGENODE\n", StackMode.EDGENODE), "substringStackNotMatched");
        });

        TestRunner.run("Uninstall refuses OP12 and unknown stacks; checked stop and mount/ref gates precede removal", () -> {
            for (StackMode mode : new StackMode[] {StackMode.LEGACY_OP12, StackMode.NONE}) {
                try {
                    com.op12.workstation.domain.CleanupPlan.command(mode);
                    throw new AssertionError("unsafe stack");
                } catch (IllegalArgumentException expected) {
                    TestRunner.assertTrue(expected.getMessage().contains("managed"), "blocked");
                }
            }
            String cmd = com.op12.workstation.domain.CleanupPlan.command(StackMode.EDGENODE);
            TestRunner.assertFalse(cmd.contains("edgenode_debian\" umount"), "noBareHostUmount");
            TestRunner.assertTrue(cmd.indexOf("edgenode_auto\" stop") < cmd.indexOf("sshd-stop"), "autoStopsBeforeSshd");
            TestRunner.assertTrue(cmd.contains("/proc/self/mountinfo")
                    && cmd.contains("/proc/1/mountinfo")
                    && cmd.contains("/proc/[0-9]*/mountinfo")
                    && cmd.contains("\"$p/root\"")
                    && cmd.contains(".managed")
                    && cmd.indexOf("no_mounts_or_refs \"$old\"") < cmd.indexOf("rm -rf"), "checked removal");
            String shizukuCmd = com.op12.workstation.domain.CleanupPlan.command(StackMode.SHIZUKU_SHELL);
            TestRunner.assertTrue(shizukuCmd.contains("owner=2000") && shizukuCmd.contains("edgenode_shell_ctl"), "shizukuBoundary");
        });

        TestRunner.run("TestRunner.assertClose rejects NaN and negative delta", () -> {
            for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY}) {
                boolean threw = false;
                try {
                    TestRunner.assertClose(1.0, bad, 0.1, "nanGuard");
                } catch (AssertionError expected) {
                    threw = true;
                }
                TestRunner.assertTrue(threw, "assertClose must fail on " + bad);
            }
            boolean negDeltaThrew = false;
            try {
                TestRunner.assertClose(1.0, 1.0, -0.1, "negDelta");
            } catch (AssertionError expected) {
                negDeltaThrew = true;
            }
            TestRunner.assertTrue(negDeltaThrew, "assertClose must reject negative delta");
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
            String extra = "{\"digest\":\"sha256:" + "0".repeat(64) + "\",\"browser_download_url\":\"https://example.org/a.txt\"},";
            String multi = json.replace("[{", "[" + extra + "{");
            TestRunner.assertEquals(info.sha256, ReleaseChecker.digestForAsset(multi, info.apkUrl), "same asset digest");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(multi.replace(info.sha256, "bad"), info.apkUrl), "reject missing digest");
        });

        TestRunner.run("ReleaseChecker.digestForAsset handles null, empty, and malformed JSON safely", () -> {
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(null, "https://example.org/a.apk"), "nullJson");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset("", "https://example.org/a.apk"), "emptyJson");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset("{broken", "https://example.org/a.apk"), "brokenJson");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(
                    "{\"assets\":[{\"browser_download_url\":\"https://example.org/a.apk\"",
                    "https://example.org/a.apk"), "truncatedAssetsJson");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset("{\"assets\":[]}", null), "nullUrl");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset("{\"assets\":[]}", ""), "emptyUrl");
        });

        TestRunner.run("ReleaseChecker ignores spoofed assets in body/name and nested uploader/author objects", () -> {
            String realSha = "a".repeat(64);
            String decoySha = "f".repeat(64);
            String realApk = "https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/edgenode-console.apk";
            String spoofedJson = "{"
                    + "\"name\":\"v4.3.0 \\\"assets\\\":[{\\\"browser_download_url\\\":\\\"https://evil.example/in-name.apk\\\",\\\"digest\\\":\\\"sha256:" + decoySha + "\\\"}]\", "
                    + "\"body\":\"Release notes\\nFake \\\"assets\\\":[{\\\"browser_download_url\\\":\\\"https://evil.example/in-body.apk\\\",\\\"digest\\\":\\\"sha256:" + decoySha + "\\\"}] and \\\"tag_name\\\":\\\"v9.9.9\\\"\","
                    + "\"author\":{\"login\":\"bot\",\"tag_name\":\"v9.9.9\",\"html_url\":\"https://github.com/evil/repo/releases/tag/v9.9.9\",\"assets\":[{\"name\":\"evil.apk\",\"digest\":\"sha256:" + decoySha + "\",\"browser_download_url\":\"https://evil.example/in-author.apk\"}]},"
                    + "\"extra_downloads\":[{\"browser_download_url\":\"https://evil.example/in-extra.apk\",\"digest\":\"sha256:" + decoySha + "\"}],"
                    + "\"tag_name\":\"v4.3.0\","
                    + "\"html_url\":\"https://github.com/AbsoluteBelial/EdgeNode/releases/tag/v4.3.0\","
                    + "\"assets\":[{"
                    + "\"uploader\":{\"login\":\"ci\",\"tag_name\":\"v8.8.8\",\"html_url\":\"https://github.com/evil/repo/releases/tag/v8.8.8\",\"browser_download_url\":\"https://evil.example/in-uploader.apk\",\"digest\":\"sha256:" + decoySha + "\"},"
                    + "\"name\":\"edgenode-console.apk\","
                    + "\"digest\":\"sha256:" + realSha + "\","
                    + "\"browser_download_url\":\"" + realApk + "\""
                    + "}]}";

            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(spoofedJson, "https://evil.example/in-name.apk"), "ignoreNameSpoof");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(spoofedJson, "https://evil.example/in-body.apk"), "ignoreBodySpoof");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(spoofedJson, "https://evil.example/in-author.apk"), "ignoreAuthorSpoof");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(spoofedJson, "https://evil.example/in-extra.apk"), "ignoreExtraArraySpoof");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(spoofedJson, "https://evil.example/in-uploader.apk"), "ignoreUploaderSpoof");
            TestRunner.assertEquals(realSha, ReleaseChecker.digestForAsset(spoofedJson, realApk), "matchRealAssetDigest");

            ReleaseInfo info = ReleaseChecker.parseLatestRelease(spoofedJson, "4.2.0");
            TestRunner.assertEquals("v4.3.0", info.tagName, "rootTagNameOnly");
            TestRunner.assertEquals("https://github.com/AbsoluteBelial/EdgeNode/releases/tag/v4.3.0", info.htmlUrl, "rootHtmlUrlOnly");
            TestRunner.assertEquals(realApk, info.apkUrl, "rootAssetApkUrlOnly");
            TestRunner.assertEquals(realSha, info.sha256, "rootAssetSha256Only");
            TestRunner.assertEquals("Release notes", info.summary, "summaryFirstLine");
            TestRunner.assertTrue(info.updateAvailable, "updateAvailable");

            String uploaderOnlyApkJson = "{\"tag_name\":\"v4.3.0\","
                    + "\"html_url\":\"https://github.com/AbsoluteBelial/EdgeNode/releases/tag/v4.3.0\","
                    + "\"body\":\"Notes \\\"assets\\\":[{\\\"browser_download_url\\\":\\\"https://evil.example/body.apk\\\"}]\","
                    + "\"assets\":[{\"uploader\":{\"browser_download_url\":\"https://evil.example/uploader.apk\",\"digest\":\"sha256:" + decoySha + "\"},\"name\":\"notes.txt\",\"browser_download_url\":\"https://example.org/notes.txt\"}]}";
            ReleaseInfo noDirectApk = ReleaseChecker.parseLatestRelease(uploaderOnlyApkJson, "4.2.0");
            TestRunner.assertEquals("", noDirectApk.apkUrl, "ignoreNestedUploaderApk");
            TestRunner.assertEquals("", noDirectApk.sha256, "noShaWithoutDirectApk");
        });

        TestRunner.run("ReleaseChecker never borrows digest from sibling assets and supports non-APK URLs", () -> {
            String tarSha = "1".repeat(64);
            String otherApkSha = "2".repeat(64);
            String tarUrl = "https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/rootfs-arm64.tar.gz";
            String binUrl = "https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/busybox-arm64";
            String missingDigestApk = "https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/edgenode-nodigest.apk";
            String badDigestApk = "https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/edgenode-baddigest.apk";
            String validOtherApk = "https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/edgenode-other.apk";
            String json = "{\"tag_name\":\"v4.3.0\","
                    + "\"html_url\":\"https://github.com/AbsoluteBelial/EdgeNode/releases/tag/v4.3.0\","
                    + "\"assets\":["
                    + "{\"name\":\"rootfs-arm64.tar.gz\",\"digest\":\"sha256:" + tarSha + "\",\"browser_download_url\":\"" + tarUrl + "\"},"
                    + "{\"name\":\"busybox-arm64\",\"digest\":\"sha256:" + tarSha + "\",\"browser_download_url\":\"" + binUrl + "\"},"
                    + "{\"name\":\"edgenode-nodigest.apk\",\"browser_download_url\":\"" + missingDigestApk + "\"},"
                    + "{\"name\":\"edgenode-baddigest.apk\",\"digest\":\"sha256:short\",\"browser_download_url\":\"" + badDigestApk + "\"},"
                    + "{\"name\":\"edgenode-other.apk\",\"digest\":\"sha256:" + otherApkSha + "\",\"browser_download_url\":\"" + validOtherApk + "\"}"
                    + "]}";
            TestRunner.assertEquals(tarSha, ReleaseChecker.digestForAsset(json, tarUrl), "tarGzDigest");
            TestRunner.assertEquals(tarSha, ReleaseChecker.digestForAsset(json, binUrl), "binaryDigest");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(json, missingDigestApk), "missingDigestNotBorrowed");
            TestRunner.assertEquals("", ReleaseChecker.digestForAsset(json, badDigestApk), "badDigestNotBorrowed");
            ReleaseInfo info = ReleaseChecker.parseLatestRelease(json, "4.2.0");
            TestRunner.assertEquals(missingDigestApk, info.apkUrl, "firstApkSelected");
            TestRunner.assertEquals("", info.sha256, "missingDigestNotBorrowedInParseLatest");
        });

        TestRunner.run("ReleaseChecker.isNewer handles +build metadata while preserving -prerelease behavior", () -> {
            TestRunner.assertFalse(ReleaseChecker.isNewer("v4.2.0+build.1", "4.2.0"), "sameWithBuildVsPlain");
            TestRunner.assertFalse(ReleaseChecker.isNewer("4.2.0", "v4.2.0+build.1"), "plainVsSameWithBuild");
            TestRunner.assertFalse(ReleaseChecker.isNewer("4.2.0+2", "4.2.0+1"), "sameWithDifferentBuild");
            TestRunner.assertFalse(ReleaseChecker.isNewer("4.2.1", "4.2.1+20261230"), "plainPatchVsBuildPatch");
            TestRunner.assertTrue(ReleaseChecker.isNewer("v4.2.1+20261230", "4.2.0"), "higherPatchWithBuild");
            TestRunner.assertTrue(ReleaseChecker.isNewer("v4.3.0+build.9", "4.2.9+build.1"), "higherMinorWithBuild");
            TestRunner.assertTrue(ReleaseChecker.isNewer("v4.2.1-rc.1", "4.2.0"), "higherPatchPrerelease");
            TestRunner.assertTrue(ReleaseChecker.isNewer("v4.2.1-rc.1+build.5", "4.2.0"), "higherPatchPrereleaseWithBuild");
            TestRunner.assertFalse(ReleaseChecker.isNewer("v4.2.0-rc.1", "4.2.0"), "sameBasePrerelease");
            TestRunner.assertFalse(ReleaseChecker.isNewer("v4.2.0-rc.2", "4.2.0-rc.1"), "prereleaseComparisonPreserved");
        });

        TestRunner.run("BootstrapPlan.parseLatestLxcTimestamp normalizes :, %3A, %3a for comparison and preserves winning href", () -> {
            TestRunner.assertEquals("", BootstrapPlan.parseLatestLxcTimestamp(null), "nullHtml");
            TestRunner.assertEquals("", BootstrapPlan.parseLatestLxcTimestamp(""), "emptyHtml");
            TestRunner.assertEquals("", BootstrapPlan.parseLatestLxcTimestamp("<html><body>none</body></html>"), "noTimestamp");

            String diffDateAsc = "<a href=\"20261228_23:59/\">old</a><a href=\"20261229_02%3A00/\">new</a>";
            String diffDateDesc = "<a href=\"20261229_02%3A00/\">new</a><a href=\"20261228_23:59/\">old</a>";
            TestRunner.assertEquals("20261229_02%3A00/", BootstrapPlan.parseLatestLxcTimestamp(diffDateAsc), "diffDateColonThenPct3A");
            TestRunner.assertEquals("20261229_02%3A00/", BootstrapPlan.parseLatestLxcTimestamp(diffDateDesc), "diffDatePct3AThenColon");

            String sameHourColonToPct3AAsc = "<a href=\"20261229_02:00/\">old</a><a href=\"20261229_02%3A15/\">new</a>";
            String sameHourColonToPct3ADesc = "<a href=\"20261229_02%3A15/\">new</a><a href=\"20261229_02:00/\">old</a>";
            TestRunner.assertEquals("20261229_02%3A15/", BootstrapPlan.parseLatestLxcTimestamp(sameHourColonToPct3AAsc), "sameHourColonThenPct3A");
            TestRunner.assertEquals("20261229_02%3A15/", BootstrapPlan.parseLatestLxcTimestamp(sameHourColonToPct3ADesc), "sameHourPct3AThenColon");

            String sameHourPct3AToColonAsc = "<a href=\"20261229_02%3A00/\">old</a><a href=\"20261229_02:15/\">new</a>";
            String sameHourPct3AToColonDesc = "<a href=\"20261229_02:15/\">new</a><a href=\"20261229_02%3A00/\">old</a>";
            TestRunner.assertEquals("20261229_02:15/", BootstrapPlan.parseLatestLxcTimestamp(sameHourPct3AToColonAsc), "sameHourPct3AOldThenColonNew");
            TestRunner.assertEquals("20261229_02:15/", BootstrapPlan.parseLatestLxcTimestamp(sameHourPct3AToColonDesc), "sameHourColonNewThenPct3AOld");

            String mixedLowerPctAsc = "<a href=\"20261229_02:00/\">1</a><a href=\"20261229_02%3A15/\">2</a><a href=\"20261229_02%3a30/\">3</a>";
            String mixedLowerPctDesc = "<a href=\"20261229_02%3a30/\">3</a><a href=\"20261229_02%3A15/\">2</a><a href=\"20261229_02:00/\">1</a>";
            TestRunner.assertEquals("20261229_02%3a30/", BootstrapPlan.parseLatestLxcTimestamp(mixedLowerPctAsc), "lowerPct3aAsc");
            TestRunner.assertEquals("20261229_02%3a30/", BootstrapPlan.parseLatestLxcTimestamp(mixedLowerPctDesc), "lowerPct3aDesc");

            String lowerPctOldToColonNew = "<a href=\"20261229_02%3a05/\">old</a><a href=\"20261229_02:20/\">new</a>";
            TestRunner.assertEquals("20261229_02:20/", BootstrapPlan.parseLatestLxcTimestamp(lowerPctOldToColonNew), "lowerPct3aOldThenColonNew");
        });

        TestRunner.run("ReleaseChecker rejects truncated, trailing-junk, and malformed-separator JSON without leaking partial fields", () -> {
            String sha1 = "a".repeat(64);
            String sha2 = "b".repeat(64);
            String apk = "https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/edgenode-console.apk";
            String otherApk = "https://github.com/AbsoluteBelial/EdgeNode/releases/download/v4.3.0/edgenode-alt.apk";
            String html = "https://github.com/AbsoluteBelial/EdgeNode/releases/tag/v4.3.0";

            String valid = "{\"tag_name\":\"v4.3.0\",\"html_url\":\"" + html + "\",\"body\":\"Good release\","
                    + "\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"}]}";

            String[] badInputs = new String[] {
                // Matched asset closed, but assets array and root object unclosed
                "{\"tag_name\":\"v4.3.0\",\"html_url\":\"" + html + "\",\"body\":\"Hello\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"}",
                // Assets array closed, but root object unclosed
                "{\"tag_name\":\"v4.3.0\",\"html_url\":\"" + html + "\",\"body\":\"Hello\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"}]",
                // Trailing junk after root close
                valid + "{\"extra\":1}",
                valid + " trailing",
                // Missing comma in root object
                "{\"tag_name\":\"v4.3.0\" \"html_url\":\"" + html + "\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"}]}",
                // Missing comma in asset object
                "{\"tag_name\":\"v4.3.0\",\"assets\":[{\"browser_download_url\":\"" + apk + "\" \"digest\":\"sha256:" + sha1 + "\"}]}",
                // Missing comma in assets array
                "{\"tag_name\":\"v4.3.0\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"} {\"browser_download_url\":\"" + otherApk + "\",\"digest\":\"sha256:" + sha2 + "\"}]}",
                // Trailing comma in root object
                "{\"tag_name\":\"v4.3.0\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"}],}",
                // Trailing comma in assets array
                "{\"tag_name\":\"v4.3.0\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"},]}",
                // Trailing comma in asset object
                "{\"tag_name\":\"v4.3.0\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\",}]}",
                // Non-string key after valid asset
                "{\"tag_name\":\"v4.3.0\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"}],123:\"bad\"}",
                // Unclosed string after valid asset
                "{\"tag_name\":\"v4.3.0\",\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"}],\"body\":\"unclosed}",
                // Mismatched brackets in nested value
                "{\"tag_name\":\"v4.3.0\",\"extra\":{],\"assets\":[{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"}]}"
            };

            for (int idx = 0; idx < badInputs.length; idx++) {
                String bad = badInputs[idx];
                TestRunner.assertEquals("", ReleaseChecker.digestForAsset(bad, apk), "badDigest_" + idx);
                ReleaseInfo parsed = ReleaseChecker.parseLatestRelease(bad, "4.2.0");
                TestRunner.assertEquals("", parsed.tagName, "badTag_" + idx);
                TestRunner.assertEquals(ReleaseChecker.RELEASES_PAGE, parsed.htmlUrl, "badHtml_" + idx);
                TestRunner.assertEquals("", parsed.apkUrl, "badApk_" + idx);
                TestRunner.assertEquals("", parsed.sha256, "badSha_" + idx);
                TestRunner.assertEquals("", parsed.summary, "badSummary_" + idx);
                TestRunner.assertFalse(parsed.updateAvailable, "badUpdate_" + idx);
            }

            // Valid multi-asset JSON: first matching asset wins and is not overwritten by later elements
            String validMulti = "{\"tag_name\":\"v4.3.0\",\"html_url\":\"" + html + "\",\"body\":\"Multi release\",\"assets\":["
                    + "{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha1 + "\"},"
                    + "{\"browser_download_url\":\"" + apk + "\",\"digest\":\"sha256:" + sha2 + "\"},"
                    + "{\"browser_download_url\":\"" + otherApk + "\",\"digest\":\"sha256:" + sha2 + "\"}"
                    + "]}  \n\t";
            TestRunner.assertEquals(sha1, ReleaseChecker.digestForAsset(validMulti, apk), "firstMatchKept");
            TestRunner.assertEquals(sha2, ReleaseChecker.digestForAsset(validMulti, otherApk), "laterAssetStillMatched");
            ReleaseInfo validInfo = ReleaseChecker.parseLatestRelease(validMulti, "4.2.0");
            TestRunner.assertEquals("v4.3.0", validInfo.tagName, "validMultiTag");
            TestRunner.assertEquals(html, validInfo.htmlUrl, "validMultiHtml");
            TestRunner.assertEquals(apk, validInfo.apkUrl, "validMultiApk");
            TestRunner.assertEquals(sha1, validInfo.sha256, "validMultiSha");
            TestRunner.assertEquals("Multi release", validInfo.summary, "validMultiSummary");
            TestRunner.assertTrue(validInfo.updateAvailable, "validMultiUpdate");
        });

        TestRunner.run("BootstrapPlan.shellQuote safely escapes single quotes and rejects NUL/null", () -> {
            TestRunner.assertEquals("''", BootstrapPlan.shellQuote(""), "emptyQuoted");
            TestRunner.assertEquals("'plain/path'", BootstrapPlan.shellQuote("plain/path"), "plainQuoted");
            TestRunner.assertEquals("'a'\\''b \"$(id)\"'", BootstrapPlan.shellQuote("a'b \"$(id)\""), "quotesAndMetaEscaped");
            for (String bad : new String[] {null, "abc\0def"}) {
                boolean threw = false;
                try {
                    BootstrapPlan.shellQuote(bad);
                } catch (IllegalArgumentException expected) {
                    threw = true;
                }
                TestRunner.assertTrue(threw, "shellQuoteRejectsBad");
            }
        });

        TestRunner.run("BootstrapPlan.extractAssetsCommand enforces symlink guards, .managed, and per-file exit 1", () -> {
            String cmd = BootstrapPlan.extractAssetsCommand(
                    "/sdcard/stage '1'/dir",
                    "/data/adb/edgenode",
                    new String[] {"edgenode_lib.sh", "edgenode_ctl"});
            TestRunner.assertTrue(cmd.contains("src='/sdcard/stage '\\''1'\\''/dir'"), "stageQuoted");
            TestRunner.assertTrue(cmd.contains("base='/data/adb/edgenode'"), "baseQuoted");
            TestRunner.assertTrue(cmd.contains("[ ! -L \"$base\" ]"), "guardBase");
            TestRunner.assertTrue(cmd.contains("[ ! -L \"$base/.managed\" ]"), "guardManaged");
            TestRunner.assertTrue(cmd.contains("[ ! -L \"$base/bin\" ]"), "guardBin");
            TestRunner.assertTrue(cmd.contains("[ ! -L \"$base/bin/busybox\" ]"), "guardBusybox");
            TestRunner.assertTrue(cmd.contains("[ ! -L \"$base/bin/$f\" ]"), "guardScriptTarget");
            TestRunner.assertTrue(cmd.contains("date '+%Y-%m-%d %H:%M:%S' > \"$base/.managed\" || exit 1"), "managedMarker");
            TestRunner.assertTrue(cmd.contains("cp \"$src/$f\" \"$base/bin/$f\" && chmod 755 \"$base/bin/$f\" || exit 1"), "perFileExit1");

            String emptyScriptsCmd = BootstrapPlan.extractAssetsCommand("/tmp/stage", "/tmp/base", new String[0]);
            TestRunner.assertFalse(emptyScriptsCmd.contains("for f in "), "emptyScriptsSkipsLoop");

            for (String badScript : new String[] {null, "", "../evil", "sub/script", "a\0b"}) {
                boolean threw = false;
                try {
                    BootstrapPlan.extractAssetsCommand("/tmp/stage", "/tmp/base", new String[] {badScript});
                } catch (IllegalArgumentException expected) {
                    threw = true;
                }
                TestRunner.assertTrue(threw, "rejectBadScript_" + badScript);
            }
        });

        TestRunner.run("BootstrapPlan.debianAptProvisionCommand enforces fail-closed policy-rc.d, hardlink publish, trap cleanup, and safe quoting", () -> {
            String cmd = BootstrapPlan.debianAptProvisionCommand(
                    "/data/adb/edgenode",
                    "https://mirrors.tuna.tsinghua.edu.cn/debian");
            TestRunner.assertTrue(cmd.startsWith("'/data/adb/edgenode/bin/edgenode_debian' exec '"), "execOuterPrefix");
            TestRunner.assertTrue(cmd.contains("sbin_dir='\\''/usr/sbin'\\''"), "defaultSbinDir");
            TestRunner.assertTrue(cmd.contains("etc_apt='\\''/etc/apt'\\''"), "defaultEtcApt");
            TestRunner.assertFalse(cmd.contains("//usr/sbin"), "noDoubleSlash");
            TestRunner.assertTrue(cmd.contains("[ -e \"$dst\" ] || [ -L \"$dst\" ]"), "failClosedExisting");
            TestRunner.assertTrue(cmd.contains("[ ! -d \"$sbin_dir\" ] || [ -L \"$sbin_dir\" ]"), "sbinDirGuard");
            TestRunner.assertTrue(cmd.contains("mktemp \"$sbin_dir/.edgenode-policy-rc.d.XXXXXX\""), "sameDirMktemp");
            TestRunner.assertTrue(cmd.contains("exit 101"), "policyExit101");
            TestRunner.assertTrue(cmd.contains("chmod 755 \"$tmp\""), "chmod755");
            TestRunner.assertTrue(cmd.contains("ln -T \"$tmp\" \"$dst\""), "hardlinkNoOverwrite");
            TestRunner.assertFalse(cmd.contains("mv "), "neverUseMv");
            TestRunner.assertTrue(cmd.contains("_rc=$?") && cmd.contains("[ ! -L \"$dst\" ] && [ \"$dst\" -ef \"$tmp\" ]")
                    && cmd.contains("rm -f \"$dst\"") && cmd.contains("rm -f \"$tmp\"") && cmd.contains("exit \"$_rc\""), "trapInodeCleanup");
            TestRunner.assertTrue(cmd.contains("apt-get update || exit $?"), "aptUpdatePropagatesRc");
            TestRunner.assertTrue(cmd.contains("apt-get install -y --no-install-recommends openssh-server python3 iproute2 ca-certificates || exit $?"), "aptInstallPropagatesRc");
            TestRunner.assertTrue(cmd.contains("ssh-keygen -A || exit $?"), "sshKeygenPropagatesRc");

            String prefixed = BootstrapPlan.debianAptProvisionCommand("/tmp/base", "https://deb.debian.org/debian", "/tmp/rootfs/");
            TestRunner.assertTrue(prefixed.contains("sbin_dir='\\''/tmp/rootfs/usr/sbin'\\''"), "trimmedPrefixSbin");

            String trickyMirror = "https://mirror.example/deb'; touch /tmp/pwn; #\"$(id)&|\\";
            String trickyCmd = BootstrapPlan.debianAptProvisionCommand("/data/adb/edgenode", trickyMirror);
            String expectedInnerAssignment = "apt_mirror=" + BootstrapPlan.shellQuote("https://mirror.example/deb'; touch /tmp/pwn; #\"$(id)\\&\\|\\\\");
            String expectedOuterFragment = BootstrapPlan.shellQuote(expectedInnerAssignment);
            // Strip outer single quotes to match substring inside the outer exec '...' payload
            String expectedInnerInOuter = expectedOuterFragment.substring(1, expectedOuterFragment.length() - 1);
            TestRunner.assertTrue(trickyCmd.contains(expectedInnerInOuter), "mirrorQuotedAndSedEscaped");

            for (String badMirror : new String[] {null, "", "   ", "https://a\nb", "https://a\0b"}) {
                boolean threw = false;
                try {
                    BootstrapPlan.debianAptProvisionCommand("/data/adb/edgenode", badMirror);
                } catch (IllegalArgumentException expected) {
                    threw = true;
                }
                TestRunner.assertTrue(threw, "rejectBadMirror");
            }
        });
    }
}
