package com.op12.workstation;

import com.op12.workstation.data.AlertEvaluator;
import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.model.AlertItem;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.TranscodeSummary;
import com.op12.workstation.model.TranscodeSummary.InputMedia;
import com.op12.workstation.model.TranscodeSummary.JobPage;
import com.op12.workstation.model.TranscodeSummary.TranscodeJob;
import com.op12.workstation.util.I18n;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

public final class TranscodeSummaryTest {
    private static final String V45_BASE = TestFixtures.join(
            TestFixtures.OP12_HEADER,
            "UPTIME=2400.0",
            TestFixtures.OP12_DAEMONS_HEALTHY,
            "D_WATCH=901",
            "PERF_MODE=workstation",
            "PERF_LEASES=transcode-tcq_abc_1234",
            "TCQ_SCHEMA=1",
            "TCQ_CAP=1",
            "TCQ_AGE=3",
            "TCQ_WORKER=1",
            "TCQ_QUEUED=2",
            "TCQ_WAITING=0",
            "TCQ_RUNNING=1",
            "TCQ_FAILED=0",
            "TCQ_INTERRUPTED=0",
            "TCQ_DONE=4",
            "TCQ_CANCELLED=1",
            "TCQ_ACTIVE_ID=tcq_abc_1234",
            "TCQ_ACTIVE_STATE=RUNNING",
            "TCQ_ACTIVE_PCT=62",
            "TCQ_ACTIVE_ETA=14",
            "TCQ_ACTIVE_REASON=encoding",
            "TCQ_ACTIVE_CODEC=hevc"
    );

    public static void registerAll() {
        TestRunner.run("TranscodeSummary parses v4.5 bounded telemetry and maps MediaCodec service progress", () -> {
            I18n.set(I18n.Lang.ZH);
            TelemetrySnapshot s = TelemetryParser.parse(V45_BASE, "loopback:18081", 1000L);
            TranscodeSummary tc = s.metrics.transcode;
            TestRunner.assertTrue(tc.capable && tc.workerAlive, "tcActive");
            TestRunner.assertEquals(1, tc.running, "running");
            TestRunner.assertEquals(2, tc.queued, "queued");
            TestRunner.assertEquals(62, tc.activePct, "pct");
            TestRunner.assertEquals(14, tc.activeEtaSec, "eta");
            ServiceItem media = TestFixtures.findService(s, "mediacodec");
            TestRunner.assertEquals(ServiceItem.State.ACTIVE, media.state, "mediaActive");
            TestRunner.assertTrue(media.statusLabel.contains("62%"), "pctInStatus");
            TestRunner.assertTrue(media.summary.contains("ETA 14s"), "etaInSummary");
            String diag = DiagnosticsFormatter.format(s);
            TestRunner.assertTrue(diag.contains("TranscodeQueue: worker=on"), "diagTcq");
        });

        TestRunner.run("TranscodeSummary emits WAITING/INTERRUPTED/FAILED alerts and omits fake progress when -1", () -> {
            I18n.set(I18n.Lang.EN);
            String raw = V45_BASE
                    .replace("TCQ_RUNNING=1", "TCQ_RUNNING=0")
                    .replace("TCQ_WAITING=0", "TCQ_WAITING=1")
                    .replace("TCQ_INTERRUPTED=0", "TCQ_INTERRUPTED=1")
                    .replace("TCQ_FAILED=0", "TCQ_FAILED=1")
                    .replace("TCQ_ACTIVE_STATE=RUNNING", "TCQ_ACTIVE_STATE=WAITING")
                    .replace("TCQ_ACTIVE_REASON=encoding", "TCQ_ACTIVE_REASON=thermal_throttled")
                    .replace("TCQ_ACTIVE_PCT=62", "TCQ_ACTIVE_PCT=-1")
                    .replace("TCQ_ACTIVE_ETA=14", "TCQ_ACTIVE_ETA=-1");
            TelemetrySnapshot s = TelemetryParser.parse(raw, "loopback", 2000L);
            List<AlertItem> alerts = AlertEvaluator.evaluate(s);
            TestRunner.assertTrue(alerts.stream().anyMatch(a -> "TCQ_WAITING".equals(a.code)), "waitingAlert");
            TestRunner.assertTrue(alerts.stream().anyMatch(a -> "TCQ_INTERRUPTED".equals(a.code)), "interruptedAlert");
            TestRunner.assertTrue(alerts.stream().anyMatch(a -> "TCQ_FAILED".equals(a.code)), "failedAlert");
            ServiceItem media = TestFixtures.findService(s, "mediacodec");
            TestRunner.assertEquals(ServiceItem.State.ALERT, media.state, "waitingAlertState");
            TestRunner.assertFalse(media.statusLabel.contains("%"), "noFakePct");
            TestRunner.assertTrue(BootstrapPlan.requiresRootOnly("tcq:probe"), "tcqRequiresRoot");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("TranscodeSummary decodes base64 job list & special Chinese/quote filenames safely", () -> {
            String specialName = "测试 clip 'a'.mp4";
            String outName = "测试 clip 'a'_op12_hevc.mp4";
            String inB64 = Base64.getEncoder().encodeToString(specialName.getBytes(StandardCharsets.UTF_8));
            String outB64 = Base64.getEncoder().encodeToString(outName.getBytes(StandardCharsets.UTF_8));
            String rawJobs = "TOTAL=2 OFFSET=0 LIMIT=20\n"
                    + "JOB|tcq_1_aaaa|bat_1|RUNNING|encoding|" + inB64 + "||hevc|8M|1080p|1|45|12|9|2.1x|38500|\n"
                    + "JOB|tcq_2_bbbb|bat_1|SUCCEEDED|completed|" + inB64 + "|" + outB64 + "|hevc|8M|1080p|1|100|0|20|3.0x|39200|\n";
            JobPage page = TranscodeSummary.parseJobList(rawJobs);
            TestRunner.assertEquals(2, page.total, "totalJobs");
            TestRunner.assertEquals(2, page.jobs.size(), "pageJobs");
            TranscodeJob j0 = page.jobs.get(0);
            TestRunner.assertEquals(specialName, j0.inputName, "decodedSpecialIn");
            TestRunner.assertTrue(j0.canCancel() && !j0.canRetry(), "runningCancelOnly");
            TranscodeJob j1 = page.jobs.get(1);
            TestRunner.assertEquals(outName, j1.outputName, "decodedSpecialOut");
            TestRunner.assertClose(39.2, j1.peakTempC, 0.01, "peakTempC");

            List<InputMedia> inputs = TranscodeSummary.parseInputs(inB64 + "|5242880\n");
            TestRunner.assertEquals(1, inputs.size(), "inputCount");
            TestRunner.assertEquals(specialName, inputs.get(0).name, "inputName");
            TestRunner.assertEquals("5.0 MB", inputs.get(0).sizeLabel(), "sizeLabel");

            TelemetrySnapshot s2 = TelemetryParser.parse(V45_BASE.replace("TCQ_ACTIVE_PCT=62", "TCQ_ACTIVE_PCT=70"), "loopback", 1000L);
            TestRunner.assertEquals(70, s2.metrics.transcode.activePct, "tcqProgressUpdated");
        });

        TestRunner.run("TranscodeSummary v4.5.2 validates pagination sentinels, truncation, request signature, and failure reasons", () -> {
            String inB64 = Base64.getEncoder().encodeToString("测试 clip.mp4".getBytes(StandardCharsets.UTF_8));
            // Complete truncated page with END=1 and NEXT_OFFSET
            String goodPage = "TOTAL=1001 OFFSET=0 LIMIT=50\n"
                    + "JOB|tcq_1_aaaa||SUCCEEDED|completed|" + inB64 + "||hevc|8M|1080p|1|100|0|12|3.0x|37000|\n"
                    + "TRUNCATED=1\nNEXT_OFFSET=1\nEND=1\n";
            JobPage pGood = TranscodeSummary.parseJobList(goodPage);
            TestRunner.assertTrue(pGood.complete, "completeWithEndSentinel");
            TestRunner.assertTrue(pGood.truncated && pGood.hasMore(), "truncatedHasMore");
            TestRunner.assertEquals(1, pGood.nextOffset, "nextOffset");

            // Cut-off payload missing END=1 must be flagged incomplete (never silently treated as success!)
            String cutOff = "TOTAL=1001 OFFSET=0 LIMIT=50\n"
                    + "JOB|tcq_1_aaaa||SUCCEEDED|completed|" + inB64 + "||hevc|8M|1080p|1|100|0|12|3.0x|37000|\n"
                    + "TRUNCATED=1\n";
            JobPage pCut = TranscodeSummary.parseJobList(cutOff);
            TestRunner.assertFalse(pCut.complete, "missingEndMarkedIncomplete");
            TestRunner.assertFalse(TranscodeSummary.parseJobList("").complete, "emptyPayloadIncomplete");

            // B02: Cut-off BEFORE TRUNCATED= marker must also be flagged incomplete
            String cutBeforeMarker = "TOTAL=1001 OFFSET=0 LIMIT=50\n"
                    + "JOB|tcq_1_aaaa||SUCCEEDED|completed|" + inB64 + "||hevc|8M|1080p|1|100|0|12|3.0x|37000|\n";
            TestRunner.assertFalse(TranscodeSummary.parseJobList(cutBeforeMarker).complete, "cutBeforeTruncatedIncomplete");

            // Deterministic request signature for persisted client request ID
            String sig1 = TranscodeSummary.buildRequestSignature(List.of("a.mp4", "b.mp4"), "hevc", "8M", "1080p", false);
            String sig2 = TranscodeSummary.buildRequestSignature(List.of("a.mp4", "b.mp4"), "hevc", "8M", "1080p", false);
            String sig3 = TranscodeSummary.buildRequestSignature(List.of("a.mp4", "b.mp4"), "h264", "8M", "1080p", false);
            TestRunner.assertEquals(sig1, sig2, "sameRequestSig");
            TestRunner.assertFalse(sig1.equals(sig3), "differentCodecSig");

            I18n.set(I18n.Lang.ZH);
            TestRunner.assertTrue(TranscodeSummary.reasonLabel("publish_conflict").contains("冲突"), "publishConflictLabel");
            TestRunner.assertTrue(TranscodeSummary.reasonLabel("input_changed").contains("变化"), "inputChangedLabel");
            TestRunner.assertTrue(TranscodeSummary.reasonLabel("duration_mismatch_100_vs_5000").contains("时长"), "durMismatchLabel");
            TestRunner.assertTrue(TranscodeSummary.reasonLabel("tail_decode_failed").contains("解码"), "tailDecodeLabel");
        });
    }
}
