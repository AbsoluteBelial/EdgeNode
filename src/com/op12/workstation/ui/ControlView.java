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
import com.op12.workstation.util.I18n;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class ControlView extends ScrollView {
    private static final String[] MODES = {"daily", "workstation", "powersave"};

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

        activeSegBg = DesignSystem.box(ctx, DesignSystem.ACCENT_DEEP, DesignSystem.ACCENT, 8, 1);

        LinearLayout root = DesignSystem.col(ctx);
        int g = DesignSystem.dp(ctx, DesignSystem.GUTTER_DP);
        root.setPadding(g, DesignSystem.dp(ctx, 8), g, DesignSystem.dp(ctx, 20));

        // 1. Performance Profile Segmented Control
        secPerf = DesignSystem.sectionLabel(ctx, "");
        root.addView(secPerf);
        LinearLayout perfCard = DesignSystem.card(ctx, 16, 14);
        LinearLayout seg = createSegmentTrack(ctx);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView b = createSegmentBtn(ctx);
            b.setOnClickListener(v -> onAction.accept("perf:" + MODES[idx], I18n.perfMode(MODES[idx])));
            modeButtons[i] = b;
            seg.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        perfCard.addView(seg);

        LinearLayout metaRow = DesignSystem.row(ctx);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = DesignSystem.dp(ctx, 12);
        metaRow.setLayoutParams(mLp);

        txtScheduleMeta = DesignSystem.tv(ctx, "--", 11.5f, DesignSystem.TEXT_SECONDARY, false);
        metaRow.addView(txtScheduleMeta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnUnlock = DesignSystem.chip(ctx, "", DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnUnlock.setVisibility(GONE);
        btnUnlock.setOnClickListener(v -> onAction.accept("perf:unlock", I18n.t("解除锁定", "Unlock")));
        metaRow.addView(btnUnlock);
        perfCard.addView(metaRow);
        root.addView(perfCard);

        // 2. Maintenance 2-Column Grid
        secMaint = DesignSystem.sectionLabel(ctx, "");
        root.addView(secMaint);
        LinearLayout gridCard = DesignSystem.card(ctx, 14, 14);

        btnUsb = DesignSystem.btn(ctx, "", false);
        btnUsb.setOnClickListener(v -> onAction.accept("usb:reset", I18n.t("复位纯充电", "Reset USB Charge")));
        btnFileshare = DesignSystem.btn(ctx, "", false);
        btnFileshare.setOnClickListener(v -> onAction.accept(
                fileshareActive ? "svc:fileshare-stop" : "svc:fileshare-start",
                fileshareActive ? "Stop FileShare" : "Start FileShare"));
        btnSshd = DesignSystem.btn(ctx, "", false);
        btnSshd.setOnClickListener(v -> onAction.accept("svc:sshd-start", "Start SSHD :8022"));
        btnSync = DesignSystem.btn(ctx, "", false);
        btnSync.setOnClickListener(v -> onAction.accept("svc:syncthing-start", "Start Syncthing"));
        btnAuto = DesignSystem.btn(ctx, "", false);
        btnAuto.setOnClickListener(v -> onAction.accept("svc:auto-start", "Start Scheduler"));
        btnCopyId = DesignSystem.btn(ctx, "", true);
        btnCopyId.setBackground(DesignSystem.box(ctx, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP, DesignSystem.CONTROL_RADIUS_DP, 1));
        btnCopyId.setTextColor(DesignSystem.ACCENT);
        btnCopyId.setOnClickListener(v -> onAction.accept("ui:copy-st-id", "Copy Syncthing ID"));

        gridCard.addView(DesignSystem.twoColRow(ctx, btnUsb, btnFileshare, 10));
        gridCard.addView(DesignSystem.twoColRow(ctx, btnSshd, btnSync, 10));
        gridCard.addView(DesignSystem.twoColRow(ctx, btnAuto, btnCopyId, 0));
        root.addView(gridCard);

        // 3. Diagnostics & Process Inspector (ServerBox / Cockpit inspired)
        secDiag = DesignSystem.sectionLabel(ctx, "");
        root.addView(secDiag);
        LinearLayout diagCard = DesignSystem.card(ctx, 14, 14);
        btnDoctor = DesignSystem.btn(ctx, "", false);
        btnDoctor.setOnClickListener(v -> onAction.accept("diag:sys:doctor", I18n.t("节点体检", "Node Doctor")));
        btnTop = DesignSystem.btn(ctx, "", false);
        btnTop.setOnClickListener(v -> onAction.accept("diag:sys:top", I18n.t("进程与端口", "Top & Ports")));
        diagCard.addView(DesignSystem.twoColRow(ctx, btnDoctor, btnTop, 10));

        btnExportDiag = DesignSystem.btn(ctx, "", true);
        btnExportDiag.setBackground(DesignSystem.box(ctx, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP, DesignSystem.CONTROL_RADIUS_DP, 1));
        btnExportDiag.setTextColor(DesignSystem.ACCENT);
        btnExportDiag.setOnClickListener(v -> onAction.accept("ui:export-diag", I18n.t("导出诊断报告", "Export Diagnostics")));

        btnDeployCenter = DesignSystem.btn(ctx, "", true);
        btnDeployCenter.setOnClickListener(v -> onAction.accept("ui:open-deploy", I18n.t("打开部署中心", "Provisioning Center")));
        diagCard.addView(DesignSystem.twoColRow(ctx, btnExportDiag, btnDeployCenter, 0));
        root.addView(diagCard);

        // Collapsible Diagnostics Console Output
        diagOutputCard = DesignSystem.card(ctx, 14, 14);
        diagOutputCard.setVisibility(GONE);
        LinearLayout dHdr = DesignSystem.row(ctx);
        dHdr.setGravity(Gravity.CENTER_VERTICAL);
        txtDiagTitle = DesignSystem.tv(ctx, "", 12f, DesignSystem.ACCENT, true);
        dHdr.addView(txtDiagTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnCopyDiag = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.ACCENT, true);
        btnCopyDiag.setPadding(DesignSystem.dp(ctx, 8), DesignSystem.dp(ctx, 2), DesignSystem.dp(ctx, 8), DesignSystem.dp(ctx, 2));
        dHdr.addView(btnCopyDiag);

        btnHideDiag = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_TERTIARY, false);
        btnHideDiag.setPadding(DesignSystem.dp(ctx, 8), DesignSystem.dp(ctx, 2), 0, DesignSystem.dp(ctx, 2));
        btnHideDiag.setOnClickListener(v -> diagOutputCard.setVisibility(GONE));
        dHdr.addView(btnHideDiag);
        diagOutputCard.addView(dHdr);

        txtDiagBody = DesignSystem.mono(ctx, "", 11f, DesignSystem.TEXT_PRIMARY, false);
        btnCopyDiag.setOnClickListener(v -> onAction.accept("ui:copy-diag-out", txtDiagBody.getText().toString()));
        txtDiagBody.setBackground(DesignSystem.box(ctx, DesignSystem.BG, DesignSystem.HAIRLINE, 8, 1));
        int p = DesignSystem.dp(ctx, 10);
        txtDiagBody.setPadding(p, p, p, p);
        txtDiagBody.setTextIsSelectable(true);
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dbLp.topMargin = DesignSystem.dp(ctx, 8);
        diagOutputCard.addView(txtDiagBody, dbLp);
        root.addView(diagOutputCard);

        shellActionBtns = new TextView[]{btnUsb, btnFileshare, btnSshd, btnSync, btnDoctor, btnTop};

        // 4. Interface Language Preference
        secPref = DesignSystem.sectionLabel(ctx, "");
        root.addView(secPref);
        LinearLayout langCard = DesignSystem.card(ctx, 14, 14);
        LinearLayout langSeg = createSegmentTrack(ctx);
        langButtons[0] = createSegmentBtn(ctx);
        langButtons[0].setText("简体中文");
        langButtons[0].setOnClickListener(v -> onLangSelect.accept(I18n.Lang.ZH));
        langButtons[1] = createSegmentBtn(ctx);
        langButtons[1].setText("English");
        langButtons[1].setOnClickListener(v -> onLangSelect.accept(I18n.Lang.EN));
        langSeg.addView(langButtons[0], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        langSeg.addView(langButtons[1], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        langCard.addView(langSeg);
        root.addView(langCard);

        // 5. Privilege & Activity Log
        secLog = DesignSystem.sectionLabel(ctx, "");
        root.addView(secLog);
        LinearLayout logCard = DesignSystem.card(ctx, 16, 8);
        LinearLayout privRow = DesignSystem.row(ctx);
        privRow.setGravity(Gravity.CENTER_VERTICAL);
        txtPrivilege = DesignSystem.tv(ctx, "", 12f, DesignSystem.TEXT_SECONDARY, true);
        privRow.addView(txtPrivilege, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnOpenApatch = DesignSystem.chip(ctx, "", DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnOpenApatch.setOnClickListener(v -> onAction.accept(
                shizukuAlive ? "ui:auth-shizuku" : "ui:open-apatch",
                shizukuAlive ? "Authorize Shizuku" : "Open APatch"));
        privRow.addView(btnOpenApatch);
        logCard.addView(privRow);

        View div = DesignSystem.hairline(ctx, 0);
        LinearLayout.LayoutParams dLp = (LinearLayout.LayoutParams) div.getLayoutParams();
        dLp.topMargin = DesignSystem.dp(ctx, 10);
        dLp.bottomMargin = DesignSystem.dp(ctx, 10);
        logCard.addView(div, dLp);

        txtLogs = DesignSystem.mono(ctx, "", 11f, DesignSystem.TEXT_SECONDARY, false);
        txtLogs.setLineSpacing(DesignSystem.dp(ctx, 4), 1f);
        logCard.addView(txtLogs);
        root.addView(logCard);

        // 6. About & GitHub OTA Updates Card
        secAbout = DesignSystem.sectionLabel(ctx, "");
        root.addView(secAbout);
        LinearLayout aboutCard = DesignSystem.card(ctx, 16, 12);
        txtAboutMeta = DesignSystem.mono(ctx, "EdgeNode · MIT · AbsoluteBelial/EdgeNode", 12f, DesignSystem.TEXT_PRIMARY, true);
        aboutCard.addView(txtAboutMeta);

        txtUpdateStatus = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uLp.topMargin = DesignSystem.dp(ctx, 5);
        uLp.bottomMargin = DesignSystem.dp(ctx, 12);
        aboutCard.addView(txtUpdateStatus, uLp);

        btnCheckUpdate = DesignSystem.btn(ctx, "", false);
        btnCheckUpdate.setOnClickListener(v -> {
            if (updateBusy) return;
            if (pendingRelease != null && pendingRelease.updateAvailable) {
                onAction.accept("ui:install-update", pendingRelease.tagName);
            } else {
                onAction.accept("ui:check-update", "Check Update");
            }
        });
        btnOpenGithub = DesignSystem.btn(ctx, "", false);
        btnOpenGithub.setBackground(DesignSystem.box(ctx, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP, DesignSystem.CONTROL_RADIUS_DP, 1));
        btnOpenGithub.setTextColor(DesignSystem.ACCENT);
        btnOpenGithub.setOnClickListener(v -> onAction.accept("ui:open-github", "GitHub"));
        aboutCard.addView(DesignSystem.twoColRow(ctx, btnCheckUpdate, btnOpenGithub, 0));
        root.addView(aboutCard);

        addView(root);
        applyLanguage();
        applyPrivilegeEnabled();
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
        btnCheckUpdate.setEnabled(false);
        btnCheckUpdate.setAlpha(0.55f);
    }

    public void setUpdateProgress(int pct) {
        this.updateBusy = true;
        txtUpdateStatus.setText(I18n.t("正在下载更新包并校验 SHA-256: ", "Downloading & verifying SHA-256: ") + pct + "%");
        txtUpdateStatus.setTextColor(DesignSystem.ACCENT);
        btnCheckUpdate.setEnabled(false);
        btnCheckUpdate.setAlpha(0.55f);
    }

    public void setUpdateResult(ReleaseInfo info, String errorMsg) {
        this.updateBusy = false;
        btnCheckUpdate.setEnabled(true);
        btnCheckUpdate.setAlpha(1f);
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
        txtAboutMeta.setText("EdgeNode" + verLabel + "  ·  MIT  ·  AbsoluteBelial/EdgeNode");
        if (updateBusy) return;
        if (pendingRelease != null && pendingRelease.updateAvailable) {
            String note = pendingRelease.summary.isEmpty() ? "" : (" · " + pendingRelease.summary);
            txtUpdateStatus.setText(I18n.t("发现新版本 ", "New release ") + pendingRelease.tagName + note);
            txtUpdateStatus.setTextColor(DesignSystem.OK);
            btnCheckUpdate.setText(I18n.t("下载并安装 " + pendingRelease.tagName, "Update to " + pendingRelease.tagName));
            btnCheckUpdate.setBackground(DesignSystem.box(getContext(), DesignSystem.ACCENT_DEEP, DesignSystem.ACCENT, DesignSystem.CONTROL_RADIUS_DP, 1));
        } else if (pendingRelease != null && !pendingRelease.tagName.isEmpty()) {
            txtUpdateStatus.setText(I18n.t("当前已是最新版本 (" + pendingRelease.tagName + ")", "Up to date (" + pendingRelease.tagName + ")"));
            txtUpdateStatus.setTextColor(DesignSystem.TEXT_SECONDARY);
            btnCheckUpdate.setText(I18n.t("检查更新", "Check Update"));
            btnCheckUpdate.setBackground(DesignSystem.box(getContext(), DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE, DesignSystem.CONTROL_RADIUS_DP, 1));
        } else {
            txtUpdateStatus.setText(I18n.t("同步 GitHub Releases 获取新版本与校验安装包", "Fetch verified APK updates from GitHub Releases"));
            txtUpdateStatus.setTextColor(DesignSystem.TEXT_SECONDARY);
            btnCheckUpdate.setText(I18n.t("检查更新", "Check Update"));
            btnCheckUpdate.setBackground(DesignSystem.box(getContext(), DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE, DesignSystem.CONTROL_RADIUS_DP, 1));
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
                modeButtons[i].setTextColor(active ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_SECONDARY);
                modeButtons[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                modeButtons[i].setBackground(active ? activeSegBg : null);
            }
        }

        String lockStr = s.perfLock.isEmpty() ? I18n.t("自动托管", "Auto") : (I18n.t("手动锁定: ", "Locked: ") + I18n.perfMode(s.perfLock));
        String leaseStr = s.activeLeases.isEmpty() ? I18n.t("无租约", "No lease") : String.join(",", s.activeLeases);
        txtScheduleMeta.setText(String.format(Locale.US, "%s · %s · uclamp %s", lockStr, leaseStr, s.uclampMin));
        btnUnlock.setVisibility(s.perfLock.isEmpty() ? GONE : VISIBLE);
        btnUnlock.setEnabled(privilegeMode.hasRoot());
    }

    public void renderLogs(List<String> recentLogs) {
        txtLogs.setText(String.join("\n", recentLogs));
    }

    private void updateLangHighlight() {
        int activeIdx = I18n.isZh() ? 0 : 1;
        for (int i = 0; i < 2; i++) {
            boolean active = i == activeIdx;
            langButtons[i].setTextColor(active ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_SECONDARY);
            langButtons[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            langButtons[i].setBackground(active
                    ? DesignSystem.box(getContext(), DesignSystem.ACCENT_DEEP, DesignSystem.ACCENT, 8, 1)
                    : null);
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
            b.setEnabled(hasRoot);
            b.setAlpha(hasRoot ? 1f : 0.45f);
        }
        btnAuto.setEnabled(hasRoot);
        btnAuto.setAlpha(hasRoot ? 1f : 0.45f);
        for (TextView b : shellActionBtns) {
            b.setEnabled(hasShell);
            b.setAlpha(hasShell ? 1f : 0.45f);
        }
        btnUnlock.setEnabled(hasRoot);
    }

    private static LinearLayout createSegmentTrack(Context ctx) {
        LinearLayout seg = DesignSystem.row(ctx);
        seg.setBackground(DesignSystem.box(ctx, DesignSystem.BG, DesignSystem.HAIRLINE, DesignSystem.CONTROL_RADIUS_DP, 1));
        int sp = DesignSystem.dp(ctx, 4);
        seg.setPadding(sp, sp, sp, sp);
        return seg;
    }

    private static TextView createSegmentBtn(Context ctx) {
        TextView b = DesignSystem.tv(ctx, "", 12.5f, DesignSystem.TEXT_SECONDARY, false);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, DesignSystem.dp(ctx, 10), 0, DesignSystem.dp(ctx, 10));
        Motion.attachPress(b);
        return b;
    }
}
