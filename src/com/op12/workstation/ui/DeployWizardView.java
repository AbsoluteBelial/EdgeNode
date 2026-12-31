package com.op12.workstation.ui;

import android.content.Context;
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
import com.op12.workstation.domain.PrivacyRedactor;
import com.op12.workstation.ui.DesignSystem.ButtonVariant;
import com.op12.workstation.util.I18n;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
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
    private final LinearLayout topBar, body, preActions, toggleGrid, logCard, dangerCard;
    private final LinearLayout[] responsiveCards;
    private final ScrollView scroll;
    private final TextView btnBack, txtTitle, txtStackBadge;
    private final TextView secPre, txtPreArch, txtPreRoot, txtPreDisk, txtPreCompanions, txtPreHw;
    private final TextView btnRecheck, btnOpenApatch;
    private final TextView secCfg, lblMirror, lblSsh;
    private final SegmentedControl mirrorControl;
    private final TextView togSyncthing, togDebian, togFileshare, togTermux;
    private final EditText inputSshKey;
    private final TextView btnPasteKey;
    private final TextView secPipe, btnDeploy, secDanger, txtDangerNote, btnUninstall, txtLogHdr, btnCopyLog, txtLogs;
    private final ProgressBar progressBar;
    private final Map<StepId, StepRow> stepRows = new EnumMap<>(StepId.class);
    private final StringBuilder logBuf = new StringBuilder();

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

        // Top Bar
        topBar = DesignSystem.row(ctx);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        DesignSystem.applyTopBarPadding(topBar, 0);

        btnBack = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT_DEEP, DesignSystem.SURFACE, DesignSystem.BORDER_SUBTLE);
        btnBack.setOnClickListener(v -> {
            if (uninstallArmed) {
                uninstallArmed = false;
                updateUninstallLabel();
            }
            callbacks.onBack();
        });
        LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        topBar.addView(btnBack, bLp);

        txtTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_PRIMARY, true);
        txtTitle.setMaxLines(2);
        txtTitle.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(txtTitle, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        txtStackBadge = DesignSystem.statusPill(ctx, "--", DesignSystem.ACCENT);
        LayoutParams sbLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        topBar.addView(txtStackBadge, sbLp);
        addView(DesignSystem.maxWidthContainer(ctx, topBar, DesignSystem.MAX_WIDTH_FORM_DP));
        addView(DesignSystem.hairline(ctx, DesignSystem.SPACE_0));

        scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        body = DesignSystem.col(ctx);

        // 1. Pre-flight Inspection Card (Read-Only Diagnostic Gate)
        secPre = DesignSystem.sectionLabel(ctx, "");
        body.addView(secPre);
        LinearLayout preCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        txtPreArch = DesignSystem.mono(ctx, "--",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.TEXT_PRIMARY, true);
        txtPreRoot = DesignSystem.tnum(ctx, "--",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.TEXT_SECONDARY, true);
        txtPreDisk = DesignSystem.tnum(ctx, "--",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.TEXT_SECONDARY, false);
        txtPreCompanions = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        txtPreHw = DesignSystem.tnum(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ACCENT, false);

        preCard.addView(txtPreArch);
        preCard.addView(DesignSystem.withTop(ctx, txtPreRoot, DesignSystem.SPACE_1));
        preCard.addView(DesignSystem.withTop(ctx, txtPreDisk, DesignSystem.SPACE_1));
        preCard.addView(DesignSystem.withTop(ctx, txtPreCompanions, DesignSystem.SPACE_2));
        preCard.addView(DesignSystem.withTop(ctx, txtPreHw, DesignSystem.SPACE_1));

        preCard.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_3));

        preActions = DesignSystem.row(ctx);
        btnRecheck = DesignSystem.btn(ctx, "", ButtonVariant.SECONDARY);
        btnRecheck.setOnClickListener(v -> callbacks.onRunPreflight());
        btnOpenApatch = DesignSystem.btn(ctx, "", ButtonVariant.TINTED);
        btnOpenApatch.setVisibility(GONE);
        btnOpenApatch.setOnClickListener(v -> callbacks.onAuthorizePrivilege());
        preCard.addView(preActions);
        body.addView(preCard);

        // 2. Module & Mirror Configuration Card (Routine Setup)
        secCfg = DesignSystem.sectionLabel(ctx, "");
        body.addView(secCfg);
        LinearLayout cfgCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);

        lblMirror = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, true);
        cfgCard.addView(lblMirror);
        MirrorMode[] modes = MirrorMode.values();
        mirrorControl = new SegmentedControl(ctx, modes.length, true, idx -> {
            if (!running) {
                selectedMirror = modes[idx];
            }
        });
        cfgCard.addView(DesignSystem.withTop(ctx, mirrorControl, DesignSystem.SPACE_2));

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
        cfgCard.addView(DesignSystem.withTop(ctx, sshRow, DesignSystem.SPACE_2));
        body.addView(cfgCard);

        // 3. Deployment Pipeline Card (Privileged Provisioning)
        secPipe = DesignSystem.sectionLabel(ctx, "");
        body.addView(secPipe);
        LinearLayout pipeCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);

        btnDeploy = DesignSystem.btn(ctx, "", ButtonVariant.PRIMARY);
        btnDeploy.setMaxLines(4);
        btnDeploy.setEllipsize(null);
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

        List<StepId> steps = BootstrapPlan.orderedSteps();
        for (int i = 0; i < steps.size(); i++) {
            StepId id = steps.get(i);
            if (i > 0) {
                pipeCard.addView(DesignSystem.hairline(ctx, DesignSystem.DOT_DP + DesignSystem.SPACE_3));
            }
            LinearLayout row = DesignSystem.row(ctx);
            row.setGravity(Gravity.TOP);
            row.setMinimumHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            row.setPadding(0, DesignSystem.dp(ctx, DesignSystem.SPACE_2), 0, DesignSystem.dp(ctx, DesignSystem.SPACE_2));

            GradientDrawable dotBg = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
            View dot = new View(ctx);
            dot.setBackground(dotBg);
            dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams dLp = new LayoutParams(
                    DesignSystem.dp(ctx, DesignSystem.DOT_DP), DesignSystem.dp(ctx, DesignSystem.DOT_DP));
            dLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
            dLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            row.addView(dot, dLp);

            LinearLayout textCol = DesignSystem.col(ctx);
            TextView title = DesignSystem.tv(ctx, id.title(),
                    DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, false);
            textCol.addView(title);

            TextView detail = DesignSystem.tnum(ctx, "--",
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
            detail.setMaxLines(3);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams dtLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dtLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_05);
            textCol.addView(detail, dtLp);

            row.addView(textCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            stepRows.put(id, new StepRow(dotBg, title, detail));
            pipeCard.addView(row);
        }
        body.addView(pipeCard);

        // 4. Live Redacted Log Card
        logCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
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
        logCard.addView(DesignSystem.withTop(ctx, txtLogs, DesignSystem.SPACE_2));
        body.addView(logCard);

        // 5. Isolated Danger Zone (2-tap confirm, preserves /sdcard/Workstation, hidden on LEGACY_OP12)
        secDanger = DesignSystem.sectionLabel(ctx, "");
        secDanger.setTextColor(DesignSystem.ERR);
        body.addView(secDanger);

        dangerCard = DesignSystem.card(ctx, DesignSystem.SPACE_0);
        dangerCard.setBackground(DesignSystem.box(ctx,
                DesignSystem.ERR_TINT, DesignSystem.ERR_BORDER, DesignSystem.RADIUS_LG, DesignSystem.HAIRLINE_DP));

        txtDangerNote = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_PRIMARY, false);
        LinearLayout.LayoutParams dnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dnLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        dangerCard.addView(txtDangerNote, dnLp);

        btnUninstall = DesignSystem.btn(ctx, "", ButtonVariant.DANGER);
        btnUninstall.setMaxLines(4);
        btnUninstall.setEllipsize(null);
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
        dangerCard.addView(btnUninstall, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(dangerCard);

        responsiveCards = new LinearLayout[]{preCard, cfgCard, pipeCard, logCard, dangerCard};

        scroll.addView(DesignSystem.maxWidthContainer(ctx, body, DesignSystem.MAX_WIDTH_FORM_DP));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        applyResponsiveLayout();
        applyLanguage();
        mirrorControl.setSelectedIndex(0, false);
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
        rebuildPreActions();
        DesignSystem.populateAdaptiveGrid(ctx, toggleGrid,
                Arrays.asList(togSyncthing, togDebian, togFileshare, togTermux),
                2, 4, 4, DesignSystem.SPACE_2, DesignSystem.SPACE_2);
    }

    private void rebuildPreActions() {
        Context ctx = getContext();
        detach(btnRecheck);
        detach(btnOpenApatch);
        preActions.removeAllViews();

        boolean authVisible = btnOpenApatch.getVisibility() == VISIBLE;
        boolean stack = ctx.getResources().getConfiguration().fontScale >= 1.25f
                || ctx.getResources().getConfiguration().screenWidthDp < 380;

        if (!authVisible) {
            preActions.setOrientation(HORIZONTAL);
            preActions.addView(btnRecheck, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else if (stack) {
            preActions.setOrientation(VERTICAL);
            preActions.addView(btnRecheck, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LayoutParams aLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            preActions.addView(btnOpenApatch, aLp);
        } else {
            preActions.setOrientation(HORIZONTAL);
            LayoutParams rLp = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            rLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            preActions.addView(btnRecheck, rLp);
            preActions.addView(btnOpenApatch, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
    }

    public void applyLanguage() {
        btnBack.setText(I18n.t("‹ 控制台", "‹ Console"));
        btnBack.setContentDescription(I18n.t("返回控制台", "Back to console"));
        txtTitle.setText(I18n.t("一键部署中心", "Provisioning Center"));
        secPre.setText(I18n.t("只读环境预检", "Pre-flight inspection"));
        secCfg.setText(I18n.t("模块选择与镜像源", "Modules & mirror"));
        secPipe.setText(I18n.t("事务性部署流水线", "Deployment pipeline"));
        secDanger.setText(I18n.t("危险与卸载操作", "Danger zone"));
        txtDangerNote.setText(I18n.t(
                "仅清理 EdgeNode 通用运行栈，保留 /sdcard/Workstation 全部用户文件；需二次点击确认。",
                "Removes only the EdgeNode universal stack while preserving /sdcard/Workstation user files. Requires two taps to confirm."));
        lblMirror.setText(I18n.t("下载镜像源（支持离线包导入）", "Download source (offline .tar.xz supported)"));
        lblSsh.setText(I18n.t("SSH 公钥（可选，留空可在部署后添加）", "SSH public key (optional)"));
        btnRecheck.setText(I18n.t("重新预检", "Re-check"));
        btnOpenApatch.setText(I18n.t("打开 Root 授权", "Open APatch"));
        btnPasteKey.setText(I18n.t("粘贴", "Paste"));
        txtLogHdr.setText(I18n.t("部署实时日志", "Live deployment log"));
        btnCopyLog.setText(I18n.t("复制日志", "Copy Log"));

        MirrorMode[] modes = MirrorMode.values();
        String[] labels = new String[modes.length];
        for (int i = 0; i < modes.length; i++) labels[i] = modes[i].label();
        mirrorControl.setLabels(labels);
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
        rebuildPreActions();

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
        txtPreHw.setText(I18n.t("保护策略: ", "Thermal profile: ") + r.hardwareSummary);
        updateDeployButton();
    }

    public void setRunning(boolean running) {
        this.running = running;
        mirrorControl.setInteractive(!running);
        for (TextView t : new TextView[]{togSyncthing, togDebian, togFileshare, togTermux}) {
            DesignSystem.setEnabledVisual(t, !running);
        }
        if (running && uninstallArmed) {
            uninstallArmed = false;
            updateUninstallLabel();
        }
        updateDeployButton();
        DesignSystem.setEnabledVisual(btnUninstall, !running && lastReport != null && lastReport.canUninstall());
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
        row.detail.setText(detail == null || detail.isEmpty() ? status.name() : PrivacyRedactor.redactText(detail));
        row.detail.setTextColor(color);
    }

    public void appendLog(String line) {
        if (logBuf.length() > 12000) {
            logBuf.delete(0, 4000);
        }
        logBuf.append(PrivacyRedactor.redactText(line == null ? "" : line)).append('\n');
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
                    DesignSystem.WARN_TINT, DesignSystem.SURFACE_PRESSED,
                    DesignSystem.WARN_BORDER, DesignSystem.RADIUS_MD));
            btnDeploy.setTextColor(DesignSystem.WARN);
            DesignSystem.setEnabledVisual(btnDeploy, true);
            return;
        }
        boolean ready = lastReport != null && lastReport.readyToDeploy();
        boolean dedicated = lastReport != null && lastReport.stackMode == StackMode.LEGACY_OP12;
        DesignSystem.setEnabledVisual(btnUninstall, lastReport != null && lastReport.canUninstall());
        secDanger.setVisibility(dedicated ? GONE : VISIBLE);
        dangerCard.setVisibility(dedicated ? GONE : VISIBLE);
        ((LinearLayout.LayoutParams) logCard.getLayoutParams()).bottomMargin =
                DesignSystem.dp(getContext(), dedicated ? DesignSystem.SPACE_0 : DesignSystem.SPACE_6);

        if (dedicated) {
            btnDeploy.setText(I18n.t("已检测到专用运行栈（受保护）· 无需重复部署", "Dedicated runtime protected · no deployment needed"));
            DesignSystem.applyButtonStyle(btnDeploy, ButtonVariant.SECONDARY);
            DesignSystem.setEnabledVisual(btnDeploy, false);
            return;
        }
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

    private void updateToggleStyles() {
        styleToggle(togSyncthing, optSyncthing, I18n.t("Syncthing 同步", "Syncthing"));
        styleToggle(togDebian, optDebian, I18n.t("Debian + SSH", "Debian + SSH"));
        styleToggle(togFileshare, optFileshare, I18n.t("自启 FileShare", "Auto FileShare"));
        styleToggle(togTermux, optTermux, I18n.t("Termux 硬编桥", "Termux Codec"));
    }

    private void styleToggle(TextView tv, boolean on, String label) {
        tv.setSelected(on);
        tv.setText((on ? "✓ " : "○ ") + label);
        tv.setContentDescription(label + ", " + (on ? I18n.t("已启用", "enabled") : I18n.t("未启用", "disabled")));
        tv.setTextColor(on ? DesignSystem.ACCENT_DEEP : DesignSystem.TEXT_SECONDARY);
        tv.setBackground(DesignSystem.interactiveBox(getContext(),
                on ? DesignSystem.ACCENT_TINT : DesignSystem.SURFACE_ELEVATED,
                DesignSystem.SURFACE_PRESSED,
                on ? DesignSystem.blendOver(DesignSystem.ACCENT_TINT, DesignSystem.ACCENT, 0.32f) : DesignSystem.BORDER_SUBTLE,
                DesignSystem.RADIUS_MD));
    }

    private TextView createToggleChip(Context ctx, Runnable onToggle) {
        TextView tv = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(DesignSystem.dp(ctx, DesignSystem.CONTROL_MD_DP));
        tv.setMaxLines(2);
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

    private static void detach(View v) {
        if (v.getParent() instanceof ViewGroup vg) {
            vg.removeView(v);
        }
    }
}
