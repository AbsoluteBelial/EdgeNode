package com.op12.workstation.domain;

import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BootstrapPlan {
    public enum PrivilegeMode {
        NONE("只读模式", "Read-Only"),
        SHIZUKU("Shizuku (ADB 提权)", "Shizuku (ADB Shell)"),
        ROOT("Root 完全控制", "Root Full Control");

        private final String zh;
        private final String en;

        PrivilegeMode(String zh, String en) {
            this.zh = zh;
            this.en = en;
        }

        public String label() {
            return I18n.t(zh, en);
        }

        public boolean hasShell() {
            return this == SHIZUKU || this == ROOT;
        }

        public boolean hasRoot() {
            return this == ROOT;
        }
    }

    public enum StackMode {
        NONE("全新空白环境", "Fresh Device"),
        LEGACY_OP12("专用工作站栈", "Dedicated Workstation Stack"),
        EDGENODE("EdgeNode Root 栈", "EdgeNode Root Stack"),
        SHIZUKU_SHELL("EdgeNode Shizuku 栈", "EdgeNode Shizuku Stack");

        private final String zh;
        private final String en;

        StackMode(String zh, String en) {
            this.zh = zh;
            this.en = en;
        }

        public String label() {
            return I18n.t(zh, en);
        }
    }

    public enum MirrorMode {
        AUTO("自动择优", "Auto"),
        CN_MIRROR("国内镜像", "CN Mirror"),
        GITHUB("官方直连", "Global"),
        LOCAL_OFFLINE("本地离线包", "Local File");

        private final String zh;
        private final String en;

        MirrorMode(String zh, String en) {
            this.zh = zh;
            this.en = en;
        }

        public String label() {
            return I18n.t(zh, en);
        }
    }

    public enum StepStatus {
        PENDING, RUNNING, DONE, SKIPPED, FAILED
    }

    public enum StepId {
        EXTRACT_CORE("释放内置核心脚本与 BusyBox", "Extract Core Scripts & BusyBox"),
        HW_PROBE("硬件探测 / 解除幽灵进程限制", "Hardware Probe / Disable Phantom Killer"),
        STORAGE_INIT("初始化工作站目录与 USB 纯充电锁", "Init Workspace & USB Charge Lock"),
        START_MONITOR("启动本地只读遥测桥接 (:18081)", "Start Loopback Telemetry (:18081)"),
        START_GOVERNANCE("启动温控守护与软件降载保护", "Start Thermal & Profile Guard"),
        INSTALL_SYNCTHING("部署 Syncthing 分布式同步引擎", "Provision Syncthing ARM64"),
        INSTALL_DEBIAN_SSH("部署 Debian 13 ARM64 与 OpenSSH", "Provision Debian 13 & OpenSSH"),
        AUTOSTART_VERIFY("开机自启钩子与端到端健康校验", "Boot Hook & Health Verify");

        private final String zh;
        private final String en;

        StepId(String zh, String en) {
            this.zh = zh;
            this.en = en;
        }

        public String title() {
            return I18n.t(zh, en);
        }
    }

    public static final class DeployOptions {
        public final boolean installSyncthing;
        public final boolean installDebianSsh;
        public final boolean startFileshare;
        public final boolean configureTermuxTranscode;
        public final MirrorMode mirrorMode;
        public final String sshPublicKey;

        public DeployOptions(boolean installSyncthing, boolean installDebianSsh, boolean startFileshare,
                             boolean configureTermuxTranscode, MirrorMode mirrorMode, String sshPublicKey) {
            this.installSyncthing = installSyncthing;
            this.installDebianSsh = installDebianSsh;
            this.startFileshare = startFileshare;
            this.configureTermuxTranscode = configureTermuxTranscode;
            this.mirrorMode = mirrorMode == null ? MirrorMode.AUTO : mirrorMode;
            this.sshPublicKey = sshPublicKey == null ? "" : sshPublicKey.trim();
        }
    }

    public static final class StackProbeResult {
        public final boolean ok;
        public final StackMode stack;

        public StackProbeResult(boolean ok, StackMode stack) {
            this.ok = ok;
            this.stack = stack == null ? StackMode.NONE : stack;
        }
    }

    public static final class PreflightReport {
        public final String abi;
        public final boolean arm64Ok;
        public final String androidVersion;
        public final PrivilegeMode privilegeMode;
        public final boolean shizukuAlive;
        public final String privilegeDetail;
        public final double freeStorageGb;
        public final boolean storageOk;
        public final StackMode stackMode;
        public final boolean stackProbeOk;
        public final boolean ownerUserOk;
        public final boolean termuxInstalled;
        public final boolean obsidianInstalled;
        public final boolean tailscaleInstalled;
        public final String localDebianArchive;
        public final String hardwareSummary;

        public PreflightReport(String abi, boolean arm64Ok, String androidVersion,
                               PrivilegeMode privilegeMode, boolean shizukuAlive, String privilegeDetail,
                               double freeStorageGb, StackMode stackMode,
                               boolean termuxInstalled, boolean obsidianInstalled, boolean tailscaleInstalled,
                               String localDebianArchive, String hardwareSummary) {
            this(abi, arm64Ok, androidVersion, privilegeMode, shizukuAlive, privilegeDetail,
                    freeStorageGb, stackMode, true, true,
                    termuxInstalled, obsidianInstalled, tailscaleInstalled,
                    localDebianArchive, hardwareSummary);
        }

        public PreflightReport(String abi, boolean arm64Ok, String androidVersion,
                               PrivilegeMode privilegeMode, boolean shizukuAlive, String privilegeDetail,
                               double freeStorageGb, StackMode stackMode,
                               boolean stackProbeOk, boolean ownerUserOk,
                               boolean termuxInstalled, boolean obsidianInstalled, boolean tailscaleInstalled,
                               String localDebianArchive, String hardwareSummary) {
            this.abi = abi == null ? "" : abi;
            this.arm64Ok = arm64Ok;
            this.androidVersion = androidVersion == null ? "" : androidVersion;
            this.privilegeMode = privilegeMode == null ? PrivilegeMode.NONE : privilegeMode;
            this.shizukuAlive = shizukuAlive;
            this.privilegeDetail = privilegeDetail == null ? "None" : privilegeDetail;
            this.freeStorageGb = freeStorageGb;
            this.storageOk = freeStorageGb >= 2.0;
            this.stackMode = stackMode == null ? StackMode.NONE : stackMode;
            this.stackProbeOk = stackProbeOk;
            this.ownerUserOk = ownerUserOk;
            this.termuxInstalled = termuxInstalled;
            this.obsidianInstalled = obsidianInstalled;
            this.tailscaleInstalled = tailscaleInstalled;
            this.localDebianArchive = localDebianArchive == null ? "" : localDebianArchive;
            this.hardwareSummary = hardwareSummary == null ? "" : hardwareSummary;
        }

        public boolean readyToDeploy() {
            return arm64Ok && storageOk && ownerUserOk && stackProbeOk
                    && privilegeMode.hasShell() && stackMode != StackMode.LEGACY_OP12
                    && (stackMode == StackMode.NONE || canUninstall());
        }

        public boolean canUninstall() {
            return ownerUserOk && stackProbeOk && (
                    (stackMode == StackMode.EDGENODE && privilegeMode.hasRoot())
                    || (stackMode == StackMode.SHIZUKU_SHELL && privilegeMode == PrivilegeMode.SHIZUKU));
        }
    }

    private static final Pattern LXC_TS = Pattern.compile("href=\"([0-9]{8}_[0-9]{2}(?::|%3A|%3a)[0-9]{2}/)\"");
    private static final Pattern ST_URL = Pattern.compile("\"(https://[^\"]*syncthing-linux-arm64-v[^\"]*\\.tar\\.gz)\"");

    private BootstrapPlan() {}

    public static List<StepId> orderedSteps() {
        List<StepId> list = new ArrayList<>(StepId.values().length);
        Collections.addAll(list, StepId.values());
        return Collections.unmodifiableList(list);
    }

    public static List<String> debianMirrorUrls(MirrorMode mode) {
        List<String> urls = new ArrayList<>(3);
        if (mode == MirrorMode.LOCAL_OFFLINE) return urls;
        if (mode == MirrorMode.AUTO || mode == MirrorMode.CN_MIRROR) {
            urls.add("https://mirrors.tuna.tsinghua.edu.cn/lxc-images/images/debian/trixie/arm64/default/");
            urls.add("https://mirrors.ustc.edu.cn/lxc-images/images/debian/trixie/arm64/default/");
        }
        if (mode == MirrorMode.AUTO || mode == MirrorMode.GITHUB) {
            urls.add("https://images.linuxcontainers.org/images/debian/trixie/arm64/default/");
        }
        return urls;
    }

    public static boolean supportsArm64(String[] supportedAbis) {
        if (supportedAbis == null) return false;
        for (String a : supportedAbis) {
            if ("arm64-v8a".equalsIgnoreCase(a == null ? "" : a.trim())) {
                return true;
            }
        }
        return false;
    }

    public static String primaryAbi(String[] supportedAbis) {
        if (supportedAbis == null || supportedAbis.length == 0) return "unknown";
        for (String a : supportedAbis) {
            if ("arm64-v8a".equalsIgnoreCase(a == null ? "" : a.trim())) {
                return "arm64-v8a";
            }
        }
        for (String a : supportedAbis) {
            if (a != null && !a.trim().isEmpty()) {
                return a.trim();
            }
        }
        return "unknown";
    }

    public static StackProbeResult parseStackProbeOutput(boolean cmdOk, String rawOutput) {
        if (!cmdOk || rawOutput == null) {
            return new StackProbeResult(false, StackMode.NONE);
        }
        String found = null;
        for (String ln : rawOutput.split("\\r?\\n")) {
            String t = ln.trim();
            if (t.isEmpty()) continue;
            if (found != null) {
                return new StackProbeResult(false, StackMode.NONE);
            }
            found = t;
        }
        if (found == null) {
            return new StackProbeResult(false, StackMode.NONE);
        }
        return switch (found) {
            case "NONE" -> new StackProbeResult(true, StackMode.NONE);
            case "LEGACY_OP12" -> new StackProbeResult(true, StackMode.LEGACY_OP12);
            case "EDGENODE" -> new StackProbeResult(true, StackMode.EDGENODE);
            case "SHIZUKU_SHELL" -> new StackProbeResult(true, StackMode.SHIZUKU_SHELL);
            default -> new StackProbeResult(false, StackMode.NONE);
        };
    }

    public static boolean hasExactStackLine(String rawPayload, StackMode expected) {
        if (rawPayload == null || expected == null || expected == StackMode.NONE) {
            return false;
        }
        int matches = 0;
        for (String ln : rawPayload.split("\\r?\\n")) {
            String t = ln.trim();
            if (t.startsWith("STACK=")) {
                if (t.equals("STACK=" + expected.name())) {
                    matches++;
                } else {
                    return false;
                }
            }
        }
        return matches == 1;
    }

    public static boolean hasAnyStackLine(String rawPayload) {
        if (rawPayload == null) return false;
        for (String ln : rawPayload.split("\\r?\\n")) {
            if (ln.trim().startsWith("STACK=")) return true;
        }
        return false;
    }

    public static boolean requiresRootOnly(String actionKey) {
        if (actionKey == null) return false;
        return actionKey.startsWith("deb:")
                || actionKey.startsWith("watch:")
                || actionKey.startsWith("tcq:")
                || "svc:sshd-start".equals(actionKey)
                || "svc:sshd-stop".equals(actionKey)
                || "svc:sshd-restart".equals(actionKey)
                || "svc:auto-start".equals(actionKey)
                || "svc:auto-stop".equals(actionKey)
                || "svc:auto-restart".equals(actionKey)
                || "log:auto".equals(actionKey)
                || "perf:workstation".equals(actionKey)
                || "perf:powersave".equals(actionKey)
                || "perf:daily".equals(actionKey)
                || "perf:unlock".equals(actionKey)
                || "media:batch-hevc".equals(actionKey);
    }

    public static String parseLatestLxcTimestamp(String indexHtml) {
        if (indexHtml == null || indexHtml.isEmpty()) return "";
        Matcher m = LXC_TS.matcher(indexHtml);
        String latestRaw = "";
        String latestNorm = "";
        while (m.find()) {
            String raw = m.group(1);
            String norm = raw.replace("%3A", ":").replace("%3a", ":");
            if (norm.compareTo(latestNorm) > 0) {
                latestNorm = norm;
                latestRaw = raw;
            }
        }
        return latestRaw;
    }

    public static String parseSha256ForFile(String shaSumsText, String fileName) {
        if (shaSumsText == null || fileName == null) return "";
        for (String line : shaSumsText.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] parts = trimmed.split("\\s+");
            if (parts.length >= 2) {
                String name = parts[1].startsWith("*") ? parts[1].substring(1) : parts[1];
                if (name.equals(fileName) || name.endsWith("/" + fileName)) {
                    return parts[0].toLowerCase();
                }
            }
        }
        return "";
    }

    public static String parseSyncthingAssetUrl(String releaseJson) {
        if (releaseJson == null || releaseJson.isEmpty()) return "";
        Matcher m = ST_URL.matcher(releaseJson);
        return m.find() ? m.group(1) : "";
    }

    public static Map<String, String> parseHardwareEnv(String raw) {
        Map<String, String> map = new LinkedHashMap<>();
        if (raw == null) return map;
        for (String line : raw.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            int eq = t.indexOf('=');
            if (eq <= 0) continue;
            String k = t.substring(0, eq).trim();
            String v = t.substring(eq + 1).trim();
            if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
                v = v.substring(1, v.length() - 1);
            }
            map.put(k, v);
        }
        return map;
    }

    public static String shellQuote(String value) {
        if (value == null || value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Shell argument cannot be null or contain NUL");
        }
        return "'" + value.replace("'", "'\\''") + "'";
    }

    public static String extractAssetsCommand(String stageDir, String targetBase, String[] scripts) {
        if (stageDir == null || stageDir.trim().isEmpty() || stageDir.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid stageDir");
        }
        if (targetBase == null || targetBase.trim().isEmpty() || targetBase.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid targetBase");
        }
        if (scripts == null) {
            throw new IllegalArgumentException("scripts cannot be null");
        }
        StringBuilder quotedScripts = new StringBuilder();
        for (int i = 0; i < scripts.length; i++) {
            String name = scripts[i];
            if (name == null || name.isEmpty() || name.indexOf('\0') >= 0
                    || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                    || ".".equals(name) || "..".equals(name)) {
                throw new IllegalArgumentException("Invalid script name: " + name);
            }
            if (i > 0) quotedScripts.append(' ');
            quotedScripts.append(shellQuote(name));
        }

        StringBuilder sb = new StringBuilder();
        sb.append("set -e\n");
        sb.append("src=").append(shellQuote(stageDir)).append('\n');
        sb.append("base=").append(shellQuote(targetBase)).append('\n');
        sb.append("[ ! -L \"$base\" ] || { echo \"Refusing symlink base: $base\" >&2; exit 1; }\n");
        sb.append("[ ! -L \"$base/.managed\" ] || { echo \"Refusing symlink marker: $base/.managed\" >&2; exit 1; }\n");
        sb.append("[ ! -L \"$base/bin\" ] || { echo \"Refusing symlink bin dir: $base/bin\" >&2; exit 1; }\n");
        sb.append("[ ! -L \"$base/etc\" ] && [ ! -L \"$base/run\" ] && [ ! -L \"$base/log\" ] && [ ! -L \"$base/syncthing\" ]")
                .append(" || { echo \"Refusing symlink subdir in $base\" >&2; exit 1; }\n");
        sb.append("[ ! -L \"$base/bin/busybox\" ] || { echo \"Refusing symlink target: $base/bin/busybox\" >&2; exit 1; }\n");
        if (scripts.length > 0) {
            sb.append("for f in ").append(quotedScripts).append("; do\n");
            sb.append("  [ ! -L \"$base/bin/$f\" ] || { echo \"Refusing symlink target: $base/bin/$f\" >&2; exit 1; }\n");
            sb.append("done\n");
        }
        sb.append("mkdir -p \"$base/bin\" \"$base/etc\" \"$base/run\" \"$base/log\" \"$base/syncthing\" || exit 1\n");
        sb.append("date '+%Y-%m-%d %H:%M:%S' > \"$base/.managed\" || exit 1\n");
        sb.append("cp \"$src/busybox\" \"$base/bin/busybox\" && chmod 755 \"$base/bin/busybox\" || exit 1\n");
        if (scripts.length > 0) {
            sb.append("for f in ").append(quotedScripts).append("; do\n");
            sb.append("  [ ! -L \"$base/bin/$f\" ] || { echo \"Refusing symlink target: $base/bin/$f\" >&2; exit 1; }\n");
            sb.append("  cp \"$src/$f\" \"$base/bin/$f\" && chmod 755 \"$base/bin/$f\" || exit 1\n");
            sb.append("done\n");
        }
        return sb.toString();
    }

    public static String debianAptProvisionCommand(String rootBase, String aptMirror) {
        return debianAptProvisionCommand(rootBase, aptMirror, "");
    }

    public static String debianAptProvisionCommand(String rootBase, String aptMirror, String chrootPrefix) {
        if (rootBase == null || rootBase.trim().isEmpty() || rootBase.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid rootBase");
        }
        if (aptMirror == null || aptMirror.trim().isEmpty()
                || aptMirror.indexOf('\0') >= 0 || aptMirror.indexOf('\n') >= 0 || aptMirror.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Invalid aptMirror");
        }
        String prefix = chrootPrefix == null ? "" : chrootPrefix;
        if (prefix.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid chrootPrefix");
        }
        while (prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        String sbinDir = prefix + "/usr/sbin";
        String etcAptDir = prefix + "/etc/apt";
        // Escape sed replacement metacharacters (\, &, |) so arbitrary mirror strings cannot alter sed substitution.
        String sedSafeMirror = aptMirror.replace("\\", "\\\\").replace("&", "\\&").replace("|", "\\|");

        String inner = "sbin_dir=" + shellQuote(sbinDir) + "\n"
                + "dst=\"$sbin_dir/policy-rc.d\"\n"
                + "etc_apt=" + shellQuote(etcAptDir) + "\n"
                + "apt_mirror=" + shellQuote(sedSafeMirror) + "\n"
                + "if [ -e \"$dst\" ] || [ -L \"$dst\" ]; then\n"
                + "  echo \"[edgenode] ERROR: existing $dst found; refusing to overwrite\" >&2\n"
                + "  exit 1\n"
                + "fi\n"
                + "if [ ! -d \"$sbin_dir\" ] || [ -L \"$sbin_dir\" ]; then\n"
                + "  echo \"[edgenode] ERROR: $sbin_dir is missing or a symlink\" >&2\n"
                + "  exit 1\n"
                + "fi\n"
                + "tmp=$(mktemp \"$sbin_dir/.edgenode-policy-rc.d.XXXXXX\") || exit 1\n"
                + "cleanup_policy_rc() {\n"
                + "  _rc=$?\n"
                + "  if [ -n \"${dst:-}\" ] && [ -n \"${tmp:-}\" ] && [ ! -L \"$dst\" ] && [ \"$dst\" -ef \"$tmp\" ]; then\n"
                + "    rm -f \"$dst\"\n"
                + "  fi\n"
                + "  if [ -n \"${tmp:-}\" ]; then\n"
                + "    rm -f \"$tmp\"\n"
                + "  fi\n"
                + "  exit \"$_rc\"\n"
                + "}\n"
                + "trap 'cleanup_policy_rc' EXIT\n"
                + "trap 'exit 129' HUP\n"
                + "trap 'exit 130' INT\n"
                + "trap 'exit 143' TERM\n"
                + "printf '#!/bin/sh\\nexit 101\\n' > \"$tmp\" || exit 1\n"
                + "chmod 755 \"$tmp\" || exit 1\n"
                + "case \"$(ln --help 2>&1 || true)\" in\n"
                + "  *-T*) ln -T \"$tmp\" \"$dst\" || exit 1 ;;\n"
                + "  *) [ ! -e \"$dst\" ] && [ ! -L \"$dst\" ] && ln \"$tmp\" \"$dst\" || exit 1 ;;\n"
                + "esac\n"
                + "for _f in \"$etc_apt/sources.list\" \"$etc_apt\"/sources.list.d/*.sources; do\n"
                + "  if [ -f \"$_f\" ] && [ ! -L \"$_f\" ]; then\n"
                + "    sed -i \"s|http://deb.debian.org/debian|$apt_mirror|g\" \"$_f\" || exit $?\n"
                + "  fi\n"
                + "done\n"
                + "export DEBIAN_FRONTEND=noninteractive\n"
                + "apt-get update || exit $?\n"
                + "apt-get install -y --no-install-recommends openssh-server python3 iproute2 ca-certificates || exit $?\n"
                + "ssh-keygen -A || exit $?\n";

        return shellQuote(rootBase + "/bin/edgenode_debian") + " exec " + shellQuote(inner);
    }
}
