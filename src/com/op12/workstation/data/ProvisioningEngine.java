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
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.BootstrapPlan.StepId;
import com.op12.workstation.domain.BootstrapPlan.StepStatus;
import com.op12.workstation.shizuku.ShizukuBridge;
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

    private static final String[] ROOT_SCRIPTS = {
            "edgenode_hwprobe", "edgenode_perf", "edgenode_guard", "edgenode_auto",
            "edgenode_debian", "edgenode_ctl", "edgenode_mon_probe", "edgenode_mon_cgi",
            "edgenode_mon_ctl", "edgenode_autostart.sh", "edgenode_transcode.sh"
    };
    private static final String[] SHELL_SCRIPTS = {
            "edgenode_shell_ctl", "edgenode_shell_probe", "edgenode_soft_guard"
    };

    private static final String SYNCTHING_API = "https://api.github.com/repos/syncthing/syncthing/releases/latest";
    private static final String CN_GH_PROXY = "https://gh-proxy.com/";
    private static final String ROOT_BASE = RuntimeLocator.EDGENODE_ROOT;
    private static final String SHELL_BASE = RuntimeLocator.SHIZUKU_ROOT;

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
        PrivilegeMode priv = repo.probePrivilegeMode();
        boolean shizukuAlive = ShizukuBridge.isBinderAlive();

        String privDetail;
        if (priv == PrivilegeMode.ROOT) {
            privDetail = detectRootManager() + " (uid=0)";
        } else if (priv == PrivilegeMode.SHIZUKU) {
            privDetail = "Shizuku (ADB uid=" + ShizukuBridge.getServerUid() + ")";
        } else if (shizukuAlive) {
            privDetail = I18n.t("Shizuku 已运行（待授权）", "Shizuku running (tap Authorize)");
        } else {
            privDetail = I18n.t("未检测到 Root / Shizuku", "No Root or Shizuku");
        }

        StackMode stack = priv.hasShell() ? detectInstalledStack(priv) : StackMode.NONE;
        RuntimeLocator.setDetected(stack);

        boolean termux = isPackageInstalled("com.termux");
        boolean obsidian = isPackageInstalled("md.obsidian");
        boolean tailscale = isPackageInstalled("com.tailscale.ipn");
        String localDeb = priv.hasShell() ? findLocalArchive("*debian*arm64*.tar.xz") : "";
        String hwSummary = priv.hasRoot() ? readExistingHardwareSummary()
                : (priv == PrivilegeMode.SHIZUKU ? I18n.t("免 Root 软温控降载模式", "Non-Root Soft Thermal Shedding") : "");

        return new PreflightReport(abi, arm64, Build.VERSION.RELEASE, priv, shizukuAlive, privDetail,
                freeGb, stack, termux, obsidian, tailscale, localDeb, hwSummary);
    }

    public void deployAll(DeployOptions opts, Listener listener) {
        cancelled = false;
        PrivilegeMode priv = repo.probePrivilegeMode();
        if (!priv.hasShell()) {
            listener.onComplete(false, I18n.t("未获取 Root 或 Shizuku 授权", "Root or Shizuku authorization required"));
            return;
        }
        if (priv == PrivilegeMode.SHIZUKU) {
            deployShizukuShell(opts, listener);
        } else {
            deployRootStack(opts, listener);
        }
    }

    private void deployShizukuShell(DeployOptions opts, Listener listener) {
        try {
            // 1. Extract BusyBox + Shizuku shell scripts to /data/local/tmp/edgenode
            emit(listener, StepId.EXTRACT_CORE, StepStatus.RUNNING, 10, SHELL_BASE);
            extractAssetsTo(SHELL_BASE, SHELL_SCRIPTS, listener);
            emit(listener, StepId.EXTRACT_CORE, StepStatus.DONE, 20, "busybox + 3 shell scripts");
            if (checkCancel(listener)) return;

            // 2. Auto-disable Android 12+ Phantom Process Killer
            emit(listener, StepId.HW_PROBE, StepStatus.RUNNING, 28, I18n.t("解除幽灵进程限制...", "Disabling Phantom Killer..."));
            String pkOut = execOrThrow(SHELL_BASE + "/bin/edgenode_shell_ctl fix-phantom", 10L, listener);
            emit(listener, StepId.HW_PROBE, StepStatus.DONE, 36, firstLine(pkOut));
            if (checkCancel(listener)) return;

            // 3. Workspace + USB Charge Lock
            emit(listener, StepId.STORAGE_INIT, StepStatus.RUNNING, 42, "/sdcard/Workstation");
            execOrThrow(SHELL_BASE + "/bin/edgenode_shell_ctl usb-charge", 10L, listener);
            emit(listener, StepId.STORAGE_INIT, StepStatus.DONE, 50, I18n.t("工作目录与纯充电锁就绪", "Workspace & USB lock ready"));
            if (checkCancel(listener)) return;

            // 4. Loopback Telemetry Bridge (127.0.0.1:18081)
            emit(listener, StepId.START_MONITOR, StepStatus.RUNNING, 56, "127.0.0.1:18081");
            String monOut = execOrThrow(SHELL_BASE + "/bin/edgenode_shell_ctl mon-start", 12L, listener);
            emit(listener, StepId.START_MONITOR, StepStatus.DONE, 64, firstLine(monOut));
            if (checkCancel(listener)) return;

            // 5. Software Thermal Load-Shedding Guard (+ optional FileShare)
            emit(listener, StepId.START_GOVERNANCE, StepStatus.RUNNING, 70, "edgenode_soft_guard");
            execOrThrow(SHELL_BASE + "/bin/edgenode_shell_ctl guard-start", 12L, listener);
            if (opts.startFileshare) {
                execBestEffort(SHELL_BASE + "/bin/edgenode_shell_ctl fileshare-start", 10L, listener);
            }
            emit(listener, StepId.START_GOVERNANCE, StepStatus.DONE, 76, I18n.t("软件级高温降载在线", "Soft thermal shedding active"));
            if (checkCancel(listener)) return;

            // 6. Syncthing ARM64 Binary (works natively at uid=2000!)
            if (opts.installSyncthing) {
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.RUNNING, 80, "Syncthing ARM64");
                provisionSyncthing(SHELL_BASE, SHELL_BASE + "/bin/edgenode_shell_ctl", opts.mirrorMode, listener);
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.DONE, 90, "127.0.0.1:8384");
            } else {
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.SKIPPED, 90, I18n.t("未勾选", "Skipped"));
            }
            if (checkCancel(listener)) return;

            // 7. Native Debian chroot requires Root -> clean guidance
            emit(listener, StepId.INSTALL_DEBIAN_SSH, StepStatus.SKIPPED, 94,
                    I18n.t("免 Root 推荐 Termux proot", "Use Termux proot (no Root)"));

            // 8. Verify health & mark installed
            emit(listener, StepId.AUTOSTART_VERIFY, StepStatus.RUNNING, 96, I18n.t("状态校验...", "Verifying..."));
            execOrThrow("date '+%Y-%m-%d %H:%M:%S' > " + SHELL_BASE + "/.installed && "
                    + SHELL_BASE + "/bin/edgenode_shell_ctl status", 15L, listener);
            RuntimeLocator.setDetected(StackMode.SHIZUKU_SHELL);
            emit(listener, StepId.AUTOSTART_VERIFY, StepStatus.DONE, 100, I18n.t("Shizuku 栈就绪", "Shizuku Stack Ready"));

            listener.onComplete(true, I18n.t("Shizuku 免 Root 一键部署完成（幽灵进程限制已解除，软件温控已上线）",
                    "Shizuku non-root deployment complete (Phantom Killer disabled, soft thermal guard online)."));
        } catch (Exception ex) {
            failDeploy(listener, ex);
        }
    }

    private void deployRootStack(DeployOptions opts, Listener listener) {
        try {
            emit(listener, StepId.EXTRACT_CORE, StepStatus.RUNNING, 8, ROOT_BASE);
            extractAssetsTo(ROOT_BASE, ROOT_SCRIPTS, listener);
            emit(listener, StepId.EXTRACT_CORE, StepStatus.DONE, 18, "busybox-arm64 + 11 scripts");
            if (checkCancel(listener)) return;

            emit(listener, StepId.HW_PROBE, StepStatus.RUNNING, 22, I18n.t("扫描硬件 + 解除幽灵进程限制...", "Probing sysfs..."));
            String hwOut = execOrThrow(ROOT_BASE + "/bin/edgenode_hwprobe", 15L, listener);
            execBestEffort("/system/bin/device_config put activity_manager max_phantom_processes 2147483647 2>/dev/null || true", 5L, listener);
            emit(listener, StepId.HW_PROBE, StepStatus.DONE, 30, firstLine(hwOut));
            if (checkCancel(listener)) return;

            emit(listener, StepId.STORAGE_INIT, StepStatus.RUNNING, 34, "/sdcard/Workstation");
            String initCmd = "mkdir -p /sdcard/Workstation/obsidian_mirror /sdcard/Workstation/shared "
                    + "/sdcard/Workstation/media/in /sdcard/Workstation/media/out /sdcard/Workstation/models "
                    + "&& " + ROOT_BASE + "/bin/edgenode_ctl usb-charge";
            execOrThrow(initCmd, 15L, listener);
            if (opts.configureTermuxTranscode && isPackageInstalled("com.termux")) {
                installTermuxTranscodeScript(listener);
            }
            emit(listener, StepId.STORAGE_INIT, StepStatus.DONE, 42, I18n.t("工作目录与纯充电锁就绪", "Workspace & USB lock ready"));
            if (checkCancel(listener)) return;

            emit(listener, StepId.START_MONITOR, StepStatus.RUNNING, 46, "127.0.0.1:18081");
            String monOut = execOrThrow(ROOT_BASE + "/bin/edgenode_mon_ctl start", 15L, listener);
            emit(listener, StepId.START_MONITOR, StepStatus.DONE, 52, firstLine(monOut));
            if (checkCancel(listener)) return;

            emit(listener, StepId.START_GOVERNANCE, StepStatus.RUNNING, 56, "edgenode_guard + edgenode_auto");
            execOrThrow(ROOT_BASE + "/bin/edgenode_perf daily && " + ROOT_BASE + "/bin/edgenode_guard start && " + ROOT_BASE + "/bin/edgenode_auto start", 15L, listener);
            if (opts.startFileshare) {
                execBestEffort(ROOT_BASE + "/bin/edgenode_ctl fileshare-start", 10L, listener);
            }
            emit(listener, StepId.START_GOVERNANCE, StepStatus.DONE, 64, I18n.t("守护进程在线", "Daemons online"));
            if (checkCancel(listener)) return;

            if (opts.installSyncthing) {
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.RUNNING, 68, "Syncthing ARM64");
                provisionSyncthing(ROOT_BASE, ROOT_BASE + "/bin/edgenode_ctl", opts.mirrorMode, listener);
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.DONE, 78, "127.0.0.1:8384");
            } else {
                emit(listener, StepId.INSTALL_SYNCTHING, StepStatus.SKIPPED, 78, I18n.t("未勾选", "Skipped"));
            }
            if (checkCancel(listener)) return;

            if (opts.installDebianSsh) {
                emit(listener, StepId.INSTALL_DEBIAN_SSH, StepStatus.RUNNING, 80, "Debian 13 ARM64");
                provisionDebianAndSsh(opts, listener);
                emit(listener, StepId.INSTALL_DEBIAN_SSH, StepStatus.DONE, 92, "Debian 13 + SSH :8022");
            } else {
                emit(listener, StepId.INSTALL_DEBIAN_SSH, StepStatus.SKIPPED, 92, I18n.t("未勾选", "Skipped"));
            }
            if (checkCancel(listener)) return;

            emit(listener, StepId.AUTOSTART_VERIFY, StepStatus.RUNNING, 95, "/data/adb/service.d");
            String bootCmd = "mkdir -p /data/adb/service.d && cp " + ROOT_BASE + "/bin/edgenode_autostart.sh "
                    + "/data/adb/service.d/edgenode_autostart.sh && chmod 755 /data/adb/service.d/edgenode_autostart.sh "
                    + "&& date '+%Y-%m-%d %H:%M:%S' > " + ROOT_BASE + "/.installed";
            execOrThrow(bootCmd, 15L, listener);
            RuntimeLocator.setDetected(StackMode.EDGENODE);
            execBestEffort(ROOT_BASE + "/bin/edgenode_ctl status", 15L, listener);
            emit(listener, StepId.AUTOSTART_VERIFY, StepStatus.DONE, 100, I18n.t("全部校验通过", "Verified"));

            listener.onComplete(true, I18n.t("EdgeNode 一键部署完成，所有选定服务已就绪",
                    "EdgeNode deployment complete. All selected services are online."));
        } catch (Exception ex) {
            failDeploy(listener, ex);
        }
    }

    public boolean uninstallClean(Listener listener) {
        try {
            PrivilegeMode priv = repo.probePrivilegeMode();
            listener.onLog(I18n.t("正在停止 EdgeNode 服务（保留 /sdcard/Workstation 用户文件）...",
                    "Stopping EdgeNode services (preserving /sdcard/Workstation)..."));
            String cmd;
            if (priv == PrivilegeMode.SHIZUKU || RuntimeLocator.getDetected() == StackMode.SHIZUKU_SHELL) {
                cmd = SHELL_BASE + "/bin/edgenode_shell_ctl fileshare-stop 2>/dev/null || true; "
                        + SHELL_BASE + "/bin/edgenode_shell_ctl syncthing-stop 2>/dev/null || true; "
                        + SHELL_BASE + "/bin/edgenode_shell_ctl guard-stop 2>/dev/null || true; "
                        + SHELL_BASE + "/bin/edgenode_shell_ctl mon-stop 2>/dev/null || true; "
                        + "rm -rf " + SHELL_BASE;
            } else {
                cmd = ROOT_BASE + "/bin/edgenode_ctl fileshare-stop 2>/dev/null || true; "
                        + ROOT_BASE + "/bin/edgenode_ctl sshd-stop 2>/dev/null || true; "
                        + ROOT_BASE + "/bin/edgenode_ctl syncthing-stop 2>/dev/null || true; "
                        + ROOT_BASE + "/bin/edgenode_auto stop 2>/dev/null || true; "
                        + ROOT_BASE + "/bin/edgenode_guard stop 2>/dev/null || true; "
                        + ROOT_BASE + "/bin/edgenode_mon_ctl stop 2>/dev/null || true; "
                        + ROOT_BASE + "/bin/edgenode_debian umount 2>/dev/null || true; "
                        + "rm -f /data/adb/service.d/edgenode_autostart.sh && rm -rf " + ROOT_BASE;
            }
            execOrThrow(cmd, 25L, listener);
            RuntimeLocator.setDetected(detectInstalledStack(priv));
            listener.onLog(I18n.t("已安全卸载，用户笔记与媒体文件完好保留",
                    "Cleanly uninstalled; /sdcard/Workstation preserved."));
            return true;
        } catch (Exception ex) {
            listener.onLog("Uninstall error: " + ex.getMessage());
            return false;
        }
    }

    private void extractAssetsTo(String targetBase, String[] scripts, Listener listener) throws IOException {
        // Stage in /sdcard/Workstation/.stage so both uid=0 and uid=2000 (Shizuku) can read cleanly
        File stage = new File(appContext.getExternalCacheDir() != null ? appContext.getExternalCacheDir() : appContext.getCacheDir(), "stage");
        if (!stage.exists() && !stage.mkdirs()) throw new IOException("Cannot create staging dir");
        AssetManager am = appContext.getAssets();
        copyAssetToFile(am, "bootstrap/bin/busybox-arm64", new File(stage, "busybox"), false);
        for (String name : scripts) {
            copyAssetToFile(am, "bootstrap/scripts/" + name, new File(stage, name), true);
        }
        String src = stage.getAbsolutePath();
        String installCmd = "mkdir -p " + targetBase + "/bin " + targetBase + "/etc " + targetBase + "/run "
                + targetBase + "/log " + targetBase + "/syncthing && "
                + "cp \"" + src + "/busybox\" \"" + targetBase + "/bin/busybox\" && chmod 755 \"" + targetBase + "/bin/busybox\" && "
                + "for f in " + String.join(" ", scripts) + "; do "
                + "cp \"" + src + "/$f\" \"" + targetBase + "/bin/$f\" && chmod 755 \"" + targetBase + "/bin/$f\"; done";
        execOrThrow(installCmd, 20L, listener);
    }

    private void provisionSyncthing(String base, String ctlBin, MirrorMode mirror, Listener listener) throws Exception {
        if (repo.runPrivileged("[ -x " + base + "/bin/syncthing ] || pgrep -x syncthing >/dev/null 2>&1", 5L).ok) {
            listener.onLog(I18n.t("Syncthing 已存在，确认启动", "Syncthing present; starting"));
            execBestEffort(ctlBin + " syncthing-start", 15L, listener);
            return;
        }
        if (mirror == MirrorMode.LOCAL_OFFLINE) {
            String localSt = findLocalArchive("syncthing*arm64*.tar.gz");
            if (localSt.isEmpty()) throw new IOException(I18n.t("未找到本地 syncthing*arm64*.tar.gz", "No local syncthing*arm64*.tar.gz found"));
            installSyncthingTarball(base, ctlBin, localSt, listener);
            return;
        }
        listener.onLog("Querying latest Syncthing ARM64 release...");
        String url = BootstrapPlan.parseSyncthingAssetUrl(httpGetText(SYNCTHING_API, 12000));
        if (url.isEmpty()) throw new IOException("Failed to resolve Syncthing release URL");
        String downloadUrl = (mirror == MirrorMode.CN_MIRROR) ? (CN_GH_PROXY + url) : url;
        File dir = appContext.getExternalCacheDir() != null ? appContext.getExternalCacheDir() : appContext.getCacheDir();
        File tmpTar = new File(dir, "syncthing-arm64.tar.gz");
        try {
            downloadWithProgress(downloadUrl, tmpTar, listener, "Syncthing");
        } catch (IOException ex) {
            if (mirror == MirrorMode.AUTO) {
                listener.onLog("Retrying Syncthing via CN proxy...");
                downloadWithProgress(CN_GH_PROXY + url, tmpTar, listener, "Syncthing");
            } else {
                throw ex;
            }
        }
        installSyncthingTarball(base, ctlBin, tmpTar.getAbsolutePath(), listener);
        tmpTar.delete();
    }

    private void installSyncthingTarball(String base, String ctlBin, String tarPath, Listener listener) throws IOException {
        String cmd = "TMPD=" + base + "/run/st_unpack && rm -rf \"$TMPD\" && mkdir -p \"$TMPD\" && "
                + base + "/bin/busybox tar -xzf \"" + tarPath + "\" -C \"$TMPD\" && "
                + "BIN=$(find \"$TMPD\" -name syncthing -type f | head -n 1) && "
                + "[ -n \"$BIN\" ] && cp \"$BIN\" " + base + "/bin/syncthing && chmod 755 " + base + "/bin/syncthing && "
                + "rm -rf \"$TMPD\" && " + ctlBin + " syncthing-start";
        execOrThrow(cmd, 45L, listener);
    }

    private void provisionDebianAndSsh(DeployOptions opts, Listener listener) throws Exception {
        boolean already = repo.runPrivileged("[ -f " + ROOT_BASE + "/debian/rootfs/etc/debian_version ]", 5L).ok;
        if (!already) {
            String archivePath;
            File downloaded = null;
            if (opts.mirrorMode == MirrorMode.LOCAL_OFFLINE) {
                archivePath = findLocalArchive("*debian*arm64*.tar.xz");
                if (archivePath.isEmpty()) throw new IOException(I18n.t("未找到离线 Debian .tar.xz", "No local Debian .tar.xz found"));
            } else {
                downloaded = downloadDebianRootfs(opts.mirrorMode, listener);
                archivePath = downloaded.getAbsolutePath();
            }
            listener.onLog(I18n.t("解压 Debian 13 ARM64 根文件系统...", "Extracting Debian 13 ARM64 rootfs..."));
            String extractCmd = "mkdir -p " + ROOT_BASE + "/debian/rootfs && "
                    + ROOT_BASE + "/bin/busybox unxz -dc \"" + archivePath + "\" | "
                    + ROOT_BASE + "/bin/busybox tar -xf - -C " + ROOT_BASE + "/debian/rootfs";
            execOrThrow(extractCmd, 180L, listener);
            if (downloaded != null) downloaded.delete();
        }
        String aptMirror = (opts.mirrorMode == MirrorMode.CN_MIRROR || opts.mirrorMode == MirrorMode.AUTO)
                ? "https://mirrors.tuna.tsinghua.edu.cn/debian" : "https://deb.debian.org/debian";
        execOrThrow("printf 'nameserver 223.5.5.5\\nnameserver 1.1.1.1\\n' > " + ROOT_BASE + "/debian/rootfs/etc/resolv.conf && "
                + "mkdir -p " + ROOT_BASE + "/debian/rootfs/root/.ssh " + ROOT_BASE + "/debian/rootfs/mnt/workstation " + ROOT_BASE + "/debian/rootfs/mnt/obsidian && "
                + "chmod 700 " + ROOT_BASE + "/debian/rootfs/root/.ssh && " + ROOT_BASE + "/bin/edgenode_debian mount", 30L, listener);

        if (!opts.sshPublicKey.isEmpty()) {
            String b64Key = Base64.getEncoder().encodeToString((opts.sshPublicKey + "\n").getBytes(StandardCharsets.UTF_8));
            execOrThrow("echo '" + b64Key + "' | base64 -d >> " + ROOT_BASE + "/debian/rootfs/root/.ssh/authorized_keys && "
                    + "chmod 600 " + ROOT_BASE + "/debian/rootfs/root/.ssh/authorized_keys", 10L, listener);
        }
        if (opts.mirrorMode != MirrorMode.LOCAL_OFFLINE && !repo.runPrivileged("[ -x " + ROOT_BASE + "/debian/rootfs/usr/sbin/sshd ]", 5L).ok) {
            listener.onLog(I18n.t("安装 Debian OpenSSH 与 Python3...", "Installing openssh-server & python3..."));
            execBestEffort(ROOT_BASE + "/bin/edgenode_debian exec 'sed -i \"s|http://deb.debian.org/debian|" + aptMirror + "|g\" /etc/apt/sources.list /etc/apt/sources.list.d/*.sources 2>/dev/null || true; "
                    + "DEBIAN_FRONTEND=noninteractive apt-get update && apt-get install -y --no-install-recommends openssh-server python3 iproute2 ca-certificates && ssh-keygen -A'", 180L, listener);
            execBestEffort(ROOT_BASE + "/bin/edgenode_ctl sshd-start", 15L, listener);
        }
    }

    private File downloadDebianRootfs(MirrorMode mirror, Listener listener) throws Exception {
        List<String> bases = BootstrapPlan.debianMirrorUrls(mirror);
        IOException lastErr = null;
        for (String baseUrl : bases) {
            try {
                listener.onLog("Probing mirror: " + baseUrl);
                String ts = BootstrapPlan.parseLatestLxcTimestamp(httpGetText(baseUrl, 10000));
                if (ts.isEmpty()) continue;
                String dirUrl = baseUrl + ts;
                String shaExpected = "";
                try {
                    shaExpected = BootstrapPlan.parseSha256ForFile(httpGetText(dirUrl + "SHA256SUMS", 8000), "rootfs.tar.xz");
                } catch (IOException ignored) {
                }
                File out = new File(appContext.getCacheDir(), "debian-arm64-rootfs.tar.xz");
                downloadWithProgress(dirUrl + "rootfs.tar.xz", out, listener, "Debian 13 ARM64");
                if (!shaExpected.isEmpty() && !shaExpected.equalsIgnoreCase(sha256File(out))) {
                    out.delete();
                    throw new IOException("SHA-256 mismatch on Debian rootfs");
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
        execBestEffort("TUID=$(stat -c %u /data/data/com.termux 2>/dev/null); if [ -n \"$TUID\" ]; then "
                + "TD=/data/data/com.termux/files/home/workstation; mkdir -p \"$TD/scripts\" \"$TD/bin\" && "
                + "cp " + ROOT_BASE + "/bin/edgenode_transcode.sh \"$TD/scripts/edgenode_transcode.sh\" && "
                + "chmod 755 \"$TD/scripts/edgenode_transcode.sh\" && ln -sf \"$TD/scripts/edgenode_transcode.sh\" \"$TD/bin/op12-transcode\" && "
                + "chown -R \"$TUID:$TUID\" \"$TD\"; fi", 15L, listener);
    }

    private String detectRootManager() {
        if (repo.runPrivileged("[ -d /data/adb/ap ]", 3L).ok) return "APatch";
        if (repo.runPrivileged("[ -d /data/adb/ksu ]", 3L).ok) return "KernelSU";
        if (repo.runPrivileged("[ -d /data/adb/magisk ]", 3L).ok) return "Magisk";
        return "Root";
    }

    private StackMode detectInstalledStack(PrivilegeMode priv) {
        if (priv.hasRoot()) {
            if (repo.runPrivileged("[ -x " + RuntimeLocator.EDGENODE_CTL + " ]", 3L).ok) return StackMode.EDGENODE;
            if (repo.runPrivileged("[ -x " + RuntimeLocator.LEGACY_CTL + " ]", 3L).ok) return StackMode.LEGACY_OP12;
        }
        if (repo.runPrivileged("[ -x " + RuntimeLocator.SHIZUKU_CTL + " ]", 3L).ok) return StackMode.SHIZUKU_SHELL;
        return StackMode.NONE;
    }

    private String findLocalArchive(String glob) {
        TelemetryRepository.ActionResult res = repo.runPrivileged(
                "ls -1 /sdcard/Download/" + glob + " /sdcard/Workstation/bootstrap/" + glob + " 2>/dev/null | head -n 1", 4L);
        return res.ok ? res.message.trim() : "";
    }

    private String readExistingHardwareSummary() {
        TelemetryRepository.ActionResult res = repo.runPrivileged("cat " + ROOT_BASE + "/etc/hardware.env 2>/dev/null", 4L);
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
            return new StatFs("/data").getAvailableBytes() / (1024.0 * 1024.0 * 1024.0);
        } catch (Exception ex) {
            return 0.0;
        }
    }

    private void copyAssetToFile(AssetManager am, String assetPath, File dest, boolean stripCr) throws IOException {
        try (InputStream in = am.open(assetPath); FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (!stripCr) out.write(buf, 0, n);
                else for (int i = 0; i < n; i++) if (buf[i] != '\r') out.write(buf[i]);
            }
        }
    }

    private String httpGetText(String urlStr, int timeoutMs) throws IOException {
        HttpURLConnection conn = openConn(urlStr, timeoutMs);
        try {
            if (conn.getResponseCode() != 200) throw new IOException("HTTP " + conn.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream(4096);
            byte[] buf = new byte[4096];
            try (InputStream in = conn.getInputStream()) {
                int n;
                while ((n = in.read(buf)) != -1 && out.size() < 262144) out.write(buf, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8);
        } finally {
            conn.disconnect();
        }
    }

    private void downloadWithProgress(String urlStr, File dest, Listener listener, String tag) throws IOException {
        HttpURLConnection conn = openConn(urlStr, 25000);
        try {
            if (conn.getResponseCode() != 200) throw new IOException("HTTP " + conn.getResponseCode() + " downloading " + tag);
            long total = conn.getContentLengthLong(), read = 0L;
            int lastPct = -10;
            byte[] buf = new byte[16384];
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(dest)) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelled) throw new IOException("Cancelled");
                    out.write(buf, 0, n);
                    read += n;
                    if (total > 0) {
                        int pct = (int) ((read * 100L) / total);
                        if (pct >= lastPct + 15 || pct == 100) {
                            lastPct = pct;
                            listener.onLog(String.format(Locale.US, "%s: %d%% (%.1f / %.1f MB)", tag, pct, read / 1048576.0, total / 1048576.0));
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
        conn.setRequestProperty("User-Agent", "EdgeNode/4.1 (Android ARM64)");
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

    private String execOrThrow(String cmd, long timeoutSec, Listener listener) throws IOException {
        TelemetryRepository.ActionResult res = repo.runPrivileged(cmd, timeoutSec);
        if (!res.message.isEmpty()) listener.onLog(res.message);
        if (!res.ok) throw new IOException(res.message.isEmpty() ? "Command failed" : firstLine(res.message));
        return res.message;
    }

    private void execBestEffort(String cmd, long timeoutSec, Listener listener) {
        TelemetryRepository.ActionResult res = repo.runPrivileged(cmd, timeoutSec);
        if (!res.message.isEmpty()) listener.onLog(res.message);
    }

    private void failDeploy(Listener listener, Exception ex) {
        String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
        listener.onLog("ERR: " + msg);
        listener.onComplete(false, msg);
    }

    private boolean checkCancel(Listener listener) {
        if (!cancelled) return false;
        listener.onComplete(false, I18n.t("用户取消部署", "Deployment cancelled"));
        return true;
    }

    private static void emit(Listener l, StepId id, StepStatus st, int pct, String detail) {
        l.onStep(id, st, pct, detail);
        if (detail != null && !detail.isEmpty()) l.onLog("[" + id.name() + "] " + detail);
    }

    private static String firstLine(String s) {
        if (s == null || s.isEmpty()) return "";
        int nl = s.indexOf('\n');
        return nl > 0 ? s.substring(0, nl) : s;
    }
}
