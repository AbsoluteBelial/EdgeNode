package com.op12.workstation;

import com.op12.workstation.data.RuntimeLocator;
import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.NotesAccess;
import com.op12.workstation.domain.NotesAccess.ProbeState;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.domain.ServiceActionPolicy.Decision;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.ServiceGuideCatalog;
import com.op12.workstation.domain.WorkflowReadiness;
import com.op12.workstation.domain.WorkflowReadiness.HubState;
import com.op12.workstation.domain.WorkflowReadiness.Tone;
import com.op12.workstation.model.DebianTaskSummary;
import com.op12.workstation.model.DebianTaskSummary.BackupStatusInfo;
import com.op12.workstation.model.DeviceMetrics;
import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ServiceReadinessTest {
    private static final String[] DEBIAN_EXEC_ACTIONS = {
            "deb:sysinfo", "deb:ls-obsidian", "deb:py-test",
            "deb:ls-ws", "deb:net", "deb:apt-update", "deb:exec"
    };

    private static final String[] ALL_DEBIAN_HOST_ACTIONS = {
            "deb:doctor", "deb:mount", "deb:mount-core", "deb:umount",
            "deb:sysinfo", "deb:ls-obsidian", "deb:py-test",
            "deb:ls-ws", "deb:net", "deb:apt-update", "deb:exec"
    };

    private static final String[] OP12_ONLY_ACTIONS = {
            "deb:task-list", "deb:task-selftest", "deb:notes-clear", "deb:media-report",
            "watch:events", "watch:recover:ssh", "tcq:probe", "tcq:reconcile", "sys:endurance"
    };

    public static void registerAll() {
        registerMeshIpTests();
        registerStackAndFileshareTests();
        registerDebianSecurityTests();
        registerWorkflowReadinessTests();
        registerBackupStatusTests();
    }

    private static void registerMeshIpTests() {
        TestRunner.run("ServiceActionPolicy.meshIp and normalizeIpv4 enforce strict IPv4 and freshness", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                TestRunner.assertEquals("", ServiceActionPolicy.meshIp(null), "nullSnapshot");
                TelemetrySnapshot noMetrics = new TelemetrySnapshot(
                        1000L, "loopback", "S1", "PJD110", "16", 100L, "", true, "100.64.0.10",
                        false, false, false, false, false, "", "daily", "", Collections.emptyList(),
                        false, 0, 0, 0, 0, 0, 0, 0, "0.00", false, "0",
                        30.0, 31.0, 80, "Not charging", "13.3", false, false, false, false,
                        16000, 4000, 4096, 0, "100G", "10G", "90G", 10, 0, 0, 0,
                        null, StackMode.LEGACY_OP12
                );
                TestRunner.assertEquals("", ServiceActionPolicy.meshIp(noMetrics), "nullMetrics");

                for (String valid : new String[] { "100.64.0.10", "10.0.0.1", " 192.168.1.1 " }) {
                    String expected = valid.trim();
                    TestRunner.assertEquals(expected, ServiceActionPolicy.normalizeIpv4(valid), "norm:" + expected);
                    TelemetrySnapshot fresh = snapWithIp(StackMode.LEGACY_OP12, valid, false, 15);
                    TelemetrySnapshot stale = snapWithIp(StackMode.LEGACY_OP12, valid, false, 16);
                    TestRunner.assertEquals(expected, ServiceActionPolicy.meshIp(fresh), "fresh:" + expected);
                    TestRunner.assertEquals("", ServiceActionPolicy.meshIp(stale), "stale:" + expected);
                }

                TelemetrySnapshot parsedFresh = TelemetryParser.parse(
                        "SCHEMA=2\nAGE_services=15\nTS_IP=100.64.0.10\n", "loopback", 1000L);
                TelemetrySnapshot parsedStale = TelemetryParser.parse(
                        "SCHEMA=2\nAGE_services=16\nTS_IP=100.64.0.10\n", "loopback", 1000L);
                TestRunner.assertEquals("100.64.0.10", ServiceActionPolicy.meshIp(parsedFresh), "parsedFresh15");
                TestRunner.assertEquals("", ServiceActionPolicy.meshIp(parsedStale), "parsedStale16");

                String[] invalidInputs = {
                        "", null, "\u2014", "-", "0.0.0.0", "100.64.0.256",
                        "100.064.0.1", "100.64.0.1:8088", "100.64.0.1\nfoo",
                        "100.64.0", "example.com", "100.64.0.1/32"
                };
                for (String bad : invalidInputs) {
                    String label = bad == null ? "null" : bad.replace("\n", "\\n");
                    TestRunner.assertEquals("", ServiceActionPolicy.normalizeIpv4(bad), "badNorm:" + label);
                    TelemetrySnapshot badFresh = snapWithIp(StackMode.LEGACY_OP12, bad, false, 15);
                    TestRunner.assertEquals("", ServiceActionPolicy.meshIp(badFresh), "badMeshIp:" + label);
                }

                // ServiceCatalogMapper & ServiceGuideCatalog must not leak stale or malformed Tailscale endpoints
                TelemetrySnapshot staleWithIp = snapWithIp(StackMode.LEGACY_OP12, "100.64.0.10", false, 16);
                ServiceItem staleFs = TestFixtures.findService(staleWithIp, "fileshare");
                TestRunner.assertEquals("", staleFs.actionKey, "staleFileshareNoAction");
                TestRunner.assertEquals(1, ServiceCatalogMapper.countOnline(
                        makeSnapshot(StackMode.LEGACY_OP12, "100.64.0.10", true, true, "13.3", 16, 10,
                                Map.of("VAULT_READY", "1"), 0)), "staleSvcOnlyVaultOnline");

                ServiceGuide staleFsGuide = ServiceGuideCatalog.forService("fileshare", staleWithIp);
                TestRunner.assertFalse(staleFsGuide.entryActions.stream().anyMatch(a -> a.type == ActionType.OPEN_URL),
                        "staleGuideNoOpenUrl");
                ServiceGuide staleSshGuide = ServiceGuideCatalog.forService("sshd", staleWithIp);
                TestRunner.assertFalse(staleSshGuide.entryActions.stream()
                        .anyMatch(a -> a.type == ActionType.COPY_TEXT && a.target.contains("100.64.0.10")),
                        "staleGuideNoSshIp");

                TelemetrySnapshot badIpStopped = snapWithIp(StackMode.LEGACY_OP12, "100.64.0.256", false, 15);
                ServiceItem badFsStopped = TestFixtures.findService(badIpStopped, "fileshare");
                TestRunner.assertEquals("", badFsStopped.actionKey, "badIpStoppedNoAction");
                TestRunner.assertFalse(badFsStopped.summary.contains(":8088"), "badIpStoppedNoPort");

                TelemetrySnapshot badIpRunning = snapWithIp(StackMode.LEGACY_OP12, "100.64.0.256", true, 15);
                ServiceItem badFsRunning = TestFixtures.findService(badIpRunning, "fileshare");
                TestRunner.assertEquals("svc:fileshare-stop", badFsRunning.actionKey, "badIpRunningStopAllowed");
                TestRunner.assertFalse(badFsRunning.summary.contains(":8088"), "badIpRunningNoPort");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });
    }

    private static void registerStackAndFileshareTests() {
        TestRunner.run("ServiceActionPolicy prevents stack privilege escalation, blocks conflicts, and allows legacy snapshots", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                TelemetrySnapshot repOp12 = snapWithIp(StackMode.LEGACY_OP12, "100.64.0.10", false, 10);
                TestRunner.assertEquals(StackMode.LEGACY_OP12,
                        ServiceActionPolicy.displayStack(StackMode.NONE, repOp12), "displayFallbackLegacy");
                TestRunner.assertEquals(StackMode.NONE,
                        ServiceActionPolicy.authorizedWriteStack(StackMode.NONE, repOp12), "writeNeverUpgradesFromNone");
                TestRunner.assertFalse(
                        ServiceActionPolicy.hasStackConflict(StackMode.NONE, repOp12), "noneNotConflict");
                TestRunner.assertFalse(
                        ServiceActionPolicy.evaluate("svc:sshd-start", repOp12, StackMode.NONE, PrivilegeMode.ROOT).allowed,
                        "denySshStartWhenDetectedNone");
                TestRunner.assertFalse(
                        ServiceActionPolicy.evaluate("svc:fileshare-start", repOp12, StackMode.NONE, PrivilegeMode.ROOT).allowed,
                        "denyFileshareStartWhenDetectedNone");

                // Conflict: detected=LEGACY_OP12 vs reportedStack=EDGENODE
                TelemetrySnapshot repEdge = snapWithIp(StackMode.EDGENODE, "100.64.0.10", true, 10);
                TestRunner.assertTrue(
                        ServiceActionPolicy.hasStackConflict(StackMode.LEGACY_OP12, repEdge), "conflictDetected");
                TestRunner.assertEquals(StackMode.NONE,
                        ServiceActionPolicy.displayStack(StackMode.LEGACY_OP12, repEdge), "displayNoneOnConflict");
                TestRunner.assertEquals(StackMode.NONE,
                        ServiceActionPolicy.authorizedWriteStack(StackMode.LEGACY_OP12, repEdge), "writeNoneOnConflict");
                for (String act : new String[] { "svc:sshd-start", "svc:fileshare-stop", "deb:doctor", "usb:reset" }) {
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate(act, repEdge, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                            "conflictDenies:" + act);
                }

                // Legacy snapshot reportedStack=NONE works with detected=LEGACY_OP12
                TelemetrySnapshot repNone = snapWithIp(StackMode.NONE, "100.64.0.10", false, 10);
                TestRunner.assertFalse(ServiceActionPolicy.hasStackConflict(StackMode.LEGACY_OP12, repNone), "legacyNoConflict");
                TestRunner.assertEquals(StackMode.LEGACY_OP12,
                        ServiceActionPolicy.authorizedWriteStack(StackMode.LEGACY_OP12, repNone), "legacyWriteAllowed");
                TestRunner.assertTrue(
                        ServiceActionPolicy.evaluate("svc:sshd-start", repNone, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                        "legacyAllowsSshStart");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceActionPolicy gates fileshare start/stop across all 3 stacks, staleness, and PrivilegeMode.NONE", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                StackMode[] stacks = { StackMode.LEGACY_OP12, StackMode.EDGENODE, StackMode.SHIZUKU_SHELL };
                PrivilegeMode[] privs = { PrivilegeMode.ROOT, PrivilegeMode.ROOT, PrivilegeMode.SHIZUKU };

                for (int i = 0; i < stacks.length; i++) {
                    StackMode stack = stacks[i];
                    PrivilegeMode priv = privs[i];
                    String tag = stack.name();

                    // Missing IP + stopped -> start denied
                    TelemetrySnapshot noIpStopped = snapWithIp(stack, "", false, 15);
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate("svc:fileshare-start", noIpStopped, stack, priv).allowed,
                            tag + ":denyStartNoIp");

                    // Valid IP + stopped + fresh -> start allowed
                    TelemetrySnapshot okStopped = snapWithIp(stack, "100.64.0.10", false, 15);
                    Decision startOk = ServiceActionPolicy.evaluate("svc:fileshare-start", okStopped, stack, priv);
                    TestRunner.assertTrue(startOk.allowed && !startOk.confirmRequired, tag + ":allowStartValidIp");

                    // Running + missing IP (lost mesh while running) + fresh -> stop allowed
                    TelemetrySnapshot noIpRunning = snapWithIp(stack, "", true, 15);
                    Decision stopNoIp = ServiceActionPolicy.evaluate("svc:fileshare-stop", noIpRunning, stack, priv);
                    TestRunner.assertTrue(stopNoIp.allowed && !stopNoIp.confirmRequired, tag + ":allowStopNoIp");

                    // Stale telemetry (AGE_services=16) -> both start and stop denied
                    TelemetrySnapshot staleStopped = snapWithIp(stack, "100.64.0.10", false, 16);
                    TelemetrySnapshot staleRunning = snapWithIp(stack, "100.64.0.10", true, 16);
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate("svc:fileshare-start", staleStopped, stack, priv).allowed,
                            tag + ":denyStartStale");
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate("svc:fileshare-stop", staleRunning, stack, priv).allowed,
                            tag + ":denyStopStale");

                    // PrivilegeMode.NONE -> all operations denied
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate("svc:fileshare-start", okStopped, stack, PrivilegeMode.NONE).allowed,
                            tag + ":noneDenyStart");
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate("svc:fileshare-stop", noIpRunning, stack, PrivilegeMode.NONE).allowed,
                            tag + ":noneDenyStop");
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate("svc:sshd-start", okStopped, stack, PrivilegeMode.NONE).allowed,
                            tag + ":noneDenySsh");
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate("usb:reset", okStopped, stack, PrivilegeMode.NONE).allowed,
                            tag + ":noneDenyUsb");
                }
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });
    }

    private static void registerDebianSecurityTests() {
        TestRunner.run("LEGACY_OP12 Debian blocks mount/umount, gates exec on READY+all mounts+ownership=ok, and keeps doctor/tasks", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                String bin = RuntimeLocator.LEGACY_DEBIAN;

                TelemetrySnapshot debReady = makeOp12DebianSnapshot(15, true, "READY", true, true, true, 0, "ok", true);
                TelemetrySnapshot debIdle = makeOp12DebianSnapshot(15, true, "IDLE", false, false, false, 0, "ok", true);
                TelemetrySnapshot debPartial = makeOp12DebianSnapshot(15, true, "PARTIAL", true, true, false, 0, "ok", true);
                TelemetrySnapshot debError = makeOp12DebianSnapshot(15, true, "ERROR", true, true, true, 0, "mismatch", true);
                TelemetrySnapshot debUncapable = makeOp12DebianSnapshot(15, false, "UNVERIFIED", false, false, false, -1, "unknown", true);

                // F05.1: deb:umount, deb:mount, deb:mount-core are always denied and resolved to null on LEGACY_OP12
                for (String mountAct : new String[] { "deb:umount", "deb:mount", "deb:mount-core" }) {
                    TestRunner.assertEquals(null,
                            ServiceActionPolicy.resolveDebianCommand(mountAct, StackMode.LEGACY_OP12, bin),
                            "op12ResolveNull:" + mountAct);
                    TelemetrySnapshot[] states = { debReady, debIdle, debPartial, debError, debUncapable };
                    String[] labels = { "READY", "IDLE", "PARTIAL", "ERROR", "UNCAPABLE" };
                    for (int i = 0; i < states.length; i++) {
                        TestRunner.assertFalse(
                                ServiceActionPolicy.evaluate(mountAct, states[i], StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                                "op12Deny:" + mountAct + ":" + labels[i]);
                    }
                }

                // All 6 presets + deb:exec allowed ONLY when servicesFresh && capable && READY && all 3 mounts && ownership=="ok"
                for (String execAct : DEBIAN_EXEC_ACTIONS) {
                    Decision ok = ServiceActionPolicy.evaluate(execAct, debReady, StackMode.LEGACY_OP12, PrivilegeMode.ROOT);
                    TestRunner.assertTrue(ok.allowed && !ok.confirmRequired, "op12ExecAllowedReady:" + execAct);
                    String resolved = ServiceActionPolicy.resolveDebianCommand(execAct, StackMode.LEGACY_OP12, bin);
                    if ("deb:exec".equals(execAct)) {
                        TestRunner.assertEquals(null, resolved, "op12CustomExecResolvedNull");
                    } else {
                        TestRunner.assertTrue(resolved != null && resolved.startsWith(bin + " exec "),
                                "op12PresetResolved:" + execAct);
                    }
                }

                // Missing ANY gate condition must deny deb:sysinfo and deb:exec
                Map<String, TelemetrySnapshot> blockedStates = new LinkedHashMap<>();
                blockedStates.put("IDLE", debIdle);
                blockedStates.put("PARTIAL", debPartial);
                blockedStates.put("WAIT_UNLOCK", makeOp12DebianSnapshot(15, true, "WAIT_UNLOCK", false, false, false, 0, "ok", true));
                blockedStates.put("ERROR", debError);
                blockedStates.put("BUSY", makeOp12DebianSnapshot(15, true, "BUSY", true, true, true, 1, "ok", true));
                blockedStates.put("coreOff", makeOp12DebianSnapshot(15, true, "READY", false, true, true, 0, "ok", true));
                blockedStates.put("wsOff", makeOp12DebianSnapshot(15, true, "READY", true, false, true, 0, "ok", true));
                blockedStates.put("vaultOff", makeOp12DebianSnapshot(15, true, "READY", true, true, false, 0, "ok", true));
                blockedStates.put("ownerManual", makeOp12DebianSnapshot(15, true, "READY", true, true, true, 0, "manual", true));
                blockedStates.put("ownerMismatch", makeOp12DebianSnapshot(15, true, "READY", true, true, true, 0, "mismatch", true));
                blockedStates.put("ownerUnknown", makeOp12DebianSnapshot(15, true, "READY", true, true, true, 0, "unknown", true));
                blockedStates.put("uncapable", debUncapable);
                blockedStates.put("stale16", makeOp12DebianSnapshot(16, true, "READY", true, true, true, 0, "ok", true));

                for (Map.Entry<String, TelemetrySnapshot> entry : blockedStates.entrySet()) {
                    for (String execAct : new String[] { "deb:sysinfo", "deb:exec" }) {
                        TestRunner.assertFalse(
                                ServiceActionPolicy.evaluate(execAct, entry.getValue(), StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                                "op12GateBlocks:" + entry.getKey() + ":" + execAct);
                    }
                }

                // deb:doctor is always allowed on LEGACY_OP12 + ROOT and resolves to `<bin> doctor`
                TestRunner.assertEquals(bin + " doctor",
                        ServiceActionPolicy.resolveDebianCommand("deb:doctor", StackMode.LEGACY_OP12, bin),
                        "op12DoctorCmd");
                for (TelemetrySnapshot snap : new TelemetrySnapshot[] { debReady, debIdle, debError, debUncapable, blockedStates.get("stale16") }) {
                    TestRunner.assertTrue(
                            ServiceActionPolicy.evaluate("deb:doctor", snap, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                            "op12DoctorAlwaysAllowed");
                }

                // deb:task-list and deb:task-selftest in IDLE; ABSENT rejects deb:task-selftest
                TestRunner.assertTrue(
                        ServiceActionPolicy.evaluate("deb:task-list", debIdle, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                        "op12TaskListIdle");
                TestRunner.assertTrue(
                        ServiceActionPolicy.evaluate("deb:task-selftest", debIdle, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                        "op12TaskSelftestIdle");
                TelemetrySnapshot debAbsent = makeOp12DebianSnapshot(15, true, "ABSENT", false, false, false, 0, "ok", true);
                TestRunner.assertFalse(
                        ServiceActionPolicy.evaluate("deb:task-selftest", debAbsent, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                        "op12TaskSelftestAbsentDenied");
                TelemetrySnapshot taskEngineAbsent = makeOp12DebianSnapshot(15, true, "IDLE", false, false, false, 0, "ok", false);
                TestRunner.assertFalse(
                        ServiceActionPolicy.evaluate("deb:task-selftest", taskEngineAbsent, StackMode.LEGACY_OP12, PrivilegeMode.ROOT).allowed,
                        "op12TaskSelftestNoEngineDenied");

                ServiceGuide op12Guide = ServiceGuideCatalog.forService("debian", debReady, StackMode.LEGACY_OP12);
                EntryAction op12Enter = findCopyEnterAction(op12Guide);
                TestRunner.assertTrue(op12Enter != null && op12Enter.target.contains("op12_debian")
                        && !op12Enter.target.contains("edgenode_debian"), "op12GuideEnterCmd");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("EDGENODE, SHIZUKU_SHELL, and NONE enforce Debian command routing and action boundaries", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                String edgeBin = RuntimeLocator.EDGENODE_DEBIAN;

                // EDGENODE deb:doctor -> `<bin> status`, never `doctor`
                String doctorCmd = ServiceActionPolicy.resolveDebianCommand("deb:doctor", StackMode.EDGENODE, edgeBin);
                TestRunner.assertEquals(edgeBin + " status", doctorCmd, "edgeDoctorResolvesStatus");
                TestRunner.assertFalse(doctorCmd != null && doctorCmd.contains("doctor"), "edgeDoctorNeverDoctor");

                // EDGENODE universal stack uses on-demand private namespaces: mount/mount-core/umount denied and resolved to null
                TelemetrySnapshot edgeUnmounted = makeEdgeDebianSnapshot(15, false, "13.3", false, "IDLE", 0, "ok");
                TelemetrySnapshot edgeMountedOk = makeEdgeDebianSnapshot(15, true, "13.3", true, "READY", 0, "ok");
                TelemetrySnapshot edgeNotInstalled = makeEdgeDebianSnapshot(15, false, "not installed", false, "ABSENT", 0, "ok");
                for (String hostAct : new String[] { "deb:mount", "deb:mount-core", "deb:umount" }) {
                    TestRunner.assertEquals(null,
                            ServiceActionPolicy.resolveDebianCommand(hostAct, StackMode.EDGENODE, edgeBin),
                            "edgeResolveNull:" + hostAct);
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate(hostAct, edgeUnmounted, StackMode.EDGENODE, PrivilegeMode.ROOT).allowed,
                            "edgeDenyUnmounted:" + hostAct);
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate(hostAct, edgeMountedOk, StackMode.EDGENODE, PrivilegeMode.ROOT).allowed,
                            "edgeDenyMounted:" + hostAct);
                }

                // On-demand exec presets allowed when installed (even with debianMounted=false), denied when not installed
                for (String execAct : DEBIAN_EXEC_ACTIONS) {
                    TestRunner.assertTrue(
                            ServiceActionPolicy.evaluate(execAct, edgeUnmounted, StackMode.EDGENODE, PrivilegeMode.ROOT).allowed,
                            "edgeExecAllowedOnDemand:" + execAct);
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate(execAct, edgeNotInstalled, StackMode.EDGENODE, PrivilegeMode.ROOT).allowed,
                            "edgeExecDeniedNotInstalled:" + execAct);
                }

                // OP12-only actions denied on EDGENODE + ROOT
                for (String op12Act : OP12_ONLY_ACTIONS) {
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate(op12Act, edgeMountedOk, StackMode.EDGENODE, PrivilegeMode.ROOT).allowed,
                            "edgeDeniesOp12Only:" + op12Act);
                }

                // ServiceGuideCatalog uses edgenode_debian for EDGENODE and omits host mount/umount/OP12-only buttons
                for (I18n.Lang lang : I18n.Lang.values()) {
                    I18n.set(lang);
                    ServiceGuide edgeGuide = ServiceGuideCatalog.forService("debian", edgeUnmounted, StackMode.EDGENODE);
                    EntryAction enter = findCopyEnterAction(edgeGuide);
                    TestRunner.assertTrue(enter != null && enter.target.contains("edgenode_debian")
                            && !enter.target.contains("op12_debian"), lang + ":edgeGuideUsesEdgenodeDebian");
                    TestRunner.assertFalse(edgeGuide.entryActions.stream().anyMatch(a ->
                            "deb:mount".equals(a.target) || "deb:mount-core".equals(a.target) || "deb:umount".equals(a.target)
                                    || "deb:task-selftest".equals(a.target) || "deb:task-list".equals(a.target)),
                            lang + ":edgeGuideNoHostMountOrOp12Buttons");
                }
                I18n.set(I18n.Lang.ZH);

                // SHIZUKU_SHELL and NONE deny all Debian host actions and resolveDebianCommand returns null
                TelemetrySnapshot shizukuSnap = makeEdgeDebianSnapshot(15, false, "not installed", false, "ABSENT", 0, "ok");
                TelemetrySnapshot noneSnap = makeSnapshot(StackMode.NONE, "100.64.0.10", false, false, "not installed",
                        15, 10, Collections.emptyMap(), 0);
                for (String debAct : ALL_DEBIAN_HOST_ACTIONS) {
                    TestRunner.assertEquals(null,
                            ServiceActionPolicy.resolveDebianCommand(debAct, StackMode.SHIZUKU_SHELL, RuntimeLocator.SHIZUKU_CTL),
                            "shizukuResolveNull:" + debAct);
                    TestRunner.assertEquals(null,
                            ServiceActionPolicy.resolveDebianCommand(debAct, StackMode.NONE, edgeBin),
                            "noneResolveNull:" + debAct);
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate(debAct, shizukuSnap, StackMode.SHIZUKU_SHELL, PrivilegeMode.SHIZUKU).allowed,
                            "shizukuDeny:" + debAct);
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate(debAct, shizukuSnap, StackMode.SHIZUKU_SHELL, PrivilegeMode.ROOT).allowed,
                            "shizukuStackRootDeny:" + debAct);
                    TestRunner.assertFalse(
                            ServiceActionPolicy.evaluate(debAct, noneSnap, StackMode.NONE, PrivilegeMode.ROOT).allowed,
                            "noneStackDeny:" + debAct);
                }
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });
    }

    private static void registerWorkflowReadinessTests() {
        TestRunner.run("WorkflowReadiness handles null, generic stacks, conflicts, and PrivilegeMode.NONE accurately", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                BackupStatusInfo validBk = new BackupStatusInfo(
                        "phone_local:/sdcard/Workstation/backups/local", 2, "snap_2026_v2", 1000L, 0L, false, true);

                // null snapshot -> stale() -> 4 MUTED cards
                HubState nullHub = WorkflowReadiness.evaluate(null, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk);
                assertAllTones(nullHub, Tone.MUTED, "nullSnap");

                // EDGENODE / SHIZUKU_SHELL -> 4 MUTED even with storageFresh=true & valid backup
                TelemetrySnapshot edgeSnap = makeSnapshot(StackMode.EDGENODE, "100.64.0.10", false, true, "13.3",
                        10, 10, Map.of("VAULT_READY", "1"), 3);
                HubState edgeHub = WorkflowReadiness.evaluate(edgeSnap, StackMode.EDGENODE, PrivilegeMode.ROOT, ProbeState.READY, validBk);
                assertAllTones(edgeHub, Tone.MUTED, "edgenodeMuted");

                TelemetrySnapshot shizukuSnap = makeSnapshot(StackMode.SHIZUKU_SHELL, "100.64.0.10", false, false, "not installed",
                        10, 10, Map.of("VAULT_READY", "1"), 3);
                HubState shizukuHub = WorkflowReadiness.evaluate(shizukuSnap, StackMode.SHIZUKU_SHELL, PrivilegeMode.SHIZUKU, ProbeState.READY, validBk);
                assertAllTones(shizukuHub, Tone.MUTED, "shizukuMuted");

                // Stack conflict -> 4 WARN
                TelemetrySnapshot op12Snap = healthyOp12WorkflowSnap(0, 0);
                HubState conflictHub = WorkflowReadiness.evaluate(op12Snap, StackMode.EDGENODE, PrivilegeMode.ROOT, ProbeState.READY, validBk);
                assertAllTones(conflictHub, Tone.WARN, "conflictWarn");

                // LEGACY_OP12 + PrivilegeMode.NONE (even when detected=NONE via reportedStack=LEGACY_OP12) -> 4 WARN Need Root
                for (I18n.Lang lang : I18n.Lang.values()) {
                    I18n.set(lang);
                    HubState readOnlyHub = WorkflowReadiness.evaluate(op12Snap, StackMode.NONE, PrivilegeMode.NONE, ProbeState.READY, validBk);
                    assertAllTones(readOnlyHub, Tone.WARN, lang + ":readOnlyNeedRoot");
                    String expectedPill = lang == I18n.Lang.ZH ? "需 Root" : "Need Root";
                    TestRunner.assertEquals(expectedPill, readOnlyHub.notes.pill, lang + ":needRootNotesPill");
                    TestRunner.assertEquals(expectedPill, readOnlyHub.backup.pill, lang + ":needRootBackupPill");
                }
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("WorkflowReadiness W01-W04 matrix and NotesAccess UNCHECKED vs UNSUPPORTED transitions", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                // NotesAccess: empty / truncated without END=1 stay UNCHECKED; complete legacy TOTAL=0\nEND=1 becomes UNSUPPORTED
                NotesAccess na = new NotesAccess();
                TestRunner.assertEquals(ProbeState.UNCHECKED, na.probeState(), "initialUnchecked");
                for (String incomplete : new String[] {
                        null, "", "   ", "TOTAL=0\n",
                        "NOTES_CLEAR_V=2\nCLEAR_EPOCH=0\nNOTES_CLEAR_PENDING=0\nTOTAL=0\n"
                }) {
                    na.updateList(incomplete);
                    TestRunner.assertEquals(ProbeState.UNCHECKED, na.probeState(),
                            "incompleteStaysUnchecked:" + (incomplete == null ? "null" : incomplete.replace("\n", "\\n")));
                }
                na.updateList("TOTAL=0\nEND=1\n");
                TestRunner.assertEquals(ProbeState.UNSUPPORTED, na.probeState(), "completeLegacyBecomesUnsupported");
                na.invalidate();
                TestRunner.assertEquals(ProbeState.UNCHECKED, na.probeState(), "invalidateReturnsUnchecked");

                BackupStatusInfo validBk = new BackupStatusInfo(
                        "phone_local:/sdcard/Workstation/backups/local", 2, "snap_2026_v2", 1000L, 0L, false, true);
                TelemetrySnapshot base = healthyOp12WorkflowSnap(0, 0);

                // W01 Notes states
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.UNCHECKED, validBk).notes.tone,
                        "w01UncheckedWarn");
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.UNSUPPORTED, validBk).notes.tone,
                        "w01UnsupportedWarn");
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.PENDING_CLEAR, validBk).notes.tone,
                        "w01PendingClearWarn");
                TestRunner.assertEquals(Tone.ACCENT,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.CLEARING, validBk).notes.tone,
                        "w01ClearingAccent");
                TestRunner.assertEquals(Tone.OK,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).notes.tone,
                        "w01ReadyOk");

                // W02 Media states
                TelemetrySnapshot mediaRunning = makeWorkflowSnap(10, 10, true, "IDLE", 0, true, true, 0,
                        Map.of("TCQ_RUNNING", "1", "TCQ_QUEUED", "1", "TCQ_ACTIVE_PCT", "45", "TCQ_ACTIVE_CODEC", "hevc"), 0);
                TestRunner.assertEquals(Tone.ACCENT,
                        WorkflowReadiness.evaluate(mediaRunning, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).media.tone,
                        "w02RunningAccent");

                TelemetrySnapshot mediaWaiting = makeWorkflowSnap(10, 10, true, "IDLE", 0, true, true, 0,
                        Map.of("TCQ_WAITING", "1", "TCQ_ACTIVE_REASON", "thermal_throttled"), 0);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(mediaWaiting, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).media.tone,
                        "w02WaitingWarn");

                TelemetrySnapshot mediaFailed = makeWorkflowSnap(10, 10, true, "IDLE", 0, true, true, 0,
                        Map.of("TCQ_FAILED", "1"), 0);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(mediaFailed, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).media.tone,
                        "w02FailedWarn");

                TelemetrySnapshot mediaInterrupted = makeWorkflowSnap(10, 10, true, "IDLE", 0, true, true, 0,
                        Map.of("TCQ_INTERRUPTED", "1"), 0);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(mediaInterrupted, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).media.tone,
                        "w02InterruptedWarn");

                TelemetrySnapshot mediaQueued = makeWorkflowSnap(10, 10, true, "IDLE", 0, true, true, 0,
                        Map.of("TCQ_QUEUED", "2"), 0);
                TestRunner.assertEquals(Tone.ACCENT,
                        WorkflowReadiness.evaluate(mediaQueued, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).media.tone,
                        "w02QueuedAccent");

                TelemetrySnapshot mediaStaleStorage = makeWorkflowSnap(10, 121, true, "IDLE", 0, true, true, 0,
                        Collections.emptyMap(), 2);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(mediaStaleStorage, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).media.tone,
                        "w02StaleStorageWarn");

                TelemetrySnapshot mediaReady = healthyOp12WorkflowSnap(2, 0);
                TestRunner.assertEquals(Tone.OK,
                        WorkflowReadiness.evaluate(mediaReady, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).media.tone,
                        "w02MediaInOk");

                TelemetrySnapshot mediaEmpty = healthyOp12WorkflowSnap(0, 0);
                TestRunner.assertEquals(Tone.MUTED,
                        WorkflowReadiness.evaluate(mediaEmpty, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).media.tone,
                        "w02EmptyQueueMuted");

                // W03 Compute states
                TelemetrySnapshot dtStale = makeWorkflowSnap(10, 10, true, "IDLE", 0, true, false, 0,
                        Collections.emptyMap(), 0);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(dtStale, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).compute.tone,
                        "w03DtStaleWarn");

                TelemetrySnapshot debErr = makeWorkflowSnap(10, 10, true, "ERROR", 0, true, true, 0,
                        Collections.emptyMap(), 0);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(debErr, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).compute.tone,
                        "w03DebErrorWarn");

                TelemetrySnapshot debWaitUnlock = makeWorkflowSnap(10, 10, true, "WAIT_UNLOCK", 0, true, true, 0,
                        Collections.emptyMap(), 0);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(debWaitUnlock, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).compute.tone,
                        "w03DebWaitUnlockWarn");

                TelemetrySnapshot idleWithHistFailures = healthyOp12WorkflowSnap(0, 2);
                TestRunner.assertEquals(Tone.OK,
                        WorkflowReadiness.evaluate(idleWithHistFailures, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).compute.tone,
                        "w03IdleWithHistoricalFailuresStillOk");

                // W04 Backup states
                TelemetrySnapshot bkStaleStorage = makeWorkflowSnap(10, 121, true, "IDLE", 0, true, true, 0,
                        Collections.emptyMap(), 0);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(bkStaleStorage, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).backup.tone,
                        "w04StaleStorageWarn");

                TelemetrySnapshot bkNoVault = makeWorkflowSnap(10, 10, false, "IDLE", 0, true, true, 0,
                        Collections.emptyMap(), 0);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(bkNoVault, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).backup.tone,
                        "w04NoVaultWarn");

                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, null).backup.tone,
                        "w04NullBackupWarn");
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, BackupStatusInfo.UNVERIFIED).backup.tone,
                        "w04UnverifiedBackupWarn");

                BackupStatusInfo zeroSnaps = new BackupStatusInfo(
                        "phone_local:/sdcard/Workstation/backups/local", 0, "none", 0L, 0L, false, true);
                TestRunner.assertEquals(Tone.WARN,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, zeroSnaps).backup.tone,
                        "w04ZeroSnapsWarn");
                TestRunner.assertEquals(Tone.OK,
                        WorkflowReadiness.evaluate(base, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY, validBk).backup.tone,
                        "w04ValidSnapsOk");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });
    }

    private static void registerBackupStatusTests() {
        TestRunner.run("DebianTaskSummary.parseBackupStatus rejects duplicate keys, contradictory zero-snap, and bad prefixes", () -> {
            String[] invalidPayloads = {
                    // Duplicate SNAPSHOTS=
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nSNAPSHOTS=2\nLATEST=snap_2026_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    // Duplicate STORAGE_TARGET=
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSTORAGE_TARGET=remote:/tmp\nSNAPSHOTS=1\nLATEST=snap_2026_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    // Duplicate LATEST=
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nLATEST=snap_2026_1\nLATEST=snap_2026_2\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    // Duplicate REMOTE_TRANSFER=
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nLATEST=snap_2026_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\nREMOTE_TRANSFER=enabled\n",
                    // Contradictory: SNAPSHOTS=0 with LATEST=snap_2026_1
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=0\nLATEST=snap_2026_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    // Invalid prefix (does not start with snap_)
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nLATEST=foo_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    // Non-numeric LAST_VERIFY_WALL
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nLATEST=snap_2026_1\nLAST_VERIFY_WALL=bad\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n"
            };
            String[] tags = {
                    "dupSnapshots", "dupTarget", "dupLatest", "dupRemote",
                    "zeroSnapsWithLatest", "badPrefix", "badVerifyWall"
            };
            for (int i = 0; i < invalidPayloads.length; i++) {
                BackupStatusInfo info = DebianTaskSummary.parseBackupStatus(invalidPayloads[i]);
                TestRunner.assertFalse(info.valid, tags[i] + ":validFalse");
                TestRunner.assertFalse(info.hasLatestSnapshot(), tags[i] + ":hasLatestFalse");
            }

            // Valid 6 keys with 2 snapshots
            BackupStatusInfo validTwo = DebianTaskSummary.parseBackupStatus(
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\n"
                    + "SNAPSHOTS=2\n"
                    + "LATEST=snap_2026_v2\n"
                    + "LAST_VERIFY_WALL=1700000100\n"
                    + "LAST_RESTORE_WALL=1700000200\n"
                    + "REMOTE_TRANSFER=enabled\n");
            TestRunner.assertTrue(validTwo.valid, "validTwoValid");
            TestRunner.assertTrue(validTwo.hasLatestSnapshot(), "validTwoHasLatest");
            TestRunner.assertTrue(validTwo.remoteEnabled, "validTwoRemoteEnabled");

            // Valid 6 keys with 0 snapshots and empty LATEST=
            BackupStatusInfo validZero = DebianTaskSummary.parseBackupStatus(
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\n"
                    + "SNAPSHOTS=0\n"
                    + "LATEST=\n"
                    + "LAST_VERIFY_WALL=0\n"
                    + "LAST_RESTORE_WALL=0\n"
                    + "REMOTE_TRANSFER=disabled_unconfigured\n");
            TestRunner.assertTrue(validZero.valid, "validZeroValid");
            TestRunner.assertFalse(validZero.hasLatestSnapshot(), "validZeroHasLatestFalse");
            TestRunner.assertEquals("none", validZero.latest, "validZeroLatestNone");
        });
    }

    private static void assertAllTones(HubState hub, Tone expected, String tag) {
        TestRunner.assertEquals(expected, hub.notes.tone, tag + ":notes");
        TestRunner.assertEquals(expected, hub.media.tone, tag + ":media");
        TestRunner.assertEquals(expected, hub.compute.tone, tag + ":compute");
        TestRunner.assertEquals(expected, hub.backup.tone, tag + ":backup");
    }

    private static EntryAction findCopyEnterAction(ServiceGuide guide) {
        for (EntryAction action : guide.entryActions) {
            if (action.type == ActionType.COPY_TEXT && action.target.contains(" enter")) {
                return action;
            }
        }
        return null;
    }

    private static TelemetrySnapshot snapWithIp(StackMode reportedStack, String tailscaleIp, boolean fileshareRunning, int ageServices) {
        return makeSnapshot(reportedStack, tailscaleIp, fileshareRunning, false, "13.3",
                ageServices, 10, Collections.emptyMap(), 0);
    }

    private static TelemetrySnapshot makeOp12DebianSnapshot(
            int ageServices, boolean debCapable, String debState,
            boolean coreReady, boolean wsReady, boolean vaultReady,
            int activeProcs, String ownership, boolean taskCapable
    ) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("DEB_VER", "13.3");
        fields.put("DEB_MOUNTED", "READY".equals(debState) || "BUSY".equals(debState) || "PARTIAL".equals(debState) ? "1" : "0");
        if (debCapable) {
            fields.put("DEB_STATUS_V", "1");
            fields.put("DEB_STATE", debState);
            fields.put("DEB_CORE_READY", coreReady ? "1" : "0");
            fields.put("DEB_WORKSPACE_READY", wsReady ? "1" : "0");
            fields.put("DEB_VAULT_READY", vaultReady ? "1" : "0");
            fields.put("DEB_ACTIVE", String.valueOf(activeProcs));
            fields.put("DEB_OWNERSHIP", ownership);
        }
        if (taskCapable) {
            fields.put("DEBTASK_CAP", "1");
            fields.put("DEBTASK_FRESH", "1");
            fields.put("DEBTASK_AGE", "2");
            fields.put("DEBTASK_PRIV_V", "1");
            fields.put("DEBTASK_WORKER", "1");
        }
        return makeSnapshot(StackMode.LEGACY_OP12, "100.64.0.10", false,
                "1".equals(fields.get("DEB_MOUNTED")), "13.3", ageServices, 10, fields, 0);
    }

    private static TelemetrySnapshot makeEdgeDebianSnapshot(
            int ageServices, boolean mounted, String debVer,
            boolean debCapable, String debState, int activeProcs, String ownership
    ) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("DEB_VER", debVer);
        fields.put("DEB_MOUNTED", mounted ? "1" : "0");
        if (debCapable) {
            fields.put("DEB_STATUS_V", "1");
            fields.put("DEB_STATE", debState);
            fields.put("DEB_CORE_READY", mounted ? "1" : "0");
            fields.put("DEB_WORKSPACE_READY", mounted ? "1" : "0");
            fields.put("DEB_VAULT_READY", mounted ? "1" : "0");
            fields.put("DEB_ACTIVE", String.valueOf(activeProcs));
            fields.put("DEB_OWNERSHIP", ownership);
        }
        return makeSnapshot(StackMode.EDGENODE, "100.64.0.10", false, mounted, debVer,
                ageServices, 10, fields, 0);
    }

    private static TelemetrySnapshot healthyOp12WorkflowSnap(int mediaInCount, int dtFailed) {
        return makeWorkflowSnap(10, 10, true, "IDLE", dtFailed, true, true, 0, Collections.emptyMap(), mediaInCount);
    }

    private static TelemetrySnapshot makeWorkflowSnap(
            int ageServices, int ageStorage, boolean vaultReady,
            String debState, int dtFailed, boolean tcCapable,
            boolean dtFresh, int dtRunning, Map<String, String> extra, int mediaInCount
    ) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("VAULT_READY", vaultReady ? "1" : "0");
        fields.put("DEB_VER", "13.3");
        fields.put("DEB_MOUNTED", "0");
        fields.put("DEB_STATUS_V", "1");
        fields.put("DEB_STATE", debState);
        fields.put("DEB_CORE_READY", "0");
        fields.put("DEB_WORKSPACE_READY", "0");
        fields.put("DEB_VAULT_READY", "0");
        fields.put("DEB_ACTIVE", "0");
        fields.put("DEB_OWNERSHIP", "ok");
        fields.put("DEBTASK_CAP", "1");
        fields.put("DEBTASK_FRESH", dtFresh ? "1" : "0");
        fields.put("DEBTASK_AGE", dtFresh ? "5" : "-1");
        fields.put("DEBTASK_PRIV_V", "1");
        fields.put("DEBTASK_WORKER", "1");
        fields.put("DEBTASK_RUNNING", String.valueOf(dtRunning));
        fields.put("DEBTASK_FAILED", String.valueOf(dtFailed));
        if (tcCapable) {
            fields.put("TCQ_CAP", "1");
            fields.put("TCQ_WORKER", "1");
        }
        fields.putAll(extra);
        return makeSnapshot(StackMode.LEGACY_OP12, "100.64.0.10", false, false, "13.3",
                ageServices, ageStorage, fields, mediaInCount);
    }

    private static TelemetrySnapshot makeSnapshot(
            StackMode reportedStack, String tailscaleIp, boolean fileshareRunning,
            boolean debianMounted, String debianVersion, int ageServices, int ageStorage,
            Map<String, String> extraFields, int mediaInCount
    ) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("SCHEMA", "2");
        fields.put("AGE_services", String.valueOf(ageServices));
        fields.put("AGE_storage", String.valueOf(ageStorage));
        fields.putAll(extraFields);
        DeviceMetrics metrics = new DeviceMetrics(fields);
        return new TelemetrySnapshot(
                1000L, "loopback", "TEST0001", "PJD110", "16", 3600L,
                "", true, tailscaleIp,
                true, true, fileshareRunning, true, true, "ST-TEST",
                "daily", "", Collections.emptyList(), false,
                0.0, 0.0, 0.0, 0.0, 0, 0, 0, "0.00", false, "0",
                31.0, 32.0, 80, "Not charging", debianVersion, debianMounted, debianMounted,
                false, false, 16000, 4000, 4096, 0, "1000G", "200G", "800G", 20,
                359, mediaInCount, 0, metrics, reportedStack
        );
    }
}
