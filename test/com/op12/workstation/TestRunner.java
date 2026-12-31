package com.op12.workstation;

import java.util.ArrayList;
import java.util.List;

public final class TestRunner {
    private static int passed = 0;
    private static final List<String> failures = new ArrayList<>();

    public static void run(String name, Runnable test) {
        try {
            test.run();
            passed++;
            System.out.println("  [PASS] " + name);
        } catch (Throwable t) {
            String detail = t.getClass().getSimpleName() + (t.getMessage() != null ? ": " + t.getMessage() : "");
            failures.add(name + " -> " + detail);
            System.out.println("  [FAIL] " + name + " -> " + detail);
        }
    }

    public static void assertEquals(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but got <" + actual + ">");
        }
    }

    public static void assertTrue(boolean cond, String label) {
        if (!cond) {
            throw new AssertionError(label + ": expected true");
        }
    }

    public static void assertFalse(boolean cond, String label) {
        if (cond) {
            throw new AssertionError(label + ": expected false");
        }
    }

    public static void assertClose(double expected, double actual, double delta, String label) {
        // Negated <= rejects NaN and negative delta, whereas (abs > delta) silently passes NaN.
        if (!(delta >= 0.0 && Math.abs(expected - actual) <= delta)) {
            throw new AssertionError(label + ": expected <" + expected + "> +/- " + delta + " but got <" + actual + ">");
        }
    }

    public static void main(String[] args) {
        System.out.println("=== EdgeNode Console Unit Tests ===");
        TelemetryParserTest.registerAll();
        PrivacyRedactorTest.registerAll();
        AlertEvaluatorTest.registerAll();
        ServiceCatalogMapperTest.registerAll();
        ServiceGuideCatalogTest.registerAll();
        BootstrapPlanTest.registerAll();
        WatchdogStatusTest.registerAll();
        TranscodeSummaryTest.registerAll();
        DebianStatusTest.registerAll();
        DebianTaskSummaryTest.registerAll();
        NotesAccessTest.registerAll();
        EnduranceSummaryTest.registerAll();
        ServiceReadinessTest.registerAll();
        ServiceFilterTest.registerAll();
        DetailSectionPlannerTest.registerAll();
        System.out.println("Summary: " + passed + " passed, " + failures.size() + " failed.");
        if (!failures.isEmpty()) {
            System.exit(1);
        }
    }
}
