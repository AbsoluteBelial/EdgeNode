package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.ServiceGuideCatalog;
import com.op12.workstation.model.DebianStatus;
import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;

public final class DebianStatusTest {
    private static final String V460_READY = TestFixtures.join(
            TestFixtures.OP12_HEADER,
            "UPTIME=3200.0",
            TestFixtures.OP12_DAEMONS_HEALTHY,
            "DEB_VER=13.3",
            "DEB_MOUNTED=1",
            "DEB_SHM=1",
            "DEB_STATUS_V=1",
            "DEB_STATE=READY",
            "DEB_CORE_READY=1",
            "DEB_WORKSPACE_READY=1",
            "DEB_VAULT_READY=1",
            "DEB_ACTIVE=0",
            "DEB_REASON=all_7_mounts_verified",
            "DEB_AGE_SEC=2"
    );

    public static void registerAll() {
        TestRunner.run("DebianStatus parses v4.6.0 structured READY/PARTIAL/WAIT_UNLOCK/BUSY states and removes hardcoded bind", () -> {
            I18n.set(I18n.Lang.ZH);
            TelemetrySnapshot ready = TelemetryParser.parse(V460_READY, "loopback", 1000L);
            DebianStatus d = ready.metrics.debian;
            TestRunner.assertTrue(d.capable && d.coreReady && d.workspaceReady && d.vaultReady, "allReady");
            TestRunner.assertEquals("READY", d.state, "readyState");
            TestRunner.assertEquals(0, d.activeProcs, "zeroActive");
            ServiceItem debItem = TestFixtures.findService(ready, "debian");
            TestRunner.assertEquals(ServiceItem.State.RUNNING, debItem.state, "debRunning");
            TestRunner.assertFalse(debItem.detail.contains("/mnt/obsidian=bind"), "noHardcodedBind");
            TestRunner.assertTrue(DiagnosticsFormatter.format(ready).contains("Debian: ver=13.3 state=READY"), "diagDebian");

            // PARTIAL state (core ok, vault missing)
            String partialRaw = V460_READY
                    .replace("DEB_STATE=READY", "DEB_STATE=PARTIAL")
                    .replace("DEB_VAULT_READY=1", "DEB_VAULT_READY=0")
                    .replace("DEB_ACTIVE=0", "DEB_ACTIVE=1")
                    .replace("DEB_REASON=all_7_mounts_verified", "DEB_REASON=vault_bind_failed");
            TelemetrySnapshot partial = TelemetryParser.parse(partialRaw, "loopback", 1000L);
            TestRunner.assertEquals("PARTIAL", partial.metrics.debian.state, "partialState");
            TestRunner.assertTrue(partial.metrics.debian.coreReady && !partial.metrics.debian.vaultReady, "partialFlags");
            ServiceItem partialItem = TestFixtures.findService(partial, "debian");
            TestRunner.assertEquals(ServiceItem.State.ALERT, partialItem.state, "partialAlertState");
            TestRunner.assertTrue(partialItem.summary.contains("笔记未接入"), "partialSummaryZh");

            // WAIT_UNLOCK must NOT be treated as ERROR
            String waitRaw = V460_READY
                    .replace("DEB_MOUNTED=1", "DEB_MOUNTED=0")
                    .replace("DEB_CORE_READY=1", "DEB_CORE_READY=0")
                    .replace("DEB_WORKSPACE_READY=1", "DEB_WORKSPACE_READY=0")
                    .replace("DEB_VAULT_READY=1", "DEB_VAULT_READY=0")
                    .replace("DEB_STATE=READY", "DEB_STATE=WAIT_UNLOCK")
                    .replace("DEB_REASON=all_7_mounts_verified", "DEB_REASON=before_first_unlock");
            TelemetrySnapshot waitSnap = TelemetryParser.parse(waitRaw, "loopback", 1000L);
            ServiceItem waitItem = TestFixtures.findService(waitSnap, "debian");
            TestRunner.assertEquals(ServiceItem.State.IDLE, waitItem.state, "waitUnlockIdle");
            TestRunner.assertTrue(waitSnap.metrics.debian.reasonLabel().contains("解锁"), "waitUnlockLabel");
        });

        TestRunner.run("DebianStatus degrades gracefully on legacy v4.5 controller (Unverified) and exposes read-only doctor", () -> {
            I18n.set(I18n.Lang.EN);
            String legacyRaw = "STACK=LEGACY_OP12\nSCHEMA=2\nUPTIME=100\nPERF_MODE=daily\nBATT_CAP=80\n"
                    + "AGE_services=1\nDEB_VER=13.3\nDEB_MOUNTED=1\nDEB_SHM=1\n";
            TelemetrySnapshot leg = TelemetryParser.parse(legacyRaw, "loopback", 1000L);
            TestRunner.assertFalse(leg.metrics.debian.capable, "legacyNotCapable");
            TestRunner.assertEquals("UNVERIFIED", leg.metrics.debian.state, "legacyUnverifiedState");
            ServiceItem debItem = TestFixtures.findService(leg, "debian");
            TestRunner.assertTrue(debItem.statusLabel.contains("Unverified"), "legacyUnverifiedLabel");
            TestRunner.assertFalse(debItem.detail.contains("/mnt/obsidian=bind"), "legacyNoFakeBind");

            ServiceGuide guide = ServiceGuideCatalog.forService("debian", leg);
            TestRunner.assertTrue(guide.entryActions.stream().anyMatch(a -> "deb:doctor".equals(a.target)), "hasDoctorAction");
            TestRunner.assertTrue(guide.entryActions.stream().anyMatch(a -> "deb:mount-core".equals(a.target)), "hasMountCoreAction");
            TestRunner.assertTrue(guide.entryActions.stream().anyMatch(a -> "deb:task-selftest".equals(a.target)), "hasTaskSelftestAction");
            TestRunner.assertTrue(guide.entryActions.stream().anyMatch(a -> "deb:task-list".equals(a.target)), "hasTaskListAction");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("DebianStatus v4.8.2 parses F05 mount ownership mismatch, unknown ownership, and open-FD blockers", () -> {
            I18n.set(I18n.Lang.ZH);
            String swappedRaw = V460_READY
                    .replace("DEB_STATE=READY", "DEB_STATE=ERROR")
                    .replace("DEB_REASON=all_7_mounts_verified", "DEB_REASON=owned_mount_replaced")
                    + "\nDEB_OWNERSHIP=mismatch";
            TelemetrySnapshot swapped = TelemetryParser.parse(swappedRaw, "loopback", 1000L);
            TestRunner.assertEquals("mismatch", swapped.metrics.debian.ownership, "ownershipMismatch");
            TestRunner.assertTrue(swapped.metrics.debian.reasonLabel().contains("外部替换"), "replacedReasonZh");

            String unknownOwnRaw = V460_READY
                    .replace("DEB_STATE=READY", "DEB_STATE=ERROR")
                    .replace("DEB_REASON=all_7_mounts_verified", "DEB_REASON=ownership_unknown")
                    + "\nDEB_OWNERSHIP=unknown";
            TelemetrySnapshot unknownOwn = TelemetryParser.parse(unknownOwnRaw, "loopback", 1000L);
            TestRunner.assertEquals("unknown", unknownOwn.metrics.debian.ownership, "ownershipUnknown");
            TestRunner.assertTrue(unknownOwn.metrics.debian.reasonLabel().contains("归属不明"), "unknownReasonZh");

            String fdRaw = V460_READY
                    .replace("DEB_REASON=all_7_mounts_verified", "DEB_REASON=open_fds_inside_rootfs")
                    + "\nDEB_OWNERSHIP=manual";
            TelemetrySnapshot fdSnap = TelemetryParser.parse(fdRaw, "loopback", 1000L);
            TestRunner.assertTrue(fdSnap.metrics.debian.reasonLabel().contains("打开文件句柄"), "openFdReasonZh");
            TestRunner.assertEquals("manual", fdSnap.metrics.debian.ownership, "openFdOwnershipManual");

            // B08: BUSY with unknown (-1) activeProcs must NOT fabricate Busy (1)
            String busyUnknownRaw = V460_READY
                    .replace("DEB_STATE=READY", "DEB_STATE=BUSY")
                    .replace("DEB_ACTIVE=0", "DEB_ACTIVE=-1");
            TelemetrySnapshot busyUnknown = TelemetryParser.parse(busyUnknownRaw, "loopback", 1000L);
            TestRunner.assertEquals("运行中 (?)", busyUnknown.metrics.debian.stateLabel(), "busyUnknownActiveZh");
            I18n.set(I18n.Lang.EN);
            TestRunner.assertEquals("Busy (?)", busyUnknown.metrics.debian.stateLabel(), "busyUnknownActiveEn");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("DebianStatus v2 private mount-namespace protocol gates LEGACY_OP12 mount/umount safely", () -> {
            // Legacy v1 remains strictly blocked
            TelemetrySnapshot legacyV1 = TelemetryParser.parse(V460_READY, "loopback", 1000L);
            TestRunner.assertFalse(legacyV1.metrics.debian.privateNsCapable, "v1NotPrivateCapable");
            TestRunner.assertFalse(
                    ServiceActionPolicy.evaluate("deb:umount", legacyV1, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v1UmountBlocked");
            TestRunner.assertEquals(
                    null,
                    ServiceActionPolicy.resolveDebianCommand("deb:mount", StackMode.LEGACY_OP12, "/data/adb/ap/bin/op12_debian"),
                    "v1MountCmdNull");

            // v2 private_ready (IDLE): mount & mount-core allowed, umount denied
            String v2IdleRaw = V460_READY
                    .replace("DEB_STATUS_V=1", "DEB_STATUS_V=2\nDEB_NS_MODE=private_ready\nDEB_OWNERSHIP=ok")
                    .replace("DEB_MOUNTED=1", "DEB_MOUNTED=0")
                    .replace("DEB_STATE=READY", "DEB_STATE=IDLE")
                    .replace("DEB_CORE_READY=1", "DEB_CORE_READY=0")
                    .replace("DEB_WORKSPACE_READY=1", "DEB_WORKSPACE_READY=0")
                    .replace("DEB_VAULT_READY=1", "DEB_VAULT_READY=0");
            TelemetrySnapshot v2Idle = TelemetryParser.parse(v2IdleRaw, "loopback", 1000L);
            TestRunner.assertTrue(v2Idle.metrics.debian.privateNsCapable, "v2ReadyPrivateCapable");
            TestRunner.assertTrue(
                    ServiceActionPolicy.evaluate("deb:mount", v2Idle, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v2IdleMountAllowed");
            TestRunner.assertTrue(
                    ServiceActionPolicy.evaluate("deb:mount-core", v2Idle, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v2IdleMountCoreAllowed");
            TestRunner.assertFalse(
                    ServiceActionPolicy.evaluate("deb:umount", v2Idle, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v2IdleUmountBlocked");
            TestRunner.assertEquals(
                    "/data/adb/ap/bin/op12_debian mount && /data/adb/ap/bin/op12_debian status-refresh",
                    ServiceActionPolicy.resolveDebianCommand("deb:mount", StackMode.LEGACY_OP12, "/data/adb/ap/bin/op12_debian", true),
                    "v2MountCmd");

            // v2 private_holder (READY, DEB_MOUNTED=0 on host, active=0, ownership=ok)
            String v2HolderRaw = V460_READY
                    .replace("DEB_STATUS_V=1", "DEB_STATUS_V=2\nDEB_NS_MODE=private_holder\nDEB_OWNERSHIP=ok")
                    .replace("DEB_MOUNTED=1", "DEB_MOUNTED=0");
            TelemetrySnapshot v2Holder = TelemetryParser.parse(v2HolderRaw, "loopback", 1000L);
            TestRunner.assertTrue(v2Holder.metrics.debian.privateNsCapable, "v2HolderPrivateCapable");
            TestRunner.assertTrue(v2Holder.metrics.debian.isMountedOnline(), "v2HolderIsMountedOnline");
            TestRunner.assertEquals(
                    ServiceCatalogMapper.countOnline(v2Idle) + 1,
                    ServiceCatalogMapper.countOnline(v2Holder),
                    "v2HolderCountedOnlineEvenWhenHostUnmounted");
            String v2HolderDiag = DiagnosticsFormatter.format(v2Holder);
            TestRunner.assertTrue(v2HolderDiag.contains("debian=mounted"), "v2HolderDiagMounted");
            TestRunner.assertTrue(v2HolderDiag.contains("ns=private_holder"), "v2HolderDiagNsMode");
            ServiceActionPolicy.Decision umountDec = ServiceActionPolicy.evaluate(
                    "deb:umount", v2Holder, StackMode.LEGACY_OP12, PrivilegeMode.ROOT);
            TestRunner.assertTrue(umountDec.allowed, "v2HolderUmountAllowed");
            TestRunner.assertTrue(umountDec.confirmRequired, "v2HolderUmountConfirm");
            TestRunner.assertFalse(
                    ServiceActionPolicy.evaluate("deb:mount", v2Holder, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v2HolderAlreadyMounted");

            // v2 fail-closed: missing DEB_OWNERSHIP defaults to unknown and blocks mount/umount/exec
            String v2MissingOwnRaw = V460_READY
                    .replace("DEB_STATUS_V=1", "DEB_STATUS_V=2\nDEB_NS_MODE=private_ready")
                    .replace("DEB_MOUNTED=1", "DEB_MOUNTED=0")
                    .replace("DEB_STATE=READY", "DEB_STATE=IDLE")
                    .replace("DEB_CORE_READY=1", "DEB_CORE_READY=0")
                    .replace("DEB_WORKSPACE_READY=1", "DEB_WORKSPACE_READY=0")
                    .replace("DEB_VAULT_READY=1", "DEB_VAULT_READY=0");
            TelemetrySnapshot v2MissingOwn = TelemetryParser.parse(v2MissingOwnRaw, "loopback", 1000L);
            TestRunner.assertEquals("unknown", v2MissingOwn.metrics.debian.ownership, "v2MissingOwnershipFailClosed");
            TestRunner.assertFalse(
                    ServiceActionPolicy.evaluate("deb:mount", v2MissingOwn, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v2MissingOwnershipBlocksMount");

            // v2 stale services or WAIT_UNLOCK or non-ok ownership must block mount/mount-core
            TelemetrySnapshot v2Stale = TelemetryParser.parse(
                    v2IdleRaw.replace("AGE_services=2", "AGE_services=16"), "loopback", 1000L);
            TestRunner.assertFalse(
                    ServiceActionPolicy.evaluate("deb:mount", v2Stale, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v2StaleBlocksMount");
            TelemetrySnapshot v2WaitUnlock = TelemetryParser.parse(
                    v2IdleRaw.replace("DEB_STATE=IDLE", "DEB_STATE=WAIT_UNLOCK"), "loopback", 1000L);
            TestRunner.assertFalse(
                    ServiceActionPolicy.evaluate("deb:mount", v2WaitUnlock, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v2WaitUnlockBlocksMount");
            TelemetrySnapshot v2ManualOwn = TelemetryParser.parse(
                    v2IdleRaw.replace("DEB_OWNERSHIP=ok", "DEB_OWNERSHIP=manual"), "loopback", 1000L);
            TestRunner.assertFalse(
                    ServiceActionPolicy.evaluate("deb:mount-core", v2ManualOwn, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "v2ManualOwnBlocksMountCore");

            // v2 host_manual: never privateNsCapable, auto umount strictly refused
            String v2ManualRaw = V460_READY
                    .replace("DEB_STATUS_V=1", "DEB_STATUS_V=2\nDEB_NS_MODE=host_manual\nDEB_OWNERSHIP=manual");
            TelemetrySnapshot v2Manual = TelemetryParser.parse(v2ManualRaw, "loopback", 1000L);
            TestRunner.assertFalse(v2Manual.metrics.debian.privateNsCapable, "hostManualNotPrivateCapable");
            TestRunner.assertFalse(
                    ServiceActionPolicy.evaluate("deb:umount", v2Manual, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                    "hostManualUmountRefused");

            // Guide copy aligns with v2 private namespace capability vs v1 protection lock
            I18n.set(I18n.Lang.ZH);
            ServiceGuide v2Guide = ServiceGuideCatalog.forService("debian", v2Idle, StackMode.LEGACY_OP12);
            String v2GuideText = v2Guide.whatItIs + "\n" + String.join("\n", v2Guide.quickStartSteps);
            TestRunner.assertFalse(v2GuideText.contains("已禁手控挂卸"), "v2GuideNoContradictoryLockText");
            TestRunner.assertFalse(v2GuideText.contains("骁龙"), "v2GuideOmitsSocMarketing");
            ServiceGuide v1Guide = ServiceGuideCatalog.forService("debian", legacyV1, StackMode.LEGACY_OP12);
            TestRunner.assertTrue(String.join("\n", v1Guide.quickStartSteps).contains("F05.1"), "v1GuideKeepsProtectionHint");
            ServiceGuide stGuide = ServiceGuideCatalog.forService("syncthing", v2Idle, StackMode.LEGACY_OP12);
            TestRunner.assertFalse(stGuide.whenToUse.contains("UFS 4.0"), "syncthingGuideOmitsUfsModel");
        });

        TestRunner.run("DiagnosticsFormatter omits unnecessary hardware model name like PJD110 and CPU arch codenames", () -> {
            String explicitModelRaw = V460_READY + "\nMODEL=PJD110";
            TelemetrySnapshot snap = TelemetryParser.parse(explicitModelRaw, "loopback", 1000L);
            String diag = DiagnosticsFormatter.format(snap);
            TestRunner.assertTrue(diag.contains("Node: Android 16"), "diagNodeLine");
            TestRunner.assertFalse(diag.contains("PJD110"), "diagOmitsPjd110");
            TestRunner.assertFalse(diag.contains("X4 max"), "diagOmitsX4Codename");
            TestRunner.assertFalse(diag.contains("A720 max"), "diagOmitsA720Codename");
        });
    }
}
