package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.DeployOptions;
import com.op12.workstation.domain.BootstrapPlan.MirrorMode;
import com.op12.workstation.domain.BootstrapPlan.PreflightReport;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.BootstrapPlan.StackMode;
import com.op12.workstation.domain.BootstrapPlan.StepId;
import com.op12.workstation.domain.BootstrapPlan.StepStatus;
import com.op12.workstation.ui.DesignSystem.ButtonVariant;
import com.op12.workstation.util.I18n;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

public final class DeployWizardView extends LinearLayout {
    public interface Callbacks {
        void onBack();
        void onRunPreflight();
        void onStartDeploy(DeployOptions options);
        void onCancelDeploy();
        void onCleanUninstall();
        void onPasteSshKey(EditText target);
        void onCopyLogs(String logs);
        void onAuthorizePrivilege();
    }

    private static final class StepRow {
        final GradientDrawable dot;
        final TextView title;
        final TextView detail;

        StepRow(GradientDrawable dot, TextView title, TextView detail) {
            this.dot = dot;
            this.title = title;
            this.detail = detail;
        }
    }

    private final Callbacks callbacks;
    private final LinearLayout topBar, body, toggleGrid;
    private final LinearLayout[] responsiveCards;
    private final ScrollView scroll;
    private final TextView btnBack, txtTitle, txtStackBadge;
    private final TextView secPre, txtPreArch, txtPreRoot, txtPreDisk, txtPreCompanions, txtPreHw;
    private final TextView btnRecheck, btnOpenApatch;
    private final TextView secCfg, lblMirror, lblSsh;
    private final TextView[] mirrorBtns = new TextView[4];
    private final TextView togSyncthing, togDebian, togFileshare, togTermux;
    private final EditText inputSshKey;
    private final TextView btnPasteKey;
    private final TextView secPipe, btnDeploy, btnUninstall, txtLogHdr, btnCopyLog, txtLogs;
    private final ProgressBar progressBar;
    private final Map<StepId, StepRow> stepRows = new EnumMap<>(StepId.class);
    private final StringBuilder logBuf = new StringBuilder();
    private final GradientDrawable activeSegBg;

    private MirrorMode selectedMirror = MirrorMode.AUTO;
    private boolean optSyncthing = true;
    private boolean optDebian = true;
    private boolean optFileshare = false;
    private boolean optTermux = true;
    private boolean running = false;
    private boolean uninstallArmed = false;
    private int lastTopInsetPx = 0;
    private PreflightReport lastReport = null;

    public DeployWizardView(Context ctx, Callbacks callbacks) {
        super(ctx);
        this.callbacks = callbacks;
        setOrientation(VERTICAL);
        setBackgroundColor(DesignSystem.BG);
        activeSegBg = DesignSystem.activeSegmentBg(ctx);

        // Top Bar
        topBar = DesignSystem.row(ctx);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        DesignSystem.applyTopBarPadding(topBar, 0);

        btnBack = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.SURFACE, DesignSystem.HAIRLINE);
        btnBack.setOnClickListener(v -> callbacks.onBack());
        LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        topBar.addView(btnBack, bLp);

        txtTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_PRIMARY, true);
        txtTitle.setSingleLine(true);
        txtTitle.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(txtTitle, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        txtStackBadge = DesignSystem.chip(ctx, "--",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        LayoutParams sbLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        topBar.addView(txtStackBadge, sbLp);
        addView(DesignSystem.maxWidthContainer(ctx, topBar, DesignSystem.MAX_WIDTH_FORM_DP));
        addView(DesignSystem.hairline(ctx, DesignSystem.SPACE_0));

        scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        body = DesignSystem.col(ctx);

        // 1. Pre-flight Card
        secPre = DesignSystem.sectionLabel(ctx, "");
        body.addView(secPre);
        LinearLayout preCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        txtPreArch = DesignSystem.mono(ctx, "--",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.TEXT_PRIMARY, true);
        txtPreRoot = DesignSystem.mono(ctx, "--",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.TEXT_SECONDARY, true);
        txtPreDisk = DesignSystem.mono(ctx, "--",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.TEXT_SECONDARY, false);
        txtPreCompanions = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        txtPreHw = DesignSystem.mono(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ACCENT, false);

        preCard.addView(txtPreArch);
        preCard.addView(withTop(ctx, txtPreRoot, DesignSystem.SPACE_1));
        preCard.addView(withTop(ctx, txtPreDisk, DesignSystem.SPACE_1));
        preCard.addView(withTop(ctx, txtPreCompanions, DesignSystem.SPACE_2));
        preCard.addView(withTop(ctx, txtPreHw, DesignSystem.SPACE_1));

        LinearLayout preActions = DesignSystem.row(ctx);
        LayoutParams paLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        paLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        preActions.setLayoutParams(paLp);
        btnRecheck = DesignSystem.chip(ctx, "",
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnRecheck.setOnClickListener(v -> callbacks.onRunPreflight());
        LayoutParams rLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        preActions.addView(btnRecheck, rLp);

        btnOpenApatch = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnOpenApatch.setVisibility(GONE);
        btnOpenApatch.setOnClickListener(v -> callbacks.onAuthorizePrivilege());
        preActions.addView(btnOpenApatch);
        preCard.addView(preActions);
        body.addView(preCard);

        // 2. Module & Mirror Configuration Card
        secCfg = DesignSystem.sectionLabel(ctx, "");
        body.addView(secCfg);
        LinearLayout cfgCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);

        lblMirror = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, true);
        cfgCard.addView(lblMirror);
        LinearLayout mTrack = DesignSystem.segmentTrack(ctx);
        MirrorMode[] modes = MirrorMode.values();
        for (int i = 0; i < 4; i++) {
            final MirrorMode mm = modes[i];
            TextView b = DesignSystem.segmentBtn(ctx, true);
            b.setOnClickListener(v -> {
                if (!running) {
                    selectedMirror = mm;
                    updateMirrorStyle();
                }
            });
            mirrorBtns[i] = b;
            mTrack.addView(b, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        cfgCard.addView(withTop(ctx, mTrack, DesignSystem.SPACE_2));

        togSyncthing = createToggleChip(ctx, () -> { optSyncthing = !optSyncthing; updateToggleStyles(); });
        togDebian = createToggleChip(ctx, () -> { optDebian = !optDebian; updateToggleStyles(); });
        togFileshare = createToggleChip(ctx, () -> { optFileshare = !optFileshare; updateToggleStyles(); });
        togTermux = createToggleChip(ctx, () -> { optTermux = !optTermux; updateToggleStyles(); });

        toggleGrid = DesignSystem.col(ctx);
        LayoutParams tgLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tgLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        tgLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        cfgCard.addView(toggleGrid, tgLp);

        lblSsh = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, true);
        cfgCard.addView(lblSsh);
        LinearLayout sshRow = DesignSystem.row(ctx);
        sshRow.setGravity(Gravity.CENTER_VERTICAL);
        inputSshKey = DesignSystem.input(ctx, "ssh-ed25519 AAAA... (optional)", true);
        LayoutParams skLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        skLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        sshRow.addView(inputSshKey, skLp);

        btnPasteKey = DesignSystem.btn(ctx, "", ButtonVariant.TINTED);
        btnPasteKey.setOnClickListener(v -> callbacks.onPasteSshKey(inputSshKey));
        sshRow.addView(btnPasteKey);
        cfgCard.addView(withTop(ctx, sshRow, DesignSystem.SPACE_2));
        body.addView(cfgCard);

        // 3. Deployment Pipeline Card
        secPipe = DesignSystem.sectionLabel(ctx, "");
        body.addView(secPipe);
        LinearLayout pipeCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);

        btnDeploy = DesignSystem.btn(ctx, "", ButtonVariant.PRIMARY);
        btnDeploy.setOnClickListener(v -> {
            if (running) {
                callbacks.onCancelDeploy();
            } else {
                uninstallArmed = false;
                updateUninstallLabel();
                resetSteps();
                callbacks.onStartDeploy(new DeployOptions(
                        optSyncthing, optDebian, optFileshare, optTermux,
                        selectedMirror, inputSshKey.getText().toString()));
            }
        });
        pipeCard.addView(btnDeploy);

        progressBar = DesignSystem.bar(ctx, DesignSystem.ACCENT);
        pipeCard.addView(progressBar);

        for (StepId id : BootstrapPlan.orderedSteps()) {
            LinearLayout row = DesignSystem.row(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(DesignSystem.dp(ctx, DesignSystem.CONTROL_SM_DP));
            row.setPadding(0, DesignSystem.dp(ctx, DesignSystem.SPACE_2), 0, DesignSystem.dp(ctx, DesignSystem.SPACE_2));

            GradientDrawable dotBg = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
            View dot = new View(ctx);
            dot.setBackground(dotBg);
            dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams dLp = new LayoutParams(
                    DesignSystem.dp(ctx, DesignSystem.DOT_DP), DesignSystem.dp(ctx, DesignSystem.DOT_DP));
            dLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
            row.addView(dot, dLp);

            TextView title = DesignSystem.tv(ctx, id.title(),
                    DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, false);
            row.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView detail = DesignSystem.mono(ctx, "--",
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
            detail.setMaxWidth(DesignSystem.dp(ctx, 144));
            detail.setSingleLine(true);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams dtLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dtLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            row.addView(detail, dtLp);

            stepRows.put(id, new StepRow(dotBg, title, detail));
            pipeCard.addView(row);
        }
        body.addView(pipeCard);

        // 4. Live Log Card
        LinearLayout logCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        LinearLayout lHdr = DesignSystem.row(ctx);
        lHdr.setGravity(Gravity.CENTER_VERTICAL);
        txtLogHdr = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.ACCENT, true);
        lHdr.addView(txtLogHdr, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnCopyLog = DesignSystem.textAction(ctx, "", DesignSystem.ACCENT);
        btnCopyLog.setOnClickListener(v -> callbacks.onCopyLogs(logBuf.toString()));
        lHdr.addView(btnCopyLog);
        logCard.addView(lHdr);

        txtLogs = DesignSystem.consoleBox(ctx);
        txtLogs.setTextColor(DesignSystem.TEXT_SECONDARY);
        logCard.addView(withTop(ctx, txtLogs, DesignSystem.SPACE_2));
        body.addView(logCard);

        // 5. Safe Uninstall Footer (2-tap confirm, preserves /sdcard/Workstation)
        btnUninstall = DesignSystem.btn(ctx, "", ButtonVariant.DANGER);
        btnUninstall.setOnClickListener(v -> {
            if (running) return;
            if (!uninstallArmed) {
                uninstallArmed = true;
                updateUninstallLabel();
            } else {
                uninstallArmed = false;
                updateUninstallLabel();
                callbacks.onCleanUninstall();
            }
        });
        body.addView(btnUninstall);

        responsiveCards = new LinearLayout[]{preCard, cfgCard, pipeCard, logCard};

        scroll.addView(DesignSystem.maxWidthContainer(ctx, body, DesignSystem.MAX_WIDTH_FORM_DP));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        applyResponsiveLayout();
        applyLanguage();
        updateMirrorStyle();
        updateToggleStyles();
    }

    public void applySystemTopInset(int topPx) {
        lastTopInsetPx = topPx;
        DesignSystem.applyTopBarPadding(topBar, topPx);
    }

    public void applyResponsiveLayout() {
        Context ctx = getContext();
        DesignSystem.applyTopBarPadding(topBar, lastTopInsetPx);
        DesignSystem.applyPagePadding(body);
        int padPx = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        for (LinearLayout c : responsiveCards) {
            c.setPadding(padPx, padPx, padPx, padPx);
        }
        DesignSystem.populateAdaptiveGrid(ctx, toggleGrid,
                Arrays.asList(togSyncthing, togDebian, togFileshare, togTermux),
                2, 4, 4, DesignSystem.SPACE_2, DesignSystem.SPACE_2);
    }

    public void applyLanguage() {
        btnBack.setText(I18n.t("‹ 控制台", "‹ Console"));
        btnBack.setContentDescription(I18n.t("返回控制台", "Back to console"));
        txtTitle.setText(I18n.t("一键部署中心", "Provisioning Center"));
        secPre.setText(I18n.t("1. 环境预检与硬件识别", "1. PRE-FLIGHT & HARDWARE"));
        secCfg.setText(I18n.t("2. 模块选择与源配置", "2. MODULES & MIRROR"));
        secPipe.setText(I18n.t("3. 事务性部署流水线", "3. DEPLOYMENT PIPELINE"));
        lblMirror.setText(I18n.t("下载镜像源（支持离线包导入）", "Download Source (Offline .tar.xz Supported)"));
        lblSsh.setText(I18n.t("SSH 公钥（可选，留空可在部署后添加）", "SSH Public Key (Optional)"));
        btnRecheck.setText(I18n.t("重新预检", "Re-Check"));
        btnOpenApatch.setText(I18n.t("打开 Root 授权", "Open APatch"));
        btnPasteKey.setText(I18n.t("粘贴", "Paste"));
        txtLogHdr.setText(I18n.t("部署实时日志", "LIVE DEPLOYMENT LOG"));
        btnCopyLog.setText(I18n.t("复制日志", "Copy Log"));

        MirrorMode[] modes = MirrorMode.values();
        for (int i = 0; i < 4; i++) mirrorBtns[i].setText(modes[i].label());
        for (Map.Entry<StepId, StepRow> e : stepRows.entrySet()) {
            e.getValue().title.setText(e.getKey().title());
        }
        updateToggleStyles();
        updateDeployButton();
        updateUninstallLabel();
        if (lastReport != null) renderPreflight(lastReport);
    }

    public void renderPreflight(PreflightReport r) {
        this.lastReport = r;
        txtStackBadge.setText(r.stackMode.label());
        txtStackBadge.setTextColor(r.stackMode == StackMode.NONE ? DesignSystem.WARN : DesignSystem.OK);

        txtPreArch.setText(String.format(Locale.US, "ABI: %s (%s) · Android %s",
                r.abi, r.arm64Ok ? "OK" : "UNSUPPORTED", r.androidVersion));
        txtPreArch.setTextColor(r.arm64Ok ? DesignSystem.TEXT_PRIMARY : DesignSystem.ERR);

        txtPreRoot.setText(I18n.t("提权通道: ", "Privilege: ") + r.privilegeDetail);
        txtPreRoot.setTextColor(r.privilegeMode.hasShell()
                ? (r.privilegeMode == PrivilegeMode.ROOT ? DesignSystem.OK : DesignSystem.ACCENT)
                : DesignSystem.ERR);
        btnOpenApatch.setText(r.shizukuAlive
                ? I18n.t("授权 Shizuku", "Authorize Shizuku")
                : I18n.t("打开 Root / Shizuku", "Open Root / Shizuku"));
        btnOpenApatch.setVisibility(r.privilegeMode.hasShell() ? GONE : VISIBLE);

        txtPreDisk.setText(String.format(Locale.US,
                I18n.t("可用空间: %.1f GB (%s) · 离线包: %s", "Free /data: %.1f GB (%s) · Local pkg: %s"),
                r.freeStorageGb, r.storageOk ? "OK" : "<2GB",
                r.localDebianArchive.isEmpty() ? I18n.t("无", "None") : "Found"));

        txtPreCompanions.setText(String.format(Locale.US,
                I18n.t("伴生应用: Termux[%s] · Obsidian[%s] · Tailscale[%s]",
                        "Companions: Termux[%s] · Obsidian[%s] · Tailscale[%s]"),
                r.termuxInstalled ? "OK" : "--",
                r.obsidianInstalled ? "OK" : "--",
                r.tailscaleInstalled ? "OK" : "--"));

        txtPreHw.setVisibility(r.hardwareSummary.isEmpty() ? GONE : VISIBLE);
        txtPreHw.setText(I18n.t("硬件档案: ", "Hardware: ") + r.hardwareSummary);
        updateDeployButton();
    }

    public void setRunning(boolean running) {
        this.running = running;
        updateDeployButton();
        DesignSystem.setEnabledVisual(btnUninstall, !running);
    }

    public void updateStep(StepId id, StepStatus status, int overallPct, String detail) {
        Motion.animateProgress(progressBar, overallPct);
        StepRow row = stepRows.get(id);
        if (row == null) return;
        int color = switch (status) {
            case PENDING -> DesignSystem.TEXT_TERTIARY;
            case RUNNING -> DesignSystem.ACCENT;
            case DONE -> DesignSystem.OK;
            case SKIPPED -> DesignSystem.WARN;
            case FAILED -> DesignSystem.ERR;
        };
        row.dot.setColor(color);
        row.detail.setText(detail == null || detail.isEmpty() ? status.name() : detail);
        row.detail.setTextColor(color);
    }

    public void appendLog(String line) {
        if (logBuf.length() > 12000) {
            logBuf.delete(0, 4000);
        }
        logBuf.append(line).append('\n');
        txtLogs.setText(logBuf.toString().trim());
    }

    public void clearLogs() {
        logBuf.setLength(0);
        txtLogs.setText("");
    }

    private void resetSteps() {
        clearLogs();
        Motion.animateProgress(progressBar, 0);
        for (StepRow r : stepRows.values()) {
            r.dot.setColor(DesignSystem.TEXT_TERTIARY);
            r.detail.setText("--");
            r.detail.setTextColor(DesignSystem.TEXT_TERTIARY);
        }
    }

    private void updateDeployButton() {
        if (running) {
            btnDeploy.setText(I18n.t("部署进行中（点击取消）", "Deploying... (Tap to Cancel)"));
            btnDeploy.setBackground(DesignSystem.interactiveBox(getContext(),
                    DesignSystem.SURFACE_ELEVATED, DesignSystem.SURFACE_PRESSED,
                    DesignSystem.WARN, DesignSystem.RADIUS_MD));
            btnDeploy.setTextColor(DesignSystem.WARN);
            DesignSystem.setEnabledVisual(btnDeploy, true);
            return;
        }
        boolean ready = lastReport == null || lastReport.readyToDeploy();
        boolean existing = lastReport != null && lastReport.stackMode != StackMode.NONE;
        boolean shizukuOnly = lastReport != null && lastReport.privilegeMode == PrivilegeMode.SHIZUKU;
        if (shizukuOnly) {
            btnDeploy.setText(existing
                    ? I18n.t("增量修复 Shizuku 免 Root 服务栈", "Repair Shizuku Non-Root Stack")
                    : I18n.t("一键部署 Shizuku 免 Root 服务栈", "One-Tap Deploy via Shizuku (Non-Root)"));
        } else {
            btnDeploy.setText(existing
                    ? I18n.t("增量部署 / 修复与升级全部服务", "Deploy / Repair & Upgrade Services")
                    : I18n.t("一键部署全部服务（全新初始化）", "One-Tap Deploy All Services"));
        }
        DesignSystem.applyButtonStyle(btnDeploy, ButtonVariant.PRIMARY);
        DesignSystem.setEnabledVisual(btnDeploy, ready);
    }

    private void updateUninstallLabel() {
        btnUninstall.setText(uninstallArmed
                ? I18n.t("再次点击确认卸载 /data/adb/edgenode（保留用户文件）", "Tap Again to Confirm Clean Uninstall (Keeps User Data)")
                : I18n.t("安全卸载 EdgeNode 通用栈（保留 /sdcard/Workstation）", "Clean Uninstall EdgeNode Stack (Preserves User Files)"));
    }

    private void updateMirrorStyle() {
        MirrorMode[] modes = MirrorMode.values();
        for (int i = 0; i < 4; i++) {
            boolean active = modes[i] == selectedMirror;
            mirrorBtns[i].setSelected(active);
            mirrorBtns[i].setTextColor(active ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_SECONDARY);
            mirrorBtns[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            mirrorBtns[i].setBackground(active ? activeSegBg : null);
        }
    }

    private void updateToggleStyles() {
        styleToggle(togSyncthing, optSyncthing, I18n.t("Syncthing 同步", "Syncthing"));
        styleToggle(togDebian, optDebian, I18n.t("Debian + SSH", "Debian + SSH"));
        styleToggle(togFileshare, optFileshare, I18n.t("自启 FileShare", "Auto FileShare"));
        styleToggle(togTermux, optTermux, I18n.t("Termux 硬编桥", "Termux Codec"));
    }

    private void styleToggle(TextView tv, boolean on, String label) {
        tv.setSelected(on);
        tv.setText((on ? "[ON] " : "[OFF] ") + label);
        tv.setTextColor(on ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_TERTIARY);
        tv.setBackground(DesignSystem.interactiveBox(getContext(),
                on ? DesignSystem.ACCENT_TINT : DesignSystem.BG,
                DesignSystem.SURFACE_PRESSED,
                on ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE,
                DesignSystem.RADIUS_MD));
    }

    private TextView createToggleChip(Context ctx, Runnable onToggle) {
        TextView tv = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(DesignSystem.dp(ctx, DesignSystem.CONTROL_MD_DP));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(DesignSystem.dp(ctx, DesignSystem.SPACE_3), DesignSystem.dp(ctx, DesignSystem.SPACE_2),
                DesignSystem.dp(ctx, DesignSystem.SPACE_3), DesignSystem.dp(ctx, DesignSystem.SPACE_2));
        tv.setFocusable(true);
        Motion.attachPress(tv);
        tv.setOnClickListener(v -> {
            if (!running) onToggle.run();
        });
        return tv;
    }

    private static View withTop(Context ctx, View v, int topDp) {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = DesignSystem.dp(ctx, topDp);
        v.setLayoutParams(lp);
        return v;
    }
}
