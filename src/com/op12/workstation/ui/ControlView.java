package com.op12.workstation.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.data.RuntimeLocator;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.ReleaseChecker.ReleaseInfo;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.ui.DesignSystem.ButtonVariant;
import com.op12.workstation.util.I18n;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class ControlView extends ScrollView {
    private static final String[] MODES = {"daily", "workstation", "powersave"};

    private final LinearLayout root;
    private final LinearLayout perfMetaWrap, privHeaderWrap;
    private final LinearLayout maintGrid, diagGrid;
    private final LinearLayout[] responsiveCards;
    private final TextView secPerf, secMaint, secDiag, secPref, secLog, secAbout;
    private final TextView txtMaintHint, txtDiagHint, txtPrivHint;
    private final SegmentedControl perfControl;
    private final SegmentedControl langControl;
    private final TextView txtScheduleMeta, btnUnlock, txtPrivilege, btnOpenApatch, txtLogs;
    private final TextView btnUsb, btnFileshare, btnSshd, btnSync, btnAuto, btnCopyId;
    private final TextView btnDoctor, btnTop, btnExportDiag, btnDeployCenter;
    private final TextView txtAboutMeta, txtUpdateStatus, btnCheckUpdate, btnOpenGithub;
    private final ConsoleOutputCard diagOutputCard;
    private final TextView[] shellActionBtns;

    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private boolean shizukuAlive = false;
    private boolean fileshareActive = false;
    private boolean sshdActive = false;
    private boolean syncActive = false;
    private boolean autoActive = false;
    private TelemetrySnapshot lastSnapshot = null;
    private String lastMeshIp = "";
    private boolean lastServicesFresh = false;
    private String lastMode = "";
    private String appVersion = "";
    private ReleaseInfo pendingRelease = null;
    private boolean updateBusy = false;

    public ControlView(Context ctx, BiConsumer<String, String> onAction, Consumer<I18n.Lang> onLangSelect) {
        super(ctx);
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);

        root = DesignSystem.col(ctx);

        // === ZONE 1: Daily Operations (Performance Profile & Routine Maintenance) ===
        secPerf = DesignSystem.sectionLabel(ctx, "");
        root.addView(secPerf);
        LinearLayout perfCard = DesignSystem.card(ctx, DesignSystem.SPACE_4);
        perfControl = new SegmentedControl(ctx, 3, false, idx ->
                onAction.accept("perf:" + MODES[idx], I18n.perfMode(MODES[idx])));
        perfCard.addView(perfControl);

        perfMetaWrap = DesignSystem.row(ctx);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        perfMetaWrap.setLayoutParams(mLp);

        txtScheduleMeta = DesignSystem.tnum(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        btnUnlock = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT_DEEP, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnUnlock.setVisibility(GONE);
        btnUnlock.setOnClickListener(v -> onAction.accept("perf:unlock", I18n.t("解除锁定", "Unlock")));
        perfCard.addView(perfMetaWrap);
        root.addView(perfCard);

        secMaint = DesignSystem.sectionLabel(ctx, "");
        root.addView(secMaint);
        LinearLayout gridCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        txtMaintHint = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        LinearLayout.LayoutParams mhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mhLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        gridCard.addView(txtMaintHint, mhLp);

        btnUsb = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnUsb.setOnClickListener(v -> onAction.accept("usb:reset", I18n.t("复位纯充电", "Reset USB Charge")));
        btnFileshare = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnFileshare.setOnClickListener(v -> {
            String key = fileshareActive ? "svc:fileshare-stop" : "svc:fileshare-start";
            if (!ServiceActionPolicy.evaluate(key, lastSnapshot, RuntimeLocator.getDetected(), privilegeMode).allowed) {
                return;
            }
            onAction.accept(
                    key,
                    fileshareActive ? I18n.t("停止文件网关", "Stop Gateway") : I18n.t("开启文件网关", "Start Gateway"));
        });
        btnSshd = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnSshd.setOnClickListener(v -> onAction.accept(
                sshdActive ? "svc:sshd-restart" : "svc:sshd-start",
                sshdActive ? I18n.t("重启 OpenSSH", "Restart OpenSSH") : I18n.t("启动 OpenSSH", "Start OpenSSH")));
        btnSync = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnSync.setOnClickListener(v -> onAction.accept(
                syncActive ? "svc:syncthing-restart" : "svc:syncthing-start",
                syncActive ? I18n.t("重启 Syncthing", "Restart Syncthing") : I18n.t("启动 Syncthing", "Start Syncthing")));
        btnAuto = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnAuto.setOnClickListener(v -> onAction.accept(
                "svc:auto-start",
                autoActive ? I18n.t("确保调度器在线", "Ensure Scheduler") : I18n.t("启动性能调度器", "Start Scheduler")));
        btnCopyId = DesignSystem.btn(ctx, "", ButtonVariant.TINTED);
        btnCopyId.setOnClickListener(v -> onAction.accept("ui:copy-st-id", I18n.t("复制节点 ID", "Copy Syncthing ID")));

        maintGrid = DesignSystem.col(ctx);
        gridCard.addView(maintGrid);
        root.addView(gridCard);

        // === ZONE 2: Read-Only Diagnostics & Inspection ===
        secDiag = DesignSystem.sectionLabel(ctx, "");
        root.addView(secDiag);
        LinearLayout diagCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        txtDiagHint = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        LinearLayout.LayoutParams dhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dhLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        diagCard.addView(txtDiagHint, dhLp);

        btnDoctor = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnDoctor.setOnClickListener(v -> onAction.accept("diag:sys:doctor", I18n.t("节点体检", "Node Doctor")));
        btnTop = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnTop.setOnClickListener(v -> onAction.accept("diag:sys:top", I18n.t("进程与端口", "Top & Ports")));
        btnExportDiag = DesignSystem.btn(ctx, "", ButtonVariant.TINTED);
        btnExportDiag.setOnClickListener(v -> onAction.accept("ui:export-diag", I18n.t("导出诊断报告", "Export Diagnostics")));

        diagGrid = DesignSystem.col(ctx);
        diagCard.addView(diagGrid);
        root.addView(diagCard);

        // Collapsible Redacted Diagnostics Console Output
        diagOutputCard = new ConsoleOutputCard(ctx, DesignSystem.SPACE_6,
                text -> onAction.accept("ui:copy-diag-out", text));
        root.addView(diagOutputCard);

        shellActionBtns = new TextView[]{btnUsb, btnFileshare, btnSshd, btnSync, btnDoctor, btnTop};

        // === ZONE 3: Privilege, Provisioning & Audit (High-Privilege / System-Modifying Gate) ===
        secLog = DesignSystem.sectionLabel(ctx, "");
        root.addView(secLog);
        LinearLayout logCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        privHeaderWrap = DesignSystem.row(ctx);
        txtPrivilege = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_SECONDARY, true);
        btnOpenApatch = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT_DEEP, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnOpenApatch.setOnClickListener(v -> onAction.accept(
                shizukuAlive ? "ui:auth-shizuku" : "ui:open-apatch",
                shizukuAlive ? "Authorize Shizuku" : "Open APatch"));
        logCard.addView(privHeaderWrap);

        txtPrivHint = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        logCard.addView(txtPrivHint, phLp);

        btnDeployCenter = DesignSystem.btn(ctx, "", ButtonVariant.PRIMARY);
        btnDeployCenter.setOnClickListener(v -> onAction.accept("ui:open-deploy", I18n.t("打开部署中心", "Provisioning Center")));
        logCard.addView(DesignSystem.withTop(ctx, btnDeployCenter, DesignSystem.SPACE_3));

        logCard.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_4, DesignSystem.SPACE_3));

        txtLogs = DesignSystem.tnum(ctx, "",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.TEXT_SECONDARY, false);
        logCard.addView(txtLogs);
        root.addView(logCard);

        // === ZONE 4: Interface Preferences & Updates ===
        secPref = DesignSystem.sectionLabel(ctx, "");
        root.addView(secPref);
        LinearLayout langCard = DesignSystem.card(ctx, DesignSystem.SPACE_4);
        langControl = new SegmentedControl(ctx, 2, false, idx ->
                onLangSelect.accept(idx == 0 ? I18n.Lang.ZH : I18n.Lang.EN));
        langControl.setLabels("简体中文", "English");
        langCard.addView(langControl);
        root.addView(langCard);

        secAbout = DesignSystem.sectionLabel(ctx, "");
        root.addView(secAbout);
        LinearLayout aboutCard = DesignSystem.card(ctx, DesignSystem.SPACE_0);
        txtAboutMeta = DesignSystem.tnum(ctx, "EdgeNode · MIT · AbsoluteBelial/EdgeNode",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        aboutCard.addView(txtAboutMeta);

        txtUpdateStatus = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        uLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        aboutCard.addView(txtUpdateStatus, uLp);

        btnCheckUpdate = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnCheckUpdate.setOnClickListener(v -> {
            if (updateBusy) return;
            if (pendingRelease != null && pendingRelease.updateAvailable) {
                onAction.accept("ui:install-update", pendingRelease.tagName);
            } else {
                onAction.accept("ui:check-update", "Check Update");
            }
        });
        btnOpenGithub = DesignSystem.btn(ctx, "", ButtonVariant.TINTED);
        btnOpenGithub.setOnClickListener(v -> onAction.accept("ui:open-github", "GitHub"));
        aboutCard.addView(DesignSystem.gridRow24(ctx,
                new View[]{btnCheckUpdate, btnOpenGithub},
                new int[]{12, 12},
                DesignSystem.SPACE_2,
                DesignSystem.SPACE_0));
        root.addView(aboutCard);

        responsiveCards = new LinearLayout[]{
                perfCard, gridCard, diagCard, diagOutputCard, langCard, logCard, aboutCard
        };

        addView(DesignSystem.maxWidthContainer(ctx, root, DesignSystem.MAX_WIDTH_DASHBOARD_DP));
        applyResponsiveLayout();
        applyLanguage();
        applyPrivilegeEnabled();
    }

    public void applyResponsiveLayout() {
        Context ctx = getContext();
        DesignSystem.applyPagePadding(root);
        int padPx = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        for (LinearLayout c : responsiveCards) {
            c.setPadding(padPx, padPx, padPx, padPx);
        }

        boolean stackedPair = ctx.getResources().getConfiguration().fontScale >= 1.25f
                || ctx.getResources().getConfiguration().screenWidthDp < 380;
        layoutAdaptivePair(ctx, perfMetaWrap, txtScheduleMeta, btnUnlock, stackedPair);
        layoutAdaptivePair(ctx, privHeaderWrap, txtPrivilege, btnOpenApatch, stackedPair);

        DesignSystem.populateAdaptiveGrid(ctx, maintGrid,
                Arrays.asList(btnUsb, btnFileshare, btnSshd, btnSync, btnAuto, btnCopyId),
                2, 3, 3, DesignSystem.SPACE_2, DesignSystem.SPACE_2);

        // Read-only diagnostics: 2 + 1 full-width on compact (zero orphan hole), 3-col on medium/expanded
        diagGrid.removeAllViews();
        detach(btnDoctor);
        detach(btnTop);
        detach(btnExportDiag);
        if (DesignSystem.windowSizeClass(ctx) == DesignSystem.WindowSizeClass.COMPACT) {
            diagGrid.addView(DesignSystem.gridRow24(ctx,
                    new View[]{btnDoctor, btnTop},
                    new int[]{12, 12},
                    DesignSystem.SPACE_2,
                    DesignSystem.SPACE_2));
            diagGrid.addView(btnExportDiag, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            diagGrid.addView(DesignSystem.gridRow24(ctx,
                    new View[]{btnDoctor, btnTop, btnExportDiag},
                    new int[]{8, 8, 8},
                    DesignSystem.SPACE_2,
                    DesignSystem.SPACE_0));
        }
    }

    private static void layoutAdaptivePair(Context ctx, LinearLayout container, View lead, View trail, boolean stack) {
        detach(lead);
        detach(trail);
        container.removeAllViews();
        if (stack) {
            container.setOrientation(LinearLayout.VERTICAL);
            container.setGravity(Gravity.START);
            container.addView(lead, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            container.addView(trail, tLp);
        } else {
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.addView(lead, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            container.addView(trail, tLp);
        }
    }

    public void applyLanguage() {
        secPerf.setText(I18n.t("日常运维 · 性能调度", "Daily ops · Performance profile"));
        secMaint.setText(I18n.t("日常运维 · 服务维护", "Daily ops · Service maintenance"));
        txtMaintHint.setText(I18n.t(
                "常规服务启停与 USB 隔离复位，按当前权限栈自动门禁",
                "Routine service toggles & USB charge lock, gated by active privilege stack"));
        secDiag.setText(I18n.t("只读诊断检查", "Read-only diagnostics"));
        txtDiagHint.setText(I18n.t(
                "只读体检、进程端口查看与脱敏快照导出，不修改系统配置",
                "Read-only checks, listening ports & redacted snapshot; zero system writes"));
        secLog.setText(I18n.t("授权、部署与审计", "Privilege, provisioning & audit"));
        txtPrivHint.setText(I18n.t(
                "三栈权限降级门禁：未授权时保持只读；部署与卸载请在部署中心预检并二次确认",
                "3-stack privilege gating: read-only without grant; deploy & uninstall require pre-flight and 2-tap confirm"));
        secPref.setText(I18n.t("界面语言", "Language"));
        secAbout.setText(I18n.t("关于与更新", "About & updates"));

        perfControl.setLabels(I18n.perfMode(MODES[0]), I18n.perfMode(MODES[1]), I18n.perfMode(MODES[2]));
        btnUnlock.setText(I18n.t("恢复自动", "Auto"));
        btnUsb.setText(I18n.t("复位 USB 纯充电", "Reset USB Charge"));
        updateLiveMaintenanceLabels();
        btnCopyId.setText(I18n.t("复制节点 ID", "Copy Node ID"));
        btnDoctor.setText(I18n.t("节点全面体检", "Node Doctor"));
        btnTop.setText(I18n.t("进程与监听端口", "Top & Ports"));
        btnExportDiag.setText(I18n.t("复制脱敏诊断快照", "Copy Redacted Snapshot"));
        btnDeployCenter.setText(I18n.t("进入一键部署中心（预检与卸载）", "Open Provisioning Center (Preflight & Uninstall)"));
        diagOutputCard.applyLanguage();
        btnOpenGithub.setText(I18n.t("GitHub 仓库", "GitHub Repo"));
        refreshAboutCard();
        langControl.setSelectedIndex(I18n.isZh() ? 0 : 1, false);
        updatePrivilegeLabel();
    }

    private void updateLiveMaintenanceLabels() {
        btnFileshare.setText(fileshareActive ? I18n.t("停止文件网关", "Stop Gateway") : I18n.t("开启文件网关", "Start Gateway"));
        DesignSystem.applyButtonStyle(btnFileshare, fileshareActive ? ButtonVariant.TINTED : ButtonVariant.SECONDARY);
        btnSshd.setText(sshdActive ? I18n.t("重启 OpenSSH", "Restart OpenSSH") : I18n.t("启动 OpenSSH", "Start OpenSSH"));
        btnSync.setText(syncActive ? I18n.t("重启 Syncthing", "Restart Syncthing") : I18n.t("启动 Syncthing", "Start Syncthing"));
        btnAuto.setText(autoActive ? I18n.t("校验性能调度器", "Check Scheduler") : I18n.t("启动性能调度器", "Start Scheduler"));
    }

    public void setAppVersion(String version) {
        this.appVersion = version == null ? "" : version;
        refreshAboutCard();
    }

    public void setUpdateChecking() {
        this.updateBusy = true;
        txtUpdateStatus.setText(I18n.t("正在检查 GitHub 最新版本...", "Checking GitHub Releases..."));
        txtUpdateStatus.setTextColor(DesignSystem.ACCENT);
        DesignSystem.setEnabledVisual(btnCheckUpdate, false);
    }

    public void setUpdateProgress(int pct) {
        this.updateBusy = true;
        txtUpdateStatus.setText(I18n.t("正在下载更新包并校验 SHA-256: ", "Downloading & verifying SHA-256: ") + pct + "%");
        txtUpdateStatus.setTextColor(DesignSystem.ACCENT);
        DesignSystem.setEnabledVisual(btnCheckUpdate, false);
    }

    public void setUpdateResult(ReleaseInfo info, String errorMsg) {
        this.updateBusy = false;
        DesignSystem.setEnabledVisual(btnCheckUpdate, true);
        if (errorMsg != null && !errorMsg.isEmpty()) {
            txtUpdateStatus.setText(I18n.t("检查失败: ", "Check failed: ") + errorMsg);
            txtUpdateStatus.setTextColor(DesignSystem.WARN);
            return;
        }
        this.pendingRelease = info;
        refreshAboutCard();
    }

    private void refreshAboutCard() {
        String verLabel = appVersion.isEmpty() ? "" : (" v" + appVersion);
        txtAboutMeta.setText("EdgeNode" + verLabel + " · MIT · AbsoluteBelial/EdgeNode");
        if (updateBusy) return;
        if (pendingRelease != null && pendingRelease.updateAvailable) {
            String note = pendingRelease.summary.isEmpty() ? "" : (" · " + pendingRelease.summary);
            txtUpdateStatus.setText(I18n.t("发现新版本 ", "New release ") + pendingRelease.tagName + note);
            txtUpdateStatus.setTextColor(DesignSystem.OK);
            btnCheckUpdate.setText(I18n.t("下载并安装 " + pendingRelease.tagName, "Update to " + pendingRelease.tagName));
            DesignSystem.applyButtonStyle(btnCheckUpdate, ButtonVariant.PRIMARY);
        } else if (pendingRelease != null && !pendingRelease.tagName.isEmpty()) {
            txtUpdateStatus.setText(I18n.t("当前已是最新版本 (" + pendingRelease.tagName + ")", "Up to date (" + pendingRelease.tagName + ")"));
            txtUpdateStatus.setTextColor(DesignSystem.TEXT_SECONDARY);
            btnCheckUpdate.setText(I18n.t("检查更新", "Check Update"));
            DesignSystem.applyButtonStyle(btnCheckUpdate, ButtonVariant.SECONDARY);
        } else {
            txtUpdateStatus.setText(I18n.t("同步 GitHub Releases 获取新版本与校验安装包", "Fetch verified APK updates from GitHub Releases"));
            txtUpdateStatus.setTextColor(DesignSystem.TEXT_SECONDARY);
            btnCheckUpdate.setText(I18n.t("检查更新", "Check Update"));
            DesignSystem.applyButtonStyle(btnCheckUpdate, ButtonVariant.SECONDARY);
        }
    }

    public void showDiagRunning(String label) {
        diagOutputCard.showRunning(I18n.t("正在巡检: ", "Inspecting: "), label, I18n.t("请稍候...", "Running..."));
    }

    public void showDiagOutput(String label, boolean ok, String output) {
        diagOutputCard.showOutput(label, ok, output);
    }

    public void setPrivilegeMode(PrivilegeMode mode, boolean shizukuAlive) {
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        this.shizukuAlive = shizukuAlive;
        applyPrivilegeEnabled();
        updatePrivilegeLabel();
    }

    public void clearLiveSnapshot() {
        this.lastSnapshot = null;
        this.lastMeshIp = "";
        this.lastServicesFresh = false;
        applyPrivilegeEnabled();
    }

    public void render(TelemetrySnapshot s) {
        this.lastSnapshot = s;
        String meshIp = ServiceActionPolicy.meshIp(s);
        boolean servicesFresh = s.metrics != null && s.metrics.servicesFresh;
        boolean statesChanged = fileshareActive != s.fileshareRunning
                || sshdActive != s.sshdRunning
                || syncActive != s.syncthingRunning
                || autoActive != s.autoRunning
                || !meshIp.equals(lastMeshIp)
                || servicesFresh != lastServicesFresh;
        fileshareActive = s.fileshareRunning;
        sshdActive = s.sshdRunning;
        syncActive = s.syncthingRunning;
        autoActive = s.autoRunning;
        lastMeshIp = meshIp;
        lastServicesFresh = servicesFresh;
        if (statesChanged) {
            updateLiveMaintenanceLabels();
            applyPrivilegeEnabled();
        }

        if (!s.perfMode.equalsIgnoreCase(lastMode)) {
            boolean animate = !lastMode.isEmpty();
            lastMode = s.perfMode;
            for (int i = 0; i < MODES.length; i++) {
                if (MODES[i].equalsIgnoreCase(s.perfMode)) {
                    perfControl.setSelectedIndex(i, animate);
                    break;
                }
            }
        }

        String lockStr = s.perfLock.isEmpty() ? I18n.t("自动托管", "Auto") : (I18n.t("手动锁定: ", "Locked: ") + I18n.perfMode(s.perfLock));
        String leaseStr = s.activeLeases.isEmpty() ? I18n.t("无租约", "No lease") : String.join(",", s.activeLeases);
        txtScheduleMeta.setText(String.format(Locale.US, "%s · %s · uclamp %s", lockStr, leaseStr, s.uclampMin));
        btnUnlock.setVisibility(s.perfLock.isEmpty() ? GONE : VISIBLE);
        DesignSystem.setEnabledVisual(btnUnlock, privilegeMode.hasRoot());
    }

    public void renderLogs(List<String> recentLogs) {
        txtLogs.setText(String.join("\n", recentLogs));
    }

    private void updatePrivilegeLabel() {
        if (privilegeMode == PrivilegeMode.ROOT) {
            txtPrivilege.setText(I18n.t("Root 已授权 · 全功能就绪", "Root Granted · Full Control"));
            txtPrivilege.setTextColor(DesignSystem.OK);
            btnOpenApatch.setVisibility(GONE);
        } else if (privilegeMode == PrivilegeMode.SHIZUKU) {
            txtPrivilege.setText(I18n.t("Shizuku (ADB) 已授权 · 非 Root 能力就绪", "Shizuku ADB Granted · Non-Root Ready"));
            txtPrivilege.setTextColor(DesignSystem.ACCENT);
            btnOpenApatch.setVisibility(GONE);
        } else if (shizukuAlive) {
            txtPrivilege.setText(I18n.t("检测到 Shizuku · 点击一键免 Root 授权", "Shizuku Ready · Tap to Authorize"));
            txtPrivilege.setTextColor(DesignSystem.WARN);
            btnOpenApatch.setText(I18n.t("授权 Shizuku", "Auth Shizuku"));
            btnOpenApatch.setVisibility(VISIBLE);
        } else {
            txtPrivilege.setText(I18n.t("只读模式 (127.0.0.1:18081)", "Read-Only Mode (127.0.0.1:18081)"));
            txtPrivilege.setTextColor(DesignSystem.TEXT_SECONDARY);
            btnOpenApatch.setText(I18n.t("打开 APatch", "Open APatch"));
            btnOpenApatch.setVisibility(VISIBLE);
        }
    }

    private void applyPrivilegeEnabled() {
        boolean hasRoot = privilegeMode.hasRoot();
        boolean hasShell = privilegeMode.hasShell();
        perfControl.setInteractive(hasRoot);
        DesignSystem.setEnabledVisual(btnAuto, hasRoot);
        for (TextView b : shellActionBtns) {
            if (b == btnFileshare) {
                String fsKey = fileshareActive ? "svc:fileshare-stop" : "svc:fileshare-start";
                boolean fsAllowed = ServiceActionPolicy.evaluate(
                        fsKey, lastSnapshot, RuntimeLocator.getDetected(), privilegeMode).allowed;
                DesignSystem.setEnabledVisual(b, fsAllowed);
            } else {
                DesignSystem.setEnabledVisual(b, hasShell);
            }
        }
        DesignSystem.setEnabledVisual(btnUnlock, hasRoot);
    }

    private static void detach(View v) {
        if (v.getParent() instanceof ViewGroup vg) {
            vg.removeView(v);
        }
    }
}
