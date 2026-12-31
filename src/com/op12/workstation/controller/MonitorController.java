package com.op12.workstation.controller;

import android.os.Handler;
import android.os.Looper;
import com.op12.workstation.data.RuntimeLocator;
import com.op12.workstation.data.TelemetryRepository;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.PrivacyRedactor;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.shizuku.ShizukuBridge;
import com.op12.workstation.util.I18n;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.os.SystemClock;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class MonitorController {
    public interface Listener {
        void onSnapshot(TelemetrySnapshot snapshot);
        void onError(String message);
        void onPrivilegeState(PrivilegeMode mode, boolean shizukuAlive);
        void onLogUpdated(List<String> recentLogs);
    }

    private static final int[] INTERVALS_SEC = {2, 5, 10, 0};
    private static final int MAX_LOGS = 8;

    private final TelemetryRepository repository = new TelemetryRepository();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService pollExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService actionExecutor = Executors.newSingleThreadExecutor();
    private final Deque<String> logs = new ArrayDeque<>(MAX_LOGS);
    private final Listener listener;

    private boolean visible;
    private boolean pending;
    private boolean refreshAgain;
    private boolean closed;
    private boolean retried;
    private volatile long lastSuccess;
    private final Runnable tick = this::scheduleTick;
    private final Runnable expire = () -> invalidateSnapshot(I18n.t("上次采样已过期，请刷新", "Stale data, refresh to continue"));
    private final Runnable retry = this::refreshNow;
    private int intervalIdx = 1;
    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private volatile TelemetrySnapshot lastSnapshot = null;

    public MonitorController(Listener listener) {
        this.listener = listener;
    }

    public void setInitialIntervalIdx(int idx) {
        if (idx >= 0 && idx < INTERVALS_SEC.length) {
            this.intervalIdx = idx;
        }
    }

    public int getIntervalIdx() {
        return intervalIdx;
    }

    public void probePrivilege() {
        if (closed) return;
        actionExecutor.execute(() -> {
            PrivilegeMode mode = repository.probePrivilegeMode();
            boolean shizukuAlive = ShizukuBridge.isBinderAlive();
            mainHandler.post(() -> {
                if (closed) return;
                privilegeMode = mode;
                listener.onPrivilegeState(mode, shizukuAlive);
                appendLog(mode == PrivilegeMode.ROOT
                        ? I18n.t("Root 已授权，完整控制台解锁", "Root granted; full control unlocked")
                        : (mode == PrivilegeMode.SHIZUKU
                                ? I18n.t("Shizuku (ADB) 已授权，免 Root 控制已解锁", "Shizuku ADB granted; non-root controls unlocked")
                                : I18n.t("当前为只读遥测模式", "Running in read-only telemetry mode")));
            });
        });
    }

    public void startPolling() {
        stopPolling();
        visible = true;
        scheduleTick();
    }

    private void scheduleTick() {
        if (!visible || closed) return;
        if (!pending) refreshNow();
        int sec = INTERVALS_SEC[intervalIdx];
        if (sec > 0) mainHandler.postDelayed(tick, sec * 1000L);
    }

    public void stopPolling() {
        visible = false;
        mainHandler.removeCallbacks(tick);
        mainHandler.removeCallbacks(retry);
        mainHandler.removeCallbacks(expire);
    }

    public void shutdown() {
        closed = true;
        stopPolling();
        mainHandler.removeCallbacksAndMessages(null);
        pollExecutor.shutdownNow();
        actionExecutor.shutdownNow();
    }

    public String cycleInterval() {
        intervalIdx = (intervalIdx + 1) % INTERVALS_SEC.length;
        startPolling();
        return currentIntervalLabel();
    }

    public String currentIntervalLabel() {
        int sec = INTERVALS_SEC[intervalIdx];
        return sec > 0 ? (sec + "s") : I18n.t("暂停", "Hold");
    }

    public void refreshNow() {
        if (closed || !visible) return;
        if (pending) {
            refreshAgain = true;
            return;
        }
        pending = true;
        pollExecutor.execute(this::pollOnce);
    }

    public TelemetryRepository getRepository() {
        return repository;
    }

    public PrivilegeMode getPrivilegeMode() {
        return privilegeMode;
    }

    public TelemetrySnapshot getLastSnapshot() {
        return lastSnapshot;
    }

    private void runReadAsync(Supplier<TelemetryRepository.ActionResult> work,
                              Consumer<TelemetryRepository.ActionResult> onDone) {
        if (closed) return;
        actionExecutor.execute(() -> {
            TelemetryRepository.ActionResult res = work.get();
            mainHandler.post(() -> {
                if (!closed && onDone != null) onDone.accept(res);
            });
        });
    }

    private void runWriteAsync(boolean requireFresh, boolean refreshAfter,
                               String startLog, String okPrefix, String errPrefix,
                               Supplier<TelemetryRepository.ActionResult> work,
                               Consumer<TelemetryRepository.ActionResult> onDone) {
        if (closed) return;
        if (requireFresh && !current()) {
            staleAction(onDone);
            return;
        }
        if (startLog != null) appendLog(startLog);
        actionExecutor.execute(() -> {
            TelemetryRepository.ActionResult res = work.get();
            mainHandler.post(() -> {
                if (closed) return;
                if (okPrefix != null && errPrefix != null) {
                    appendLog((res.ok ? okPrefix : errPrefix) + firstLine(res.message));
                }
                if (onDone != null) onDone.accept(res);
                if (refreshAfter) refreshNow();
            });
        });
    }

    public void executeOfflineWatchdogDiag(Consumer<TelemetryRepository.ActionResult> onDone) {
        runWriteAsync(false, false,
                I18n.t("离线只读诊断: 巡检状态", "Offline read-only diag: watchdog"),
                I18n.t("诊断完成: ", "Diag OK: "),
                I18n.t("诊断失败: ", "Diag ERR: "),
                repository::fetchReadOnlyWatchdogDiag,
                onDone);
    }

    public void fetchTranscodeInputs(Consumer<TelemetryRepository.ActionResult> onDone) {
        runReadAsync(repository::fetchTranscodeInputs, onDone);
    }

    public void fetchTranscodeJobs(int offset, int limit, Consumer<TelemetryRepository.ActionResult> onDone) {
        runReadAsync(() -> repository.fetchTranscodeJobs(offset, limit), onDone);
    }

    public void submitTranscodeBatch(List<String> files, String codec, String bitrate, String scale,
                                     boolean allowSw, String idempotencyKey,
                                     Consumer<TelemetryRepository.ActionResult> onDone) {
        runWriteAsync(true, true,
                I18n.t("提交转码队列: " + files.size() + " 项", "Submit transcode: " + files.size() + " file(s)"),
                I18n.t("已入队: ", "Queued: "),
                I18n.t("入队失败: ", "Queue ERR: "),
                () -> repository.submitTranscodeBatch(files, codec, bitrate, scale, allowSw, idempotencyKey),
                onDone);
    }

    public void cancelTranscodeJob(String jobId, Consumer<TelemetryRepository.ActionResult> onDone) {
        runWriteAsync(true, true,
                I18n.t("取消转码: ", "Cancel job: ") + jobId,
                I18n.t("取消已提交: ", "Cancel OK: "),
                I18n.t("取消失败: ", "Cancel ERR: "),
                () -> repository.cancelTranscodeJob(jobId),
                onDone);
    }

    public void retryTranscodeJob(String jobId, Consumer<TelemetryRepository.ActionResult> onDone) {
        runWriteAsync(true, true,
                I18n.t("重试转码: ", "Retry job: ") + jobId,
                I18n.t("重试入队: ", "Retry OK: "),
                I18n.t("重试失败: ", "Retry ERR: "),
                () -> repository.retryTranscodeJob(jobId),
                onDone);
    }

    public void fetchDebianTaskList(Consumer<TelemetryRepository.ActionResult> onDone) {
        runReadAsync(repository::fetchDebianTaskList, onDone);
    }

    public void fetchDebianTaskResult(String taskId, String fileName, Consumer<TelemetryRepository.ActionResult> onDone) {
        runReadAsync(() -> repository.fetchDebianTaskResult(taskId, fileName), onDone);
    }

    public void submitDebianTask(String template, String srcRoot, String filesCsv, String argsJson,
                                 boolean scanMd, String idempotencyKey,
                                 Consumer<TelemetryRepository.ActionResult> onDone) {
        runWriteAsync(true, true,
                I18n.t("提交 Debian 模板: ", "Submit Debian template: ") + template,
                I18n.t("模板已入队: ", "Task queued: "),
                I18n.t("模板提交失败: ", "Task ERR: "),
                () -> repository.submitDebianTask(template, srcRoot, filesCsv, argsJson, scanMd, idempotencyKey),
                onDone);
    }

    public void cancelDebianTask(String taskId, Consumer<TelemetryRepository.ActionResult> onDone) {
        runWriteAsync(true, true, null, null, null, () -> repository.cancelDebianTask(taskId), onDone);
    }

    public void retryDebianTask(String taskId, Consumer<TelemetryRepository.ActionResult> onDone) {
        runWriteAsync(true, true, null, null, null, () -> repository.retryDebianTask(taskId), onDone);
    }

    public void fetchNotesScopes(Consumer<TelemetryRepository.ActionResult> onDone) {
        runReadAsync(repository::fetchNotesScopes, onDone);
    }

    public void inspectNotesScope(String rootId, String relSubdir, Consumer<TelemetryRepository.ActionResult> onDone) {
        runReadAsync(() -> repository.inspectNotesScope(rootId, relSubdir), onDone);
    }

    public void fetchComputeFiles(String rootDir, Consumer<TelemetryRepository.ActionResult> onDone) {
        runReadAsync(() -> repository.fetchComputeFiles(rootDir), onDone);
    }

    public void inspectComputeFile(String rootDir, String fileName, Consumer<TelemetryRepository.ActionResult> onDone) {
        runReadAsync(() -> repository.inspectComputeFile(rootDir, fileName), onDone);
    }

    public void runBackupAction(String action, String srcPath, String destRoot, String snapshot, String targetDir,
                                Consumer<TelemetryRepository.ActionResult> onDone) {
        boolean isWrite = "run".equals(action) || "restore".equals(action);
        runWriteAsync(isWrite, isWrite,
                I18n.t("备份操作: ", "Backup: ") + action,
                I18n.t("备份完成: ", "Backup OK: "),
                I18n.t("备份失败: ", "Backup ERR: "),
                () -> repository.runBackupAction(action, srcPath, destRoot, snapshot, targetDir),
                onDone);
    }

    public void executeActionWithResult(String actionKey, String label, Consumer<TelemetryRepository.ActionResult> onDone) {
        if (closed) return;
        TelemetrySnapshot snap = lastSnapshot;
        long okAt = lastSuccess;
        BootstrapPlan.StackMode detected = RuntimeLocator.getDetected();
        PrivilegeMode priv = privilegeMode;
        boolean needsFresh = !"deb:doctor".equals(actionKey);
        if (needsFresh && (!isCurrent(snap, okAt)
                || (actionKey.startsWith("svc:") && !snap.metrics.servicesFresh)
                || (actionKey.startsWith("usb:") && !snap.metrics.usbFresh))) {
            staleAction(onDone);
            return;
        }
        ServiceActionPolicy.Decision decision = ServiceActionPolicy.evaluate(actionKey, snap, detected, priv);
        if (!decision.allowed) {
            appendLog(I18n.t("已拦截: ", "Blocked: ") + decision.reason);
            if (onDone != null) onDone.accept(new TelemetryRepository.ActionResult(false, decision.reason));
            return;
        }
        runWriteAsync(false, true,
                I18n.t("执行: ", "Run: ") + label,
                I18n.t("完成: ", "OK: "),
                I18n.t("失败: ", "ERR: "),
                () -> {
                    // Re-verify freshness, stack stability, and policy immediately before privileged execution.
                    TelemetrySnapshot liveSnap = lastSnapshot;
                    long liveOkAt = lastSuccess;
                    BootstrapPlan.StackMode liveStack = RuntimeLocator.getDetected();
                    if (liveStack != detected) {
                        return new TelemetryRepository.ActionResult(false,
                                I18n.t("运行栈在排队期间发生变化，已中止执行", "Runtime stack changed while queued; aborted"));
                    }
                    if (needsFresh && (!isCurrent(liveSnap, liveOkAt)
                            || (actionKey.startsWith("svc:") && !liveSnap.metrics.servicesFresh)
                            || (actionKey.startsWith("usb:") && !liveSnap.metrics.usbFresh))) {
                        return new TelemetryRepository.ActionResult(false,
                                I18n.t("数据在排队期间已过期，请刷新后重试", "Telemetry became stale while queued; please retry"));
                    }
                    ServiceActionPolicy.Decision liveDecision = ServiceActionPolicy.evaluate(
                            actionKey, liveSnap, liveStack, repository.getPrivilegeMode());
                    if (!liveDecision.allowed) {
                        return new TelemetryRepository.ActionResult(false, liveDecision.reason);
                    }
                    boolean privateNsCapable = liveSnap != null && liveSnap.metrics != null
                            && liveSnap.metrics.debian != null && liveSnap.metrics.debian.privateNsCapable;
                    return repository.executeAllowedAction(actionKey, privateNsCapable);
                },
                onDone);
    }

    public void executeDebianCustom(String command, Consumer<TelemetryRepository.ActionResult> onDone) {
        if (closed) return;
        TelemetrySnapshot snap = lastSnapshot;
        long okAt = lastSuccess;
        BootstrapPlan.StackMode detected = RuntimeLocator.getDetected();
        PrivilegeMode priv = privilegeMode;
        if (!isCurrent(snap, okAt)) {
            staleAction(onDone);
            return;
        }
        ServiceActionPolicy.Decision decision = ServiceActionPolicy.evaluate("deb:exec", snap, detected, priv);
        if (!decision.allowed) {
            appendLog(I18n.t("已拦截 Debian 命令: ", "Blocked Debian cmd: ") + decision.reason);
            if (onDone != null) onDone.accept(new TelemetryRepository.ActionResult(false, decision.reason));
            return;
        }
        runWriteAsync(true, true,
                "Debian > " + command,
                "Debian OK: ",
                "Debian ERR: ",
                () -> {
                    TelemetrySnapshot liveSnap = lastSnapshot;
                    long liveOkAt = lastSuccess;
                    BootstrapPlan.StackMode liveStack = RuntimeLocator.getDetected();
                    if (liveStack != detected || !isCurrent(liveSnap, liveOkAt)) {
                        return new TelemetryRepository.ActionResult(false,
                                I18n.t("状态在排队期间已变化或过期，已中止 Debian 命令", "State changed or stale while queued; aborted"));
                    }
                    ServiceActionPolicy.Decision liveDecision = ServiceActionPolicy.evaluate(
                            "deb:exec", liveSnap, liveStack, repository.getPrivilegeMode());
                    if (!liveDecision.allowed) {
                        return new TelemetryRepository.ActionResult(false, liveDecision.reason);
                    }
                    return repository.executeDebianCustomCommand(command);
                },
                onDone);
    }

    public void recordLocalLog(String msg) {
        appendLog(msg);
    }

    private boolean current() {
        return isCurrent(lastSnapshot, lastSuccess);
    }

    private static boolean isCurrent(TelemetrySnapshot snap, long successTime) {
        return snap != null && SystemClock.elapsedRealtime() - successTime < 20000;
    }

    private void staleAction(Consumer<TelemetryRepository.ActionResult> onDone) {
        String message = I18n.t("数据过期，正在刷新，请稍后重试", "Stale data. Refreshing, please retry.");
        appendLog(message);
        if (onDone != null) onDone.accept(new TelemetryRepository.ActionResult(false, message));
        refreshNow();
    }

    private void invalidateSnapshot(String error) {
        lastSnapshot = null;
        listener.onError(error);
    }

    private void pollOnce() {
        try {
            TelemetrySnapshot snap = repository.fetchSnapshot();
            mainHandler.post(() -> finishPoll(snap, ""));
        } catch (Exception ex) {
            String err = ex.getMessage() != null ? ex.getMessage() : I18n.t("无法读取遥测数据", "Telemetry unavailable");
            mainHandler.post(() -> finishPoll(null, err));
        }
    }

    private void finishPoll(TelemetrySnapshot snap, String error) {
        pending = false;
        if (closed || !visible) return;
        mainHandler.removeCallbacks(expire);
        mainHandler.removeCallbacks(retry);
        if (snap == null) {
            invalidateSnapshot(error);
        } else {
            lastSnapshot = snap;
            lastSuccess = SystemClock.elapsedRealtime();
            listener.onSnapshot(snap);
            mainHandler.postDelayed(expire, 20000);
            boolean stale = !snap.metrics.servicesFresh || !snap.metrics.storageFresh || !snap.metrics.usbFresh;
            if (stale && !retried && INTERVALS_SEC[intervalIdx] > 0) mainHandler.postDelayed(retry, 1800L);
            retried = stale;
        }
        if (refreshAgain) {
            refreshAgain = false;
            refreshNow();
        }
    }

    private void appendLog(String message) {
        String ts = I18n.formatTime(System.currentTimeMillis());
        if (logs.size() >= MAX_LOGS) {
            logs.removeLast();
        }
        logs.addFirst(ts + "  " + PrivacyRedactor.redactText(message == null ? "" : message));
        listener.onLogUpdated(new ArrayList<>(logs));
    }

    private static String firstLine(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String trimmed = text.trim();
        int nl = trimmed.indexOf('\n');
        String line = nl >= 0 ? trimmed.substring(0, nl) : trimmed;
        return line.length() > 64 ? line.substring(0, 64) + "..." : line;
    }
}
