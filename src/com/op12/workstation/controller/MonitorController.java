package com.op12.workstation.controller;

import android.os.Handler;
import android.os.Looper;
import com.op12.workstation.data.TelemetryRepository;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.shizuku.ShizukuBridge;
import com.op12.workstation.util.I18n;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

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
    private final ScheduledExecutorService pollExecutor = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService actionExecutor = Executors.newSingleThreadExecutor();
    private final Deque<String> logs = new ArrayDeque<>(MAX_LOGS);
    private final Listener listener;

    private ScheduledFuture<?> pollTask;
    private int intervalIdx = 1;
    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private TelemetrySnapshot lastSnapshot = null;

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
        appendLog(I18n.t("遥测桥接就绪 (127.0.0.1:18081)", "Telemetry bridge ready (127.0.0.1:18081)"));
        actionExecutor.execute(() -> {
            PrivilegeMode mode = repository.probePrivilegeMode();
            boolean shizukuAlive = ShizukuBridge.isBinderAlive();
            mainHandler.post(() -> {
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
        int sec = INTERVALS_SEC[intervalIdx];
        if (sec <= 0) {
            refreshNow();
            return;
        }
        pollTask = pollExecutor.scheduleWithFixedDelay(this::pollOnce, 0, sec, TimeUnit.SECONDS);
    }

    public void stopPolling() {
        if (pollTask != null) {
            pollTask.cancel(false);
            pollTask = null;
        }
    }

    public void shutdown() {
        stopPolling();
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

    public void executeAction(String actionKey, String label) {
        executeActionWithResult(actionKey, label, null);
    }

    public void executeActionWithResult(String actionKey, String label, Consumer<TelemetryRepository.ActionResult> onDone) {
        appendLog(I18n.t("执行: ", "Run: ") + label);
        actionExecutor.execute(() -> {
            TelemetryRepository.ActionResult res = repository.executeAllowedAction(actionKey);
            mainHandler.post(() -> {
                appendLog((res.ok ? I18n.t("完成: ", "OK: ") : I18n.t("失败: ", "ERR: ")) + firstLine(res.message));
                if (onDone != null) {
                    onDone.accept(res);
                }
                refreshNow();
            });
        });
    }

    public void executeDebianCustom(String command, Consumer<TelemetryRepository.ActionResult> onDone) {
        appendLog("Debian > " + command);
        actionExecutor.execute(() -> {
            TelemetryRepository.ActionResult res = repository.executeDebianCustomCommand(command);
            mainHandler.post(() -> {
                appendLog((res.ok ? "Debian OK: " : "Debian ERR: ") + firstLine(res.message));
                if (onDone != null) {
                    onDone.accept(res);
                }
                refreshNow();
            });
        });
    }

    public void recordLocalLog(String msg) {
        appendLog(msg);
    }

    private void pollOnce() {
        try {
            TelemetrySnapshot snap = repository.fetchSnapshot();
            mainHandler.post(() -> {
                lastSnapshot = snap;
                listener.onSnapshot(snap);
            });
        } catch (Exception ex) {
            String err = ex.getMessage() != null ? ex.getMessage() : I18n.t("无法读取遥测数据", "Telemetry unavailable");
            mainHandler.post(() -> listener.onError(err));
        }
    }

    private void appendLog(String message) {
        String ts = I18n.formatTime(System.currentTimeMillis());
        if (logs.size() >= MAX_LOGS) {
            logs.removeLast();
        }
        logs.addFirst(ts + "  " + message);
        listener.onLogUpdated(new ArrayList<>(logs));
    }

    private static String firstLine(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int nl = text.indexOf('\n');
        String line = nl > 0 ? text.substring(0, nl) : text;
        return line.length() > 64 ? line.substring(0, 64) + "..." : line;
    }
}
