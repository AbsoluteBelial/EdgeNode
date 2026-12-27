package com.op12.workstation.domain;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure-Java GitHub Releases API parser & SemVer comparator for EdgeNode OTA updates. */
public final class ReleaseChecker {
    public static final String REPO_URL = "https://github.com/AbsoluteBelial/EdgeNode";
    public static final String RELEASES_PAGE = REPO_URL + "/releases";
    public static final String LATEST_API_URL = "https://api.github.com/repos/AbsoluteBelial/EdgeNode/releases/latest";

    public static final class ReleaseInfo {
        public final String tagName;
        public final String htmlUrl;
        public final String apkUrl;
        public final String sha256;
        public final String summary;
        public final boolean updateAvailable;

        public ReleaseInfo(String tagName, String htmlUrl, String apkUrl, String sha256,
                           String summary, boolean updateAvailable) {
            this.tagName = tagName == null ? "" : tagName;
            this.htmlUrl = htmlUrl == null || htmlUrl.isEmpty() ? RELEASES_PAGE : htmlUrl;
            this.apkUrl = apkUrl == null ? "" : apkUrl;
            this.sha256 = sha256 == null ? "" : sha256;
            this.summary = summary == null ? "" : summary;
            this.updateAvailable = updateAvailable;
        }
    }

    private static final Pattern P_TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern P_HTML = Pattern.compile("\"html_url\"\\s*:\\s*\"(https://github\\.com/[^\"]+/releases/tag/[^\"]+)\"");
    private static final Pattern P_APK = Pattern.compile("\"browser_download_url\"\\s*:\\s*\"(https://[^\"]+\\.apk)\"");
    private static final Pattern P_DIGEST = Pattern.compile("\"digest\"\\s*:\\s*\"sha256:([0-9a-fA-F]{64})\"");
    private static final Pattern P_BODY = Pattern.compile("\"body\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private ReleaseChecker() {}

    public static ReleaseInfo parseLatestRelease(String json, String currentVersion) {
        if (json == null || json.isEmpty()) {
            return new ReleaseInfo("", RELEASES_PAGE, "", "", "", false);
        }
        String tag = findGroup(P_TAG, json);
        String html = findGroup(P_HTML, json);
        String apk = findGroup(P_APK, json);
        String sha = findGroup(P_DIGEST, json).toLowerCase();
        String rawBody = findGroup(P_BODY, json)
                .replace("\\r\\n", "\n")
                .replace("\\n", "\n")
                .replace("\\\"", "\"");
        String firstLine = extractSummary(rawBody);
        boolean newer = isNewer(tag, currentVersion);
        return new ReleaseInfo(tag, html, apk, sha, firstLine, newer);
    }

    public static boolean isNewer(String remoteTag, String localVersion) {
        int[] r = parseSemver(remoteTag);
        int[] l = parseSemver(localVersion);
        for (int i = 0; i < 3; i++) {
            if (r[i] != l[i]) return r[i] > l[i];
        }
        return false;
    }

    private static int[] parseSemver(String raw) {
        int[] out = {0, 0, 0};
        if (raw == null) return out;
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int dash = s.indexOf('-');
        if (dash > 0) s = s.substring(0, dash);
        String[] parts = s.split("\\.");
        for (int i = 0; i < Math.min(3, parts.length); i++) {
            try {
                out[i] = Integer.parseInt(parts[i].trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private static String findGroup(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group(1) : "";
    }

    private static String extractSummary(String body) {
        if (body == null || body.isEmpty()) return "";
        for (String line : body.split("\n")) {
            String t = line.trim();
            if (!t.isEmpty() && !t.startsWith("#")) {
                return t.length() > 110 ? t.substring(0, 110) + "..." : t;
            }
        }
        return "";
    }
}
