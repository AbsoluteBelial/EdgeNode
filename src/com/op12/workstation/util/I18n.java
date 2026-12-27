package com.op12.workstation.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class I18n {
    public enum Lang {
        ZH("zh", "中文"),
        EN("en", "EN");

        public final String code;
        public final String shortLabel;

        Lang(String code, String shortLabel) {
            this.code = code;
            this.shortLabel = shortLabel;
        }

        public static Lang fromCode(String code) {
            return "en".equalsIgnoreCase(code) ? EN : ZH;
        }
    }

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static volatile Lang current = Lang.ZH;

    private I18n() {}

    public static Lang get() {
        return current;
    }

    public static boolean isZh() {
        return current == Lang.ZH;
    }

    public static void set(Lang lang) {
        current = lang == null ? Lang.ZH : lang;
    }

    public static Lang toggle() {
        current = current == Lang.ZH ? Lang.EN : Lang.ZH;
        return current;
    }

    public static String t(String zh, String en) {
        return current == Lang.ZH ? zh : en;
    }

    public static String perfMode(String mode) {
        if ("workstation".equalsIgnoreCase(mode)) {
            return t("性能站", "Workstation");
        }
        if ("powersave".equalsIgnoreCase(mode)) {
            return t("节能", "Powersave");
        }
        return t("均衡", "Balanced");
    }

    public static String formatTime(long epochMs) {
        return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(TIME_FMT);
    }
}
