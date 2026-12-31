package com.op12.workstation;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import com.op12.workstation.controller.MonitorController;
import com.op12.workstation.data.AppUpdater;
import com.op12.workstation.data.ProvisioningEngine;
import com.op12.workstation.domain.BootstrapPlan.DeployOptions;
import com.op12.workstation.domain.BootstrapPlan.PreflightReport;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.BootstrapPlan.StepId;
import com.op12.workstation.domain.BootstrapPlan.StepStatus;
import com.op12.workstation.domain.DetailSectionPlanner;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.NotesAccess;
import com.op12.workstation.domain.PrivacyRedactor;
import com.op12.workstation.domain.ReleaseChecker;
import com.op12.workstation.domain.ReleaseChecker.ReleaseInfo;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.model.DebianTaskSummary;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.TranscodeSummary;
import com.op12.workstation.model.WatchdogStatus;
import com.op12.workstation.shizuku.ShizukuBridge;
import com.op12.workstation.ui.BottomNavBar;
import com.op12.workstation.ui.ControlView;
import com.op12.workstation.ui.DeployWizardView;
import com.op12.workstation.ui.DesignSystem;
import com.op12.workstation.ui.Motion;
import com.op12.workstation.ui.OverviewView;
import com.op12.workstation.ui.ServiceDetailView;
import com.op12.workstation.ui.ServicesView;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements MonitorController.Listener {
    private static final String PREFS = "edgenode_prefs";
    private static final String KEY_LANG = "lang";
    private static final String KEY_INTERVAL = "interval_idx";
    private static final String KEY_HIST = "debian_hist";
    private static final String KEY_SNIPPETS = "debian_snippets";
    private static final String KEY_LAST_UPDATE_MS = "last_update_check_ms";
    private static final String KEY_PENDING_TCQ_REQ_ID = "pending_tcq_req_id";
    private static final String KEY_PENDING_TCQ_REQ_SIG = "pending_tcq_req_sig";
    private static final String KEY_PENDING_DT_REQ_ID = "pending_dt_req_id";
    private static final String KEY_PENDING_DT_REQ_SIG = "pending_dt_req_sig";
    private static final long AUTO_UPDATE_INTERVAL_MS = 6L * 3600L * 1000L;
    private static final int MAX_HIST = 5;
    private static final int MAX_SNIPPETS = 8;

    private SharedPreferences prefs;
    private MonitorController controller;
    private ProvisioningEngine provisioning;
    private final ExecutorService deployExecutor = Executors.newSingleThreadExecutor();
    private ReleaseInfo latestRelease = null;
    private FrameLayout outerRoot;
    private LinearLayout mainShell;
    private LinearLayout topBar;
    private LinearLayout staleBanner;
    private TextView txtStaleMsg, btnStaleSync, btnStaleDiag;
    private TextView statusToastPill;
    private final Runnable hideToastRunnable = () -> {
        if (statusToastPill != null && statusToastPill.getVisibility() == View.VISIBLE) {
            Motion.hideToastPill(statusToastPill);
        }
    };
    private int lastTopInsetPx = 0;
    private boolean telemetryStale;
    private TextView txtHeaderTitle, txtHeaderSub, btnLang, btnInterval, btnRefresh;
    private OverviewView overviewView;
    private ServicesView servicesView;
    private ControlView controlView;
    private ServiceDetailView detailView;
    private final NotesAccess notesAccess = new NotesAccess();
    private final DebianTaskSummary.FileInspectTracker fileInspectTracker = new DebianTaskSummary.FileInspectTracker();
    private long detailSessionGen = 0;
    private long backupRequestSeq = 0;
    private DebianTaskSummary.BackupStatusInfo lastVerifiedBackup = DebianTaskSummary.BackupStatusInfo.UNVERIFIED;
    private DeployWizardView deployView;
    private BottomNavBar navBar;
    private View[] tabViews;
    private final boolean[] tabDirty = {true, true, true};
    private int currentTab = 0;
    private OnBackInvokedCallback backCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        I18n.set(I18n.Lang.fromCode(prefs.getString(KEY_LANG, "zh")));

        controller = new MonitorController(this);
        controller.setInitialIntervalIdx(prefs.getInt(KEY_INTERVAL, 1));
        provisioning = new ProvisioningEngine(this, controller.getRepository());
        setContentView(buildRootContainer());
        applyLightSystemBars();
        controlView.setAppVersion(AppUpdater.currentVersion(this));
        detailView.setPinnedSnippets(loadStringList(KEY_SNIPPETS));
        detailView.setCommandHistory(loadStringList(KEY_HIST));
        registerBackNavigation();
        ShizukuBridge.setListener((alive, granted) -> runOnUiIfAlive(() -> {
            controller.probePrivilege();
            runPreflightAsync(false);
        }));
        controller.probePrivilege();
        runPreflightAsync(true);
        maybeAutoCheckUpdate();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (topBar != null) DesignSystem.applyTopBarPadding(topBar, lastTopInsetPx);
        if (staleBanner != null) {
            int hPad = DesignSystem.dp(this, DesignSystem.pageMarginDp(this));
            int vPad = DesignSystem.dp(this, DesignSystem.SPACE_2);
            staleBanner.setPadding(hPad, vPad, hPad, vPad);
        }
        if (overviewView != null) overviewView.applyResponsiveLayout();
        if (servicesView != null) servicesView.applyResponsiveLayout();
        if (controlView != null) controlView.applyResponsiveLayout();
        if (detailView != null) detailView.applyResponsiveLayout();
        if (deployView != null) deployView.applyResponsiveLayout();
    }

    @Override
    protected void onResume() {
        super.onResume();
        controller.startPolling();
        if (detailView.isDebianOpen()) {
            refreshDebianTasksPanel();
            refreshNotesScopesPanel();
            refreshComputeFilesPanel();
        } else if (detailView.isObsidianOpen() && !telemetryStale && controller.getPrivilegeMode().hasRoot()) {
            refreshBackupStatusPanel(detailView.getBackupDestRoot());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        controller.stopPolling();
        detailSessionGen++;
        backupRequestSeq++;
        fileInspectTracker.onSessionBoundary();
        if (detailView.isDebianOpen()) {
            invalidateNotes();
            detailView.setFileInspection(null);
        }
        if (detailView.isObsidianOpen()) {
            lastVerifiedBackup = DebianTaskSummary.BackupStatusInfo.UNVERIFIED;
            detailView.clearBackupStatus(false, "");
            syncOverviewWorkflowContext();
        }
    }

    private volatile boolean activityDestroyed;

    private boolean isUiDead() {
        return activityDestroyed || isDestroyed() || isFinishing();
    }

    private void runOnUiIfAlive(Runnable action) {
        if (isUiDead()) return;
        runOnUiThread(() -> {
            if (!isUiDead()) action.run();
        });
    }

    private void submitDeployTask(Runnable task) {
        if (isUiDead() || deployExecutor.isShutdown()) return;
        try {
            deployExecutor.execute(task);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Activity destroyed between shutdown check and task submission
        }
    }

    @Override
    protected void onDestroy() {
        activityDestroyed = true;
        super.onDestroy();
        if (statusToastPill != null) {
            statusToastPill.removeCallbacks(hideToastRunnable);
        }
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        }
        ShizukuBridge.setListener(null);
        provisioning.cancel();
        deployExecutor.shutdownNow();
        controller.shutdown();
    }

    private View buildRootContainer() {
        outerRoot = new FrameLayout(this);
        outerRoot.setBackgroundColor(DesignSystem.BG);

        mainShell = DesignSystem.col(this);
        mainShell.setBackgroundColor(DesignSystem.BG);

        topBar = buildTopBar();
        FrameLayout contentHost = new FrameLayout(this);

        overviewView = new OverviewView(this, new OverviewView.Callbacks() {
            @Override
            public void onOpenService(String serviceId) {
                openServiceDetail(serviceId);
            }

            @Override
            public void onJumpServices() {
                navBar.setSelectedTab(1, true);
                switchTab(1);
            }

            @Override
            public void onFixUsb() {
                runActionWithFeedback("usb:reset", I18n.t("复位 USB 纯充电", "Reset USB Charge"));
            }
        });

        servicesView = new ServicesView(this, new ServicesView.Callbacks() {
            @Override
            public void onOpenService(String serviceId) {
                openServiceDetail(serviceId);
            }

            @Override
            public void onInlineAction(String actionKey, String label) {
                handleInlineServiceAction(actionKey, label);
            }
        });

        controlView = new ControlView(this, this::handleControlAction, this::setLanguage);
        tabViews = new View[]{overviewView, servicesView, controlView};

        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            contentHost.addView(tabViews[i], new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        navBar = new BottomNavBar(this, this::switchTab);
        mainShell.addView(DesignSystem.maxWidthContainer(this, topBar, DesignSystem.MAX_WIDTH_DASHBOARD_DP));
        mainShell.addView(DesignSystem.hairline(this, DesignSystem.SPACE_0));
        staleBanner = buildStaleBanner();
        mainShell.addView(DesignSystem.maxWidthContainer(this, staleBanner, DesignSystem.MAX_WIDTH_DASHBOARD_DP));

        statusToastPill = DesignSystem.toastPill(this, "",
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        statusToastPill.setVisibility(View.GONE);
        statusToastPill.setElevation(DesignSystem.dp(this, DesignSystem.SPACE_2));
        FrameLayout.LayoutParams tpLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tpLp.bottomMargin = DesignSystem.dp(this, DesignSystem.SPACE_4);
        tpLp.leftMargin = DesignSystem.dp(this, DesignSystem.SPACE_4);
        tpLp.rightMargin = DesignSystem.dp(this, DesignSystem.SPACE_4);
        contentHost.addView(statusToastPill, tpLp);

        mainShell.addView(contentHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mainShell.addView(navBar);

        detailView = new ServiceDetailView(this, notesAccess, new ServiceDetailView.Callbacks() {
            @Override
            public void onBack() {
                closeServiceDetail();
            }

            @Override
            public void onNavigateRoute(String route) {
                openServiceDetail(route);
            }

            @Override
            public void onRefreshNotesScopes() {
                refreshNotesScopesPanel();
            }

            @Override
            public void onRefreshComputeFiles() {
                refreshComputeFilesPanel();
            }

            @Override
            public void onRefreshBackupStatus(String destRoot) {
                refreshBackupStatusPanel(destRoot);
            }

            @Override
            public void onCopyPrepCommand(String label, String command) {
                copyActionText(label, command, I18n.t("已复制: ", "Copied: ") + label);
            }

            @Override
            public void onEntryAction(EntryAction action) {
                handleEntryAction(action);
            }

            @Override
            public void onRunCustomDebian(String command) {
                recordHistory(command);
                String safeLabel = PrivacyRedactor.redactText(command);
                detailView.showRunning("Debian: " + safeLabel);
                controller.executeDebianCustom(command, res -> detailView.showOutput(safeLabel, res.ok, res.message));
            }

            @Override
            public void onPinSnippet(String command) {
                pinSnippet(command);
            }

            @Override
            public void onRemoveSnippet(String command) {
                removeSnippet(command);
            }

            @Override
            public void onCopyOutput(String output) {
                copyRedactedToClipboard("Console Output", output, I18n.t("已复制脱敏输出内容", "Copied redacted output"));
            }

            @Override
            public void onAuthorizePrivilege() {
                requestShizukuOrApatch();
            }

            @Override
            public void onRefreshTranscodeQueue(int offset) {
                refreshTranscodePanel(offset);
            }

            @Override
            public void onSubmitTranscode(List<String> files, String codec, String bitrate, String scale, boolean allowSw) {
                String sig = TranscodeSummary.buildRequestSignature(files, codec, bitrate, scale, allowSw);
                String prevSig = prefs.getString(KEY_PENDING_TCQ_REQ_SIG, "");
                String idemp = prefs.getString(KEY_PENDING_TCQ_REQ_ID, "");
                if (idemp.isEmpty() || !sig.equals(prevSig)) {
                    idemp = "app_" + System.currentTimeMillis() + "_" + Integer.toHexString(sig.hashCode() & 0x7fffffff);
                    prefs.edit()
                            .putString(KEY_PENDING_TCQ_REQ_ID, idemp)
                            .putString(KEY_PENDING_TCQ_REQ_SIG, sig)
                            .apply();
                }
                final String reqId = idemp;
                detailView.showRunning(I18n.t("提交转码队列", "Submit Transcode") + " (" + reqId + ")");
                controller.submitTranscodeBatch(files, codec, bitrate, scale, allowSw, reqId, res -> {
                    boolean definiteReply = res.ok
                            || (res.message != null && (res.message.contains("ERR:") || res.message.contains("BATCH_ID=")));
                    if (definiteReply) {
                        prefs.edit().remove(KEY_PENDING_TCQ_REQ_ID).remove(KEY_PENDING_TCQ_REQ_SIG).apply();
                    }
                    detailView.showOutput(I18n.t("提交转码队列", "Submit Transcode"), res.ok, res.message);
                    refreshTranscodePanel(0);
                });
            }

            @Override
            public void onCancelTranscodeJob(String jobId) {
                detailView.showRunning(I18n.t("取消任务 ", "Cancel ") + jobId);
                controller.cancelTranscodeJob(jobId, res -> {
                    detailView.showOutput(I18n.t("取消任务", "Cancel"), res.ok, res.message);
                    refreshTranscodePanel(0);
                });
            }

            @Override
            public void onRetryTranscodeJob(String jobId) {
                detailView.showRunning(I18n.t("重试任务 ", "Retry ") + jobId);
                controller.retryTranscodeJob(jobId, res -> {
                    detailView.showOutput(I18n.t("重试任务", "Retry"), res.ok, res.message);
                    refreshTranscodePanel(0);
                });
            }

            @Override
            public void onRefreshDebianTasks() {
                refreshDebianTasksPanel();
            }

            @Override
            public void onSubmitDebianTask(String template, String srcRoot, String filesCsv, String argsJson, boolean scanMd) {
                boolean isNotes = NotesAccess.isNotes(template);
                if (isNotes && !notesAccess.canUse()) return;
                long generation = notesAccess.generation();
                String sig = notesAccess.pendingSignature(template,
                        DebianTaskSummary.buildRequestSignature(template, srcRoot, filesCsv, argsJson, scanMd));
                String prevSig = prefs.getString(KEY_PENDING_DT_REQ_SIG, "");
                String idemp = prefs.getString(KEY_PENDING_DT_REQ_ID, "");
                if (idemp.isEmpty() || !sig.equals(prevSig)) {
                    idemp = "dt_" + template + "_" + System.currentTimeMillis() + "_" + Integer.toHexString(sig.hashCode() & 0x7fffffff);
                    prefs.edit()
                            .putString(KEY_PENDING_DT_REQ_ID, idemp)
                            .putString(KEY_PENDING_DT_REQ_SIG, sig)
                            .apply();
                }
                final String reqId = idemp;
                String runningLabel = I18n.t("提交 Debian 模板: ", "Submit Debian: ") + template + " (" + reqId + ")";
                if (isNotes) detailView.showNotesRunning(runningLabel);
                else detailView.showRunning(runningLabel);
                controller.submitDebianTask(template, srcRoot, filesCsv, argsJson, scanMd, reqId, res -> {
                    boolean definiteReply = res.ok
                            || (res.message != null && (res.message.contains("ERR:") || res.message.contains("TASK_ID=")));
                    if (definiteReply && reqId.equals(prefs.getString(KEY_PENDING_DT_REQ_ID, ""))) {
                        prefs.edit().remove(KEY_PENDING_DT_REQ_ID).remove(KEY_PENDING_DT_REQ_SIG).apply();
                    }
                    if (!detailView.isDebianOpen()) return;
                    if (isNotes && (!notesAccess.isCurrent(generation) || !notesAccess.canUse())) return;
                    if (isNotes) detailView.showNotesOutput(template, res.ok, res.message);
                    else detailView.showOutput(template, res.ok, res.message);
                    refreshDebianTasksPanel();
                });
            }

            @Override
            public void onCancelDebianTask(String taskId) {
                detailView.showRunning(I18n.t("取消 Debian 任务 ", "Cancel ") + taskId);
                controller.cancelDebianTask(taskId, res -> {
                    if (!detailView.isDebianOpen()) return;
                    detailView.showOutput(I18n.t("取消任务", "Cancel"), res.ok, res.message);
                    refreshDebianTasksPanel();
                });
            }

            @Override
            public void onRetryDebianTask(String taskId) {
                boolean isNotes = detailView.isNotesTask(taskId);
                if (isNotes && !notesAccess.canUse()) return;
                long generation = notesAccess.generation();
                String runningLabel = I18n.t("重试 Debian 任务 ", "Retry ") + taskId;
                if (isNotes) detailView.showNotesRunning(runningLabel);
                else detailView.showRunning(runningLabel);
                controller.retryDebianTask(taskId, res -> {
                    if (!detailView.isDebianOpen()) return;
                    if (isNotes && (!notesAccess.isCurrent(generation) || !notesAccess.canUse())) return;
                    if (isNotes) detailView.showNotesOutput(I18n.t("重试任务", "Retry"), res.ok, res.message);
                    else detailView.showOutput(I18n.t("重试任务", "Retry"), res.ok, res.message);
                    refreshDebianTasksPanel();
                });
            }

            @Override
            public void onPreviewDebianTaskResult(DebianTaskSummary.TaskItem task) {
                if (!notesAccess.permits(task)) return;
                boolean notes = NotesAccess.isNotes(task.template);
                long generation = notesAccess.generation();
                String runningLabel = I18n.t("读取产物 ", "Preview ") + task.taskId;
                if (notes) detailView.showNotesRunning(runningLabel);
                else detailView.showRunning(runningLabel);
                controller.fetchDebianTaskResult(task.taskId, "", res -> {
                    if (!detailView.isDebianOpen()) return;
                    if (notes && (!notesAccess.isCurrent(generation) || !notesAccess.permits(task))) return;
                    String label = I18n.t("产物预览 ", "Output ") + task.taskId;
                    String body = res.ok ? DebianTaskSummary.formatStructuredPreview(res.message) : res.message;
                    if (notes) detailView.showNotesOutput(label, res.ok, body);
                    else detailView.showOutput(label, res.ok, body);
                });
            }

            @Override
            public void onInspectNotesScope(String rootId, String relSubdir) {
                if (notesAccess.isClearing()) return;
                detailView.showNotesRunning(I18n.t("检查笔记范围", "Inspect Scope"));
                long generation = notesAccess.generation();
                controller.inspectNotesScope(rootId, relSubdir, res -> {
                    if (!detailView.isDebianOpen() || !notesAccess.isCurrent(generation)) return;
                    if (res.ok) {
                        detailView.setScopeInspection(DebianTaskSummary.parseScopeInspection(res.message));
                    }
                    detailView.showNotesOutput(I18n.t("范围预检", "Scope Inspection"), res.ok, res.message);
                });
            }

            @Override
            public void onSelectComputeFile(String fileName) {
                fileInspectTracker.selectFile(fileName);
            }

            @Override
            public void onInspectComputeFile(String rootDir, String fileName) {
                long sessionGen = fileInspectTracker.sessionGen();
                long reqSeq = fileInspectTracker.beginInspect(fileName);
                detailView.setFileInspection(null);
                detailView.showRunning(I18n.t("探测文件结构: ", "Inspect File: ") + fileName);
                controller.inspectComputeFile(rootDir, fileName, res -> {
                    if (isUiDead() || !detailView.isDebianOpen() || !detailView.isCurrentComputeFile(fileName)) {
                        return;
                    }
                    if (!fileInspectTracker.acceptResult(sessionGen, reqSeq, fileName, res.ok, res.message)) {
                        return;
                    }
                    boolean effectiveOk = res.ok && fileInspectTracker.current() != null;
                    detailView.setFileInspection(fileInspectTracker.current());
                    detailView.showOutput(I18n.t("文件探测 ", "File Schema ") + fileName, effectiveOk, res.message);
                });
            }

            @Override
            public void onRunBackupAction(String action, String srcPath, String destRoot, String snapshot, String targetDir) {
                if (telemetryStale || !controller.getPrivilegeMode().hasRoot() || !detailView.isObsidianOpen()) return;
                long sessionGen = detailSessionGen;
                String safeDest = (destRoot == null || destRoot.isEmpty()) ? "/sdcard/Workstation/backups/local" : destRoot;
                detailView.showRunning(I18n.t("本地备份: ", "Backup: ") + action);
                controller.runBackupAction(action, srcPath, safeDest, snapshot, targetDir, res -> {
                    if (isUiDead() || sessionGen != detailSessionGen || !detailView.isObsidianOpen()) return;
                    detailView.showOutput(I18n.t("备份 ", "Backup ") + action, res.ok, res.message);
                    refreshBackupStatusPanel(safeDest);
                });
            }
        });
        detailView.setVisibility(View.GONE);

        deployView = new DeployWizardView(this, new DeployWizardView.Callbacks() {
            @Override
            public void onBack() {
                closeDeployWizard();
            }

            @Override
            public void onRunPreflight() {
                runPreflightAsync(false);
            }

            @Override
            public void onStartDeploy(DeployOptions options) {
                startDeployAsync(options);
            }

            @Override
            public void onCancelDeploy() {
                provisioning.cancel();
            }

            @Override
            public void onCleanUninstall() {
                runCleanUninstallAsync();
            }

            @Override
            public void onPasteSshKey(EditText target) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(MainActivity.this);
                    if (clip != null) target.setText(clip.toString().trim());
                }
            }

            @Override
            public void onCopyLogs(String logs) {
                copyRedactedToClipboard("EdgeNode Deploy Log", logs, I18n.t("已复制脱敏部署日志", "Redacted deploy log copied"));
            }

            @Override
            public void onAuthorizePrivilege() {
                requestShizukuOrApatch();
            }
        });
        deployView.setVisibility(View.GONE);

        outerRoot.addView(mainShell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        outerRoot.addView(detailView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        outerRoot.addView(deployView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        outerRoot.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getInsets(WindowInsets.Type.systemBars()).top;
            int bottom = insets.getInsets(WindowInsets.Type.systemBars()).bottom;
            lastTopInsetPx = top;
            DesignSystem.applyTopBarPadding(topBar, top);
            navBar.setPadding(0, 0, 0, bottom);
            detailView.applySystemTopInset(top);
            detailView.setPadding(0, 0, 0, bottom);
            deployView.applySystemTopInset(top);
            deployView.setPadding(0, 0, 0, bottom);
            return insets;
        });

        applyHeaderLanguage();
        return outerRoot;
    }

    private LinearLayout buildTopBar() {
        LinearLayout bar = DesignSystem.row(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        DesignSystem.applyTopBarPadding(bar, 0);

        LinearLayout left = DesignSystem.col(this);
        txtHeaderTitle = DesignSystem.tv(this, "",
                DesignSystem.TYPE_H1, DesignSystem.LH_H1, DesignSystem.TEXT_PRIMARY, true);
        txtHeaderTitle.setSingleLine(true);
        txtHeaderTitle.setEllipsize(TextUtils.TruncateAt.END);
        txtHeaderSub = DesignSystem.tv(this, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        txtHeaderSub.setFontFeatureSettings("tnum");
        txtHeaderSub.setSingleLine(true);
        txtHeaderSub.setEllipsize(TextUtils.TruncateAt.END);
        left.addView(txtHeaderTitle);
        left.addView(txtHeaderSub);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = DesignSystem.dp(this, DesignSystem.SPACE_2);
        bar.addView(left, lLp);

        btnLang = DesignSystem.chip(this, "", DesignSystem.TEXT_SECONDARY, DesignSystem.SURFACE, DesignSystem.HAIRLINE);
        btnLang.setOnClickListener(v -> setLanguage(I18n.isZh() ? I18n.Lang.EN : I18n.Lang.ZH));
        addTopChip(bar, btnLang, DesignSystem.SPACE_2);

        btnInterval = DesignSystem.chip(this, controller.currentIntervalLabel(), DesignSystem.TEXT_SECONDARY, DesignSystem.SURFACE, DesignSystem.HAIRLINE);
        btnInterval.setOnClickListener(v -> {
            btnInterval.setText(controller.cycleInterval());
            prefs.edit().putInt(KEY_INTERVAL, controller.getIntervalIdx()).apply();
        });
        addTopChip(bar, btnInterval, DesignSystem.SPACE_2);

        btnRefresh = DesignSystem.chip(this, "", DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnRefresh.setOnClickListener(v -> controller.refreshNow());
        addTopChip(bar, btnRefresh, DesignSystem.SPACE_0);
        return bar;
    }

    private void addTopChip(LinearLayout bar, TextView chip, int rightMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = DesignSystem.dp(this, rightMarginDp);
        bar.addView(chip, lp);
    }

    private void setLanguage(I18n.Lang lang) {
        if (I18n.get() == lang) return;
        I18n.set(lang);
        prefs.edit().putString(KEY_LANG, lang.code).apply();
        View visibleRoot = detailView.getVisibility() == View.VISIBLE ? detailView : mainShell;
        Motion.fadeSwap(visibleRoot, () -> {
            applyHeaderLanguage();
            navBar.applyLanguage();
            overviewView.applyLanguage();
            servicesView.applyLanguage();
            controlView.applyLanguage();
            detailView.applyLanguage();
            deployView.applyLanguage();
            tabDirty[0] = tabDirty[1] = tabDirty[2] = true;
            TelemetrySnapshot snap = controller.getLastSnapshot();
            if (snap != null) {
                renderHeaderSub(snap);
                renderActiveSurface(snap);
            }
        });
    }

    private void applyHeaderLanguage() {
        txtHeaderTitle.setText(I18n.t("EdgeNode 控制台", "EdgeNode Console"));
        btnLang.setText(I18n.isZh() ? "EN" : "中文");
        btnLang.setContentDescription(I18n.t("切换语言", "Switch language"));
        btnInterval.setText(controller.currentIntervalLabel());
        btnInterval.setContentDescription(I18n.t("切换刷新间隔", "Cycle refresh interval"));
        btnRefresh.setText(I18n.t("同步", "Sync"));
        btnRefresh.setContentDescription(I18n.t("立即刷新遥测", "Refresh telemetry now"));
        if (controller.getLastSnapshot() == null) {
            txtHeaderSub.setText(I18n.t("正在连接本地遥测...", "Connecting local bridge..."));
        }
        if (txtStaleMsg != null) {
            txtStaleMsg.setText(I18n.t("遥测桥接暂不可达", "Telemetry bridge offline"));
            btnStaleSync.setText(I18n.t("重连", "Retry"));
            btnStaleDiag.setText(I18n.t("只读诊断", "RO Diag"));
        }
    }

    private LinearLayout buildStaleBanner() {
        LinearLayout bar = DesignSystem.row(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(DesignSystem.ERR_TINT);
        int hPad = DesignSystem.dp(this, DesignSystem.pageMarginDp(this));
        int vPad = DesignSystem.dp(this, DesignSystem.SPACE_2);
        bar.setPadding(hPad, vPad, hPad, vPad);
        bar.setVisibility(View.GONE);

        txtStaleMsg = DesignSystem.tv(this, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ERR, true);
        bar.addView(txtStaleMsg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnStaleSync = DesignSystem.chip(this, "",
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnStaleSync.setOnClickListener(v -> controller.refreshNow());
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = DesignSystem.dp(this, DesignSystem.SPACE_2);
        bar.addView(btnStaleSync, sLp);

        btnStaleDiag = DesignSystem.chip(this, "",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnStaleDiag.setOnClickListener(v -> {
            navBar.setSelectedTab(1, true);
            switchTab(1);
            handleInlineServiceAction("ui:watch-diag", I18n.t("只读巡检诊断", "Read-Only Watchdog Diag"));
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.leftMargin = DesignSystem.dp(this, DesignSystem.SPACE_2);
        bar.addView(btnStaleDiag, dLp);
        return bar;
    }

    private void showInlineFeedback(String text, int textColor, int fill, int border) {
        if (statusToastPill == null) return;
        statusToastPill.removeCallbacks(hideToastRunnable);
        statusToastPill.setText(text);
        DesignSystem.styleToastPill(statusToastPill, textColor, fill, border);
        Motion.showToastPill(statusToastPill);
        statusToastPill.postDelayed(hideToastRunnable, 2600L);
    }

    private void runActionWithFeedback(String actionKey, String label) {
        showInlineFeedback(I18n.t("正在执行: ", "Running: ") + label,
                DesignSystem.ACCENT, DesignSystem.SURFACE_ELEVATED, DesignSystem.ACCENT_DEEP);
        controller.executeActionWithResult(actionKey, label, res -> {
            String prefix = res.ok ? I18n.t("已完成: ", "OK: ") : I18n.t("失败: ", "ERR: ");
            showInlineFeedback(prefix + label,
                    res.ok ? DesignSystem.OK : DesignSystem.ERR,
                    DesignSystem.SURFACE_ELEVATED,
                    res.ok ? DesignSystem.OK_BORDER : DesignSystem.ERR_BORDER);
        });
    }

    private void registerBackNavigation() {
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = () -> {
                if (deployView.getVisibility() == View.VISIBLE) {
                    closeDeployWizard();
                } else if (detailView.getVisibility() == View.VISIBLE) {
                    closeServiceDetail();
                } else {
                    finish();
                }
            };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
    }

    private void switchTab(int index) {
        if (index == currentTab) return;
        boolean forward = index > currentTab;
        View out = tabViews[currentTab];
        View in = tabViews[index];
        currentTab = index;

        TelemetrySnapshot snap = controller.getLastSnapshot();
        if (snap != null && tabDirty[index]) {
            renderTab(index, snap);
            tabDirty[index] = false;
        }
        Motion.switchTab(out, in, forward);
    }

    private void openServiceDetail(String serviceIdOrRoute) {
        DetailSectionPlanner.Route route = DetailSectionPlanner.parseRoute(serviceIdOrRoute);
        String serviceId = route.serviceId;
        if (serviceId.isEmpty()) return;
        boolean alreadyOpen = detailView.getVisibility() == View.VISIBLE;
        boolean leavingDebian = detailView.isDebianOpen() && !"debian".equals(serviceId);
        boolean leavingObsidian = detailView.isObsidianOpen() && !"obsidian".equals(serviceId);

        detailSessionGen++;
        backupRequestSeq++;
        fileInspectTracker.onSessionBoundary();
        if (leavingDebian) {
            invalidateNotes();
            detailView.setFileInspection(null);
        }
        if (leavingObsidian) {
            lastVerifiedBackup = DebianTaskSummary.BackupStatusInfo.UNVERIFIED;
            detailView.clearBackupStatus(false, "");
            syncOverviewWorkflowContext();
        }
        detailView.open(serviceId, route.sectionId, controller.getLastSnapshot(),
                telemetryStale ? PrivilegeMode.NONE : controller.getPrivilegeMode());
        if (!alreadyOpen) {
            Motion.pushDetail(mainShell, detailView);
        }
        if ("debian".equals(serviceId)) {
            refreshDebianTasksPanel();
            refreshNotesScopesPanel();
            refreshComputeFilesPanel();
        } else if ("obsidian".equals(serviceId)) {
            refreshBackupStatusPanel(detailView.getBackupDestRoot());
        }
    }

    private void refreshNotesScopesPanel() {
        if (!detailView.isDebianOpen() || telemetryStale || !controller.getPrivilegeMode().hasRoot()) return;
        long sessionGen = detailSessionGen;
        controller.fetchNotesScopes(res -> {
            if (isUiDead() || sessionGen != detailSessionGen || !detailView.isDebianOpen()) return;
            if (res.ok) {
                detailView.setNotesScopes(DebianTaskSummary.parseScopes(res.message));
            } else {
                detailView.markNotesScopesError(res.message);
            }
        });
    }

    private void refreshComputeFilesPanel() {
        if (!detailView.isDebianOpen() || telemetryStale || !controller.getPrivilegeMode().hasRoot()) return;
        long sessionGen = detailSessionGen;
        controller.fetchComputeFiles(DetailSectionPlanner.PATH_SAMPLES, res -> {
            if (isUiDead() || sessionGen != detailSessionGen || !detailView.isDebianOpen()) return;
            if (res.ok) {
                detailView.setComputeFiles(DebianTaskSummary.parseComputeFiles(res.message));
            } else {
                detailView.markComputeFilesError(res.message);
            }
        });
    }

    private void syncOverviewWorkflowContext() {
        if (overviewView != null) {
            overviewView.setWorkflowContext(notesAccess.probeState(), lastVerifiedBackup);
        }
    }

    private void refreshBackupStatusPanel(String destRoot) {
        String safeDest = (destRoot == null || destRoot.isEmpty()) ? "/sdcard/Workstation/backups/local" : destRoot;
        if (telemetryStale || !controller.getPrivilegeMode().hasRoot() || !detailView.isObsidianOpen()) {
            lastVerifiedBackup = DebianTaskSummary.BackupStatusInfo.UNVERIFIED;
            detailView.clearBackupStatus(false, "");
            syncOverviewWorkflowContext();
            return;
        }
        long sessionGen = detailSessionGen;
        long reqSeq = ++backupRequestSeq;
        detailView.clearBackupStatus(true, "");
        controller.runBackupAction("status", "", safeDest, "", "", res -> {
            if (isUiDead() || sessionGen != detailSessionGen || reqSeq != backupRequestSeq
                    || !detailView.isObsidianOpen() || telemetryStale || !controller.getPrivilegeMode().hasRoot()
                    || !safeDest.equals(detailView.getBackupDestRoot())) {
                return;
            }
            if (!res.ok) {
                lastVerifiedBackup = DebianTaskSummary.BackupStatusInfo.UNVERIFIED;
                detailView.clearBackupStatus(false, res.message);
                syncOverviewWorkflowContext();
                return;
            }
            DebianTaskSummary.BackupStatusInfo parsed = DebianTaskSummary.parseBackupStatus(res.message);
            if (!parsed.valid) {
                lastVerifiedBackup = DebianTaskSummary.BackupStatusInfo.UNVERIFIED;
                detailView.clearBackupStatus(false, I18n.t("备份状态返回异常", "Invalid backup status response"));
                syncOverviewWorkflowContext();
                return;
            }
            lastVerifiedBackup = parsed;
            detailView.setBackupStatus(parsed);
            syncOverviewWorkflowContext();
        });
    }

    private void refreshDebianTasksPanel() {
        if (notesAccess.isClearing()) return;
        long generation = notesAccess.generation();
        controller.fetchDebianTaskList(res -> {
            if (!detailView.isDebianOpen() || !notesAccess.isCurrent(generation)) return;
            notesAccess.updateList(res.ok ? res.message : "");
            if (!notesAccess.isCurrent(generation) || !notesAccess.canUse()) detailView.revokeNotes();
            syncOverviewWorkflowContext();
            if (res.ok) detailView.setDebianTasks(DebianTaskSummary.parseTaskList(res.message));
        });
    }

    private void invalidateNotes() {
        notesAccess.invalidate();
        detailView.revokeNotes();
        syncOverviewWorkflowContext();
    }

    private void confirmNotesClear(EntryAction action) {
        if (!notesAccess.canClear()) return;
        long generation = notesAccess.generation();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(I18n.t("清除全部私有笔记索引与查询？", "Clear all private notes indexes & queries?"))
                .setMessage(I18n.t(
                        "将清除所有范围的笔记索引、查询结果和本地预览，并取消未完成的笔记任务。源笔记和已导出的副本会保留。此操作无法撤销。",
                        "This clears indexes, search results and previews for all folders and cancels unfinished notes tasks. Your notes and exported copies are kept. This cannot be undone."))
                .setNegativeButton(I18n.t("取消", "Cancel"), null)
                .setPositiveButton(I18n.t("全部清除", "Clear all"), (dialog, which) -> {
                    if (notesAccess.isCurrent(generation)) clearNotes(action);
                }).show();
    }

    private void clearNotes(EntryAction action) {
        if (!notesAccess.beginClear()) return;
        String pending = prefs.getString(KEY_PENDING_DT_REQ_SIG, "");
        if (pending.startsWith("notes_index|") || pending.startsWith("notes_query|")) {
            prefs.edit().remove(KEY_PENDING_DT_REQ_ID).remove(KEY_PENDING_DT_REQ_SIG).apply();
        }
        detailView.revokeNotes();
        detailView.showRunning(action.label);
        controller.executeActionWithResult(action.target, action.label, res -> {
            boolean cleared = notesAccess.finishClear(res.ok, res.message);
            syncOverviewWorkflowContext();
            if (!detailView.isDebianOpen()) return;
            detailView.syncNotesState();
            String extra = (res.message == null || res.message.isEmpty()) ? "" : ("\n" + res.message);
            detailView.showOutput(action.label, cleared, cleared
                    ? I18n.t("已清除所有范围的私有笔记索引、查询结果与本地缓存（已保留导出的副本）。",
                            "Private notes indexes, query results, and local cache cleared across all scopes (exported copies kept).")
                    : I18n.t("清除未完成或未确认。请刷新任务列表并重试全部清除。",
                            "Cleanup incomplete or unconfirmed. Refresh tasks and retry clearing all.") + extra);
            refreshDebianTasksPanel();
        });
    }

    private void refreshTranscodePanel(int offset) {
        long sessionGen = detailSessionGen;
        controller.fetchTranscodeInputs(res -> {
            if (isUiDead() || sessionGen != detailSessionGen || !detailView.isMediaCodecOpen()) return;
            if (res.ok) {
                detailView.setTranscodeInputs(TranscodeSummary.parseInputs(res.message));
            } else {
                detailView.markTranscodeInputsError(res.message);
                detailView.showOutput(I18n.t("读取输入目录", "List Media Inputs"), false, res.message);
            }
        });
        controller.fetchTranscodeJobs(offset, 10, res -> {
            if (isUiDead() || sessionGen != detailSessionGen || !detailView.isMediaCodecOpen()) return;
            if (res.ok) {
                TranscodeSummary.JobPage page = TranscodeSummary.parseJobList(res.message);
                if (page.complete) {
                    detailView.setTranscodeJobPage(page);
                } else {
                    String msg = I18n.t("任务列表响应不完整，保留上次结果", "Incomplete job list response; keeping previous data");
                    detailView.markTranscodeJobsError(msg);
                    detailView.showOutput(I18n.t("读取转码队列", "Fetch Queue"), false, msg);
                }
            } else {
                detailView.markTranscodeJobsError(res.message);
                detailView.showOutput(I18n.t("读取转码队列", "Fetch Queue"), false, res.message);
            }
        });
    }

    private void closeServiceDetail() {
        detailSessionGen++;
        backupRequestSeq++;
        fileInspectTracker.onSessionBoundary();
        if (detailView.isDebianOpen()) {
            invalidateNotes();
            detailView.setFileInspection(null);
        }
        detailView.onClosed();
        syncOverviewWorkflowContext();
        TelemetrySnapshot snap = controller.getLastSnapshot();
        if (snap != null && tabDirty[currentTab]) {
            renderTab(currentTab, snap);
            tabDirty[currentTab] = false;
        }
        Motion.popDetail(mainShell, detailView);
    }

    private void handleInlineServiceAction(String key, String label) {
        if ("ui:watch-diag".equals(key)) {
            servicesView.showWatchDiag(label, true, I18n.t("正在执行离线只读巡检诊断...", "Running offline read-only watchdog diagnostics..."));
            controller.executeOfflineWatchdogDiag(res -> servicesView.showWatchDiag(label, res.ok, res.message));
        } else if (key.startsWith("app:")) {
            launchPackage(key.substring(4), label);
        } else if (key.startsWith("url:")) {
            openUrl(key.substring(4));
        } else if (key.startsWith("copy:")) {
            copyActionText(label, key.substring(5), I18n.t("已复制: ", "Copied: ") + label);
        } else if (key.startsWith("detail:")) {
            openServiceDetail(key.substring(7));
        } else {
            runActionWithFeedback(key, label);
        }
    }

    private void handleControlAction(String actionKey, String label) {
        if ("ui:copy-st-id".equals(actionKey)) {
            TelemetrySnapshot snap = controller.getLastSnapshot();
            if (snap == null || snap.syncthingId.isEmpty()) {
                Toast.makeText(this, I18n.t("尚未获取节点 ID", "Node ID unavailable"), Toast.LENGTH_SHORT).show();
                return;
            }
            confirmAndCopySensitive("Syncthing ID", snap.syncthingId, I18n.t("已复制 Syncthing 节点 ID", "Copied Syncthing Node ID"));
            return;
        }
        if ("ui:export-diag".equals(actionKey)) {
            String report = DiagnosticsFormatter.format(controller.getLastSnapshot());
            controlView.showDiagOutput(label, true, report);
            copyRedactedToClipboard("EdgeNode Diagnostics", report, I18n.t("诊断快照已复制到剪贴板", "Diagnostics copied to clipboard"));
            return;
        }
        if ("ui:copy-diag-out".equals(actionKey)) {
            copyRedactedToClipboard("Diagnostics Output", label, I18n.t("已复制脱敏巡检结果", "Copied redacted inspection output"));
            return;
        }
        if ("ui:auth-shizuku".equals(actionKey) || "ui:open-apatch".equals(actionKey)) {
            requestShizukuOrApatch();
            return;
        }
        if ("ui:open-deploy".equals(actionKey)) {
            openDeployWizard();
            return;
        }
        if ("ui:check-update".equals(actionKey)) {
            checkUpdateAsync(false);
            return;
        }
        if ("ui:install-update".equals(actionKey)) {
            downloadAndInstallUpdateAsync();
            return;
        }
        if ("ui:open-github".equals(actionKey)) {
            openUrl(latestRelease != null && latestRelease.updateAvailable
                    ? latestRelease.htmlUrl : ReleaseChecker.REPO_URL);
            return;
        }
        if (actionKey.startsWith("diag:")) {
            String realKey = actionKey.substring(5);
            controlView.showDiagRunning(label);
            controller.executeActionWithResult(realKey, label,
                    res -> controlView.showDiagOutput(label, res.ok, res.message));
            return;
        }
        runActionWithFeedback(actionKey, label);
    }

    private void handleEntryAction(EntryAction action) {
        switch (action.type) {
            case OPEN_APP -> launchPackage(action.target, action.label);
            case OPEN_URL -> openUrl(action.target);
            case COPY_TEXT -> copyActionText(action.label, action.target, I18n.t("已复制: ", "Copied: ") + action.label);
            case ROOT_ACTION -> {
                if ("deb:notes-clear".equals(action.target)) {
                    confirmNotesClear(action);
                    return;
                }
                detailView.showRunning(action.label);
                controller.executeActionWithResult(action.target, action.label,
                        res -> detailView.showOutput(action.label, res.ok, res.message));
            }
        }
    }

    private void launchPackage(String pkg, String label) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent == null) {
            Toast.makeText(this, I18n.t("未安装应用: ", "App not installed: ") + pkg, Toast.LENGTH_SHORT).show();
            return;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        controller.recordLocalLog(I18n.t("打开应用: ", "Launched: ") + label);
    }

    private void openUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            controller.recordLocalLog("Open URL: " + PrivacyRedactor.redactText(url));
        } catch (Exception ex) {
            Toast.makeText(this, I18n.t("无法打开链接: ", "Cannot open URL: ") + PrivacyRedactor.redactText(url), Toast.LENGTH_SHORT).show();
        }
    }

    private void applyLightSystemBars() {
        if (Build.VERSION.SDK_INT >= 30 && getWindow() != null) {
            View decor = getWindow().getDecorView();
            WindowInsetsController wic = decor.getWindowInsetsController();
            if (wic != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                wic.setSystemBarsAppearance(light, light);
            }
        }
    }

    private void copyActionText(String label, String text, String toastMsg) {
        if (text == null || text.trim().isEmpty() || "(none)".equals(text.trim())) {
            Toast.makeText(this, I18n.t("当前内容不可用", "Value unavailable"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (PrivacyRedactor.containsSensitiveInfo(text)) {
            confirmAndCopySensitive(label, text, toastMsg);
        } else {
            copyToClipboard(label, text, toastMsg, false);
        }
    }

    private void copyRedactedToClipboard(String label, String text, String toastMsg) {
        copyToClipboard(label, PrivacyRedactor.redactClipboard(text), toastMsg, false);
    }

    private void confirmAndCopySensitive(String label, String text, String toastMsg) {
        if (isUiDead()) return;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(I18n.t("确认复制连接或配对信息？", "Copy connection or pairing info?"))
                .setMessage(I18n.t(
                        "该操作将把本机真实内网地址或节点配对 ID 写入系统剪贴板（标记为敏感内容），仅用于当前可信设备连接。",
                        "This copies your real mesh address or pairing ID to the clipboard (marked sensitive) for connecting a trusted device."))
                .setNegativeButton(I18n.t("取消", "Cancel"), null)
                .setPositiveButton(I18n.t("确认复制", "Copy"), (d, w) -> copyToClipboard(label, text, toastMsg, true))
                .show();
    }

    private void copyToClipboard(String label, String text, String toastMsg, boolean sensitive) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            ClipData clip = ClipData.newPlainText(label, text == null ? "" : text);
            if (sensitive && Build.VERSION.SDK_INT >= 33) {
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
            controller.recordLocalLog(PrivacyRedactor.redactText(toastMsg));
            Toast.makeText(this, PrivacyRedactor.redactText(toastMsg), Toast.LENGTH_SHORT).show();
        }
    }

    private List<String> loadStringList(String key) {
        String raw = prefs.getString(key, "");
        List<String> list = new ArrayList<>();
        boolean purged = false;
        if (!raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                if (PrivacyRedactor.containsSensitiveInfo(trimmed)) {
                    purged = true;
                    continue;
                }
                list.add(trimmed);
            }
        }
        if (purged) {
            prefs.edit().putString(key, String.join("\n", list)).apply();
        }
        return list;
    }

    private void recordHistory(String cmd) {
        if (cmd == null || cmd.trim().isEmpty() || PrivacyRedactor.containsSensitiveInfo(cmd)) {
            return;
        }
        List<String> hist = loadStringList(KEY_HIST);
        hist.remove(cmd);
        hist.add(0, cmd);
        while (hist.size() > MAX_HIST) hist.remove(hist.size() - 1);
        prefs.edit().putString(KEY_HIST, String.join("\n", hist)).apply();
        detailView.setCommandHistory(hist);
    }

    private void pinSnippet(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) return;
        if (PrivacyRedactor.containsSensitiveInfo(cmd)) {
            Toast.makeText(this, I18n.t("含敏感地址、密钥或节点 ID 的命令不可持久化收藏",
                    "Sensitive commands cannot be pinned to disk"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> list = loadStringList(KEY_SNIPPETS);
        list.remove(cmd);
        list.add(0, cmd);
        while (list.size() > MAX_SNIPPETS) list.remove(list.size() - 1);
        prefs.edit().putString(KEY_SNIPPETS, String.join("\n", list)).apply();
        detailView.setPinnedSnippets(list);
        Toast.makeText(this, I18n.t("已收藏片段: ", "Pinned snippet: ") + PrivacyRedactor.redactText(cmd), Toast.LENGTH_SHORT).show();
    }

    private void removeSnippet(String cmd) {
        List<String> list = loadStringList(KEY_SNIPPETS);
        if (list.remove(cmd)) {
            prefs.edit().putString(KEY_SNIPPETS, String.join("\n", list)).apply();
            detailView.setPinnedSnippets(list);
            Toast.makeText(this, I18n.t("已移除收藏: ", "Removed snippet: ") + PrivacyRedactor.redactText(cmd), Toast.LENGTH_SHORT).show();
        }
    }

    private void requestShizukuOrApatch() {
        if (ShizukuBridge.isBinderAlive() && !ShizukuBridge.isPermissionGranted()) {
            if (ShizukuBridge.requestPermission(1001)) return;
        }
        if (getPackageManager().getLaunchIntentForPackage("me.bmax.apatch") != null) {
            launchPackage("me.bmax.apatch", "APatch");
        } else if (getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api") != null) {
            launchPackage("moe.shizuku.privileged.api", "Shizuku");
        } else {
            Toast.makeText(this, I18n.t("请安装并启动 Shizuku 或 APatch / Magisk", "Install & start Shizuku or APatch/Magisk"), Toast.LENGTH_SHORT).show();
        }
    }

    private void maybeAutoCheckUpdate() {
        long last = prefs.getLong(KEY_LAST_UPDATE_MS, 0L);
        if (System.currentTimeMillis() - last >= AUTO_UPDATE_INTERVAL_MS) {
            checkUpdateAsync(true);
        }
    }

    private void checkUpdateAsync(boolean silent) {
        if (!silent) controlView.setUpdateChecking();
        submitDeployTask(() -> {
            try {
                ReleaseInfo info = AppUpdater.checkLatest(MainActivity.this);
                prefs.edit().putLong(KEY_LAST_UPDATE_MS, System.currentTimeMillis()).apply();
                runOnUiIfAlive(() -> {
                    latestRelease = info;
                    controlView.setUpdateResult(info, null);
                    if (info.updateAvailable) {
                        controller.recordLocalLog(I18n.t("发现新版本: ", "Update available: ") + info.tagName);
                        if (!silent) {
                            Toast.makeText(MainActivity.this,
                                    I18n.t("发现新版本 " + info.tagName + "，可点击下载安装",
                                            "New release " + info.tagName + " available"),
                                    Toast.LENGTH_SHORT).show();
                        }
                    } else if (!silent) {
                        Toast.makeText(MainActivity.this,
                                I18n.t("当前已是最新版本", "Already up to date"), Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception ex) {
                if (!silent) {
                    String err = ex.getMessage() != null ? ex.getMessage() : "Network error";
                    runOnUiIfAlive(() -> controlView.setUpdateResult(null, err));
                }
            }
        });
    }

    private void downloadAndInstallUpdateAsync() {
        ReleaseInfo target = latestRelease;
        if (target == null || target.apkUrl.isEmpty()) {
            openUrl(ReleaseChecker.RELEASES_PAGE);
            return;
        }
        controlView.setUpdateProgress(0);
        submitDeployTask(() -> {
            try {
                AppUpdater.downloadAndVerify(MainActivity.this, target,
                        pct -> runOnUiIfAlive(() -> controlView.setUpdateProgress(pct)));
                runOnUiIfAlive(() -> {
                    controlView.setUpdateResult(target, null);
                    controller.recordLocalLog(I18n.t("更新包校验通过，拉起安装: ", "Verified APK; installing: ") + target.tagName);
                    AppUpdater.launchInstaller(MainActivity.this);
                });
            } catch (Exception ex) {
                String err = ex.getMessage() != null ? ex.getMessage() : "Download failed";
                runOnUiIfAlive(() -> {
                    controlView.setUpdateResult(null, err);
                    Toast.makeText(MainActivity.this, err, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void openDeployWizard() {
        runPreflightAsync(false);
        Motion.pushDetail(mainShell, deployView);
    }

    private void closeDeployWizard() {
        TelemetrySnapshot snap = controller.getLastSnapshot();
        if (snap != null && tabDirty[currentTab]) {
            renderTab(currentTab, snap);
            tabDirty[currentTab] = false;
        }
        Motion.popDetail(mainShell, deployView);
        controller.refreshNow();
    }

    private void runPreflightAsync(boolean autoOpenIfFresh) {
        submitDeployTask(() -> {
            PreflightReport report = provisioning.runPreflight();
            runOnUiIfAlive(() -> {
                deployView.renderPreflight(report);
                controller.refreshNow();
                if (autoOpenIfFresh && report.privilegeMode.hasShell() && report.stackMode == StackMode.NONE && controller.getLastSnapshot() == null) {
                    Motion.pushDetail(mainShell, deployView);
                }
            });
        });
    }

    private void startDeployAsync(DeployOptions options) {
        deployView.setRunning(true);
        submitDeployTask(() -> provisioning.deployAll(options, new ProvisioningEngine.Listener() {
            @Override
            public void onStep(StepId id, StepStatus status, int overallPct, String detail) {
                runOnUiIfAlive(() -> deployView.updateStep(id, status, overallPct, detail));
            }

            @Override
            public void onLog(String line) {
                runOnUiIfAlive(() -> deployView.appendLog(line));
            }

            @Override
            public void onComplete(boolean success, String summary) {
                runOnUiIfAlive(() -> {
                    deployView.setRunning(false);
                    deployView.appendLog((success ? "[OK] " : "[ERR] ") + summary);
                    Toast.makeText(MainActivity.this, summary, Toast.LENGTH_LONG).show();
                    runPreflightAsync(false);
                    controller.refreshNow();
                });
            }
        }));
    }

    private void runCleanUninstallAsync() {
        deployView.setRunning(true);
        deployView.clearLogs();
        submitDeployTask(() -> {
            boolean ok = provisioning.uninstallClean(new ProvisioningEngine.Listener() {
                @Override
                public void onStep(StepId id, StepStatus status, int overallPct, String detail) {}

                @Override
                public void onLog(String line) {
                    runOnUiIfAlive(() -> deployView.appendLog(line));
                }

                @Override
                public void onComplete(boolean success, String summary) {}
            });
            runOnUiIfAlive(() -> {
                deployView.setRunning(false);
                Toast.makeText(MainActivity.this,
                        ok ? I18n.t("已安全卸载 EdgeNode 通用栈", "EdgeNode stack cleanly uninstalled")
                                : I18n.t("卸载遇到错误，请查看日志", "Uninstall failed; check log"),
                        Toast.LENGTH_SHORT).show();
                runPreflightAsync(false);
                controller.refreshNow();
            });
        });
    }

    private void renderHeaderSub(TelemetrySnapshot s) {
        long totalMin = Math.max(0L, s.uptimeSec / 60L);
        long hrs = totalMin / 60L;
        long mins = totalMin % 60L;
        String upText = hrs > 0
                ? String.format(Locale.US, "%dh %dm", hrs, mins)
                : String.format(Locale.US, "%dm", mins);
        txtHeaderSub.setText(I18n.t("运行 ", "Up ") + upText + " · " + I18n.formatTime(s.timestampMs));
    }

    private void renderActiveSurface(TelemetrySnapshot s) {
        if (detailView.getVisibility() == View.VISIBLE) {
            detailView.updateSnapshot(s);
        } else {
            renderTab(currentTab, s);
            tabDirty[currentTab] = false;
        }
    }

    private void renderTab(int idx, TelemetrySnapshot s) {
        if (idx == 0) overviewView.render(s);
        else if (idx == 1) servicesView.render(s);
        else controlView.render(s);
    }

    @Override
    public void onSnapshot(TelemetrySnapshot snapshot) {
        renderHeaderSub(snapshot);
        if (telemetryStale) {
            telemetryStale = false;
            if (staleBanner != null) staleBanner.setVisibility(View.GONE);
            onPrivilegeState(controller.getPrivilegeMode(), ShizukuBridge.isBinderAlive());
            servicesView.setAlpha(1f);
            detailView.setAlpha(1f);
        }
        updateNavBadges(snapshot);
        overviewView.pushThermalSample(snapshot);
        tabDirty[0] = tabDirty[1] = tabDirty[2] = true;
        renderActiveSurface(snapshot);
    }

    private void updateNavBadges(TelemetrySnapshot s) {
        if (navBar == null || s == null) return;
        int badgeColor = 0;
        for (ServiceItem item : ServiceCatalogMapper.map(s)) {
            if (item.state == ServiceItem.State.ALERT || item.state == ServiceItem.State.STOPPED) {
                badgeColor = DesignSystem.ERR;
                break;
            }
        }
        if (badgeColor == 0 && s.metrics != null && s.metrics.watchdog != null) {
            WatchdogStatus w = s.metrics.watchdog;
            if (w.capable && (!w.daemonAlive || !w.enabled)) {
                badgeColor = DesignSystem.WARN;
            }
        }
        if (badgeColor == 0 && s.metrics != null && s.metrics.transcode != null) {
            TranscodeSummary tc = s.metrics.transcode;
            if (tc.capable) {
                if (tc.failed > 0 || tc.interrupted > 0 || tc.waiting > 0) badgeColor = DesignSystem.WARN;
                else if (tc.running > 0 || tc.queued > 0) badgeColor = DesignSystem.ACCENT;
            }
        }
        navBar.setServicesBadge(badgeColor);
    }

    @Override
    public void onError(String message) {
        telemetryStale = true;
        detailSessionGen++;
        backupRequestSeq++;
        fileInspectTracker.onSessionBoundary();
        detailView.setFileInspection(null);
        lastVerifiedBackup = DebianTaskSummary.BackupStatusInfo.UNVERIFIED;
        txtHeaderSub.setText(I18n.t("数据已过期 · 点同步刷新", "Stale · tap Sync"));
        if (staleBanner != null) staleBanner.setVisibility(View.VISIBLE);
        servicesView.setAlpha(0.65f);
        detailView.setAlpha(0.65f);
        servicesView.clearLiveSnapshot();
        controlView.clearLiveSnapshot();
        detailView.updateSnapshot(null);
        if (detailView.isObsidianOpen()) {
            detailView.clearBackupStatus(false, message);
        }
        // Preserve real privilege mode so Owner Root retains offline read-only watchdog diagnostics;
        // onPrivilegeState still forces write controls to PrivilegeMode.NONE while telemetryStale is true.
        onPrivilegeState(controller.getPrivilegeMode(), ShizukuBridge.isBinderAlive());
        syncOverviewWorkflowContext();
        overviewView.renderError(message);
    }

    @Override
    public void onPrivilegeState(PrivilegeMode mode, boolean shizukuAlive) {
        servicesView.setOfflineDiagRootAllowed(mode != null && mode.hasRoot());
        if (telemetryStale) mode = PrivilegeMode.NONE;
        if (mode == null || !mode.hasRoot()) {
            backupRequestSeq++;
            lastVerifiedBackup = DebianTaskSummary.BackupStatusInfo.UNVERIFIED;
            if (detailView.isObsidianOpen()) {
                detailView.clearBackupStatus(false, "");
            }
        }
        overviewView.setPrivilegeMode(mode);
        syncOverviewWorkflowContext();
        servicesView.setPrivilegeMode(mode);
        controlView.setPrivilegeMode(mode, shizukuAlive);
        detailView.setPrivilegeMode(mode);
    }

    @Override
    public void onLogUpdated(List<String> recentLogs) {
        if (controlView != null) controlView.renderLogs(recentLogs);
    }
}
