package com.op12.workstation.model;

import static com.op12.workstation.model.ModelParse.nonNull;
import static com.op12.workstation.model.ModelParse.parseInt;
import static com.op12.workstation.model.ModelParse.parseLong;

import com.op12.workstation.util.I18n;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class WatchdogStatus {
    public static final String[] MANAGED_KEYS = {"auto", "monitor", "ssh", "sync"};
    public static final int FRESH_LIMIT_SEC = 180;

    public static final class ServiceSupervision {
        public final String key;
        public final String desired;
        public final String actual;
        public final String state;
        public final String reason;
        public final int consecutiveFails;
        public final int attemptsInWindow;
        public final String lastAction;
        public final String lastResult;
        public final long nextRetryInSec;

        public ServiceSupervision(
                String key,
                String desired,
                String actual,
                String state,
                String reason,
                int consecutiveFails,
                int attemptsInWindow,
                String lastAction,
                String lastResult,
                long nextRetryInSec
        ) {
            this.key = nonNull(key, "");
            this.desired = nonNull(desired, "unknown");
            this.actual = nonNull(actual, "UNKNOWN");
            this.state = nonNull(state, "UNKNOWN");
            this.reason = nonNull(reason, "");
            this.consecutiveFails = Math.max(0, consecutiveFails);
            this.attemptsInWindow = Math.max(0, attemptsInWindow);
            this.lastAction = nonNull(lastAction, "none");
            this.lastResult = nonNull(lastResult, "none");
            this.nextRetryInSec = Math.max(0L, nextRetryInSec);
        }

        public boolean isIntentionallyOff() {
            return "stopped".equals(desired) || "maintenance".equals(desired);
        }

        public boolean isAttentionState() {
            return "PAUSED".equals(state)
                    || "DEGRADED".equals(state)
                    || "COOLDOWN".equals(state)
                    || "PORT_CONFLICT".equals(actual)
                    || "PORT_OWNER_UNKNOWN".equals(actual)
                    || "UNRESPONSIVE".equals(actual)
                    || "UID_UNKNOWN".equals(actual);
        }

        public String desiredLabel() {
            return switch (desired) {
                case "running" -> I18n.t("期望运行", "Desired: Run");
                case "stopped" -> I18n.t("手动停止", "Manual Stop");
                case "maintenance" -> I18n.t("维护暂停", "Maintenance");
                case "observe" -> I18n.t("仅观察", "Observe Only");
                default -> I18n.t("期望未知", "Desired: Unknown");
            };
        }

        public String stateLabel() {
            return switch (state) {
                case "HEALTHY" -> I18n.t("运行中", "Running");
                case "MANUAL_STOP" -> I18n.t("已手动停止", "Manual Stop");
                case "MAINTENANCE" -> I18n.t("维护暂停", "Maintenance");
                case "WAIT_UNLOCK" -> I18n.t("等待解锁", "Wait Unlock");
                case "CHECKING" -> I18n.t("复核中", "Checking");
                case "COOLDOWN" -> I18n.t("冷却等待", "Cooldown");
                case "PAUSED" -> I18n.t("自愈暂停", "Heal Paused");
                case "DEGRADED" -> I18n.t("异常告警", "Degraded");
                case "OBSERVE" -> I18n.t("仅观察", "Observing");
                default -> I18n.t("状态未知", "Unknown");
            };
        }

        public String reasonLabel() {
            if ("ok".equals(reason) || "recovered".equals(reason) || "manual_recovered".equals(reason)) {
                return I18n.t("健康检查通过", "Health check passed");
            }
            if ("user_stopped".equals(reason)) {
                return I18n.t("用户手动停止，跨重启保持", "Stopped by user (persists across reboot)");
            }
            if ("maintenance_paused".equals(reason)) {
                return I18n.t("维护暂停，不自动拉起", "Paused for maintenance");
            }
            if ("before_first_unlock".equals(reason)) {
                return I18n.t("等待开机首次解锁", "Waiting for first unlock after boot");
            }
            if ("budget_exhausted".equals(reason)) {
                return I18n.t("30 分钟内已达 3 次恢复上限，请人工检查", "3 recovery attempts reached in 30m; manual check required");
            }
            if ("port_owner_unknown".equals(reason)) {
                return I18n.t("端口监听中但属主未知（仅告警，未自动重启）", "Port listening with unknown owner (alert only)");
            }
            if ("port_occupied_by_other".equals(reason) || "listener_pid_mismatch".equals(reason)
                    || "port_occupied_unknown_pid".equals(reason)) {
                return I18n.t("端口被其他进程占用（未强杀）", "Port occupied by another process (not killed)");
            }
            if ("health_http_failed".equals(reason) || "alive_not_listening".equals(reason)
                    || "orphan_process".equals(reason)) {
                return I18n.t("进程存活但无响应（未盲目重启）", "Process alive but unresponsive (not killed)");
            }
            if ("termux_uid_unverified".equals(reason)) {
                return I18n.t("Termux UID 无法确认", "Termux UID could not be verified");
            }
            if ("backoff_wait".equals(reason) || reason.startsWith("recover_failed_")) {
                return nextRetryInSec > 0
                        ? I18n.t("退避冷却中，约 " + nextRetryInSec + "s 后重试", "Backoff cooldown; retry in ~" + nextRetryInSec + "s")
                        : I18n.t("退避冷却中", "In backoff cooldown");
            }
            if (reason.startsWith("fail_")) {
                return I18n.t("连续失败计数 " + consecutiveFails + "/3", "Consecutive failures " + consecutiveFails + "/3");
            }
            if (reason.startsWith("watchdog_paused_")) {
                return I18n.t("全局自愈已暂停", "Global self-heal paused");
            }
            if ("running_despite_stop_intent".equals(reason)) {
                return I18n.t("标记为停止但检测到进程存活", "Marked stopped but process is alive");
            }
            return reason.isEmpty() ? I18n.t("无详情", "No detail") : reason;
        }
    }

    public static final WatchdogStatus ABSENT = new WatchdogStatus(
            false, false, false, "unknown", -1, 0, Collections.emptyMap());

    public final boolean capable;
    public final boolean daemonAlive;
    public final boolean enabled;
    public final String mode;
    public final int ageSec;
    public final boolean fresh;
    public final int cycles;
    public final Map<String, ServiceSupervision> services;

    public WatchdogStatus(
            boolean capable,
            boolean daemonAlive,
            boolean enabled,
            String mode,
            int ageSec,
            int cycles,
            Map<String, ServiceSupervision> services
    ) {
        this.capable = capable;
        this.daemonAlive = daemonAlive;
        this.enabled = enabled;
        this.mode = nonNull(mode, "unknown");
        this.ageSec = ageSec;
        this.fresh = capable && ageSec >= 0 && ageSec <= FRESH_LIMIT_SEC;
        this.cycles = Math.max(0, cycles);
        this.services = services == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(services));
    }

    public static WatchdogStatus parse(Map<String, String> kv, long uptimeSec) {
        if (kv == null || kv.isEmpty()) return ABSENT;
        boolean hasCap = "1".equals(kv.get("WATCH_CAP")) || kv.containsKey("WATCH_SCHEMA");
        if (!hasCap) return ABSENT;

        boolean alive = !nonNull(kv.get("D_WATCH"), "").isEmpty() || "1".equals(kv.get("WATCH_ALIVE"));
        boolean enabled = !"0".equals(kv.get("WATCH_ENABLED"));
        String mode = nonNull(kv.get("WATCH_MODE"), "unknown");
        int age = parseInt(kv.get("WATCH_AGE"), -1);
        int cycles = parseInt(kv.get("WATCH_CYCLES"), 0);

        Map<String, ServiceSupervision> map = new LinkedHashMap<>(4);
        for (String k : MANAGED_KEYS) {
            String prefix = "SVC_" + k + "_";
            if (!kv.containsKey(prefix + "STATE") && !kv.containsKey(prefix + "DESIRED")) {
                continue;
            }
            long nextMono = parseLong(kv.get(prefix + "NEXT_MONO"), 0L);
            long nextIn = (nextMono > 0 && uptimeSec > 0 && nextMono > uptimeSec) ? (nextMono - uptimeSec) : 0L;
            map.put(k, new ServiceSupervision(
                    k,
                    kv.getOrDefault(prefix + "DESIRED", "unknown"),
                    kv.getOrDefault(prefix + "ACTUAL", "UNKNOWN"),
                    kv.getOrDefault(prefix + "STATE", "UNKNOWN"),
                    kv.getOrDefault(prefix + "REASON", ""),
                    parseInt(kv.get(prefix + "FAILS"), 0),
                    parseInt(kv.get(prefix + "ATTEMPTS"), 0),
                    kv.getOrDefault(prefix + "LAST_ACT", "none"),
                    kv.getOrDefault(prefix + "LAST_RES", "none"),
                    nextIn
            ));
        }
        return new WatchdogStatus(true, alive, enabled, mode, age, cycles, map);
    }

    public ServiceSupervision forUiServiceId(String uiServiceId) {
        if (uiServiceId == null) return null;
        String key = switch (uiServiceId) {
            case "op12_auto", "auto" -> "auto";
            case "monitor" -> "monitor";
            case "sshd", "ssh" -> "ssh";
            case "syncthing", "sync" -> "sync";
            default -> "";
        };
        return key.isEmpty() ? null : services.get(key);
    }
}
