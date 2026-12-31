package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.model.DebianTaskSummary;
import com.op12.workstation.model.DebianTaskSummary.TaskItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.List;

public final class DebianTaskSummaryTest {
    private static final String V470_PAYLOAD = TestFixtures.join(
            TestFixtures.OP12_HEADER,
            "UPTIME=4200.0",
            "DEB_VER=13.3",
            "DEB_STATUS_V=1",
            "DEB_STATE=IDLE",
            "DEBTASK_SCHEMA=1",
            "DEBTASK_CAP=1",
            "DEBTASK_PRIV_V=1",
            "DEBTASK_WORKER=1",
            "DEBTASK_QUEUED=1",
            "DEBTASK_WAITING=2",
            "DEBTASK_RUNNING=1",
            "DEBTASK_DONE=5",
            "DEBTASK_FAILED=1",
            "DEBTASK_CANCELLED=0",
            "DEBTASK_ACTIVE_ID=dtk_6b30_abc1",
            "DEBTASK_ACTIVE_STATE=RUNNING",
            "DEBTASK_ACTIVE_REASON=executing",
            "DEBTASK_ACTIVE_TPL=notes_index"
    );

    public static void registerAll() {
        TestRunner.run("DebianTaskSummary parses v4.7.0 telemetry, task list states, and template allowlist", () -> {
            I18n.set(I18n.Lang.ZH);
            TelemetrySnapshot snap = TelemetryParser.parse(V470_PAYLOAD, "loopback", 2000L);
            DebianTaskSummary dt = snap.metrics.debianTasks;
            TestRunner.assertTrue(dt.capable && dt.privacyHardened && dt.workerAlive, "dtCapablePrivAndAlive");
            TestRunner.assertTrue(DebianTaskSummary.isPreviewTruncated("FILE=manifest.json\nTRUNCATED=1\n{..."), "previewTruncated");
            TestRunner.assertFalse(DebianTaskSummary.isPreviewTruncated("FILE=report.json\nTRUNCATED=0\n{}"), "previewNotTruncated");
            TestRunner.assertEquals(1, dt.queued, "queued");
            TestRunner.assertEquals(2, dt.waiting, "waiting");
            TestRunner.assertEquals(1, dt.running, "running");
            TestRunner.assertEquals(5, dt.done, "done");
            TestRunner.assertEquals(1, dt.failed, "failed");
            TestRunner.assertEquals("notes_index", dt.activeTemplate, "activeTpl");
            TestRunner.assertTrue(DiagnosticsFormatter.format(snap).contains("DebianTasks: worker=on state=RUNNING tpl=notes_index"), "diagDt");

            TelemetrySnapshot snap2 = TelemetryParser.parse(
                    V470_PAYLOAD.replace("DEBTASK_DONE=5", "DEBTASK_DONE=6"), "loopback", 2000L);
            TestRunner.assertEquals(6, snap2.metrics.debianTasks.done, "debTaskDoneUpdated");

            // Allowlist enforcement
            TestRunner.assertTrue(DebianTaskSummary.isTemplateAllowed("notes_index"), "allowNotesIndex");
            TestRunner.assertTrue(DebianTaskSummary.isTemplateAllowed("notes_query"), "allowNotesQuery");
            TestRunner.assertTrue(DebianTaskSummary.isTemplateAllowed("media_report"), "allowMediaReport");
            TestRunner.assertTrue(DebianTaskSummary.isTemplateAllowed("csv_summary"), "allowCsv");
            TestRunner.assertTrue(DebianTaskSummary.isTemplateAllowed("json_validate"), "allowJson");
            TestRunner.assertTrue(DebianTaskSummary.isTemplateAllowed("sqlite_query"), "allowSqlite");
            TestRunner.assertTrue(DebianTaskSummary.isTemplateAllowed("backup_manifest"), "allowBackupManifest");
            TestRunner.assertFalse(DebianTaskSummary.isTemplateAllowed("arbitrary_shell"), "blockArbitrary");
            TestRunner.assertFalse(DebianTaskSummary.isTemplateAllowed("rm -rf /"), "blockInjection");

            // Task list parsing distinguishes WAITING, FAILED, INTERRUPTED, SUCCEEDED
            String rawList = String.join("\n",
                    "TOTAL=4",
                    "TASK|dtk_1|notes_index|SUCCEEDED|completed|notes_index.db,report.json|",
                    "TASK|dtk_2|csv_summary|WAITING|thermal_throttled||",
                    "TASK|dtk_3|json_validate|FAILED|task_exit_1||TASK_ERROR:bad",
                    "TASK|dtk_4|sqlite_query|INTERRUPTED|worker_restarted||",
                    "END=1");
            List<TaskItem> items = DebianTaskSummary.parseTaskList(rawList);
            TestRunner.assertEquals(4, items.size(), "fourItems");
            TestRunner.assertTrue(items.get(0).hasResult() && !items.get(0).canRetry(), "doneItem");
            TestRunner.assertTrue(items.get(1).canCancel() && !items.get(1).hasResult(), "waitItem");
            TestRunner.assertTrue(items.get(2).canRetry() && !items.get(2).canCancel(), "failItem");
            TestRunner.assertTrue(items.get(3).canRetry(), "interruptedItem");
            TestRunner.assertEquals("等待条件", DebianTaskSummary.stateLabel("WAITING"), "waitLabelZh");
            TestRunner.assertEquals("已中断", DebianTaskSummary.stateLabel("INTERRUPTED"), "intrLabelZh");
            TestRunner.assertEquals("已完成", DebianTaskSummary.stateLabel("SUCCEEDED"), "doneLabelZh");
            TestRunner.assertEquals("待核验", DebianTaskSummary.stateLabel("UNVERIFIED"), "unverifiedLabelZh");
        });

        TestRunner.run("DebianTaskSummary v4.8.2 distinguishes installed stale summary (DEBTASK_CAP=1, FRESH=0) from absent and builds request signatures", () -> {
            String staleBootPayload = String.join("\n",
                    "STACK=LEGACY_OP12",
                    "SCHEMA=2",
                    "UPTIME=120.0",
                    "PERF_MODE=daily",
                    "BATT_CAP=80",
                    "DEBTASK_CAP=1",
                    "DEBTASK_PRIV_V=1",
                    "DEBTASK_FRESH=0",
                    "DEBTASK_AGE=-1",
                    "DEBTASK_ACTIVE_STATE=UNVERIFIED",
                    "DEBTASK_ACTIVE_REASON=boot_mismatch");
            TelemetrySnapshot staleSnap = TelemetryParser.parse(staleBootPayload, "loopback", 1000L);
            DebianTaskSummary st = staleSnap.metrics.debianTasks;
            TestRunner.assertTrue(st.capable, "staleStillCapable");
            TestRunner.assertFalse(st.fresh, "staleNotFresh");
            TestRunner.assertEquals("UNVERIFIED", st.activeState, "staleStateUnverified");
            TestRunner.assertEquals("boot_mismatch", st.activeReason, "staleReasonBootMismatch");
            TestRunner.assertEquals(-1, st.ageSec, "staleAgeMinusOne");

            String sig1 = DebianTaskSummary.buildRequestSignature("notes_index", "/sdcard/Workstation/notes_scope", "", "{\"rebuild\":false}", true);
            String sig2 = DebianTaskSummary.buildRequestSignature("notes_index", "/sdcard/Workstation/notes_scope", "", "{\"rebuild\":true}", true);
            TestRunner.assertFalse(sig1.equals(sig2), "sigDiffersOnArgs");
        });

        TestRunner.run("DebianTaskSummary v4.9.0 parses W01 scopes, W03 file schemas/previews, and W04 backup status safely", () -> {
            I18n.set(I18n.Lang.ZH);
            String b64Work = java.util.Base64.getEncoder().encodeToString("WorkNotes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String b64Bad = java.util.Base64.getEncoder().encodeToString("../escape".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String rawScopes = "SCOPE|notes_scope||SAMPLE\nSCOPE|obsidian_mirror|" + b64Work + "|MIRROR\nSCOPE|obsidian_mirror|" + b64Bad + "|MIRROR\nSCOPES=3\n";
            List<DebianTaskSummary.ScopeEntry> scopes = DebianTaskSummary.parseScopes(rawScopes);
            TestRunner.assertEquals(2, scopes.size(), "validScopesOnly");
            TestRunner.assertEquals("/sdcard/Workstation/notes_scope", scopes.get(0).fullPath(), "sampleScopePath");
            TestRunner.assertEquals("/sdcard/Workstation/obsidian_mirror/WorkNotes", scopes.get(1).fullPath(), "mirrorSubdirPath");

            DebianTaskSummary.ScopeInspection si = DebianTaskSummary.parseScopeInspection(
                    "SCOPE_OK=1\nFILE_COUNT=196\nTOTAL_BYTES=32768\nEXCLUDED_COUNT=3\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=0\n");
            TestRunner.assertTrue(si.ok && si.fileCount == 196 && si.excludedCount == 3 && !si.overQuota, "scopeInspectOk");

            String b64Csv = java.util.Base64.getEncoder().encodeToString("数据 测试.csv".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            List<DebianTaskSummary.ComputeFileEntry> files = DebianTaskSummary.parseComputeFiles("FILE|" + b64Csv + "|128|csv\nFILES=1\n");
            TestRunner.assertEquals(1, files.size(), "computeFileCount");
            TestRunner.assertEquals("数据 测试.csv", files.get(0).name, "computeFileZhName");

            DebianTaskSummary.FileInspection fi = DebianTaskSummary.parseFileInspection(
                    "INSPECT_OK=1\nSIZE_BYTES=4096\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=0\nKIND=sqlite\nTABLE=items:k,v\n");
            TestRunner.assertTrue(fi.ok && "sqlite".equals(fi.kind) && fi.sqliteTables.containsKey("items"), "sqliteSchemaParsed");
            TestRunner.assertEquals(2, fi.sqliteTables.get("items").size(), "sqliteColCount");

            // W03.2 + B07: Preview distinguishes task SUCCEEDED vs invalid JSON (even compact JSON) + truncation
            String invalidJsonPreview = "FILE=json_validate.json\nTRUNCATED=1\n{\"task_succeeded\":true,\"valid\":false,\"line\":4}";
            String formatted = DebianTaskSummary.formatStructuredPreview(invalidJsonPreview);
            TestRunner.assertTrue(formatted.contains("校验任务已完成"), "distinguishTaskSuccess");
            TestRunner.assertTrue(formatted.contains("JSON 不合法"), "distinguishJsonInvalid");
            TestRunner.assertTrue(formatted.contains("截断提示"), "showTruncBanner");

            // W04: Backup status distinguishes phone_local target and remote disabled_unconfigured
            DebianTaskSummary.BackupStatusInfo bk = DebianTaskSummary.parseBackupStatus(
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=2\nLATEST=snap_2026_v2\nLAST_VERIFY_WALL=1700000100\nLAST_RESTORE_WALL=1700000200\nREMOTE_TRANSFER=disabled_unconfigured\n");
            TestRunner.assertEquals("phone_local:/sdcard/Workstation/backups/local", bk.storageTarget, "bkPhoneLocal");
            TestRunner.assertEquals(2, bk.snapshots, "bkSnapshots");
            TestRunner.assertFalse(bk.remoteEnabled, "bkRemoteDisabled");
            TestRunner.assertTrue(bk.lastVerifyWall == 1700000100L && bk.lastRestoreWall == 1700000200L, "bkAuditWalls");
        });

        TestRunner.run("DebianTaskSummary.parseBackupStatus rejects empty/error/malformed payloads without fabricating storageTarget", () -> {
            DebianTaskSummary.BackupStatusInfo validEmpty = DebianTaskSummary.parseBackupStatus(
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\n"
                    + "SNAPSHOTS=0\n"
                    + "LATEST=\n"
                    + "LAST_VERIFY_WALL=0\n"
                    + "LAST_RESTORE_WALL=0\n"
                    + "REMOTE_TRANSFER=disabled_unconfigured\n");
            TestRunner.assertEquals("phone_local:/sdcard/Workstation/backups/local", validEmpty.storageTarget, "validEmptyTarget");
            TestRunner.assertEquals(0, validEmpty.snapshots, "validEmptySnapshots");
            TestRunner.assertEquals("none", validEmpty.latest, "validEmptyLatest");
            TestRunner.assertFalse(validEmpty.remoteEnabled, "validEmptyRemote");

            String[] invalidPayloads = new String[] {
                    "",
                    null,
                    "[op12_ws] op12_backup not installed",
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nLATEST=snap_1\n",
                    "SNAPSHOTS=1\nLATEST=snap_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=abc\nLATEST=snap_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=-1\nLATEST=snap_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nLATEST=snap_1\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=unknown_mode\n",
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nLATEST=../evil\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n",
                    "STORAGE_TARGET=phone_local:/sdcard/Workstation/backups/local\nSNAPSHOTS=1\nLATEST=sub/dir\nLAST_VERIFY_WALL=0\nLAST_RESTORE_WALL=0\nREMOTE_TRANSFER=disabled_unconfigured\n"
            };
            String[] labels = new String[] {
                    "empty", "null", "notInstalledErr", "missingRemoteKey", "missingTargetKey",
                    "nonNumericSnapshots", "negativeSnapshots", "unknownRemote", "dotDotLatest", "slashLatest"
            };
            for (int i = 0; i < invalidPayloads.length; i++) {
                DebianTaskSummary.BackupStatusInfo bad = DebianTaskSummary.parseBackupStatus(invalidPayloads[i]);
                String tag = labels[i];
                TestRunner.assertEquals("", bad.storageTarget, tag + "Target");
                TestRunner.assertEquals(0, bad.snapshots, tag + "Snapshots");
                TestRunner.assertEquals("none", bad.latest, tag + "Latest");
                TestRunner.assertFalse(bad.remoteEnabled, tag + "Remote");
            }
        });

        TestRunner.run("T04 parseFileInspection rejects injected/conflicting/bad SQLite outputs and resets schema", () -> {
            DebianTaskSummary.FileInspection good = DebianTaskSummary.parseFileInspection(
                    "INSPECT_OK=1\nSIZE_BYTES=4096\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=0\nKIND=sqlite\nTABLE_COUNT=1\nSQLITE_EMPTY=0\nTABLE=items:k,v\n");
            TestRunner.assertTrue(good.ok && good.sqliteTables.size() == 1, "goodSqliteOk");

            DebianTaskSummary.FileInspection validEmpty = DebianTaskSummary.parseFileInspection(
                    "INSPECT_OK=1\nSIZE_BYTES=4096\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=0\nKIND=sqlite\nTABLE_COUNT=0\nSQLITE_EMPTY=1\n");
            TestRunner.assertTrue(validEmpty.ok && validEmpty.sqliteTables.isEmpty() && "sqlite".equals(validEmpty.kind), "validEmptyDistinguished");

            // Good -> Bad switch must clear tables completely and reject spoofed INSPECT_OK=1 substrings
            String[] badPayloads = new String[] {
                    "INSPECT_OK=0\nINSPECT_ERR=invalid_sqlite_header\nKIND=sqlite\nTABLE=stale:k,v\n",
                    "INSPECT_OK=0\nERR: bogus INSPECT_OK=1 inside error line\nKIND=sqlite\n",
                    "INSPECT_OK=1\nINSPECT_OK=0\nKIND=sqlite\nTABLE_COUNT=1\nSQLITE_EMPTY=0\nTABLE=items:k,v\n",
                    "INSPECT_OK=1\nINSPECT_ERR=unmerged_sqlite_sidecar\nKIND=sqlite\n",
                    "INSPECT_OK=1\nSIZE_BYTES=99999999\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=1\nKIND=sqlite\nTABLE_COUNT=0\nSQLITE_EMPTY=1\n",
                    "INSPECT_OK=1\nSIZE_BYTES=4096\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=0\nKIND=sqlite\nTABLE_COUNT=2\nSQLITE_EMPTY=0\nTABLE=items:k,v\n",
                    "INSPECT_OK=1\nSIZE_BYTES=4096\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=0\nKIND=sqlite\nTABLE_COUNT=0\nSQLITE_EMPTY=0\n",
                    "INSPECT_OK=1\nKIND=sqlite\nTABLE=dup:a\nTABLE=dup:b\nTABLE_COUNT=2\nSQLITE_EMPTY=0\n",
                    "INSPECT_OK=1\nKIND=sqlite\nKIND=csv\n"
            };
            for (int i = 0; i < badPayloads.length; i++) {
                DebianTaskSummary.FileInspection fi = DebianTaskSummary.parseFileInspection(badPayloads[i]);
                TestRunner.assertFalse(fi.ok, "badPayloadRejected_" + i);
                TestRunner.assertTrue(fi.sqliteTables.isEmpty(), "badPayloadTablesEmpty_" + i);
                TestRunner.assertTrue(fi.csvHeaders.isEmpty(), "badPayloadHeadersEmpty_" + i);
            }

            // Async FileInspectTracker: late callbacks after file switch, failure, or detail close must be rejected/cleared
            DebianTaskSummary.FileInspectTracker tr = new DebianTaskSummary.FileInspectTracker();
            long s1 = tr.onSessionBoundary();
            long r1 = tr.beginInspect("good.db");
            String goodPayload = "INSPECT_OK=1\nSIZE_BYTES=4096\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=0\nKIND=sqlite\nTABLE_COUNT=1\nSQLITE_EMPTY=0\nTABLE=items:k,v\n";
            TestRunner.assertTrue(tr.acceptResult(s1, r1, "good.db", true, goodPayload), "acceptGood");
            TestRunner.assertTrue(tr.current() != null && tr.current().ok, "hasGoodSchema");

            // Switch to bad.db -> clears immediately; late good.db callback ignored; failed bad.db keeps null
            long r2 = tr.beginInspect("bad.db");
            TestRunner.assertEquals(null, tr.current(), "clearedOnSwitch");
            TestRunner.assertFalse(tr.acceptResult(s1, r1, "good.db", true, goodPayload), "staleGoodRejected");
            TestRunner.assertTrue(tr.acceptResult(s1, r2, "bad.db", false, "INSPECT_OK=0\n"), "acceptBadClears");
            TestRunner.assertEquals(null, tr.current(), "nullAfterFailure");

            // Close detail session -> late callback from old session rejected
            long r3 = tr.beginInspect("good.db");
            tr.onSessionBoundary();
            TestRunner.assertFalse(tr.acceptResult(s1, r3, "good.db", true, goodPayload), "closedSessionRejected");
            TestRunner.assertEquals(null, tr.current(), "nullAfterClose");

            // A -> B -> A manual edit invalidates in-flight A request and clears schema
            long s2 = tr.onSessionBoundary();
            long ra = tr.beginInspect("a.db");
            tr.selectFile("b.db");
            TestRunner.assertEquals(null, tr.current(), "selectBclears");
            tr.selectFile("a.db");
            TestRunner.assertFalse(tr.acceptResult(s2, ra, "a.db", true, goodPayload), "staleARejectedAfterABA");
            TestRunner.assertEquals(null, tr.current(), "nullAfterStaleABA");

            // Valid empty SQLite DB is accepted with ok=true and empty tables; shell-ok malformed payload sets current=null
            long rempty = tr.beginInspect("empty.db");
            String emptyPayload = "INSPECT_OK=1\nSIZE_BYTES=4096\nMAX_INPUT_BYTES=67108864\nOVER_QUOTA=0\nKIND=sqlite\nTABLE_COUNT=0\nSQLITE_EMPTY=1\n";
            TestRunner.assertTrue(tr.acceptResult(s2, rempty, "empty.db", true, emptyPayload), "acceptEmptyDb");
            TestRunner.assertTrue(tr.current() != null && tr.current().ok && tr.current().sqliteTables.isEmpty(), "validEmptyDbStored");
            long rmal = tr.beginInspect("corrupt.db");
            TestRunner.assertTrue(tr.acceptResult(s2, rmal, "corrupt.db", true, "INSPECT_OK=0\nINSPECT_ERR=invalid_sqlite_header\n"), "acceptMalformed");
            TestRunner.assertEquals(null, tr.current(), "malformedClearsCurrent");
        });
    }
}
