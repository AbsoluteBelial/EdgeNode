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
import com.op12.workstation.domain.CleanupPlan;
import com.op12.workstation.domain.ReleaseChecker;
import com.op12.workstation.domain.BootstrapPlan.StepId;
import com.op12.workstation.domain.BootstrapPlan.StepStatus;
import com.op12.workstation.shizuku.ShizukuBridge;
import com.op12.workstation.util.I18n;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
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
            "edgenode_lib.sh", "edgenode_hwprobe", "edgenode_perf", "edgenode_guard", "edgenode_auto",
            "edgenode_debian", "edgenode_ctl", "edgenode_mon_probe", "edgenode_mon_cgi",
            "edgenode_mon_ctl", "edgenode_autostart.sh", "edgenode_transcode.sh"
    };
    private static final String[] SHELL_SCRIPTS = {
            "edgenode_lib.sh", "edgenode_shell_ctl", "edgenode_shell_probe", "edgenode_soft_guard"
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
        String abi = BootstrapPlan.primaryAbi(Build.SUPPORTED_ABIS);
        boolean arm64 = BootstrapPlan.supportsArm64(Build.SUPPORTED_ABIS);
        double freeGb = computeFreeDataGb();
        boolean ownerOk = repo.isOwnerProfile();
        PrivilegeMode priv = repo.probePrivilegeMode();
        boolean shizukuAlive = ShizukuBridge.isBinderAlive();

        String privDetail;
        if (!ownerOk) {
            privDetail = I18n.t("仅主用户支持部署与控制", "Owner profile required for deploy/control");
        } else if (priv == PrivilegeMode.ROOT) {
            privDetail = detectRootManager() + " (uid=0)";
        } else if (priv == PrivilegeMode.SHIZUKU) {
            privDetail = "Shizuku (ADB uid=" + ShizukuBridge.getServerUid() + ")";
        } else if (shizukuAlive) {
            privDetail = I18n.t("Shizuku 已运行（待授权）", "Shizuku running (tap Authorize)");
        } else {
            privDetail = I18n.t("未检测到 Root / Shizuku", "No Root or Shizuku");
        }

        BootstrapPlan.StackProbeResult probe = priv.hasShell()
                ? detectInstalledStackProbe(priv)
                : new BootstrapPlan.StackProbeResult(true, StackMode.NONE);
        StackMode stack = probe.ok ? probe.stack : StackMode.NONE;
        RuntimeLocator.setDetected(stack);
        repo.refreshPrivateId();

        boolean termux = isPackageInstalled("com.termux");
        boolean obsidian = isPackageInstalled("md.obsidian");
        boolean tailscale = isPackageInstalled("com.tailscale.ipn") || (priv.hasShell()
                && repo.runPrivileged("test -d /sys/class/net/tailscale0 || pgrep -x tailscaled >/dev/null", 3L).ok);
        String localDeb = priv.hasShell() ? findLocalArchive("*debian*arm64*.tar.xz") : "";
        String hwSummary = !probe.ok
                ? I18n.t("运行栈探测失败，已锁定部署与卸载以防误覆盖", "Runtime stack probe failed; deploy and removal locked")
                : stack == StackMode.LEGACY_OP12
                ? I18n.t("专用工作站服务由原脚本管理，已禁用通用部署和卸载", "Dedicated workstation scripts retained. Generic deploy and removal disabled.")
                : priv.hasRoot() ? readExistingHardwareSummary()
                : (priv == PrivilegeMode.SHIZUKU ? I18n.t("免 Root 软温控降载模式", "Non-Root Soft Thermal Shedding") : "");

        return new PreflightReport(abi, arm64, Build.VERSION.RELEASE, priv, shizukuAlive, privDetail,
                freeGb, stack, probe.ok, ownerOk, termux, obsidian, tailscale, localDeb, hwSummary);
    }

    public void deployAll(DeployOptions opts, Listener listener) {
        cancelled = false;
        if (!BootstrapPlan.supportsArm64(Build.SUPPORTED_ABIS)) {
            listener.onComplete(false, I18n.t("当前设备不支持 arm64-v8a，无法部署通用栈", "Device lacks arm64-v8a ABI support"));
            return;
        }
        if (computeFreeDataGb() < 2.0) {
            listener.onComplete(false, I18n.t("剩余存储不足 2.0 GB，已取消部署", "At least 2.0 GB free storage required"));
            return;
        }
        if (!repo.isOwnerProfile()) {
            listener.onComplete(false, I18n.t("仅主用户支持部署通用工作站栈", "Owner profile required"));
            return;
        }
        PrivilegeMode priv = repo.probePrivilegeMode();
        if (!priv.hasShell()) {
            listener.onComplete(false, I18n.t("未获取 Root 或 Shizuku 授权", "Root or Shizuku authorization required"));
            return;
        }
        StackMode expected = priv.hasRoot() ? StackMode.EDGENODE : StackMode.SHIZUKU_SHELL;
        BootstrapPlan.StackProbeResult probe = detectInstalledStackProbe(priv);
        if (!probe.ok) {
            listener.onComplete(false, I18n.t("运行栈探测失败或返回异常，已拒绝部署", "Stack probe failed or ambiguous; deploy aborted"));
            return;
        }
        StackMode stack = probe.stack;
        if ((stack != StackMode.NONE && stack != expected) || !runtimeOwnedOrFree(priv, stack)) {
            listener.onComplete(false, I18n.t("检测到专用栈或运行环境冲突，未变更设备", "Protected or conflicting runtime. No changes made."));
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
            emit(listener, StepId.EXTRACT_CORE, StepStatus.DONE, 20, "busybox + 4 shell scripts");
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
                execOrThrow(SHELL_BASE + "/bin/edgenode_shell_ctl fileshare-start", 10L, listener);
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
            verifyServices(StackMode.SHIZUKU_SHELL, opts);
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
            emit(listener, StepId.EXTRACT_CORE, StepStatus.DONE, 18, "busybox-arm64 + 12 scripts");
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
                execOrThrow(ROOT_BASE + "/bin/edgenode_ctl fileshare-start", 10L, listener);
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
            verifyServices(StackMode.EDGENODE, opts);
            execOrThrow(ROOT_BASE + "/bin/edgenode_ctl status", 15L, listener);
            String bootCmd = "mkdir -p /data/adb/service.d && cp " + ROOT_BASE + "/bin/edgenode_autostart.sh "
                    + "/data/adb/service.d/edgenode_autostart.sh && chmod 755 /data/adb/service.d/edgenode_autostart.sh "
                    + "&& date '+%Y-%m-%d %H:%M:%S' > " + ROOT_BASE + "/.installed";
            execOrThrow(bootCmd, 15L, listener);
            RuntimeLocator.setDetected(StackMode.EDGENODE);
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
            BootstrapPlan.StackProbeResult probe = detectInstalledStackProbe(priv);
            StackMode stack = probe.ok ? probe.stack : StackMode.NONE;
            if (!priv.hasShell() || !probe.ok || stack != (priv.hasRoot() ? StackMode.EDGENODE : StackMode.SHIZUKU_SHELL)
                    || !runtimeOwnedOrFree(priv, stack)) {
                throw new IOException(I18n.t("仅允许卸载已确认归属的通用栈", "Unmanaged or mismatched runtime"));
            }
            execOrThrow(CleanupPlan.command(stack), 60L, listener);
            BootstrapPlan.StackProbeResult post = detectInstalledStackProbe(priv);
            RuntimeLocator.setDetected(post.ok ? post.stack : StackMode.NONE);
            repo.refreshPrivateId();
            listener.onLog(I18n.t("已安全卸载，用户笔记与媒体文件完好保留",
                    "Cleanly uninstalled; /sdcard/Workstation preserved."));
            return true;
        } catch (Exception ex) {
            listener.onLog("Uninstall error: " + ex.getMessage());
            return false;
        }
    }

    private void extractAssetsTo(String targetBase, String[] scripts, Listener listener) throws IOException {
        // Stage in external cache dir (fallback to app cache dir) before copying into targetBase
        File stage = new File(appContext.getExternalCacheDir() != null ? appContext.getExternalCacheDir() : appContext.getCacheDir(), "stage");
        if (!stage.exists() && !stage.mkdirs()) throw new IOException("Cannot create staging dir");
        AssetManager am = appContext.getAssets();
        copyAssetToFile(am, "bootstrap/bin/busybox-arm64", new File(stage, "busybox"), false);
        for (String name : scripts) {
            copyAssetToFile(am, "bootstrap/scripts/" + name, new File(stage, name), true);
        }
        String src = stage.getAbsolutePath();
        String installCmd = BootstrapPlan.extractAssetsCommand(src, targetBase, scripts);
        execOrThrow(installCmd, 20L, listener);
    }

    private void provisionSyncthing(String base, String ctlBin, MirrorMode mirror, Listener listener) throws Exception {
        if (repo.runPrivileged("[ -x " + base + "/bin/syncthing ]", 5L).ok) {
            listener.onLog(I18n.t("Syncthing 已存在，确认启动", "Syncthing present; starting"));
            execOrThrow(ctlBin + " syncthing-start", 15L, listener);
            return;
        }
        if (mirror == MirrorMode.LOCAL_OFFLINE) {
            String localSt = findLocalArchive("syncthing*arm64*.tar.gz");
            if (localSt.isEmpty()) throw new IOException(I18n.t("未找到本地 syncthing*arm64*.tar.gz", "No local syncthing*arm64*.tar.gz found"));
            verifyOffline(base, localSt, listener);
            installSyncthingTarball(base, ctlBin, localSt, listener);
            return;
        }
        listener.onLog("Querying latest Syncthing ARM64 release...");
        String release = httpGetText(SYNCTHING_API, 12000);
        String url = BootstrapPlan.parseSyncthingAssetUrl(release);
        String expected = ReleaseChecker.digestForAsset(release, url);
        if (expected.isEmpty()) throw new IOException("Missing Syncthing SHA-256");
        if (url.isEmpty()) throw new IOException("Failed to resolve Syncthing release URL");
        String downloadUrl = (mirror == MirrorMode.CN_MIRROR) ? (CN_GH_PROXY + url) : url;
        File dir = appContext.getExternalCacheDir() != null ? appContext.getExternalCacheDir() : appContext.getCacheDir();
        File tmpTar = new File(dir, "syncthing-arm64.tar.gz");
        try {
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
            if (!expected.equalsIgnoreCase(HttpTransfer.sha256(tmpTar))) {
                throw new IOException("Syncthing SHA-256 mismatch");
            }
            installSyncthingTarball(base, ctlBin, tmpTar.getAbsolutePath(), listener);
        } finally {
            tmpTar.delete();
        }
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
            try {
                if (opts.mirrorMode == MirrorMode.LOCAL_OFFLINE) {
                    archivePath = findLocalArchive("*debian*arm64*.tar.xz");
                    if (archivePath.isEmpty()) throw new IOException(I18n.t("未找到离线 Debian .tar.xz", "No local Debian .tar.xz found"));
                    verifyOffline(ROOT_BASE, archivePath, listener);
                } else {
                    downloaded = downloadDebianRootfs(opts.mirrorMode, listener);
                    archivePath = downloaded.getAbsolutePath();
                }
                listener.onLog(I18n.t("解压 Debian 13 ARM64 根文件系统...", "Extracting Debian 13 ARM64 rootfs..."));
                String extractCmd = "mkdir -p " + ROOT_BASE + "/debian/rootfs && "
                        + ROOT_BASE + "/bin/busybox unxz -dc \"" + archivePath + "\" | "
                        + ROOT_BASE + "/bin/busybox tar -xf - -C " + ROOT_BASE + "/debian/rootfs";
                execOrThrow(extractCmd, 180L, listener);
            } finally {
                if (downloaded != null) downloaded.delete();
            }
        }
        String aptMirror = (opts.mirrorMode == MirrorMode.CN_MIRROR || opts.mirrorMode == MirrorMode.AUTO)
                ? "https://mirrors.tuna.tsinghua.edu.cn/debian" : "https://deb.debian.org/debian";
        execOrThrow("printf 'nameserver 223.5.5.5\\nnameserver 1.1.1.1\\n' > " + ROOT_BASE + "/debian/rootfs/etc/resolv.conf && "
                + "mkdir -p " + ROOT_BASE + "/debian/rootfs/root/.ssh " + ROOT_BASE + "/debian/rootfs/mnt/workstation " + ROOT_BASE + "/debian/rootfs/mnt/obsidian && "
                + "chmod 700 " + ROOT_BASE + "/debian/rootfs/root/.ssh && "
                + ROOT_BASE + "/bin/edgenode_debian exec 'test -r /etc/debian_version && test -r /proc/uptime && test -d /mnt/workstation'", 30L, listener);

        if (!opts.sshPublicKey.isEmpty()) {
            String b64Key = Base64.getEncoder().encodeToString((opts.sshPublicKey + "\n").getBytes(StandardCharsets.UTF_8));
            execOrThrow("echo '" + b64Key + "' | base64 -d >> " + ROOT_BASE + "/debian/rootfs/root/.ssh/authorized_keys && "
                    + "chmod 600 " + ROOT_BASE + "/debian/rootfs/root/.ssh/authorized_keys", 10L, listener);
        }
        if (opts.mirrorMode != MirrorMode.LOCAL_OFFLINE && !repo.runPrivileged("[ -x " + ROOT_BASE + "/debian/rootfs/usr/sbin/sshd ]", 5L).ok) {
            listener.onLog(I18n.t("安装 Debian OpenSSH 与 Python3...", "Installing openssh-server & python3..."));
            // policy-rc.d exit 101 prevents dpkg postinst from auto-starting an unmanaged sshd inside the transient chroot.
            execOrThrow(BootstrapPlan.debianAptProvisionCommand(ROOT_BASE, aptMirror), 180L, listener);
        }
        execOrThrow(ROOT_BASE + "/bin/edgenode_ctl sshd-start", 15L, listener);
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
                String shaExpected = BootstrapPlan.parseSha256ForFile(httpGetText(dirUrl + "SHA256SUMS", 8000), "rootfs.tar.xz");
                if (!shaExpected.matches("[A-Fa-f0-9]{64}")) throw new IOException("Missing rootfs SHA-256");
                File out = new File(appContext.getCacheDir(), "debian-arm64-rootfs.tar.xz");
                downloadWithProgress(dirUrl + "rootfs.tar.xz", out, listener, "Debian 13 ARM64");
                if (!shaExpected.equalsIgnoreCase(HttpTransfer.sha256(out))) {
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

    private void installTermuxTranscodeScript(Listener listener) throws IOException {
        execOrThrow("TUID=$(stat -c %u /data/data/com.termux 2>/dev/null); if [ -n \"$TUID\" ]; then "
                + "TD=/data/data/com.termux/files/home/workstation; mkdir -p \"$TD/scripts\" \"$TD/bin\" && "
                + "cp " + ROOT_BASE + "/bin/edgenode_transcode.sh \"$TD/scripts/edgenode_transcode.sh\" && "
                + "chmod 755 \"$TD/scripts/edgenode_transcode.sh\" && if [ ! -e \"$TD/bin/op12-transcode\" ]; then ln -s \"$TD/scripts/edgenode_transcode.sh\" \"$TD/bin/op12-transcode\"; fi && "
                + "chown \"$TUID:$TUID\" \"$TD\" \"$TD/scripts\" \"$TD/bin\" \"$TD/scripts/edgenode_transcode.sh\"; fi", 15L, listener);
    }

    private String detectRootManager() {
        if (repo.runPrivileged("[ -d /data/adb/ap ]", 3L).ok) return "APatch";
        if (repo.runPrivileged("[ -d /data/adb/ksu ]", 3L).ok) return "KernelSU";
        if (repo.runPrivileged("[ -d /data/adb/magisk ]", 3L).ok) return "Magisk";
        return "Root";
    }

    public BootstrapPlan.StackProbeResult detectInstalledStackProbe(PrivilegeMode priv) {
        if (!priv.hasShell()) return new BootstrapPlan.StackProbeResult(false, StackMode.NONE);
        String cmd = "if [ -e " + RuntimeLocator.LEGACY_CTL + " ] || [ -e /data/adb/service.d/op12_ws_autostart.sh ]; then echo LEGACY_OP12; "
                + "elif [ -x " + RuntimeLocator.EDGENODE_CTL + " ]; then echo EDGENODE; "
                + "elif [ -x " + RuntimeLocator.SHIZUKU_CTL + " ]; then echo SHIZUKU_SHELL; else echo NONE; fi";
        TelemetryRepository.ActionResult r = repo.runPrivileged(cmd, 4L);
        return BootstrapPlan.parseStackProbeOutput(r.ok, r.message);
    }

    public StackMode detectInstalledStack(PrivilegeMode priv) {
        BootstrapPlan.StackProbeResult res = detectInstalledStackProbe(priv);
        return res.ok ? res.stack : StackMode.NONE;
    }

    private void verifyServices(StackMode stack, DeployOptions opts) throws IOException {
        String raw = repo.bridgePayload();
        com.op12.workstation.model.TelemetrySnapshot s =
                TelemetryParser.parse(raw, "verify", System.currentTimeMillis());
        if (!BootstrapPlan.hasExactStackLine(raw, stack) || !s.guardRunning
                || (stack == StackMode.EDGENODE && (!s.autoRunning || (opts.installDebianSsh && ("not installed".equals(s.debianVersion) || !s.sshdRunning))))
                || (opts.installSyncthing && !s.syncthingRunning) || (opts.startFileshare && !s.fileshareRunning)) {
            throw new IOException(I18n.t("服务自检未通过，未标记部署成功", "Runtime health verification failed"));
        }
    }

    private boolean runtimeOwnedOrFree(PrivilegeMode priv, StackMode stack) {
        String base = priv.hasRoot() ? ROOT_BASE : SHELL_BASE;
        String other = priv.hasRoot() ? SHELL_BASE : ROOT_BASE;
        // Accept either .installed (verified complete) or .managed (written in Step 1) so partial
        // deploy failures can still be retried or cleanly uninstalled without touching foreign dirs.
        String ownedMarker = "([ -f " + base + "/.installed ] && [ ! -L " + base + "/.installed ])"
                + " || ([ -f " + base + "/.managed ] && [ ! -L " + base + "/.managed ])";
        String check = "[ ! -e " + RuntimeLocator.LEGACY_CTL + " ] && [ ! -e /data/adb/service.d/op12_ws_autostart.sh ]"
                + " && [ ! -L " + base + " ] && [ ! -e " + other + " ] && [ ! -L " + base + "/bin ]"
                + (stack == StackMode.NONE ? " && [ ! -e " + base + " ]" : " && { " + ownedMarker + "; }");
        if (!repo.runPrivileged(check, 5L).ok) return false;
        try {
            String raw = repo.bridgePayload();
            return stack != StackMode.NONE && (BootstrapPlan.hasExactStackLine(raw, stack)
                    || (!BootstrapPlan.hasAnyStackLine(raw) && priv.hasRoot()
                    && repo.runPrivileged("test -f " + base + "/run/mon.pid && grep -q edgenode_mon_cgi /proc/$(cat " + base + "/run/mon.pid)/cmdline", 4L).ok));
        } catch (java.net.ConnectException absent) {
            return true;
        } catch (IOException unknown) {
            return false;
        }
    }

    private void verifyOffline(String base, String archive, Listener listener) throws IOException {
        if (!archive.matches("/sdcard/(Download|Workstation/bootstrap)/[a-zA-Z0-9_.+-]+")) {
            throw new IOException("Unexpected offline archive path");
        }
        String path = "'" + archive + "'";
        execOrThrow("sum=$(cut -c1-64 " + path + ".sha256) && [ -n \"$sum\" ] && "
                + "actual=$(" + base + "/bin/busybox sha256sum " + path + ") && "
                + "[ \"${actual%% *}\" = \"$sum\" ] || { echo 'Offline SHA-256 check failed'; exit 1; }", 90L, listener);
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
        if (env.isEmpty()) return "";
        boolean hasBypass = !env.getOrDefault("BYPASS_NODE", "").isEmpty();
        boolean hasShellZone = !env.getOrDefault("SHELL_ZONE", "").isEmpty();
        if (hasBypass) {
            return I18n.t("硬件限充 + 温控保护已配置", "Hardware charge limit & thermal guard configured");
        }
        if (hasShellZone) {
            return I18n.t("温控软限频保护已配置", "Thermal soft-cap guard configured");
        }
        return "";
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

    private static final String HTTP_UA = "EdgeNode/4.1 (Android ARM64)";

    private String httpGetText(String urlStr, int timeoutMs) throws IOException {
        return HttpTransfer.getText(urlStr, timeoutMs, HTTP_UA, null, 262144);
    }

    private void downloadWithProgress(String urlStr, File dest, Listener listener, String tag) throws IOException {
        int[] lastPct = new int[]{-10};
        HttpTransfer.downloadAtomic(urlStr, dest, 25000, HTTP_UA, null, () -> cancelled, (read, total) -> {
            int pct = (int) ((read * 100L) / total);
            if (pct >= lastPct[0] + 15 || pct == 100) {
                lastPct[0] = pct;
                listener.onLog(String.format(Locale.US, "%s: %d%% (%.1f / %.1f MB)", tag, pct, read / 1048576.0, total / 1048576.0));
            }
        });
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
