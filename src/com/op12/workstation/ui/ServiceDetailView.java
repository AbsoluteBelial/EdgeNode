package com.op12.workstation.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.data.RuntimeLocator;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.DetailSectionPlanner;
import com.op12.workstation.domain.DetailSectionPlanner.ActionPartition;
import com.op12.workstation.domain.DetailSectionPlanner.EvaluatedAction;
import com.op12.workstation.domain.DetailSectionPlanner.SectionTab;
import com.op12.workstation.domain.DetailSectionPlanner.SummaryContext;
import com.op12.workstation.domain.DetailSectionPlanner.SummaryState;
import com.op12.workstation.domain.DetailSectionPlanner.Tone;
import com.op12.workstation.domain.DetailSectionPlanner.WorkflowBlocker;
import com.op12.workstation.domain.NotesAccess;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.ServiceGuideCatalog;
import com.op12.workstation.model.DebianStatus;
import com.op12.workstation.model.DebianTaskSummary;
import com.op12.workstation.model.DebianTaskSummary.BackupStatusInfo;
import com.op12.workstation.model.DebianTaskSummary.ComputeFileEntry;
import com.op12.workstation.model.DebianTaskSummary.FileInspection;
import com.op12.workstation.model.DebianTaskSummary.ScopeEntry;
import com.op12.workstation.model.DebianTaskSummary.ScopeInspection;
import com.op12.workstation.model.DebianTaskSummary.TaskItem;
import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.TranscodeSummary;
import com.op12.workstation.model.TranscodeSummary.InputMedia;
import com.op12.workstation.model.TranscodeSummary.JobPage;
import com.op12.workstation.model.TranscodeSummary.TranscodeJob;
import com.op12.workstation.model.WatchdogStatus;
import com.op12.workstation.model.WatchdogStatus.ServiceSupervision;
import com.op12.workstation.ui.DesignSystem.ButtonVariant;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ServiceDetailView extends LinearLayout {
    public interface Callbacks {
        void onBack();
        void onNavigateRoute(String route);
        void onRefreshNotesScopes();
        void onRefreshComputeFiles();
        void onRefreshBackupStatus(String destRoot);
        void onCopyPrepCommand(String label, String command);
        void onEntryAction(EntryAction action);
        void onRunCustomDebian(String command);
        void onPinSnippet(String command);
        void onRemoveSnippet(String command);
        void onCopyOutput(String output);
        void onAuthorizePrivilege();
        void onRefreshTranscodeQueue(int offset);
        void onSubmitTranscode(List<String> files, String codec, String bitrate, String scale, boolean allowSw);
        void onCancelTranscodeJob(String jobId);
        void onRetryTranscodeJob(String jobId);
        void onRefreshDebianTasks();
        void onSubmitDebianTask(String template, String srcRoot, String filesCsv, String argsJson, boolean scanMd);
        void onCancelDebianTask(String taskId);
        void onRetryDebianTask(String taskId);
        void onPreviewDebianTaskResult(TaskItem task);
        void onInspectNotesScope(String rootId, String relSubdir);
        void onSelectComputeFile(String fileName);
        void onInspectComputeFile(String rootDir, String fileName);
        void onRunBackupAction(String action, String srcPath, String destRoot, String snapshot, String targetDir);
    }

    private static final String[] CODEC_VALUES = {"hevc", "h264", "hevc_sw"};
    private static final String[] SCALE_VALUES = {"1080p", "keep", "720p"};
    private static final String[] BITRATE_VALUES = {"8M", "12M", "4M"};

    private final Callbacks callbacks;
    private final ScrollView scroll;
    private final LinearLayout topBar, scrollRoot, body;
    private final ConsoleOutputCard outputCard;
    private final TextView btnBack, txtTitle, txtStatus;
    private final GradientDrawable statusDotBg;
    private AlertDialog activeDialog = null;

    private String currentServiceId = "";
    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private TelemetrySnapshot lastSnapshot = null;
    private String lastStructureKey = "";
    private TextView liveDetailView = null;

    // Top Summary Card refs (updated in-place without view rebuild)
    private TextView sumStatusPill, sumHeadline, sumBlockerLabel, sumBlockerVal, sumNextStep, sumPrivBtn;
    private View sumBlockerContainer;

    // Section navigation & collapse state (mutated in-place without view rebuild or focus loss)
    private final Map<String, String> activeSectionByService = new HashMap<>();
    private final Set<String> collapsedSections = new HashSet<>();
    private String activeSectionId = "";
    private final Map<String, View> sectionAnchors = new HashMap<>();
    private final Map<String, View> sectionBodies = new HashMap<>();
    private final Map<String, TextView> sectionToggleLabels = new HashMap<>();
    private final Map<String, TextView> navTabViews = new HashMap<>();
    private final Set<String> crossNavTabIds = new HashSet<>();

    // Structured supervision card refs (updated in-place without view rebuild)
    private TextView supStatePill, supValDesired, supValReason, supValAction, supValBudget, supValWatchdog;

    // Structured Debian runtime card refs (v4.6.0 / v4.7.0 / v4.9.2 private ns)
    private TextView debStatePill, debValNs, debValCore, debValWs, debValVault, debValActive, debValReason;
    private TextView dtWorkerPill, dtKpiActive, dtKpiWait, dtKpiDone, dtKpiFail;
    private List<TaskItem> debTasks = Collections.emptyList();
    private int debTasksVersion = 0;
    private String selectedComputeTpl = "csv_summary";
    private final NotesAccess notesAccess;
    private boolean notesOutput;
    private String draftNotesQuery = "";
    private String draftComputeFile = "data.csv";
    private String draftComputeParam = "amount";
    private List<ScopeEntry> notesScopes = Collections.emptyList();
    private boolean notesScopesLoaded = false;
    private String notesScopesError = "";
    private String selectedScopeRoot = "notes_scope";
    private String selectedScopeSub = "";
    private ScopeInspection lastScopeInspect = null;
    private List<ComputeFileEntry> computeFiles = Collections.emptyList();
    private boolean computeFilesLoaded = false;
    private String computeFilesError = "";
    private FileInspection lastFileInspect = null;
    private BackupStatusInfo backupStatus = BackupStatusInfo.UNVERIFIED;
    private boolean backupLoading = false;
    private String backupErrorMsg = "";
    private String backupSrcPath = DetailSectionPlanner.PATH_NOTES_SCOPE;
    private String backupDestRoot = DetailSectionPlanner.PATH_BACKUPS_LOCAL;
    private int workflowMetaVersion = 0;
    private long detailOpenGen = 0;

    // Structured MediaCodec queue refs (updated in-place without view rebuild)
    private TextView tcqWorkerPill, tcqKpiActive, tcqKpiWait, tcqKpiDone, tcqKpiIssue, tcqActiveDetail, tcqW02Summary, tcqBtnSubmit, tcqBtnToggleAll;
    private ProgressBar tcqActiveBar;
    private final List<SelectableMediaRow> mediaRows = new ArrayList<>();

    private EditText customDebianInput = null;
    private EditText notesQueryInput = null;
    private EditText computeFileInput = null;
    private EditText computeParamInput = null;
    private boolean updatingComputeInput = false;
    private String lastDraftCommand = "";
    private int lastTopInsetPx = 0;
    private List<String> pinnedSnippets = new ArrayList<>();
    private List<String> commandHistory = new ArrayList<>();
    private List<InputMedia> tcqInputs = Collections.emptyList();
    private final Set<String> selectedInputs = new LinkedHashSet<>();
    private JobPage tcqJobPage = new JobPage(0, 0, 10, Collections.emptyList());
    private String tcqInputsError = "";
    private String tcqJobsError = "";
    private boolean tcqInputsLoaded = false;
    private boolean tcqJobsLoaded = false;
    private String tcqCodec = "hevc";
    private String tcqBitrate = "8M";
    private String tcqScale = "1080p";
    private int tcqPageOffset = 0;
    private int tcqDataVersion = 0;

    private static final class SelectableMediaRow {
        final String fileName;
        final LinearLayout container;
        final TextView checkBadge;

        SelectableMediaRow(String fileName, LinearLayout container, TextView checkBadge) {
            this.fileName = fileName;
            this.container = container;
            this.checkBadge = checkBadge;
        }
    }

    public ServiceDetailView(Context ctx, NotesAccess notesAccess, Callbacks callbacks) {
        super(ctx);
        this.notesAccess = notesAccess;
        this.callbacks = callbacks;
        setOrientation(VERTICAL);
        setBackgroundColor(DesignSystem.BG);

        // Default collapse prose guide on long Debian page so tasks stay immediately scannable
        collapsedSections.add("debian:guide");

        topBar = DesignSystem.row(ctx);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        DesignSystem.applyTopBarPadding(topBar, 0);

        btnBack = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.SURFACE, DesignSystem.HAIRLINE);
        btnBack.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        btnBack.setMinWidth(DesignSystem.dp(ctx, 76));
        btnBack.setPadding(
                DesignSystem.dp(ctx, DesignSystem.SPACE_4),
                DesignSystem.dp(ctx, DesignSystem.SPACE_2),
                DesignSystem.dp(ctx, DesignSystem.SPACE_4),
                DesignSystem.dp(ctx, DesignSystem.SPACE_2));
        btnBack.setOnClickListener(v -> callbacks.onBack());
        LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        topBar.addView(btnBack, bLp);

        txtTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_PRIMARY, true);
        txtTitle.setSingleLine(true);
        txtTitle.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(txtTitle, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        statusDotBg = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
        View dot = new View(ctx);
        dot.setBackground(statusDotBg);
        dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams dLp = new LayoutParams(
                DesignSystem.dp(ctx, DesignSystem.DOT_DP), DesignSystem.dp(ctx, DesignSystem.DOT_DP));
        dLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        dLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        topBar.addView(dot, dLp);

        txtStatus = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, true);
        topBar.addView(txtStatus);

        addView(DesignSystem.maxWidthContainer(ctx, topBar, DesignSystem.MAX_WIDTH_FORM_DP));
        addView(DesignSystem.hairline(ctx, DesignSystem.SPACE_0));

        scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        scrollRoot = DesignSystem.col(ctx);
        DesignSystem.applyPagePadding(scrollRoot);
        body = DesignSystem.col(ctx);
        scrollRoot.addView(body);

        // Persistent Output Console Card
        outputCard = new ConsoleOutputCard(ctx, DesignSystem.SPACE_0, callbacks::onCopyOutput);
        ((LayoutParams) outputCard.getLayoutParams()).topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_6);

        scrollRoot.addView(outputCard);
        scroll.addView(DesignSystem.maxWidthContainer(ctx, scrollRoot, DesignSystem.MAX_WIDTH_FORM_DP));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        applyLanguage();
    }

    @Override
    protected void onDetachedFromWindow() {
        dismissActiveDialog();
        super.onDetachedFromWindow();
    }

    private void dismissActiveDialog() {
        if (activeDialog != null) {
            if (activeDialog.isShowing()) activeDialog.dismiss();
            activeDialog = null;
        }
    }

    private void showConfirmDialog(Context ctx, String title, String message, String positiveLabel, Runnable onConfirm) {
        dismissActiveDialog();
        activeDialog = new AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(I18n.t("取消", "Cancel"), null)
                .setPositiveButton(positiveLabel, (d, w) -> onConfirm.run())
                .create();
        activeDialog.setOnDismissListener(d -> {
            if (activeDialog == d) activeDialog = null;
        });
        activeDialog.show();
    }

    private void refreshIfVisible(String requiredServiceId, boolean forceRebuild) {
        boolean match = requiredServiceId == null
                ? !currentServiceId.isEmpty()
                : requiredServiceId.equals(currentServiceId);
        if (match && getVisibility() == VISIBLE) {
            if (forceRebuild) lastStructureKey = "";
            syncContent();
        }
    }

    public void applySystemTopInset(int topPx) {
        lastTopInsetPx = topPx;
        DesignSystem.applyTopBarPadding(topBar, topPx);
    }

    public void applyResponsiveLayout() {
        DesignSystem.applyTopBarPadding(topBar, lastTopInsetPx);
        DesignSystem.applyPagePadding(scrollRoot);
        outputCard.applyCardPadding();
        refreshIfVisible(null, true);
    }

    public void setPinnedSnippets(List<String> snippets) {
        this.pinnedSnippets = new ArrayList<>(snippets);
        refreshIfVisible("debian", false);
    }

    public void setCommandHistory(List<String> history) {
        this.commandHistory = new ArrayList<>(history);
        // Must force rebuild because commandHistory.size() stays capped at 5.
        refreshIfVisible("debian", true);
    }

    public void applyLanguage() {
        btnBack.setText(I18n.t("‹ 返回", "‹ Back"));
        btnBack.setContentDescription(I18n.t("返回上一页", "Navigate back"));
        outputCard.applyLanguage();
        if (!currentServiceId.isEmpty()) {
            lastStructureKey = "";
            syncContent();
        }
    }

    public boolean isDebianOpen() {
        return "debian".equals(currentServiceId) && getVisibility() == VISIBLE;
    }

    public boolean isObsidianOpen() {
        return "obsidian".equals(currentServiceId) && getVisibility() == VISIBLE;
    }

    public boolean isMediaCodecOpen() {
        return "mediacodec".equals(currentServiceId) && getVisibility() == VISIBLE;
    }

    public String getBackupDestRoot() {
        return backupDestRoot;
    }

    public void revokeNotes() {
        draftNotesQuery = "";
        if (notesQueryInput != null) notesQueryInput.setText("");
        lastScopeInspect = null;
        if (notesOutput) {
            outputCard.clearAndHide();
            notesOutput = false;
        }
        List<TaskItem> otherTasks = new ArrayList<>();
        for (TaskItem item : debTasks) {
            if (!NotesAccess.isNotes(item.template)) otherTasks.add(item);
        }
        setDebianTasks(otherTasks);
    }

    public boolean isNotesTask(String taskId) {
        if (taskId == null || taskId.isEmpty()) return false;
        for (TaskItem item : debTasks) {
            if (taskId.equals(item.taskId)) return NotesAccess.isNotes(item.template);
        }
        return false;
    }

    public void syncNotesState() {
        if (isDebianOpen()) {
            syncContent();
        }
    }

    public void setDebianTasks(List<TaskItem> items) {
        this.debTasks = items == null ? Collections.emptyList() : new ArrayList<>(items);
        this.debTasksVersion++;
        refreshIfVisible("debian", false);
    }

    public void setNotesScopes(List<ScopeEntry> scopes) {
        List<ScopeEntry> next = scopes == null ? Collections.emptyList() : new ArrayList<>(scopes);
        boolean unchanged = this.notesScopesLoaded && this.notesScopesError.isEmpty()
                && sameScopes(this.notesScopes, next);
        this.notesScopes = next;
        this.notesScopesLoaded = true;
        this.notesScopesError = "";
        if (!unchanged) {
            this.workflowMetaVersion++;
            refreshIfVisible("debian", false);
        }
    }

    public void markNotesScopesError(String error) {
        String msg = (error == null || error.trim().isEmpty())
                ? I18n.t("无法读取授权笔记目录列表", "Failed to list authorized note scopes")
                : error.trim();
        this.notesScopesLoaded = true;
        this.notesScopesError = msg;
        this.workflowMetaVersion++;
        refreshIfVisible("debian", false);
    }

    public void setScopeInspection(ScopeInspection info) {
        this.lastScopeInspect = info;
        this.workflowMetaVersion++;
        refreshIfVisible("debian", false);
    }

    public void setComputeFiles(List<ComputeFileEntry> files) {
        List<ComputeFileEntry> next = files == null ? Collections.emptyList() : new ArrayList<>(files);
        boolean unchanged = this.computeFilesLoaded && this.computeFilesError.isEmpty()
                && sameComputeFiles(this.computeFiles, next);
        this.computeFiles = next;
        this.computeFilesLoaded = true;
        this.computeFilesError = "";
        if (!unchanged) {
            this.workflowMetaVersion++;
            refreshIfVisible("debian", false);
        }
    }

    public void markComputeFilesError(String error) {
        String msg = (error == null || error.trim().isEmpty())
                ? I18n.t("无法读取 /sdcard/Workstation/samples 目录", "Failed to read /sdcard/Workstation/samples")
                : error.trim();
        this.computeFilesLoaded = true;
        this.computeFilesError = msg;
        this.workflowMetaVersion++;
        refreshIfVisible("debian", false);
    }

    public void setFileInspection(FileInspection info) {
        FileInspection next = (info != null && info.ok) ? info : null;
        if (this.lastFileInspect == null && next == null) {
            return;
        }
        this.lastFileInspect = next;
        this.workflowMetaVersion++;
        refreshIfVisible("debian", false);
    }

    public boolean isCurrentComputeFile(String fileName) {
        String target = fileName == null ? "" : fileName.trim();
        String cur = computeFileInput != null
                ? computeFileInput.getText().toString().trim()
                : (draftComputeFile == null ? "" : draftComputeFile.trim());
        return !target.isEmpty() && target.equals(cur);
    }

    public void setBackupStatus(BackupStatusInfo info) {
        if (info == null || !info.valid) {
            clearBackupStatus(false, I18n.t("备份状态未核验或返回异常", "Backup status unverified or invalid"));
            return;
        }
        this.backupStatus = info;
        this.backupLoading = false;
        this.backupErrorMsg = "";
        this.workflowMetaVersion++;
        refreshIfVisible("obsidian", false);
    }

    public void clearBackupStatus(boolean loading, String errorMsg) {
        this.backupStatus = BackupStatusInfo.UNVERIFIED;
        this.backupLoading = loading;
        this.backupErrorMsg = errorMsg == null ? "" : errorMsg;
        this.workflowMetaVersion++;
        refreshIfVisible("obsidian", false);
    }

    public void setTranscodeInputs(List<InputMedia> inputs) {
        this.tcqInputs = inputs == null ? Collections.emptyList() : new ArrayList<>(inputs);
        this.tcqInputsError = "";
        this.tcqInputsLoaded = true;
        // Q10: Never auto-select all files! Keep only still-existing user selections; empty stays empty.
        selectedInputs.retainAll(extractNames(this.tcqInputs));
        tcqDataVersion++;
        refreshIfVisible("mediacodec", false);
    }

    public void markTranscodeInputsError(String error) {
        this.tcqInputsError = error == null || error.isEmpty()
                ? I18n.t("输入列表刷新失败（显示上次结果）", "Failed to refresh inputs (showing cached)")
                : error;
        tcqDataVersion++;
        refreshIfVisible("mediacodec", false);
    }

    public void setTranscodeJobPage(JobPage page) {
        this.tcqJobPage = page == null ? new JobPage(0, 0, 10, Collections.emptyList()) : page;
        this.tcqPageOffset = this.tcqJobPage.offset;
        this.tcqJobsError = "";
        this.tcqJobsLoaded = true;
        tcqDataVersion++;
        refreshIfVisible("mediacodec", false);
    }

    public void markTranscodeJobsError(String error) {
        this.tcqJobsError = error == null || error.isEmpty()
                ? I18n.t("任务列表刷新失败（显示上次结果）", "Failed to refresh queue (showing cached)")
                : error;
        tcqDataVersion++;
        refreshIfVisible("mediacodec", false);
    }

    private static Set<String> extractNames(List<InputMedia> list) {
        Set<String> s = new LinkedHashSet<>();
        for (InputMedia m : list) s.add(m.name);
        return s;
    }

    private static boolean sameScopes(List<ScopeEntry> a, List<ScopeEntry> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            ScopeEntry sa = a.get(i);
            ScopeEntry sb = b.get(i);
            if (!sa.rootId.equals(sb.rootId) || !sa.relSubdir.equals(sb.relSubdir) || sa.sample != sb.sample) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameComputeFiles(List<ComputeFileEntry> a, List<ComputeFileEntry> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            ComputeFileEntry fa = a.get(i);
            ComputeFileEntry fb = b.get(i);
            if (!fa.name.equals(fb.name) || fa.sizeBytes != fb.sizeBytes || !fa.kind.equals(fb.kind)) {
                return false;
            }
        }
        return true;
    }

    public void open(String serviceId, TelemetrySnapshot snapshot, PrivilegeMode mode) {
        open(serviceId, "", snapshot, mode);
    }

    public void open(String serviceId, String requestedSection, TelemetrySnapshot snapshot, PrivilegeMode mode) {
        dismissActiveDialog();
        this.detailOpenGen++;
        this.currentServiceId = serviceId;
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        this.lastSnapshot = snapshot;
        this.outputCard.setVisibility(GONE);
        this.lastStructureKey = "";
        this.lastFileInspect = null;
        this.tcqPageOffset = 0;

        String remembered = activeSectionByService.get(serviceId);
        this.activeSectionId = DetailSectionPlanner.resolveActiveSection(serviceId, requestedSection, remembered);
        if (!this.activeSectionId.isEmpty()) {
            activeSectionByService.put(serviceId, this.activeSectionId);
            collapsedSections.remove(collapseKey(serviceId, this.activeSectionId));
        }

        if ("debian".equals(serviceId)) {
            this.notesScopesLoaded = false;
            this.notesScopesError = "";
            this.computeFilesLoaded = false;
            this.computeFilesError = "";
        } else if ("obsidian".equals(serviceId)) {
            this.backupStatus = BackupStatusInfo.UNVERIFIED;
            this.backupLoading = this.privilegeMode.hasRoot();
            this.backupErrorMsg = "";
        }
        scroll.scrollTo(0, 0);
        syncContent();
        if (requestedSection != null && !requestedSection.isEmpty() && !this.activeSectionId.isEmpty()) {
            scrollToSection(this.activeSectionId);
        }
        if ("mediacodec".equals(serviceId) && this.privilegeMode.hasRoot()) {
            callbacks.onRefreshTranscodeQueue(0);
        }
    }

    public void onClosed() {
        dismissActiveDialog();
        this.detailOpenGen++;
        if ("obsidian".equals(currentServiceId)) {
            this.backupStatus = BackupStatusInfo.UNVERIFIED;
            this.backupLoading = false;
            this.backupErrorMsg = "";
        }
    }

    public void updateSnapshot(TelemetrySnapshot snapshot) {
        this.lastSnapshot = snapshot;
        refreshIfVisible(null, false);
    }

    public void setPrivilegeMode(PrivilegeMode mode) {
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        refreshIfVisible(null, false);
    }

    public void showRunning(String label) {
        notesOutput = false;
        outputCard.showRunning(I18n.t("正在执行: ", "Running: "), label, I18n.t("请稍候...", "Executing..."));
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    public void showNotesRunning(String label) {
        showRunning(label);
        notesOutput = true;
    }

    public void showNotesOutput(String label, boolean ok, String output) {
        showOutput(label, ok, output);
        notesOutput = true;
    }

    public void showOutput(String label, boolean ok, String output) {
        notesOutput = false;
        outputCard.showOutput(label, ok, output);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private SummaryContext buildSummaryContext() {
        return new SummaryContext(
                lastSnapshot,
                RuntimeLocator.getDetected(),
                privilegeMode,
                notesAccess.probeState(),
                backupStatus,
                backupLoading,
                backupErrorMsg,
                notesScopesLoaded,
                notesScopes.size(),
                notesScopesError,
                computeFilesLoaded,
                computeFiles.size(),
                computeFilesError,
                tcqInputsLoaded,
                tcqInputs.size(),
                tcqInputsError
        );
    }

    private void syncContent() {
        String key = computeStructureKey();
        if (!key.equals(lastStructureKey)) {
            int savedScrollY = scroll.getScrollY();
            int focusedField = 0;
            int selStart = -1;
            int selEnd = -1;
            if (customDebianInput != null) {
                lastDraftCommand = customDebianInput.getText().toString();
                if (customDebianInput.hasFocus()) {
                    focusedField = 1;
                    selStart = customDebianInput.getSelectionStart();
                    selEnd = customDebianInput.getSelectionEnd();
                }
            }
            if (notesQueryInput != null) {
                draftNotesQuery = notesAccess.canUse() ? notesQueryInput.getText().toString() : "";
                if (notesQueryInput.hasFocus()) {
                    focusedField = 2;
                    selStart = notesQueryInput.getSelectionStart();
                    selEnd = notesQueryInput.getSelectionEnd();
                }
            }
            if (computeFileInput != null) {
                draftComputeFile = computeFileInput.getText().toString();
                if (computeFileInput.hasFocus()) {
                    focusedField = 3;
                    selStart = computeFileInput.getSelectionStart();
                    selEnd = computeFileInput.getSelectionEnd();
                }
            }
            if (computeParamInput != null) {
                draftComputeParam = computeParamInput.getText().toString();
                if (computeParamInput.hasFocus()) {
                    focusedField = 4;
                    selStart = computeParamInput.getSelectionStart();
                    selEnd = computeParamInput.getSelectionEnd();
                }
            }
            buildStructure();
            lastStructureKey = key;
            EditText targetFocus = switch (focusedField) {
                case 1 -> customDebianInput;
                case 2 -> notesQueryInput;
                case 3 -> computeFileInput;
                case 4 -> computeParamInput;
                default -> null;
            };
            if (targetFocus != null && targetFocus.isEnabled()) {
                int len = targetFocus.getText().length();
                int s0 = selStart < 0 ? len : Math.min(selStart, len);
                int s1 = selEnd < 0 ? s0 : Math.min(Math.max(s0, selEnd), len);
                targetFocus.requestFocus();
                targetFocus.setSelection(s0, s1);
            }
            if (savedScrollY > 0) {
                scroll.post(() -> scroll.setScrollY(savedScrollY));
            }
        }
        bindLiveHeader();
    }

    private String computeStructureKey() {
        TelemetrySnapshot s = lastSnapshot;
        StackMode detected = RuntimeLocator.getDetected();
        StackMode reported = s != null ? s.reportedStack : StackMode.NONE;
        boolean servicesFresh = s != null && s.metrics != null && s.metrics.servicesFresh;
        boolean storageFresh = s != null && s.metrics != null && s.metrics.storageFresh;
        boolean stateFlag = switch (currentServiceId) {
            case "debian" -> s != null && s.debianMounted;
            case "sshd" -> s != null && s.sshdRunning;
            case "syncthing" -> s != null && s.syncthingRunning;
            case "fileshare" -> s != null && s.fileshareRunning;
            case "op12_auto" -> s != null && s.autoRunning;
            default -> false;
        };
        String svcKey = "";
        if ("debian".equals(currentServiceId)) {
            if (s != null && s.metrics != null && s.metrics.debian != null) {
                DebianStatus d = s.metrics.debian;
                svcKey = "|deb=" + d.capable + ":" + d.privateNsCapable + ":" + d.nsMode
                        + ":" + d.state + ":" + d.ownership + ":" + d.reason
                        + ":" + d.coreReady + ":" + d.workspaceReady + ":" + d.vaultReady
                        + ":" + (d.activeProcs == 0) + ":" + (s.debianVersion);
            }
            svcKey += "|na=" + notesAccess.generation() + ":" + notesAccess.isClearing()
                    + ":" + notesAccess.canClear() + ":" + notesAccess.canUse()
                    + "|sc=" + notesScopesLoaded + ":" + notesScopes.size() + ":" + notesScopesError.hashCode()
                    + "|cf=" + computeFilesLoaded + ":" + computeFiles.size() + ":" + computeFilesError.hashCode();
        } else if ("sshd".equals(currentServiceId) || "fileshare".equals(currentServiceId)) {
            svcKey = "|ts=" + ServiceActionPolicy.meshIp(s);
        } else if ("syncthing".equals(currentServiceId)) {
            svcKey = "|stid=" + (s != null && !s.syncthingId.isEmpty());
        } else if ("obsidian".equals(currentServiceId)) {
            svcKey = "|bk=" + backupLoading + ":" + backupStatus.valid + ":" + backupStatus.snapshots
                    + ":" + backupStatus.latest + ":" + backupStatus.lastRestoreWall
                    + ":" + backupStatus.remoteEnabled + ":" + backupSrcPath + ":" + backupErrorMsg.hashCode();
        }
        return currentServiceId + "|" + I18n.get().code + "|" + privilegeMode + "|" + detected + ":" + reported
                + "|" + stateFlag + "|sf=" + servicesFresh + ":" + storageFresh
                + svcKey
                + "|dt=" + debTasksVersion + ":" + selectedComputeTpl + ":" + workflowMetaVersion
                + "|tcq=" + tcqDataVersion
                + "|" + DesignSystem.windowSizeClass(getContext())
                + "|" + pinnedSnippets.hashCode() + "|" + commandHistory.size();
    }

    private boolean isSupervisedService() {
        return "sshd".equals(currentServiceId)
                || "syncthing".equals(currentServiceId)
                || "op12_auto".equals(currentServiceId);
    }

    private void bindLiveHeader() {
        ServiceItem liveItem = findLiveItem(currentServiceId, lastSnapshot);
        if (liveItem != null) {
            txtTitle.setText(liveItem.name);
            int color = DesignSystem.colorForState(liveItem.state);
            statusDotBg.setColor(color);
            txtStatus.setText(liveItem.statusLabel);
            txtStatus.setTextColor(color);
            if (liveDetailView != null) {
                String detail = liveItem.detail;
                // Avoid duplicating supervision summary line when dedicated structured card is shown below
                if (isSupervisedService()) {
                    int nl = detail.indexOf('\n');
                    if (nl > 0) detail = detail.substring(0, nl);
                }
                liveDetailView.setText(I18n.t("实时参数: ", "Live: ") + detail);
            }
        } else {
            statusDotBg.setColor(DesignSystem.TEXT_TERTIARY);
            txtStatus.setText(I18n.t("已过期", "Stale"));
            txtStatus.setTextColor(DesignSystem.TEXT_TERTIARY);
            if (liveDetailView != null) {
                liveDetailView.setText(I18n.t("遥测已过期，等待刷新后恢复实时参数", "Telemetry stale; awaiting refresh"));
            }
        }
        bindTopSummaryCard();
        bindSupervisionCard();
        bindDebianStatusCard();
        bindDebianTaskCard();
        bindTcqSummaryCard();
    }

    private void bindTopSummaryCard() {
        if (sumStatusPill == null) return;
        SummaryState sum = DetailSectionPlanner.summarize(currentServiceId, buildSummaryContext());
        int toneColor = colorForTone(sum.tone);
        sumStatusPill.setText(sum.statusLabel);
        DesignSystem.styleStatusPill(sumStatusPill, toneColor);
        sumHeadline.setText(sum.headline);
        if (sum.blockerReason.isEmpty()) {
            sumBlockerContainer.setVisibility(GONE);
        } else {
            sumBlockerContainer.setVisibility(VISIBLE);
            sumBlockerLabel.setTextColor(sum.tone == Tone.ERR ? DesignSystem.ERR : DesignSystem.WARN);
            sumBlockerVal.setText(sum.blockerReason);
        }
        sumNextStep.setText(I18n.t("下一步：", "Next: ") + sum.nextStep);
        sumPrivBtn.setVisibility(sum.needsPrivilegeAction ? VISIBLE : GONE);
    }

    private void bindSupervisionCard() {
        if (supStatePill == null) return;
        TelemetrySnapshot s = lastSnapshot;
        if (s == null || s.metrics == null || s.metrics.watchdog == null || !s.metrics.watchdog.capable) {
            supStatePill.setText(I18n.t("未安装", "Absent"));
            DesignSystem.styleStatusPill(supStatePill, DesignSystem.TEXT_TERTIARY);
            supValDesired.setText("—");
            supValReason.setText(I18n.t("当前后端未提供 v4.4 服务巡检", "v4.4 supervision unavailable"));
            supValAction.setText("—");
            supValBudget.setText("—");
            supValWatchdog.setText("—");
            return;
        }
        WatchdogStatus w = s.metrics.watchdog;
        ServiceSupervision sv = w.forUiServiceId(currentServiceId);
        if (sv == null) {
            supStatePill.setText(I18n.t("待更新", "Pending"));
            DesignSystem.styleStatusPill(supStatePill, DesignSystem.WARN);
            supValDesired.setText("—");
            supValReason.setText(I18n.t("巡检数据尚未生成或已过期", "Summary pending or stale"));
            supValAction.setText("—");
            supValBudget.setText("—");
            supValWatchdog.setText((w.daemonAlive ? I18n.t("在线", "Online") : I18n.t("离线", "Offline"))
                    + " · " + (w.enabled ? w.mode : I18n.t("已暂停", "Paused")));
            return;
        }
        supStatePill.setText(sv.stateLabel());
        if ("HEALTHY".equals(sv.state)) {
            DesignSystem.styleStatusPill(supStatePill, DesignSystem.OK);
        } else if ("DEGRADED".equals(sv.state) || "PAUSED".equals(sv.state) || "COOLDOWN".equals(sv.state)) {
            DesignSystem.styleStatusPill(supStatePill, DesignSystem.WARN);
        } else {
            DesignSystem.styleStatusPill(supStatePill, DesignSystem.ACCENT);
        }
        supValDesired.setText(sv.desiredLabel() + " (" + sv.actual + ")");
        supValReason.setText(sv.reasonLabel());
        supValAction.setText("none".equals(sv.lastAction) ? I18n.t("无动作", "None") : (sv.lastAction + " → " + sv.lastResult));
        String nextStr = sv.nextRetryInSec > 0
                ? I18n.t(sv.nextRetryInSec + "s 后", "in " + sv.nextRetryInSec + "s")
                : I18n.t("无计划", "None");
        supValBudget.setText(String.format(Locale.US,
                I18n.t("失败 %d/3 · 30m %d/3 · 下次 %s", "Fail %d/3 · 30m %d/3 · Next %s"),
                sv.consecutiveFails, sv.attemptsInWindow, nextStr));
        supValWatchdog.setText((w.daemonAlive ? I18n.t("在线", "Alive") : I18n.t("离线", "Stopped"))
                + " · " + (w.enabled ? w.mode : I18n.t("已暂停", "Paused"))
                + " (" + w.ageSec + "s)");
    }

    private void bindTcqSummaryCard() {
        if (tcqWorkerPill == null) return;
        TranscodeSummary tc = (lastSnapshot != null && lastSnapshot.metrics != null)
                ? lastSnapshot.metrics.transcode : TranscodeSummary.ABSENT;
        if (!tc.capable) {
            tcqWorkerPill.setText(I18n.t("未安装", "Absent"));
            DesignSystem.styleStatusPill(tcqWorkerPill, DesignSystem.TEXT_TERTIARY);
            tcqKpiActive.setText("—");
            tcqKpiWait.setText("—");
            tcqKpiDone.setText("—");
            tcqKpiIssue.setText("—");
            tcqActiveDetail.setVisibility(VISIBLE);
            tcqActiveDetail.setText(I18n.t("后端尚未安装 v4.5 op12_tcq 持久化队列脚本", "v4.5 op12_tcq backend not installed"));
            tcqActiveBar.setVisibility(GONE);
            return;
        }
        if (tc.workerAlive || tc.running > 0) {
            tcqWorkerPill.setText(I18n.t("执行中", "Running"));
            DesignSystem.styleStatusPill(tcqWorkerPill, DesignSystem.ACCENT);
        } else if (tc.interrupted > 0 || tc.failed > 0) {
            tcqWorkerPill.setText(I18n.t("需关注", "Attention"));
            DesignSystem.styleStatusPill(tcqWorkerPill, DesignSystem.WARN);
        } else {
            tcqWorkerPill.setText(I18n.t("空闲待命", "Idle"));
            DesignSystem.styleStatusPill(tcqWorkerPill, DesignSystem.OK);
        }

        tcqKpiActive.setText(tc.running + " / " + tc.queued);
        tcqKpiActive.setTextColor((tc.running > 0 || tc.queued > 0) ? DesignSystem.ACCENT : DesignSystem.TEXT_PRIMARY);
        tcqKpiWait.setText(String.valueOf(tc.waiting));
        tcqKpiWait.setTextColor(tc.waiting > 0 ? DesignSystem.WARN : DesignSystem.TEXT_PRIMARY);
        tcqKpiDone.setText(String.valueOf(tc.done));
        tcqKpiDone.setTextColor(tc.done > 0 ? DesignSystem.OK : DesignSystem.TEXT_PRIMARY);
        int issues = tc.failed + tc.interrupted;
        tcqKpiIssue.setText(String.valueOf(issues));
        tcqKpiIssue.setTextColor(issues > 0 ? DesignSystem.ERR : DesignSystem.TEXT_PRIMARY);
        if (tcqW02Summary != null) {
            String encBadgeTxt = tc.done > 0
                    ? I18n.t("编码完成 " + tc.done, "Encoded " + tc.done)
                    : I18n.t("编码待命", "Encode ready");
            tcqW02Summary.setText(encBadgeTxt + " · " + I18n.t("报告按请求绑定", "Bound report")
                    + " · " + I18n.t("传输待确认 · 禁 AV1", "Transfer pending · No AV1"));
        }

        if (tc.activePct >= 0 || !tc.activeReason.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            if (tc.activePct >= 0) {
                sb.append(tc.activePct).append('%');
                if (tc.activeEtaSec > 0) sb.append(" · ETA ").append(tc.activeEtaSec).append('s');
            }
            if (!tc.activeReason.isEmpty() && !"idle".equalsIgnoreCase(tc.activeReason)) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(TranscodeSummary.reasonLabel(tc.activeReason));
            }
            if (sb.length() > 0) {
                tcqActiveDetail.setVisibility(VISIBLE);
                tcqActiveDetail.setText(sb.toString());
            } else {
                tcqActiveDetail.setVisibility(GONE);
            }
            if (tc.activePct >= 0) {
                tcqActiveBar.setVisibility(VISIBLE);
                Motion.animateProgress(tcqActiveBar, tc.activePct);
            } else {
                tcqActiveBar.setVisibility(GONE);
            }
        } else {
            tcqActiveDetail.setVisibility(GONE);
            tcqActiveBar.setVisibility(GONE);
        }
    }

    private void buildStructure() {
        Context ctx = getContext();
        ServiceGuide guide = ServiceGuideCatalog.forService(currentServiceId, lastSnapshot, RuntimeLocator.getDetected());
        txtTitle.setText(guide.title);

        body.removeAllViews();
        customDebianInput = null;
        notesQueryInput = null;
        computeFileInput = null;
        computeParamInput = null;
        liveDetailView = null;
        sumStatusPill = sumHeadline = sumBlockerLabel = sumBlockerVal = sumNextStep = sumPrivBtn = null;
        sumBlockerContainer = null;
        supStatePill = supValDesired = supValReason = supValAction = supValBudget = supValWatchdog = null;
        debStatePill = debValNs = debValCore = debValWs = debValVault = debValActive = debValReason = null;
        dtWorkerPill = dtKpiActive = dtKpiWait = dtKpiDone = dtKpiFail = null;
        tcqWorkerPill = tcqKpiActive = tcqKpiWait = tcqKpiDone = tcqKpiIssue = tcqActiveDetail = tcqW02Summary = tcqBtnSubmit = tcqBtnToggleAll = null;
        tcqActiveBar = null;
        mediaRows.clear();
        sectionAnchors.clear();
        sectionBodies.clear();
        sectionToggleLabels.clear();
        navTabViews.clear();
        crossNavTabIds.clear();

        // 1. Top Status, Blocker & Next Step Summary Card (ALWAYS above the fold)
        buildTopSummarySection(ctx);

        // 2. Quick Section Jump Navigation Strip for long detail pages (Debian, MediaCodec, Obsidian)
        List<SectionTab> navTabs = DetailSectionPlanner.sectionsFor(currentServiceId);
        if (!navTabs.isEmpty()) {
            buildSectionNavStrip(ctx, navTabs);
        }

        // 3. Service-specific structured operational sections
        if (isSupervisedService()) {
            buildSupervisionSection(ctx);
        }
        if ("debian".equals(currentServiceId)) {
            buildDebianEnvAndQueueSection(ctx);
            buildDebianNotesSection(ctx);
            buildDebianComputeSection(ctx);
            buildDebianHistoryAndLabSection(ctx, guide);
        } else if ("mediacodec".equals(currentServiceId)) {
            buildTranscodeQueueSection(ctx);
        } else if ("obsidian".equals(currentServiceId)) {
            buildBackupWorkflowSection(ctx);
        }

        // 4. Dedicated Actions (strictly separated: Common Safe Actions vs High-Risk Actions)
        boolean needsRootHint = guide.supportsCustomDebian;
        if (!guide.entryActions.isEmpty()) {
            buildActionsSection(ctx, guide);
            for (EntryAction a : guide.entryActions) {
                if (a.type == ActionType.ROOT_ACTION) needsRootHint = true;
            }
        }

        // 5. Module Overview & Quick Start Guide (collapsible on long pages)
        buildGuideAndStepsSection(ctx, guide, !navTabs.isEmpty());

        // 6. Privilege Guidance Card when Root/Shizuku missing and not already surfaced in top summary
        SummaryState currentSummary = DetailSectionPlanner.summarize(currentServiceId, buildSummaryContext());
        if (needsRootHint && !privilegeMode.hasRoot() && !currentSummary.needsPrivilegeAction) {
            buildPrivilegeHintCard(ctx);
        }

        // Normalize screen-end breathing: remove trailing bottomMargin on final body card
        int childCount = body.getChildCount();
        if (childCount > 0) {
            ViewGroup.LayoutParams lastLp = body.getChildAt(childCount - 1).getLayoutParams();
            if (lastLp instanceof MarginLayoutParams mlp) {
                mlp.bottomMargin = 0;
            }
        }
    }

    private void buildTopSummarySection(Context ctx) {
        LinearLayout sumCard = DesignSystem.card(ctx, DesignSystem.SPACE_4);
        sumStatusPill = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        sumCard.addView(DesignSystem.cardHeader(ctx, I18n.t("状态摘要与下一步", "Status & next step"), sumStatusPill));

        sumHeadline = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, false);
        sumCard.addView(DesignSystem.withTop(ctx, sumHeadline, DesignSystem.SPACE_2));

        liveDetailView = DesignSystem.tnum(ctx, "--",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.ACCENT, false);
        sumCard.addView(DesignSystem.withTop(ctx, liveDetailView, DesignSystem.SPACE_1));

        LinearLayout blockerBox = DesignSystem.col(ctx);
        blockerBox.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));
        sumBlockerLabel = DesignSystem.tv(ctx, I18n.t("当前阻塞", "Blocker"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.WARN, true);
        blockerBox.addView(sumBlockerLabel);
        sumBlockerVal = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_PRIMARY, false);
        blockerBox.addView(DesignSystem.withTop(ctx, sumBlockerVal, DesignSystem.SPACE_1));
        blockerBox.setVisibility(GONE);
        sumBlockerContainer = blockerBox;
        sumCard.addView(blockerBox);

        sumCard.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));
        sumNextStep = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        sumCard.addView(sumNextStep);

        sumPrivBtn = DesignSystem.btn(ctx, I18n.t("授权权限 (APatch / Shizuku)", "Authorize (APatch / Shizuku)"),
                ButtonVariant.TINTED);
        sumPrivBtn.setVisibility(GONE);
        sumPrivBtn.setOnClickListener(v -> callbacks.onAuthorizePrivilege());
        sumCard.addView(DesignSystem.withTop(ctx, sumPrivBtn, DesignSystem.SPACE_3));

        body.addView(sumCard);
    }

    private void buildSectionNavStrip(Context ctx, List<SectionTab> tabs) {
        List<View> chips = new ArrayList<>(tabs.size());
        for (SectionTab tab : tabs) {
            boolean active = !tab.crossService && tab.id.equals(activeSectionId);
            TextView ch = DesignSystem.chip(ctx, tab.label,
                    active ? DesignSystem.ACCENT : DesignSystem.TEXT_SECONDARY,
                    active ? DesignSystem.ACCENT_TINT : DesignSystem.SURFACE,
                    active ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE);
            ch.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            if (tab.crossService) {
                crossNavTabIds.add(tab.id);
                ch.setOnClickListener(v -> callbacks.onNavigateRoute(tab.targetRoute));
            } else {
                navTabViews.put(tab.id, ch);
                ch.setOnClickListener(v -> {
                    activeSectionId = tab.id;
                    activeSectionByService.put(currentServiceId, tab.id);
                    setSectionExpanded(tab.id, true);
                    refreshNavTabVisuals();
                    scrollToSection(tab.id);
                });
            }
            chips.add(ch);
        }
        HorizontalScrollView navStrip = chipBar(ctx, DesignSystem.SPACE_0, chips);
        LayoutParams nLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        body.addView(navStrip, nLp);
    }

    private void refreshNavTabVisuals() {
        Context ctx = getContext();
        for (Map.Entry<String, TextView> e : navTabViews.entrySet()) {
            boolean active = e.getKey().equals(activeSectionId);
            TextView ch = e.getValue();
            ch.setTextColor(active ? DesignSystem.ACCENT : DesignSystem.TEXT_SECONDARY);
            ch.setBackground(DesignSystem.interactiveBox(ctx,
                    active ? DesignSystem.ACCENT_TINT : DesignSystem.SURFACE,
                    DesignSystem.SURFACE_PRESSED,
                    active ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE,
                    DesignSystem.RADIUS_FULL));
        }
    }

    private LinearLayout createCollapsibleCard(
            Context ctx, String sectionId, String title, View trailingStatus, int bottomMarginDp) {
        LinearLayout card = DesignSystem.card(ctx, bottomMarginDp);
        sectionAnchors.put(sectionId, card);

        LinearLayout hdr = DesignSystem.row(ctx);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setMinimumHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        hdr.setFocusable(true);
        Motion.attachPress(hdr);

        TextView titleTv = DesignSystem.tv(ctx, title,
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_PRIMARY, true);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(titleTv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (trailingStatus != null) {
            LayoutParams tsLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tsLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            hdr.addView(trailingStatus, tsLp);
        }

        boolean expanded = !isSectionCollapsed(currentServiceId, sectionId);
        TextView toggleTv = DesignSystem.tv(ctx,
                expanded ? I18n.t("收起", "Hide") : I18n.t("展开", "Show"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ACCENT, true);
        LayoutParams tgLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tgLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        hdr.addView(toggleTv, tgLp);

        LinearLayout contentBox = DesignSystem.col(ctx);
        contentBox.setVisibility(expanded ? VISIBLE : GONE);

        sectionBodies.put(sectionId, contentBox);
        sectionToggleLabels.put(sectionId, toggleTv);

        hdr.setOnClickListener(v -> {
            boolean nowExpanded = isSectionCollapsed(currentServiceId, sectionId);
            setSectionExpanded(sectionId, nowExpanded);
            if (nowExpanded && DetailSectionPlanner.isLocalSection(currentServiceId, sectionId)) {
                activeSectionId = sectionId;
                activeSectionByService.put(currentServiceId, sectionId);
                refreshNavTabVisuals();
            }
        });

        card.addView(hdr);
        card.addView(contentBox);
        body.addView(card);
        return contentBox;
    }

    private void setSectionExpanded(String sectionId, boolean expanded) {
        String key = collapseKey(currentServiceId, sectionId);
        if (expanded) collapsedSections.remove(key);
        else collapsedSections.add(key);
        View secBody = sectionBodies.get(sectionId);
        if (secBody != null) {
            secBody.setVisibility(expanded ? VISIBLE : GONE);
        }
        TextView toggleTv = sectionToggleLabels.get(sectionId);
        if (toggleTv != null) {
            toggleTv.setText(expanded ? I18n.t("收起", "Hide") : I18n.t("展开", "Show"));
        }
    }

    private boolean isSectionCollapsed(String serviceId, String sectionId) {
        return collapsedSections.contains(collapseKey(serviceId, sectionId));
    }

    private static String collapseKey(String serviceId, String sectionId) {
        return serviceId + ":" + sectionId;
    }

    private void scrollToSection(String sectionId) {
        if (sectionId == null || sectionId.isEmpty()) return;
        scroll.post(() -> {
            View target = sectionAnchors.get(sectionId);
            if (target == null) return;
            int y = 0;
            View cur = target;
            while (cur != null && cur != scroll) {
                y += cur.getTop();
                if (cur.getParent() instanceof View parent) {
                    cur = parent;
                } else {
                    break;
                }
            }
            int clampedY = Math.max(0, y - DesignSystem.dp(getContext(), DesignSystem.SPACE_2));
            if (Motion.isReducedMotion(getContext())) {
                scroll.scrollTo(0, clampedY);
            } else {
                scroll.smoothScrollTo(0, clampedY);
            }
        });
    }

    private void addWorkflowBlockerInline(Context ctx, LinearLayout parent, WorkflowBlocker blocker, Runnable onSecondaryRefresh, String secondaryLabel) {
        if (blocker == null || (!blocker.blocked && !blocker.backupIsNotRestoreNotice && blocker.title.isEmpty())) {
            return;
        }
        parent.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));
        int accentColor = colorForTone(blocker.tone);
        TextView bTitle = DesignSystem.tv(ctx, blocker.title,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, accentColor, true);
        parent.addView(bTitle);

        if (!blocker.pathDetail.isEmpty()) {
            TextView bPath = DesignSystem.tv(ctx, blocker.pathDetail,
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_PRIMARY, false);
            parent.addView(DesignSystem.withTop(ctx, bPath, DesignSystem.SPACE_1));
        }
        if (!blocker.nextStep.isEmpty()) {
            TextView bNext = DesignSystem.tv(ctx, I18n.t("安全下一步：", "Safe next step: ") + blocker.nextStep,
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
            parent.addView(DesignSystem.withTop(ctx, bNext, DesignSystem.SPACE_1));
        }

        List<View> helperChips = new ArrayList<>(3);
        if (blocker.needsPrivilegeAction) {
            TextView btnAuth = DesignSystem.chip(ctx, I18n.t("授权权限", "Authorize"),
                    DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
            btnAuth.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            btnAuth.setOnClickListener(v -> callbacks.onAuthorizePrivilege());
            helperChips.add(btnAuth);
        }
        if (blocker.hasCopyPrep()) {
            TextView btnPrep = DesignSystem.chip(ctx, blocker.copyPrepLabel,
                    DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
            btnPrep.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            btnPrep.setOnClickListener(v -> callbacks.onCopyPrepCommand(blocker.copyPrepLabel, blocker.copyPrepCommand));
            helperChips.add(btnPrep);
        }
        if (onSecondaryRefresh != null && secondaryLabel != null && !secondaryLabel.isEmpty()) {
            TextView btnRef = DesignSystem.chip(ctx, secondaryLabel,
                    DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
            btnRef.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            btnRef.setOnClickListener(v -> onSecondaryRefresh.run());
            helperChips.add(btnRef);
        }
        if (!helperChips.isEmpty()) {
            parent.addView(chipBar(ctx, DesignSystem.SPACE_2, helperChips));
        }
    }

    private void buildDebianEnvAndQueueSection(Context ctx) {
        debStatePill = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        LinearLayout envBody = createCollapsibleCard(ctx, DetailSectionPlanner.SEC_ENV,
                I18n.t("环境与受控任务队列", "Environment & task queue"), debStatePill, DesignSystem.SPACE_4);

        envBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_2, DesignSystem.SPACE_2));
        debValNs = addKvRow(ctx, envBody, I18n.t("隔离模式", "Namespace"), false);
        debValCore = addKvRow(ctx, envBody, I18n.t("核心 5 项挂载", "Core 5 Mounts"), false);
        debValWs = addKvRow(ctx, envBody, I18n.t("工作目录", "Workspace Bind"), false);
        debValVault = addKvRow(ctx, envBody, I18n.t("笔记目录", "Obsidian Vault Bind"), false);
        debValActive = addKvRow(ctx, envBody, I18n.t("活动会话", "Active Sessions"), true);
        debValReason = addKvRow(ctx, envBody, I18n.t("状态详情", "Detail"), false);

        envBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));
        dtWorkerPill = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        envBody.addView(DesignSystem.cardHeader(ctx,
                I18n.t("受控任务引擎 (UID 60100 · Cap=0)", "Controlled Task Engine (UID 60100 · Cap=0)"),
                dtWorkerPill));

        dtKpiActive = kpiMiniVal(ctx);
        dtKpiWait = kpiMiniVal(ctx);
        dtKpiDone = kpiMiniVal(ctx);
        dtKpiFail = kpiMiniVal(ctx);
        addKpiStrip(ctx, envBody,
                new String[]{I18n.t("运行/排队", "Run/Queue"), I18n.t("等待条件", "Waiting"),
                        I18n.t("已完成", "Done"), I18n.t("失败/中断", "Failed")},
                new TextView[]{dtKpiActive, dtKpiWait, dtKpiDone, dtKpiFail});
    }

    private void buildDebianNotesSection(Context ctx) {
        boolean rootOk = privilegeMode.hasRoot();
        boolean notesReady = rootOk && notesAccess.canUse();
        TextView notesPill = DesignSystem.statusPill(ctx,
                notesReady ? I18n.t("就绪", "Ready")
                        : (notesAccess.isClearing() ? I18n.t("清除中", "Clearing") : I18n.t("受保护", "Gated")),
                notesReady ? DesignSystem.OK : DesignSystem.WARN);
        LinearLayout notesBody = createCollapsibleCard(ctx, DetailSectionPlanner.SEC_NOTES,
                I18n.t("离线笔记检索 (W01)", "Offline notes search (W01)"), notesPill, DesignSystem.SPACE_4);

        TextView a01Sub = DesignSystem.tv(ctx,
                I18n.t("授权子目录只读 · 默认增量更新 · 零写入正式库",
                        "Authorized subdir read-only · incremental default · zero writes to vault"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        notesBody.addView(a01Sub);

        String activeScopePath = "obsidian_mirror".equals(selectedScopeRoot) && !selectedScopeSub.isEmpty()
                ? (DetailSectionPlanner.PATH_OBSIDIAN_MIRROR + "/" + selectedScopeSub)
                : DetailSectionPlanner.PATH_NOTES_SCOPE;

        WorkflowBlocker w01Blocker = DetailSectionPlanner.evaluateW01Blocker(
                buildSummaryContext(), activeScopePath, lastScopeInspect);
        if (w01Blocker.blocked) {
            Runnable refAction = (notesAccess.probeState() == NotesAccess.ProbeState.UNCHECKED)
                    ? callbacks::onRefreshDebianTasks
                    : (rootOk ? callbacks::onRefreshNotesScopes : null);
            String refLabel = (notesAccess.probeState() == NotesAccess.ProbeState.UNCHECKED)
                    ? I18n.t("刷新列表", "Refresh Tasks")
                    : (rootOk ? I18n.t("刷新范围", "Refresh Scopes") : "");
            addWorkflowBlockerInline(ctx, notesBody, w01Blocker, refAction, refLabel);
        }

        notesBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));

        List<ScopeEntry> displayScopes = new ArrayList<>();
        if (notesScopes.isEmpty()) {
            displayScopes.add(new ScopeEntry("notes_scope", "", true));
        } else {
            displayScopes.addAll(notesScopes);
        }
        List<View> scopeChips = new ArrayList<>(displayScopes.size() + 1);
        for (ScopeEntry se : displayScopes) {
            boolean sel = se.rootId.equals(selectedScopeRoot) && se.relSubdir.equals(selectedScopeSub);
            TextView scChip = DesignSystem.chip(ctx, se.displayLabel(),
                    sel ? DesignSystem.ACCENT : DesignSystem.TEXT_SECONDARY,
                    sel ? DesignSystem.ACCENT_TINT : DesignSystem.SURFACE_ELEVATED,
                    sel ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE);
            scChip.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            scChip.setOnClickListener(v -> {
                selectedScopeRoot = se.rootId;
                selectedScopeSub = se.relSubdir;
                lastScopeInspect = null;
                workflowMetaVersion++;
                syncContent();
                if (rootOk && !notesAccess.isClearing()) callbacks.onInspectNotesScope(se.rootId, se.relSubdir);
            });
            scopeChips.add(scChip);
        }
        TextView btnRefScopes = DesignSystem.chip(ctx, I18n.t("刷新范围", "Refresh"),
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnRefScopes.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(btnRefScopes, rootOk && !notesAccess.isClearing());
        btnRefScopes.setOnClickListener(v -> callbacks.onRefreshNotesScopes());
        scopeChips.add(btnRefScopes);
        notesBody.addView(chipBar(ctx, DesignSystem.SPACE_1, scopeChips));

        String scopeSummaryTxt = lastScopeInspect != null
                ? (activeScopePath + " · " + lastScopeInspect.summaryLine())
                : (activeScopePath + " · " + I18n.t("点击「检查范围」查看文件数与排除项", "Tap Inspect to check files and exclusions"));
        TextView tvScopeMeta = DesignSystem.tv(ctx, scopeSummaryTxt,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION,
                (lastScopeInspect != null && lastScopeInspect.overQuota) ? DesignSystem.ERR : DesignSystem.TEXT_SECONDARY, false);
        notesBody.addView(DesignSystem.withTop(ctx, tvScopeMeta, DesignSystem.SPACE_2));

        LinearLayout qRow = DesignSystem.row(ctx);
        qRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText qInput = DesignSystem.input(ctx, I18n.t("输入检索词（支持单字/双字/中文短语）", "Query term (1/2/3+ chars)"), false);
        qInput.setSaveEnabled(false);
        qInput.setText(draftNotesQuery);
        qInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (notesAccess.canUse()) {
                    draftNotesQuery = s == null ? "" : s.toString();
                }
            }
        });
        DesignSystem.setEnabledVisual(qInput, notesReady);
        notesQueryInput = qInput;
        TextView btnSearch = DesignSystem.btn(ctx, I18n.t("搜索", "Search"), notesReady ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY);
        DesignSystem.setEnabledVisual(btnSearch, notesReady);
        btnSearch.setOnClickListener(v -> {
            if (!notesReady || !notesAccess.canUse()) return;
            String q = qInput.getText().toString().trim();
            draftNotesQuery = q;
            callbacks.onSubmitDebianTask("notes_query", activeScopePath, "", "{\"q\":\"" + jsonEscape(q) + "\"}", false);
        });
        LayoutParams qiLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        qiLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        qRow.addView(qInput, qiLp);
        qRow.addView(btnSearch);
        notesBody.addView(DesignSystem.withTop(ctx, qRow, DesignSystem.SPACE_2));

        // Common safe W01 operations
        boolean scopeCanRun = notesReady && (lastScopeInspect == null || !lastScopeInspect.overQuota);
        boolean canInspect = rootOk && !notesAccess.isClearing();
        TextView btnInspect = DesignSystem.chip(ctx, I18n.t("检查范围", "Inspect"),
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnInspect.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(btnInspect, canInspect);
        btnInspect.setOnClickListener(v -> callbacks.onInspectNotesScope(selectedScopeRoot, selectedScopeSub));

        TextView btnInc = DesignSystem.chip(ctx, I18n.t("增量更新", "Incremental"),
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnInc.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(btnInc, scopeCanRun);
        btnInc.setOnClickListener(v -> {
            if (!notesAccess.canUse()) return;
            callbacks.onSubmitDebianTask("notes_index", activeScopePath, "", "{\"rebuild\":false}", true);
        });

        TextView btnMediaRep = DesignSystem.chip(ctx, I18n.t("W02 媒体报告", "W02 Media Report"),
                DesignSystem.OK, DesignSystem.OK_TINT, DesignSystem.OK_BORDER);
        btnMediaRep.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(btnMediaRep, rootOk);
        btnMediaRep.setOnClickListener(v ->
                callbacks.onEntryAction(new EntryAction(I18n.t("生成媒体清单", "Media Report"), ActionType.ROOT_ACTION, "deb:media-report", false)));

        notesBody.addView(chipBar(ctx, DesignSystem.SPACE_2, Arrays.asList(btnInspect, btnInc, btnMediaRep)));

        // High-risk W01 operations (separated by 1dp divider, both require confirmation)
        notesBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));
        TextView hrNoteLbl = DesignSystem.tv(ctx,
                I18n.t("高风险索引操作（需二次确认）", "High-risk index actions (confirmation required)"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.WARN, true);
        notesBody.addView(hrNoteLbl);

        TextView btnReb = DesignSystem.chip(ctx, I18n.t("完整重建索引", "Full Rebuild"),
                DesignSystem.WARN, DesignSystem.WARN_TINT, DesignSystem.WARN_BORDER);
        btnReb.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(btnReb, scopeCanRun);
        btnReb.setOnClickListener(v -> {
            if (!notesAccess.canUse()) return;
            showConfirmDialog(ctx,
                    I18n.t("确认完整重建索引", "Confirm Full Index Rebuild"),
                    I18n.t("将从头重新扫描并重建私有索引（不写入源笔记）：\n", "Rebuild private index from scratch (read-only on source):\n") + activeScopePath,
                    I18n.t("重建", "Rebuild"),
                    () -> callbacks.onSubmitDebianTask("notes_index", activeScopePath, "", "{\"rebuild\":true}", true));
        });

        TextView btnClr = DesignSystem.chip(ctx, I18n.t("清除全部索引与查询", "Clear All Indexes & Queries"),
                DesignSystem.ERR, DesignSystem.ERR_TINT, DesignSystem.ERR_BORDER);
        btnClr.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(btnClr, rootOk && notesAccess.canClear());
        btnClr.setOnClickListener(v -> {
            if (!rootOk || !notesAccess.canClear()) return;
            callbacks.onEntryAction(new EntryAction(I18n.t("清除全部私有笔记索引与查询", "Clear all private notes indexes & queries"),
                    ActionType.ROOT_ACTION, "deb:notes-clear", false));
        });

        notesBody.addView(chipBar(ctx, DesignSystem.SPACE_2, Arrays.asList(btnReb, btnClr)));
    }

    private void buildDebianComputeSection(Context ctx) {
        boolean rootOk = privilegeMode.hasRoot();
        boolean quotaErr = lastFileInspect != null && lastFileInspect.overQuota;
        TextView compPill = DesignSystem.statusPill(ctx,
                !rootOk ? I18n.t("需 Root", "Need Root")
                        : (quotaErr ? I18n.t("超出 64MB", "Over 64MB")
                                : (computeFilesLoaded && computeFiles.isEmpty() ? I18n.t("待放样本", "No Samples") : I18n.t("可用", "Ready"))),
                !rootOk || (computeFilesLoaded && computeFiles.isEmpty()) ? DesignSystem.WARN
                        : (quotaErr ? DesignSystem.ERR : DesignSystem.OK));
        LinearLayout compBody = createCollapsibleCard(ctx, DetailSectionPlanner.SEC_COMPUTE,
                I18n.t("离线计算模板 (W03)", "Offline compute (W03)"), compPill, DesignSystem.SPACE_4);

        TextView a03Sub = DesignSystem.tv(ctx,
                I18n.t("审核模板 · /sdcard/Workstation/samples · 64MB 输入 / 32MB 输出 / SQLite 只读",
                        "Allowlisted · /sdcard/Workstation/samples · 64MB in / 32MB out / SQLite read-only"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        compBody.addView(a03Sub);

        WorkflowBlocker w03Blocker = DetailSectionPlanner.evaluateW03Blocker(
                buildSummaryContext(), draftComputeFile, lastFileInspect);
        if (w03Blocker.blocked) {
            addWorkflowBlockerInline(ctx, compBody, w03Blocker,
                    rootOk ? callbacks::onRefreshComputeFiles : null,
                    rootOk ? I18n.t("刷新样本", "Refresh Samples") : "");
        }

        compBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));

        String[][] tpls = {
                {"csv_summary", I18n.t("CSV 汇总", "CSV Sum"), "data.csv", "amount"},
                {"json_validate", I18n.t("JSON 校验", "JSON Check"), "data.json", ""},
                {"sqlite_query", I18n.t("SQLite 只读查询", "SQLite RO"), "data.db", "SELECT count(*) FROM sqlite_master"}
        };
        List<View> tplChips = new ArrayList<>(tpls.length);
        for (String[] t : tpls) {
            boolean sel = t[0].equals(selectedComputeTpl);
            TextView ch = DesignSystem.chip(ctx, t[1],
                    sel ? DesignSystem.ACCENT : DesignSystem.TEXT_SECONDARY,
                    sel ? DesignSystem.ACCENT_TINT : DesignSystem.SURFACE_ELEVATED,
                    sel ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE);
            ch.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            ch.setOnClickListener(v -> {
                selectedComputeTpl = t[0];
                draftComputeFile = t[2];
                draftComputeParam = t[3];
                updatingComputeInput = true;
                if (computeFileInput != null) computeFileInput.setText(t[2]);
                updatingComputeInput = false;
                if (computeParamInput != null) computeParamInput.setText(t[3]);
                lastFileInspect = null;
                callbacks.onSelectComputeFile(t[2]);
                lastStructureKey = "";
                syncContent();
            });
            tplChips.add(ch);
        }
        compBody.addView(chipBar(ctx, DesignSystem.SPACE_1, tplChips));

        // Authorized file chips from /sdcard/Workstation/samples + Refresh chip
        List<View> fileChips = new ArrayList<>(computeFiles.size() + 1);
        for (ComputeFileEntry fe : computeFiles) {
            boolean sel = fe.name.equals(draftComputeFile);
            TextView fc = DesignSystem.chip(ctx, fe.name,
                    sel ? DesignSystem.OK : DesignSystem.TEXT_SECONDARY,
                    sel ? DesignSystem.OK_TINT : DesignSystem.SURFACE_ELEVATED,
                    sel ? DesignSystem.OK_BORDER : DesignSystem.HAIRLINE);
            fc.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            fc.setOnClickListener(v -> {
                draftComputeFile = fe.name;
                updatingComputeInput = true;
                if (computeFileInput != null) computeFileInput.setText(fe.name);
                updatingComputeInput = false;
                if ("csv".equals(fe.kind)) selectedComputeTpl = "csv_summary";
                else if ("json".equals(fe.kind)) selectedComputeTpl = "json_validate";
                else if ("sqlite".equals(fe.kind)) selectedComputeTpl = "sqlite_query";
                lastFileInspect = null;
                callbacks.onSelectComputeFile(fe.name);
                workflowMetaVersion++;
                syncContent();
                if (rootOk) callbacks.onInspectComputeFile(DetailSectionPlanner.PATH_SAMPLES, fe.name);
            });
            fileChips.add(fc);
        }
        TextView btnRefSamples = DesignSystem.chip(ctx, I18n.t("刷新样本", "Refresh"),
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnRefSamples.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(btnRefSamples, rootOk);
        btnRefSamples.setOnClickListener(v -> callbacks.onRefreshComputeFiles());
        fileChips.add(btnRefSamples);
        compBody.addView(chipBar(ctx, DesignSystem.SPACE_2, fileChips));

        // Schema inspection chips (CSV headers or SQLite tables) inside local container for in-place clear
        final LinearLayout schemaBox = DesignSystem.col(ctx);
        if (lastFileInspect != null && lastFileInspect.ok) {
            String fiBanner = String.format(Locale.US,
                    I18n.t("已探测 %s · %.1f KB%s", "Inspected %s · %.1f KB%s"),
                    lastFileInspect.kind.toUpperCase(Locale.US),
                    lastFileInspect.sizeBytes / 1024.0,
                    lastFileInspect.overQuota ? I18n.t(" · 超出 64MB 限额", " · OVER 64MB CAP") : "");
            TextView tvFi = DesignSystem.tv(ctx, fiBanner,
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION,
                    lastFileInspect.overQuota ? DesignSystem.ERR : DesignSystem.OK, false);
            schemaBox.addView(DesignSystem.withTop(ctx, tvFi, DesignSystem.SPACE_2));

            if ("csv".equals(lastFileInspect.kind) && !lastFileInspect.csvHeaders.isEmpty()) {
                List<View> hChips = new ArrayList<>(lastFileInspect.csvHeaders.size());
                for (String h : lastFileInspect.csvHeaders) {
                    TextView hc = DesignSystem.chip(ctx, I18n.t("列: ", "Col: ") + h,
                            DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
                    hc.setOnClickListener(v -> {
                        draftComputeParam = h;
                        if (computeParamInput != null) computeParamInput.setText(h);
                    });
                    hChips.add(hc);
                }
                schemaBox.addView(chipBar(ctx, DesignSystem.SPACE_1, hChips));
            } else if ("sqlite".equals(lastFileInspect.kind) && !lastFileInspect.sqliteTables.isEmpty()) {
                List<View> tChips = new ArrayList<>(lastFileInspect.sqliteTables.size());
                for (var e : lastFileInspect.sqliteTables.entrySet()) {
                    String tbl = e.getKey();
                    String cols = String.join(",", e.getValue());
                    TextView tc = DesignSystem.chip(ctx, tbl + "(" + cols + ")",
                            DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
                    tc.setOnClickListener(v -> {
                        String qSql = "SELECT count(*) FROM \"" + tbl.replace("\"", "\"\"") + "\"";
                        draftComputeParam = qSql;
                        if (computeParamInput != null) computeParamInput.setText(qSql);
                    });
                    tChips.add(tc);
                }
                schemaBox.addView(chipBar(ctx, DesignSystem.SPACE_1, tChips));
            } else if ("sqlite".equals(lastFileInspect.kind)) {
                TextView tvEmptyDb = DesignSystem.tv(ctx,
                        I18n.t("SQLite 有效空库（0 张用户表）", "Valid empty SQLite DB (0 user tables)"),
                        DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
                schemaBox.addView(DesignSystem.withTop(ctx, tvEmptyDb, DesignSystem.SPACE_1));
            }
        } else {
            schemaBox.setVisibility(GONE);
        }
        compBody.addView(schemaBox);

        LinearLayout cRow = DesignSystem.row(ctx);
        cRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText fIn = DesignSystem.input(ctx, I18n.t("文件名 (samples/)", "File (samples/)"), true);
        updatingComputeInput = true;
        fIn.setText(draftComputeFile);
        updatingComputeInput = false;
        computeFileInput = fIn;

        EditText pIn = DesignSystem.input(ctx, "sqlite_query".equals(selectedComputeTpl)
                ? "SELECT ..." : I18n.t("聚合列名(点上方列)", "Column / arg"), true);
        pIn.setText(draftComputeParam);
        pIn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                draftComputeParam = s == null ? "" : s.toString();
            }
        });
        computeParamInput = pIn;

        boolean computeCanRun = rootOk && (lastFileInspect == null || !lastFileInspect.overQuota);
        final TextView btnRunTpl = DesignSystem.btn(ctx, I18n.t("运行", "Run"), computeCanRun ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY);
        DesignSystem.setEnabledVisual(btnRunTpl, computeCanRun);
        btnRunTpl.setOnClickListener(v -> {
            if (!privilegeMode.hasRoot() || (lastFileInspect != null && lastFileInspect.overQuota)) return;
            String fn = fIn.getText().toString().trim();
            String prm = pIn.getText().toString().trim();
            if (fn.isEmpty()) return;
            draftComputeFile = fn;
            draftComputeParam = prm;
            String fEsc = jsonEscape(fn);
            String pEsc = jsonEscape(prm);
            String argsJson = switch (selectedComputeTpl) {
                case "csv_summary" -> "{\"file\":\"" + fEsc + "\",\"sum_col\":\"" + pEsc + "\"}";
                case "sqlite_query" -> "{\"file\":\"" + fEsc + "\",\"sql\":\"" + pEsc + "\"}";
                default -> "{\"file\":\"" + fEsc + "\"}";
            };
            callbacks.onSubmitDebianTask(selectedComputeTpl, DetailSectionPlanner.PATH_SAMPLES, fn, argsJson, false);
        });

        // In-place TextWatcher: NEVER triggers syncContent() or drops focus during manual editing!
        fIn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (updatingComputeInput) return;
                String next = s == null ? "" : s.toString().trim();
                if (!next.equals(draftComputeFile == null ? "" : draftComputeFile.trim())) {
                    draftComputeFile = next;
                    lastFileInspect = null;
                    schemaBox.removeAllViews();
                    schemaBox.setVisibility(GONE);
                    boolean canRunNow = privilegeMode.hasRoot();
                    DesignSystem.applyButtonStyle(btnRunTpl, canRunNow ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY);
                    DesignSystem.setEnabledVisual(btnRunTpl, canRunNow);
                    callbacks.onSelectComputeFile(next);
                }
            }
        });

        LayoutParams fLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        LayoutParams pLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cRow.addView(fIn, fLp);
        cRow.addView(pIn, pLp);
        compBody.addView(DesignSystem.withTop(ctx, cRow, DesignSystem.SPACE_2));

        TextView btnInspectFile = DesignSystem.btn(ctx, I18n.t("探测结构", "Inspect Schema"), ButtonVariant.SECONDARY);
        DesignSystem.setEnabledVisual(btnInspectFile, rootOk);
        btnInspectFile.setOnClickListener(v -> {
            if (!privilegeMode.hasRoot()) return;
            String fn = fIn.getText().toString().trim();
            if (fn.isEmpty()) return;
            draftComputeFile = fn;
            callbacks.onInspectComputeFile(DetailSectionPlanner.PATH_SAMPLES, fn);
        });

        LinearLayout compActRow = DesignSystem.gridRow24(ctx,
                new View[]{btnInspectFile, btnRunTpl},
                new int[]{12, 12},
                DesignSystem.SPACE_2,
                DesignSystem.SPACE_0);
        ((LayoutParams) compActRow.getLayoutParams()).topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        compBody.addView(compActRow);
    }

    private void buildDebianHistoryAndLabSection(Context ctx, ServiceGuide guide) {
        boolean rootOk = privilegeMode.hasRoot();
        TextView histCount = DesignSystem.statusPill(ctx,
                I18n.t(debTasks.size() + " 条任务", debTasks.size() + " tasks"),
                DesignSystem.TEXT_SECONDARY);
        LinearLayout histBody = createCollapsibleCard(ctx, DetailSectionPlanner.SEC_HISTORY,
                I18n.t("运行历史与命令片段", "History, snippets & Debian lab"), histCount, DesignSystem.SPACE_4);

        // 1. Recent Controlled Tasks
        LinearLayout hHdr = DesignSystem.row(ctx);
        hHdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView hTitle = DesignSystem.tv(ctx, I18n.t("近期受控任务记录", "Recent controlled tasks"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, true);
        hHdr.addView(hTitle, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView btnRef = DesignSystem.textAction(ctx, I18n.t("刷新列表", "Refresh"), DesignSystem.ACCENT);
        DesignSystem.setEnabledVisual(btnRef, rootOk);
        btnRef.setOnClickListener(v -> callbacks.onRefreshDebianTasks());
        hHdr.addView(btnRef);
        histBody.addView(hHdr);

        if (debTasks.isEmpty()) {
            TextView empty = DesignSystem.tv(ctx, I18n.t("暂无任务记录，点击刷新或在上方 W01/W03 提交任务",
                    "No tasks yet; tap Refresh or submit W01/W03 above"),
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
            histBody.addView(empty);
        } else {
            int maxShow = Math.min(8, debTasks.size());
            for (int i = 0; i < maxShow; i++) {
                TaskItem it = debTasks.get(i);
                LinearLayout r = DesignSystem.row(ctx);
                r.setGravity(Gravity.CENTER_VERTICAL);
                boolean revoked = NotesAccess.revoked(it);
                String meta = it.template + " · " + (revoked ? I18n.t("已清除", "Cleared") : DebianTaskSummary.stateLabel(it.state))
                        + (revoked || it.reason.isEmpty() || "completed".equals(it.reason) ? "" : (" (" + it.reason + ")"));
                TextView tv = DesignSystem.tnum(ctx, it.taskId + "\n" + meta,
                        DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_PRIMARY, false);
                r.addView(tv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (it.hasResult() && notesAccess.permits(it)) {
                    TextView bp = DesignSystem.textAction(ctx, I18n.t("结果", "View"), DesignSystem.OK);
                    DesignSystem.setEnabledVisual(bp, rootOk);
                    bp.setOnClickListener(v -> {
                        if (notesAccess.permits(it)) callbacks.onPreviewDebianTaskResult(it);
                    });
                    r.addView(bp);
                }
                if (it.canRetry() && notesAccess.permits(it)) {
                    TextView br = DesignSystem.textAction(ctx, I18n.t("重试", "Retry"), DesignSystem.ACCENT);
                    DesignSystem.setEnabledVisual(br, rootOk);
                    br.setOnClickListener(v -> {
                        if (notesAccess.permits(it)) callbacks.onRetryDebianTask(it.taskId);
                    });
                    r.addView(br);
                }
                if (it.canCancel() && !revoked) {
                    TextView bc = DesignSystem.textAction(ctx, I18n.t("取消", "Cancel"), DesignSystem.ERR);
                    DesignSystem.setEnabledVisual(bc, rootOk);
                    bc.setOnClickListener(v -> callbacks.onCancelDebianTask(it.taskId));
                    r.addView(bc);
                }
                histBody.addView(DesignSystem.withTop(ctx, r, DesignSystem.SPACE_1));
            }
        }

        // 2. Debian Interactive Lab + Presets + Pinned Snippets + Command History
        if (guide.supportsCustomDebian) {
            histBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_4, DesignSystem.SPACE_3));
            TextView labLbl = DesignSystem.tv(ctx, I18n.t("Debian 快捷实验台与命令片段", "Debian presets, snippets & lab"),
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, true);
            histBody.addView(labLbl);

            LinearLayout presetWrap = DesignSystem.col(ctx);
            addActionGrid(ctx, presetWrap, guide.presetCommands);
            histBody.addView(DesignSystem.withTop(ctx, presetWrap, DesignSystem.SPACE_2));

            if (!pinnedSnippets.isEmpty()) {
                TextView pLbl = DesignSystem.tv(ctx,
                        I18n.t("已收藏片段（长按移除）", "Pinned Snippets (long-press to remove)"),
                        DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ACCENT, true);
                LayoutParams plLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                plLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
                plLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
                histBody.addView(pLbl, plLp);
                histBody.addView(buildChipStrip(ctx, pinnedSnippets, true));
            }

            if (!commandHistory.isEmpty()) {
                TextView hCmdLbl = DesignSystem.tv(ctx,
                        I18n.t("近期执行命令", "Recent commands"),
                        DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
                histBody.addView(DesignSystem.withTop(ctx, hCmdLbl, DesignSystem.SPACE_3));
                histBody.addView(DesignSystem.withTop(ctx, buildChipStrip(ctx, commandHistory, false), DesignSystem.SPACE_1));
            }

            LinearLayout inputRow = DesignSystem.row(ctx);
            inputRow.setGravity(Gravity.CENTER_VERTICAL);
            LayoutParams irLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            irLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
            inputRow.setLayoutParams(irLp);

            EditText input = DesignSystem.input(ctx,
                    I18n.t("输入 Debian 命令，如 ls /mnt/obsidian", "Run Debian command, e.g. ls /mnt/obsidian"),
                    true);
            input.setImeOptions(EditorInfo.IME_ACTION_GO);
            input.setText(lastDraftCommand);
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    lastDraftCommand = s == null ? "" : s.toString();
                }
            });
            ServiceActionPolicy.Decision execDec = ServiceActionPolicy.evaluate(
                    "deb:exec", lastSnapshot, RuntimeLocator.getDetected(), privilegeMode);
            boolean customExecOk = execDec.allowed;
            DesignSystem.setEnabledVisual(input, customExecOk);
            customDebianInput = input;

            Runnable submit = () -> {
                if (!ServiceActionPolicy.evaluate(
                        "deb:exec", lastSnapshot, RuntimeLocator.getDetected(), privilegeMode).allowed) {
                    return;
                }
                String cmd = input.getText().toString().trim();
                if (!cmd.isEmpty()) {
                    lastDraftCommand = cmd;
                    callbacks.onRunCustomDebian(cmd);
                }
            };
            input.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    submit.run();
                    return true;
                }
                return false;
            });

            TextView btnPin = DesignSystem.btn(ctx, I18n.t("收藏", "Pin"), ButtonVariant.TINTED);
            btnPin.setOnClickListener(v -> {
                String cmd = input.getText().toString().trim();
                if (!cmd.isEmpty()) {
                    lastDraftCommand = cmd;
                    callbacks.onPinSnippet(cmd);
                }
            });

            TextView btnRun = DesignSystem.btn(ctx, I18n.t("执行", "Run"),
                    customExecOk ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY);
            DesignSystem.setEnabledVisual(btnRun, customExecOk);
            btnRun.setOnClickListener(v -> submit.run());

            LayoutParams inLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            inLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            LayoutParams pinLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pinLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            inputRow.addView(input, inLp);
            inputRow.addView(btnPin, pinLp);
            inputRow.addView(btnRun);
            histBody.addView(inputRow);

            if (!customExecOk && !execDec.reason.isEmpty()) {
                TextView execHint = DesignSystem.tv(ctx, execDec.reason,
                        DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
                histBody.addView(DesignSystem.withTop(ctx, execHint, DesignSystem.SPACE_2));
            }
        }
    }

    private void buildActionsSection(Context ctx, ServiceGuide guide) {
        ActionPartition part = DetailSectionPlanner.partitionActions(
                guide.entryActions, lastSnapshot, RuntimeLocator.getDetected(), privilegeMode);
        boolean navigableActions = DetailSectionPlanner.isLocalSection(currentServiceId, DetailSectionPlanner.SEC_ACTIONS);
        LinearLayout container;
        if (navigableActions) {
            container = createCollapsibleCard(ctx, DetailSectionPlanner.SEC_ACTIONS,
                    I18n.t("操作入口与权限分级", "Actions & safety tiers"), null, DesignSystem.SPACE_4);
        } else {
            body.addView(DesignSystem.sectionLabel(ctx, I18n.t("操作入口", "Actions")));
            container = DesignSystem.card(ctx, DesignSystem.SPACE_4);
            body.addView(container);
        }

        if (!part.safeActions.isEmpty()) {
            TextView safeLbl = DesignSystem.tv(ctx,
                    I18n.t("常用安全操作", "Common safe actions"),
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, true);
            container.addView(safeLbl);
            LinearLayout safeWrap = DesignSystem.col(ctx);
            addEvaluatedActionGrid(ctx, safeWrap, part.safeActions);
            container.addView(DesignSystem.withTop(ctx, safeWrap, DesignSystem.SPACE_2));
        }

        if (!part.highRiskActions.isEmpty()) {
            if (!part.safeActions.isEmpty()) {
                container.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_4, DesignSystem.SPACE_3));
            }
            TextView hrLbl = DesignSystem.tv(ctx,
                    I18n.t("高风险操作（均需二次确认）", "High-risk actions (confirmation required)"),
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ERR, true);
            container.addView(hrLbl);
            TextView hrSub = DesignSystem.tv(ctx,
                    I18n.t("停止常驻守护（跨重启生效）或卸载容器均会中断关联流程，执行前强制弹出确认。",
                            "Stopping persistent daemons (across reboots) or unmounting containers disrupts active flows; confirmation is always required."),
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
            container.addView(DesignSystem.withTop(ctx, hrSub, DesignSystem.SPACE_1));
            LinearLayout hrWrap = DesignSystem.col(ctx);
            addEvaluatedActionGrid(ctx, hrWrap, part.highRiskActions);
            container.addView(DesignSystem.withTop(ctx, hrWrap, DesignSystem.SPACE_2));
        }

        // Surface first real policy block reason if any actions are currently gated
        String firstDenyReason = firstDeniedReason(part.safeActions);
        if (firstDenyReason.isEmpty()) firstDenyReason = firstDeniedReason(part.highRiskActions);
        if (!firstDenyReason.isEmpty()) {
            TextView denyTv = DesignSystem.tv(ctx,
                    I18n.t("灰色项受策略保护：", "Disabled by policy: ") + firstDenyReason,
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
            container.addView(DesignSystem.withTop(ctx, denyTv, DesignSystem.SPACE_3));
        }
    }

    private static String firstDeniedReason(List<EvaluatedAction> list) {
        for (EvaluatedAction e : list) {
            if (!e.enabled && e.decision != null && !e.decision.reason.isEmpty()) {
                return e.decision.reason;
            }
        }
        return "";
    }

    private void buildGuideAndStepsSection(Context ctx, ServiceGuide guide, boolean collapsible) {
        LinearLayout target;
        if (collapsible) {
            target = createCollapsibleCard(ctx, "guide",
                    I18n.t("模块说明与快速上手", "Module guide & quick start"), null, DesignSystem.SPACE_4);
        } else {
            body.addView(DesignSystem.sectionLabel(ctx, I18n.t("模块说明与快速上手", "Module guide & quick start")));
            target = DesignSystem.card(ctx, DesignSystem.SPACE_4);
            body.addView(target);
        }

        TextView tvWhat = DesignSystem.tv(ctx, guide.whatItIs,
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, false);
        target.addView(tvWhat);

        TextView tvWhen = DesignSystem.tv(ctx, I18n.t("适用场景：", "Use case: ") + guide.whenToUse,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        target.addView(DesignSystem.withTop(ctx, tvWhen, DesignSystem.SPACE_2));

        if (!guide.quickStartSteps.isEmpty()) {
            target.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_3));
            for (int i = 0; i < guide.quickStartSteps.size(); i++) {
                target.addView(buildStepRow(ctx, i + 1, guide.quickStartSteps.get(i), i < guide.quickStartSteps.size() - 1));
            }
        }
    }

    private void buildPrivilegeHintCard(Context ctx) {
        LinearLayout authCard = DesignSystem.card(ctx, DesignSystem.SPACE_4);
        authCard.setBackground(DesignSystem.box(ctx,
                DesignSystem.SURFACE_ELEVATED, DesignSystem.ACCENT_DEEP, DesignSystem.RADIUS_LG, DesignSystem.HAIRLINE_DP));
        LinearLayout row = DesignSystem.row(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView msg = DesignSystem.tv(ctx,
                privilegeMode == PrivilegeMode.SHIZUKU
                        ? I18n.t("Shizuku 模式下仅亮起免 Root 操作；原生 Debian chroot 与内核调频需 Root",
                                "Shizuku mode unlocks non-root ops; native Debian chroot & kernel tuning need Root")
                        : I18n.t("灰色项需 Root 或 Shizuku：授权后即可直接执行",
                                "Disabled actions need Root or Shizuku authorization"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        row.addView(msg, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnAp = DesignSystem.chip(ctx, I18n.t("授权权限", "Authorize"),
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnAp.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        btnAp.setOnClickListener(v -> callbacks.onAuthorizePrivilege());
        LayoutParams apLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        apLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        row.addView(btnAp, apLp);
        authCard.addView(row);
        body.addView(authCard);
    }

    private void bindDebianStatusCard() {
        if (debStatePill == null) return;
        DebianStatus d = (lastSnapshot != null && lastSnapshot.metrics != null && lastSnapshot.metrics.debian != null)
                ? lastSnapshot.metrics.debian : DebianStatus.ABSENT;
        debStatePill.setText(d.stateLabel());
        if (debValNs != null) {
            debValNs.setText(d.nsModeLabel());
        }
        if (!d.capable) {
            DesignSystem.styleStatusPill(debStatePill, DesignSystem.WARN);
            debValCore.setText(d.legacyMounted ? I18n.t("未核验(proc 已挂)", "Unverified (proc)") : I18n.t("未核验", "Unverified"));
            debValWs.setText(I18n.t("未核验", "Unverified"));
            debValVault.setText(I18n.t("未核验", "Unverified"));
            debValActive.setText("—");
            debValReason.setText(d.reasonLabel());
            return;
        }
        switch (d.state) {
            case "READY" -> DesignSystem.styleStatusPill(debStatePill, DesignSystem.OK);
            case "BUSY" -> DesignSystem.styleStatusPill(debStatePill, DesignSystem.ACCENT);
            case "PARTIAL", "WAIT_UNLOCK" -> DesignSystem.styleStatusPill(debStatePill, DesignSystem.WARN);
            case "ERROR", "ABSENT" -> DesignSystem.styleStatusPill(debStatePill, DesignSystem.ERR);
            default -> DesignSystem.styleStatusPill(debStatePill, DesignSystem.TEXT_SECONDARY);
        }
        debValCore.setText(d.coreReady ? I18n.t("已就绪 (proc/sys/dev/pts/shm)", "Ready (5/5)") : I18n.t("未挂载", "Not mounted"));
        debValWs.setText(d.workspaceReady ? I18n.t("已验证 (/mnt/workstation)", "Verified") : I18n.t("未接入", "Unavailable"));
        debValVault.setText(d.vaultReady ? I18n.t("已验证 (/mnt/obsidian)", "Verified") : I18n.t("未接入", "Unavailable"));
        String actTxt = d.activeProcs < 0
                ? I18n.t("未知（禁止卸载）", "Unknown (umount blocked)")
                : (d.activeProcs + (d.ageSec >= 0 ? (" · " + d.ageSec + "s") : ""));
        debValActive.setText(actTxt);
        String ownSuffix = switch (d.ownership) {
            case "mismatch" -> " · " + I18n.t("归属不匹配", "Ownership mismatch");
            case "unknown" -> " · " + I18n.t("归属不明", "Ownership unknown");
            case "manual" -> " · " + I18n.t("含人工挂载", "Manual mount(s)");
            default -> "";
        };
        debValReason.setText(d.reasonLabel() + ownSuffix);
    }

    private void bindDebianTaskCard() {
        if (dtWorkerPill == null) return;
        DebianTaskSummary dt = (lastSnapshot != null && lastSnapshot.metrics != null && lastSnapshot.metrics.debianTasks != null)
                ? lastSnapshot.metrics.debianTasks : DebianTaskSummary.ABSENT;
        if (!dt.capable) {
            dtWorkerPill.setText(I18n.t("未安装", "Absent"));
            DesignSystem.styleStatusPill(dtWorkerPill, DesignSystem.TEXT_TERTIARY);
            dtKpiActive.setText("0 / 0"); dtKpiWait.setText("0"); dtKpiDone.setText("0"); dtKpiFail.setText("0");
            return;
        }
        if (!dt.fresh) {
            dtWorkerPill.setText(I18n.t("待核验", "Pending Check"));
            DesignSystem.styleStatusPill(dtWorkerPill, DesignSystem.WARN);
            dtKpiActive.setText("? / ?"); dtKpiWait.setText("?"); dtKpiDone.setText("?"); dtKpiFail.setText("?");
            return;
        }
        dtWorkerPill.setText(DebianTaskSummary.stateLabel(dt.activeState));
        switch (dt.activeState) {
            case "RUNNING" -> DesignSystem.styleStatusPill(dtWorkerPill, DesignSystem.ACCENT);
            case "WAITING" -> DesignSystem.styleStatusPill(dtWorkerPill, DesignSystem.WARN);
            case "FAILED", "INTERRUPTED" -> DesignSystem.styleStatusPill(dtWorkerPill, DesignSystem.ERR);
            default -> DesignSystem.styleStatusPill(dtWorkerPill, DesignSystem.OK);
        }
        dtKpiActive.setText(dt.running + " / " + dt.queued);
        dtKpiWait.setText(String.valueOf(dt.waiting));
        dtKpiDone.setText(String.valueOf(dt.done));
        dtKpiFail.setText(String.valueOf(dt.failed));
    }

    private void buildBackupWorkflowSection(Context ctx) {
        boolean rootOk = privilegeMode.hasRoot();
        boolean validStatus = backupStatus != null && backupStatus.valid;

        String pillText;
        int pillColor;
        if (!validStatus) {
            pillText = backupLoading ? I18n.t("核验中", "Checking") : I18n.t("未核验", "Unverified");
            pillColor = DesignSystem.WARN;
        } else if (backupStatus.remoteEnabled) {
            pillText = I18n.t("远端已授权", "Remote Ready");
            pillColor = DesignSystem.OK;
        } else {
            pillText = I18n.t("仅手机本地", "Phone Local");
            pillColor = DesignSystem.ACCENT;
        }
        TextView remPill = DesignSystem.statusPill(ctx, pillText, pillColor);
        LinearLayout bkBody = createCollapsibleCard(ctx, DetailSectionPlanner.SEC_BACKUP,
                I18n.t("本地版本化备份与恢复 (W04)", "Local backup & restore (W04)"), remPill, DesignSystem.SPACE_4);

        WorkflowBlocker w04Blocker = DetailSectionPlanner.evaluateW04Blocker(
                buildSummaryContext(), backupSrcPath, backupDestRoot);
        addWorkflowBlockerInline(ctx, bkBody, w04Blocker,
                rootOk ? () -> callbacks.onRefreshBackupStatus(backupDestRoot) : null,
                rootOk ? I18n.t("重新核验", "Re-verify") : "");

        bkBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));

        // Authorized backup source picker
        TextView srcPickLbl = DesignSystem.tv(ctx, I18n.t("选择备份源目录", "Select backup source"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        bkBody.addView(srcPickLbl);
        String[][] srcOptions = {
                {DetailSectionPlanner.PATH_NOTES_SCOPE, I18n.t("样例目录 (notes_scope)", "Sample (notes_scope)")},
                {DetailSectionPlanner.PATH_OBSIDIAN_MIRROR, I18n.t("笔记镜像 (obsidian_mirror)", "Vault (obsidian_mirror)")}
        };
        List<View> srcChips = new ArrayList<>(srcOptions.length);
        for (String[] opt : srcOptions) {
            boolean sel = opt[0].equals(backupSrcPath);
            TextView sc = DesignSystem.chip(ctx, opt[1],
                    sel ? DesignSystem.ACCENT : DesignSystem.TEXT_SECONDARY,
                    sel ? DesignSystem.ACCENT_TINT : DesignSystem.SURFACE_ELEVATED,
                    sel ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE);
            sc.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            sc.setOnClickListener(v -> {
                if (!opt[0].equals(backupSrcPath)) {
                    backupSrcPath = opt[0];
                    workflowMetaVersion++;
                    syncContent();
                }
            });
            srcChips.add(sc);
        }
        bkBody.addView(chipBar(ctx, DesignSystem.SPACE_1, srcChips));

        bkBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));
        addKvRow(ctx, bkBody, I18n.t("控制通道", "Control Channel"), false)
                .setText(I18n.t("本机 Root（PC 可用 op12-backup.ps1）", "On-Device Root (PC: op12-backup.ps1)"));
        addKvRow(ctx, bkBody, I18n.t("实际保存端", "Actual Storage"), true)
                .setText(validStatus
                        ? backupStatus.storageTarget
                        : (backupLoading
                                ? I18n.t("正在核验本地备份状态...", "Verifying local backup status...")
                                : (backupErrorMsg.isEmpty() ? I18n.t("未核验（需 Root 刷新）", "Unverified (Root required)") : backupErrorMsg)));
        addKvRow(ctx, bkBody, I18n.t("来源目录", "Source Dir"), true)
                .setText(backupSrcPath);
        addKvRow(ctx, bkBody, I18n.t("本地快照 / 最新", "Snapshots / Latest"), true)
                .setText(validStatus ? (backupStatus.snapshots + " · " + backupStatus.latest) : "—");
        addKvRow(ctx, bkBody, I18n.t("最近完整校验", "Last Full Verify"), true)
                .setText(!validStatus ? "—" : (backupStatus.lastVerifyWall > 0 ? I18n.formatTime(backupStatus.lastVerifyWall * 1000L) : I18n.t("尚无记录", "Never")));
        addKvRow(ctx, bkBody, I18n.t("最近恢复演练", "Last Restore Drill"), true)
                .setText(!validStatus ? "—" : (backupStatus.lastRestoreWall > 0 ? I18n.formatTime(backupStatus.lastRestoreWall * 1000L) : I18n.t("尚未演练（≠ 已恢复）", "Never (not verified)")));

        // Safe read-only W04 actions
        TextView bVerifyStatus = DesignSystem.chip(ctx, I18n.t("重新核验", "Re-verify"),
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        bVerifyStatus.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(bVerifyStatus, rootOk);
        bVerifyStatus.setOnClickListener(v -> callbacks.onRefreshBackupStatus(backupDestRoot));

        TextView bPrev = DesignSystem.chip(ctx, I18n.t("预览差异", "Preview Diff"),
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        bPrev.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(bPrev, rootOk);
        bPrev.setOnClickListener(v -> callbacks.onRunBackupAction("preview", backupSrcPath, backupDestRoot, "", ""));

        TextView bList = DesignSystem.chip(ctx, I18n.t("版本列表", "List"),
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        bList.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(bList, rootOk);
        bList.setOnClickListener(v -> callbacks.onRunBackupAction("list", "", backupDestRoot, "", ""));

        boolean hasLatest = rootOk && validStatus && backupStatus.hasLatestSnapshot();
        TextView bVer = DesignSystem.chip(ctx, I18n.t("校验最新", "Verify Latest"),
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        bVer.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        DesignSystem.setEnabledVisual(bVer, hasLatest);
        bVer.setOnClickListener(v -> {
            if (!privilegeMode.hasRoot() || !backupStatus.hasLatestSnapshot()) return;
            callbacks.onRunBackupAction("verify", "", backupDestRoot, backupDestRoot + "/snapshots/" + backupStatus.latest, "");
        });

        bkBody.addView(chipBar(ctx, DesignSystem.SPACE_3, Arrays.asList(bVerifyStatus, bPrev, bList, bVer)));

        // Confirmed write operations (separated by 1dp divider)
        bkBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));
        TextView bkWriteLbl = DesignSystem.tv(ctx,
                I18n.t("写入与恢复演练（均需二次确认，不覆盖源目录）", "Snapshot & restore drill (confirmation required, source untouched)"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, true);
        bkBody.addView(bkWriteLbl);

        TextView bRun = DesignSystem.btn(ctx, I18n.t("创建快照", "Create Snapshot"),
                rootOk ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY);
        DesignSystem.setEnabledVisual(bRun, rootOk);
        bRun.setOnClickListener(v -> {
            long openGen = detailOpenGen;
            String src = backupSrcPath;
            String dest = backupDestRoot;
            showConfirmDialog(ctx,
                    I18n.t("确认创建手机本地快照", "Confirm Phone-Local Snapshot"),
                    I18n.t("来源: " + src + "\n保存端(手机本地): " + dest
                            + "\n策略: 不传播删除、不覆盖历史版本；远端服务器传输未启用。",
                            "Source: " + src + "\nStorage (phone local): " + dest
                            + "\nPolicy: no delete propagation, immutable history; remote transfer disabled."),
                    I18n.t("创建", "Create"),
                    () -> {
                        if (detailOpenGen != openGen || !isObsidianOpen() || !privilegeMode.hasRoot()) return;
                        callbacks.onRunBackupAction("run", src, dest, "", "");
                    });
        });

        TextView bRest = DesignSystem.btn(ctx, I18n.t("恢复至新目录", "Restore Drill"),
                hasLatest ? ButtonVariant.TINTED : ButtonVariant.SECONDARY);
        DesignSystem.setEnabledVisual(bRest, hasLatest);
        bRest.setOnClickListener(v -> {
            if (!privilegeMode.hasRoot() || !backupStatus.hasLatestSnapshot()) return;
            long openGen = detailOpenGen;
            String snapName = backupStatus.latest;
            String dest = backupDestRoot;
            String snapPath = dest + "/snapshots/" + snapName;
            String tgtDir = "/sdcard/Workstation/backups/restore_" + (System.currentTimeMillis() / 1000L);
            showConfirmDialog(ctx,
                    I18n.t("确认恢复演练（目标须为空目录）", "Confirm Isolated Restore"),
                    I18n.t("快照: " + snapName + "\n目标新空目录: " + tgtDir
                            + "\n先逐项校验 SHA-256，绝不覆盖源目录。",
                            "Snapshot: " + snapName + "\nEmpty Target: " + tgtDir
                            + "\nVerifies SHA-256 before restore; never overwrites source."),
                    I18n.t("恢复", "Restore"),
                    () -> {
                        if (detailOpenGen != openGen || !isObsidianOpen() || !privilegeMode.hasRoot()
                                || !backupStatus.hasLatestSnapshot() || !snapName.equals(backupStatus.latest)) {
                            return;
                        }
                        callbacks.onRunBackupAction("restore", "", dest, snapPath, tgtDir);
                    });
        });

        LinearLayout bkBtns = DesignSystem.gridRow24(ctx,
                new View[]{bRun, bRest},
                new int[]{12, 12},
                DesignSystem.SPACE_2,
                DesignSystem.SPACE_0);
        ((LayoutParams) bkBtns.getLayoutParams()).topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        bkBody.addView(bkBtns);
    }

    private void buildSupervisionSection(Context ctx) {
        body.addView(DesignSystem.sectionLabel(ctx, I18n.t("服务巡检与自愈状态", "Supervision & self-heal")));
        LinearLayout supCard = DesignSystem.card(ctx, DesignSystem.SPACE_4);

        supStatePill = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        supCard.addView(DesignSystem.cardHeader(ctx, I18n.t("当前自愈判定", "Supervision State"), supStatePill));
        supCard.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));

        supValDesired = addKvRow(ctx, supCard, I18n.t("期望 / 实际", "Desired / Actual"), false);
        supValReason = addKvRow(ctx, supCard, I18n.t("判定原因", "Reason"), false);
        supValAction = addKvRow(ctx, supCard, I18n.t("最近动作", "Last Action"), true);
        supValBudget = addKvRow(ctx, supCard, I18n.t("重试预算", "Retry Budget"), true);
        supValWatchdog = addKvRow(ctx, supCard, I18n.t("全局守护", "Watchdog"), true);

        body.addView(supCard);
    }

    private static TextView addKvRow(Context ctx, LinearLayout parent, String label, boolean monoVal) {
        LinearLayout r = DesignSystem.row(ctx);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int vPad = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        r.setPadding(0, vPad, 0, vPad);

        TextView k = DesignSystem.tv(ctx, label,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        LayoutParams kLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        r.addView(k, kLp);

        TextView v = monoVal
                ? DesignSystem.tnum(ctx, "--", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_PRIMARY, false)
                : DesignSystem.tv(ctx, "--", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_PRIMARY, true);
        v.setGravity(Gravity.END);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(v, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(r);
        return v;
    }

    private void buildTranscodeQueueSection(Context ctx) {
        boolean rootOk = privilegeMode.hasRoot();

        // Queue Submission Card (navigable W02 anchor)
        tcqWorkerPill = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        LinearLayout subBody = createCollapsibleCard(ctx, DetailSectionPlanner.SEC_MEDIA,
                I18n.t("持久化转码队列 (W02)", "Transcode queue (W02)"), tcqWorkerPill, DesignSystem.SPACE_4);

        // 4-column symmetric KPI strip
        tcqKpiActive = kpiMiniVal(ctx);
        tcqKpiWait = kpiMiniVal(ctx);
        tcqKpiDone = kpiMiniVal(ctx);
        tcqKpiIssue = kpiMiniVal(ctx);
        addKpiStrip(ctx, subBody,
                new String[]{I18n.t("进行/排队", "Run/Q"), I18n.t("等待", "Wait"),
                        I18n.t("已完成", "Done"), I18n.t("异常", "Issue")},
                new TextView[]{tcqKpiActive, tcqKpiWait, tcqKpiDone, tcqKpiIssue});

        tcqActiveDetail = DesignSystem.tnum(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ACCENT, false);
        tcqActiveDetail.setVisibility(GONE);
        subBody.addView(DesignSystem.withTop(ctx, tcqActiveDetail, DesignSystem.SPACE_2));

        tcqActiveBar = DesignSystem.compactBar(ctx, DesignSystem.ACCENT);
        tcqActiveBar.setVisibility(GONE);
        subBody.addView(tcqActiveBar);

        // W02: Clean typographic status summary (updated in-place via bindTcqSummaryCard; AV1 stays disabled)
        tcqW02Summary = DesignSystem.tnum(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        subBody.addView(DesignSystem.withTop(ctx, tcqW02Summary, DesignSystem.SPACE_3));

        WorkflowBlocker w02Blocker = DetailSectionPlanner.evaluateW02Blocker(buildSummaryContext(), selectedInputs.size());
        if (w02Blocker.blocked) {
            addWorkflowBlockerInline(ctx, subBody, w02Blocker,
                    rootOk ? () -> callbacks.onRefreshTranscodeQueue(tcqPageOffset) : null,
                    rootOk ? I18n.t("刷新队列", "Refresh Queue") : "");
        }

        subBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_4, DesignSystem.SPACE_3));

        // Aligned Gliding SegmentedControls for Codec / Scale / Bitrate (update in-place without scroll jump)
        subBody.addView(buildSegmentedParam(ctx, I18n.t("编码器", "Codec"),
                new String[]{I18n.t("HEVC 硬编", "HEVC HW"), I18n.t("H.264 硬编", "H.264 HW"), I18n.t("HEVC 软编", "HEVC SW")},
                indexOf(CODEC_VALUES, tcqCodec),
                idx -> tcqCodec = CODEC_VALUES[idx]));

        subBody.addView(buildSegmentedParam(ctx, I18n.t("输出缩放", "Resolution"),
                new String[]{"1080p", I18n.t("原分辨率", "Original"), "720p"},
                indexOf(SCALE_VALUES, tcqScale),
                idx -> tcqScale = SCALE_VALUES[idx]));

        subBody.addView(buildSegmentedParam(ctx, I18n.t("目标码率", "Bitrate"),
                new String[]{"8M", "12M", "4M"},
                indexOf(BITRATE_VALUES, tcqBitrate),
                idx -> tcqBitrate = BITRATE_VALUES[idx]));

        subBody.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_4, DesignSystem.SPACE_3));

        // Input files header + Select All / Clear toggle
        LinearLayout inHdr = DesignSystem.row(ctx);
        inHdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView inLbl = DesignSystem.tv(ctx,
                I18n.t("输入目录 media/in (" + tcqInputs.size() + " 项)",
                        "Input media/in (" + tcqInputs.size() + " files)"),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, true);
        inHdr.addView(inLbl, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!tcqInputs.isEmpty()) {
            tcqBtnToggleAll = DesignSystem.textAction(ctx, "", DesignSystem.ACCENT);
            tcqBtnToggleAll.setOnClickListener(v -> {
                if (selectedInputs.size() == tcqInputs.size()) {
                    selectedInputs.clear();
                } else {
                    for (InputMedia m : tcqInputs) selectedInputs.add(m.name);
                }
                refreshMediaSelectionVisuals();
            });
            inHdr.addView(tcqBtnToggleAll);
        }
        subBody.addView(inHdr);

        if (!tcqInputsError.isEmpty()) {
            TextView errIn = DesignSystem.tv(ctx,
                    I18n.t("列表读取失败（以下为旧数据，请点刷新）：", "List fetch failed (stale cache): ") + tcqInputsError,
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.WARN, true);
            LayoutParams eiLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eiLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            subBody.addView(errIn, eiLp);
        }
        if (tcqInputs.isEmpty()) {
            TextView emptyIn = DesignSystem.tv(ctx,
                    !tcqInputsLoaded
                            ? I18n.t("正在读取 /sdcard/Workstation/media/in ...", "Loading /sdcard/Workstation/media/in ...")
                            : I18n.t("暂无待转码视频（将视频放入 /sdcard/Workstation/media/in 后点刷新；请手动勾选文件）",
                                    "No videos in /sdcard/Workstation/media/in (tap Refresh; select files explicitly)"),
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
            LayoutParams eLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            subBody.addView(emptyIn, eLp);
        } else {
            for (InputMedia m : tcqInputs) {
                subBody.addView(buildSelectableMediaRow(ctx, m));
            }
        }

        // Action Buttons (symmetric 50/50 row)
        TextView btnRef = DesignSystem.btn(ctx, I18n.t("刷新队列", "Refresh"), ButtonVariant.SECONDARY);
        DesignSystem.setEnabledVisual(btnRef, rootOk);
        btnRef.setOnClickListener(v -> callbacks.onRefreshTranscodeQueue(tcqPageOffset));

        tcqBtnSubmit = DesignSystem.btn(ctx, "", ButtonVariant.PRIMARY);
        tcqBtnSubmit.setOnClickListener(v -> confirmAndSubmitTranscode(ctx));

        LinearLayout subBtns = DesignSystem.gridRow24(ctx,
                new View[]{btnRef, tcqBtnSubmit},
                new int[]{12, 12},
                DesignSystem.SPACE_2,
                DesignSystem.SPACE_0);
        ((LayoutParams) subBtns.getLayoutParams()).topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        subBody.addView(subBtns);
        refreshMediaSelectionVisuals();

        // Paginated Jobs History & Active List Card (navigable history anchor)
        TextView jobsCount = DesignSystem.statusPill(ctx,
                I18n.t(tcqJobPage.total + " 项", tcqJobPage.total + " jobs"),
                DesignSystem.TEXT_SECONDARY);
        LinearLayout listBody = createCollapsibleCard(ctx, DetailSectionPlanner.SEC_HISTORY,
                I18n.t("转码任务列表", "Transcode jobs"), jobsCount, DesignSystem.SPACE_4);

        if (tcqPageOffset > 0 || tcqJobPage.hasMore()) {
            LinearLayout pager = DesignSystem.row(ctx);
            pager.setGravity(Gravity.END);
            if (tcqPageOffset > 0) {
                TextView prev = DesignSystem.chip(ctx, I18n.t("上一页", "Prev"),
                        DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
                prev.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
                DesignSystem.setEnabledVisual(prev, rootOk);
                prev.setOnClickListener(v -> callbacks.onRefreshTranscodeQueue(Math.max(0, tcqPageOffset - 10)));
                pager.addView(prev);
            }
            if (tcqJobPage.hasMore()) {
                TextView next = DesignSystem.chip(ctx, I18n.t("下一页", "Next"),
                        DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
                next.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
                DesignSystem.setEnabledVisual(next, rootOk);
                LayoutParams nLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                nLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
                next.setOnClickListener(v -> callbacks.onRefreshTranscodeQueue(Math.max(tcqPageOffset + 1, tcqJobPage.nextOffset)));
                pager.addView(next, nLp);
            }
            listBody.addView(DesignSystem.withTop(ctx, pager, DesignSystem.SPACE_2));
        }

        if (!tcqJobsError.isEmpty()) {
            TextView errJobs = DesignSystem.tv(ctx,
                    I18n.t("队列列表刷新失败（保留上次数据）：", "Queue fetch failed (showing stale cache): ") + tcqJobsError,
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.WARN, true);
            LayoutParams ejLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ejLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            listBody.addView(errJobs, ejLp);
        }

        if (tcqJobPage.jobs.isEmpty()) {
            TextView noJobs = DesignSystem.tv(ctx,
                    !tcqJobsLoaded && tcqJobsError.isEmpty()
                            ? I18n.t("正在读取转码任务队列...", "Loading transcode queue...")
                            : (!tcqJobsError.isEmpty()
                                    ? I18n.t("尚无缓存的任务记录，请修复错误后点刷新。", "No cached jobs; resolve error and tap Refresh.")
                                    : I18n.t("暂无历史或进行中转码任务。", "No active or historical transcode jobs.")),
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
            LayoutParams njLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            njLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            listBody.addView(noJobs, njLp);
        } else {
            for (TranscodeJob j : tcqJobPage.jobs) {
                listBody.addView(buildJobRow(ctx, j, rootOk));
            }
        }
    }

    private View buildSelectableMediaRow(Context ctx, InputMedia m) {
        LinearLayout row = DesignSystem.row(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(DesignSystem.dp(ctx, DesignSystem.CONTROL_MD_DP));
        int hPad = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        int vPad = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        row.setPadding(hPad, vPad, hPad, vPad);
        row.setFocusable(true);
        LayoutParams rLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        row.setLayoutParams(rLp);

        TextView badge = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_PRIMARY, true);
        badge.setGravity(Gravity.CENTER);
        int bSz = DesignSystem.dp(ctx, DesignSystem.ICON_SM_DP);
        LayoutParams bLp = new LayoutParams(bSz, bSz);
        bLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        row.addView(badge, bLp);

        TextView name = DesignSystem.tv(ctx, m.name,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_PRIMARY, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView size = DesignSystem.mono(ctx, m.sizeLabel(),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        LayoutParams sLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        row.addView(size, sLp);

        Motion.attachPress(row);
        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (selectedInputs.contains(m.name)) selectedInputs.remove(m.name);
            else selectedInputs.add(m.name);
            refreshMediaSelectionVisuals();
        });

        mediaRows.add(new SelectableMediaRow(m.name, row, badge));
        return row;
    }

    private void refreshMediaSelectionVisuals() {
        Context ctx = getContext();
        for (SelectableMediaRow r : mediaRows) {
            boolean sel = selectedInputs.contains(r.fileName);
            r.container.setSelected(sel);
            r.container.setBackground(sel
                    ? DesignSystem.box(ctx, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP,
                            DesignSystem.RADIUS_MD, DesignSystem.HAIRLINE_DP)
                    : DesignSystem.box(ctx, DesignSystem.BG, 0, DesignSystem.RADIUS_MD, 0));
            r.checkBadge.setText(sel ? "✓" : "");
            r.checkBadge.setTextColor(sel ? DesignSystem.ON_ACCENT : DesignSystem.TEXT_TERTIARY);
            r.checkBadge.setBackground(DesignSystem.box(ctx,
                    sel ? DesignSystem.ACCENT : DesignSystem.SURFACE,
                    sel ? DesignSystem.ACCENT_DEEP : DesignSystem.BORDER_SUBTLE,
                    DesignSystem.RADIUS_SM, DesignSystem.HAIRLINE_DP));
        }
        if (tcqBtnToggleAll != null) {
            boolean allSel = !tcqInputs.isEmpty() && selectedInputs.size() == tcqInputs.size();
            tcqBtnToggleAll.setText(allSel ? I18n.t("清空", "Clear") : I18n.t("全选", "Select All"));
        }
        if (tcqBtnSubmit != null) {
            boolean rootOk = privilegeMode.hasRoot();
            int n = selectedInputs.size();
            boolean canSubmit = rootOk && n > 0;
            tcqBtnSubmit.setText(n > 0
                    ? I18n.t("提交转码 (" + n + ")", "Submit (" + n + ")")
                    : I18n.t("确认提交转码", "Submit Batch"));
            DesignSystem.applyButtonStyle(tcqBtnSubmit, canSubmit ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY);
            DesignSystem.setEnabledVisual(tcqBtnSubmit, canSubmit);
        }
    }

    private View buildJobRow(Context ctx, TranscodeJob j, boolean rootOk) {
        LinearLayout wrap = DesignSystem.col(ctx);
        wrap.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_3));

        LinearLayout top = DesignSystem.row(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = DesignSystem.tv(ctx,
                j.inputName.isEmpty() ? j.jobId : j.inputName,
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView statePill = DesignSystem.statusPill(ctx, TranscodeSummary.stateLabel(j.state),
                jobStateColor(j.state));
        LayoutParams spLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        top.addView(statePill, spLp);
        wrap.addView(top);

        if ("RUNNING".equals(j.state) && j.progressPct >= 0) {
            ProgressBar jBar = DesignSystem.compactBar(ctx, DesignSystem.ACCENT);
            jBar.setProgress(Math.max(0, Math.min(100, j.progressPct)));
            LayoutParams jbLp = (LayoutParams) jBar.getLayoutParams();
            jbLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            jbLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
            wrap.addView(jBar, jbLp);
        }

        LinearLayout bottom = DesignSystem.row(ctx);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams btLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);

        LinearLayout metaCol = DesignSystem.col(ctx);
        String progStr = j.progressPct >= 0
                ? (" · " + j.progressPct + "%" + (j.etaSec > 0 ? (" · ETA " + j.etaSec + "s") : ""))
                : "";
        String spdStr = j.speed.isEmpty() ? "" : (" · " + j.speed);
        String tempStr = j.peakTempC > 0 ? String.format(Locale.US, " · %.1f°C", j.peakTempC) : "";
        TextView t2 = DesignSystem.mono(ctx,
                j.codec.toUpperCase(Locale.US) + " " + j.bitrate + " " + j.scale
                        + " · #" + j.attempts + " · " + j.elapsedSec + "s" + progStr + spdStr + tempStr,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        String detailLine = TranscodeSummary.reasonLabel(j.reason);
        if (!j.outputName.isEmpty()) detailLine += " → " + j.outputName;
        else if (!j.error.isEmpty()) detailLine += " (" + j.error + ")";
        TextView t3 = DesignSystem.tv(ctx, detailLine,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION,
                ("FAILED".equals(j.state) || "INTERRUPTED".equals(j.state)) ? DesignSystem.WARN : DesignSystem.TEXT_TERTIARY,
                false);
        metaCol.addView(t2);
        metaCol.addView(t3);
        bottom.addView(metaCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (j.canCancel()) {
            TextView btnCan = DesignSystem.chip(ctx, I18n.t("取消", "Cancel"),
                    DesignSystem.ERR, DesignSystem.SURFACE_ELEVATED, DesignSystem.ERR_BORDER);
            btnCan.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            DesignSystem.setEnabledVisual(btnCan, rootOk);
            btnCan.setOnClickListener(v -> callbacks.onCancelTranscodeJob(j.jobId));
            LayoutParams cLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            bottom.addView(btnCan, cLp);
        } else if (j.canRetry()) {
            TextView btnRet = DesignSystem.chip(ctx, I18n.t("重试", "Retry"),
                    DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
            btnRet.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            DesignSystem.setEnabledVisual(btnRet, rootOk);
            btnRet.setOnClickListener(v -> callbacks.onRetryTranscodeJob(j.jobId));
            LayoutParams rLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            bottom.addView(btnRet, rLp);
        }
        wrap.addView(bottom, btLp);
        return wrap;
    }

    private static int jobStateColor(String state) {
        return switch (state) {
            case "SUCCEEDED" -> DesignSystem.OK;
            case "RUNNING", "QUEUED" -> DesignSystem.ACCENT;
            case "WAITING", "INTERRUPTED" -> DesignSystem.WARN;
            case "FAILED" -> DesignSystem.ERR;
            default -> DesignSystem.TEXT_SECONDARY;
        };
    }

    private static int colorForTone(Tone tone) {
        if (tone == null) return DesignSystem.TEXT_TERTIARY;
        return switch (tone) {
            case OK -> DesignSystem.OK;
            case ACCENT -> DesignSystem.ACCENT;
            case WARN -> DesignSystem.WARN;
            case ERR -> DesignSystem.ERR;
            case MUTED -> DesignSystem.TEXT_TERTIARY;
        };
    }

    private static LinearLayout buildSegmentedParam(Context ctx, String label, String[] options,
                                                    int initialIdx, java.util.function.IntConsumer onPick) {
        LinearLayout block = DesignSystem.col(ctx);
        LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        block.setLayoutParams(bLp);

        TextView lbl = DesignSystem.tv(ctx, label,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, true);
        LayoutParams lLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        block.addView(lbl, lLp);

        SegmentedControl wired = new SegmentedControl(ctx, options.length, true, onPick);
        wired.setLabels(options);
        wired.setSelectedIndex(Math.max(0, initialIdx), false);
        block.addView(wired, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return block;
    }

    private static int indexOf(String[] arr, String val) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(val)) return i;
        }
        return 0;
    }

    private static TextView kpiMiniVal(Context ctx) {
        TextView t = DesignSystem.mono(ctx, "--",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setSingleLine(true);
        return t;
    }

    private static LinearLayout kpiMiniCell(Context ctx, String label, TextView valView) {
        LinearLayout cell = DesignSystem.col(ctx);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        int vPad = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        cell.setPadding(DesignSystem.dp(ctx, DesignSystem.SPACE_1), vPad, DesignSystem.dp(ctx, DesignSystem.SPACE_1), vPad);

        TextView lbl = DesignSystem.tv(ctx, label,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        lbl.setGravity(Gravity.CENTER_HORIZONTAL);
        lbl.setSingleLine(true);
        cell.addView(lbl);
        LayoutParams vLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        cell.addView(valView, vLp);
        return cell;
    }

    private static void addKpiStrip(Context ctx, LinearLayout parent, String[] labels, TextView[] vals) {
        View[] cells = new View[vals.length];
        int[] spans = new int[vals.length];
        for (int i = 0; i < vals.length; i++) {
            cells[i] = kpiMiniCell(ctx, labels[i], vals[i]);
            spans[i] = 24 / vals.length;
        }
        LinearLayout strip = DesignSystem.gridRow24(ctx, cells, spans, DesignSystem.SPACE_2, DesignSystem.SPACE_0);
        ((LayoutParams) strip.getLayoutParams()).topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        parent.addView(strip);
    }

    private static HorizontalScrollView chipBar(Context ctx, int topDp, List<View> chips) {
        HorizontalScrollView hs = new HorizontalScrollView(ctx);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = DesignSystem.row(ctx);
        int gapPx = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        for (int i = 0; i < chips.size(); i++) {
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < chips.size() - 1) lp.rightMargin = gapPx;
            row.addView(chips.get(i), lp);
        }
        hs.addView(row);
        return topDp > 0 ? DesignSystem.withTop(ctx, hs, topDp) : hs;
    }

    private static String jsonEscape(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    private void confirmAndSubmitTranscode(Context ctx) {
        List<String> files = new ArrayList<>(selectedInputs);
        if (files.isEmpty()) return;
        boolean allowSw = tcqCodec.endsWith("_sw");
        String msg = I18n.t(
                "将冻结并提交 " + files.size() + " 个视频至持久化转码队列：\n编码：" + tcqCodec
                        + " · 码率：" + tcqBitrate + " · 缩放：" + tcqScale
                        + "\n输出无覆盖写入 /sdcard/Workstation/media/out，退出 App 不中断。",
                "Freeze and enqueue " + files.size() + " file(s) to persistent queue:\nCodec: " + tcqCodec
                        + " · Bitrate: " + tcqBitrate + " · Scale: " + tcqScale
                        + "\nOutputs publish non-overwriting to media/out; survives App exit."
        );
        showConfirmDialog(ctx,
                I18n.t("确认提交转码队列", "Confirm Transcode Batch"),
                msg,
                I18n.t("提交", "Submit"),
                () -> callbacks.onSubmitTranscode(files, tcqCodec, tcqBitrate, tcqScale, allowSw));
    }

    private HorizontalScrollView buildChipStrip(Context ctx, List<String> cmds, boolean pinned) {
        boolean customExecOk = ServiceActionPolicy.evaluate(
                "deb:exec", lastSnapshot, RuntimeLocator.getDetected(), privilegeMode).allowed;
        List<View> chips = new ArrayList<>(cmds.size());
        for (String cmd : cmds) {
            TextView chip = DesignSystem.chip(ctx, cmd,
                    pinned ? DesignSystem.ACCENT : DesignSystem.TEXT_SECONDARY,
                    pinned ? DesignSystem.ACCENT_TINT : DesignSystem.SURFACE_ELEVATED,
                    pinned ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE);
            chip.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            chip.setTypeface(Typeface.MONOSPACE);
            DesignSystem.setEnabledVisual(chip, customExecOk);
            chip.setOnClickListener(v -> {
                if (!ServiceActionPolicy.evaluate(
                        "deb:exec", lastSnapshot, RuntimeLocator.getDetected(), privilegeMode).allowed) {
                    return;
                }
                if (customDebianInput != null) customDebianInput.setText(cmd);
                callbacks.onRunCustomDebian(cmd);
            });
            if (pinned) {
                chip.setOnLongClickListener(v -> {
                    callbacks.onRemoveSnippet(cmd);
                    return true;
                });
            }
            chips.add(chip);
        }
        return chipBar(ctx, DesignSystem.SPACE_0, chips);
    }

    private View buildStepRow(Context ctx, int num, String text, boolean addGap) {
        LinearLayout row = DesignSystem.row(ctx);
        row.setGravity(Gravity.TOP);
        if (addGap) {
            LayoutParams rLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
            row.setLayoutParams(rLp);
        }
        TextView badge = DesignSystem.mono(ctx, String.valueOf(num),
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ACCENT, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(DesignSystem.box(ctx,
                DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP, DesignSystem.RADIUS_FULL, DesignSystem.HAIRLINE_DP));
        int sz = DesignSystem.dp(ctx, DesignSystem.ICON_MD_DP);
        LayoutParams bLp = new LayoutParams(sz, sz);
        bLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        row.addView(badge, bLp);

        TextView bodyTxt = DesignSystem.tv(ctx, text,
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, false);
        row.addView(bodyTxt, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void addActionGrid(Context ctx, LinearLayout parent, List<EntryAction> actions) {
        LinearLayout gridHost = DesignSystem.col(ctx);
        List<View> buttons = new ArrayList<>(actions.size());
        for (EntryAction action : actions) {
            ServiceActionPolicy.Decision dec = action.type == ActionType.ROOT_ACTION
                    ? ServiceActionPolicy.evaluate(action.target, lastSnapshot, RuntimeLocator.getDetected(), privilegeMode)
                    : ServiceActionPolicy.Decision.allow(false);
            boolean enabled = action.type != ActionType.ROOT_ACTION || dec.allowed;
            boolean risky = DetailSectionPlanner.isHighRiskAction(action, dec);
            buttons.add(buildActionBtn(ctx, new EvaluatedAction(action, dec, risky, enabled)));
        }
        DesignSystem.populateAdaptiveGrid(ctx, gridHost, buttons,
                2, 3, 4, DesignSystem.SPACE_2, DesignSystem.SPACE_2);
        parent.addView(gridHost);
    }

    private void addEvaluatedActionGrid(Context ctx, LinearLayout parent, List<EvaluatedAction> actions) {
        LinearLayout gridHost = DesignSystem.col(ctx);
        List<View> buttons = new ArrayList<>(actions.size());
        for (EvaluatedAction eval : actions) {
            buttons.add(buildActionBtn(ctx, eval));
        }
        DesignSystem.populateAdaptiveGrid(ctx, gridHost, buttons,
                2, 3, 4, DesignSystem.SPACE_2, DesignSystem.SPACE_2);
        parent.addView(gridHost);
    }

    private View buildActionBtn(Context ctx, EvaluatedAction eval) {
        EntryAction action = eval.action;
        boolean enabled = eval.enabled;
        boolean disruptive = eval.highRisk;
        ButtonVariant variant = !enabled
                ? ButtonVariant.SECONDARY
                : (disruptive ? ButtonVariant.DANGER : (action.accent ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY));
        TextView tv = DesignSystem.btn(ctx, action.label, variant);
        if (!enabled) {
            tv.setTextColor(DesignSystem.TEXT_TERTIARY);
        }
        DesignSystem.setEnabledVisual(tv, enabled);
        tv.setOnClickListener(v -> {
            if (action.type == ActionType.ROOT_ACTION
                    && !ServiceActionPolicy.evaluate(action.target, lastSnapshot, RuntimeLocator.getDetected(), privilegeMode).allowed) {
                return;
            }
            if (disruptive && !"deb:notes-clear".equals(action.target)) {
                confirmDisruptiveAction(ctx, action);
            } else {
                callbacks.onEntryAction(action);
            }
        });
        return tv;
    }

    private void confirmDisruptiveAction(Context ctx, EntryAction action) {
        long openGen = detailOpenGen;
        String detail = "deb:umount".equals(action.target)
                ? I18n.t("将卸载 Debian chroot 绑定目录，正在运行中的 Debian 进程会中断。",
                        "Unmounts Debian chroot bind mounts and interrupts running Debian processes.")
                : I18n.t("将写入手动停止意图并停止对应服务，巡检守护不会自动拉起（重启后亦保持停止，直到再次手动启动或恢复自愈）。",
                        "Records manual-stop intent and stops the service; watchdog will not auto-heal even across reboots until restarted.");
        showConfirmDialog(ctx,
                I18n.t("确认执行：", "Confirm: ") + action.label,
                detail,
                I18n.t("确认执行", "Confirm"),
                () -> {
                    if (detailOpenGen != openGen) return;
                    if (!ServiceActionPolicy.evaluate(action.target, lastSnapshot, RuntimeLocator.getDetected(), privilegeMode).allowed) {
                        return;
                    }
                    callbacks.onEntryAction(action);
                });
    }

    private static ServiceItem findLiveItem(String id, TelemetrySnapshot snap) {
        if (snap == null) return null;
        for (ServiceItem item : ServiceCatalogMapper.map(snap)) {
            if (id.equals(item.id)) return item;
        }
        return null;
    }
}
