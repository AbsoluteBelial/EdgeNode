package com.op12.workstation.domain;

import java.util.Arrays;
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

    private static final Pattern P_HTML_URL = Pattern.compile("^https://github\\.com/[^\"]+/releases/tag/[^\"]+$");
    private static final Pattern P_APK_URL = Pattern.compile("^https://[^\"]+\\.apk$");
    private static final Pattern P_DIGEST = Pattern.compile("^sha256:([0-9a-fA-F]{64})$");

    private static final int STATE_FIRST_OR_END = 0;
    private static final int STATE_COMMA_OR_END = 1;
    private static final int STATE_AFTER_COMMA = 2;

    private static final byte SKIP_OBJ_FIRST = 1;
    private static final byte SKIP_OBJ_AFTER_VAL = 2;
    private static final byte SKIP_OBJ_AFTER_COMMA = 3;
    private static final byte SKIP_ARR_FIRST = 4;
    private static final byte SKIP_ARR_AFTER_VAL = 5;
    private static final byte SKIP_ARR_AFTER_COMMA = 6;

    private ReleaseChecker() {}

    public static ReleaseInfo parseLatestRelease(String json, String currentVersion) {
        if (json == null || json.isEmpty()) {
            return new ReleaseInfo("", RELEASES_PAGE, "", "", "", false);
        }
        RootScan scan = scanRoot(json, null);
        if (!scan.valid) {
            return new ReleaseInfo("", RELEASES_PAGE, "", "", "", false);
        }
        String html = P_HTML_URL.matcher(scan.htmlUrl).matches() ? scan.htmlUrl : "";
        String firstLine = extractSummary(scan.body);
        boolean newer = isNewer(scan.tagName, currentVersion);
        return new ReleaseInfo(scan.tagName, html, scan.firstApkUrl, scan.firstApkSha256, firstLine, newer);
    }

    // Only pair fields from one direct element of the root "assets" array. Ignore nested objects (e.g. uploader) and string literals.
    public static String digestForAsset(String json, String url) {
        if (json == null || json.isEmpty() || url == null || url.isEmpty()) return "";
        RootScan scan = scanRoot(json, url);
        return scan.valid ? scan.matchedAssetSha256 : "";
    }

    private static final class RootScan {
        boolean valid = false;
        String tagName = "";
        String htmlUrl = "";
        String body = "";
        String firstApkUrl = "";
        String firstApkSha256 = "";
        String matchedAssetSha256 = "";
        boolean matchedAssetFound = false;
    }

    private static RootScan scanRoot(String json, String targetAssetUrl) {
        RootScan result = new RootScan();
        int n = json.length();
        int i = skipWs(json, 0);
        if (i >= n || json.charAt(i) != '{') return result;
        i++;

        StringBuilder keyBuf = new StringBuilder();
        StringBuilder valBuf = new StringBuilder();
        int state = STATE_FIRST_OR_END;
        boolean closed = false;

        while (i < n) {
            i = skipWs(json, i);
            if (i >= n) return result;
            char c = json.charAt(i);
            if (c == '}') {
                if (state == STATE_AFTER_COMMA) return result;
                i++;
                closed = true;
                break;
            }
            if (state == STATE_COMMA_OR_END) {
                if (c != ',') return result;
                i++;
                state = STATE_AFTER_COMMA;
                continue;
            }
            if (c != '"') return result;

            keyBuf.setLength(0);
            i = readJsonString(json, i, keyBuf);
            if (i < 0) return result;
            String key = keyBuf.toString();

            i = skipWs(json, i);
            if (i >= n || json.charAt(i) != ':') return result;
            i = skipWs(json, i + 1);
            if (i >= n) return result;

            char valStart = json.charAt(i);
            if (targetAssetUrl == null && ("tag_name".equals(key) || "html_url".equals(key) || "body".equals(key))) {
                if (valStart == '"') {
                    valBuf.setLength(0);
                    i = readJsonString(json, i, valBuf);
                    if (i < 0) return result;
                    String val = valBuf.toString();
                    if ("tag_name".equals(key)) result.tagName = val;
                    else if ("html_url".equals(key)) result.htmlUrl = val;
                    else result.body = val;
                } else {
                    i = skipJsonValue(json, i);
                }
            } else if ("assets".equals(key) && valStart == '[') {
                i = scanAssetsArray(json, i, targetAssetUrl, result, keyBuf, valBuf);
            } else {
                i = skipJsonValue(json, i);
            }
            if (i < 0) return result;
            state = STATE_COMMA_OR_END;
        }

        if (!closed) return result;
        if (skipWs(json, i) != n) return result;
        result.valid = true;
        return result;
    }

    private static int scanAssetsArray(String json, int arrayStart, String targetAssetUrl,
                                       RootScan result, StringBuilder keyBuf, StringBuilder valBuf) {
        int n = json.length();
        int i = arrayStart + 1;
        int state = STATE_FIRST_OR_END;
        while (i < n) {
            i = skipWs(json, i);
            if (i >= n) return -1;
            char c = json.charAt(i);
            if (c == ']') {
                return state == STATE_AFTER_COMMA ? -1 : i + 1;
            }
            if (state == STATE_COMMA_OR_END) {
                if (c != ',') return -1;
                i++;
                state = STATE_AFTER_COMMA;
                continue;
            }
            if (c == '{') {
                i = scanAssetObject(json, i, targetAssetUrl, result, keyBuf, valBuf);
            } else {
                i = skipJsonValue(json, i);
            }
            if (i < 0) return -1;
            state = STATE_COMMA_OR_END;
        }
        return -1;
    }

    private static int scanAssetObject(String json, int objStart, String targetAssetUrl,
                                       RootScan result, StringBuilder keyBuf, StringBuilder valBuf) {
        int n = json.length();
        int i = objStart + 1;
        String assetUrl = "";
        String assetSha = "";
        int state = STATE_FIRST_OR_END;
        boolean closed = false;

        while (i < n) {
            i = skipWs(json, i);
            if (i >= n) return -1;
            char c = json.charAt(i);
            if (c == '}') {
                if (state == STATE_AFTER_COMMA) return -1;
                i++;
                closed = true;
                break;
            }
            if (state == STATE_COMMA_OR_END) {
                if (c != ',') return -1;
                i++;
                state = STATE_AFTER_COMMA;
                continue;
            }
            if (c != '"') return -1;

            keyBuf.setLength(0);
            i = readJsonString(json, i, keyBuf);
            if (i < 0) return -1;
            String key = keyBuf.toString();

            i = skipWs(json, i);
            if (i >= n || json.charAt(i) != ':') return -1;
            i = skipWs(json, i + 1);
            if (i >= n) return -1;

            char valStart = json.charAt(i);
            if (("browser_download_url".equals(key) || "digest".equals(key)) && valStart == '"') {
                valBuf.setLength(0);
                i = readJsonString(json, i, valBuf);
                if (i < 0) return -1;
                String val = valBuf.toString();
                if ("browser_download_url".equals(key)) {
                    assetUrl = val;
                } else {
                    Matcher dm = P_DIGEST.matcher(val);
                    if (dm.matches()) assetSha = dm.group(1);
                }
            } else {
                i = skipJsonValue(json, i);
                if (i < 0) return -1;
            }
            state = STATE_COMMA_OR_END;
        }

        if (!closed) return -1;
        if (targetAssetUrl != null) {
            if (!result.matchedAssetFound && targetAssetUrl.equals(assetUrl)) {
                result.matchedAssetSha256 = assetSha;
                result.matchedAssetFound = true;
            }
        } else if (result.firstApkUrl.isEmpty() && P_APK_URL.matcher(assetUrl).matches()) {
            result.firstApkUrl = assetUrl;
            result.firstApkSha256 = assetSha;
        }
        return i;
    }

    private static int skipWs(String s, int i) {
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') i++;
            else break;
        }
        return i;
    }

    private static int readJsonString(String s, int quoteIdx, StringBuilder out) {
        int n = s.length();
        if (quoteIdx < 0 || quoteIdx >= n || s.charAt(quoteIdx) != '"') return -1;
        int i = quoteIdx + 1;
        while (i < n) {
            char c = s.charAt(i++);
            if (c == '"') return i;
            if (c == '\\') {
                if (i >= n) return -1;
                char esc = s.charAt(i++);
                if (out != null) {
                    switch (esc) {
                        case '"':
                        case '\\':
                        case '/':
                            out.append(esc);
                            break;
                        case 'b':
                            out.append('\b');
                            break;
                        case 'f':
                            out.append('\f');
                            break;
                        case 'n':
                            out.append('\n');
                            break;
                        case 'r':
                            out.append('\r');
                            break;
                        case 't':
                            out.append('\t');
                            break;
                        case 'u':
                            if (i + 4 > n) return -1;
                            try {
                                out.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            } catch (NumberFormatException e) {
                                return -1;
                            }
                            i += 4;
                            break;
                        default:
                            out.append(esc);
                            break;
                    }
                } else if (esc == 'u') {
                    if (i + 4 > n) return -1;
                    i += 4;
                }
            } else if (out != null) {
                out.append(c);
            }
        }
        return -1;
    }

    private static int skipJsonValue(String s, int start) {
        int n = s.length();
        if (start < 0 || start >= n) return -1;
        char first = s.charAt(start);
        if (first == '"') return readJsonString(s, start, null);
        if (first != '{' && first != '[') return skipJsonPrimitive(s, start);

        byte[] stack = new byte[32];
        int sp = 0;
        stack[sp++] = first == '{' ? SKIP_OBJ_FIRST : SKIP_ARR_FIRST;
        int i = start + 1;

        while (i < n && sp > 0) {
            i = skipWs(s, i);
            if (i >= n) return -1;
            byte top = stack[sp - 1];
            char c = s.charAt(i);

            if (top == SKIP_OBJ_FIRST || top == SKIP_OBJ_AFTER_COMMA) {
                if (c == '}') {
                    if (top == SKIP_OBJ_AFTER_COMMA) return -1;
                    sp--;
                    i++;
                    continue;
                }
                if (c != '"') return -1;
                i = readJsonString(s, i, null);
                if (i < 0) return -1;
                i = skipWs(s, i);
                if (i >= n || s.charAt(i) != ':') return -1;
                i = skipWs(s, i + 1);
                if (i >= n) return -1;
                stack[sp - 1] = SKIP_OBJ_AFTER_VAL;
                char vc = s.charAt(i);
                if (vc == '"') {
                    i = readJsonString(s, i, null);
                } else if (vc == '{' || vc == '[') {
                    if (sp >= stack.length) {
                        if (sp >= 512) return -1;
                        stack = Arrays.copyOf(stack, stack.length * 2);
                    }
                    stack[sp++] = vc == '{' ? SKIP_OBJ_FIRST : SKIP_ARR_FIRST;
                    i++;
                } else {
                    i = skipJsonPrimitive(s, i);
                }
                if (i < 0) return -1;
            } else if (top == SKIP_OBJ_AFTER_VAL) {
                if (c == '}') {
                    sp--;
                    i++;
                } else if (c == ',') {
                    stack[sp - 1] = SKIP_OBJ_AFTER_COMMA;
                    i++;
                } else {
                    return -1;
                }
            } else if (top == SKIP_ARR_FIRST || top == SKIP_ARR_AFTER_COMMA) {
                if (c == ']') {
                    if (top == SKIP_ARR_AFTER_COMMA) return -1;
                    sp--;
                    i++;
                    continue;
                }
                stack[sp - 1] = SKIP_ARR_AFTER_VAL;
                if (c == '"') {
                    i = readJsonString(s, i, null);
                } else if (c == '{' || c == '[') {
                    if (sp >= stack.length) {
                        if (sp >= 512) return -1;
                        stack = Arrays.copyOf(stack, stack.length * 2);
                    }
                    stack[sp++] = c == '{' ? SKIP_OBJ_FIRST : SKIP_ARR_FIRST;
                    i++;
                } else {
                    i = skipJsonPrimitive(s, i);
                }
                if (i < 0) return -1;
            } else {
                if (c == ']') {
                    sp--;
                    i++;
                } else if (c == ',') {
                    stack[sp - 1] = SKIP_ARR_AFTER_COMMA;
                    i++;
                } else {
                    return -1;
                }
            }
        }
        return sp == 0 ? i : -1;
    }

    private static int skipJsonPrimitive(String s, int start) {
        int n = s.length();
        if (start >= n) return -1;
        if (s.startsWith("true", start)) return endsPrimitive(s, start + 4) ? start + 4 : -1;
        if (s.startsWith("false", start)) return endsPrimitive(s, start + 5) ? start + 5 : -1;
        if (s.startsWith("null", start)) return endsPrimitive(s, start + 4) ? start + 4 : -1;

        int i = start;
        if (s.charAt(i) == '-') i++;
        if (i >= n) return -1;
        if (s.charAt(i) == '0') {
            i++;
        } else if (s.charAt(i) >= '1' && s.charAt(i) <= '9') {
            while (i < n && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
        } else {
            return -1;
        }
        if (i < n && s.charAt(i) == '.') {
            i++;
            if (i >= n || s.charAt(i) < '0' || s.charAt(i) > '9') return -1;
            while (i < n && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
        }
        if (i < n && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            i++;
            if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
            if (i >= n || s.charAt(i) < '0' || s.charAt(i) > '9') return -1;
            while (i < n && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
        }
        return endsPrimitive(s, i) ? i : -1;
    }

    private static boolean endsPrimitive(String s, int idx) {
        if (idx >= s.length()) return true;
        char c = s.charAt(idx);
        return c == ',' || c == '}' || c == ']' || c == ' ' || c == '\t' || c == '\r' || c == '\n';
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
        int cut = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '-' || c == '+') {
                cut = i;
                break;
            }
        }
        if (cut >= 0) s = s.substring(0, cut);
        String[] parts = s.split("\\.");
        for (int i = 0; i < Math.min(3, parts.length); i++) {
            try {
                out[i] = Integer.parseInt(parts[i].trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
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
