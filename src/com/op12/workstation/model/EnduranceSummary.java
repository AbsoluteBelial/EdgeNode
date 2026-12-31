package com.op12.workstation.model;

import static com.op12.workstation.model.ModelParse.nonNull;
import static com.op12.workstation.model.ModelParse.parseInt;
import static com.op12.workstation.model.ModelParse.parseLong;

import java.util.Map;

public final class EnduranceSummary {
    public static final EnduranceSummary ABSENT = new EnduranceSummary(
            false, false, 0L, 0, 0, 0, 0, 0, "OBSERVING", "OBSERVING",
            0, 0L, 0L, 0, 0, 0, 0, 0, false);

    public final boolean capable;
    public final boolean active;
    public final long elapsedSec;
    public final int samples;
    public final int maxGapSec;
    public final int reboots;
    public final int errors;
    public final int peakSkinMc;
    public final String l02Status;
    public final String l03Status;
    public final int segId;
    public final long segElapsedSec;
    public final long bestSegSec;
    public final int segValidBuckets;
    public final int segTotalBuckets;
    public final int segCoverageBp; // 0..10000 (9900 = 99.00%)
    public final int segMaxGapSec;
    public final int segSvcErrors;
    public final boolean evidenceOk;

    public EnduranceSummary(
            boolean capable,
            boolean active,
            long elapsedSec,
            int samples,
            int maxGapSec,
            int reboots,
            int errors,
            int peakSkinMc,
            String l02Status,
            String l03Status,
            int segId,
            long segElapsedSec,
            long bestSegSec,
            int segValidBuckets,
            int segTotalBuckets,
            int segCoverageBp,
            int segMaxGapSec,
            int segSvcErrors,
            boolean evidenceOk
    ) {
        this.capable = capable;
        this.active = active;
        this.elapsedSec = Math.max(0L, elapsedSec);
        this.samples = Math.max(0, samples);
        this.maxGapSec = Math.max(0, maxGapSec);
        this.reboots = Math.max(0, reboots);
        this.errors = Math.max(0, errors);
        this.peakSkinMc = Math.max(0, peakSkinMc);
        this.l02Status = nonNull(l02Status, "OBSERVING");
        this.l03Status = nonNull(l03Status, "OBSERVING");
        this.segId = Math.max(0, segId);
        this.segElapsedSec = Math.max(0L, segElapsedSec);
        this.bestSegSec = Math.max(0L, bestSegSec);
        this.segValidBuckets = Math.max(0, segValidBuckets);
        this.segTotalBuckets = Math.max(0, segTotalBuckets);
        this.segCoverageBp = Math.max(0, Math.min(10000, segCoverageBp));
        this.segMaxGapSec = Math.max(0, segMaxGapSec);
        this.segSvcErrors = Math.max(0, segSvcErrors);
        this.evidenceOk = evidenceOk;
    }

    public static EnduranceSummary parse(Map<String, String> kv) {
        if (kv == null || kv.isEmpty() || !"1".equals(kv.get("ENDUR_CAP"))) return ABSENT;
        boolean hasSeg = kv.containsKey("ENDUR_SEG_ID");
        String l02 = nonNull(kv.get("ENDUR_L02_24H"), "OBSERVING");
        String l03 = nonNull(kv.get("ENDUR_L03_72H"), "OBSERVING");
        // F08.1: Never trust legacy unsegmented PASS verdicts from pre-v4.8.2 records!
        if (!hasSeg) {
            if ("PASS_24H".equals(l02)) l02 = "LEGACY_UNVERIFIED";
            if ("PASS_72H".equals(l03)) l03 = "LEGACY_UNVERIFIED";
        }
        return new EnduranceSummary(
                true,
                "1".equals(kv.get("ENDUR_ACTIVE")),
                parseLong(kv.get("ENDUR_ELAPSED_SEC"), 0L),
                parseInt(kv.get("ENDUR_SAMPLES"), 0),
                parseInt(kv.get("ENDUR_MAX_GAP_SEC"), 0),
                parseInt(kv.get("ENDUR_REBOOTS"), 0),
                parseInt(kv.get("ENDUR_ERRORS"), 0),
                parseInt(kv.get("ENDUR_PEAK_MC"), 0),
                l02,
                l03,
                parseInt(kv.get("ENDUR_SEG_ID"), 0),
                parseLong(kv.get("ENDUR_SEG_ELAPSED_SEC"), 0L),
                parseLong(kv.get("ENDUR_BEST_SEG_SEC"), 0L),
                parseInt(kv.get("ENDUR_SEG_VALID_BUCKETS"), 0),
                parseInt(kv.get("ENDUR_SEG_TOTAL_BUCKETS"), 0),
                parseInt(kv.get("ENDUR_SEG_COVERAGE_BP"), 0),
                parseInt(kv.get("ENDUR_SEG_MAX_GAP_SEC"), 0),
                parseInt(kv.get("ENDUR_SEG_SVC_ERRORS"), 0),
                "1".equals(kv.get("ENDUR_EVIDENCE_OK"))
        );
    }
}
