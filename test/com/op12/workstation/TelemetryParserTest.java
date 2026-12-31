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
            TestRunner.assertEquals("", s.serial, "serialRedacted");
            TestRunner.assertEquals("EdgeNode", s.model, "modelAlwaysNeutral");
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
            TestRunner.assertTrue(s.isNotCharging(), "notCharging");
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

        TestRunner.run("OP12 v2 reads four policies, actual zram allocation, and verified services", () -> {
            String v2 = FULL_PAYLOAD + "\nSCHEMA=2\nP0_CUR=556800\nP2_CUR=614400\nP5_CUR=499200\nP7_CUR=672000"
                    + "\nGPU_BUSY=5 %\nSHELL_SENSOR=shell_back\nZRAM_RAW=6442450944\nZRAM_RAM=1610612736"
                    + "\nAGE_services=4\nAGE_storage=60\nAGE_usb=20\nUSB_ONLINE=1\nCHARGE_ENABLE=0"
                    + "\nVAULT_READY=0\nSSH_READY=1\nSYNC_READY=0\nSOC_TEMP=35100";
            TelemetrySnapshot s = TelemetryParser.parse(v2, "loopback", 123);
            TestRunner.assertTrue(s.metrics.chargingPaused && s.sshdRunning && !s.syncthingRunning, "health");
            TestRunner.assertFalse(s.metrics.vaultReady, "missing vault");
            TestRunner.assertClose(0.672, s.metrics.p7Ghz, .001, "P7 current");
            TestRunner.assertClose(0.6144, s.metrics.p2Ghz, .001, "P2 current");
            TestRunner.assertClose(0.4992, s.metrics.p5Ghz, .001, "P5 current");
            TestRunner.assertClose(0.5568, s.metrics.p0Ghz, .001, "P0 current");
            TestRunner.assertClose(1.5, s.metrics.zramGiB, .001, "zram actual");
            TestRunner.assertClose(4, s.metrics.zramRatio, .001, "ratio");
            TestRunner.assertEquals(5, s.metrics.gpuBusy, "gpu");
            TestRunner.assertFalse(TelemetryParser.parse(v2 + "\nAGE_services=16", "x", 1).metrics.servicesFresh, "stale");
            TestRunner.assertFalse(TelemetryParser.parse(FULL_PAYLOAD, "x", 1).metrics.chargingPaused, "no inferred bypass");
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

        TestRunner.run("TelemetryParser requires positive integer PIDs and fresh services for daemon running flags", () -> {
            String nonPositive = String.join("\n",
                    "D_SSHD=0",
                    "D_SYNCTHING=-12",
                    "D_FILESHARE=-",
                    "D_AUTO=none",
                    "D_GUARD=stopped"
            );
            TelemetrySnapshot invalid = TelemetryParser.parse(nonPositive, "loopback", 4000L);
            TestRunner.assertFalse(invalid.sshdRunning, "zeroPidSshd");
            TestRunner.assertFalse(invalid.syncthingRunning, "negativePidSyncthing");
            TestRunner.assertFalse(invalid.fileshareRunning, "dashPidFileshare");
            TestRunner.assertFalse(invalid.autoRunning, "nonePidAuto");
            TestRunner.assertFalse(invalid.guardRunning, "stoppedPidGuard");

            String freshPositive = FULL_PAYLOAD.replace("D_FILESHARE=", "D_FILESHARE=9001")
                    + "\nSCHEMA=2\nAGE_services=4\nSSH_READY=1\nSYNC_READY=1";
            TelemetrySnapshot valid = TelemetryParser.parse(freshPositive, "loopback", 4100L);
            TestRunner.assertTrue(valid.metrics.servicesFresh, "freshServices");
            TestRunner.assertTrue(valid.fileshareRunning, "positivePidFileshare");

            String staleFileshare = FULL_PAYLOAD.replace("D_FILESHARE=", "D_FILESHARE=9001")
                    + "\nSCHEMA=2\nAGE_services=16";
            TelemetrySnapshot stale = TelemetryParser.parse(staleFileshare, "loopback", 4200L);
            TestRunner.assertFalse(stale.metrics.servicesFresh, "staleServices");
            TestRunner.assertFalse(stale.fileshareRunning, "staleFileshareStopped");
        });

        TestRunner.run("TelemetryParser normalizes placeholder TS_IP values to empty string", () -> {
            TelemetrySnapshot emDash = TelemetryParser.parse("TS_IP= — \n", "loopback", 5000L);
            TestRunner.assertEquals("", emDash.tailscaleIp, "emDashTailscaleIp");
            TelemetrySnapshot hyphen = TelemetryParser.parse("TS_IP=-\n", "loopback", 5100L);
            TestRunner.assertEquals("", hyphen.tailscaleIp, "hyphenTailscaleIp");
        });

        TestRunner.run("TelemetryParser uses neutral defaults, ignores SERIAL, and supports NCM0_UP", () -> {
            TelemetrySnapshot empty = TelemetryParser.parse("UPTIME=60\nSERIAL=FAKE-SERIAL-9999\n", "loopback", 6000L);
            TestRunner.assertEquals("", empty.serial, "ignoredSerial");
            TestRunner.assertEquals("EdgeNode", empty.model, "neutralModelDefault");
            TestRunner.assertEquals("", empty.androidVersion, "neutralAndroidDefault");
            TestRunner.assertFalse("OnePlus 12".equals(empty.model), "noHardcodedPhoneModel");

            TelemetrySnapshot ncmUp = TelemetryParser.parse("USB_FUNC=none\nNCM0_UP=1\n", "loopback", 6100L);
            TestRunner.assertFalse(ncmUp.usbClean, "ncm0UpMeansNotClean");

            TelemetrySnapshot ncmDown = TelemetryParser.parse("USB_FUNC=none\nNCM0_UP=0\n", "loopback", 6200L);
            TestRunner.assertTrue(ncmDown.usbClean, "ncm0DownMeansClean");

            TelemetrySnapshot legacyNcm = TelemetryParser.parse("USB_FUNC=\nNCM0=10.0.0.2\n", "loopback", 6300L);
            TestRunner.assertFalse(legacyNcm.usbClean, "legacyNcm0MeansNotClean");

            TelemetrySnapshot tsUpOnly = TelemetryParser.parse("UPTIME=60\nTS_UP=1\n", "loopback", 6400L);
            TestRunner.assertEquals("", tsUpOnly.tailscaleIp, "tsUpWithoutRawIp");
            TestRunner.assertTrue(tsUpOnly.tailscaleConnected, "tsConnectedFlag");

            // Even direct constructor callers cannot retain raw model or serial
            TelemetrySnapshot direct = new TelemetrySnapshot(
                    1000L, "loopback", "RAW-SERIAL-CANARY", "SYNTH-MODEL-X", "16", 60L,
                    "", true, "", false, false, false, false, false, "",
                    "daily", "", java.util.Collections.emptyList(), false,
                    0, 0, 0, 0, 0, 0, 0, "0", false, "0",
                    30, 31, 80, "Charging", "13.3", false, false, false, false,
                    8192, 2048, 0, 0, "-", "-", "-", 0, 0, 0, 0,
                    new com.op12.workstation.model.DeviceMetrics(java.util.Collections.emptyMap()));
            TestRunner.assertEquals("", direct.serial, "ctorStripsSerial");
            TestRunner.assertEquals("EdgeNode", direct.model, "ctorNeutralModel");
        });

        TestRunner.run("TelemetryParser.sanitizeTelemetryPayload strips untrusted loopback identity and injects authorized identity only", () -> {
            String loopbackRaw = String.join("\n",
                    "STACK=EDGENODE",
                    "MODEL=SYNTH-DEVICE-9",
                    "SERIAL=SER-9999",
                    "TS_IP=100.64.55.77",
                    "ST_ID=AAAAAAA-BBBBBBB-CCCCCCC-DDDDDDD-EEEEEEE-FFFFFFF-GGGGGGG-HHHHHHH",
                    "NCM0=192.168.42.10/24",
                    "UPTIME=120",
                    "PERF_MODE=daily",
                    "BATT_CAP=80"
            );
            String unauth = TelemetryParser.sanitizeTelemetryPayload(
                    loopbackRaw, false, "2222222-3333333-4444444-5555555-6666666-7777777-AAAAAAA-BBBBBBB", "100.64.88.99");
            TestRunner.assertFalse(unauth.contains("SYNTH-DEVICE-9"), "stripModel");
            TestRunner.assertFalse(unauth.contains("SER-9999"), "stripSerial");
            TestRunner.assertFalse(unauth.contains("100.64.55.77"), "stripUntrustedLoopbackTsIp");
            TestRunner.assertFalse(unauth.contains("100.64.88.99"), "noInjectWhenUnauth");
            TestRunner.assertFalse(unauth.contains("AAAAAAA-BBBBBBB"), "stripUntrustedStId");
            TestRunner.assertTrue(unauth.contains("TS_UP=1"), "preserveTsConnectedBool");
            TestRunner.assertTrue(unauth.contains("NCM0_UP=1"), "preserveNcmBool");

            String auth = TelemetryParser.sanitizeTelemetryPayload(
                    loopbackRaw, true, "2222222-3333333-4444444-5555555-6666666-7777777-AAAAAAA-BBBBBBB", "100.64.88.99");
            TestRunner.assertFalse(auth.contains("100.64.55.77"), "neverUseLoopbackTsIp");
            TestRunner.assertTrue(auth.contains("TS_IP=100.64.88.99"), "injectVerifiedPrivateTsIp");
            TestRunner.assertTrue(auth.contains("ST_ID=2222222-3333333-4444444-5555555-6666666-7777777-AAAAAAA-BBBBBBB"), "injectVerifiedPrivateStId");
        });
    }
}
