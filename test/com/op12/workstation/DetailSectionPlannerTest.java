package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.DetailSectionPlanner;
import com.op12.workstation.domain.DetailSectionPlanner.ActionPartition;
import com.op12.workstation.domain.DetailSectionPlanner.Route;
import com.op12.workstation.domain.DetailSectionPlanner.SectionTab;
import com.op12.workstation.domain.DetailSectionPlanner.SummaryContext;
import com.op12.workstation.domain.DetailSectionPlanner.SummaryState;
import com.op12.workstation.domain.DetailSectionPlanner.Tone;
import com.op12.workstation.domain.DetailSectionPlanner.WorkflowBlocker;
import com.op12.workstation.domain.NotesAccess.ProbeState;
import com.op12.workstation.domain.PrivacyRedactor;
import com.op12.workstation.domain.ServiceGuideCatalog;
import com.op12.workstation.model.DebianTaskSummary.BackupStatusInfo;
import com.op12.workstation.model.DebianTaskSummary.FileInspection;
import com.op12.workstation.model.DebianTaskSummary.ScopeInspection;
import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class DetailSectionPlannerTest {
    private static final class NamedTest {
        final String name;
        final Runnable body;

        NamedTest(String name, Runnable body) {
            this.name = name;
            this.body = body;
        }
    }

    private DetailSectionPlannerTest() {}

    public static void main(String[] args) {
        System.out.println("=== DetailSectionPlanner Standalone Tests ===");
        int passed = 0;
        int failed = 0;
        for (NamedTest t : allTests()) {
            try {
                t.body.run();
                passed++;
                System.out.println("  [PASS] " + t.name);
            } catch (Throwable ex) {
                failed++;
                String detail = ex.getClass().getSimpleName()
                        + (ex.getMessage() != null ? ": " + ex.getMessage() : "");
                System.out.println("  [FAIL] " + t.name + " -> " + detail);
            }
        }
        System.out.println("Summary: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    public static void registerAll() {
        for (NamedTest t : allTests()) {
            TestRunner.run(t.name, t.body);
        }
    }

    private static List<NamedTest> allTests() {
        List<NamedTest> tests = new ArrayList<>();
        tests.add(new NamedTest("DetailSectionPlanner parses routes, workflow shortcuts, and remembers section selection",
                DetailSectionPlannerTest::testRouteParsingAndSelection));
        tests.add(new NamedTest("DetailSectionPlanner exposes all 6 workflow/detail navigation targets in ZH and EN",
                DetailSectionPlannerTest::testSectionCatalogCoverage));
        tests.add(new NamedTest("DetailSectionPlanner separates safe actions from high-risk actions and preserves policy",
                DetailSectionPlannerTest::testActionPartitioning));
        tests.add(new NamedTest("DetailSectionPlanner surfaces honest top summary, blockers, and zero sensitive leaks",
                DetailSectionPlannerTest::testTopSummaryAndPrivacy));
        tests.add(new NamedTest("DetailSectionPlanner W01 blocker guides missing notes_scope, NotesAccess states, and quota",
                DetailSectionPlannerTest::testW01BlockerGuidance));
        tests.add(new NamedTest("DetailSectionPlanner W02 blocker guides empty media/in, fetch errors, and explicit selection",
                DetailSectionPlannerTest::testW02BlockerGuidance));
        tests.add(new NamedTest("DetailSectionPlanner W03 blocker guides missing /sdcard/Workstation/samples and quota cap",
                DetailSectionPlannerTest::testW03BlockerGuidance));
        tests.add(new NamedTest("DetailSectionPlanner W04 blocker separates local backup from real restore and remote transfer",
                DetailSectionPlannerTest::testW04BlockerGuidance));
        return tests;
    }

    private static void testRouteParsingAndSelection() {
        Route plain = DetailSectionPlanner.parseRoute("debian");
        TestRunner.assertEquals("debian", plain.serviceId, "plainService");
        TestRunner.assertEquals("", plain.sectionId, "plainSection");
        TestRunner.assertFalse(plain.explicitSection, "plainNotExplicit");

        Route hashNotes = DetailSectionPlanner.parseRoute("debian#notes");
        TestRunner.assertEquals("debian", hashNotes.serviceId, "hashNotesSvc");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_NOTES, hashNotes.sectionId, "hashNotesSec");
        TestRunner.assertTrue(hashNotes.explicitSection, "hashNotesExplicit");

        Route w01 = DetailSectionPlanner.parseRoute("w01");
        TestRunner.assertEquals("debian", w01.serviceId, "w01Svc");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_NOTES, w01.sectionId, "w01Sec");

        Route w02 = DetailSectionPlanner.parseRoute("W02");
        TestRunner.assertEquals("mediacodec", w02.serviceId, "w02Svc");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_MEDIA, w02.sectionId, "w02Sec");

        Route w03 = DetailSectionPlanner.parseRoute("w03");
        TestRunner.assertEquals("debian", w03.serviceId, "w03Svc");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_COMPUTE, w03.sectionId, "w03Sec");

        Route w04 = DetailSectionPlanner.parseRoute("w04");
        TestRunner.assertEquals("obsidian", w04.serviceId, "w04Svc");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_BACKUP, w04.sectionId, "w04Sec");

        Route queueAlias = DetailSectionPlanner.parseRoute("mediacodec#queue");
        TestRunner.assertEquals("mediacodec", queueAlias.serviceId, "queueAliasSvc");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_MEDIA, queueAlias.sectionId, "queueAliasSec");

        Route blank = DetailSectionPlanner.parseRoute("   ");
        TestRunner.assertEquals("", blank.serviceId, "blankSvc");
        TestRunner.assertEquals("", blank.sectionId, "blankSec");

        // Selection state preservation: explicit beats remembered, remembered beats default
        TestRunner.assertEquals(DetailSectionPlanner.SEC_COMPUTE,
                DetailSectionPlanner.resolveActiveSection("debian", DetailSectionPlanner.SEC_COMPUTE, DetailSectionPlanner.SEC_NOTES),
                "explicitWins");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_NOTES,
                DetailSectionPlanner.resolveActiveSection("debian", "", DetailSectionPlanner.SEC_NOTES),
                "rememberedPreserved");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_ENV,
                DetailSectionPlanner.resolveActiveSection("debian", "", "nonexistent"),
                "fallbackToDefault");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_MEDIA,
                DetailSectionPlanner.resolveActiveSection("mediacodec", "", ""),
                "mediaDefault");
        TestRunner.assertEquals(DetailSectionPlanner.SEC_BACKUP,
                DetailSectionPlanner.resolveActiveSection("obsidian", "", ""),
                "obsidianDefault");
    }

    private static void testSectionCatalogCoverage() {
        I18n.Lang prev = I18n.get();
        try {
            for (I18n.Lang lang : I18n.Lang.values()) {
                I18n.set(lang);
                List<SectionTab> debTabs = DetailSectionPlanner.sectionsFor("debian");
                TestRunner.assertEquals(6, debTabs.size(), lang + ":debianHas6NavTargets");
                TestRunner.assertTrue(hasSection(debTabs, DetailSectionPlanner.SEC_ENV, false), lang + ":debEnv");
                TestRunner.assertTrue(hasSection(debTabs, DetailSectionPlanner.SEC_NOTES, false), lang + ":debNotes");
                TestRunner.assertTrue(hasSection(debTabs, DetailSectionPlanner.SEC_COMPUTE, false), lang + ":debCompute");
                TestRunner.assertTrue(hasSection(debTabs, DetailSectionPlanner.SEC_HISTORY, false), lang + ":debHistory");
                TestRunner.assertTrue(hasSection(debTabs, DetailSectionPlanner.SEC_MEDIA, true), lang + ":debCrossMedia");
                TestRunner.assertTrue(hasSection(debTabs, DetailSectionPlanner.SEC_BACKUP, true), lang + ":debCrossBackup");
                for (SectionTab tab : debTabs) {
                    TestRunner.assertTrue(!tab.label.isEmpty(), lang + ":tabLabel:" + tab.id);
                    TestRunner.assertTrue(!tab.targetRoute.isEmpty(), lang + ":tabRoute:" + tab.id);
                }

                List<SectionTab> mediaTabs = DetailSectionPlanner.sectionsFor("mediacodec");
                TestRunner.assertTrue(hasSection(mediaTabs, DetailSectionPlanner.SEC_MEDIA, false), lang + ":mediaLocal");
                TestRunner.assertTrue(hasSection(mediaTabs, DetailSectionPlanner.SEC_HISTORY, false), lang + ":mediaQueue");

                List<SectionTab> obsTabs = DetailSectionPlanner.sectionsFor("obsidian");
                TestRunner.assertTrue(hasSection(obsTabs, DetailSectionPlanner.SEC_BACKUP, false), lang + ":obsBackup");
                TestRunner.assertTrue(hasSection(obsTabs, DetailSectionPlanner.SEC_ACTIONS, false), lang + ":obsActions");

                TestRunner.assertEquals(0, DetailSectionPlanner.sectionsFor("guard").size(), lang + ":shortServiceNoNavStrip");
            }
        } finally {
            I18n.set(prev);
        }
    }

    private static void testActionPartitioning() {
        I18n.Lang prev = I18n.get();
        try {
            I18n.set(I18n.Lang.ZH);
            TelemetrySnapshot op12 = healthyOp12Snapshot();
            ServiceGuide sshGuide = ServiceGuideCatalog.forService("sshd", op12, StackMode.LEGACY_OP12);
            ActionPartition sshPart = DetailSectionPlanner.partitionActions(
                    sshGuide.entryActions, op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT);
            TestRunner.assertTrue(sshPart.safeActions.stream().anyMatch(e -> "com.termux".equals(e.action.target)),
                    "sshSafeHasTermux");
            TestRunner.assertTrue(sshPart.safeActions.stream().anyMatch(e -> "svc:sshd-restart".equals(e.action.target)),
                    "sshSafeHasRestart");
            TestRunner.assertTrue(sshPart.highRiskActions.stream().anyMatch(e -> "svc:sshd-stop".equals(e.action.target)),
                    "sshHighRiskHasManualStop");
            TestRunner.assertFalse(sshPart.safeActions.stream().anyMatch(e -> "svc:sshd-stop".equals(e.action.target)),
                    "sshSafeExcludesStop");

            ServiceGuide debGuide = ServiceGuideCatalog.forService("debian", op12, StackMode.LEGACY_OP12);
            List<EntryAction> debWithClear = new ArrayList<>(debGuide.entryActions);
            debWithClear.add(new EntryAction("Clear Notes", ActionType.ROOT_ACTION, "deb:notes-clear", false));
            ActionPartition debPart = DetailSectionPlanner.partitionActions(
                    debWithClear, op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT);
            TestRunner.assertTrue(debPart.safeActions.stream().anyMatch(e -> "deb:doctor".equals(e.action.target)),
                    "debSafeHasDoctor");
            TestRunner.assertTrue(debPart.highRiskActions.stream().anyMatch(e -> "deb:umount".equals(e.action.target)),
                    "debHighRiskHasUmount");
            TestRunner.assertTrue(debPart.highRiskActions.stream().anyMatch(e -> "deb:notes-clear".equals(e.action.target)),
                    "debHighRiskHasNotesClear");

            // Fileshare stop is safe on-demand shutdown, not disruptive
            ServiceGuide fsGuide = ServiceGuideCatalog.forService("fileshare", op12, StackMode.LEGACY_OP12);
            ActionPartition fsPart = DetailSectionPlanner.partitionActions(
                    fsGuide.entryActions, op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT);
            TestRunner.assertEquals(0, fsPart.highRiskActions.size(), "fileshareNoHighRisk");
        } finally {
            I18n.set(prev);
        }
    }

    private static void testTopSummaryAndPrivacy() {
        I18n.Lang prev = I18n.get();
        try {
            for (I18n.Lang lang : I18n.Lang.values()) {
                I18n.set(lang);
                // Stale snapshot must never show OK
                SummaryState stale = DetailSectionPlanner.summarize("debian", baseCtx(null, StackMode.LEGACY_OP12, PrivilegeMode.ROOT));
                TestRunner.assertTrue(stale.tone != Tone.OK, lang + ":staleNeverOk");
                TestRunner.assertTrue(!stale.blockerReason.isEmpty(), lang + ":staleHasBlocker");
                TestRunner.assertTrue(!stale.nextStep.isEmpty(), lang + ":staleHasNextStep");

                // Stack conflict must surface WARN blocker
                TelemetrySnapshot op12 = healthyOp12Snapshot();
                SummaryState conflict = DetailSectionPlanner.summarize("debian", baseCtx(op12, StackMode.EDGENODE, PrivilegeMode.ROOT));
                TestRunner.assertEquals(Tone.WARN, conflict.tone, lang + ":conflictWarn");
                TestRunner.assertTrue(!conflict.blockerReason.isEmpty(), lang + ":conflictHasBlocker");

                // Missing root on Debian must ask for privilege
                SummaryState noRoot = DetailSectionPlanner.summarize("debian", baseCtx(op12, StackMode.LEGACY_OP12, PrivilegeMode.NONE));
                TestRunner.assertTrue(noRoot.needsPrivilegeAction, lang + ":noRootNeedsPriv");
                TestRunner.assertTrue(!noRoot.blockerReason.isEmpty(), lang + ":noRootBlocker");

                // All 10 services summarize cleanly without leaking raw Tailscale IP or sensitive IDs
                String[] allIds = {
                        "debian", "sshd", "scrcpy", "syncthing", "obsidian",
                        "fileshare", "mediacodec", "op12_auto", "guard", "ai_inference"
                };
                SummaryContext healthyCtx = baseCtx(op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT);
                for (String id : allIds) {
                    SummaryState st = DetailSectionPlanner.summarize(id, healthyCtx);
                    TestRunner.assertTrue(!st.statusLabel.isEmpty(), lang + ":status:" + id);
                    TestRunner.assertTrue(!st.headline.isEmpty(), lang + ":headline:" + id);
                    TestRunner.assertTrue(!st.nextStep.isEmpty(), lang + ":next:" + id);
                    String combined = st.statusLabel + "\n" + st.headline + "\n" + st.blockerReason + "\n" + st.nextStep;
                    TestRunner.assertFalse(combined.contains("100.64.0.10"), lang + ":noRawIp:" + id);
                    TestRunner.assertFalse(PrivacyRedactor.containsSensitiveInfo(combined), lang + ":noSensitive:" + id);
                }
            }
        } finally {
            I18n.set(prev);
        }
    }

    private static void testW01BlockerGuidance() {
        I18n.Lang prev = I18n.get();
        try {
            for (I18n.Lang lang : I18n.Lang.values()) {
                I18n.set(lang);
                TelemetrySnapshot op12 = healthyOp12Snapshot();

                // Missing Root
                WorkflowBlocker noRoot = DetailSectionPlanner.evaluateW01Blocker(
                        baseCtx(op12, StackMode.LEGACY_OP12, PrivilegeMode.NONE),
                        "/sdcard/Workstation/notes_scope", null);
                TestRunner.assertTrue(noRoot.blocked && noRoot.needsPrivilegeAction, lang + ":w01NoRoot");

                // Unchecked NotesAccess
                SummaryContext unchecked = new SummaryContext(
                        op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.UNCHECKED,
                        BackupStatusInfo.UNVERIFIED, false, "",
                        true, 1, "", true, 1, "", true, 1, "");
                WorkflowBlocker unchkB = DetailSectionPlanner.evaluateW01Blocker(
                        unchecked, "/sdcard/Workstation/notes_scope", null);
                TestRunner.assertTrue(unchkB.blocked, lang + ":w01UncheckedBlocked");

                // Empty notes scopes (missing notes_scope and mirror subdirs)
                SummaryContext noScopes = new SummaryContext(
                        op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY,
                        BackupStatusInfo.UNVERIFIED, false, "",
                        true, 0, "", true, 1, "", true, 1, "");
                WorkflowBlocker missingScope = DetailSectionPlanner.evaluateW01Blocker(
                        noScopes, "/sdcard/Workstation/notes_scope", null);
                TestRunner.assertTrue(missingScope.blocked, lang + ":w01MissingScopeBlocked");
                TestRunner.assertTrue(missingScope.pathDetail.contains("/sdcard/Workstation/notes_scope"),
                        lang + ":w01ShowsExactNotesScopePath");
                TestRunner.assertTrue(missingScope.copyPrepCommand.contains("mkdir -p /sdcard/Workstation/notes_scope"),
                        lang + ":w01ProvidesSafeCopyCmd");

                // Over quota scope inspection
                ScopeInspection overQuota = new ScopeInspection(true, 900, 70_000_000L, 12, 67_108_864L, true);
                WorkflowBlocker quotaB = DetailSectionPlanner.evaluateW01Blocker(
                        baseCtx(op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT),
                        "/sdcard/Workstation/obsidian_mirror/Big", overQuota);
                TestRunner.assertTrue(quotaB.blocked && quotaB.tone == Tone.ERR, lang + ":w01OverQuotaErr");
            }
        } finally {
            I18n.set(prev);
        }
    }

    private static void testW02BlockerGuidance() {
        I18n.Lang prev = I18n.get();
        try {
            for (I18n.Lang lang : I18n.Lang.values()) {
                I18n.set(lang);
                TelemetrySnapshot op12 = healthyOp12Snapshot();

                // Empty media/in after load
                SummaryContext emptyMedia = new SummaryContext(
                        op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY,
                        BackupStatusInfo.UNVERIFIED, false, "",
                        true, 1, "", true, 1, "", true, 0, "");
                WorkflowBlocker bEmpty = DetailSectionPlanner.evaluateW02Blocker(emptyMedia, 0);
                TestRunner.assertTrue(bEmpty.blocked, lang + ":w02EmptyBlocked");
                TestRunner.assertTrue(bEmpty.pathDetail.contains("/sdcard/Workstation/media/in"),
                        lang + ":w02ShowsMediaInPath");
                TestRunner.assertTrue(bEmpty.copyPrepCommand.contains("/sdcard/Workstation/media/in"),
                        lang + ":w02CopyPrepCmd");

                // Files present, user has not selected any yet (explicit selection reminder)
                SummaryContext hasMedia = new SummaryContext(
                        op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY,
                        BackupStatusInfo.UNVERIFIED, false, "",
                        true, 1, "", true, 1, "", true, 2, "");
                WorkflowBlocker bNoneSel = DetailSectionPlanner.evaluateW02Blocker(hasMedia, 0);
                TestRunner.assertTrue(bNoneSel.blocked && bNoneSel.tone == Tone.ACCENT, lang + ":w02RemindSelect");

                WorkflowBlocker bReady = DetailSectionPlanner.evaluateW02Blocker(hasMedia, 1);
                TestRunner.assertFalse(bReady.blocked, lang + ":w02SelectedNotBlocked");
            }
        } finally {
            I18n.set(prev);
        }
    }

    private static void testW03BlockerGuidance() {
        I18n.Lang prev = I18n.get();
        try {
            for (I18n.Lang lang : I18n.Lang.values()) {
                I18n.set(lang);
                TelemetrySnapshot op12 = healthyOp12Snapshot();

                // Missing /sdcard/Workstation/samples or empty
                SummaryContext missingSamples = new SummaryContext(
                        op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY,
                        BackupStatusInfo.UNVERIFIED, false, "",
                        true, 1, "", true, 0, "", true, 1, "");
                WorkflowBlocker bMissing = DetailSectionPlanner.evaluateW03Blocker(missingSamples, "data.csv", null);
                TestRunner.assertTrue(bMissing.blocked, lang + ":w03MissingSamplesBlocked");
                TestRunner.assertTrue(bMissing.pathDetail.contains("/sdcard/Workstation/samples"),
                        lang + ":w03ShowsExactSamplesPath");
                TestRunner.assertTrue(bMissing.copyPrepCommand.contains("mkdir -p /sdcard/Workstation/samples"),
                        lang + ":w03CopySamplesPrepCmd");

                // Over 64MB quota file inspection
                FileInspection overFile = new FileInspection(
                        true, "csv", 70_000_000L, 67_108_864L, true,
                        Collections.singletonList("amount"), Collections.emptyMap());
                WorkflowBlocker bQuota = DetailSectionPlanner.evaluateW03Blocker(
                        baseCtx(op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT), "huge.csv", overFile);
                TestRunner.assertTrue(bQuota.blocked && bQuota.tone == Tone.ERR, lang + ":w03OverQuotaErr");
            }
        } finally {
            I18n.set(prev);
        }
    }

    private static void testW04BlockerGuidance() {
        I18n.Lang prev = I18n.get();
        try {
            for (I18n.Lang lang : I18n.Lang.values()) {
                I18n.set(lang);
                TelemetrySnapshot op12 = healthyOp12Snapshot();

                // Unverified backup status
                WorkflowBlocker bUnv = DetailSectionPlanner.evaluateW04Blocker(
                        baseCtx(op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT),
                        "/sdcard/Workstation/notes_scope", "/sdcard/Workstation/backups/local");
                TestRunner.assertTrue(bUnv.blocked, lang + ":w04UnverifiedBlocked");
                TestRunner.assertTrue(bUnv.backupIsNotRestoreNotice, lang + ":w04UnverifiedNotRestore");

                // Valid snapshots, but lastRestoreWall == 0 -> must explicitly clarify backup != restore
                BackupStatusInfo validNeverRestored = new BackupStatusInfo(
                        "phone_local:/sdcard/Workstation/backups/local", 2, "snap_2026_v2", 1700000100L, 0L, false, true);
                SummaryContext ctxNoRestore = new SummaryContext(
                        op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY,
                        validNeverRestored, false, "",
                        true, 1, "", true, 1, "", true, 1, "");
                WorkflowBlocker bNoDrill = DetailSectionPlanner.evaluateW04Blocker(
                        ctxNoRestore, "/sdcard/Workstation/notes_scope", "/sdcard/Workstation/backups/local");
                TestRunner.assertTrue(bNoDrill.backupIsNotRestoreNotice, lang + ":w04BackupIsNotRestore");
                TestRunner.assertTrue(bNoDrill.pathDetail.contains("/sdcard/Workstation/backups/local"),
                        lang + ":w04ShowsLocalBackupPath");

                // Valid snapshots WITH verified restore drill -> backupIsNotRestoreNotice false
                BackupStatusInfo validRestored = new BackupStatusInfo(
                        "phone_local:/sdcard/Workstation/backups/local", 2, "snap_2026_v2", 1700000100L, 1700000200L, false, true);
                SummaryContext ctxRestored = new SummaryContext(
                        op12, StackMode.LEGACY_OP12, PrivilegeMode.ROOT, ProbeState.READY,
                        validRestored, false, "",
                        true, 1, "", true, 1, "", true, 1, "");
                WorkflowBlocker bDrilled = DetailSectionPlanner.evaluateW04Blocker(
                        ctxRestored, "/sdcard/Workstation/notes_scope", "/sdcard/Workstation/backups/local");
                TestRunner.assertFalse(bDrilled.backupIsNotRestoreNotice, lang + ":w04DrilledClearsNotice");
            }
        } finally {
            I18n.set(prev);
        }
    }

    private static boolean hasSection(List<SectionTab> tabs, String id, boolean crossService) {
        for (SectionTab t : tabs) {
            if (id.equals(t.id) && t.crossService == crossService) {
                return true;
            }
        }
        return false;
    }

    private static SummaryContext baseCtx(TelemetrySnapshot snap, StackMode detected, PrivilegeMode mode) {
        return new SummaryContext(
                snap, detected, mode, ProbeState.READY,
                BackupStatusInfo.UNVERIFIED, false, "",
                true, 2, "", true, 2, "", true, 2, "");
    }

    private static TelemetrySnapshot healthyOp12Snapshot() {
        String raw = TestFixtures.join(
                TestFixtures.OP12_HEADER,
                TestFixtures.OP12_DAEMONS_HEALTHY,
                "TS_IP=100.64.0.10",
                "D_FILESHARE=",
                "ST_ID=EXAMPLE-TEST-ID",
                "DEB_VER=13.3",
                "DEB_STATUS_V=2",
                "DEB_NS_MODE=private_ready",
                "DEB_STATE=IDLE",
                "DEB_CORE_READY=0",
                "DEB_WORKSPACE_READY=0",
                "DEB_VAULT_READY=0",
                "DEB_ACTIVE=0",
                "DEB_OWNERSHIP=ok",
                "DEB_REASON=unmounted",
                "DEB_AGE_SEC=4",
                "DEBTASK_CAP=1",
                "DEBTASK_FRESH=1",
                "DEBTASK_AGE=3",
                "DEBTASK_ACTIVE_STATE=IDLE",
                "DEBTASK_ACTIVE_REASON=idle",
                "TCQ_CAP=1",
                "TCQ_RUNNING=0",
                "TCQ_QUEUED=0",
                "TCQ_WAITING=0",
                "TCQ_DONE=3",
                "TCQ_FAILED=0",
                "TCQ_INTERRUPTED=0",
                "MEDIA_IN=0",
                "OBS_FILES=359"
        );
        return TelemetryParser.parse(raw, "loopback", 1000L);
    }
}
