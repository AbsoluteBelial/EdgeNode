package com.op12.workstation.domain;

import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.model.DebianStatus;
import com.op12.workstation.model.DebianTaskSummary;
import com.op12.workstation.model.DebianTaskSummary.BackupStatusInfo;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.TranscodeSummary;
import com.op12.workstation.util.I18n;

/**
 * Pure-Java readiness derivation for the four Overview workflow cards (W01-W04).
 * Never fabricates green readiness without verified runtime, privilege, and freshness evidence.
 */
public final class WorkflowReadiness {
    private WorkflowReadiness() {}

    public enum Tone {
        OK, ACCENT, WARN, MUTED
    }

    public static final class CardState {
        public final Tone tone;
        public final String pill;
        public final String subtitle;

        public CardState(Tone tone, String pill, String subtitle) {
            this.tone = tone;
            this.pill = pill == null ? "" : pill;
            this.subtitle = subtitle == null ? "" : subtitle;
        }
    }

    public static final class HubState {
        public final CardState notes;
        public final CardState media;
        public final CardState compute;
        public final CardState backup;

        public HubState(CardState notes, CardState media, CardState compute, CardState backup) {
            this.notes = notes;
            this.media = media;
            this.compute = compute;
            this.backup = backup;
        }
    }

    public static HubState stale() {
        CardState s = new CardState(Tone.MUTED,
                I18n.t("已过期", "Stale"),
                I18n.t("等待遥测恢复", "Awaiting telemetry"));
        return new HubState(s, s, s, s);
    }

    public static HubState evaluate(TelemetrySnapshot s,
                                    StackMode detected,
                                    PrivilegeMode mode,
                                    NotesAccess.ProbeState notesState,
                                    BackupStatusInfo backupStatus) {
        if (s == null || s.metrics == null) {
            return stale();
        }
        if (ServiceActionPolicy.hasStackConflict(detected, s)) {
            CardState c = new CardState(Tone.WARN,
                    I18n.t("栈冲突", "Conflict"),
                    I18n.t("运行栈与遥测不一致", "Stack mismatch"));
            return new HubState(c, c, c, c);
        }
        StackMode stack = ServiceActionPolicy.displayStack(detected, s);
        if (stack == StackMode.EDGENODE || stack == StackMode.SHIZUKU_SHELL) {
            boolean isRootStack = stack == StackMode.EDGENODE;
            return new HubState(
                    new CardState(Tone.MUTED, I18n.t("待适配", "Basic"),
                            I18n.t("缺少受控索引引擎 · 可在服务页同步笔记", "No index engine · sync vault in Services")),
                    new CardState(Tone.MUTED, I18n.t("待适配", "Basic"),
                            I18n.t("缺少持久化队列 · 可查看媒体目录", "No queue engine · browse media dir")),
                    new CardState(Tone.MUTED, I18n.t("待适配", "Basic"),
                            isRootStack
                                    ? I18n.t("缺少受控任务引擎 · 可用基础 Debian", "No task engine · basic Debian available")
                                    : I18n.t("免 Root 不含原生容器 · 可用 Termux", "No native chroot · use Termux proot")),
                    new CardState(Tone.MUTED, I18n.t("待适配", "Basic"),
                            I18n.t("缺少版本备份引擎 · 可用 Syncthing 同步", "No snapshot engine · use Syncthing"))
            );
        }
        if (stack == StackMode.NONE) {
            CardState p = new CardState(Tone.WARN,
                    I18n.t("待核实", "Check"),
                    I18n.t("等待运行栈识别", "Pending runtime check"));
            return new HubState(p, p, p, p);
        }

        PrivilegeMode priv = mode == null ? PrivilegeMode.NONE : mode;
        if (!priv.hasRoot()) {
            CardState r = new CardState(Tone.WARN,
                    I18n.t("需 Root", "Need Root"),
                    I18n.t("只读模式 · 授权后操作", "Read-only · grant Root"));
            return new HubState(r, r, r, r);
        }

        return new HubState(
                evalNotes(s, notesState),
                evalMedia(s),
                evalCompute(s),
                evalBackup(s, backupStatus)
        );
    }

    private static CardState evalNotes(TelemetrySnapshot s, NotesAccess.ProbeState notesState) {
        DebianTaskSummary dt = s.metrics.debianTasks != null ? s.metrics.debianTasks : DebianTaskSummary.ABSENT;
        if (!dt.capable) {
            return new CardState(Tone.MUTED, I18n.t("未安装", "Absent"),
                    I18n.t("需受控任务引擎", "Requires task engine"));
        }
        if (!s.metrics.servicesFresh) {
            return new CardState(Tone.WARN, I18n.t("刷新中", "Syncing"),
                    I18n.t("正在核对后台状态", "Refreshing services"));
        }
        if (!dt.fresh) {
            return new CardState(Tone.WARN, I18n.t("待核验", "Check"),
                    I18n.t("等待同启动对账", "Awaiting boot reconcile"));
        }
        if ("notes_index".equals(dt.activeTemplate)
                && ("RUNNING".equals(dt.activeState) || "WAITING".equals(dt.activeState))) {
            return new CardState("RUNNING".equals(dt.activeState) ? Tone.ACCENT : Tone.WARN,
                    DebianTaskSummary.stateLabel(dt.activeState), dt.activeReason);
        }
        NotesAccess.ProbeState ps = notesState == null ? NotesAccess.ProbeState.UNCHECKED : notesState;
        return switch (ps) {
            case CLEARING -> new CardState(Tone.ACCENT, I18n.t("清除中", "Clearing"),
                    I18n.t("正在清除私有索引", "Clearing private index"));
            case PENDING_CLEAR -> new CardState(Tone.WARN, I18n.t("待清理", "Pending"),
                    I18n.t("上次清除未闭环，进详情处理", "Clear incomplete · open detail"));
            case UNSUPPORTED -> new CardState(Tone.WARN, I18n.t("协议受限", "Limited"),
                    I18n.t("后端缺清除协议 v2", "Backend lacks clear v2"));
            case UNCHECKED -> new CardState(Tone.WARN, I18n.t("待核验", "Check"),
                    I18n.t("进详情核验清除协议", "Open detail to verify"));
            case READY -> new CardState(Tone.OK, I18n.t("可用", "Ready"),
                    I18n.t("私有索引 · 选子目录", "Private index · pick dir"));
        };
    }

    private static CardState evalMedia(TelemetrySnapshot s) {
        TranscodeSummary tc = s.metrics.transcode != null ? s.metrics.transcode : TranscodeSummary.ABSENT;
        if (!tc.capable) {
            return new CardState(Tone.MUTED, I18n.t("未安装", "Absent"),
                    I18n.t("缺少转码队列后端", "Queue backend absent"));
        }
        if (!s.metrics.servicesFresh) {
            return new CardState(Tone.WARN, I18n.t("刷新中", "Syncing"),
                    I18n.t("正在核对队列状态", "Refreshing queue"));
        }
        if (tc.running > 0) {
            String pill = tc.activePct >= 0 ? (tc.activePct + "%") : I18n.t("转码中", "Encoding");
            String codec = tc.activeCodec.isEmpty() ? "HEVC" : tc.activeCodec;
            return new CardState(Tone.ACCENT, pill,
                    I18n.t("排队 " + tc.queued + " · " + codec, "Q " + tc.queued + " · " + codec));
        }
        if (tc.waiting > 0) {
            return new CardState(Tone.WARN, I18n.t("等待中", "Waiting"),
                    TranscodeSummary.reasonLabel(tc.activeReason));
        }
        if (tc.failed > 0 || tc.interrupted > 0) {
            return new CardState(Tone.WARN, I18n.t("需处理", "Attention"),
                    I18n.t("中断 " + tc.interrupted + " · 失败 " + tc.failed,
                            "Intr " + tc.interrupted + " · Fail " + tc.failed));
        }
        if (tc.queued > 0) {
            return new CardState(Tone.ACCENT, I18n.t("排队 " + tc.queued, "Queued " + tc.queued),
                    I18n.t("待转 " + s.mediaInCount + " · 完成 " + tc.done,
                            "In " + s.mediaInCount + " · Done " + tc.done));
        }
        if (!s.metrics.storageFresh) {
            return new CardState(Tone.WARN, I18n.t("待核验", "Check"),
                    I18n.t("媒体目录状态过期", "Media storage stale"));
        }
        if (s.mediaInCount > 0) {
            return new CardState(Tone.OK, I18n.t("待提交", "Stage Ready"),
                    I18n.t("待转 " + s.mediaInCount + " · 完成 " + tc.done,
                            "In " + s.mediaInCount + " · Done " + tc.done));
        }
        return new CardState(Tone.MUTED, I18n.t("待输入", "Idle"),
                I18n.t("放入 media/in · 完成 " + tc.done, "Stage in media/in · Done " + tc.done));
    }

    private static CardState evalCompute(TelemetrySnapshot s) {
        DebianTaskSummary dt = s.metrics.debianTasks != null ? s.metrics.debianTasks : DebianTaskSummary.ABSENT;
        DebianStatus deb = s.metrics.debian != null ? s.metrics.debian : DebianStatus.ABSENT;
        if (!dt.capable || "ABSENT".equals(deb.state)) {
            return new CardState(Tone.MUTED, I18n.t("不可用", "Offline"),
                    I18n.t("Debian 或任务引擎缺失", "Debian or task engine absent"));
        }
        if (!s.metrics.servicesFresh) {
            return new CardState(Tone.WARN, I18n.t("刷新中", "Syncing"),
                    I18n.t("正在核对环境状态", "Refreshing status"));
        }
        if (!dt.fresh) {
            return new CardState(Tone.WARN, I18n.t("待核验", "Check"),
                    I18n.t("等待同启动对账", "Awaiting boot reconcile"));
        }
        if ("ERROR".equals(deb.state) || "WAIT_UNLOCK".equals(deb.state)) {
            return new CardState(Tone.WARN, deb.stateLabel(), deb.reasonLabel());
        }
        if (dt.running > 0 && !NotesAccess.isNotes(dt.activeTemplate)) {
            String sub = dt.activeTemplate.isEmpty() ? dt.activeReason : dt.activeTemplate;
            return new CardState(Tone.ACCENT, I18n.t("执行中", "Running"), sub);
        }
        if (dt.waiting > 0) {
            return new CardState(Tone.WARN, I18n.t("等待条件", "Waiting"), dt.activeReason);
        }
        // Host Debian IDLE is valid on-demand because op12_deb_task runs in an isolated mount namespace;
        // historical dt.failed count is not a live outage.
        return new CardState(Tone.OK, I18n.t("可选输入", "Ready"),
                I18n.t("CSV/JSON/SQLite · 64MB", "CSV/JSON/SQLite · 64MB"));
    }

    private static CardState evalBackup(TelemetrySnapshot s, BackupStatusInfo backupStatus) {
        if (!s.metrics.storageFresh) {
            return new CardState(Tone.WARN, I18n.t("刷新中", "Syncing"),
                    I18n.t("检查本地存储中", "Checking local storage"));
        }
        if (!s.metrics.vaultReady) {
            return new CardState(Tone.WARN, I18n.t("源未就绪", "No Vault"),
                    I18n.t("笔记镜像未就绪", "Vault mirror unavailable"));
        }
        if (backupStatus != null && backupStatus.valid) {
            if (backupStatus.hasLatestSnapshot()) {
                return new CardState(Tone.OK,
                        I18n.t("本地 " + backupStatus.snapshots + " 版", backupStatus.snapshots + " Snaps"),
                        backupStatus.remoteEnabled
                                ? I18n.t("已核验 · 远端已配", "Verified · remote on")
                                : I18n.t("已核验 · 远端未配", "Verified · remote off"));
            }
            return new CardState(Tone.WARN, I18n.t("尚无快照", "No Snaps"),
                    I18n.t("进详情预览并创建", "Open detail to create"));
        }
        return new CardState(Tone.WARN, I18n.t("待核验", "Check"),
                I18n.t("进详情核验本地备份", "Open detail to verify"));
    }
}
