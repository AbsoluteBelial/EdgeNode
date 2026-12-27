package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.model.TelemetrySnapshot;
import java.util.Arrays;

public final class TelemetryParserTest {
    private static final String FULL_PAYLOAD = String.join("\n",
            "SERIAL=TEST0001",
            "MODEL=PJD110",
            "ANDROID=16",
            "UPTIME=7785.25",
            "USB_FUNC=",
            "NCM0=",
            "TS_IP=100.64.0.10",
            "D_SSHD=11514",
            "D_SYNCTHING=8752",
            "D_FILESHARE=",
            "D_AUTO=686",
            "D_GUARD=588",
            "ST_ID=EXAMPLE-54ZFRZU-TESTID",
            "PERF_MODE=workstation",
            "PERF_LOCK=workstation",
            "PERF_LEASES=desktop,transcode",
            "THROTTLED=1",
            "P0_MAX=2265600",
            "P2_MAX=3148800",
            "P5_MAX=2956800",
            "P7_MAX=2688000",
            "GPU_MIN=366000000",
            "GPU_MAX=903000000",
            "GPU_CUR=510000000",
            "UCLAMP_MIN=20.00",
            "LAT_SENS=1",
            "WALT_BOOST=1",
            "BATT_TEMP=385",
            "BATT_CAP=78",
            "BATT_STAT=Not charging",
            "SHELL_TEMP=43650",
            "DEB_VER=13.3",
            "DEB_MOUNTED=1",
            "DEB_SHM=1",
            "VDISP_ACTIVE=1",
            "FFMPEG_ACTIVE=1",
            "MEM_INFO=MemTotal=15570456 MemAvailable=7643724 SwapTotal=8388604 SwapFree=2008120 ",
            "UFS_INFO=933G 220G 712G 24%",
            "OBS_FILES=359",
            "MEDIA_IN=2",
            "MEDIA_OUT=1"
    );

    public static void registerAll() {
        TestRunner.run("TelemetryParser parses complete workstation payload accurately", () -> {
            TelemetrySnapshot s = TelemetryParser.parse(FULL_PAYLOAD, "loopback", 1000L);
            TestRunner.assertEquals("TEST0001", s.serial, "serial");
            TestRunner.assertEquals("PJD110", s.model, "model");
            TestRunner.assertEquals("16", s.androidVersion, "android");
            TestRunner.assertEquals(7785L, s.uptimeSec, "uptime");
            TestRunner.assertTrue(s.usbClean, "usbClean");
            TestRunner.assertEquals("100.64.0.10", s.tailscaleIp, "tailscaleIp");
            TestRunner.assertTrue(s.sshdRunning, "sshd");
            TestRunner.assertTrue(s.syncthingRunning, "syncthing");
            TestRunner.assertFalse(s.fileshareRunning, "fileshare");
            TestRunner.assertTrue(s.autoRunning, "auto");
            TestRunner.assertTrue(s.guardRunning, "guard");
            TestRunner.assertEquals("EXAMPLE-54ZFRZU-TESTID", s.syncthingId, "syncthingId");
            TestRunner.assertEquals("workstation", s.perfMode, "perfMode");
            TestRunner.assertEquals("workstation", s.perfLock, "perfLock");
            TestRunner.assertEquals(Arrays.asList("desktop", "transcode"), s.activeLeases, "leases");
            TestRunner.assertTrue(s.thermalThrottled, "throttled");
            TestRunner.assertClose(2.69, s.p7MaxGhz, 0.01, "p7MaxGhz");
            TestRunner.assertEquals(366, s.gpuMinMhz, "gpuMinMhz");
            TestRunner.assertEquals(510, s.gpuCurMhz, "gpuCurMhz");
            TestRunner.assertClose(38.5, s.battTempC, 0.01, "battTempC");
            TestRunner.assertClose(43.65, s.shellTempC, 0.01, "shellTempC");
            TestRunner.assertTrue(s.isBypassActive(), "bypassActive");
            TestRunner.assertEquals("13.3", s.debianVersion, "debianVersion");
            TestRunner.assertTrue(s.debianMounted && s.debianShmMounted, "debianMounted");
            TestRunner.assertTrue(s.isDesktopActive(), "desktopActive");
            TestRunner.assertTrue(s.ffmpegActive, "ffmpegActive");
            TestRunner.assertEquals(15206, s.ramTotalMb, "ramTotalMb");
            TestRunner.assertEquals(7741, s.ramUsedMb, "ramUsedMb");
            TestRunner.assertEquals(24, s.ufsUsedPct, "ufsUsedPct");
            TestRunner.assertEquals(359, s.obsidianFiles, "obsidianFiles");
            TestRunner.assertEquals(2, s.mediaInCount, "mediaInCount");
            TestRunner.assertEquals(1, s.mediaOutCount, "mediaOutCount");
        });

        TestRunner.run("TelemetryParser detects USB tether drift when USB_FUNC or NCM0 is non-empty", () -> {
            String drifted = "USB_FUNC=ncm\nNCM0=192.168.42.129/24\n";
            TelemetrySnapshot s = TelemetryParser.parse(drifted, "loopback", 2000L);
            TestRunner.assertFalse(s.usbClean, "usbClean");
            TestRunner.assertEquals("ncm", s.usbFunction, "usbFunction");
        });

        TestRunner.run("TelemetryParser handles empty and malformed numbers without crashing", () -> {
            String bad = "UPTIME=NaN\nP7_MAX=bad\nBATT_TEMP=\nSHELL_TEMP=xyz\nUFS_INFO=933G\nOBS_FILES=-5\n";
            TelemetrySnapshot s = TelemetryParser.parse(bad, "su", 3000L);
            TestRunner.assertEquals(0L, s.uptimeSec, "uptime");
            TestRunner.assertClose(0.0, s.p7MaxGhz, 0.001, "p7MaxGhz");
            TestRunner.assertEquals("daily", s.perfMode, "defaultPerfMode");
            TestRunner.assertEquals(0, s.obsidianFiles, "clampedObsidian");
            TestRunner.assertEquals(0, s.activeLeases.size(), "emptyLeases");
        });
    }
}
