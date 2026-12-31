package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.ServiceFilter;
import com.op12.workstation.domain.ServiceFilter.Criteria;
import com.op12.workstation.domain.ServiceFilter.Result;
import com.op12.workstation.domain.ServiceFilter.StatusFilter;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.ServiceItem.Group;
import com.op12.workstation.model.ServiceItem.State;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class ServiceFilterTest {
    private static final String BASELINE = TestFixtures.join(
            TestFixtures.OP12_HEADER,
            TestFixtures.OP12_DAEMONS_HEALTHY,
            "TS_IP=100.64.0.10",
            "D_FILESHARE=",
            "DEB_VER=13.3",
            "DEB_MOUNTED=1",
            "DEB_STATUS_V=1",
            "DEB_STATE=READY",
            "DEB_CORE_READY=1",
            "DEB_WORKSPACE_READY=1",
            "DEB_VAULT_READY=1",
            "DEB_ACTIVE=0",
            "DEB_REASON=all_7_mounts_verified",
            "VDISP_ACTIVE=0",
            "FFMPEG_ACTIVE=0",
            "OBS_FILES=359",
            "MEDIA_IN=0",
            "MEDIA_OUT=0"
    );

    public static void registerAll() {
        TestRunner.run("ServiceFilter empty query with ALL returns all 10 services and accurate counts", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                List<ServiceItem> items = ServiceCatalogMapper.map(TelemetryParser.parse(BASELINE, "loopback", 1000L));
                Result r = ServiceFilter.filter(items, "", StatusFilter.ALL);

                TestRunner.assertEquals(10, r.totalCount, "totalCount");
                TestRunner.assertEquals(10, r.matchedCount, "matchedCount");
                TestRunner.assertEquals(6, r.totalRunningCount, "totalRunningCount");
                TestRunner.assertEquals(4, r.totalStandbyCount, "totalStandbyCount");
                TestRunner.assertEquals(0, r.totalAttentionCount, "totalAttentionCount");
                TestRunner.assertEquals(10, r.queryAllCount, "queryAllCount");
                TestRunner.assertEquals(6, r.queryRunningCount, "queryRunningCount");
                TestRunner.assertEquals(4, r.queryStandbyCount, "queryStandbyCount");
                TestRunner.assertFalse(r.isEmpty, "notEmpty");
                TestRunner.assertFalse(r.recoverableEmpty, "notRecoverableEmpty");
                TestRunner.assertEquals(3, r.countInGroup(Group.RUNTIME), "runtimeCount");
                TestRunner.assertEquals(4, r.countInGroup(Group.PIPELINE), "pipelineCount");
                TestRunner.assertEquals(3, r.countInGroup(Group.GOVERNANCE), "governanceCount");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceFilter matches Chinese and English names regardless of active UI language", () -> {
            try {
                TelemetrySnapshot snap = TelemetryParser.parse(BASELINE, "loopback", 2000L);

                // UI in ZH, query in EN
                I18n.set(I18n.Lang.ZH);
                List<ServiceItem> zhItems = ServiceCatalogMapper.map(snap);
                TestRunner.assertTrue(ServiceFilter.filter(zhItems, "OpenSSH Daemon", StatusFilter.ALL).containsId("sshd"),
                        "zhUiMatchesEnSshdName");
                TestRunner.assertTrue(ServiceFilter.filter(zhItems, "MediaCodec Transcoder", StatusFilter.ALL).containsId("mediacodec"),
                        "zhUiMatchesEnMediaName");
                TestRunner.assertTrue(ServiceFilter.filter(zhItems, "Thermal & Charge Guard", StatusFilter.ALL).containsId("guard"),
                        "zhUiMatchesEnGuardName");
                TestRunner.assertTrue(ServiceFilter.filter(zhItems, "Edge Inference", StatusFilter.ALL).containsId("ai_inference"),
                        "zhUiMatchesEnAiName");

                // UI in EN, query in ZH
                I18n.set(I18n.Lang.EN);
                List<ServiceItem> enItems = ServiceCatalogMapper.map(snap);
                TestRunner.assertTrue(ServiceFilter.filter(enItems, "容器引擎", StatusFilter.ALL).containsId("debian"),
                        "enUiMatchesZhDebianName");
                TestRunner.assertTrue(ServiceFilter.filter(enItems, "知识库节点", StatusFilter.ALL).containsId("obsidian"),
                        "enUiMatchesZhObsidianName");
                TestRunner.assertTrue(ServiceFilter.filter(enItems, "内网文件网关", StatusFilter.ALL).containsId("fileshare"),
                        "enUiMatchesZhFileshareName");
                TestRunner.assertTrue(ServiceFilter.filter(enItems, "自适应性能调度器", StatusFilter.ALL).containsId("op12_auto"),
                        "enUiMatchesZhAutoName");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceFilter matches aliases, ports, and workflow tags across all 10 services", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                List<ServiceItem> items = ServiceCatalogMapper.map(TelemetryParser.parse(BASELINE, "loopback", 3000L));

                TestRunner.assertTrue(ServiceFilter.filter(items, "chroot", StatusFilter.ALL).containsId("debian"), "aliasChroot");
                TestRunner.assertTrue(ServiceFilter.filter(items, "sftp", StatusFilter.ALL).containsId("sshd"), "aliasSftp");
                TestRunner.assertTrue(ServiceFilter.filter(items, "8022", StatusFilter.ALL).containsId("sshd"), "port8022");
                TestRunner.assertTrue(ServiceFilter.filter(items, "投屏", StatusFilter.ALL).containsId("scrcpy"), "aliasScreenCast");
                TestRunner.assertTrue(ServiceFilter.filter(items, "8384", StatusFilter.ALL).containsId("syncthing"), "port8384");
                TestRunner.assertTrue(ServiceFilter.filter(items, "vault", StatusFilter.ALL).containsId("obsidian"), "aliasVault");
                TestRunner.assertTrue(ServiceFilter.filter(items, "8088", StatusFilter.ALL).containsId("fileshare"), "port8088");
                TestRunner.assertTrue(ServiceFilter.filter(items, "hevc", StatusFilter.ALL).containsId("mediacodec"), "aliasHevc");
                TestRunner.assertTrue(ServiceFilter.filter(items, "uclamp", StatusFilter.ALL).containsId("op12_auto"), "aliasUclamp");
                TestRunner.assertTrue(ServiceFilter.filter(items, "43.5", StatusFilter.ALL).containsId("guard"), "aliasThermalCap");
                TestRunner.assertTrue(ServiceFilter.filter(items, "llama.cpp", StatusFilter.ALL).containsId("ai_inference"), "aliasLlama");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceFilter matches purpose descriptions and multi-token queries with full-width spaces", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                List<ServiceItem> items = ServiceCatalogMapper.map(TelemetryParser.parse(BASELINE, "loopback", 4000L));

                Result r1 = ServiceFilter.filter(items, "离线计算", StatusFilter.ALL);
                TestRunner.assertTrue(r1.containsId("debian"), "purposeOfflineCompute");

                Result r2 = ServiceFilter.filter(items, "  DEBIAN\u3000python  ", StatusFilter.ALL);
                TestRunner.assertEquals(1, r2.matchedCount, "multiTokenFullWidthSpaceCount");
                TestRunner.assertTrue(r2.containsId("debian"), "multiTokenFullWidthSpaceDebian");

                Result r3 = ServiceFilter.filter(items, "备份 快照", StatusFilter.ALL);
                TestRunner.assertTrue(r3.containsId("obsidian"), "purposeBackupSnapshot");

                Result r4 = ServiceFilter.filter(items, "h265 虚拟屏", StatusFilter.ALL);
                TestRunner.assertEquals(1, r4.matchedCount, "multiTokenScrcpyCount");
                TestRunner.assertTrue(r4.containsId("scrcpy"), "multiTokenScrcpy");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceFilter combines keyword search with status filters and exposes query-scoped counts", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                String raw = BASELINE
                        .replace("D_SYNCTHING=8752", "D_SYNCTHING=")
                        .replace("THROTTLED=0", "THROTTLED=1");
                List<ServiceItem> items = ServiceCatalogMapper.map(TelemetryParser.parse(raw, "loopback", 5000L));

                // sshd is RUNNING; filtering ssh + RUNNING hits 1, ssh + STANDBY hits 0 but queryAllCount is 1
                Result runSsh = ServiceFilter.filter(items, "ssh", StatusFilter.RUNNING);
                TestRunner.assertEquals(1, runSsh.matchedCount, "sshRunningCount");
                TestRunner.assertTrue(runSsh.containsId("sshd"), "sshRunningId");
                TestRunner.assertEquals(1, runSsh.queryAllCount, "sshQueryAllCount");
                TestRunner.assertEquals(1, runSsh.queryRunningCount, "sshQueryRunningCount");
                TestRunner.assertEquals(0, runSsh.queryStandbyCount, "sshQueryStandbyCount");

                Result standbySsh = ServiceFilter.filter(items, "ssh", StatusFilter.STANDBY);
                TestRunner.assertEquals(0, standbySsh.matchedCount, "sshStandbyZero");
                TestRunner.assertEquals(1, standbySsh.queryAllCount, "sshStandbyQueryAllStillOne");
                TestRunner.assertTrue(standbySsh.isEmpty, "sshStandbyIsEmpty");
                TestRunner.assertTrue(standbySsh.recoverableEmpty, "sshStandbyRecoverable");

                // ATTENTION matches STOPPED (syncthing) + ALERT (guard)
                Result attention = ServiceFilter.filter(items, "", StatusFilter.ATTENTION);
                TestRunner.assertEquals(2, attention.matchedCount, "attentionCount");
                TestRunner.assertTrue(attention.containsId("syncthing"), "attentionSyncthingStopped");
                TestRunner.assertTrue(attention.containsId("guard"), "attentionGuardAlert");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceFilter recoverable empty state clears query or resets status filter cleanly", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                List<ServiceItem> items = ServiceCatalogMapper.map(TelemetryParser.parse(BASELINE, "loopback", 6000L));

                Criteria noMatch = new Criteria("no_such_service_xyz", StatusFilter.RUNNING);
                Result empty = ServiceFilter.filter(items, noMatch);
                TestRunner.assertTrue(empty.isEmpty, "noMatchEmpty");
                TestRunner.assertTrue(empty.recoverableEmpty, "noMatchRecoverable");
                TestRunner.assertTrue(empty.criteria.hasQuery(), "hasQuery");
                TestRunner.assertTrue(empty.criteria.hasStatusFilter(), "hasStatusFilter");

                // Clearing only query keeps RUNNING filter and recovers 6 running items
                Result clearedQuery = ServiceFilter.filter(items, noMatch.clearQuery());
                TestRunner.assertFalse(clearedQuery.isEmpty, "clearedQueryNotEmpty");
                TestRunner.assertEquals(6, clearedQuery.matchedCount, "clearedQueryKeepsRunning");

                // Resetting all recovers all 10 services
                Result resetAll = ServiceFilter.filter(items, noMatch.resetAll());
                TestRunner.assertEquals(10, resetAll.matchedCount, "resetAllRecoversTen");
                TestRunner.assertTrue(resetAll.criteria.isDefault(), "resetAllIsDefault");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceFilter empty or null input is never marked as recoverable empty", () -> {
            Result emptyList = ServiceFilter.filter(Collections.emptyList(), "ssh", StatusFilter.RUNNING);
            TestRunner.assertTrue(emptyList.isEmpty, "emptyListIsEmpty");
            TestRunner.assertFalse(emptyList.recoverableEmpty, "emptyListNotRecoverable");
            TestRunner.assertEquals(0, emptyList.totalCount, "emptyListTotalZero");

            Result nullList = ServiceFilter.filter(null, null, null);
            TestRunner.assertTrue(nullList.isEmpty, "nullListIsEmpty");
            TestRunner.assertFalse(nullList.recoverableEmpty, "nullListNotRecoverable");
            TestRunner.assertEquals(StatusFilter.ALL, nullList.criteria.statusFilter, "nullStatusDefaultsAll");
        });

        TestRunner.run("ServiceFilter handles stale telemetry without fabricating running status", () -> {
            try {
                I18n.set(I18n.Lang.ZH);
                String staleRaw = BASELINE.replace("AGE_services=2", "AGE_services=999");
                TelemetrySnapshot staleSnap = TelemetryParser.parse(staleRaw, "loopback", 7000L);
                List<ServiceItem> staleItems = ServiceCatalogMapper.map(staleSnap);

                // Under stale servicesFresh=false, debian/sshd/scrcpy/syncthing/fileshare/mediacodec become IDLE Pending.
                Result running = ServiceFilter.filter(staleItems, "", StatusFilter.RUNNING);
                TestRunner.assertFalse(running.containsId("debian"), "staleDebianNotRunning");
                TestRunner.assertFalse(running.containsId("sshd"), "staleSshdNotRunning");
                TestRunner.assertFalse(running.containsId("syncthing"), "staleSyncthingNotRunning");

                // Searching by alias or pending label still discovers stale services under ALL/STANDBY
                Result pendingSearch = ServiceFilter.filter(staleItems, "待更新", StatusFilter.STANDBY);
                TestRunner.assertEquals(6, pendingSearch.matchedCount, "stalePendingCountSix");

                Result staleSshRun = ServiceFilter.filter(staleItems, "ssh", StatusFilter.RUNNING);
                TestRunner.assertTrue(staleSshRun.isEmpty, "staleSshNotInRunning");
                TestRunner.assertTrue(staleSshRun.recoverableEmpty, "staleSshRecoverableByFilterReset");
                TestRunner.assertEquals(1, staleSshRun.queryAllCount, "staleSshExistsInAll");
            } finally {
                I18n.set(I18n.Lang.ZH);
            }
        });

        TestRunner.run("ServiceFilter safely handles unknown service IDs and null list elements", () -> {
            ServiceItem custom = new ServiceItem(
                    "custom_worker", Group.PIPELINE, "Custom Edge Worker",
                    "未知", State.IDLE, "Experimental telemetry relay", "custom detail", "", "");
            List<ServiceItem> mixed = Arrays.asList(null, custom);

            Result hit = ServiceFilter.filter(mixed, "relay", StatusFilter.ALL);
            TestRunner.assertEquals(1, hit.totalCount, "skipsNullElement");
            TestRunner.assertEquals(1, hit.matchedCount, "matchesUnknownServiceSummary");
            TestRunner.assertTrue(hit.containsId("custom_worker"), "containsCustomWorker");

            Result runOnly = ServiceFilter.filter(mixed, "", StatusFilter.RUNNING);
            TestRunner.assertTrue(runOnly.isEmpty, "unknownIdleNotRunning");
            TestRunner.assertTrue(runOnly.recoverableEmpty, "unknownIdleRecoverable");
            TestRunner.assertFalse(ServiceFilter.isRunning(null), "nullStateNotRunning");
        });
    }
}
