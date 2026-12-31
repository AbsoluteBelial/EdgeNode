package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.model.EnduranceSummary;
import com.op12.workstation.model.TelemetrySnapshot;

public final class EnduranceSummaryTest {
    private static final String V480_PAYLOAD = TestFixtures.join(
            TestFixtures.OP12_HEADER,
            "UPTIME=7200.0",
            "ENDUR_CAP=1",
            "ENDUR_ACTIVE=1",
            "ENDUR_ELAPSED_SEC=3600",
            "ENDUR_SAMPLES=60",
            "ENDUR_MAX_GAP_SEC=62",
            "ENDUR_REBOOTS=0",
            "ENDUR_ERRORS=0",
            "ENDUR_PEAK_MC=38200",
            "ENDUR_L02_24H=OBSERVING",
            "ENDUR_L03_72H=OBSERVING"
    );

    public static void registerAll() {
        TestRunner.run("EnduranceSummary parses v4.8.0 bounded L02/L03 telemetry and updates snapshot equality", () -> {
            TelemetrySnapshot snap = TelemetryParser.parse(V480_PAYLOAD, "loopback", 3000L);
            EnduranceSummary e = snap.metrics.endurance;
            TestRunner.assertTrue(e.capable && e.active, "endurCapAndActive");
            TestRunner.assertEquals(3600L, e.elapsedSec, "elapsedSec");
            TestRunner.assertEquals(60, e.samples, "samples");
            TestRunner.assertEquals(62, e.maxGapSec, "maxGap");
            TestRunner.assertEquals(38200, e.peakSkinMc, "peakSkinMc");
            TestRunner.assertEquals("OBSERVING", e.l02Status, "l02Observing");
            TestRunner.assertEquals("OBSERVING", e.l03Status, "l03Observing");
            TestRunner.assertTrue(DiagnosticsFormatter.format(snap).contains("Endurance: active=on elapsed=3600s"), "diagEndur");

            TelemetrySnapshot snap2 = TelemetryParser.parse(
                    V480_PAYLOAD.replace("ENDUR_SAMPLES=60", "ENDUR_SAMPLES=61"), "loopback", 3000L);
            TestRunner.assertEquals(61, snap2.metrics.endurance.samples, "enduranceSamplesUpdated");
        });

        TestRunner.run("EnduranceSummary v4.8.2 parses segmented monotonic coverage and downgrades legacy unsegmented PASS", () -> {
            String legacyPass = V480_PAYLOAD
                    .replace("ENDUR_L02_24H=OBSERVING", "ENDUR_L02_24H=PASS_24H")
                    .replace("ENDUR_L03_72H=OBSERVING", "ENDUR_L03_72H=PASS_72H");
            TelemetrySnapshot legSnap = TelemetryParser.parse(legacyPass, "loopback", 3000L);
            TestRunner.assertEquals("LEGACY_UNVERIFIED", legSnap.metrics.endurance.l02Status, "legacyPassDowngraded24h");
            TestRunner.assertEquals("LEGACY_UNVERIFIED", legSnap.metrics.endurance.l03Status, "legacyPassDowngraded72h");

            String segPayload = V480_PAYLOAD + "\nENDUR_SEG_ID=2\nENDUR_SEG_ELAPSED_SEC=86400\nENDUR_BEST_SEG_SEC=86400"
                    + "\nENDUR_SEG_VALID_BUCKETS=1430\nENDUR_SEG_TOTAL_BUCKETS=1440\nENDUR_SEG_COVERAGE_BP=9930"
                    + "\nENDUR_SEG_MAX_GAP_SEC=62\nENDUR_SEG_SVC_ERRORS=0\nENDUR_EVIDENCE_OK=1";
            TelemetrySnapshot segSnap = TelemetryParser.parse(segPayload, "loopback", 3000L);
            EnduranceSummary se = segSnap.metrics.endurance;
            TestRunner.assertEquals(2, se.segId, "segId");
            TestRunner.assertEquals(86400L, se.segElapsedSec, "segElapsed");
            TestRunner.assertEquals(1430, se.segValidBuckets, "segValidBuckets");
            TestRunner.assertEquals(9930, se.segCoverageBp, "segCoverageBp");
            TestRunner.assertTrue(se.evidenceOk, "evidenceOk");
        });
    }
}
