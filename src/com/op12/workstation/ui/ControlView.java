package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.ReleaseChecker.ReleaseInfo;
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
    private final LinearLayout maintGrid, diagGrid;
    private final LinearLayout[] responsiveCards;
    private final TextView secPerf, secMaint, secDiag, secPref, secLog, secAbout;
    private final TextView[] modeButtons = new TextView[3];
    private final TextView[] langButtons = new TextView[2];
    private final TextView txtScheduleMeta, btnUnlock, txtPrivilege, btnOpenApatch, txtLogs;
    private final TextView btnUsb, btnFileshare, btnSshd, btnSync, btnAuto, btnCopyId;
    private final TextView btnDoctor, btnTop, btnExportDiag, btnDeployCenter;
    private final TextView txtAboutMeta, txtUpdateStatus, btnCheckUpdate, btnOpenGithub;
    private final LinearLayout diagOutputCard;
    private final TextView txtDiagTitle, btnCopyDiag, btnHideDiag, txtDiagBody;
    private final TextView[] shellActionBtns;
    private final GradientDrawable activeSegBg;
    private final GradientDrawable activeLangBg;

    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private boolean shizukuAlive = false;
    private boolean fileshareActive = false;
    private String lastMode = "";
    private String appVersion = "";
    private ReleaseInfo pendingRelease = null;
    private boolean updateBusy = false;

    public ControlView(Context ctx, BiConsumer<String, String> onAction, Consumer<I18n.Lang> onLangSelect) {
        super(ctx);
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);

        activeSegBg = DesignSystem.activeSegmentBg(ctx);
        activeLangBg = DesignSystem.activeSegmentBg(ctx);

        root = DesignSystem.col(ctx);

        // 1. Performance Profile Segmented Control
        secPerf = DesignSystem.sectionLabel(ctx, "");
        root.addView(secPerf);
        LinearLayout perfCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        LinearLayout seg = DesignSystem.segmentTrack(ctx);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView b = DesignSystem.segmentBtn(ctx, false);
            b.setOnClickListener(v -> onAction.accept("perf:" + MODES[idx], I18n.perfMode(MODES[idx])));
            modeButtons[i] = b;
            seg.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        perfCard.addView(seg);

        LinearLayout metaRow = DesignSystem.row(ctx);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        metaRow.setLayoutParams(mLp);

        txtScheduleMeta = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        metaRow.addView(txtScheduleMeta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnUnlock = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnUnlock.setVisibility(GONE);
        btnUnlock.setOnClickListener(v -> onAction.accept("perf:unlock", I18n.t("解除锁定", "Unlock")));
        metaRow.addView(btnUnlock);
        perfCard.addView(metaRow);
        root.addView(perfCard);

        // 2. Maintenance Responsive Action Grid (2x3 Compact -> 3x2 Medium/Expanded)
        secMaint = DesignSystem.sectionLabel(ctx, "");
        root.addView(secMaint);
        LinearLayout gridCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);

        btnUsb = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnUsb.setOnClickListener(v -> onAction.accept("usb:reset", I18n.t("复位纯充电", "Reset USB Charge")));
        btnFileshare = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnFileshare.setOnClickListener(v -> onAction.accept(
                fileshareActive ? "svc:fileshare-stop" : "svc:fileshare-start",
                fileshareActive ? "Stop FileShare" : "Start FileShare"));
        btnSshd = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnSshd.setOnClickListener(v -> onAction.accept("svc:sshd-start", "Start SSHD :8022"));
        btnSync = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnSync.setOnClickListener(v -> onAction.accept("svc:syncthing-start", "Start Syncthing"));
        btnAuto = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnAuto.setOnClickListener(v -> onAction.accept("svc:auto-start", "Start Scheduler"));
        btnCopyId = DesignSystem.btn(ctx, "", ButtonVariant.TINTED);
        btnCopyId.setOnClickListener(v -> onAction.accept("ui:copy-st-id", "Copy Syncthing ID"));

        maintGrid = DesignSystem.col(ctx);
        gridCard.addView(maintGrid);
        root.addView(gridCard);

        // 3. Diagnostics & Provisioning Grid (2x2 Compact -> 4x1 Medium/Expanded)
        secDiag = DesignSystem.sectionLabel(ctx, "");
        root.addView(secDiag);
        LinearLayout diagCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        btnDoctor = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnDoctor.setOnClickListener(v -> onAction.accept("diag:sys:doctor", I18n.t("节点体检", "Node Doctor")));
        btnTop = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnTop.setOnClickListener(v -> onAction.accept("diag:sys:top", I18n.t("进程与端口", "Top & Ports")));
        btnExportDiag = DesignSystem.btn(ctx, "", ButtonVariant.TINTED);
        btnExportDiag.setOnClickListener(v -> onAction.accept("ui:export-diag", I18n.t("导出诊断报告", "Export Diagnostics")));
        btnDeployCenter = DesignSystem.btn(ctx, "", ButtonVariant.PRIMARY);
        btnDeployCenter.setOnClickListener(v -> onAction.accept("ui:open-deploy", I18n.t("打开部署中心", "Provisioning Center")));

        diagGrid = DesignSystem.col(ctx);
        diagCard.addView(diagGrid);
        root.addView(diagCard);

        // Collapsible Diagnostics Console Output
        diagOutputCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        diagOutputCard.setVisibility(GONE);
        LinearLayout dHdr = DesignSystem.row(ctx);
        dHdr.setGravity(Gravity.CENTER_VERTICAL);
        txtDiagTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.ACCENT, true);
        dHdr.addView(txtDiagTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnCopyDiag = DesignSystem.textAction(ctx, "", DesignSystem.ACCENT);
        dHdr.addView(btnCopyDiag);

        btnHideDiag = DesignSystem.textAction(ctx, "", DesignSystem.TEXT_TERTIARY);
        btnHideDiag.setOnClickListener(v -> diagOutputCard.setVisibility(GONE));
        dHdr.addView(btnHideDiag);
        diagOutputCard.addView(dHdr);

        txtDiagBody = DesignSystem.consoleBox(ctx);
        btnCopyDiag.setOnClickListener(v -> onAction.accept("ui:copy-diag-out", txtDiagBody.getText().toString()));
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dbLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        diagOutputCard.addView(txtDiagBody, dbLp);
        root.addView(diagOutputCard);

        shellActionBtns = new TextView[]{btnUsb, btnFileshare, btnSshd, btnSync, btnDoctor, btnTop};

        // 4. Interface Language Preference
        secPref = DesignSystem.sectionLabel(ctx, "");
        root.addView(secPref);
        LinearLayout langCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        LinearLayout langSeg = DesignSystem.segmentTrack(ctx);
        langButtons[0] = DesignSystem.segmentBtn(ctx, false);
        langButtons[0].setText("简体中文");
        langButtons[0].setOnClickListener(v -> onLangSelect.accept(I18n.Lang.ZH));
        langButtons[1] = DesignSystem.segmentBtn(ctx, false);
        langButtons[1].setText("English");
        langButtons[1].setOnClickListener(v -> onLangSelect.accept(I18n.Lang.EN));
        langSeg.addView(langButtons[0], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        langSeg.addView(langButtons[1], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        langCard.addView(langSeg);
        root.addView(langCard);

        // 5. Privilege & Activity Log
        secLog = DesignSystem.sectionLabel(ctx, "");
        root.addView(secLog);
        LinearLayout logCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        LinearLayout privRow = DesignSystem.row(ctx);
        privRow.setGravity(Gravity.CENTER_VERTICAL);
        txtPrivilege = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_SECONDARY, true);
        privRow.addView(txtPrivilege, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnOpenApatch = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnOpenApatch.setOnClickListener(v -> onAction.accept(
                shizukuAlive ? "ui:auth-shizuku" : "ui:open-apatch",
                shizukuAlive ? "Authorize Shizuku" : "Open APatch"));
        LinearLayout.LayoutParams oaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        oaLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        privRow.addView(btnOpenApatch, oaLp);
        logCard.addView(privRow);

        View div = DesignSystem.hairline(ctx, DesignSystem.SPACE_0);
        LinearLayout.LayoutParams dLp = (LinearLayout.LayoutParams) div.getLayoutParams();
        dLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        dLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        logCard.addView(div, dLp);

        txtLogs = DesignSystem.mono(ctx, "",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.TEXT_SECONDARY, false);
        logCard.addView(txtLogs);
        root.addView(logCard);

        // 6. About & GitHub OTA Updates Card
        secAbout = DesignSystem.sectionLabel(ctx, "");
        root.addView(secAbout);
        LinearLayout aboutCard = DesignSystem.card(ctx, DesignSystem.SPACE_0);
        txtAboutMeta = DesignSystem.tv(ctx, "EdgeNode · MIT · AbsoluteBelial/EdgeNode",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        txtAboutMeta.setFontFeatureSettings("tnum");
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
        DesignSystem.populateAdaptiveGrid(ctx, maintGrid,
                Arrays.asList(btnUsb, btnFileshare, btnSshd, btnSync, btnAuto, btnCopyId),
                2, 3, 3, DesignSystem.SPACE_2, DesignSystem.SPACE_2);
        DesignSystem.populateAdaptiveGrid(ctx, diagGrid,
                Arrays.asList(btnDoctor, btnTop, btnExportDiag, btnDeployCenter),
                2, 4, 4, DesignSystem.SPACE_2, DesignSystem.SPACE_2);
    }

    public void applyLanguage() {
        secPerf.setText(I18n.t("性能调度（下拉通知栏支持快捷磁贴）", "PERFORMANCE PROFILE (QS TILE READY)"));
        secMaint.setText(I18n.t("节点快捷维护", "QUICK MAINTENANCE"));
        secDiag.setText(I18n.t("实时巡检与诊断", "INSPECTOR & DIAGNOSTICS"));
        secPref.setText(I18n.t("界面语言", "INTERFACE LANGUAGE"));
        secLog.setText(I18n.t("权限与审计记录", "PRIVILEGE & ACTIVITY"));
        secAbout.setText(I18n.t("关于与版本更新", "ABOUT & UPDATES"));

        for (int i = 0; i < 3; i++) modeButtons[i].setText(I18n.perfMode(MODES[i]));
        btnUnlock.setText(I18n.t("恢复自动", "Auto"));
        btnUsb.setText(I18n.t("复位 USB 纯充电", "Reset USB Charge"));
        btnFileshare.setText(fileshareActive ? I18n.t("停止文件网关", "Stop Gateway") : I18n.t("开启文件网关", "Start Gateway"));
        btnSshd.setText(I18n.t("启动 OpenSSH", "Start OpenSSH"));
        btnSync.setText(I18n.t("启动 Syncthing", "Start Syncthing"));
        btnAuto.setText(I18n.t("启动性能调度器", "Start Scheduler"));
        btnCopyId.setText(I18n.t("复制节点 ID", "Copy Node ID"));
        btnDoctor.setText(I18n.t("节点全面体检", "Node Doctor"));
        btnTop.setText(I18n.t("进程与监听端口", "Top & Ports"));
        btnExportDiag.setText(I18n.t("复制诊断快照", "Copy Diag"));
        btnDeployCenter.setText(I18n.t("一键部署中心", "Deploy Center"));
        btnCopyDiag.setText(I18n.t("复制", "Copy"));
        btnHideDiag.setText(I18n.t("隐藏", "Hide"));
        btnOpenApatch.setText(I18n.t("打开 APatch", "Open APatch"));
        btnOpenGithub.setText(I18n.t("GitHub 仓库", "GitHub Repo"));
        refreshAboutCard();
        updateLangHighlight();
        updatePrivilegeLabel();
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
        diagOutputCard.setVisibility(VISIBLE);
        txtDiagTitle.setText(I18n.t("正在巡检: ", "Inspecting: ") + label);
        txtDiagTitle.setTextColor(DesignSystem.ACCENT);
        txtDiagBody.setText(I18n.t("请稍候...", "Running..."));
    }

    public void showDiagOutput(String label, boolean ok, String output) {
        diagOutputCard.setVisibility(VISIBLE);
        txtDiagTitle.setText((ok ? I18n.t("完成: ", "OK: ") : I18n.t("失败: ", "ERR: ")) + label);
        txtDiagTitle.setTextColor(ok ? DesignSystem.OK : DesignSystem.ERR);
        txtDiagBody.setText(output == null || output.isEmpty() ? I18n.t("(无输出)", "(No output)") : output);
    }

    public void setPrivilegeMode(PrivilegeMode mode, boolean shizukuAlive) {
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        this.shizukuAlive = shizukuAlive;
        applyPrivilegeEnabled();
        updatePrivilegeLabel();
    }

    public void render(TelemetrySnapshot s) {
        fileshareActive = s.fileshareRunning;
        btnFileshare.setText(fileshareActive ? I18n.t("停止文件网关", "Stop Gateway") : I18n.t("开启文件网关", "Start Gateway"));

        if (!s.perfMode.equalsIgnoreCase(lastMode)) {
            lastMode = s.perfMode;
            for (int i = 0; i < 3; i++) {
                boolean active = MODES[i].equalsIgnoreCase(s.perfMode);
                modeButtons[i].setSelected(active);
                modeButtons[i].setTextColor(active ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_SECONDARY);
                modeButtons[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                modeButtons[i].setBackground(active ? activeSegBg : null);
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

    private void updateLangHighlight() {
        int activeIdx = I18n.isZh() ? 0 : 1;
        for (int i = 0; i < 2; i++) {
            boolean active = i == activeIdx;
            langButtons[i].setSelected(active);
            langButtons[i].setTextColor(active ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_SECONDARY);
            langButtons[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            langButtons[i].setBackground(active ? activeLangBg : null);
        }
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
        for (TextView b : modeButtons) {
            DesignSystem.setEnabledVisual(b, hasRoot);
        }
        DesignSystem.setEnabledVisual(btnAuto, hasRoot);
        for (TextView b : shellActionBtns) {
            DesignSystem.setEnabledVisual(b, hasShell);
        }
        DesignSystem.setEnabledVisual(btnUnlock, hasRoot);
    }
}
