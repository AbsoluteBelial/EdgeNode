package com.op12.workstation.data;

import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.model.DebianTaskSummary;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.shizuku.ShizukuBridge;
import com.op12.workstation.util.I18n;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

public final class TelemetryRepository {
    private static final String LOOPBACK_STATUS_URL = "http://127.0.0.1:18081/status";
    private static final int CONNECT_TIMEOUT_MS = 1200;
    private static final int READ_TIMEOUT_MS = 4000;
    private static final long DEFAULT_TIMEOUT_SEC = 10L;
    private static final long LONG_TIMEOUT_SEC = 35L;
    private static final int MAX_OUTPUT_BYTES = 16384;

    public static final class ActionResult {
        public final boolean ok;
        public final String message;

        public ActionResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private volatile String privateSyncId = "";
    private volatile String privateTailscaleIp = "";
    private volatile BootstrapPlan.StackMode privateIdentityStack = BootstrapPlan.StackMode.NONE;
    private volatile long lastPrivateIpProbeMs = 0L;
    private static final long PRIVATE_IP_PROBE_TTL_MS = 15_000L;
    private volatile boolean useSu;
    private volatile PrivilegeMode privilegeMode = PrivilegeMode.NONE;

    private static String ctlBinFor(BootstrapPlan.StackMode stack) {
        return RuntimeLocator.ctlBin(stack);
    }

    private static String debianBinFor(BootstrapPlan.StackMode stack) {
        return RuntimeLocator.debianBin(stack);
    }

    private static String resolveAllowedCommand(
            String actionKey, BootstrapPlan.StackMode stack, boolean privateNsCapable) {
        if (actionKey == null || stack == null || stack == BootstrapPlan.StackMode.NONE) {
            return null;
        }
        String ctl = ctlBinFor(stack);
        if (ctl == null) return null;
        String deb = debianBinFor(stack);
        boolean legacy = stack == BootstrapPlan.StackMode.LEGACY_OP12;
        if (ServiceActionPolicy.isDebianHostAction(actionKey)) {
            return ServiceActionPolicy.resolveDebianCommand(actionKey, stack, deb, privateNsCapable);
        }
        return switch (actionKey) {
            case "perf:daily" -> ctl + " unlock && " + ctl + " daily";
            case "perf:workstation" -> ctl + " lock workstation";
            case "perf:powersave" -> ctl + " lock powersave";
            case "perf:unlock" -> ctl + " unlock";
            case "usb:reset" -> ctl + " usb-charge";

            case "svc:fileshare-start" -> ctl + " fileshare-start";
            case "svc:fileshare-stop" -> ctl + " fileshare-stop";
            case "svc:sshd-start" -> stack == BootstrapPlan.StackMode.SHIZUKU_SHELL ? null : (ctl + " sshd-start");
            case "svc:sshd-stop" -> stack == BootstrapPlan.StackMode.SHIZUKU_SHELL ? null : (ctl + " sshd-stop");
            case "svc:sshd-restart" -> stack == BootstrapPlan.StackMode.SHIZUKU_SHELL ? null
                    : (legacy ? (ctl + " sshd-restart") : (ctl + " sshd-stop && " + ctl + " sshd-start"));
            case "svc:syncthing-start" -> ctl + " syncthing-start";
            case "svc:syncthing-stop" -> ctl + " syncthing-stop";
            case "svc:syncthing-restart" -> legacy ? (ctl + " syncthing-restart") : (ctl + " syncthing-stop && " + ctl + " syncthing-start");
            case "svc:auto-start" -> ctl + " auto-start";
            case "svc:auto-stop" -> ctl + " auto-stop";

            case "watch:pause" -> watchGuard(ctl + " watch-pause");
            case "watch:resume" -> watchGuard(ctl + " watch-resume");
            case "watch:observe" -> watchGuard(ctl + " watch-observe");
            case "watch:enforce" -> watchGuard(ctl + " watch-enforce");
            case "watch:events" -> watchGuard(ctl + " watch-events 30");
            case "watch:recover:auto" -> watchGuard(ctl + " watch-recover auto");
            case "watch:recover:ssh" -> watchGuard(ctl + " watch-recover ssh");
            case "watch:recover:sync" -> watchGuard(ctl + " watch-recover sync");

            case "tcq:probe" -> tcqGuard(ctl + " tcq-probe");
            case "tcq:reconcile" -> tcqGuard(ctl + " tcq-reconcile");

            case "deb:task-selftest" -> ctl + " debtask-submit --template selftest";
            case "deb:task-list" -> ctl + " debtask-list";
            case "deb:notes-clear" -> ctl + " debtask-notes-clear";
            case "deb:media-report" -> tcqGuard("META=\"media_meta_$(date +%s)_$$.json\"; "
                    + ctl + " tcq-probe-manifest --out /data/adb/ap/debtask/media_meta/\"$META\" && "
                    + ctl + " debtask-submit --template media_report --src-root /data/adb/ap/debtask/media_meta --files \"$META\" --args-json \"{\\\"meta_file\\\":\\\"$META\\\"}\"");

            case "obs:recent-notes" -> "find /sdcard/Workstation/obsidian_mirror -type f -name '*.md' -exec ls -lt {} + 2>/dev/null | head -n 12";
            case "fileshare:list" -> "ls -lh /sdcard/Workstation/shared 2>/dev/null || echo '(empty)'";
            case "media:list" -> "echo '=== media/in ==='; ls -lh /sdcard/Workstation/media/in 2>/dev/null; echo '=== media/out ==='; ls -lh /sdcard/Workstation/media/out 2>/dev/null";

            case "sys:doctor" -> ctl + " status";
            case "sys:top" -> "echo '=== TOP CPU ==='; top -b -n 1 -m 10 -s 2 -o PID,%CPU,RES,NAME 2>/dev/null | head -n 16; echo '=== LISTEN PORTS ==='; ss -tln 2>/dev/null | head -n 12";
            case "log:auto" -> {
                String p = RuntimeLocator.autoLogPath(stack);
                yield p == null ? null : ("tail -n 18 " + p + " 2>/dev/null || echo 'No scheduler log'");
            }
            case "log:guard" -> {
                String p = RuntimeLocator.guardLogPath(stack);
                yield p == null ? null : ("tail -n 18 " + p + " 2>/dev/null || echo 'No thermal log'");
            }
            case "log:syncthing" -> {
                String p = RuntimeLocator.syncthingLogPath(stack);
                yield p == null ? null : ("tail -n 16 " + p + " 2>/dev/null || echo 'No syncthing log'");
            }
            default -> null;
        };
    }

    public boolean isOwnerProfile() {
        return ownerProfile();
    }

    private static boolean ownerProfile() {
        return android.os.Process.myUserHandle().equals(android.os.UserHandle.getUserHandleForUid(0));
    }

    public synchronized PrivilegeMode probePrivilegeMode() {
        if (!ownerProfile()) {
            clearPrivateIdentity();
            return privilegeMode = PrivilegeMode.NONE;
        }
        ActionResult suRes = runSuCommand("id", 4L);
        if (suRes.ok && suRes.message.contains("uid=0")) {
            useSu = true;
            privilegeMode = PrivilegeMode.ROOT;
            return privilegeMode;
        }
        useSu = false;
        if (ShizukuBridge.isPermissionGranted()) {
            privilegeMode = ShizukuBridge.getServerUid() == 0 ? PrivilegeMode.ROOT : PrivilegeMode.SHIZUKU;
            return privilegeMode;
        }
        clearPrivateIdentity();
        privilegeMode = PrivilegeMode.NONE;
        return privilegeMode;
    }

    public PrivilegeMode getPrivilegeMode() {
        return privilegeMode;
    }

    private void clearPrivateIdentity() {
        privateSyncId = "";
        privateTailscaleIp = "";
        privateIdentityStack = BootstrapPlan.StackMode.NONE;
        lastPrivateIpProbeMs = 0L;
    }

    public void refreshPrivateId() {
        BootstrapPlan.StackMode stack = RuntimeLocator.getDetected();
        if (!ownerProfile() || !privilegeMode.hasShell() || stack == BootstrapPlan.StackMode.NONE) {
            clearPrivateIdentity();
            return;
        }
        if (privateIdentityStack != stack) {
            clearPrivateIdentity();
        }
        String file = switch (stack) {
            case LEGACY_OP12 -> "/data/adb/ap/run/syncthing_id.cache";
            case EDGENODE -> RuntimeLocator.EDGENODE_ROOT + "/run/syncthing_id.cache";
            case SHIZUKU_SHELL -> RuntimeLocator.SHIZUKU_ROOT + "/run/syncthing_id.cache";
            default -> "";
        };
        if (file.isEmpty()) {
            clearPrivateIdentity();
            return;
        }
        ActionResult r = runPrivileged("cat " + file + " 2>/dev/null", 3L);
        privateSyncId = r.ok && r.message.trim().matches("[A-Z2-7]{7}(-[A-Z2-7]{7}){7}") ? r.message.trim() : "";
        refreshPrivateTailscaleIp(stack, true);
        privateIdentityStack = stack;
    }

    private void refreshPrivateTailscaleIp(BootstrapPlan.StackMode stack, boolean force) {
        if (!ownerProfile() || !privilegeMode.hasShell() || stack == BootstrapPlan.StackMode.NONE) {
            privateTailscaleIp = "";
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && (now - lastPrivateIpProbeMs) < PRIVATE_IP_PROBE_TTL_MS && !privateTailscaleIp.isEmpty()) {
            return;
        }
        lastPrivateIpProbeMs = now;
        ActionResult r = runPrivileged(
                "ip -4 addr show tailscale0 2>/dev/null | awk '/inet /{split($2,a,\"/\"); print a[1]; exit}'", 3L);
        privateTailscaleIp = r.ok ? ServiceActionPolicy.normalizeIpv4(r.message) : "";
    }

    private TelemetrySnapshot parseChecked(String raw, String transport) throws IOException {
        if (!raw.contains("BATT_CAP=") || !raw.contains("UPTIME=") || !raw.contains("PERF_MODE=")) {
            throw new IOException("Incomplete telemetry");
        }
        BootstrapPlan.StackMode expected = RuntimeLocator.getDetected();
        if (expected != BootstrapPlan.StackMode.NONE && BootstrapPlan.hasAnyStackLine(raw)
                && !BootstrapPlan.hasExactStackLine(raw, expected)) {
            throw new IOException("Runtime mismatch");
        }
        boolean privAuth = ownerProfile() && privilegeMode.hasShell() && expected != BootstrapPlan.StackMode.NONE;
        if (!privAuth || privateIdentityStack != expected) {
            clearPrivateIdentity();
        } else {
            boolean tsReportedDown = raw.contains("TS_UP=0");
            boolean tsReportedUp = raw.contains("TS_UP=1") || hasLegacyValidTsIp(raw);
            if (tsReportedDown) {
                privateTailscaleIp = "";
            } else if (tsReportedUp) {
                refreshPrivateTailscaleIp(expected, false);
            } else {
                privateTailscaleIp = "";
            }
        }
        String sanitized = TelemetryParser.sanitizeTelemetryPayload(raw, privAuth, privateSyncId, privateTailscaleIp);
        return TelemetryParser.parse(sanitized, transport, System.currentTimeMillis());
    }

    private static boolean hasLegacyValidTsIp(String raw) {
        for (String line : raw.split("\\r?\\n")) {
            if (line.startsWith("TS_IP=")) {
                return !ServiceActionPolicy.normalizeIpv4(line.substring(6)).isEmpty();
            }
        }
        return false;
    }

    public TelemetrySnapshot fetchSnapshot() throws IOException {
        IOException loopbackErr = null;
        try {
            String raw = bridgePayload();
            if (!raw.isEmpty()) {
                return parseChecked(raw, "loopback:18081");
            }
        } catch (IOException ex) {
            loopbackErr = ex;
        }

        if (privilegeMode.hasShell()) {
            BootstrapPlan.StackMode detected = RuntimeLocator.getDetected();
            String probePath = RuntimeLocator.probeBin(detected);
            if (probePath != null && !probePath.isEmpty()) {
                ActionResult direct = runPrivileged(probePath, DEFAULT_TIMEOUT_SEC);
                if (direct.ok && !direct.message.isEmpty()) {
                    return parseChecked(direct.message, privilegeMode == PrivilegeMode.SHIZUKU ? "shizuku-direct" : "su-direct");
                }
            }
        }

        String detail = loopbackErr != null ? loopbackErr.getMessage() : "Empty payload";
        throw new IOException(I18n.t("遥测桥接 (127.0.0.1:18081) 离线：", "Telemetry bridge offline: ") + detail);
    }

    public ActionResult runPrivileged(String command, long timeoutSec) {
        if (!ownerProfile() || !privilegeMode.hasShell()) {
            return new ActionResult(false, I18n.t("只读模式", "Read-only mode"));
        }
        // Never replay a failed mutation through a second privileged transport.
        if (useSu) {
            return runSuCommand(command, timeoutSec);
        }
        if (!ShizukuBridge.isPermissionGranted()) return new ActionResult(false, "Shizuku offline");
        ShizukuBridge.ExecResult sr = ShizukuBridge.exec(command, timeoutSec);
        return new ActionResult(sr.ok, sr.output);
    }

    private static String watchGuard(String cmd) {
        return "[ -x /data/adb/ap/bin/op12_watch ] || { echo 'OP12 v4.4 watchdog backend not installed' >&2; exit 1; }; " + cmd;
    }

    private static String tcqGuard(String cmd) {
        return "[ -x /data/adb/ap/bin/op12_tcq ] || { echo 'OP12 v4.5 transcode queue backend not installed' >&2; exit 1; }; " + cmd;
    }

    private ActionResult checkOp12RootBackend(String featureZh, String featureEn) {
        if (!ownerProfile() || privilegeMode != PrivilegeMode.ROOT) {
            return new ActionResult(false, I18n.t(featureZh + "需要主用户 Root 授权", featureEn + " requires Owner Root"));
        }
        if (RuntimeLocator.getDetected() != BootstrapPlan.StackMode.LEGACY_OP12) {
            return new ActionResult(false, I18n.t(featureZh + "仅支持 OP12 专用运行栈", featureEn + " requires OP12 dedicated runtime"));
        }
        return null;
    }

    public ActionResult fetchTranscodeInputs() {
        ActionResult err = checkOp12RootBackend("读取媒体输入", "Listing media inputs");
        if (err != null) return err;
        return runPrivileged(tcqGuard(RuntimeLocator.LEGACY_CTL + " tcq-inputs"), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult fetchTranscodeJobs(int offset, int limit) {
        ActionResult err = checkOp12RootBackend("读取转码队列", "Listing transcode queue");
        if (err != null) return err;
        int safeOff = Math.max(0, offset);
        int safeLim = Math.max(1, Math.min(50, limit));
        ActionResult res = runPrivileged(tcqGuard(RuntimeLocator.LEGACY_CTL
                + " tcq-list --offset " + safeOff + " --limit " + safeLim + " --max-bytes 12288"), DEFAULT_TIMEOUT_SEC);
        if (!res.ok) return res;
        if (res.message == null || !res.message.contains("TOTAL=")
                || (res.message.contains("TRUNCATED=") && !res.message.contains("END=1"))) {
            return new ActionResult(false, I18n.t("队列返回不完整或已截断，请重试", "Queue response incomplete or truncated"));
        }
        return res;
    }

    public ActionResult submitTranscodeBatch(java.util.List<String> fileNames, String codec, String bitrate,
                                             String scale, boolean allowSw, String idempotencyKey) {
        ActionResult err = checkOp12RootBackend("提交转码任务", "Submitting transcode jobs");
        if (err != null) return err;
        if (fileNames == null || fileNames.isEmpty()) {
            return new ActionResult(false, I18n.t("请先选择至少一个输入视频", "Select at least one input video"));
        }
        if (codec == null || !codec.matches("hevc|h264|hevc_sw|h264_sw")) {
            return new ActionResult(false, I18n.t("不支持的编码格式", "Unsupported codec"));
        }
        if (bitrate == null || !bitrate.matches("[1-9][0-9]{0,5}[kKmM]")) {
            return new ActionResult(false, I18n.t("无效码率参数", "Invalid bitrate"));
        }
        if (scale == null || !scale.matches("keep|1080p|720p")) {
            return new ActionResult(false, I18n.t("无效分辨率参数", "Invalid scale"));
        }
        StringBuilder b64List = new StringBuilder();
        for (String name : fileNames) {
            if (name == null || name.isEmpty() || name.contains("/") || name.contains("..")) {
                return new ActionResult(false, I18n.t("非法输入文件名", "Invalid input filename"));
            }
            if (b64List.length() > 0) b64List.append(',');
            b64List.append(b64Safe(name));
        }
        String safeIdemp = idempotencyKey == null ? "" : idempotencyKey.replaceAll("[^A-Za-z0-9_.-]", "");
        StringBuilder cmd = new StringBuilder(RuntimeLocator.LEGACY_CTL)
                .append(" tcq-submit-batch --files-b64 ").append(b64List)
                .append(" --codec ").append(codec)
                .append(" --bitrate ").append(bitrate)
                .append(" --scale ").append(scale);
        if (allowSw) cmd.append(" --allow-sw");
        if (!safeIdemp.isEmpty()) cmd.append(" --idempotency ").append(safeIdemp);
        return runPrivileged(tcqGuard(cmd.toString()), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult cancelTranscodeJob(String jobId) {
        ActionResult err = checkOp12RootBackend("取消转码任务", "Cancelling transcode job");
        if (err != null) return err;
        if (jobId == null || !jobId.matches("tcq_[a-z0-9_]{1,36}")) {
            return new ActionResult(false, I18n.t("无效任务编号", "Invalid jobId"));
        }
        return runPrivileged(tcqGuard(RuntimeLocator.LEGACY_CTL + " tcq-cancel " + jobId), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult retryTranscodeJob(String jobId) {
        ActionResult err = checkOp12RootBackend("重试转码任务", "Retrying transcode job");
        if (err != null) return err;
        if (jobId == null || !jobId.matches("tcq_[a-z0-9_]{1,36}")) {
            return new ActionResult(false, I18n.t("无效任务编号", "Invalid jobId"));
        }
        return runPrivileged(tcqGuard(RuntimeLocator.LEGACY_CTL + " tcq-retry " + jobId), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult fetchDebianTaskList() {
        ActionResult err = checkOp12RootBackend("读取 Debian 任务列表", "Listing Debian tasks");
        if (err != null) return err;
        return runPrivileged(RuntimeLocator.LEGACY_CTL + " debtask-list --limit 15", DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult fetchDebianTaskResult(String taskId, String fileName) {
        ActionResult err = checkOp12RootBackend("读取任务产物", "Reading task output");
        if (err != null) return err;
        if (taskId == null || !taskId.matches("dtk_[a-z0-9_]{1,36}")) {
            return new ActionResult(false, I18n.t("无效任务编号", "Invalid taskId"));
        }
        StringBuilder cmd = new StringBuilder(RuntimeLocator.LEGACY_CTL).append(" debtask-result ").append(taskId);
        if (fileName != null && !fileName.isEmpty()) {
            if (!fileName.matches("[A-Za-z0-9._-]{1,64}")) {
                return new ActionResult(false, I18n.t("非法结果文件名", "Invalid output filename"));
            }
            cmd.append(' ').append(fileName);
        }
        return runPrivileged(cmd.toString(), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult submitDebianTask(String template, String srcRoot, String filesCsv, String argsJson,
                                         boolean scanMd, String idempotencyKey) {
        ActionResult err = checkOp12RootBackend("提交 Debian 任务", "Submitting Debian task");
        if (err != null) return err;
        if (!DebianTaskSummary.isTemplateAllowed(template)) {
            return new ActionResult(false, I18n.t("拒绝非白名单任务模板: ", "Template not allowlisted: ") + template);
        }
        if (!isAuthorizedDebianSrcRoot(srcRoot)) {
            return new ActionResult(false, I18n.t("仅允许授权工作目录子路径", "Only authorized /sdcard/Workstation paths allowed"));
        }
        String b64Src = b64Safe(srcRoot);
        String b64Files = b64Safe(filesCsv);
        String b64Args = b64Safe(argsJson == null || argsJson.isEmpty() ? "{}" : argsJson);
        String safeIdemp = idempotencyKey == null ? "" : idempotencyKey.replaceAll("[^A-Za-z0-9_.-]", "");
        StringBuilder sh = new StringBuilder();
        appendShB64Var(sh, "SRC", b64Src);
        appendShB64Var(sh, "FLS", b64Files);
        appendShB64Var(sh, "ARG", b64Args);
        sh.append(RuntimeLocator.LEGACY_CTL).append(" debtask-submit --template ").append(template);
        if (!b64Src.isEmpty()) sh.append(" --src-root \"$SRC\"");
        if (scanMd) sh.append(" --scan-md");
        else if (!b64Files.isEmpty()) sh.append(" --files \"$FLS\"");
        sh.append(" --args-json \"$ARG\"");
        if (!safeIdemp.isEmpty()) sh.append(" --idempotency ").append(safeIdemp);
        return runPrivileged(sh.toString(), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult cancelDebianTask(String taskId) {
        ActionResult err = checkOp12RootBackend("取消 Debian 任务", "Cancelling Debian task");
        if (err != null) return err;
        if (taskId == null || !taskId.matches("dtk_[a-z0-9_]{1,36}")) {
            return new ActionResult(false, I18n.t("无效任务编号", "Invalid taskId"));
        }
        return runPrivileged(RuntimeLocator.LEGACY_CTL + " debtask-cancel " + taskId, DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult retryDebianTask(String taskId) {
        ActionResult err = checkOp12RootBackend("重试 Debian 任务", "Retrying Debian task");
        if (err != null) return err;
        if (taskId == null || !taskId.matches("dtk_[a-z0-9_]{1,36}")) {
            return new ActionResult(false, I18n.t("无效任务编号", "Invalid taskId"));
        }
        return runPrivileged(RuntimeLocator.LEGACY_CTL + " debtask-retry " + taskId, DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult fetchNotesScopes() {
        ActionResult err = checkOp12RootBackend("读取笔记授权目录", "Listing note scopes");
        if (err != null) return err;
        return runPrivileged(RuntimeLocator.LEGACY_CTL + " debtask-list-scopes", DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult inspectNotesScope(String rootId, String relSubdir) {
        ActionResult err = checkOp12RootBackend("检查笔记范围", "Inspecting note scope");
        if (err != null) return err;
        String full;
        if ("notes_scope".equals(rootId)) {
            full = "/sdcard/Workstation/notes_scope";
        } else if ("obsidian_mirror".equals(rootId) && relSubdir != null && !relSubdir.isEmpty()
                && !relSubdir.contains("..") && !relSubdir.contains("/") && !relSubdir.startsWith(".")) {
            full = "/sdcard/Workstation/obsidian_mirror/" + relSubdir;
        } else {
            return new ActionResult(false, I18n.t("仅允许选择已授权的笔记子目录", "Only authorized note subdirectories allowed"));
        }
        StringBuilder sh = new StringBuilder();
        appendShB64Var(sh, "DIR", b64Safe(full));
        sh.append(RuntimeLocator.LEGACY_CTL).append(" debtask-inspect-scope \"$DIR\"");
        return runPrivileged(sh.toString(), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult fetchComputeFiles(String rootDir) {
        ActionResult err = checkOp12RootBackend("读取计算输入文件", "Listing compute files");
        if (err != null) return err;
        String safeRoot = (rootDir == null || rootDir.isEmpty()) ? "/sdcard/Workstation/samples" : rootDir;
        if (safeRoot.contains("..") || !safeRoot.startsWith("/sdcard/Workstation/")) {
            return new ActionResult(false, I18n.t("仅允许读取授权工作目录", "Only authorized workspace directory allowed"));
        }
        StringBuilder sh = new StringBuilder();
        appendShB64Var(sh, "DIR", b64Safe(safeRoot));
        sh.append(RuntimeLocator.LEGACY_CTL).append(" debtask-list-files \"$DIR\"");
        return runPrivileged(sh.toString(), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult inspectComputeFile(String rootDir, String fileName) {
        ActionResult err = checkOp12RootBackend("探测文件结构", "Inspecting file schema");
        if (err != null) return err;
        if (rootDir == null || rootDir.contains("..") || !rootDir.startsWith("/sdcard/Workstation/")) {
            return new ActionResult(false, I18n.t("仅允许读取授权工作目录", "Only authorized workspace directory allowed"));
        }
        if (fileName == null || fileName.isEmpty() || fileName.contains("/") || fileName.contains("..")) {
            return new ActionResult(false, I18n.t("非法文件名", "Invalid filename"));
        }
        StringBuilder sh = new StringBuilder();
        appendShB64Var(sh, "DIR", b64Safe(rootDir));
        appendShB64Var(sh, "FN", b64Safe(fileName));
        sh.append(RuntimeLocator.LEGACY_CTL).append(" debtask-inspect-file \"$DIR\" \"$FN\"");
        return runPrivileged(sh.toString(), DEFAULT_TIMEOUT_SEC);
    }

    public ActionResult runBackupAction(String action, String srcPath, String destRoot, String snapshot, String targetDir) {
        ActionResult err = checkOp12RootBackend("执行本地版本备份", "Running local backup");
        if (err != null) return err;
        if (action == null || !action.matches("status|preview|run|list|verify|restore")) {
            return new ActionResult(false, I18n.t("拒绝未白名单备份动作", "Disallowed backup action"));
        }
        for (String p : new String[]{srcPath, destRoot, snapshot, targetDir}) {
            if (p != null && !p.isEmpty() && (p.contains("..") || !p.startsWith("/sdcard/Workstation/"))) {
                return new ActionResult(false, I18n.t("仅允许操作 /sdcard/Workstation 授权路径", "Only authorized /sdcard/Workstation paths allowed"));
            }
        }
        StringBuilder sh = new StringBuilder();
        appendShB64Var(sh, "SRC", b64Safe(srcPath));
        appendShB64Var(sh, "DST", b64Safe(destRoot));
        appendShB64Var(sh, "SNP", b64Safe(snapshot));
        appendShB64Var(sh, "TGT", b64Safe(targetDir));
        sh.append(RuntimeLocator.LEGACY_CTL).append(" backup-").append(action);
        switch (action) {
            case "status", "list" -> sh.append(" --dest-root \"$DST\"");
            case "preview" -> sh.append(" --src \"$SRC\" --dest-root \"$DST\"");
            case "run" -> sh.append(" --src \"$SRC\" --dest-root \"$DST\" --label app");
            case "verify" -> sh.append(" --snapshot \"$SNP\"");
            case "restore" -> sh.append(" --snapshot \"$SNP\" --target \"$TGT\"");
            default -> { }
        }
        long timeout = ("run".equals(action) || "verify".equals(action) || "restore".equals(action)) ? LONG_TIMEOUT_SEC : DEFAULT_TIMEOUT_SEC;
        return runPrivileged(sh.toString(), timeout);
    }

    private static String b64Safe(String s) {
        return Base64.getEncoder().encodeToString((s == null ? "" : s).getBytes(StandardCharsets.UTF_8));
    }

    private static void appendShB64Var(StringBuilder sh, String varName, String b64Value) {
        sh.append(varName).append("=$(printf '%s' '").append(b64Value).append("' | /data/adb/ap/bin/busybox base64 -d); ");
    }

    public ActionResult fetchReadOnlyWatchdogDiag() {
        ActionResult err = checkOp12RootBackend("离线只读诊断", "Offline read-only diagnostics");
        if (err != null) return err;
        String cmd = "if [ -x /data/adb/ap/bin/op12_watch ]; then /data/adb/ap/bin/op12_watch diag; "
                + "elif [ -x /data/adb/ap/bin/op12_health ]; then /data/adb/ap/bin/op12_health --observe all; "
                + "else echo 'OP12 v4.4 watchdog backend not installed' >&2; exit 1; fi";
        ActionResult res = runPrivileged(cmd, DEFAULT_TIMEOUT_SEC);
        if (!res.ok) {
            return new ActionResult(false, res.message.isEmpty()
                    ? I18n.t("后端缺少 v4.4 巡检能力或执行失败", "Backend lacks v4.4 watchdog capability or failed")
                    : res.message);
        }
        return res;
    }

    private static boolean isPathUnderRoot(String path, String root) {
        return path.equals(root) || path.startsWith(root + "/");
    }

    static boolean isAuthorizedDebianSrcRoot(String srcRoot) {
        if (srcRoot == null || srcRoot.isEmpty()) return true;
        if (srcRoot.contains("..")) return false;
        return isPathUnderRoot(srcRoot, "/sdcard/Workstation")
                || isPathUnderRoot(srcRoot, "/data/adb/ap/debtask");
    }

    static boolean isOp12OnlyAction(String actionKey) {
        if (actionKey == null) return false;
        return actionKey.startsWith("watch:")
                || actionKey.startsWith("tcq:")
                || actionKey.startsWith("deb:task-")
                || "deb:notes-clear".equals(actionKey)
                || "deb:media-report".equals(actionKey)
                || "sys:endurance".equals(actionKey);
    }

    public ActionResult executeAllowedAction(String actionKey) {
        return executeAllowedAction(actionKey, false);
    }

    public ActionResult executeAllowedAction(String actionKey, boolean privateNsCapable) {
        BootstrapPlan.StackMode detected = RuntimeLocator.getDetected();
        if (detected == BootstrapPlan.StackMode.NONE) {
            return new ActionResult(false, I18n.t("请先完成运行环境检测", "Runtime not detected"));
        }
        if (ServiceActionPolicy.isOp12OnlyAction(actionKey)
                && detected != BootstrapPlan.StackMode.LEGACY_OP12) {
            return new ActionResult(false, I18n.t("该能力仅支持 OP12 专用运行栈", "This capability requires OP12 dedicated runtime"));
        }
        if (privilegeMode == PrivilegeMode.SHIZUKU && BootstrapPlan.requiresRootOnly(actionKey)) {
            return new ActionResult(false, I18n.t("当前为 Shizuku 免 Root 模式，此操作需 Root 权限",
                    "Root required (unavailable in Shizuku non-root mode)"));
        }
        if (detected == BootstrapPlan.StackMode.LEGACY_OP12 && !privateNsCapable
                && ("deb:umount".equals(actionKey) || "deb:mount".equals(actionKey) || "deb:mount-core".equals(actionKey))) {
            return new ActionResult(false, I18n.t("专机 F05.1 保护期间已禁止从 App 手动挂卸 Debian",
                    "Blocked on OP12 during F05.1 protection: manual Debian mount/umount disabled"));
        }
        if (detected == BootstrapPlan.StackMode.EDGENODE
                && ("deb:mount".equals(actionKey) || "deb:mount-core".equals(actionKey) || "deb:umount".equals(actionKey))) {
            return new ActionResult(false, I18n.t("通用栈 edgenode_debian 采用按需私有命名空间，已禁用宿主挂卸",
                    "Universal edgenode_debian uses on-demand private namespaces; host mount/umount disabled"));
        }
        String cmd = resolveAllowedCommand(actionKey, detected, privateNsCapable);
        if (cmd == null) {
            return new ActionResult(false, I18n.t("拒绝非白名单或当前栈不支持的指令：", "Blocked action for current stack: ") + actionKey);
        }
        long timeout = switch (actionKey) {
            case "deb:apt-update" -> 300L;
            case "deb:mount", "deb:mount-core", "deb:umount", "deb:doctor" -> 20L;
            case "svc:syncthing-restart" -> LONG_TIMEOUT_SEC;
            default -> DEFAULT_TIMEOUT_SEC;
        };
        ActionResult res = runPrivileged(cmd, timeout);
        if (!res.ok) {
            String hint = res.message.isEmpty()
                    ? I18n.t("未获取 Root / Shizuku 授权或命令超时", "Root/Shizuku denied or timed out")
                    : res.message;
            return new ActionResult(false, hint);
        }
        String trimmed = res.message.trim();
        return new ActionResult(true, trimmed.isEmpty() ? ("OK: " + actionKey) : trimmed);
    }

    public ActionResult executeDebianCustomCommand(String userCommand) {
        BootstrapPlan.StackMode detected = RuntimeLocator.getDetected();
        String debBin = debianBinFor(detected);
        if (privilegeMode != PrivilegeMode.ROOT || debBin == null) {
            return new ActionResult(false, I18n.t("原生 Debian chroot 需要 Root 与有效 Debian 运行栈（免 Root 请使用 Termux + proot-distro）",
                    "Native Debian chroot needs Root and a Debian-capable stack (use Termux + proot-distro without Root)"));
        }
        String trimmed = userCommand == null ? "" : userCommand.trim();
        if (trimmed.isEmpty()) {
            return new ActionResult(false, I18n.t("请输入 Debian 命令", "Enter a Debian command"));
        }
        String b64 = b64Safe(trimmed);
        String wrapped = debBin + " exec \"echo '" + b64 + "' | base64 -d | sh\"";
        ActionResult res = runPrivileged(wrapped, LONG_TIMEOUT_SEC);
        if (!res.ok) {
            String msg = res.message.isEmpty()
                    ? I18n.t("执行失败（请确认 Root 已授权）", "Execution failed (verify Root grant)")
                    : res.message;
            return new ActionResult(false, msg);
        }
        String out = res.message.trim();
        return new ActionResult(true, out.isEmpty() ? I18n.t("(执行成功，无输出)", "(Succeeded with no output)") : out);
    }

    String bridgePayload() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(LOOPBACK_STATUS_URL).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setUseCaches(false);
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            return readStreamFast(conn.getInputStream(), new byte[4096]).trim();
        } finally {
            conn.disconnect();
        }
    }

    private static ActionResult runSuCommand(String command, long timeoutSec) {
        Process proc = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", command);
            pb.redirectErrorStream(true);
            proc = pb.start();
            final InputStream in = proc.getInputStream();
            final String[] holder = new String[]{""};
            Thread reader = new Thread(() -> {
                try {
                    holder[0] = readStreamFast(in, new byte[2048]);
                } catch (IOException ignored) {
                }
            }, "edgenode-su-io");
            reader.setDaemon(true);
            reader.start();

            boolean done = proc.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!done) {
                proc.destroyForcibly();
                reader.join(500L);
                String partial = holder[0].trim();
                String msg = I18n.t("超时 (" + timeoutSec + "s，需核对任务状态)", "Timed out (" + timeoutSec + "s, check job status)");
                return new ActionResult(false, partial.isEmpty() ? msg : (partial + "\n" + msg));
            }
            reader.join(1000L);
            return new ActionResult(proc.exitValue() == 0, holder[0].trim());
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            return new ActionResult(false, "");
        } finally {
            if (proc != null) proc.destroy();
        }
    }

    private static String readStreamFast(InputStream in, byte[] buf) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(2048);
        try (InputStream s = in) {
            int n;
            while ((n = s.read(buf)) != -1) {
                int rem = MAX_OUTPUT_BYTES - out.size();
                if (rem > 0) out.write(buf, 0, Math.min(n, rem));
            }
        }
        return out.toString(StandardCharsets.UTF_8);
    }
}
