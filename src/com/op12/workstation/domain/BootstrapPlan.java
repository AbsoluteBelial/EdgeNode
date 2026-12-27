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
    public enum StackMode {
        NONE("全新空白环境", "Fresh Device"),
        LEGACY_OP12("现网 OP12 兼容栈", "Legacy OP12 Stack"),
        EDGENODE("EdgeNode 通用栈", "EdgeNode Universal Stack");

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
        HW_PROBE("硬件拓扑自动探测 (CPU/GPU/温控/旁路)", "Auto-Discover Hardware Topology"),
        STORAGE_INIT("初始化工作站目录与 USB 纯充电锁", "Init Workspace & USB Charge Lock"),
        START_MONITOR("启动本地只读遥测桥接 (:18081)", "Start Loopback Telemetry (:18081)"),
        START_GOVERNANCE("启动性能调度与通用温控守护", "Start Profile & Thermal Daemons"),
        INSTALL_SYNCTHING("部署 Syncthing 分布式同步引擎", "Provision Syncthing ARM64"),
        INSTALL_DEBIAN_SSH("部署 Debian 13 ARM64 与 OpenSSH", "Provision Debian 13 & OpenSSH"),
        AUTOSTART_VERIFY("写入开机自启钩子与端到端健康校验", "Install Boot Hook & Health Verify");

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

    public static final class PreflightReport {
        public final String abi;
        public final boolean arm64Ok;
        public final String androidVersion;
        public final boolean rootGranted;
        public final String rootManager;
        public final double freeStorageGb;
        public final boolean storageOk;
        public final StackMode stackMode;
        public final boolean termuxInstalled;
        public final boolean obsidianInstalled;
        public final boolean tailscaleInstalled;
        public final String localDebianArchive;
        public final String hardwareSummary;

        public PreflightReport(String abi, boolean arm64Ok, String androidVersion, boolean rootGranted,
                               String rootManager, double freeStorageGb, StackMode stackMode,
                               boolean termuxInstalled, boolean obsidianInstalled, boolean tailscaleInstalled,
                               String localDebianArchive, String hardwareSummary) {
            this.abi = abi == null ? "" : abi;
            this.arm64Ok = arm64Ok;
            this.androidVersion = androidVersion == null ? "" : androidVersion;
            this.rootGranted = rootGranted;
            this.rootManager = rootManager == null ? "None" : rootManager;
            this.freeStorageGb = freeStorageGb;
            this.storageOk = freeStorageGb >= 2.0;
            this.stackMode = stackMode == null ? StackMode.NONE : stackMode;
            this.termuxInstalled = termuxInstalled;
            this.obsidianInstalled = obsidianInstalled;
            this.tailscaleInstalled = tailscaleInstalled;
            this.localDebianArchive = localDebianArchive == null ? "" : localDebianArchive;
            this.hardwareSummary = hardwareSummary == null ? "" : hardwareSummary;
        }

        public boolean readyToDeploy() {
            return arm64Ok && rootGranted && storageOk;
        }
    }

    private static final Pattern LXC_TS = Pattern.compile("href=\"([0-9]{8}_[0-9]{2}(?::|%3A)[0-9]{2}/)\"");
    private static final Pattern ST_URL = Pattern.compile("\"(https://[^\"]*syncthing-linux-arm64-v[^\"]*\\.tar\\.gz)\"");

    private BootstrapPlan() {}

    public static List<StepId> orderedSteps() {
        List<StepId> list = new ArrayList<>(StepId.values().length);
        Collections.addAll(list, StepId.values());
        return Collections.unmodifiableList(list);
    }

    public static List<String> debianMirrorUrls(MirrorMode mode) {
        List<String> urls = new ArrayList<>(3);
        if (mode == MirrorMode.LOCAL_OFFLINE) {
            return urls;
        }
        if (mode == MirrorMode.AUTO || mode == MirrorMode.CN_MIRROR) {
            urls.add("https://mirrors.tuna.tsinghua.edu.cn/lxc-images/images/debian/trixie/arm64/default/");
            urls.add("https://mirrors.ustc.edu.cn/lxc-images/images/debian/trixie/arm64/default/");
        }
        if (mode == MirrorMode.AUTO || mode == MirrorMode.GITHUB) {
            urls.add("https://images.linuxcontainers.org/images/debian/trixie/arm64/default/");
        }
        return urls;
    }

    public static String parseLatestLxcTimestamp(String indexHtml) {
        if (indexHtml == null || indexHtml.isEmpty()) return "";
        Matcher m = LXC_TS.matcher(indexHtml);
        String latest = "";
        while (m.find()) {
            String candidate = m.group(1);
            if (candidate.compareTo(latest) > 0) {
                latest = candidate;
            }
        }
        return latest;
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
}
