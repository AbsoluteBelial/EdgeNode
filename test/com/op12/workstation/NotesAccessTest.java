package com.op12.workstation;

import com.op12.workstation.domain.NotesAccess;
import com.op12.workstation.model.DebianTaskSummary.TaskItem;

public final class NotesAccessTest {
    private static String list(int epoch) {
        return "NOTES_CLEAR_V=2\nCLEAR_EPOCH=" + epoch + "\nNOTES_CLEAR_PENDING=0\nTOTAL=0\nEND=1\n";
    }

    public static void registerAll() {
        TestRunner.run("Notes require a complete capability response and preserve other workflows", () -> {
            NotesAccess access = new NotesAccess();
            TaskItem index = new TaskItem("dtk_1", "notes_index", "FAILED", "io", "", "");
            TaskItem csv = new TaskItem("dtk_2", "csv_summary", "SUCCEEDED", "completed", "csv_summary.json", "");
            for (String raw : new String[]{null, "", "TOTAL=0\nEND=1", list(-1),
                    list(0).replace("END=1", ""),
                    list(0) + "EXTRA=1\n",
                    list(0).replace("NOTES_CLEAR_V=2", "NOTES_CLEAR_V=1"),
                    list(0).replace("NOTES_CLEAR_V=2", "NOTES_CLEAR_V=2\nNOTES_CLEAR_V=2"),
                    list(0).replace("NOTES_CLEAR_PENDING=0", ""),
                    list(0).replace("NOTES_CLEAR_PENDING=0", "NOTES_CLEAR_PENDING=2"),
                    list(0).replace("NOTES_CLEAR_PENDING=0", "NOTES_CLEAR_PENDING=0\nNOTES_CLEAR_PENDING=1"),
                    list(0).replace("CLEAR_EPOCH=0", "CLEAR_EPOCH=0\nCLEAR_EPOCH=1")}) {
                access.updateList(raw);
                TestRunner.assertFalse(access.canClear() || access.permits(index), "legacy or malformed list");
                TestRunner.assertTrue(access.permits(csv), "unrelated result remains accessible");
            }
            access.updateList(list(0).replace("PENDING=0", "PENDING=1"));
            TestRunner.assertTrue(access.canClear() && !access.canUse(), "partial cleanup blocks reads only");
            access.updateList(list(0));
            TestRunner.assertTrue(access.canClear() && access.permits(index), "first-use epoch");
            TestRunner.assertFalse(access.permits(new TaskItem("dtk_3", "notes_query", "CANCELLED",
                    "notes_cleared", "", "")), "old query retry blocked");
            TestRunner.assertFalse(access.permits(new TaskItem("dtk_4", "notes_index", "CLEARED",
                    "", "report.json", "")), "revoked preview blocked");
            TestRunner.assertFalse(access.permits(null) || NotesAccess.revoked(null), "null task safe");
        });

        TestRunner.run("Notes clear revokes queued replies immediately and handles external clear or pending", () -> {
            NotesAccess access = new NotesAccess();
            access.updateList(list(0));
            long before = access.generation();
            TestRunner.assertTrue(access.beginClear(), "start");
            TestRunner.assertFalse(access.beginClear() || access.canUse(), "no overlap");
            TestRunner.assertFalse(access.isCurrent(before), "late preview dropped before ack");
            access.updateList(list(0));
            TestRunner.assertTrue(access.isClearing() && !access.canUse(), "list refresh ignored during active clear");
            TestRunner.assertTrue(access.finishClear(true, "NOTES_INDEX_CLEARED=1 CLEAR_EPOCH=1\n"), "ack");
            TestRunner.assertFalse(access.isCurrent(before), "late preview dropped after ack");
            access.updateList(list(1));
            long current = access.generation();
            access.updateList(list(1));
            TestRunner.assertTrue(access.isCurrent(current), "ordinary refresh");
            access.updateList(list(1).replace("PENDING=0", "PENDING=1"));
            TestRunner.assertFalse(access.isCurrent(current) || access.canUse(), "external pending revokes cache");
            TestRunner.assertTrue(access.canClear(), "external pending allows retry clear");
            long pendingGen = access.generation();
            access.updateList(list(2));
            TestRunner.assertFalse(access.isCurrent(pendingGen), "external clear advances epoch");
            long v2Gen = access.generation();
            access.updateList("TOTAL=1\nTASK|dtk_9|notes_query|SUCCEEDED|completed|res.json|\nEND=1\n");
            TestRunner.assertFalse(access.isCurrent(v2Gen) || access.canClear() || access.canUse(),
                    "legacy downgrade revokes late preview and blocks notes");
            access.updateList(list(2));
            long activeGen = access.generation();
            access.invalidate();
            TestRunner.assertFalse(access.isCurrent(activeGen) || access.canClear() || access.canUse(),
                    "local invalidation drops in-flight replies");
        });

        TestRunner.run("Pending note requests avoid plaintext and invalidate globally across scopes", () -> {
            NotesAccess access = new NotesAccess();
            access.updateList(list(1));
            String rawQuery = "notes_query|private/scope||unique-marker|0";
            String rawIndex = "notes_index|/sdcard/Workstation/obsidian_mirror/WorkNotes||{\"rebuild\":false}|1";
            String sigQuery = access.pendingSignature("notes_query", rawQuery);
            String sigIndex = access.pendingSignature("notes_index", rawIndex);
            TestRunner.assertFalse(sigQuery.contains("private/scope") || sigQuery.contains("unique-marker"), "private terms");
            TestRunner.assertEquals(sigQuery, access.pendingSignature("notes_query", rawQuery), "stable within epoch");
            access.updateList(list(2));
            TestRunner.assertFalse(sigQuery.equals(access.pendingSignature("notes_query", rawQuery)), "new query idempotency key");
            TestRunner.assertFalse(sigIndex.equals(access.pendingSignature("notes_index", rawIndex)), "global epoch updates all scopes");
            TestRunner.assertEquals("args", access.pendingSignature("csv_summary", "args"), "other messages");
            access.updateList(list(1));
            TestRunner.assertFalse(access.canUse(), "stale list cannot grant access");
        });

        TestRunner.run("Notes clear rejects stale, partial and failed confirmations", () -> {
            for (String reply : new String[]{"", "OK: deb:notes-clear", "NOTES_INDEX_CLEARED=1 CLEAR_EPOCH=1",
                    "NOTES_INDEX_CLEARED=0 CLEAR_EPOCH=2 NOTES_CLEAR_PENDING=1",
                    "NOTES_INDEX_CLEARED=1 CLEAR_EPOCH=2\nERR: cleanup", "NOTES_INDEX_CLEARED=1 CLEAR_EPOCH=2x",
                    "NOTES_INDEX_CLEARED=1 CLEAR_EPOCH=9999999999999999999999999999"}) {
                NotesAccess access = new NotesAccess();
                access.updateList(list(1));
                access.beginClear();
                TestRunner.assertFalse(access.finishClear(true, reply), "invalid ack");
                TestRunner.assertFalse(access.canUse(), "read remains blocked");
                TestRunner.assertTrue(access.beginClear(), "allow remediation");
                TestRunner.assertFalse(access.finishClear(false, "NOTES_INDEX_CLEARED=1 CLEAR_EPOCH=2"), "failed exit");
            }
        });
    }
}
