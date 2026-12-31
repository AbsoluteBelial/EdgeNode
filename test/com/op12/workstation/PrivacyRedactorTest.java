package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.PrivacyRedactor;
import com.op12.workstation.model.TelemetrySnapshot;

public final class PrivacyRedactorTest {
    private static final String CANARY_SERIAL = "FAKE-SERIAL-9999";
    private static final String CANARY_MODEL = "FAKE-MODEL-X1";
    private static final String CANARY_TS_IP = "100.64.99.201";
    private static final String CANARY_LAN_IP = "192.168.55.88";
    private static final String CANARY_MAC = "AA:BB:CC:DD:EE:FF";
    private static final String CANARY_ST_ID = "AAAAAAA-BBBBBBB-CCCCCCC-DDDDDDD-EEEEEEE-FFFFFFF-GGGGGGG-HHHHHHH";
    private static final String CANARY_ST_COMPACT = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567ABCDEFGHIJKLMNOPQRSTUVWX";
    private static final String CANARY_UUID = "12345678-1234-1234-1234-123456789abc";
    private static final String CANARY_SSH = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIFakeKeyData alice@host";

    public static void registerAll() {
        TestRunner.run("PrivacyRedactor redacts multi-line sensitive logs and preserves safe endpoints/versions", () -> {
            String raw = String.join("\n",
                    "EdgeNode v4.9.2 / Debian 13.3 / Android 15 / release v1.2.3.4",
                    "Loopback=http://127.0.0.1:18081 Sync=http://127.0.0.1:8384 Bind=0.0.0.0 V6=[::1]:8080",
                    "SafePaths=/sdcard/Workstation/shared/report.csv /data/adb/op12_ws /data/local/tmp/probe /mnt/workstation/out",
                    "SERIAL=" + CANARY_SERIAL,
                    "MODEL=" + CANARY_MODEL,
                    "HW_MODEL=" + CANARY_MODEL,
                    "ST_ID=" + CANARY_ST_ID,
                    "TS_IP=" + CANARY_TS_IP,
                    "NCM0=" + CANARY_LAN_IP + "/24",
                    "BOOT_ID=" + CANARY_UUID,
                    "HOST=workstation.internal HOSTNAME=alice-laptop",
                    "empty_ts: TS_IP=",
                    "peer=" + CANARY_TS_IP + " raw=" + CANARY_LAN_IP + " pub=1.2.3.4 mac=" + CANARY_MAC,
                    "v6=fd7a:115c:a1e0::ab12:cd34 st=" + CANARY_ST_ID + " compact=" + CANARY_ST_COMPACT,
                    "uuid=" + CANARY_UUID + " mail=a@b.c",
                    "unix=/home/alice/secret win1=C:\\Users\\alice\\docs win2=C:/Users/alice/docs",
                    "auth: Bearer secret_tok_123 token=tok_abc password=pw_xyz api_key=key_999",
                    CANARY_SSH,
                    "-----BEGIN OPENSSH PRIVATE KEY-----",
                    "b3BlbnNzaC1rZXktdjEAAAAABG5vbmU=",
                    "-----END OPENSSH PRIVATE KEY-----"
            );

            String redacted = PrivacyRedactor.redactText(raw);
            TestRunner.assertFalse(PrivacyRedactor.containsSensitiveInfo(redacted), "noSensitiveInfoAfterRedact");
            TestRunner.assertTrue(PrivacyRedactor.containsSensitiveInfo(raw), "rawDetectedAsSensitive");

            // Preserved safe values
            TestRunner.assertTrue(redacted.contains("v4.9.2"), "keepVersion3");
            TestRunner.assertTrue(redacted.contains("13.3"), "keepVersion2");
            TestRunner.assertTrue(redacted.contains("Android 15"), "keepAndroidVer");
            TestRunner.assertTrue(redacted.contains("v1.2.3.4"), "keepVersion4Prefixed");
            TestRunner.assertTrue(redacted.contains("127.0.0.1:18081"), "keepLoopback18081");
            TestRunner.assertTrue(redacted.contains("127.0.0.1:8384"), "keepLoopback8384");
            TestRunner.assertTrue(redacted.contains("0.0.0.0"), "keepBindZero");
            TestRunner.assertTrue(redacted.contains("[::1]:8080"), "keepIpv6Loopback");
            TestRunner.assertTrue(redacted.contains("/sdcard/Workstation/shared/report.csv"), "keepSdcard");
            TestRunner.assertTrue(redacted.contains("/data/adb/op12_ws"), "keepDataAdb");
            TestRunner.assertTrue(redacted.contains("/data/local/tmp/probe"), "keepDataLocalTmp");
            TestRunner.assertTrue(redacted.contains("/mnt/workstation/out"), "keepMntWorkstation");
            TestRunner.assertTrue(redacted.contains("TS_IP=\n") || redacted.contains("empty_ts: TS_IP="), "keepEmptyTsIp");

            // Redacted canary tokens
            TestRunner.assertFalse(redacted.contains(CANARY_SERIAL), "stripSerial");
            TestRunner.assertFalse(redacted.contains(CANARY_MODEL), "stripModel");
            TestRunner.assertFalse(redacted.contains(CANARY_TS_IP), "stripTsIp");
            TestRunner.assertFalse(redacted.contains(CANARY_LAN_IP), "stripLanIp");
            TestRunner.assertFalse(redacted.contains("pub=1.2.3.4"), "stripPublicIpv4");
            TestRunner.assertTrue(redacted.contains("pub=[redacted-ip]"), "replacePublicIpv4");
            TestRunner.assertFalse(redacted.contains(CANARY_MAC), "stripMac");
            TestRunner.assertFalse(redacted.contains("fd7a:115c:a1e0::ab12:cd34"), "stripIpv6");
            TestRunner.assertFalse(redacted.contains(CANARY_ST_ID), "stripSyncthingId");
            TestRunner.assertFalse(redacted.contains(CANARY_ST_COMPACT), "stripCompactSyncthingId");
            TestRunner.assertFalse(redacted.contains(CANARY_UUID), "stripUuid");
            TestRunner.assertFalse(redacted.contains("a@b.c"), "stripEmail");
            TestRunner.assertFalse(redacted.contains("/home/alice"), "stripUnixUser");
            TestRunner.assertFalse(redacted.contains("\\alice\\"), "stripWinBackslashUser");
            TestRunner.assertFalse(redacted.contains("/alice/"), "stripWinSlashUser");
            TestRunner.assertTrue(redacted.contains("/home/<user>/secret"), "unixUserPlaceholder");
            TestRunner.assertTrue(redacted.contains("C:\\Users\\<user>\\docs"), "winUserPlaceholder");
            TestRunner.assertTrue(redacted.contains("C:/Users/<user>/docs"), "winSlashPlaceholder");
            TestRunner.assertFalse(redacted.contains("secret_tok_123"), "stripBearer");
            TestRunner.assertFalse(redacted.contains("tok_abc"), "stripToken");
            TestRunner.assertFalse(redacted.contains("pw_xyz"), "stripPassword");
            TestRunner.assertFalse(redacted.contains("key_999"), "stripApiKey");
            TestRunner.assertFalse(redacted.contains("AAAAC3NzaC1lZDI1NTE5AAAAIFakeKeyData"), "stripSshKey");
            TestRunner.assertFalse(redacted.contains("b3BlbnNzaC1rZXktdjEAAAAABG5vbmU="), "stripPrivateKeyBody");
        });

        TestRunner.run("PrivacyRedactor helpers handle clipboard, maskIp, and maskDeviceId", () -> {
            TestRunner.assertEquals("peer=[redacted-ip]",
                    PrivacyRedactor.redactClipboard("  peer=" + CANARY_TS_IP + "  \n"), "clipboardTrimAndRedact");
            TestRunner.assertEquals("", PrivacyRedactor.maskIp(null), "maskIpNull");
            TestRunner.assertEquals("", PrivacyRedactor.maskIp("—"), "maskIpInvalid");
            TestRunner.assertEquals("127.0.0.1", PrivacyRedactor.maskIp("127.0.0.1"), "maskIpLoopback");
            TestRunner.assertEquals("***.***.***.201", PrivacyRedactor.maskIp(CANARY_TS_IP), "maskIpValid");

            TestRunner.assertEquals("", PrivacyRedactor.maskDeviceId(null), "maskIdNull");
            TestRunner.assertEquals("AAAA\u2026HHHH", PrivacyRedactor.maskDeviceId(CANARY_ST_ID), "maskIdShort");
            TestRunner.assertEquals("[redacted-id]", PrivacyRedactor.maskDeviceId(CANARY_ST_ID, true), "maskIdFull");
            TestRunner.assertEquals("[redacted-id]", PrivacyRedactor.maskDeviceId("SHORT"), "maskIdUnder8");
        });

        TestRunner.run("DiagnosticsFormatter redacts injected sensitive values across free-text fields", () -> {
            String injected = String.join("\n",
                    "SCHEMA=2",
                    "SERIAL=" + CANARY_SERIAL,
                    "MODEL=" + CANARY_MODEL,
                    "ANDROID=15",
                    "TS_IP=" + CANARY_TS_IP,
                    "ST_ID=" + CANARY_ST_ID,
                    "PERF_MODE=workstation",
                    "PERF_LOCK=lock_Bearer secret_tok_123",
                    "PERF_LEASES=desktop,/home/alice/secret",
                    "USB_FUNC=ncm_" + CANARY_LAN_IP,
                    "NCM0_UP=1",
                    "SHELL_SENSOR=skin_" + CANARY_MAC,
                    "DEB_VER=13.3",
                    "DEB_MOUNTED=0",
                    "DEB_STATUS_V=1",
                    "DEB_STATE=ERROR",
                    "DEB_OWNERSHIP=mismatch",
                    "DEB_REASON=fail_C:\\Users\\alice\\docs_" + CANARY_UUID,
                    "AGE_services=2",
                    "AGE_storage=2",
                    "AGE_usb=2"
            );
            TelemetrySnapshot snap = TelemetryParser.parse(injected, "loopback", 1000L);
            String report = DiagnosticsFormatter.format(snap);
            TestRunner.assertFalse(PrivacyRedactor.containsSensitiveInfo(report), "diagZeroSensitiveInfo");
            TestRunner.assertFalse(report.contains(CANARY_SERIAL), "diagNoSerial");
            TestRunner.assertFalse(report.contains(CANARY_MODEL), "diagNoModel");
            TestRunner.assertFalse(report.contains(CANARY_TS_IP), "diagNoTsIp");
            TestRunner.assertFalse(report.contains(CANARY_LAN_IP), "diagNoLanIp");
            TestRunner.assertFalse(report.contains(CANARY_MAC), "diagNoMac");
            TestRunner.assertFalse(report.contains(CANARY_ST_ID), "diagNoStId");
            TestRunner.assertFalse(report.contains(CANARY_UUID), "diagNoUuid");
            TestRunner.assertFalse(report.contains("secret_tok_123"), "diagNoBearer");
            TestRunner.assertFalse(report.contains("/home/alice"), "diagNoUnixUser");
            TestRunner.assertFalse(report.contains("\\alice\\"), "diagNoWinUser");
        });
    }
}
