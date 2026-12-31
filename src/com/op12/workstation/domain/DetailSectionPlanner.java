package com.op12.workstation.domain;

import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.NotesAccess.ProbeState;
import com.op12.workstation.model.DebianStatus;
import com.op12.workstation.model.DebianTaskSummary;
import com.op12.workstation.model.DebianTaskSummary.BackupStatusInfo;
import com.op12.workstation.model.DebianTaskSummary.FileInspection;
import com.op12.workstation.model.DebianTaskSummary.ScopeInspection;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.TranscodeSummary;
import com.op12.workstation.model.WatchdogStatus;
import com.op12.workstation.model.WatchdogStatus.ServiceSupervision;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java planner for ServiceDetailView:
 * - Route & section navigation (supporting direct workflow jump + selection memory)
 * - Top status/blocker/next-step summary without fabricating green readiness or leaking secrets
 * - Safe vs high-risk action partitioning grounded in ServiceActionPolicy
 * - W01-W04 blocker diagnostics with exact paths and copy-only prep guidance (never auto-creating dirs)
 */
public final class DetailSectionPlanner {
    public static final String SEC_ENV = "env";
    public static final String SEC_NOTES = "notes";
    public static final String SEC_MEDIA = "media";
    public static final String SEC_COMPUTE = "compute";
    public static final String SEC_BACKUP = "backup";
    public static final String SEC_HISTORY = "history";
    public static final String SEC_ACTIONS = "actions";

    public static final String PATH_NOTES_SCOPE = "/sdcard/Workstation/notes_scope";
    public static final String PATH_OBSIDIAN_MIRROR = "/sdcard/Workstation/obsidian_mirror";
    public static final String PATH_MEDIA_IN = "/sdcard/Workstation/media/in";
    public static final String PATH_MEDIA_OUT = "/sdcard/Workstation/media/out";
    public static final String PATH_SAMPLES = "/sdcard/Workstation/samples";
    public static final String PATH_BACKUPS_LOCAL = "/sdcard/Workstation/backups/local";

    public enum Tone {
        OK, ACCENT, WARN, ERR, MUTED
    }

    public static final class Route {
        public final String serviceId;
        public final String sectionId;
        public final boolean explicitSection;

        public Route(String serviceId, String sectionId, boolean explicitSection) {
            this.serviceId = serviceId == null ? "" : serviceId;
            this.sectionId = sectionId == null ? "" : sectionId;
            this.explicitSection = explicitSection && !this.sectionId.isEmpty();
        }
    }

    public static final class SectionTab {
        public final String id;
        public final String label;
        public final String targetRoute;
        public final boolean crossService;
        public final boolean collapsible;

        public SectionTab(String id, String label, String targetRoute, boolean crossService, boolean collapsible) {
            this.id = id;
            this.label = label;
            this.targetRoute = targetRoute;
            this.crossService = crossService;
            this.collapsible = collapsible;
        }
    }

    public static final class SummaryContext {
        public final TelemetrySnapshot snapshot;
        public final StackMode detectedStack;
        public final PrivilegeMode privilegeMode;
        public final ProbeState notesState;
        public final BackupStatusInfo backupStatus;
        public final boolean backupLoading;
        public final String backupError;
        public final boolean notesScopesLoaded;
        public final int notesScopesCount;
        public final String notesScopesError;
        public final boolean computeFilesLoaded;
        public final int computeFilesCount;
        public final String computeFilesError;
        public final boolean tcqInputsLoaded;
        public final int tcqInputsCount;
        public final String tcqInputsError;

        public SummaryContext(
                TelemetrySnapshot snapshot,
                StackMode detectedStack,
                PrivilegeMode privilegeMode,
                ProbeState notesState,
                BackupStatusInfo backupStatus,
                boolean backupLoading,
                String backupError,
                boolean notesScopesLoaded,
                int notesScopesCount,
                String notesScopesError,
                boolean computeFilesLoaded,
                int computeFilesCount,
                String computeFilesError,
                boolean tcqInputsLoaded,
                int tcqInputsCount,
                String tcqInputsError
        ) {
            this.snapshot = snapshot;
            this.detectedStack = detectedStack == null ? StackMode.NONE : detectedStack;
            this.privilegeMode = privilegeMode == null ? PrivilegeMode.NONE : privilegeMode;
            this.notesState = notesState == null ? ProbeState.UNCHECKED : notesState;
            this.backupStatus = backupStatus == null ? BackupStatusInfo.UNVERIFIED : backupStatus;
            this.backupLoading = backupLoading;
            this.backupError = safe(backupError);
            this.notesScopesLoaded = notesScopesLoaded;
            this.notesScopesCount = Math.max(0, notesScopesCount);
            this.notesScopesError = safe(notesScopesError);
            this.computeFilesLoaded = computeFilesLoaded;
            this.computeFilesCount = Math.max(0, computeFilesCount);
            this.computeFilesError = safe(computeFilesError);
            this.tcqInputsLoaded = tcqInputsLoaded;
            this.tcqInputsCount = Math.max(0, tcqInputsCount);
            this.tcqInputsError = safe(tcqInputsError);
        }
    }

    public static final class SummaryState {
        public final Tone tone;
        public final String statusLabel;
        public final String headline;
        public final String blockerReason;
        public final String nextStep;
        public final boolean needsPrivilegeAction;

        public SummaryState(
                Tone tone,
                String statusLabel,
                String headline,
                String blockerReason,
                String nextStep,
                boolean needsPrivilegeAction
        ) {
            this.tone = tone == null ? Tone.MUTED : tone;
            this.statusLabel = safe(statusLabel);
            this.headline = safe(headline);
            this.blockerReason = safe(blockerReason);
            this.nextStep = safe(nextStep);
            this.needsPrivilegeAction = needsPrivilegeAction;
        }
    }

    public static final class EvaluatedAction {
        public final EntryAction action;
        public final ServiceActionPolicy.Decision decision;
        public final boolean highRisk;
        public final boolean enabled;

        public EvaluatedAction(EntryAction action, ServiceActionPolicy.Decision decision, boolean highRisk, boolean enabled) {
            this.action = action;
            this.decision = decision;
            this.highRisk = highRisk;
            this.enabled = enabled;
        }
    }

    public static final class ActionPartition {
        public final List<EvaluatedAction> safeActions;
        public final List<EvaluatedAction> highRiskActions;

        public ActionPartition(List<EvaluatedAction> safeActions, List<EvaluatedAction> highRiskActions) {
            this.safeActions = Collections.unmodifiableList(safeActions);
            this.highRiskActions = Collections.unmodifiableList(highRiskActions);
        }
    }

    public static final class WorkflowBlocker {
        public static final WorkflowBlocker NONE = new WorkflowBlocker(
                false, Tone.OK, "", "", "", "", "", false, false);

        public final boolean blocked;
        public final Tone tone;
        public final String title;
        public final String pathDetail;
        public final String nextStep;
        public final String copyPrepLabel;
        public final String copyPrepCommand;
        public final boolean needsPrivilegeAction;
        public final boolean backupIsNotRestoreNotice;

        public WorkflowBlocker(
                boolean blocked,
                Tone tone,
                String title,
                String pathDetail,
                String nextStep,
                String copyPrepLabel,
                String copyPrepCommand,
                boolean needsPrivilegeAction,
                boolean backupIsNotRestoreNotice
        ) {
            this.blocked = blocked;
            this.tone = tone == null ? Tone.MUTED : tone;
            this.title = safe(title);
            this.pathDetail = safe(pathDetail);
            this.nextStep = safe(nextStep);
            this.copyPrepLabel = safe(copyPrepLabel);
            this.copyPrepCommand = safe(copyPrepCommand);
            this.needsPrivilegeAction = needsPrivilegeAction;
            this.backupIsNotRestoreNotice = backupIsNotRestoreNotice;
        }

        public boolean hasCopyPrep() {
            return !copyPrepLabel.isEmpty() && !copyPrepCommand.isEmpty();
        }
    }

    private DetailSectionPlanner() {}

    public static Route parseRoute(String rawTarget) {
        if (rawTarget == null) return new Route("", "", false);
        String trimmed = rawTarget.trim();
        if (trimmed.isEmpty()) return new Route("", "", false);
        String lower = trimmed.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "w01", "notes", "notes_search" -> {
                return new Route("debian", SEC_NOTES, true);
            }
            case "w02", "media", "transcode" -> {
                return new Route("mediacodec", SEC_MEDIA, true);
            }
            case "w03", "compute", "offline_compute" -> {
                return new Route("debian", SEC_COMPUTE, true);
            }
            case "w04", "backup", "restore" -> {
                return new Route("obsidian", SEC_BACKUP, true);
            }
            default -> {
                // fall through
            }
        }
        int hash = trimmed.indexOf('#');
        if (hash >= 0) {
            String svc = trimmed.substring(0, hash).trim();
            String sec = normalizeSection(trimmed.substring(hash + 1));
            return new Route(svc, sec, !sec.isEmpty());
        }
        return new Route(trimmed, "", false);
    }

    private static String normalizeSection(String raw) {
        if (raw == null) return "";
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "env", "runtime", "status" -> SEC_ENV;
            case "notes", "w01", "notes_search" -> SEC_NOTES;
            case "media", "w02", "queue", "transcode" -> SEC_MEDIA;
            case "compute", "w03", "offline_compute" -> SEC_COMPUTE;
            case "backup", "w04", "restore" -> SEC_BACKUP;
            case "history", "tasks", "lab", "snippets", "jobs" -> SEC_HISTORY;
            case "actions", "guide", "entry" -> SEC_ACTIONS;
            default -> "";
        };
    }

    public static String defaultSection(String serviceId) {
        if (serviceId == null) return "";
        return switch (serviceId) {
            case "debian" -> SEC_ENV;
            case "mediacodec" -> SEC_MEDIA;
            case "obsidian" -> SEC_BACKUP;
            default -> "";
        };
    }

    public static String resolveActiveSection(String serviceId, String requestedSection, String rememberedSection) {
        String req = normalizeSection(requestedSection);
        if (!req.isEmpty() && isLocalSection(serviceId, req)) {
            return req;
        }
        String mem = normalizeSection(rememberedSection);
        if (!mem.isEmpty() && isLocalSection(serviceId, mem)) {
            return mem;
        }
        return defaultSection(serviceId);
    }

    public static boolean isLocalSection(String serviceId, String sectionId) {
        if (serviceId == null || sectionId == null || sectionId.isEmpty()) return false;
        for (SectionTab tab : sectionsFor(serviceId)) {
            if (!tab.crossService && sectionId.equals(tab.id)) {
                return true;
            }
        }
        return false;
    }

    public static List<SectionTab> sectionsFor(String serviceId) {
        if (serviceId == null) return Collections.emptyList();
        List<SectionTab> tabs = new ArrayList<>(6);
        switch (serviceId) {
            case "debian" -> {
                tabs.add(new SectionTab(SEC_ENV, I18n.t("环境与队列", "Env & Queue"), "debian#env", false, true));
                tabs.add(new SectionTab(SEC_NOTES, I18n.t("笔记检索 W01", "Notes W01"), "debian#notes", false, true));
                tabs.add(new SectionTab(SEC_COMPUTE, I18n.t("离线计算 W03", "Compute W03"), "debian#compute", false, true));
                tabs.add(new SectionTab(SEC_HISTORY, I18n.t("历史与命令", "History & Lab"), "debian#history", false, true));
                tabs.add(new SectionTab(SEC_MEDIA, I18n.t("媒体转码 W02 ↗", "Media W02 ↗"), "mediacodec#media", true, false));
                tabs.add(new SectionTab(SEC_BACKUP, I18n.t("备份恢复 W04 ↗", "Backup W04 ↗"), "obsidian#backup", true, false));
            }
            case "mediacodec" -> {
                tabs.add(new SectionTab(SEC_MEDIA, I18n.t("媒体转码 W02", "Media W02"), "mediacodec#media", false, true));
                tabs.add(new SectionTab(SEC_HISTORY, I18n.t("队列任务", "Job Queue"), "mediacodec#history", false, true));
                tabs.add(new SectionTab(SEC_ACTIONS, I18n.t("入口与指引", "Actions & Guide"), "mediacodec#actions", false, true));
                tabs.add(new SectionTab(SEC_NOTES, I18n.t("笔记检索 W01 ↗", "Notes W01 ↗"), "debian#notes", true, false));
                tabs.add(new SectionTab(SEC_COMPUTE, I18n.t("离线计算 W03 ↗", "Compute W03 ↗"), "debian#compute", true, false));
                tabs.add(new SectionTab(SEC_BACKUP, I18n.t("备份恢复 W04 ↗", "Backup W04 ↗"), "obsidian#backup", true, false));
            }
            case "obsidian" -> {
                tabs.add(new SectionTab(SEC_BACKUP, I18n.t("备份恢复 W04", "Backup W04"), "obsidian#backup", false, true));
                tabs.add(new SectionTab(SEC_ACTIONS, I18n.t("入口与指引", "Actions & Guide"), "obsidian#actions", false, true));
                tabs.add(new SectionTab(SEC_NOTES, I18n.t("笔记检索 W01 ↗", "Notes W01 ↗"), "debian#notes", true, false));
                tabs.add(new SectionTab(SEC_COMPUTE, I18n.t("离线计算 W03 ↗", "Compute W03 ↗"), "debian#compute", true, false));
                tabs.add(new SectionTab(SEC_MEDIA, I18n.t("媒体转码 W02 ↗", "Media W02 ↗"), "mediacodec#media", true, false));
            }
            default -> {
                return Collections.emptyList();
            }
        }
        return Collections.unmodifiableList(tabs);
    }

    public static boolean isHighRiskAction(EntryAction action, ServiceActionPolicy.Decision decision) {
        if (action == null || action.type != ActionType.ROOT_ACTION) return false;
        return ServiceActionPolicy.isDisruptiveAction(action.target)
                || (decision != null && decision.confirmRequired)
                || "deb:notes-clear".equals(action.target);
    }

    public static ActionPartition partitionActions(
            List<EntryAction> actions,
            TelemetrySnapshot snapshot,
            StackMode detected,
            PrivilegeMode mode
    ) {
        if (actions == null || actions.isEmpty()) {
            return new ActionPartition(Collections.emptyList(), Collections.emptyList());
        }
        List<EvaluatedAction> safe = new ArrayList<>();
        List<EvaluatedAction> highRisk = new ArrayList<>();
        for (EntryAction action : actions) {
            ServiceActionPolicy.Decision dec = action.type == ActionType.ROOT_ACTION
                    ? ServiceActionPolicy.evaluate(action.target, snapshot, detected, mode)
                    : ServiceActionPolicy.Decision.allow(false);
            boolean enabled = action.type != ActionType.ROOT_ACTION || dec.allowed;
            boolean risky = isHighRiskAction(action, dec);
            EvaluatedAction eval = new EvaluatedAction(action, dec, risky, enabled);
            if (risky) highRisk.add(eval);
            else safe.add(eval);
        }
        return new ActionPartition(safe, highRisk);
    }

    public static SummaryState summarize(String serviceId, SummaryContext ctx) {
        String id = safe(serviceId);
        TelemetrySnapshot s = ctx == null ? null : ctx.snapshot;
        if (s == null || s.metrics == null) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("遥测已过期", "Telemetry Stale"),
                    I18n.t("未获取最新节点遥测数据", "No live node telemetry available"),
                    I18n.t("本地只读桥接暂不可达或快照已过期，写操作已保护禁用",
                            "Local telemetry bridge unreachable or stale; write actions are locked"),
                    I18n.t("返回主界面点击顶部「同步」恢复实时参数",
                            "Return and tap Sync to restore live parameters"),
                    false
            );
        }
        StackMode detected = ctx.detectedStack;
        PrivilegeMode priv = ctx.privilegeMode;
        if (ServiceActionPolicy.hasStackConflict(detected, s)) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("栈冲突", "Stack Conflict"),
                    I18n.t("本地探测运行栈与遥测上报不一致", "Detected runtime stack conflicts with telemetry"),
                    I18n.t("为防止误执行跨栈指令，当前所有特权写操作已阻断",
                            "Privileged actions are blocked until runtime stack matches telemetry"),
                    I18n.t("刷新遥测或前往「控制」页复检运行环境",
                            "Refresh telemetry or re-check runtime in Control"),
                    false
            );
        }

        ServiceItem live = findService(s, id);
        StackMode stack = ServiceActionPolicy.displayStack(detected, s);

        return switch (id) {
            case "debian" -> summarizeDebian(s, stack, priv, ctx);
            case "mediacodec" -> summarizeMediaCodec(s, stack, priv, ctx);
            case "obsidian" -> summarizeObsidian(s, stack, priv, ctx);
            case "fileshare" -> summarizeFileshare(s, live, priv);
            case "sshd", "syncthing", "op12_auto" -> summarizeSupervised(id, s, live, stack, priv);
            case "scrcpy" -> summarizeScrcpy(s, live);
            case "guard" -> summarizeGuard(s, live, priv);
            case "ai_inference" -> new SummaryState(
                    Tone.MUTED,
                    I18n.t("按计划暂缓", "Deferred"),
                    I18n.t("端口 8080 与 ~/workstation/models 目录已预留",
                            "Port 8080 and ~/workstation/models reserved"),
                    I18n.t("当前未部署本地推理引擎（不会伪造在线状态）",
                            "Local inference engine not deployed (status stays honest)"),
                    I18n.t("无需立即操作，待模型就位后再启用",
                            "No action needed until local GGUF models are staged"),
                    false
            );
            default -> new SummaryState(
                    live != null ? toneForState(live.state) : Tone.MUTED,
                    live != null ? live.statusLabel : I18n.t("未知", "Unknown"),
                    live != null ? PrivacyRedactor.redactText(live.summary) : I18n.t("边缘工作站模块", "Workstation module"),
                    "",
                    I18n.t("查看下方入口与操作说明", "Use the actions and guide below"),
                    false
            );
        };
    }

    private static SummaryState summarizeDebian(TelemetrySnapshot s, StackMode stack, PrivilegeMode priv, SummaryContext ctx) {
        DebianStatus d = s.metrics.debian != null ? s.metrics.debian : DebianStatus.ABSENT;
        DebianTaskSummary dt = s.metrics.debianTasks != null ? s.metrics.debianTasks : DebianTaskSummary.ABSENT;
        boolean rootOk = priv.hasRoot();

        if (!rootOk) {
            return new SummaryState(
                    Tone.WARN,
                    d.stateLabel(),
                    I18n.t("Debian " + s.debianVersion + " · " + d.nsModeLabel(),
                            "Debian " + s.debianVersion + " · " + d.nsModeLabel()),
                    I18n.t("当前无 Root 权限：仅可只读查看状态，受控任务与容器命令已禁用",
                            "No Root access: read-only status only; tasks and container commands disabled"),
                    I18n.t("先授权 Root（APatch / Magisk），或使用下方复制命令在终端手动操作",
                            "Grant Root (APatch / Magisk) or copy commands below for manual terminal use"),
                    true
            );
        }
        if ("ABSENT".equals(d.state) || "not installed".equals(s.debianVersion)) {
            return new SummaryState(
                    Tone.ERR,
                    I18n.t("未安装", "Absent"),
                    I18n.t("未检测到 /data/adb/debian/rootfs", "Debian rootfs not found"),
                    I18n.t("缺少 Debian 容器镜像，受控计算与笔记检索暂不可用",
                            "Debian rootfs missing; compute and notes search unavailable"),
                    I18n.t("点击「检查环境」确认路径，或在部署向导中安装容器",
                            "Tap Doctor to verify paths or deploy rootfs via Deploy Wizard"),
                    false
            );
        }
        if ("WAIT_UNLOCK".equals(d.state) || "ERROR".equals(d.state)) {
            return new SummaryState(
                    "ERROR".equals(d.state) ? Tone.ERR : Tone.WARN,
                    d.stateLabel(),
                    d.nsModeLabel() + " · " + d.summaryLine(),
                    d.reasonLabel(),
                    "WAIT_UNLOCK".equals(d.state)
                            ? I18n.t("先完成手机锁屏首次解锁共享存储，再刷新状态",
                                    "Unlock device storage first, then refresh status")
                            : I18n.t("先执行只读「检查环境」定位挂载原因，暂勿叠加挂载",
                                    "Run read-only Doctor first; avoid stacking mounts"),
                    false
            );
        }
        if (stack == StackMode.LEGACY_OP12 && dt.capable && !dt.fresh) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("任务待核验", "Tasks Unverified"),
                    d.nsModeLabel() + " · " + d.stateLabel(),
                    I18n.t("受控任务引擎状态尚未完成同启动对账",
                            "Task engine summary awaiting boot reconciliation"),
                    I18n.t("点击「刷新列表」触发状态核对后再提交 W01/W03 任务",
                            "Tap Refresh Tasks before submitting W01/W03 jobs"),
                    false
            );
        }
        if (stack == StackMode.LEGACY_OP12 && dt.capable && dt.waiting > 0) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("队列等待中", "Queue Waiting"),
                    I18n.t("受控引擎等待条件 · " + dt.activeReason, "Task engine waiting · " + dt.activeReason),
                    I18n.t("重任务受限于当前资源/温控/互斥锁：" + dt.activeReason,
                            "Heavy task deferred by resource/thermal/mutex guard: " + dt.activeReason),
                    I18n.t("可在「历史与命令」查看排队项；轻量笔记查询仍可优先执行",
                            "Check queued items in History & Lab; interactive queries keep priority"),
                    false
            );
        }
        if (stack == StackMode.LEGACY_OP12 && dt.capable && ctx.notesState == ProbeState.PENDING_CLEAR) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("笔记待清理", "Notes Pending Clear"),
                    d.nsModeLabel() + " · " + d.stateLabel(),
                    I18n.t("上次私有笔记索引清除未闭环，W01 检索已保护锁定",
                            "Previous private notes clear incomplete; W01 search locked"),
                    I18n.t("前往「笔记检索 W01」重试全部清除，离线计算 W03 不受影响",
                            "Jump to Notes W01 to finish clearing; Compute W03 stays available"),
                    false
            );
        }
        String headline = "READY".equals(d.state) || "BUSY".equals(d.state)
                ? (d.nsModeLabel() + " · " + d.summaryLine())
                : (d.nsModeLabel() + " · " + I18n.t("受控任务可按需隔离运行", "Isolated tasks ready on demand"));
        String next = stack == StackMode.LEGACY_OP12 && dt.capable
                ? I18n.t("使用下方分段直达 W01 笔记检索、W03 离线计算或「历史与命令」",
                        "Use section tabs below for Notes W01, Compute W03, or History & Lab")
                : I18n.t("点击「检查环境」只读体检，或在下方快捷实验台执行受控命令",
                        "Tap Doctor for read-only check or run commands in Debian Lab below");
        return new SummaryState(
                ("READY".equals(d.state) || "BUSY".equals(d.state) || (dt.capable && dt.fresh)) ? Tone.OK : Tone.ACCENT,
                d.stateLabel(),
                headline,
                "",
                next,
                false
        );
    }

    private static SummaryState summarizeMediaCodec(TelemetrySnapshot s, StackMode stack, PrivilegeMode priv, SummaryContext ctx) {
        TranscodeSummary tc = s.metrics.transcode != null ? s.metrics.transcode : TranscodeSummary.ABSENT;
        if (!priv.hasRoot()) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("需 Root", "Need Root"),
                    I18n.t("持久化硬件转码队列（HEVC / H.264，禁 AV1）", "Persistent MediaCodec queue (HEVC / H.264, no AV1)"),
                    I18n.t("当前无 Root 权限，无法读取队列或提交转码任务",
                            "Root required to read media/in and enqueue jobs"),
                    I18n.t("点击「授权权限」解锁转码队列，或先准备 /sdcard/Workstation/media/in 视频",
                            "Grant Root to unlock queue, or stage videos in /sdcard/Workstation/media/in"),
                    true
            );
        }
        if (!tc.capable || stack != StackMode.LEGACY_OP12) {
            return new SummaryState(
                    Tone.MUTED,
                    I18n.t("队列未安装", "Queue Absent"),
                    I18n.t("当前栈未检测到 v4.5 op12_tcq 持久化队列", "v4.5 op12_tcq queue backend absent on this stack"),
                    I18n.t("缺少持久化队列脚本，仅可查阅路径说明或检查媒体目录",
                            "Persistent queue script missing; only inspection and guidance available"),
                    I18n.t("使用下方「检查媒体目录」核对文件位置", "Use Inspect Media below to check files"),
                    false
            );
        }
        if (tc.running > 0) {
            String pct = tc.activePct >= 0 ? (tc.activePct + "%") : I18n.t("进行中", "Active");
            return new SummaryState(
                    Tone.ACCENT,
                    I18n.t("转码中 " + pct, "Encoding " + pct),
                    I18n.t("运行 " + tc.running + " · 排队 " + tc.queued + " · 完成 " + tc.done,
                            "Run " + tc.running + " · Q " + tc.queued + " · Done " + tc.done),
                    "",
                    I18n.t("退出 App 不中断任务；可在「队列任务」随时取消或核验进度",
                            "Survives App exit; monitor or cancel safely in Job Queue"),
                    false
            );
        }
        if (tc.waiting > 0 || tc.failed > 0 || tc.interrupted > 0) {
            String reason = tc.waiting > 0
                    ? I18n.t("排队任务等待条件：" + TranscodeSummary.reasonLabel(tc.activeReason),
                            "Queued job waiting: " + TranscodeSummary.reasonLabel(tc.activeReason))
                    : I18n.t("存在异常任务（中断 " + tc.interrupted + " · 失败 " + tc.failed + "）",
                            "Attention jobs (Interrupted " + tc.interrupted + " · Failed " + tc.failed + ")");
            return new SummaryState(
                    Tone.WARN,
                    tc.waiting > 0 ? I18n.t("等待条件", "Waiting") : I18n.t("需处理", "Attention"),
                    I18n.t("待转 " + s.mediaInCount + " · 完成 " + tc.done,
                            "In " + s.mediaInCount + " · Done " + tc.done),
                    reason,
                    I18n.t("前往「队列任务」查看失败原因、重试中断项或等待条件恢复",
                            "Open Job Queue to inspect errors, retry interrupted jobs, or wait for guard"),
                    false
            );
        }
        if (!ctx.tcqInputsError.isEmpty()) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("目录读取失败", "List Failed"),
                    I18n.t("输入列表刷新异常（已保留上次缓存）", "Failed to read media/in (cached list preserved)"),
                    ctx.tcqInputsError,
                    I18n.t("确认存储已解锁后点击「刷新队列」重试", "Confirm storage unlocked and tap Refresh"),
                    false
            );
        }
        if (ctx.tcqInputsLoaded && ctx.tcqInputsCount == 0 && s.mediaInCount == 0) {
            return new SummaryState(
                    Tone.MUTED,
                    I18n.t("待放入视频", "No Inputs"),
                    I18n.t("队列空闲 · 已完成 " + tc.done + " 项", "Queue idle · " + tc.done + " completed"),
                    I18n.t("输入目录 " + PATH_MEDIA_IN + " 暂无待转码视频（不会自动建目录）",
                            "No videos found in " + PATH_MEDIA_IN + " (dirs are never auto-created)"),
                    I18n.t("将视频放入 media/in 后点「刷新队列」，手动勾选文件提交",
                            "Place videos in media/in, tap Refresh, and select files explicitly"),
                    false
            );
        }
        return new SummaryState(
                Tone.OK,
                I18n.t("队列就绪", "Queue Ready"),
                I18n.t("待选 " + Math.max(s.mediaInCount, ctx.tcqInputsCount) + " 项 · 已完成 " + tc.done + " 项",
                        Math.max(s.mediaInCount, ctx.tcqInputsCount) + " input(s) · " + tc.done + " done"),
                "",
                I18n.t("在「媒体转码 W02」勾选文件、确认参数后提交（输出至 media/out）",
                        "Select files in Media W02, confirm codec/scale, and submit to media/out"),
                false
        );
    }

    private static SummaryState summarizeObsidian(TelemetrySnapshot s, StackMode stack, PrivilegeMode priv, SummaryContext ctx) {
        if (!priv.hasRoot()) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("需 Root 核验", "Need Root"),
                    s.metrics.vaultReady
                            ? I18n.t("笔记镜像 " + s.obsidianFiles + " 篇 · 备份未核验",
                                    "Vault mirror " + s.obsidianFiles + " notes · backup unverified")
                            : I18n.t("笔记镜像未就绪 · 备份未核验", "Vault mirror pending · backup unverified"),
                    I18n.t("本地版本化备份核验与快照操作需 Root 权限（不会伪造已备份）",
                            "Local backup verification and snapshots require Root (never fabricated)"),
                    I18n.t("点击「授权权限」核验本地备份，或直接点「打开 Obsidian」查阅笔记",
                            "Grant Root to verify local backups, or tap Open Obsidian to read notes"),
                    true
            );
        }
        if (stack != StackMode.LEGACY_OP12) {
            return new SummaryState(
                    Tone.MUTED,
                    I18n.t("基础镜像模式", "Mirror Only"),
                    s.metrics.vaultReady
                            ? I18n.t("本地镜像就绪 (" + s.obsidianFiles + " 篇)", "Vault ready (" + s.obsidianFiles + " notes)")
                            : I18n.t("镜像目录待同步", "Vault mirror pending"),
                    I18n.t("当前运行栈未提供版本快照引擎，可使用 Syncthing 或 PC 脚本同步",
                            "Versioned snapshot engine unavailable on this stack; use Syncthing or PC script"),
                    I18n.t("打开 Obsidian 或复制同步命令完成双端同步",
                            "Open Obsidian or copy sync commands below"),
                    false
            );
        }
        if (!s.metrics.vaultReady) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("镜像未就绪", "Vault Pending"),
                    I18n.t("未检测到就绪目录 " + PATH_OBSIDIAN_MIRROR,
                            "Mirror directory " + PATH_OBSIDIAN_MIRROR + " not ready"),
                    I18n.t("笔记镜像尚未同步到位，无法基于镜像创建快照",
                            "Vault mirror is unavailable; snapshot source not ready"),
                    I18n.t("在 PC 运行 op12-ctl sync-push 同步镜像，或切换测试样例目录演练",
                            "Run op12-ctl sync-push from PC, or use sample source for local drill"),
                    false
            );
        }
        BackupStatusInfo bk = ctx.backupStatus;
        if (ctx.backupLoading) {
            return new SummaryState(
                    Tone.ACCENT,
                    I18n.t("核验中", "Verifying"),
                    I18n.t("镜像 " + s.obsidianFiles + " 篇 · 正在核验本地快照仓库",
                            s.obsidianFiles + " notes · verifying local snapshot repo"),
                    "",
                    I18n.t("等待核验完成后再执行校验或恢复演练", "Wait for verification before verify/restore"),
                    false
            );
        }
        if (!bk.valid) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("备份未核验", "Unverified"),
                    I18n.t("镜像 " + s.obsidianFiles + " 篇 · 本地快照状态未核验",
                            s.obsidianFiles + " notes · local backup unverified"),
                    ctx.backupError.isEmpty()
                            ? I18n.t("尚未确认 " + PATH_BACKUPS_LOCAL + " 的快照状态（绝不冒充已恢复）",
                                    "Snapshot state under " + PATH_BACKUPS_LOCAL + " unverified (never treated as restored)")
                            : ctx.backupError,
                    I18n.t("在「备份恢复 W04」点击「重新核验」或「预览差异」",
                            "Tap Re-verify or Preview Diff in Backup W04"),
                    false
            );
        }
        if (!bk.hasLatestSnapshot()) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("尚无快照", "No Snapshots"),
                    I18n.t("镜像 " + s.obsidianFiles + " 篇 · 本地 0 版 · 远端" + (bk.remoteEnabled ? "已配" : "禁用"),
                            s.obsidianFiles + " notes · 0 local snaps · remote " + (bk.remoteEnabled ? "on" : "off")),
                    I18n.t("尚未在 " + PATH_BACKUPS_LOCAL + " 创建可恢复版本，校验与恢复演练暂不可用",
                            "No snapshots under " + PATH_BACKUPS_LOCAL + "; verify and restore stay disabled"),
                    I18n.t("先点「预览差异」核对变更，再「创建快照」（不传播删除）",
                            "Tap Preview Diff first, then Create Snapshot (no delete propagation)"),
                    false
            );
        }
        boolean drilled = bk.lastRestoreWall > 0L;
        String blocker = drilled
                ? (bk.remoteEnabled ? "" : I18n.t("远端服务器传输未配置（仅保存于手机本地，不自动外传）",
                        "Remote server transfer disabled_unconfigured (phone-local storage only)"))
                : I18n.t("已有本地快照，但尚未执行恢复演练：备份存在不等于已完成真实恢复",
                        "Local snapshots exist without a restore drill: backup status is not a verified restore");
        return new SummaryState(
                drilled ? Tone.OK : Tone.ACCENT,
                I18n.t("本地 " + bk.snapshots + " 版", bk.snapshots + " Local Snaps"),
                I18n.t("最新 " + bk.latest + " · " + (drilled ? "已演练恢复" : "未演练恢复") + " · 远端" + (bk.remoteEnabled ? "已配" : "禁用"),
                        "Latest " + bk.latest + " · " + (drilled ? "drill verified" : "no restore drill")
                                + " · remote " + (bk.remoteEnabled ? "on" : "off")),
                blocker,
                drilled
                        ? I18n.t("可随时「预览差异」增量创建新版本，或点「校验最新」核验 SHA-256",
                                "Run Preview Diff for incremental snapshots or Verify Latest for SHA-256 check")
                        : I18n.t("建议执行一次「恢复至新目录」演练（仅写入空目录，绝不覆盖源目录）",
                                "Run Restore Drill into a fresh empty directory (never overwrites source)"),
                false
        );
    }

    private static SummaryState summarizeFileshare(TelemetrySnapshot s, ServiceItem live, PrivilegeMode priv) {
        String meshIp = ServiceActionPolicy.meshIp(s);
        boolean hasIp = !meshIp.isEmpty();
        if (!priv.hasShell()) {
            return new SummaryState(
                    Tone.WARN,
                    live != null ? live.statusLabel : I18n.t("只读", "Read-Only"),
                    I18n.t("按需私有 HTTP 网关（仅绑定 Tailscale 端口 8088）",
                            "On-demand private HTTP gateway (Tailscale-only port 8088)"),
                    I18n.t("当前无 Root/Shizuku 权限，无法启停文件网关",
                            "Root or Shizuku required to start/stop file gateway"),
                    I18n.t("先授权权限，再在 Tailscale 在线时按需开启",
                            "Authorize privilege, then start on demand when Tailscale is online"),
                    true
            );
        }
        if (!s.metrics.servicesFresh) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("遥测刷新中", "Syncing"),
                    I18n.t("服务状态尚未刷新完成", "Service telemetry refreshing"),
                    I18n.t("服务遥测已过期，已安全禁用网关启停开关",
                            "Service telemetry stale; start/stop safely disabled"),
                    I18n.t("等待同步完成或返回点击顶部「同步」", "Wait for sync or tap Sync in top bar"),
                    false
            );
        }
        if (s.fileshareRunning) {
            return new SummaryState(
                    hasIp ? Tone.OK : Tone.WARN,
                    I18n.t("运行中", "Running"),
                    hasIp
                            ? I18n.t("已绑定 Tailscale 加密网段 · 共享 /sdcard/Workstation/shared",
                                    "Bound to Tailscale mesh · sharing /sdcard/Workstation/shared")
                            : I18n.t("网关运行中，但 Tailscale 地址暂不可用",
                                    "Gateway running while Tailscale address is unavailable"),
                    hasIp ? "" : I18n.t("当前无有效 Tailscale IPv4，对端暂无法访问；仍可安全停止网关",
                            "No valid Tailscale IPv4 for peers; stopping gateway remains allowed"),
                    hasIp
                            ? I18n.t("点「复制网关地址」或「浏览器打开」下载文件，用完即停",
                                    "Use Copy URL or Open in Browser on peers, then stop when done")
                            : I18n.t("先检查 Tailscale 连接，或直接点击「停止文件网关」释放资源",
                                    "Check Tailscale link or tap Stop Gateway to release resources"),
                    false
            );
        }
        if (!hasIp) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("等待组网", "Waiting Mesh"),
                    I18n.t("共享目录 /sdcard/Workstation/shared · 网关未开启",
                            "Shared dir /sdcard/Workstation/shared · gateway stopped"),
                    I18n.t("未检测到有效 Tailscale IPv4，为防暴露至公网/局域网已阻止开启",
                            "No valid Tailscale IPv4; start blocked to prevent LAN/public exposure"),
                    I18n.t("先建立 Tailscale 组网并等待地址分配，再开启文件网关",
                            "Connect Tailscale and wait for IP assignment before starting"),
                    false
            );
        }
        return new SummaryState(
                Tone.ACCENT,
                I18n.t("按需待命", "On-Demand"),
                I18n.t("Tailscale 已就绪 · 共享目录 /sdcard/Workstation/shared",
                        "Tailscale ready · shared dir /sdcard/Workstation/shared"),
                "",
                I18n.t("将文件放入 shared 目录后点击「开启文件网关」，传输完毕即可关闭",
                        "Place files in shared/, tap Start Gateway, and stop after transfer"),
                false
        );
    }

    private static SummaryState summarizeSupervised(
            String id, TelemetrySnapshot s, ServiceItem live, StackMode stack, PrivilegeMode priv) {
        WatchdogStatus w = s.metrics.watchdog;
        ServiceSupervision sv = (w != null && w.capable) ? w.forUiServiceId(id) : null;
        boolean running = switch (id) {
            case "sshd" -> s.sshdRunning;
            case "syncthing" -> s.syncthingRunning;
            case "op12_auto" -> s.autoRunning;
            default -> false;
        };
        if (stack == StackMode.SHIZUKU_SHELL && ("sshd".equals(id) || "op12_auto".equals(id))) {
            return new SummaryState(
                    Tone.MUTED,
                    I18n.t("免 Root 受限", "Non-Root Mode"),
                    "sshd".equals(id)
                            ? I18n.t("请在 Termux 内直接运行 sshd（端口 8022）", "Run sshd directly inside Termux (port 8022)")
                            : I18n.t("内核级调频调度需要 Root；当前改由软件温控降载",
                                    "Kernel profile scheduler requires Root; soft thermal guard active"),
                    I18n.t("Shizuku 免 Root 栈不托管 Root 系统守护", "Shizuku stack does not manage Root daemons"),
                    "sshd".equals(id)
                            ? I18n.t("点「打开 Termux」或复制本地连接命令", "Tap Open Termux or copy local SSH command")
                            : I18n.t("如需完整内核调度，请切换 Root 环境", "Root privilege required for kernel scheduling"),
                    false
            );
        }
        if (!priv.hasRoot()) {
            return new SummaryState(
                    running ? Tone.OK : Tone.WARN,
                    live != null ? live.statusLabel : (running ? I18n.t("运行中", "Running") : I18n.t("已停止", "Stopped")),
                    live != null ? PrivacyRedactor.redactText(live.summary) : "",
                    I18n.t("当前为只读模式：启停、日志与自愈恢复动作需 Root 权限",
                            "Read-only mode: start/stop, logs, and recovery require Root"),
                    I18n.t("点击「授权权限」解锁运维控制，或仅使用下方打开/复制入口",
                            "Grant Root for daemon control, or use read-only open/copy actions"),
                    true
            );
        }
        if (sv != null && "PAUSED".equals(sv.state)) {
            return new SummaryState(
                    Tone.WARN,
                    sv.stateLabel(),
                    sv.desiredLabel() + " (" + sv.actual + ")",
                    I18n.t("巡检自愈已暂停或触发重试预算上限：" + sv.reasonLabel(),
                            "Self-healing paused or retry budget reached: " + sv.reasonLabel()),
                    I18n.t("先查看日志排查根因，再使用「手动恢复自愈」或重新启动",
                            "Check logs first, then use Recover & Reset or Start"),
                    false
            );
        }
        if (!running) {
            boolean manualStopped = sv != null && "stopped".equalsIgnoreCase(sv.desired);
            return new SummaryState(
                    manualStopped ? Tone.MUTED : Tone.ERR,
                    manualStopped ? I18n.t("已手动停止", "Manually Stopped") : I18n.t("未运行", "Stopped"),
                    sv != null ? (sv.desiredLabel() + " · " + sv.reasonLabel()) : I18n.t("服务进程当前未活跃", "Service process inactive"),
                    manualStopped
                            ? I18n.t("已记录跨重启手动停止意图，巡检守护不会自动拉起",
                                    "Manual-stop intent persisted across reboots; watchdog will not auto-heal")
                            : I18n.t("守护进程未运行，远程访问或后台任务将受影响",
                                    "Daemon is not running; dependent workflows are interrupted"),
                    I18n.t("点击下方「常用安全操作」中的启动或查看日志排查",
                            "Use Start or View Log under Safe Actions below"),
                    false
            );
        }
        String extraNext = switch (id) {
            case "sshd" -> ServiceActionPolicy.meshIp(s).isEmpty()
                    ? I18n.t("可使用 USB/本地命令接入；等待 Tailscale 分配后可复制无线命令",
                            "Connect via Local/USB command; wireless SSH appears once Tailscale IP is assigned")
                    : I18n.t("点击「复制无线地址」在 PC 端接入（含敏感复制二次确认）",
                            "Tap Copy Mesh Cmd to connect from PC (confirmed sensitive copy)");
            case "syncthing" -> I18n.t("点「打开 Web 控制台」核对同步目录，或「查看同步日志」审计",
                    "Tap Open Web UI to inspect folders or view Sync Log");
            default -> I18n.t("保持常驻即可按负载自动切换档位，点「查看调度日志」核对记录",
                    "Keep running for automatic workload scaling; inspect Scheduler Log as needed");
        };
        return new SummaryState(
                Tone.OK,
                live != null ? live.statusLabel : I18n.t("运行中", "Running"),
                sv != null ? (sv.stateLabel() + " · " + sv.reasonLabel()) : (live != null ? PrivacyRedactor.redactText(live.summary) : ""),
                "",
                extraNext,
                false
        );
    }

    private static SummaryState summarizeScrcpy(TelemetrySnapshot s, ServiceItem live) {
        boolean active = s.virtualDisplayActive || s.activeLeases.contains("desktop");
        return new SummaryState(
                active ? Tone.ACCENT : Tone.MUTED,
                live != null ? live.statusLabel : (active ? I18n.t("串流中", "Active") : I18n.t("待命", "Standby")),
                active
                        ? I18n.t("独立虚拟屏与 desktop 性能租约活跃中", "Off-screen virtual display and desktop lease active")
                        : I18n.t("PC 端按需拉起 2K/1080p 虚拟屏，无常驻耗电", "Launched on demand from PC; zero idle overhead"),
                "",
                I18n.t("复制桌面启动命令在 Windows 运行 op12-ctl desktop",
                        "Copy desktop command and run op12-ctl desktop on Windows"),
                false
        );
    }

    private static SummaryState summarizeGuard(TelemetrySnapshot s, ServiceItem live, PrivilegeMode priv) {
        if (!s.guardRunning) {
            return new SummaryState(
                    Tone.ERR,
                    I18n.t("守护停止", "Guard Stopped"),
                    I18n.t("80% 限充与 43.5°C 壳温软限频守护未运行",
                            "80% charge limit and 43.5C thermal guard inactive"),
                    I18n.t("长时插电与高负载期间缺乏自动热保护",
                            "Missing thermal and battery protection under sustained load"),
                    priv.hasRoot()
                            ? I18n.t("点「查看温控日志」排查原因，并前往「服务」或「控制」检查守护",
                                    "Inspect Thermal Log and verify daemon health in Services/Control")
                            : I18n.t("需先授权 Root 权限以查看日志与恢复守护",
                                    "Authorize Root to inspect logs and recover guard"),
                    !priv.hasRoot()
            );
        }
        if (s.thermalThrottled) {
            return new SummaryState(
                    Tone.WARN,
                    I18n.t("温控限频中", "Throttling"),
                    String.format(Locale.US, I18n.t("壳温 %.1f°C · 电池 %.1f°C · 正在保护降频",
                            "Shell %.1fC · Battery %.1fC · thermal cap active"), s.shellTempC, s.battTempC),
                    I18n.t("机身温度已触及警戒阈值，重型转码与计算任务将自动让路等待",
                            "Thermal threshold reached; heavy transcode/compute jobs defer automatically"),
                    I18n.t("保持散热，待壳温回落至 39.5°C 以下自动恢复满血",
                            "Allow cooling below 39.5C shell for automatic recovery"),
                    false
            );
        }
        return new SummaryState(
                Tone.OK,
                live != null ? live.statusLabel : I18n.t("守护中", "Active"),
                String.format(Locale.US, I18n.t("壳温 %.1f°C · 电池 %d%% · 目标限充 80%%",
                        "Shell %.1fC · Battery %d%% · 80%% limit target"), s.shellTempC, s.batteryCap),
                "",
                I18n.t("点击「查看温控日志」核对限充与温控记录", "Tap Thermal Log to audit charge and thermal events"),
                false
        );
    }

    public static WorkflowBlocker evaluateW01Blocker(
            SummaryContext ctx, String activeScopePath, ScopeInspection lastScopeInspect) {
        if (ctx == null || ctx.snapshot == null || ctx.snapshot.metrics == null) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("遥测已过期", "Telemetry Stale"),
                    I18n.t("目标路径：" + safePath(activeScopePath, PATH_NOTES_SCOPE),
                            "Target path: " + safePath(activeScopePath, PATH_NOTES_SCOPE)),
                    I18n.t("先同步遥测后再执行范围预检或索引", "Sync telemetry before inspecting or indexing"),
                    "", "", false, false);
        }
        if (!ctx.privilegeMode.hasRoot()) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("缺少 Root 授权", "Root Authorization Required"),
                    I18n.t("授权目录：" + PATH_NOTES_SCOPE + " 或 " + PATH_OBSIDIAN_MIRROR + "/<子目录>",
                            "Authorized paths: " + PATH_NOTES_SCOPE + " or " + PATH_OBSIDIAN_MIRROR + "/<subdir>"),
                    I18n.t("点击「授权权限」后即可只读预检并建立私有索引（零写入正式笔记库）",
                            "Grant Root to inspect scopes and build private indexes (zero writes to vault)"),
                    "", "", true, false);
        }
        if (ctx.notesState == ProbeState.CLEARING) {
            return new WorkflowBlocker(true, Tone.ACCENT,
                    I18n.t("正在清除私有索引", "Clearing Private Indexes"),
                    I18n.t("所有范围的私有索引与历史查询结果正在安全清除", "Clearing private indexes and query history across all scopes"),
                    I18n.t("请等待清理完成回执后再恢复检索", "Wait for clear acknowledgement before searching"),
                    "", "", false, false);
        }
        if (ctx.notesState == ProbeState.PENDING_CLEAR) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("上次清理未闭环", "Previous Clear Incomplete"),
                    I18n.t("为保障隐私清除保护，检索与索引已锁定，直到清除确认完成",
                            "Search and indexing remain locked until private clear completes"),
                    I18n.t("点击下方「清除全部索引与查询」完成闭环后再继续",
                            "Tap Clear All Indexes & Queries below to finish cleanup"),
                    "", "", false, false);
        }
        if (ctx.notesState == ProbeState.UNSUPPORTED) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("后端缺少清除协议 v2", "Clear Protocol v2 Missing"),
                    I18n.t("设备端受控任务脚本版本过旧，无法确认私有索引清除回执",
                            "Device task script lacks v2 clear confirmation protocol"),
                    I18n.t("请升级设备端 op12_deb_task 脚本后刷新任务列表",
                            "Update op12_deb_task on device, then refresh tasks"),
                    "", "", false, false);
        }
        if (ctx.notesState == ProbeState.UNCHECKED) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("待核验清除保护协议", "Verify Clear Protection"),
                    I18n.t("当前范围：" + safePath(activeScopePath, PATH_NOTES_SCOPE),
                            "Active scope: " + safePath(activeScopePath, PATH_NOTES_SCOPE)),
                    I18n.t("点击「刷新列表」确认后端清除协议 v2 后即可解锁搜索与增量更新",
                            "Tap Refresh Tasks to verify clear protocol v2 and unlock search"),
                    "", "", false, false);
        }
        if (!ctx.notesScopesError.isEmpty()) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("范围目录读取失败", "Failed to List Note Scopes"),
                    I18n.t("检查路径：" + PATH_NOTES_SCOPE + " 与 " + PATH_OBSIDIAN_MIRROR + "（" + ctx.notesScopesError + "）",
                            "Checked paths: " + PATH_NOTES_SCOPE + " & " + PATH_OBSIDIAN_MIRROR + " (" + ctx.notesScopesError + ")"),
                    I18n.t("确认存储已解锁后点击「刷新范围」，或复制命令在终端检查目录",
                            "Confirm storage unlocked and tap Refresh Scopes, or copy prep command"),
                    I18n.t("复制准备命令", "Copy Prep Cmd"),
                    "mkdir -p " + PATH_NOTES_SCOPE,
                    false, false);
        }
        if (ctx.notesScopesLoaded && ctx.notesScopesCount == 0) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("未配置可用笔记范围", "No Authorized Notes Scope Found"),
                    I18n.t("未发现 " + PATH_NOTES_SCOPE + " 或 " + PATH_OBSIDIAN_MIRROR + "/<子目录>（App 不会擅自创建目录）",
                            "Neither " + PATH_NOTES_SCOPE + " nor " + PATH_OBSIDIAN_MIRROR + "/<subdir> exists (App never auto-creates dirs)"),
                    I18n.t("复制下方准备命令手动建样例目录，或在 PC 运行 op12-ctl sync-push 同步镜像后点「刷新范围」",
                            "Copy prep command to create sample dir manually, or run op12-ctl sync-push then Refresh Scopes"),
                    I18n.t("复制准备命令", "Copy Prep Cmd"),
                    "mkdir -p " + PATH_NOTES_SCOPE,
                    false, false);
        }
        if (lastScopeInspect != null && lastScopeInspect.overQuota) {
            return new WorkflowBlocker(true, Tone.ERR,
                    I18n.t("目录超出 64MB 单次上限", "Scope Exceeds 64MB Cap"),
                    I18n.t("超限路径：" + safePath(activeScopePath, PATH_NOTES_SCOPE) + " · " + lastScopeInspect.summaryLine(),
                            "Over-quota path: " + safePath(activeScopePath, PATH_NOTES_SCOPE) + " · " + lastScopeInspect.summaryLine()),
                    I18n.t("请改选范围更小的 obsidian_mirror/<子目录> 后重新检查范围",
                            "Pick a smaller obsidian_mirror/<subdir> and inspect again"),
                    "", "", false, false);
        }
        if (lastScopeInspect != null && (!lastScopeInspect.ok || lastScopeInspect.fileCount == 0)) {
            String path = safePath(activeScopePath, PATH_NOTES_SCOPE);
            return new WorkflowBlocker(true, Tone.WARN,
                    !lastScopeInspect.ok
                            ? I18n.t("范围预检失败", "Scope Inspection Failed")
                            : I18n.t("该目录暂无可索引 .md 笔记", "No .md Notes in Scope"),
                    I18n.t("路径：" + path + "（不会擅自创建或写入目录）",
                            "Path: " + path + " (App never auto-creates or writes here)"),
                    I18n.t("切换其他已同步子目录，或放入 .md 笔记后再次点「检查范围」",
                            "Switch to another synced subdir or place .md notes, then tap Inspect"),
                    I18n.t("复制准备命令", "Copy Prep Cmd"),
                    "mkdir -p " + PATH_NOTES_SCOPE,
                    false, false);
        }
        return WorkflowBlocker.NONE;
    }

    public static WorkflowBlocker evaluateW02Blocker(SummaryContext ctx, int selectedCount) {
        if (ctx == null || ctx.snapshot == null || ctx.snapshot.metrics == null) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("遥测已过期", "Telemetry Stale"),
                    I18n.t("输入目录：" + PATH_MEDIA_IN + " · 输出目录：" + PATH_MEDIA_OUT,
                            "Input: " + PATH_MEDIA_IN + " · Output: " + PATH_MEDIA_OUT),
                    I18n.t("先同步遥测再刷新转码队列", "Sync telemetry before refreshing transcode queue"),
                    "", "", false, false);
        }
        if (!ctx.privilegeMode.hasRoot()) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("缺少 Root 授权", "Root Authorization Required"),
                    I18n.t("输入目录：" + PATH_MEDIA_IN + "（HEVC/H.264 硬件编码，禁 AV1）",
                            "Input dir: " + PATH_MEDIA_IN + " (HEVC/H.264 HW, AV1 disabled)"),
                    I18n.t("点击「授权权限」后即可扫描输入目录并提交队列",
                            "Grant Root to scan media/in and enqueue transcode jobs"),
                    "", "", true, false);
        }
        if (!ctx.tcqInputsError.isEmpty()) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("输入目录读取失败", "Input Scan Failed"),
                    I18n.t("目录 " + PATH_MEDIA_IN + " 读取异常：" + ctx.tcqInputsError,
                            "Failed reading " + PATH_MEDIA_IN + ": " + ctx.tcqInputsError),
                    I18n.t("确认存储权限与目录存在后点击「刷新队列」重试",
                            "Verify storage is unlocked and tap Refresh"),
                    I18n.t("复制准备命令", "Copy Prep Cmd"),
                    "mkdir -p " + PATH_MEDIA_IN + " " + PATH_MEDIA_OUT,
                    false, false);
        }
        if (ctx.tcqInputsLoaded && ctx.tcqInputsCount == 0) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("输入目录暂无视频文件", "No Input Videos Found"),
                    I18n.t("路径：" + PATH_MEDIA_IN + " 为空或不存在（输出写入 " + PATH_MEDIA_OUT + "；App 不自动建目录）",
                            "Path " + PATH_MEDIA_IN + " is empty or absent (outputs go to " + PATH_MEDIA_OUT + "; never auto-created)"),
                    I18n.t("复制准备命令创建目录并传入视频，再点「刷新队列」并手动勾选文件",
                            "Copy prep command to stage videos, tap Refresh, then select files explicitly"),
                    I18n.t("复制准备命令", "Copy Prep Cmd"),
                    "mkdir -p " + PATH_MEDIA_IN + " " + PATH_MEDIA_OUT,
                    false, false);
        }
        if (ctx.tcqInputsLoaded && ctx.tcqInputsCount > 0 && selectedCount <= 0) {
            return new WorkflowBlocker(true, Tone.ACCENT,
                    I18n.t("请先手动勾选待转码文件", "Select Input Files Explicitly"),
                    I18n.t("已在 " + PATH_MEDIA_IN + " 发现 " + ctx.tcqInputsCount + " 个视频；安全策略禁止默认全选",
                            ctx.tcqInputsCount + " video(s) in " + PATH_MEDIA_IN + "; auto-select is disabled for safety"),
                    I18n.t("点击下方文件行勾选目标视频，再点击「提交转码」",
                            "Tap file row(s) below to select, then tap Submit"),
                    "", "", false, false);
        }
        return WorkflowBlocker.NONE;
    }

    public static WorkflowBlocker evaluateW03Blocker(
            SummaryContext ctx, String currentFileName, FileInspection lastFileInspect) {
        if (ctx == null || ctx.snapshot == null || ctx.snapshot.metrics == null) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("遥测已过期", "Telemetry Stale"),
                    I18n.t("样本目录：" + PATH_SAMPLES, "Samples dir: " + PATH_SAMPLES),
                    I18n.t("先同步遥测后再运行离线计算模板", "Sync telemetry before running compute templates"),
                    "", "", false, false);
        }
        if (!ctx.privilegeMode.hasRoot()) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("缺少 Root 授权", "Root Authorization Required"),
                    I18n.t("样本目录：" + PATH_SAMPLES + "（64MB 输入 / 32MB 输出 / SQLite 只读）",
                            "Samples dir: " + PATH_SAMPLES + " (64MB in / 32MB out / SQLite read-only)"),
                    I18n.t("点击「授权权限」后即可扫描样本、探测表头/表结构并提交受控计算",
                            "Grant Root to list samples, inspect schemas, and run compute jobs"),
                    "", "", true, false);
        }
        if (lastFileInspect != null && lastFileInspect.overQuota) {
            return new WorkflowBlocker(true, Tone.ERR,
                    I18n.t("样本文件超出 64MB 限额", "File Exceeds 64MB Input Cap"),
                    I18n.t("路径：" + PATH_SAMPLES + "/" + safe(currentFileName) + " 超出安全输入配额",
                            "Path: " + PATH_SAMPLES + "/" + safe(currentFileName) + " exceeds 64MB cap"),
                    I18n.t("请改选不超过 64MB 的 CSV / JSON / SQLite 样本文件",
                            "Select a CSV / JSON / SQLite file within 64MB"),
                    "", "", false, false);
        }
        if (!ctx.computeFilesError.isEmpty()) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("样本目录读取失败", "Failed to List Samples"),
                    I18n.t("路径：" + PATH_SAMPLES + "（" + ctx.computeFilesError + "）",
                            "Path: " + PATH_SAMPLES + " (" + ctx.computeFilesError + ")"),
                    I18n.t("确认目录存在后点击「刷新样本」，或复制准备命令手动创建",
                            "Ensure directory exists and tap Refresh Samples, or copy prep command"),
                    I18n.t("复制准备命令", "Copy Prep Cmd"),
                    "mkdir -p " + PATH_SAMPLES,
                    false, false);
        }
        if (ctx.computeFilesLoaded && ctx.computeFilesCount == 0) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("未检测到样本目录或文件", "Samples Directory Missing or Empty"),
                    I18n.t("未在 " + PATH_SAMPLES + " 找到 .csv / .json / .db 文件（App 不会擅自创建目录）",
                            "No .csv / .json / .db files in " + PATH_SAMPLES + " (App never auto-creates dirs)"),
                    I18n.t("复制准备命令创建目录并放入样本后点「刷新样本」，或手输文件名后点「探测结构」",
                            "Copy prep command to stage samples then Refresh Samples, or type filename and tap Inspect Schema"),
                    I18n.t("复制准备命令", "Copy Prep Cmd"),
                    "mkdir -p " + PATH_SAMPLES,
                    false, false);
        }
        if (safe(currentFileName).trim().isEmpty()) {
            return new WorkflowBlocker(true, Tone.ACCENT,
                    I18n.t("请先选择或输入样本文件名", "Select or Enter a Sample File"),
                    I18n.t("允许目录：" + PATH_SAMPLES + "（仅允许单级文件名，拒绝越界路径）",
                            "Allowed dir: " + PATH_SAMPLES + " (single-level filename only)"),
                    I18n.t("点选上方文件标签或手动输入文件名，再点「探测结构」或「运行」",
                            "Tap a file chip or enter filename, then Inspect Schema or Run"),
                    "", "", false, false);
        }
        return WorkflowBlocker.NONE;
    }

    public static WorkflowBlocker evaluateW04Blocker(SummaryContext ctx, String srcPath, String destRoot) {
        String safeSrc = safePath(srcPath, PATH_NOTES_SCOPE);
        String safeDest = safePath(destRoot, PATH_BACKUPS_LOCAL);
        if (ctx == null || ctx.snapshot == null || ctx.snapshot.metrics == null) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("遥测已过期，备份未核验", "Telemetry Stale · Backup Unverified"),
                    I18n.t("源目录：" + safeSrc + " · 本地保存端：" + safeDest,
                            "Source: " + safeSrc + " · Local repo: " + safeDest),
                    I18n.t("先同步遥测后再核验本地快照（绝不把离线状态当作已备份或已恢复）",
                            "Sync telemetry before verifying snapshots (offline never implies backed up or restored)"),
                    "", "", false, true);
        }
        if (!ctx.privilegeMode.hasRoot()) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("缺少 Root 授权，备份未核验", "Root Required · Backup Unverified"),
                    I18n.t("源目录：" + safeSrc + " · 本地保存端：" + safeDest,
                            "Source: " + safeSrc + " · Local repo: " + safeDest),
                    I18n.t("点击「授权权限」核验真实快照状态；授权前所有备份与恢复动作保持禁用",
                            "Grant Root to verify real snapshot state; backup/restore stay disabled until authorized"),
                    "", "", true, true);
        }
        if (!ctx.snapshot.metrics.vaultReady && PATH_OBSIDIAN_MIRROR.equals(safeSrc)) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("Obsidian 镜像尚未就绪", "Vault Mirror Not Ready"),
                    I18n.t("目录 " + PATH_OBSIDIAN_MIRROR + " 尚未就绪（App 不会擅自建库）",
                            "Directory " + PATH_OBSIDIAN_MIRROR + " is not ready (App never creates vault)"),
                    I18n.t("在 Windows 运行 op12-ctl sync-push 同步镜像，或切换样例源目录演练",
                            "Run op12-ctl sync-push on Windows, or switch source to sample dir for drill"),
                    I18n.t("复制同步命令", "Copy Sync Cmd"),
                    "op12-ctl sync-push",
                    false, true);
        }
        BackupStatusInfo bk = ctx.backupStatus;
        if (!bk.valid) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("本地备份状态未核验", "Local Backup Status Unverified"),
                    I18n.t("保存端：" + safeDest + (ctx.backupError.isEmpty() ? "" : (" · " + ctx.backupError)),
                            "Storage: " + safeDest + (ctx.backupError.isEmpty() ? "" : (" · " + ctx.backupError))),
                    I18n.t("点击「重新核验」读取真实快照列表；未核验前不提供校验与恢复",
                            "Tap Re-verify to query snapshots; verify and restore stay disabled until verified"),
                    "", "", false, true);
        }
        if (!bk.hasLatestSnapshot()) {
            return new WorkflowBlocker(true, Tone.WARN,
                    I18n.t("本地尚无已提交快照", "No Local Snapshots Yet"),
                    I18n.t("保存端：" + safeDest + "（当前 0 版 · 远端传输" + (bk.remoteEnabled ? "已配" : "未配置禁用") + "）",
                            "Storage: " + safeDest + " (0 snapshots · remote " + (bk.remoteEnabled ? "enabled" : "disabled_unconfigured") + ")"),
                    I18n.t("先点「预览差异」检查增量内容，确认无误再「创建快照」（单向不传播删除）",
                            "Tap Preview Diff first, then Create Snapshot (one-way, no delete propagation)"),
                    "", "", false, true);
        }
        if (bk.lastRestoreWall <= 0L) {
            return new WorkflowBlocker(false, Tone.ACCENT,
                    I18n.t("已存本地快照（尚未验证真实恢复）", "Local Snapshot Present (Restore Not Yet Drilled)"),
                    I18n.t("保存端：" + safeDest + " · 仅代表手机本地快照已存在，不等于已完成恢复验证；远端传输"
                            + (bk.remoteEnabled ? "已授权" : "未配置(禁用)"),
                            "Storage: " + safeDest + " · Snapshot presence is NOT a verified restore; remote transfer "
                                    + (bk.remoteEnabled ? "enabled" : "disabled_unconfigured")),
                    I18n.t("点击「恢复至新目录」将最新快照校验 SHA-256 并还原到全新空目录（不覆盖源目录）",
                            "Tap Restore Drill to verify SHA-256 and restore into a new empty directory (source untouched)"),
                    "", "", false, true);
        }
        if (!bk.remoteEnabled) {
            return new WorkflowBlocker(false, Tone.MUTED,
                    I18n.t("仅手机本地保存（远端未配置）", "Phone-Local Only (Remote Unconfigured)"),
                    I18n.t("保存端：" + safeDest + " · 已完成本地恢复演练；远端服务器传输处于 disabled_unconfigured",
                            "Storage: " + safeDest + " · Local restore drilled; remote server transfer is disabled_unconfigured"),
                    I18n.t("如需异地备份，请按文档另行授权配置远端目标，App 不越权外传",
                            "Configure an authorized remote target separately if off-device backup is needed"),
                    "", "", false, false);
        }
        return WorkflowBlocker.NONE;
    }

    private static ServiceItem findService(TelemetrySnapshot s, String id) {
        if (s == null || id.isEmpty()) return null;
        for (ServiceItem item : ServiceCatalogMapper.map(s)) {
            if (id.equals(item.id)) return item;
        }
        return null;
    }

    private static Tone toneForState(ServiceItem.State state) {
        if (state == null) return Tone.MUTED;
        return switch (state) {
            case RUNNING -> Tone.OK;
            case ACTIVE -> Tone.ACCENT;
            case IDLE -> Tone.MUTED;
            case DEFERRED -> Tone.WARN;
            case STOPPED, ALERT -> Tone.ERR;
        };
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String safePath(String path, String fallback) {
        String t = safe(path).trim();
        return t.isEmpty() ? fallback : t;
    }
}
