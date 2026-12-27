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

    private static volatile StackMode detected = StackMode.LEGACY_OP12;

    private RuntimeLocator() {}

    public static StackMode getDetected() {
        return detected;
    }

    public static void setDetected(StackMode mode) {
        detected = mode == null ? StackMode.NONE : mode;
    }

    public static String ctlBin() {
        return switch (detected) {
            case EDGENODE -> EDGENODE_CTL;
            case SHIZUKU_SHELL -> SHIZUKU_CTL;
            default -> LEGACY_CTL;
        };
    }

    public static String debianBin() {
        return detected == StackMode.EDGENODE ? EDGENODE_DEBIAN : LEGACY_DEBIAN;
    }

    public static String probeBin() {
        return switch (detected) {
            case EDGENODE -> EDGENODE_PROBE;
            case SHIZUKU_SHELL -> SHIZUKU_PROBE;
            default -> LEGACY_PROBE;
        };
    }

    public static String autoLogPath() {
        return detected == StackMode.EDGENODE
                ? (EDGENODE_ROOT + "/log/auto.log")
                : "/data/adb/ap/log/op12_auto.log";
    }

    public static String guardLogPath() {
        return switch (detected) {
            case EDGENODE -> EDGENODE_ROOT + "/log/guard.log";
            case SHIZUKU_SHELL -> SHIZUKU_ROOT + "/log/guard.log";
            default -> "/data/adb/oplus_charge_guard/guard.log";
        };
    }

    public static String syncthingLogPath() {
        return switch (detected) {
            case EDGENODE -> EDGENODE_ROOT + "/log/syncthing.log";
            case SHIZUKU_SHELL -> SHIZUKU_ROOT + "/log/syncthing.log";
            default -> "/data/data/com.termux/files/home/workstation/logs/syncthing.log";
        };
    }
}
