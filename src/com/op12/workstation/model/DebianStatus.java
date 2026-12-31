package com.op12.workstation.model;

import static com.op12.workstation.model.ModelParse.nonNull;
import static com.op12.workstation.model.ModelParse.parseInt;

import com.op12.workstation.util.I18n;
import java.util.Map;

public final class DebianStatus {
    public static final DebianStatus ABSENT = new DebianStatus(
            false, "not installed", "UNVERIFIED", false, false, false, 0, "legacy_unverified", "ok", -1, false, "", false);

    public final boolean capable;
    public final String version;
    public final String state; // ABSENT, IDLE, WAIT_UNLOCK, PARTIAL, READY, BUSY, ERROR, UNVERIFIED
    public final boolean coreReady;
    public final boolean workspaceReady;
    public final boolean vaultReady;
    public final int activeProcs; // -1 = unknown / unreadable
    public final String reason;
    public final String ownership; // ok, manual, mismatch, unknown
    public final int ageSec;
    public final boolean legacyMounted;
    public final String nsMode; // private_holder, private_ready, host_manual, private_inline, ""
    public final boolean privateNsCapable;

    public DebianStatus(
            boolean capable,
            String version,
            String state,
            boolean coreReady,
            boolean workspaceReady,
            boolean vaultReady,
            int activeProcs,
            String reason,
            String ownership,
            int ageSec,
            boolean legacyMounted
    ) {
        this(capable, version, state, coreReady, workspaceReady, vaultReady,
                activeProcs, reason, ownership, ageSec, legacyMounted, "", false);
    }

    public DebianStatus(
            boolean capable,
            String version,
            String state,
            boolean coreReady,
            boolean workspaceReady,
            boolean vaultReady,
            int activeProcs,
            String reason,
            String ownership,
            int ageSec,
            boolean legacyMounted,
            String nsMode,
            boolean privateNsCapable
    ) {
        this.capable = capable;
        this.version = nonNull(version, "unknown");
        this.state = nonNull(state, "UNVERIFIED");
        this.coreReady = coreReady;
        this.workspaceReady = workspaceReady;
        this.vaultReady = vaultReady;
        this.activeProcs = activeProcs;
        this.reason = nonNull(reason, "");
        this.ownership = nonNull(ownership, "ok");
        this.ageSec = ageSec;
        this.legacyMounted = legacyMounted;
        this.nsMode = nonNull(nsMode, "");
        this.privateNsCapable = privateNsCapable;
    }

    public static DebianStatus parse(Map<String, String> kv) {
        if (kv == null || kv.isEmpty()) return ABSENT;
        String ver = nonNull(kv.get("DEB_VER"), "not installed");
        boolean legMounted = "1".equals(kv.get("DEB_MOUNTED"));
        int statusV = parseInt(kv.get("DEB_STATUS_V"), 0);
        if (statusV < 1) {
            return new DebianStatus(
                    false, ver, "UNVERIFIED", false, false, false, -1, "legacy_controller_unverified", "unknown",
                    -1, legMounted, "", false
            );
        }
        String st = nonNull(kv.get("DEB_STATE"), "UNVERIFIED");
        boolean core = "1".equals(kv.get("DEB_CORE_READY"));
        boolean ws = "1".equals(kv.get("DEB_WORKSPACE_READY"));
        boolean vault = "1".equals(kv.get("DEB_VAULT_READY"));
        int active = parseInt(kv.get("DEB_ACTIVE"), -1);
        String reason = nonNull(kv.get("DEB_REASON"), "");
        String rawOwnership = kv.get("DEB_OWNERSHIP");
        String ownership = (rawOwnership == null || rawOwnership.isEmpty())
                ? (statusV >= 2 ? "unknown" : "ok")
                : rawOwnership;
        int age = parseInt(kv.get("DEB_AGE_SEC"), -1);
        String nsMode = nonNull(kv.get("DEB_NS_MODE"), "");
        boolean privNs = statusV >= 2
                && ("private_holder".equals(nsMode) || "private_ready".equals(nsMode));
        return new DebianStatus(true, ver, st, core, ws, vault, active, reason, ownership, age, legMounted, nsMode, privNs);
    }

    public boolean isMountedOnline() {
        return capable && ("READY".equals(state) || "BUSY".equals(state));
    }

    public String nsModeLabel() {
        if (!capable) {
            return I18n.t("旧版宿主模式", "Legacy Host");
        }
        return switch (nsMode) {
            case "private_holder" -> I18n.t("私有挂载空间 (运行中)", "Private NS (Active)");
            case "private_ready" -> I18n.t("私有挂载空间 (就绪)", "Private NS (Ready)");
            case "host_manual" -> I18n.t("宿主人工挂载 (受保护)", "Host Manual (Protected)");
            case "private_inline" -> I18n.t("独立私有空间", "Private Inline NS");
            default -> I18n.t("旧版宿主模式", "Legacy Host");
        };
    }

    public String stateLabel() {
        if (!capable) {
            return legacyMounted ? I18n.t("未核验(已挂)", "Unverified (Mounted)") : I18n.t("未核验", "Unverified");
        }
        return switch (state) {
            case "READY" -> I18n.t("全部就绪", "Ready");
            case "BUSY" -> activeProcs < 0
                    ? I18n.t("运行中 (?)", "Busy (?)")
                    : I18n.t("运行中 (" + Math.max(1, activeProcs) + ")", "Busy (" + Math.max(1, activeProcs) + ")");
            case "PARTIAL" -> I18n.t("部分挂载", "Partial");
            case "WAIT_UNLOCK" -> I18n.t("等待解锁", "Wait Unlock");
            case "IDLE" -> I18n.t("未挂载", "Idle");
            case "ABSENT" -> I18n.t("未安装", "Absent");
            case "ERROR" -> I18n.t("挂载异常", "Error");
            default -> I18n.t("未核验", "Unverified");
        };
    }

    public String reasonLabel() {
        return switch (reason) {
            case "all_7_mounts_verified" -> I18n.t("7 项挂载全部核验通过", "All 7 mount points verified");
            case "active_sessions" -> I18n.t("存在活跃 Debian 会话", "Active Debian session(s)");
            case "unmounted" -> I18n.t("按需挂载，当前未占用挂载点", "Unmounted; ready on demand");
            case "before_first_unlock", "wait_unlock" -> I18n.t("等待开机首次解锁共享存储（非目录损坏）", "Waiting for first unlock (not corrupt)");
            case "workspace_bind_failed", "workspace_bind_missing" -> I18n.t("工作目录 /mnt/workstation 未挂载", "Workspace bind unavailable");
            case "vault_bind_failed", "vault_bind_missing" -> I18n.t("笔记目录 /mnt/obsidian 未挂载", "Vault bind unavailable");
            case "shared_binds_missing" -> I18n.t("仅核心环境挂载，共享目录未接入", "Core mounted; shared binds inactive");
            case "workspace_source_mismatch", "vault_source_mismatch" -> I18n.t("绑定来源不一致，已拦截", "Bind source mismatch blocked");
            case "owned_mount_replaced" -> I18n.t("检测到挂载已被外部替换（拒绝卸载，保留现场）", "Mount replaced externally (umount blocked)");
            case "ownership_unknown" -> I18n.t("挂载归属不明（拒绝卸载，请先诊断）", "Mount ownership unknown (umount blocked)");
            case "manual_mount_present" -> I18n.t("含人工手动挂载（卸载时自动保留）", "Includes external manual mount(s)");
            case "open_fds_inside_rootfs" -> I18n.t("存在占用 rootfs 的打开文件句柄（禁止卸载）", "Open file descriptor(s) in rootfs (umount blocked)");
            case "cwd_inside_rootfs" -> I18n.t("存在工作目录位于 rootfs 内的进程（禁止卸载）", "Process cwd inside rootfs (umount blocked)");
            case "leases_active" -> I18n.t("存在活跃任务或会话租约（禁止卸载）", "Active task/session lease(s) (umount blocked)");
            case "stacked_mounts_detected" -> I18n.t("检测到重复叠挂，请先诊断", "Stacked mounts detected; run doctor");
            case "active_procs_unknown" -> I18n.t("无法确认会话计数（禁止卸载）", "Active sessions unknown (umount blocked)");
            case "rootfs_missing" -> I18n.t("未找到 /data/adb/debian/rootfs", "Debian rootfs not found");
            case "legacy_controller_unverified", "legacy_unverified" -> I18n.t("旧版控制器未提供结构化状态", "Legacy controller (unverified mounts)");
            default -> reason.isEmpty() ? I18n.t("无详情", "No detail") : reason;
        };
    }

    public String summaryLine() {
        if (!capable) {
            return I18n.t("未核验（请升级 op12_debian 控制器）", "Unverified (upgrade op12_debian controller)");
        }
        String coreStr = coreReady ? I18n.t("核心可用", "Core OK") : I18n.t("核心未挂", "Core OFF");
        String vaultStr = vaultReady ? I18n.t("笔记就绪", "Vault OK") : I18n.t("笔记未接入", "Vault OFF");
        String actStr = activeProcs < 0
                ? I18n.t("会话未知", "Procs ?")
                : I18n.t(activeProcs + " 个会话", activeProcs + " proc(s)");
        return coreStr + " · " + vaultStr + " · " + actStr;
    }
}
