package com.op12.workstation.model;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

final class ModelParse {
    private ModelParse() {}

    static String nonNull(String s, String def) {
        return (s == null || s.isEmpty()) ? def : s;
    }

    static int parseInt(String s, int def) {
        if (s == null || s.isEmpty()) return def;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    static long parseLong(String s, long def) {
        if (s == null || s.isEmpty()) return def;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    static String decodeB64(String b64) {
        if (b64 == null || b64.isEmpty()) return "";
        try {
            return new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    static Map<String, String> parseKvLines(String raw) {
        Map<String, String> map = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        for (String line : raw.split("\\r?\\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) map.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
        return map;
    }

    static boolean canCancelState(String state) {
        return "QUEUED".equals(state) || "WAITING".equals(state) || "RUNNING".equals(state);
    }

    static boolean canRetryState(String state) {
        return "FAILED".equals(state) || "CANCELLED".equals(state) || "INTERRUPTED".equals(state);
    }
}
