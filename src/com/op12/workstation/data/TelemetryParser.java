package com.op12.workstation.data;

import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.DeviceMetrics;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TelemetryParser {
    private TelemetryParser() {}

    /**
     * Pure-Java sanitizer for telemetry payloads arriving over unauthenticated loopback.
     * Strips untrusted identity fields (MODEL, SERIAL, TS_IP, ST_ID, NCM0 raw IP), converts legacy
     * TS_IP/NCM0 presence to boolean connectivity flags, and re-injects verified private identity
     * only when privileged authorization and stack match are confirmed.
     */
    public static String sanitizeTelemetryPayload(
            String raw, boolean privilegedAuthorized, String privSyncId, String privTsIp) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length() + 64);
        boolean sawTsUp = false;
        boolean legacyTsPresent = false;
        boolean sawNcmUp = false;
        boolean legacyNcmPresent = false;
        for (String line : raw.split("\\r?\\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String k = line.substring(0, eq).trim();
            String v = line.substring(eq + 1).trim();
            switch (k) {
                case "MODEL", "SERIAL", "ST_ID" -> {
                    // Never accept raw hardware identity or node ID from loopback payload.
                }
                case "TS_IP" -> {
                    if (!ServiceActionPolicy.normalizeIpv4(v).isEmpty()) {
                        legacyTsPresent = true;
                    }
                }
                case "TS_UP" -> {
                    sawTsUp = true;
                    out.append("TS_UP=").append("1".equals(v) ? "1" : "0").append('\n');
                }
                case "NCM0" -> {
                    if (!v.isEmpty()) {
                        legacyNcmPresent = true;
                    }
                }
                case "NCM0_UP" -> {
                    sawNcmUp = true;
                    out.append("NCM0_UP=").append("1".equals(v) ? "1" : "0").append('\n');
                }
                default -> out.append(line).append('\n');
            }
        }
        if (!sawTsUp && legacyTsPresent) {
            out.append("TS_UP=1\n");
        }
        if (!sawNcmUp && legacyNcmPresent) {
            out.append("NCM0_UP=1\n");
        }
        if (privilegedAuthorized) {
            String safeId = privSyncId == null ? "" : privSyncId.trim();
            if (safeId.matches("[A-Z2-7]{7}(-[A-Z2-7]{7}){7}")) {
                out.append("ST_ID=").append(safeId).append('\n');
            }
            String safeIp = ServiceActionPolicy.normalizeIpv4(privTsIp);
            if (!safeIp.isEmpty()) {
                out.append("TS_IP=").append(safeIp).append('\n');
            }
        }
        return out.toString();
    }

    public static TelemetrySnapshot parse(String rawPayload, String transport, long timestampMs) {
        Map<String, String> kv = parseKeyValues(rawPayload);
        DeviceMetrics metrics = new DeviceMetrics(kv);
        Map<String, Long> mem = parseMemInfo(kv.get("MEM_INFO"));
        String[] ufs = splitTokens(kv.get("UFS_INFO"));

        int ramTotalMb = kbToMb(mem.getOrDefault("MemTotal", 0L));
        int ramAvailMb = kbToMb(mem.getOrDefault("MemAvailable", 0L));
        int swapTotalMb = kbToMb(mem.getOrDefault("SwapTotal", 0L));
        int swapFreeMb = kbToMb(mem.getOrDefault("SwapFree", 0L));

        String usbFunc = kv.getOrDefault("USB_FUNC", "");
        String ncm0 = kv.getOrDefault("NCM0", "");
        String ncm0Up = kv.getOrDefault("NCM0_UP", "");
        // Support both new NCM0_UP=0|1 and legacy NCM0=<ip> without retaining raw interface IPs.
        boolean hasNcm0 = "1".equals(ncm0Up) || !ncm0.isEmpty();
        boolean usbClean = (usbFunc.isEmpty() || "none".equals(usbFunc)) && !hasNcm0;

        String perfMode = kv.getOrDefault("PERF_MODE", "");
        if (perfMode.isEmpty()) {
            perfMode = "daily";
        }
        String tsIp = normalizeTailscaleIp(kv.get("TS_IP"));
        boolean tsConnected = "1".equals(kv.get("TS_UP")) || !tsIp.isEmpty();

        return new TelemetrySnapshot(
                timestampMs,
                transport,
                "",
                "EdgeNode",
                kv.getOrDefault("ANDROID", ""),
                (long) parseDoubleSafe(kv.get("UPTIME"), 0.0),
                usbFunc,
                usbClean,
                tsIp,
                tsConnected,
                metrics.servicesFresh && hasPositivePid(kv.get("D_SSHD")) && (!metrics.v2 || "1".equals(kv.get("SSH_READY"))),
                metrics.servicesFresh && hasPositivePid(kv.get("D_SYNCTHING")) && (!metrics.v2 || "1".equals(kv.get("SYNC_READY"))),
                metrics.servicesFresh && hasPositivePid(kv.get("D_FILESHARE")),
                hasPositivePid(kv.get("D_AUTO")),
                hasPositivePid(kv.get("D_GUARD")),
                kv.getOrDefault("ST_ID", ""),
                perfMode,
                kv.getOrDefault("PERF_LOCK", ""),
                parseLeases(kv.get("PERF_LEASES")),
                "1".equals(kv.get("THROTTLED")),
                parseDoubleSafe(kv.get("P0_MAX"), 0.0) / 1_000_000.0,
                parseDoubleSafe(kv.get("P2_MAX"), 0.0) / 1_000_000.0,
                parseDoubleSafe(kv.get("P5_MAX"), 0.0) / 1_000_000.0,
                parseDoubleSafe(kv.get("P7_MAX"), 0.0) / 1_000_000.0,
                (int) Math.round(parseDoubleSafe(kv.get("GPU_MIN"), 0.0) / 1_000_000.0),
                (int) Math.round(parseDoubleSafe(kv.get("GPU_MAX"), 0.0) / 1_000_000.0),
                (int) Math.round(parseDoubleSafe(kv.get("GPU_CUR"), 0.0) / 1_000_000.0),
                nonEmpty(kv.get("UCLAMP_MIN"), "0.00"),
                "1".equals(kv.get("LAT_SENS")),
                nonEmpty(kv.get("WALT_BOOST"), "0"),
                parseDoubleSafe(kv.get("BATT_TEMP"), 0.0) / 10.0,
                parseDoubleSafe(kv.get("SHELL_TEMP"), 0.0) / 1000.0,
                parseIntSafe(kv.get("BATT_CAP"), 0),
                nonEmpty(kv.get("BATT_STAT"), "Unknown"),
                nonEmpty(kv.get("DEB_VER"), "not installed"),
                "1".equals(kv.get("DEB_MOUNTED")),
                "1".equals(kv.get("DEB_SHM")),
                "1".equals(kv.get("VDISP_ACTIVE")),
                "1".equals(kv.get("FFMPEG_ACTIVE")),
                ramTotalMb,
                Math.max(0, ramTotalMb - ramAvailMb),
                swapTotalMb,
                Math.max(0, swapTotalMb - swapFreeMb),
                ufs.length > 0 ? ufs[0] : "-",
                ufs.length > 1 ? ufs[1] : "-",
                ufs.length > 2 ? ufs[2] : "-",
                ufs.length > 3 ? parsePctSafe(ufs[3]) : 0,
                parseIntSafe(kv.get("OBS_FILES"), 0),
                parseIntSafe(kv.get("MEDIA_IN"), 0),
                parseIntSafe(kv.get("MEDIA_OUT"), 0),
                metrics,
                parseStackMode(kv.get("STACK"))
        );
    }

    private static boolean hasPositivePid(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        if (!trimmed.matches("[1-9][0-9]*")) {
            return false;
        }
        try {
            return Long.parseLong(trimmed) > 0L;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static String normalizeTailscaleIp(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "\u2014".equals(trimmed) || "-".equals(trimmed)) {
            return "";
        }
        return trimmed;
    }

    private static BootstrapPlan.StackMode parseStackMode(String raw) {
        if (raw == null) {
            return BootstrapPlan.StackMode.NONE;
        }
        return switch (raw.trim()) {
            case "LEGACY_OP12" -> BootstrapPlan.StackMode.LEGACY_OP12;
            case "EDGENODE" -> BootstrapPlan.StackMode.EDGENODE;
            case "SHIZUKU_SHELL" -> BootstrapPlan.StackMode.SHIZUKU_SHELL;
            default -> BootstrapPlan.StackMode.NONE;
        };
    }

    private static Map<String, String> parseKeyValues(String raw) {
        Map<String, String> kv = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return kv;
        }
        for (String line : raw.split("\\r?\\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) {
                kv.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
            }
        }
        return kv;
    }

    private static Map<String, Long> parseMemInfo(String memRaw) {
        Map<String, Long> out = new HashMap<>();
        for (String token : splitTokens(memRaw)) {
            int eq = token.indexOf('=');
            if (eq > 0) {
                out.put(token.substring(0, eq), parseLongSafe(token.substring(eq + 1), 0L));
            }
        }
        return out;
    }

    private static List<String> parseLeases(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> leases = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                leases.add(trimmed);
            }
        }
        return leases;
    }

    private static String[] splitTokens(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new String[0];
        }
        return raw.trim().split("\\s+");
    }

    private static int kbToMb(long kb) {
        return (int) Math.round(kb / 1024.0);
    }

    private static String nonEmpty(String val, String fallback) {
        return (val == null || val.isEmpty()) ? fallback : val;
    }

    private static double parseDoubleSafe(String raw, double fallback) {
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        try {
            double v = Double.parseDouble(raw);
            return Double.isFinite(v) ? v : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static long parseLongSafe(String raw, long fallback) {
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static int parseIntSafe(String raw, int fallback) {
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static int parsePctSafe(String raw) {
        if (raw == null) {
            return 0;
        }
        return parseIntSafe(raw.replace("%", "").trim(), 0);
    }
}
