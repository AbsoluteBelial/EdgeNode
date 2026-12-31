package com.op12.workstation.domain;

import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure JDK privacy redactor for logs, diagnostics, alerts, and clipboard output.
 * Strips personal host paths, device identifiers, non-loopback IPs, and credentials
 * while preserving loopback endpoints (127.0.0.1, ::1), 0.0.0.0, and version numbers.
 */
public final class PrivacyRedactor {
    private static final String REDACTED = "[redacted]";
    private static final String REDACTED_IP = "[redacted-ip]";
    private static final String REDACTED_MAC = "[redacted-mac]";
    private static final String REDACTED_ID = "[redacted-id]";
    private static final String REDACTED_UUID = "[redacted-uuid]";
    private static final String REDACTED_EMAIL = "[redacted-email]";
    private static final String REDACTED_PRIVATE_KEY = "[redacted-private-key]";

    private static final Pattern PEM_BLOCK = Pattern.compile(
            "-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----");
    private static final Pattern PEM_HEADER = Pattern.compile(
            "-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----");
    private static final Pattern SSH_KEY = Pattern.compile(
            "(?i)(?<![A-Za-z0-9_-])(ssh-ed25519|ssh-rsa|ecdsa-sha2-nistp256|ecdsa-sha2-nistp384|ecdsa-sha2-nistp521|ssh-dss)\\s+(?!\\[redacted)[A-Za-z0-9+/=]{16,}(?:\\s+[^\\s\\r\\n]+)?");

    private static final Pattern SENSITIVE_KV = Pattern.compile(
            "(?i)(?<![A-Za-z0-9_])(SERIAL|MODEL|HW_MODEL|ST_ID|TS_IP|NCM0|BOOT_ID|HOST|HOSTNAME)=(\"[^\"\\r\\n]*\"|'[^'\\r\\n]*'|(?:(?!\\s+[A-Za-z0-9_]+=)[^\\r\\n,;|\\]\\)}])+)");
    private static final Pattern BEARER_TOKEN = Pattern.compile(
            "(?i)(?<![A-Za-z0-9])Bearer\\s+(?!\\[redacted)[A-Za-z0-9._~+/-]+=*");
    private static final Pattern CREDENTIAL_KV = Pattern.compile(
            "(?i)(?<![A-Za-z0-9_])(token|access_token|auth_token|password|passwd|api_key|apikey|secret)=(\"[^\"\\r\\n]*\"|'[^'\\r\\n]*'|[^\\s,;|\\]\\)}]+)");

    private static final Pattern USER_HOME_UNIX = Pattern.compile(
            "(?<![A-Za-z0-9_.-])(/home/)([^/\\s\\r\\n\"':;,\\])}<>]+)");
    private static final Pattern USER_HOME_WIN = Pattern.compile(
            "([A-Za-z]:[/\\\\][Uu]sers[/\\\\])([^/\\\\\\s\\r\\n\"':;,\\])}<>]+)");

    private static final Pattern EMAIL = Pattern.compile(
            "(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{1,16}(?![A-Za-z0-9.-])");

    private static final Pattern MAC_ADDR = Pattern.compile(
            "(?<![0-9A-Fa-f:-])(?:(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}|(?:[0-9A-Fa-f]{2}-){5}[0-9A-Fa-f]{2})(?![0-9A-Fa-f:-])");
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "(?<![0-9A-Fa-f-])[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}(?![0-9A-Fa-f-])");

    private static final Pattern SYNCTHING_HYPHEN_ID = Pattern.compile(
            "(?<![A-Z0-9-])[A-Z2-7]{7}(?:-[A-Z2-7]{7}){6,7}(?![A-Z0-9-])");
    private static final Pattern SYNCTHING_COMPACT_ID = Pattern.compile(
            "(?<![A-Za-z0-9_])[A-Z2-7]{52,56}(?![A-Za-z0-9_])");

    private static final String IPV4_OCTET = "(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";
    private static final String IPV4_CORE = IPV4_OCTET + "(?:\\." + IPV4_OCTET + "){3}";
    private static final Pattern STRICT_IPV4 = Pattern.compile("^(" + IPV4_CORE + ")$");
    private static final Pattern IPV4 = Pattern.compile(
            "(?<![A-Za-z0-9.])(" + IPV4_CORE + ")(?![A-Za-z0-9.])");

    private static final Pattern IPV6 = Pattern.compile(
            "(?<![A-Za-z0-9:])((?:"
                    + "(?:[0-9A-Fa-f]{1,4}:){7}[0-9A-Fa-f]{1,4}"
                    + "|(?:[0-9A-Fa-f]{1,4}:){1,7}:(?:" + IPV4_CORE + "|[0-9A-Fa-f]{1,4}(?::[0-9A-Fa-f]{1,4}){0,5})?"
                    + "|::(?:" + IPV4_CORE + "|(?:[0-9A-Fa-f]{1,4}:){0,6}(?:[0-9A-Fa-f]{1,4}|" + IPV4_CORE + "))"
                    + ")(?:%[A-Za-z0-9_.-]+)?)(?![A-Za-z0-9:])");

    private PrivacyRedactor() {}

    public static String redactText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String out = PEM_BLOCK.matcher(raw).replaceAll(REDACTED_PRIVATE_KEY);
        out = PEM_HEADER.matcher(out).replaceAll(REDACTED_PRIVATE_KEY);
        out = replaceEach(SSH_KEY, out, m -> m.group(1) + " [redacted-key]");
        out = replaceEach(SENSITIVE_KV, out, m -> {
            String key = m.group(1);
            String val = m.group(2).trim();
            if (val.isEmpty() || val.startsWith("[redacted")) {
                return m.group(0);
            }
            return key + "=" + REDACTED;
        });
        out = BEARER_TOKEN.matcher(out).replaceAll("Bearer " + REDACTED);
        out = replaceEach(CREDENTIAL_KV, out, m -> {
            String key = m.group(1);
            String val = m.group(2).trim();
            if (val.isEmpty() || val.startsWith("[redacted")) {
                return m.group(0);
            }
            return key + "=" + REDACTED;
        });
        out = replaceEach(USER_HOME_UNIX, out, m -> m.group(1) + "<user>");
        out = replaceEach(USER_HOME_WIN, out, m -> m.group(1) + "<user>");
        out = EMAIL.matcher(out).replaceAll(REDACTED_EMAIL);
        out = MAC_ADDR.matcher(out).replaceAll(REDACTED_MAC);
        out = UUID_PATTERN.matcher(out).replaceAll(REDACTED_UUID);
        out = SYNCTHING_HYPHEN_ID.matcher(out).replaceAll(REDACTED_ID);
        out = SYNCTHING_COMPACT_ID.matcher(out).replaceAll(REDACTED_ID);
        out = replaceEach(IPV6, out, m -> {
            String candidate = m.group(1);
            if (!isActualIpv6(candidate) || isLoopbackIpv6(candidate)) {
                return candidate;
            }
            return REDACTED_IP;
        });
        out = replaceEach(IPV4, out, m -> {
            String ip = m.group(1);
            if ("127.0.0.1".equals(ip) || "0.0.0.0".equals(ip)) {
                return ip;
            }
            return REDACTED_IP;
        });
        return out;
    }

    public static String redactClipboard(String raw) {
        return redactText(raw).trim();
    }

    public static String maskIp(String ip) {
        if (ip == null) {
            return "";
        }
        String trimmed = ip.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if ("127.0.0.1".equals(trimmed)) {
            return "127.0.0.1";
        }
        if (!STRICT_IPV4.matcher(trimmed).matches()) {
            return "";
        }
        int lastDot = trimmed.lastIndexOf('.');
        return "***.***.***." + trimmed.substring(lastDot + 1);
    }

    public static String maskDeviceId(String id) {
        return maskDeviceId(id, false);
    }

    public static String maskDeviceId(String id, boolean fullMask) {
        if (id == null) {
            return "";
        }
        String trimmed = id.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (fullMask || trimmed.length() < 8) {
            return REDACTED_ID;
        }
        return trimmed.substring(0, 4) + "\u2026" + trimmed.substring(trimmed.length() - 4);
    }

    public static boolean containsSensitiveInfo(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        if (PEM_HEADER.matcher(text).find()
                || SSH_KEY.matcher(text).find()
                || BEARER_TOKEN.matcher(text).find()
                || EMAIL.matcher(text).find()
                || MAC_ADDR.matcher(text).find()
                || UUID_PATTERN.matcher(text).find()
                || SYNCTHING_HYPHEN_ID.matcher(text).find()
                || SYNCTHING_COMPACT_ID.matcher(text).find()
                || USER_HOME_UNIX.matcher(text).find()
                || USER_HOME_WIN.matcher(text).find()) {
            return true;
        }
        if (hasUnredactedValue(SENSITIVE_KV, text) || hasUnredactedValue(CREDENTIAL_KV, text)) {
            return true;
        }
        Matcher ipv6Matcher = IPV6.matcher(text);
        while (ipv6Matcher.find()) {
            String candidate = ipv6Matcher.group(1);
            if (isActualIpv6(candidate) && !isLoopbackIpv6(candidate)) {
                return true;
            }
        }
        Matcher ipv4Matcher = IPV4.matcher(text);
        while (ipv4Matcher.find()) {
            String ip = ipv4Matcher.group(1);
            if (!"127.0.0.1".equals(ip) && !"0.0.0.0".equals(ip)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasUnredactedValue(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            String val = m.group(2).trim();
            if (!val.isEmpty() && !val.startsWith("[redacted")) {
                return true;
            }
        }
        return false;
    }

    private static String replaceEach(Pattern pattern, String input, Function<Matcher, String> replacer) {
        Matcher m = pattern.matcher(input);
        StringBuilder sb = new StringBuilder(input.length());
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(replacer.apply(m)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static boolean isActualIpv6(String raw) {
        String core = stripZone(raw);
        if ("::".equals(core)) {
            return false;
        }
        int colons = 0;
        boolean hasDigit = false;
        for (int i = 0; i < core.length(); i++) {
            char c = core.charAt(i);
            if (c == ':') {
                colons++;
            } else if (c >= '0' && c <= '9') {
                hasDigit = true;
            }
        }
        return colons >= 3 || hasDigit;
    }

    private static boolean isLoopbackIpv6(String raw) {
        String core = stripZone(raw);
        return "::1".equals(core)
                || "0:0:0:0:0:0:0:1".equals(core)
                || "0000:0000:0000:0000:0000:0000:0000:0001".equals(core);
    }

    private static String stripZone(String raw) {
        int pct = raw.indexOf('%');
        return pct >= 0 ? raw.substring(0, pct) : raw;
    }
}
