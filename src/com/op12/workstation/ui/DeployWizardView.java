package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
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
import com.op12.workstation.util.I18n;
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
    private final LinearLayout topBar;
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
    private PreflightReport lastReport = null;

    public DeployWizardView(Context ctx, Callbacks callbacks) {
        super(ctx);
        this.callbacks = callbacks;
        setOrientation(VERTICAL);
        setBackgroundColor(DesignSystem.BG);
        activeSegBg = DesignSystem.box(ctx, DesignSystem.ACCENT_DEEP, DesignSystem.ACCENT, 8, 1);

        // Top Bar
        topBar = DesignSystem.row(ctx);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        int g = DesignSystem.dp(ctx, DesignSystem.GUTTER_DP);
        topBar.setPadding(g, DesignSystem.dp(ctx, 12), g, DesignSystem.dp(ctx, 10));

        btnBack = DesignSystem.chip(ctx, "", DesignSystem.ACCENT, DesignSystem.SURFACE, DesignSystem.HAIRLINE);
        btnBack.setOnClickListener(v -> callbacks.onBack());
        LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.rightMargin = DesignSystem.dp(ctx, 12);
        topBar.addView(btnBack, bLp);

        txtTitle = DesignSystem.tv(ctx, "", 16f, DesignSystem.TEXT_PRIMARY, true);
        topBar.addView(txtTitle, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        txtStackBadge = DesignSystem.chip(ctx, "--", DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        topBar.addView(txtStackBadge);
        addView(topBar);
        addView(DesignSystem.hairline(ctx, 0));

        scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout body = DesignSystem.col(ctx);
        body.setPadding(g, DesignSystem.dp(ctx, 12), g, DesignSystem.dp(ctx, 28));

        // 1. Pre-flight Card
        secPre = DesignSystem.sectionLabel(ctx, "");
        body.addView(secPre);
        LinearLayout preCard = DesignSystem.card(ctx, 14, 14);
        txtPreArch = DesignSystem.mono(ctx, "--", 12f, DesignSystem.TEXT_PRIMARY, true);
        txtPreRoot = DesignSystem.mono(ctx, "--", 12f, DesignSystem.TEXT_SECONDARY, true);
        txtPreDisk = DesignSystem.mono(ctx, "--", 12f, DesignSystem.TEXT_SECONDARY, false);
        txtPreCompanions = DesignSystem.tv(ctx, "--", 11.5f, DesignSystem.TEXT_SECONDARY, false);
        txtPreHw = DesignSystem.mono(ctx, "", 11f, DesignSystem.ACCENT, false);

        preCard.addView(txtPreArch);
        preCard.addView(withTop(ctx, txtPreRoot, 4));
        preCard.addView(withTop(ctx, txtPreDisk, 4));
        preCard.addView(withTop(ctx, txtPreCompanions, 6));
        preCard.addView(withTop(ctx, txtPreHw, 4));

        LinearLayout preActions = DesignSystem.row(ctx);
        LayoutParams paLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        paLp.topMargin = DesignSystem.dp(ctx, 10);
        preActions.setLayoutParams(paLp);
        btnRecheck = DesignSystem.chip(ctx, "", DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnRecheck.setOnClickListener(v -> callbacks.onRunPreflight());
        LayoutParams rLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.rightMargin = DesignSystem.dp(ctx, 8);
        preActions.addView(btnRecheck, rLp);

        btnOpenApatch = DesignSystem.chip(ctx, "", DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnOpenApatch.setVisibility(GONE);
        btnOpenApatch.setOnClickListener(v -> callbacks.onAuthorizePrivilege());
        preActions.addView(btnOpenApatch);
        preCard.addView(preActions);
        body.addView(preCard);

        // 2. Module & Mirror Configuration Card
        secCfg = DesignSystem.sectionLabel(ctx, "");
        body.addView(secCfg);
        LinearLayout cfgCard = DesignSystem.card(ctx, 14, 14);

        lblMirror = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_TERTIARY, true);
        cfgCard.addView(lblMirror);
        LinearLayout mTrack = DesignSystem.row(ctx);
        mTrack.setBackground(DesignSystem.box(ctx, DesignSystem.BG, DesignSystem.HAIRLINE, DesignSystem.CONTROL_RADIUS_DP, 1));
        int sp = DesignSystem.dp(ctx, 4);
        mTrack.setPadding(sp, sp, sp, sp);
        MirrorMode[] modes = MirrorMode.values();
        for (int i = 0; i < 4; i++) {
            final MirrorMode mm = modes[i];
            TextView b = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_SECONDARY, false);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, DesignSystem.dp(ctx, 8), 0, DesignSystem.dp(ctx, 8));
            Motion.attachPress(b);
            b.setOnClickListener(v -> {
                if (!running) {
                    selectedMirror = mm;
                    updateMirrorStyle();
                }
            });
            mirrorBtns[i] = b;
            mTrack.addView(b, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        cfgCard.addView(withTop(ctx, mTrack, 6));

        togSyncthing = createToggleChip(ctx, () -> { optSyncthing = !optSyncthing; updateToggleStyles(); });
        togDebian = createToggleChip(ctx, () -> { optDebian = !optDebian; updateToggleStyles(); });
        togFileshare = createToggleChip(ctx, () -> { optFileshare = !optFileshare; updateToggleStyles(); });
        togTermux = createToggleChip(ctx, () -> { optTermux = !optTermux; updateToggleStyles(); });

        LinearLayout tgRow1 = DesignSystem.twoColRow(ctx, togSyncthing, togDebian, 8);
        ((LayoutParams) tgRow1.getLayoutParams()).topMargin = DesignSystem.dp(ctx, 12);
        cfgCard.addView(tgRow1);
        cfgCard.addView(DesignSystem.twoColRow(ctx, togFileshare, togTermux, 12));

        lblSsh = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_TERTIARY, true);
        cfgCard.addView(lblSsh);
        LinearLayout sshRow = DesignSystem.row(ctx);
        sshRow.setGravity(Gravity.CENTER_VERTICAL);
        inputSshKey = new EditText(ctx);
        inputSshKey.setHint("ssh-ed25519 AAAA... (optional)");
        inputSshKey.setHintTextColor(DesignSystem.TEXT_TERTIARY);
        inputSshKey.setTextColor(DesignSystem.TEXT_PRIMARY);
        inputSshKey.setTextSize(11.5f);
        inputSshKey.setTypeface(Typeface.MONOSPACE);
        inputSshKey.setSingleLine(true);
        inputSshKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        inputSshKey.setBackground(DesignSystem.box(ctx, DesignSystem.BG, DesignSystem.BORDER_SUBTLE, 8, 1));
        inputSshKey.setPadding(DesignSystem.dp(ctx, 10), DesignSystem.dp(ctx, 8), DesignSystem.dp(ctx, 10), DesignSystem.dp(ctx, 8));
        LayoutParams skLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        skLp.rightMargin = DesignSystem.dp(ctx, 8);
        sshRow.addView(inputSshKey, skLp);

        btnPasteKey = DesignSystem.chip(ctx, "", DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnPasteKey.setOnClickListener(v -> callbacks.onPasteSshKey(inputSshKey));
        sshRow.addView(btnPasteKey);
        cfgCard.addView(withTop(ctx, sshRow, 6));
        body.addView(cfgCard);

        // 3. Deployment Pipeline Card
        secPipe = DesignSystem.sectionLabel(ctx, "");
        body.addView(secPipe);
        LinearLayout pipeCard = DesignSystem.card(ctx, 14, 14);

        btnDeploy = DesignSystem.btn(ctx, "", true);
        btnDeploy.setPadding(DesignSystem.dp(ctx, 14), DesignSystem.dp(ctx, 13), DesignSystem.dp(ctx, 14), DesignSystem.dp(ctx, 13));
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
            row.setPadding(0, DesignSystem.dp(ctx, 5), 0, DesignSystem.dp(ctx, 5));

            GradientDrawable dotBg = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
            View dot = new View(ctx);
            dot.setBackground(dotBg);
            LayoutParams dLp = new LayoutParams(DesignSystem.dp(ctx, 8), DesignSystem.dp(ctx, 8));
            dLp.rightMargin = DesignSystem.dp(ctx, 10);
            row.addView(dot, dLp);

            TextView title = DesignSystem.tv(ctx, id.title(), 12f, DesignSystem.TEXT_PRIMARY, false);
            row.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView detail = DesignSystem.mono(ctx, "--", 10.5f, DesignSystem.TEXT_TERTIARY, false);
            detail.setMaxWidth(DesignSystem.dp(ctx, 140));
            detail.setSingleLine(true);
            row.addView(detail);

            stepRows.put(id, new StepRow(dotBg, title, detail));
            pipeCard.addView(row);
        }
        body.addView(pipeCard);

        // 4. Live Log Card
        LinearLayout logCard = DesignSystem.card(ctx, 14, 14);
        LinearLayout lHdr = DesignSystem.row(ctx);
        lHdr.setGravity(Gravity.CENTER_VERTICAL);
        txtLogHdr = DesignSystem.tv(ctx, "", 12f, DesignSystem.ACCENT, true);
        lHdr.addView(txtLogHdr, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnCopyLog = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.ACCENT, true);
        btnCopyLog.setOnClickListener(v -> callbacks.onCopyLogs(logBuf.toString()));
        lHdr.addView(btnCopyLog);
        logCard.addView(lHdr);

        txtLogs = DesignSystem.mono(ctx, "", 10.5f, DesignSystem.TEXT_SECONDARY, false);
        txtLogs.setBackground(DesignSystem.box(ctx, DesignSystem.BG, DesignSystem.HAIRLINE, 8, 1));
        int p = DesignSystem.dp(ctx, 10);
        txtLogs.setPadding(p, p, p, p);
        txtLogs.setTextIsSelectable(true);
        logCard.addView(withTop(ctx, txtLogs, 8));
        body.addView(logCard);

        // 5. Safe Uninstall Footer (2-tap confirm, preserves /sdcard/Workstation)
        btnUninstall = DesignSystem.btn(ctx, "", false);
        btnUninstall.setTextColor(DesignSystem.ERR);
        btnUninstall.setBackground(DesignSystem.box(ctx, DesignSystem.SURFACE, DesignSystem.HAIRLINE, DesignSystem.CONTROL_RADIUS_DP, 1));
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

        scroll.addView(body);
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        applyLanguage();
        updateMirrorStyle();
        updateToggleStyles();
    }

    public void applySystemTopInset(int topPx) {
        int g = DesignSystem.dp(getContext(), DesignSystem.GUTTER_DP);
        topBar.setPadding(g, topPx + DesignSystem.dp(getContext(), 12), g, DesignSystem.dp(getContext(), 10));
    }

    public void applyLanguage() {
        btnBack.setText(I18n.t("‹ 控制台", "‹ Console"));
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
        btnUninstall.setEnabled(!running);
        btnUninstall.setAlpha(running ? 0.45f : 1f);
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
            btnDeploy.setBackground(DesignSystem.box(getContext(), DesignSystem.SURFACE_ELEVATED, DesignSystem.WARN, DesignSystem.CONTROL_RADIUS_DP, 1));
            btnDeploy.setTextColor(DesignSystem.WARN);
            btnDeploy.setEnabled(true);
            btnDeploy.setAlpha(1f);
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
        btnDeploy.setBackground(DesignSystem.box(getContext(), DesignSystem.ACCENT_DEEP, DesignSystem.ACCENT, DesignSystem.CONTROL_RADIUS_DP, 1));
        btnDeploy.setTextColor(DesignSystem.TEXT_PRIMARY);
        btnDeploy.setEnabled(ready);
        btnDeploy.setAlpha(ready ? 1f : 0.45f);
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
        tv.setText((on ? "[ON] " : "[OFF] ") + label);
        tv.setTextColor(on ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_TERTIARY);
        tv.setBackground(DesignSystem.box(getContext(),
                on ? DesignSystem.ACCENT_TINT : DesignSystem.BG,
                on ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE,
                DesignSystem.CONTROL_RADIUS_DP, 1));
    }

    private TextView createToggleChip(Context ctx, Runnable onToggle) {
        TextView tv = DesignSystem.tv(ctx, "", 12f, DesignSystem.TEXT_PRIMARY, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(DesignSystem.dp(ctx, 8), DesignSystem.dp(ctx, 10), DesignSystem.dp(ctx, 8), DesignSystem.dp(ctx, 10));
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
