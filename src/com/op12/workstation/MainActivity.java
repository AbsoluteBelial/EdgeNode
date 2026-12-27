package com.op12.workstation;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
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
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.DeployOptions;
import com.op12.workstation.domain.BootstrapPlan.PreflightReport;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.BootstrapPlan.StepId;
import com.op12.workstation.domain.BootstrapPlan.StepStatus;
import com.op12.workstation.domain.DiagnosticsFormatter;
import com.op12.workstation.domain.ReleaseChecker;
import com.op12.workstation.domain.ReleaseChecker.ReleaseInfo;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.TelemetrySnapshot;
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
    private int lastTopInsetPx = 0;
    private TextView txtHeaderTitle, txtHeaderSub, btnLang, btnInterval, btnRefresh;
    private OverviewView overviewView;
    private ServicesView servicesView;
    private ControlView controlView;
    private ServiceDetailView detailView;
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
        controlView.setAppVersion(AppUpdater.currentVersion(this));
        detailView.setPinnedSnippets(loadStringList(KEY_SNIPPETS));
        detailView.setCommandHistory(loadStringList(KEY_HIST));
        registerBackNavigation();
        ShizukuBridge.setListener((alive, granted) -> runOnUiThread(() -> {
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
    }

    @Override
    protected void onPause() {
        super.onPause();
        controller.stopPolling();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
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
                controller.executeAction("usb:reset", I18n.t("复位 USB 纯充电", "Reset USB Charge"));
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
        mainShell.addView(contentHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mainShell.addView(navBar);

        detailView = new ServiceDetailView(this, new ServiceDetailView.Callbacks() {
            @Override
            public void onBack() {
                closeServiceDetail();
            }

            @Override
            public void onEntryAction(EntryAction action) {
                handleEntryAction(action);
            }

            @Override
            public void onRunCustomDebian(String command) {
                recordHistory(command);
                detailView.showRunning("Debian: " + command);
                controller.executeDebianCustom(command, res -> detailView.showOutput(command, res.ok, res.message));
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
                copyToClipboard("Console Output", output, I18n.t("已复制输出内容", "Copied output"));
            }

            @Override
            public void onAuthorizePrivilege() {
                requestShizukuOrApatch();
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
                copyToClipboard("EdgeNode Deploy Log", logs, I18n.t("已复制部署日志", "Deploy log copied"));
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

    private void openServiceDetail(String serviceId) {
        detailView.open(serviceId, controller.getLastSnapshot(), controller.getPrivilegeMode());
        Motion.pushDetail(mainShell, detailView);
    }

    private void closeServiceDetail() {
        TelemetrySnapshot snap = controller.getLastSnapshot();
        if (snap != null && tabDirty[currentTab]) {
            renderTab(currentTab, snap);
            tabDirty[currentTab] = false;
        }
        Motion.popDetail(mainShell, detailView);
    }

    private void handleInlineServiceAction(String key, String label) {
        if (key.startsWith("app:")) {
            launchPackage(key.substring(4), label);
        } else if (key.startsWith("url:")) {
            openUrl(key.substring(4));
        } else if (key.startsWith("copy:")) {
            copyToClipboard(label, key.substring(5), I18n.t("已复制: ", "Copied: ") + label);
        } else if (key.startsWith("detail:")) {
            openServiceDetail(key.substring(7));
        } else {
            controller.executeAction(key, label);
        }
    }

    private void handleControlAction(String actionKey, String label) {
        if ("ui:copy-st-id".equals(actionKey)) {
            TelemetrySnapshot snap = controller.getLastSnapshot();
            if (snap == null || snap.syncthingId.isEmpty()) {
                Toast.makeText(this, I18n.t("尚未获取节点 ID", "Node ID unavailable"), Toast.LENGTH_SHORT).show();
                return;
            }
            copyToClipboard("Syncthing ID", snap.syncthingId, I18n.t("已复制 Syncthing 节点 ID", "Copied Syncthing Node ID"));
            return;
        }
        if ("ui:export-diag".equals(actionKey)) {
            String report = DiagnosticsFormatter.format(controller.getLastSnapshot());
            controlView.showDiagOutput(label, true, report);
            copyToClipboard("EdgeNode Diagnostics", report, I18n.t("诊断快照已复制到剪贴板", "Diagnostics copied to clipboard"));
            return;
        }
        if ("ui:copy-diag-out".equals(actionKey)) {
            copyToClipboard("Diagnostics Output", label, I18n.t("已复制巡检结果", "Copied inspection output"));
            return;
        }
        if ("ui:auth-shizuku".equals(actionKey)) {
            requestShizukuOrApatch();
            return;
        }
        if ("ui:open-apatch".equals(actionKey)) {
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
        controller.executeAction(actionKey, label);
    }

    private void handleEntryAction(EntryAction action) {
        switch (action.type) {
            case OPEN_APP -> launchPackage(action.target, action.label);
            case OPEN_URL -> openUrl(action.target);
            case COPY_TEXT -> copyToClipboard(action.label, action.target, I18n.t("已复制: ", "Copied: ") + action.label);
            case ROOT_ACTION -> {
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
            controller.recordLocalLog("Open URL: " + url);
        } catch (Exception ex) {
            Toast.makeText(this, I18n.t("无法打开链接: ", "Cannot open URL: ") + url, Toast.LENGTH_SHORT).show();
        }
    }

    private void copyToClipboard(String label, String text, String toastMsg) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            controller.recordLocalLog(toastMsg);
            Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show();
        }
    }

    private List<String> loadStringList(String key) {
        String raw = prefs.getString(key, "");
        List<String> list = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                if (!line.trim().isEmpty()) list.add(line.trim());
            }
        }
        return list;
    }

    private void recordHistory(String cmd) {
        List<String> hist = loadStringList(KEY_HIST);
        hist.remove(cmd);
        hist.add(0, cmd);
        while (hist.size() > MAX_HIST) hist.remove(hist.size() - 1);
        prefs.edit().putString(KEY_HIST, String.join("\n", hist)).apply();
        detailView.setCommandHistory(hist);
    }

    private void pinSnippet(String cmd) {
        List<String> list = loadStringList(KEY_SNIPPETS);
        list.remove(cmd);
        list.add(0, cmd);
        while (list.size() > MAX_SNIPPETS) list.remove(list.size() - 1);
        prefs.edit().putString(KEY_SNIPPETS, String.join("\n", list)).apply();
        detailView.setPinnedSnippets(list);
        Toast.makeText(this, I18n.t("已收藏片段: ", "Pinned snippet: ") + cmd, Toast.LENGTH_SHORT).show();
    }

    private void removeSnippet(String cmd) {
        List<String> list = loadStringList(KEY_SNIPPETS);
        if (list.remove(cmd)) {
            prefs.edit().putString(KEY_SNIPPETS, String.join("\n", list)).apply();
            detailView.setPinnedSnippets(list);
            Toast.makeText(this, I18n.t("已移除收藏: ", "Removed snippet: ") + cmd, Toast.LENGTH_SHORT).show();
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
        deployExecutor.execute(() -> {
            try {
                ReleaseInfo info = AppUpdater.checkLatest(MainActivity.this);
                prefs.edit().putLong(KEY_LAST_UPDATE_MS, System.currentTimeMillis()).apply();
                runOnUiThread(() -> {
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
                    runOnUiThread(() -> controlView.setUpdateResult(null, err));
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
        deployExecutor.execute(() -> {
            try {
                AppUpdater.downloadAndVerify(MainActivity.this, target,
                        pct -> runOnUiThread(() -> controlView.setUpdateProgress(pct)));
                runOnUiThread(() -> {
                    controlView.setUpdateResult(target, null);
                    controller.recordLocalLog(I18n.t("更新包校验通过，拉起安装: ", "Verified APK; installing: ") + target.tagName);
                    AppUpdater.launchInstaller(MainActivity.this);
                });
            } catch (Exception ex) {
                String err = ex.getMessage() != null ? ex.getMessage() : "Download failed";
                runOnUiThread(() -> {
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
        deployExecutor.execute(() -> {
            PreflightReport report = provisioning.runPreflight();
            runOnUiThread(() -> {
                deployView.renderPreflight(report);
                if (autoOpenIfFresh && report.stackMode == StackMode.NONE && controller.getLastSnapshot() == null) {
                    Motion.pushDetail(mainShell, deployView);
                }
            });
        });
    }

    private void startDeployAsync(DeployOptions options) {
        deployView.setRunning(true);
        deployExecutor.execute(() -> provisioning.deployAll(options, new ProvisioningEngine.Listener() {
            @Override
            public void onStep(StepId id, StepStatus status, int overallPct, String detail) {
                runOnUiThread(() -> deployView.updateStep(id, status, overallPct, detail));
            }

            @Override
            public void onLog(String line) {
                runOnUiThread(() -> deployView.appendLog(line));
            }

            @Override
            public void onComplete(boolean success, String summary) {
                runOnUiThread(() -> {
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
        deployExecutor.execute(() -> {
            boolean ok = provisioning.uninstallClean(new ProvisioningEngine.Listener() {
                @Override
                public void onStep(StepId id, StepStatus status, int overallPct, String detail) {}

                @Override
                public void onLog(String line) {
                    runOnUiThread(() -> deployView.appendLog(line));
                }

                @Override
                public void onComplete(boolean success, String summary) {}
            });
            runOnUiThread(() -> {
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
        txtHeaderSub.setText(String.format(Locale.US, "%s · A%s · %dm · %s",
                s.model, s.androidVersion, s.uptimeSec / 60L, I18n.formatTime(s.timestampMs)));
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
        overviewView.pushThermalSample(snapshot);
        tabDirty[0] = tabDirty[1] = tabDirty[2] = true;
        renderActiveSurface(snapshot);
    }

    @Override
    public void onError(String message) {
        txtHeaderSub.setText(I18n.t("遥测通道离线", "Telemetry offline"));
        overviewView.renderError(message);
    }

    @Override
    public void onPrivilegeState(PrivilegeMode mode, boolean shizukuAlive) {
        servicesView.setPrivilegeMode(mode);
        controlView.setPrivilegeMode(mode, shizukuAlive);
        detailView.setPrivilegeMode(mode);
    }

    @Override
    public void onLogUpdated(List<String> recentLogs) {
        if (controlView != null) controlView.renderLogs(recentLogs);
    }
}
