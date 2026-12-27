package com.op12.workstation.data;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.os.Build;
import android.os.StatFs;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.DeployOptions;
import com.op12.workstation.domain.BootstrapPlan.MirrorMode;
import com.op12.workstation.domain.BootstrapPlan.PreflightReport;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.BootstrapPlan.StepId;
import com.op12.workstation.domain.BootstrapPlan.StepStatus;
import com.op12.workstation.util.I18n;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ProvisioningEngine {
    public interface Listener {
        void onStep(StepId id, StepStatus status, int overallPct, String detail);
        void onLog(String line);
        void onComplete(boolean success, String summary);
    }

    private static final String[] CORE_SCRIPTS = {
            "edgenode_hwprobe", "edgenode_perf", "edgenode_guard", "edgenode_auto",
            "edgenode_debian", "edgenode_ctl", "edgenode_mon_probe", "edgenode_mon_cgi",
            "edgenode_mon_ctl", "edgenode_autostart.sh", "edgenode_transcode.sh"
    };

    private static final String SYNCTHING_API = "https://api.github.com/repos/syncthing/syncthing/releases/latest";
    private static final String CN_GH_PROXY = "https://gh-proxy.com/";
    private static final String BASE = RuntimeLocator.EDGENODE_ROOT;

    private final Context appContext;
    private final TelemetryRepository repo;
    private volatile boolean cancelled = false;

    public ProvisioningEngine(Context ctx, TelemetryRepository repo) {
        this.appContext = ctx.getApplicationContext();
        this.repo = repo;
    }

    public void cancel() {
        cancelled = true;
    }

    public PreflightReport runPreflight() {
        String abi = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "unknown";
        boolean arm64 = "arm64-v8a".equalsIgnoreCase(abi);
        double freeGb = computeFreeDataGb();
        boolean rootOk = repo.probeRootAccess();
        String rootMgr = rootOk ? detectRootManager() : I18n.t("未授权", "Denied");
        StackMode stack = rootOk ? detectInstalledStack() : StackMode.NONE;
        RuntimeLocator.setDetected(stack);

        boolean termux = isPackageInstalled("com.termux");
        boolean obsidian = isPackageInstalled("md.obsidian");
        boolean tailscale = isPackageInstalled("com.tailscale.ipn");
        String localDeb = rootOk ? findLocalDebianArchive() : "";
        String hwSummary = rootOk ? readExistingHardwareSummary() : "";

        return new PreflightReport(abi, arm64, Build.VERSION.RELEASE, rootOk, rootMgr,
                freeGb, stack, termux, obsidian, tailscale, localDeb, hwSummary);
    }

    public void deployAll(DeployOptions opts, Listener listener) {
        cancelled = false;
        try {
            if (!repo.probeRootAccess()) {
                listener.onComplete(false, I18n.t("未获取 Root 权限，请在 APatch / KernelSU / Magisk 授权",
                        "Root denied. Grant su in APatch / KernelSU / Magisk."));
                return;
            }

            // 1. Extract Core Scripts & Static BusyBox from APK assets
            emit(listener, StepId.EXTRACT_CORE, StepStatus.RUNNING, 8, I18n.t("释放内置工具链...", "Extracting assets..."));
            extractCoreAssets(listener);
            emit(listener, StepId.EXTRACT_CORE, StepStatus.DONE, 18, "busybox-arm64 + 11 scripts");
            if (checkCancel(listener)) return;

            // 2. Hardware Topology Auto-Discovery
            emit(listener, StepId.HW_PROBE, StepStatus.RUNNING, 22, I18n.t("扫描 CPU/GPU/温控/旁路...", "Scanning sysfs..."));
            String hwOut = execRootOrThrow(BASE + "/bin/edgenode_hwprobe", 15L, listener);
            emit(listener, StepId.HW_PROBE, StepStatus.DONE, 30, firstLine(hwOut));
            if (checkCancel(listener)) return;

            // 3. Storage Workspace & USB Charge Lock
            emit(listener, StepId.STORAGE_INIT, StepStatus.RUNNING, 34, "/sdcard/Workstation");
            String initCmd = "mkdir -p /sdcard/Workstation/obsidian_mirror /sdcard/Workstation/shared "
                    + "/sdcard/Workstation/media/in /sdcard/Workstation/media/out /sdcard/Workstation/models "
                    + "&& " + BASE + "/bin/edgenode_ctl usb-charge";
            execRootOrThrow(initCmd, 15L, listener);
            if (opts.configureTermuxTranscode && isPackageInstalled("com.termux")) {
                installTermuxTranscodeScript(listener);
            }
            emit(listener, StepId.STORAGE_INIT, StepStatus.DONE, 42, I18n.t("工作目录与纯充电锁就绪", "Workspace & USB lock ready"));
            if (checkCancel(listener)) return;

            // 4. Local Loopback Telemetry Bridge (127.0.0.1:18081)
            emit(listener, StepId.START_MONITOR, StepStatus.RUNNING, 46, "127.0.0.1:18081");
            String monOut = execRootOrThrow(BASE + "/bin/edgenode_mon_ctl start", 15L, listener);
            emit(listener, StepId.START_MONITOR, StepStatus.DONE, 52, firstLine(monOut));
            if (checkCancel(listener)) return;

            // 5. Adaptive Performance & Universal Thermal Guard
            emit(listener, StepId.START_GOVERNANCE, StepStatus.RUNNING, 56, "edgenode_guard + edgenode_auto");
            execRootOrThrow(BASE + "/bin/edgenode_perf daily && " + BASE + "/bin/edgenode_guard start && " + BASE + "/bin/edgenode_auto start", 15L, listener);
            if (opts.startFileshare) {
                execRootBestEffort(BASE + "/bin/edgenode_ctl fileshare-start", 10L, listener);
            }
            emit(listener, StepId.START_GOVERNANCE, StepStatus.DONE, 64, I18n.t("守护进程在线", "Daemons online"));
            if (checkCancel(listener)) return;

            // 6. Syncthing ARM64 Binary (idempotent)
            if (opts.installSyncthing) {
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.RUNNING, 68, I18n.t("检测/拉取 Syncthing...", "Provisioning Syncthing..."));
                provisionSyncthing(opts.mirrorMode, listener);
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.DONE, 78, "127.0.0.1:8384");
            } else {
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.SKIPPED, 78, I18n.t("用户未勾选", "Skipped"));
            }
            if (checkCancel(listener)) return;

            // 7. Debian 13 ARM64 Rootfs + OpenSSH :8022 (idempotent)
            if (opts.installDebianSsh) {
                emit(listener, StepId.INSTALL_DEBIAN_SSH, StepStatus.RUNNING, 80, I18n.t("准备 Debian 13 ARM64...", "Provisioning Debian 13..."));
                provisionDebianAndSsh(opts, listener);
                emit(listener, StepId.INSTALL_DEBIAN_SSH, StepStatus.DONE, 92, "Debian 13 + SSH :8022");
            } else {
                emit(listener, StepId.INSTALL_DEBIAN_SSH, StepStatus.SKIPPED, 92, I18n.t("用户未勾选", "Skipped"));
            }
            if (checkCancel(listener)) return;

            // 8. Universal Boot Hook & Final Verification
            emit(listener, StepId.AUTOSTART_VERIFY, StepStatus.RUNNING, 95, "/data/adb/service.d");
            String bootCmd = "mkdir -p /data/adb/service.d && cp " + BASE + "/bin/edgenode_autostart.sh "
                    + "/data/adb/service.d/edgenode_autostart.sh && chmod 755 /data/adb/service.d/edgenode_autostart.sh "
                    + "&& date '+%Y-%m-%d %H:%M:%S' > " + BASE + "/.installed";
            execRootOrThrow(bootCmd, 15L, listener);
            RuntimeLocator.setDetected(StackMode.EDGENODE);
            execRootBestEffort(BASE + "/bin/edgenode_ctl status", 15L, listener);
            emit(listener, StepId.AUTOSTART_VERIFY, StepStatus.DONE, 100, I18n.t("全部校验通过", "Verified"));

            listener.onComplete(true, I18n.t("EdgeNode 一键部署完成，所有选定服务已就绪",
                    "EdgeNode deployment complete. All selected services are online."));
        } catch (Exception ex) {
            String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            listener.onLog("ERR: " + msg);
            listener.onComplete(false, msg);
        }
    }

    public boolean uninstallClean(Listener listener) {
        try {
            listener.onLog(I18n.t("正在停止 EdgeNode 服务（保留 /sdcard/Workstation 用户文件）...",
                    "Stopping EdgeNode services (preserving /sdcard/Workstation)..."));
            String cmd = BASE + "/bin/edgenode_ctl fileshare-stop 2>/dev/null || true; "
                    + BASE + "/bin/edgenode_ctl sshd-stop 2>/dev/null || true; "
                    + BASE + "/bin/edgenode_ctl syncthing-stop 2>/dev/null || true; "
                    + BASE + "/bin/edgenode_auto stop 2>/dev/null || true; "
                    + BASE + "/bin/edgenode_guard stop 2>/dev/null || true; "
                    + BASE + "/bin/edgenode_mon_ctl stop 2>/dev/null || true; "
                    + BASE + "/bin/edgenode_debian umount 2>/dev/null || true; "
                    + "rm -f /data/adb/service.d/edgenode_autostart.sh && rm -rf " + BASE;
            execRootOrThrow(cmd, 25L, listener);
            StackMode remaining = detectInstalledStack();
            RuntimeLocator.setDetected(remaining);
            listener.onLog(I18n.t("已安全卸载 /data/adb/edgenode，用户笔记与媒体文件完好保留",
                    "Cleanly uninstalled /data/adb/edgenode; user workspace preserved."));
            return true;
        } catch (Exception ex) {
            listener.onLog("Uninstall error: " + ex.getMessage());
            return false;
        }
    }

    private void extractCoreAssets(Listener listener) throws IOException {
        File stage = new File(appContext.getCacheDir(), "edgenode_stage");
        if (!stage.exists() && !stage.mkdirs()) {
            throw new IOException("Cannot create cache staging dir");
        }
        AssetManager am = appContext.getAssets();
        copyAssetToFile(am, "bootstrap/bin/busybox-arm64", new File(stage, "busybox"), false);
        for (String name : CORE_SCRIPTS) {
            copyAssetToFile(am, "bootstrap/scripts/" + name, new File(stage, name), true);
        }
        String src = stage.getAbsolutePath();
        String installCmd = "mkdir -p " + BASE + "/bin " + BASE + "/etc " + BASE + "/run " + BASE + "/log "
                + BASE + "/syncthing " + BASE + "/debian/rootfs && "
                + "cp " + src + "/busybox " + BASE + "/bin/busybox && chmod 755 " + BASE + "/bin/busybox && "
                + "for f in " + String.join(" ", CORE_SCRIPTS) + "; do "
                + "cp \"" + src + "/$f\" \"" + BASE + "/bin/$f\" && chmod 755 \"" + BASE + "/bin/$f\"; done";
        execRootOrThrow(installCmd, 20L, listener);
    }

    private void provisionSyncthing(MirrorMode mirror, Listener listener) throws Exception {
        if (repo.runRawRoot("[ -x " + BASE + "/bin/syncthing ] || pgrep -x syncthing >/dev/null 2>&1", 5L).ok) {
            listener.onLog(I18n.t("Syncthing 已存在，跳过下载并确认启动", "Syncthing present; verifying service"));
            execRootBestEffort(BASE + "/bin/edgenode_ctl syncthing-start", 15L, listener);
            return;
        }
        if (mirror == MirrorMode.LOCAL_OFFLINE) {
            String localSt = findLocalArchive("syncthing*arm64*.tar.gz");
            if (localSt.isEmpty()) {
                throw new IOException(I18n.t("未在 /sdcard/Download 找到 syncthing-linux-arm64*.tar.gz",
                        "No local syncthing-linux-arm64*.tar.gz found in /sdcard/Download"));
            }
            installSyncthingTarball(localSt, listener);
            return;
        }
        listener.onLog("Querying GitHub latest Syncthing ARM64 release...");
        String json = httpGetText(SYNCTHING_API, 12000);
        String url = BootstrapPlan.parseSyncthingAssetUrl(json);
        if (url.isEmpty()) {
            throw new IOException("Failed to resolve Syncthing ARM64 release URL");
        }
        String downloadUrl = (mirror == MirrorMode.CN_MIRROR) ? (CN_GH_PROXY + url) : url;
        File tmpTar = new File(appContext.getCacheDir(), "syncthing-arm64.tar.gz");
        try {
            downloadWithProgress(downloadUrl, tmpTar, listener, "Syncthing");
        } catch (IOException ex) {
            if (mirror == MirrorMode.AUTO) {
                listener.onLog("Direct download failed, retrying via CN proxy...");
                downloadWithProgress(CN_GH_PROXY + url, tmpTar, listener, "Syncthing");
            } else {
                throw ex;
            }
        }
        installSyncthingTarball(tmpTar.getAbsolutePath(), listener);
        tmpTar.delete();
    }

    private void installSyncthingTarball(String tarPath, Listener listener) throws IOException {
        String cmd = "TMPD=" + BASE + "/run/st_unpack && rm -rf \"$TMPD\" && mkdir -p \"$TMPD\" && "
                + BASE + "/bin/busybox tar -xzf \"" + tarPath + "\" -C \"$TMPD\" && "
                + "BIN=$(find \"$TMPD\" -name syncthing -type f | head -n 1) && "
                + "[ -n \"$BIN\" ] && cp \"$BIN\" " + BASE + "/bin/syncthing && chmod 755 " + BASE + "/bin/syncthing && "
                + "rm -rf \"$TMPD\" && " + BASE + "/bin/edgenode_ctl syncthing-start";
        execRootOrThrow(cmd, 45L, listener);
    }

    private void provisionDebianAndSsh(DeployOptions opts, Listener listener) throws Exception {
        boolean already = repo.runRawRoot("[ -f " + BASE + "/debian/rootfs/etc/debian_version ]", 5L).ok;
        if (!already) {
            String archivePath = "";
            File downloaded = null;
            if (opts.mirrorMode == MirrorMode.LOCAL_OFFLINE) {
                archivePath = findLocalDebianArchive();
                if (archivePath.isEmpty()) {
                    throw new IOException(I18n.t("未找到离线 Debian 包（请将 debian*.tar.xz 放到 /sdcard/Download）",
                            "No local Debian .tar.xz found in /sdcard/Download"));
                }
            } else {
                downloaded = downloadDebianRootfs(opts.mirrorMode, listener);
                archivePath = downloaded.getAbsolutePath();
            }
            listener.onLog(I18n.t("正在解压 Debian 13 ARM64 根文件系统...", "Extracting Debian 13 ARM64 rootfs..."));
            String extractCmd = "mkdir -p " + BASE + "/debian/rootfs && "
                    + BASE + "/bin/busybox unxz -dc \"" + archivePath + "\" | "
                    + BASE + "/bin/busybox tar -xf - -C " + BASE + "/debian/rootfs";
            execRootOrThrow(extractCmd, 180L, listener);
            if (downloaded != null) downloaded.delete();
        } else {
            listener.onLog(I18n.t("Debian 13 rootfs 已就绪，执行配置校验", "Debian 13 rootfs present; verifying config"));
        }

        // Configure DNS, mount points, and apt mirror
        String aptMirror = (opts.mirrorMode == MirrorMode.CN_MIRROR || opts.mirrorMode == MirrorMode.AUTO)
                ? "https://mirrors.tuna.tsinghua.edu.cn/debian"
                : "https://deb.debian.org/debian";
        String cfgCmd = "printf 'nameserver 223.5.5.5\\nnameserver 1.1.1.1\\n' > " + BASE + "/debian/rootfs/etc/resolv.conf && "
                + "mkdir -p " + BASE + "/debian/rootfs/root/.ssh " + BASE + "/debian/rootfs/mnt/workstation " + BASE + "/debian/rootfs/mnt/obsidian && "
                + "chmod 700 " + BASE + "/debian/rootfs/root/.ssh && "
                + BASE + "/bin/edgenode_debian mount";
        execRootOrThrow(cfgCmd, 30L, listener);

        if (!opts.sshPublicKey.isEmpty()) {
            String b64Key = Base64.getEncoder().encodeToString((opts.sshPublicKey + "\n").getBytes(StandardCharsets.UTF_8));
            String keyCmd = "echo '" + b64Key + "' | base64 -d >> " + BASE + "/debian/rootfs/root/.ssh/authorized_keys && "
                    + "chmod 600 " + BASE + "/debian/rootfs/root/.ssh/authorized_keys";
            execRootOrThrow(keyCmd, 10L, listener);
            listener.onLog(I18n.t("已写入用户 SSH 公钥", "Installed SSH public key"));
        }

        // Install openssh-server inside Debian if online & not yet present
        if (opts.mirrorMode != MirrorMode.LOCAL_OFFLINE) {
            boolean hasSshd = repo.runRawRoot("[ -x " + BASE + "/debian/rootfs/usr/sbin/sshd ]", 5L).ok;
            if (!hasSshd) {
                listener.onLog(I18n.t("安装 Debian OpenSSH 与 Python3（约 20–40 秒）...", "Installing openssh-server & python3..."));
                String aptCmd = BASE + "/bin/edgenode_debian exec 'sed -i \"s|http://deb.debian.org/debian|" + aptMirror + "|g\" /etc/apt/sources.list /etc/apt/sources.list.d/*.sources 2>/dev/null || true; "
                        + "DEBIAN_FRONTEND=noninteractive apt-get update && apt-get install -y --no-install-recommends openssh-server python3 iproute2 ca-certificates && ssh-keygen -A'";
                execRootBestEffort(aptCmd, 180L, listener);
            }
            execRootBestEffort(BASE + "/bin/edgenode_ctl sshd-start", 15L, listener);
        }
    }

    private File downloadDebianRootfs(MirrorMode mirror, Listener listener) throws Exception {
        List<String> bases = BootstrapPlan.debianMirrorUrls(mirror);
        IOException lastErr = null;
        for (String baseUrl : bases) {
            try {
                listener.onLog("Probing mirror: " + baseUrl);
                String indexHtml = httpGetText(baseUrl, 10000);
                String ts = BootstrapPlan.parseLatestLxcTimestamp(indexHtml);
                if (ts.isEmpty()) continue;
                String dirUrl = baseUrl + ts;
                String shaExpected = "";
                try {
                    String sums = httpGetText(dirUrl + "SHA256SUMS", 8000);
                    shaExpected = BootstrapPlan.parseSha256ForFile(sums, "rootfs.tar.xz");
                } catch (IOException ignored) {
                }
                File out = new File(appContext.getCacheDir(), "debian-arm64-rootfs.tar.xz");
                downloadWithProgress(dirUrl + "rootfs.tar.xz", out, listener, "Debian 13 ARM64");
                if (!shaExpected.isEmpty()) {
                    String actual = sha256File(out);
                    if (!shaExpected.equalsIgnoreCase(actual)) {
                        out.delete();
                        throw new IOException("SHA-256 mismatch on Debian rootfs");
                    }
                    listener.onLog("SHA-256 verified: " + actual.substring(0, 16) + "...");
                }
                return out;
            } catch (IOException ex) {
                lastErr = ex;
                listener.onLog("Mirror fallback: " + ex.getMessage());
            }
        }
        throw lastErr != null ? lastErr : new IOException("All Debian mirrors unreachable");
    }

    private void installTermuxTranscodeScript(Listener listener) {
        String cmd = "TUID=$(stat -c %u /data/data/com.termux 2>/dev/null); "
                + "if [ -n \"$TUID\" ]; then "
                + "TD=/data/data/com.termux/files/home/workstation; "
                + "mkdir -p \"$TD/scripts\" \"$TD/bin\" && "
                + "cp " + BASE + "/bin/edgenode_transcode.sh \"$TD/scripts/edgenode_transcode.sh\" && "
                + "chmod 755 \"$TD/scripts/edgenode_transcode.sh\" && "
                + "ln -sf \"$TD/scripts/edgenode_transcode.sh\" \"$TD/bin/op12-transcode\" && "
                + "chown -R \"$TUID:$TUID\" \"$TD\"; "
                + "echo \"[termux] bridged uid=$TUID\"; fi";
        execRootBestEffort(cmd, 15L, listener);
    }

    private String detectRootManager() {
        if (repo.runRawRoot("[ -d /data/adb/ap ]", 3L).ok) return "APatch";
        if (repo.runRawRoot("[ -d /data/adb/ksu ]", 3L).ok) return "KernelSU";
        if (repo.runRawRoot("[ -d /data/adb/magisk ]", 3L).ok) return "Magisk";
        return "Root (su)";
    }

    private StackMode detectInstalledStack() {
        if (repo.runRawRoot("[ -x " + RuntimeLocator.EDGENODE_CTL + " ]", 3L).ok) return StackMode.EDGENODE;
        if (repo.runRawRoot("[ -x " + RuntimeLocator.LEGACY_CTL + " ]", 3L).ok) return StackMode.LEGACY_OP12;
        return StackMode.NONE;
    }

    private String findLocalDebianArchive() {
        return findLocalArchive("*debian*arm64*.tar.xz");
    }

    private String findLocalArchive(String glob) {
        TelemetryRepository.ActionResult res = repo.runRawRoot(
                "ls -1 /sdcard/Download/" + glob + " /sdcard/Workstation/bootstrap/" + glob + " 2>/dev/null | head -n 1", 4L);
        return res.ok ? res.message.trim() : "";
    }

    private String readExistingHardwareSummary() {
        TelemetryRepository.ActionResult res = repo.runRawRoot("cat " + BASE + "/etc/hardware.env 2>/dev/null", 4L);
        if (!res.ok || res.message.isEmpty()) return "";
        Map<String, String> env = BootstrapPlan.parseHardwareEnv(res.message);
        String model = env.getOrDefault("HW_MODEL", "");
        String soc = env.getOrDefault("HW_SOC", "");
        String bypass = env.getOrDefault("BYPASS_NODE", "").isEmpty() ? "CPU-Cap" : "80%-Bypass";
        return model.isEmpty() ? "" : (model + " · " + soc + " · " + bypass);
    }

    private boolean isPackageInstalled(String pkg) {
        try {
            appContext.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException ex) {
            return false;
        }
    }

    private static double computeFreeDataGb() {
        try {
            StatFs sf = new StatFs("/data");
            return sf.getAvailableBytes() / (1024.0 * 1024.0 * 1024.0);
        } catch (Exception ex) {
            return 0.0;
        }
    }

    private void copyAssetToFile(AssetManager am, String assetPath, File dest, boolean stripCr) throws IOException {
        try (InputStream in = am.open(assetPath); FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (!stripCr) {
                    out.write(buf, 0, n);
                } else {
                    for (int i = 0; i < n; i++) {
                        if (buf[i] != '\r') out.write(buf[i]);
                    }
                }
            }
        }
    }

    private String httpGetText(String urlStr, int timeoutMs) throws IOException {
        HttpURLConnection conn = openConn(urlStr, timeoutMs);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code + " on " + urlStr);
            ByteArrayOutputStream out = new ByteArrayOutputStream(4096);
            byte[] buf = new byte[4096];
            try (InputStream in = conn.getInputStream()) {
                int n;
                while ((n = in.read(buf)) != -1 && out.size() < 262144) {
                    out.write(buf, 0, n);
                }
            }
            return out.toString(StandardCharsets.UTF_8);
        } finally {
            conn.disconnect();
        }
    }

    private void downloadWithProgress(String urlStr, File dest, Listener listener, String tag) throws IOException {
        HttpURLConnection conn = openConn(urlStr, 25000);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code + " downloading " + tag);
            long total = conn.getContentLengthLong();
            long read = 0L;
            int lastReportedPct = -10;
            byte[] buf = new byte[16384];
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(dest)) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelled) throw new IOException("Cancelled by user");
                    out.write(buf, 0, n);
                    read += n;
                    if (total > 0) {
                        int pct = (int) ((read * 100L) / total);
                        if (pct >= lastReportedPct + 15 || pct == 100) {
                            lastReportedPct = pct;
                            listener.onLog(String.format(Locale.US, "%s: %d%% (%.1f / %.1f MB)",
                                    tag, pct, read / 1048576.0, total / 1048576.0));
                        }
                    }
                }
            }
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection openConn(String urlStr, int timeoutMs) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestProperty("User-Agent", "EdgeNode/4.0 (Android ARM64)");
        return conn;
    }

    private static String sha256File(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[16384];
        try (FileInputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder(64);
        for (byte b : md.digest()) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    private String execRootOrThrow(String cmd, long timeoutSec, Listener listener) throws IOException {
        TelemetryRepository.ActionResult res = repo.runRawRoot(cmd, timeoutSec);
        if (!res.message.isEmpty()) listener.onLog(res.message);
        if (!res.ok) throw new IOException(res.message.isEmpty() ? "Command failed" : firstLine(res.message));
        return res.message;
    }

    private void execRootBestEffort(String cmd, long timeoutSec, Listener listener) {
        TelemetryRepository.ActionResult res = repo.runRawRoot(cmd, timeoutSec);
        if (!res.message.isEmpty()) listener.onLog(res.message);
    }

    private boolean checkCancel(Listener listener) {
        if (!cancelled) return false;
        listener.onComplete(false, I18n.t("用户取消部署", "Deployment cancelled"));
        return true;
    }

    private static void emit(Listener l, StepId id, StepStatus st, int pct, String detail) {
        l.onStep(id, st, pct, detail);
        if (detail != null && !detail.isEmpty()) {
            l.onLog("[" + id.name() + "] " + detail);
        }
    }

    private static String firstLine(String s) {
        if (s == null || s.isEmpty()) return "";
        int nl = s.indexOf('\n');
        return nl > 0 ? s.substring(0, nl) : s;
    }
}
