package com.op12.workstation.data;

import com.op12.workstation.domain.BootstrapPlan.StackMode;

public final class RuntimeLocator {
    public static final String EDGENODE_ROOT = "/data/adb/edgenode";
    public static final String EDGENODE_CTL = EDGENODE_ROOT + "/bin/edgenode_ctl";
    public static final String EDGENODE_DEBIAN = EDGENODE_ROOT + "/bin/edgenode_debian";
    public static final String EDGENODE_PROBE = EDGENODE_ROOT + "/bin/edgenode_mon_probe";

    public static final String SHIZUKU_ROOT = "/data/local/tmp/edgenode";
    public static final String SHIZUKU_CTL = SHIZUKU_ROOT + "/bin/edgenode_shell_ctl";
    public static final String SHIZUKU_PROBE = SHIZUKU_ROOT + "/bin/edgenode_shell_probe";

    public static final String LEGACY_CTL = "/data/adb/ap/bin/op12_ws";
    public static final String LEGACY_DEBIAN = "/data/adb/ap/bin/op12_debian";
    public static final String LEGACY_PROBE = "/data/adb/ap/bin/op12_mon_probe";

    private static volatile StackMode detected = StackMode.NONE;

    private RuntimeLocator() {}

    public static StackMode getDetected() {
        return detected;
    }

    public static void setDetected(StackMode mode) {
        detected = mode == null ? StackMode.NONE : mode;
    }

    public static String ctlBin() {
        return ctlBin(detected);
    }

    public static String ctlBin(StackMode stack) {
        if (stack == null) return null;
        return switch (stack) {
            case EDGENODE -> EDGENODE_CTL;
            case SHIZUKU_SHELL -> SHIZUKU_CTL;
            case LEGACY_OP12 -> LEGACY_CTL;
            case NONE -> null;
        };
    }

    public static String debianBin() {
        return debianBin(detected);
    }

    public static String debianBin(StackMode stack) {
        if (stack == null) return null;
        return switch (stack) {
            case EDGENODE -> EDGENODE_DEBIAN;
            case LEGACY_OP12 -> LEGACY_DEBIAN;
            default -> null;
        };
    }

    public static String probeBin() {
        return probeBin(detected);
    }

    public static String probeBin(StackMode stack) {
        if (stack == null) return null;
        return switch (stack) {
            case EDGENODE -> EDGENODE_PROBE;
            case SHIZUKU_SHELL -> SHIZUKU_PROBE;
            case LEGACY_OP12 -> LEGACY_PROBE;
            case NONE -> null;
        };
    }

    public static String autoLogPath() {
        return autoLogPath(detected);
    }

    public static String autoLogPath(StackMode stack) {
        if (stack == null) return null;
        return switch (stack) {
            case EDGENODE -> EDGENODE_ROOT + "/log/auto.log";
            case LEGACY_OP12 -> "/data/adb/ap/log/op12_auto.log";
            default -> null;
        };
    }

    public static String guardLogPath() {
        return guardLogPath(detected);
    }

    public static String guardLogPath(StackMode stack) {
        if (stack == null) return null;
        return switch (stack) {
            case EDGENODE -> EDGENODE_ROOT + "/log/guard.log";
            case SHIZUKU_SHELL -> SHIZUKU_ROOT + "/log/guard.log";
            case LEGACY_OP12 -> "/data/adb/oplus_charge_guard/guard.log";
            case NONE -> null;
        };
    }

    public static String syncthingLogPath() {
        return syncthingLogPath(detected);
    }

    public static String syncthingLogPath(StackMode stack) {
        if (stack == null) return null;
        return switch (stack) {
            case EDGENODE -> EDGENODE_ROOT + "/log/syncthing.log";
            case SHIZUKU_SHELL -> SHIZUKU_ROOT + "/log/syncthing.log";
            case LEGACY_OP12 -> "/data/data/com.termux/files/home/workstation/logs/syncthing.log";
            case NONE -> null;
        };
    }
}
