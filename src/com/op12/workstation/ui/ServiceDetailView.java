package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.ServiceGuideCatalog;
import com.op12.workstation.model.ServiceGuide;
import com.op12.workstation.model.ServiceGuide.ActionType;
import com.op12.workstation.model.ServiceGuide.EntryAction;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.ui.DesignSystem.ButtonVariant;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.List;

public final class ServiceDetailView extends LinearLayout {
    public interface Callbacks {
        void onBack();
        void onEntryAction(EntryAction action);
        void onRunCustomDebian(String command);
        void onPinSnippet(String command);
        void onRemoveSnippet(String command);
        void onCopyOutput(String output);
        void onAuthorizePrivilege();
    }

    private final Callbacks callbacks;
    private final ScrollView scroll;
    private final LinearLayout topBar, scrollRoot, body, outputCard;
    private final TextView btnBack, txtTitle, txtStatus, txtOutputTitle, btnCopyOut, btnHideOut, txtOutputBody;
    private final GradientDrawable statusDotBg;

    private String currentServiceId = "";
    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private TelemetrySnapshot lastSnapshot = null;
    private String lastStructureKey = "";
    private TextView liveDetailView = null;
    private EditText customDebianInput = null;
    private String lastDraftCommand = "";
    private int lastTopInsetPx = 0;
    private List<String> pinnedSnippets = new ArrayList<>();
    private List<String> commandHistory = new ArrayList<>();

    public ServiceDetailView(Context ctx, Callbacks callbacks) {
        super(ctx);
        this.callbacks = callbacks;
        setOrientation(VERTICAL);
        setBackgroundColor(DesignSystem.BG);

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
        outputCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        outputCard.setVisibility(GONE);

        LinearLayout outHdr = DesignSystem.row(ctx);
        outHdr.setGravity(Gravity.CENTER_VERTICAL);
        txtOutputTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.ACCENT, true);
        outHdr.addView(txtOutputTitle, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnCopyOut = DesignSystem.textAction(ctx, "", DesignSystem.ACCENT);
        outHdr.addView(btnCopyOut);

        btnHideOut = DesignSystem.textAction(ctx, "", DesignSystem.TEXT_TERTIARY);
        btnHideOut.setOnClickListener(v -> outputCard.setVisibility(GONE));
        outHdr.addView(btnHideOut);
        outputCard.addView(outHdr);

        txtOutputBody = DesignSystem.consoleBox(ctx);
        btnCopyOut.setOnClickListener(v -> callbacks.onCopyOutput(txtOutputBody.getText().toString()));
        LayoutParams obLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        obLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        outputCard.addView(txtOutputBody, obLp);

        scrollRoot.addView(outputCard);
        scroll.addView(DesignSystem.maxWidthContainer(ctx, scrollRoot, DesignSystem.MAX_WIDTH_FORM_DP));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        applyLanguage();
    }

    public void applySystemTopInset(int topPx) {
        lastTopInsetPx = topPx;
        DesignSystem.applyTopBarPadding(topBar, topPx);
    }

    public void applyResponsiveLayout() {
        Context ctx = getContext();
        DesignSystem.applyTopBarPadding(topBar, lastTopInsetPx);
        DesignSystem.applyPagePadding(scrollRoot);
        int padPx = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        outputCard.setPadding(padPx, padPx, padPx, padPx);
        if (!currentServiceId.isEmpty() && getVisibility() == VISIBLE) {
            lastStructureKey = "";
            syncContent();
        }
    }

    public void setPinnedSnippets(List<String> snippets) {
        this.pinnedSnippets = new ArrayList<>(snippets);
        if ("debian".equals(currentServiceId) && getVisibility() == VISIBLE) {
            lastStructureKey = "";
            syncContent();
        }
    }

    public void setCommandHistory(List<String> history) {
        this.commandHistory = new ArrayList<>(history);
        if ("debian".equals(currentServiceId) && getVisibility() == VISIBLE) {
            lastStructureKey = "";
            syncContent();
        }
    }

    public void applyLanguage() {
        btnBack.setText(I18n.t("‹ 返回", "‹ Back"));
        btnBack.setContentDescription(I18n.t("返回上一页", "Navigate back"));
        btnCopyOut.setText(I18n.t("复制", "Copy"));
        btnHideOut.setText(I18n.t("隐藏", "Hide"));
        if (!currentServiceId.isEmpty()) {
            lastStructureKey = "";
            syncContent();
        }
    }

    public void open(String serviceId, TelemetrySnapshot snapshot, PrivilegeMode mode) {
        this.currentServiceId = serviceId;
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        this.lastSnapshot = snapshot;
        this.outputCard.setVisibility(GONE);
        this.lastStructureKey = "";
        scroll.scrollTo(0, 0);
        syncContent();
    }

    public void updateSnapshot(TelemetrySnapshot snapshot) {
        this.lastSnapshot = snapshot;
        if (!currentServiceId.isEmpty() && getVisibility() == VISIBLE) {
            syncContent();
        }
    }

    public void setPrivilegeMode(PrivilegeMode mode) {
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        if (!currentServiceId.isEmpty() && getVisibility() == VISIBLE) {
            lastStructureKey = "";
            syncContent();
        }
    }

    public void showRunning(String label) {
        outputCard.setVisibility(VISIBLE);
        txtOutputTitle.setText(I18n.t("正在执行: ", "Running: ") + label);
        txtOutputTitle.setTextColor(DesignSystem.ACCENT);
        txtOutputBody.setText(I18n.t("请稍候...", "Executing..."));
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    public void showOutput(String label, boolean ok, String output) {
        outputCard.setVisibility(VISIBLE);
        txtOutputTitle.setText((ok ? I18n.t("完成: ", "OK: ") : I18n.t("失败: ", "ERR: ")) + label);
        txtOutputTitle.setTextColor(ok ? DesignSystem.OK : DesignSystem.ERR);
        txtOutputBody.setText(output == null || output.isEmpty() ? I18n.t("(无输出)", "(No output)") : output);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void syncContent() {
        String key = computeStructureKey();
        if (!key.equals(lastStructureKey)) {
            if (customDebianInput != null) lastDraftCommand = customDebianInput.getText().toString();
            buildStructure();
            lastStructureKey = key;
        }
        bindLiveHeader();
    }

    private String computeStructureKey() {
        TelemetrySnapshot s = lastSnapshot;
        boolean stateFlag = switch (currentServiceId) {
            case "debian" -> s != null && s.debianMounted;
            case "sshd" -> s != null && s.sshdRunning;
            case "syncthing" -> s != null && s.syncthingRunning;
            case "fileshare" -> s != null && s.fileshareRunning;
            case "op12_auto" -> s != null && s.autoRunning;
            default -> false;
        };
        return currentServiceId + "|" + I18n.get().code + "|" + privilegeMode + "|" + stateFlag
                + "|" + DesignSystem.windowSizeClass(getContext())
                + "|" + pinnedSnippets.hashCode() + "|" + commandHistory.size();
    }

    private void bindLiveHeader() {
        ServiceItem liveItem = findLiveItem(currentServiceId, lastSnapshot);
        if (liveItem == null) return;
        txtTitle.setText(liveItem.name);
        int color = DesignSystem.colorForState(liveItem.state);
        statusDotBg.setColor(color);
        txtStatus.setText(liveItem.statusLabel);
        txtStatus.setTextColor(color);
        if (liveDetailView != null) {
            liveDetailView.setText(I18n.t("实时参数: ", "Live: ") + liveItem.detail);
        }
    }

    private void buildStructure() {
        Context ctx = getContext();
        ServiceGuide guide = ServiceGuideCatalog.forService(currentServiceId, lastSnapshot);
        txtTitle.setText(guide.title);

        body.removeAllViews();
        customDebianInput = null;
        liveDetailView = null;

        // 1. Overview & Live Parameters
        body.addView(DesignSystem.sectionLabel(ctx, I18n.t("模块定义 · 适用场景", "OVERVIEW & RUNTIME")));
        LinearLayout introCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        TextView tvWhat = DesignSystem.tv(ctx, guide.whatItIs,
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, false);
        introCard.addView(tvWhat);

        TextView tvWhen = DesignSystem.tv(ctx, I18n.t("场景: ", "Use case: ") + guide.whenToUse,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        LayoutParams wLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        introCard.addView(tvWhen, wLp);

        View div = DesignSystem.hairline(ctx, DesignSystem.SPACE_0);
        LayoutParams dLp = (LayoutParams) div.getLayoutParams();
        dLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        dLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        introCard.addView(div, dLp);

        liveDetailView = DesignSystem.mono(ctx, "--",
                DesignSystem.TYPE_CODE, DesignSystem.LH_CODE, DesignSystem.ACCENT, false);
        introCard.addView(liveDetailView);
        body.addView(introCard);

        // 2. Quick Start Steps
        body.addView(DesignSystem.sectionLabel(ctx, I18n.t("快速上手", "QUICK START")));
        LinearLayout stepsCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
        for (int i = 0; i < guide.quickStartSteps.size(); i++) {
            stepsCard.addView(buildStepRow(ctx, i + 1, guide.quickStartSteps.get(i), i < guide.quickStartSteps.size() - 1));
        }
        body.addView(stepsCard);

        // 3. Dedicated Entry Points
        boolean needsRootHint = false;
        if (!guide.entryActions.isEmpty()) {
            body.addView(DesignSystem.sectionLabel(ctx, I18n.t("专属入口与操作", "ACTIONS & ENTRY POINTS")));
            LinearLayout actCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
            addActionGrid(ctx, actCard, guide.entryActions);
            for (EntryAction a : guide.entryActions) {
                if (a.type == ActionType.ROOT_ACTION) needsRootHint = true;
            }
            body.addView(actCard);
        }

        // 4. Debian Interactive Lab + Pinned Snippets + History
        if (guide.supportsCustomDebian) {
            needsRootHint = true;
            body.addView(DesignSystem.sectionLabel(ctx, I18n.t("Debian 快捷实验台（一键执行）", "DEBIAN INTERACTIVE LAB")));
            LinearLayout labCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
            addActionGrid(ctx, labCard, guide.presetCommands);

            if (!pinnedSnippets.isEmpty()) {
                TextView pLbl = DesignSystem.tv(ctx,
                        I18n.t("已收藏片段（长按移除）", "Pinned Snippets (long-press to remove)"),
                        DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.ACCENT, true);
                LayoutParams plLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                plLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
                plLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
                labCard.addView(pLbl, plLp);
                labCard.addView(buildChipStrip(ctx, pinnedSnippets, true));
            }

            if (!commandHistory.isEmpty()) {
                LayoutParams hsLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                hsLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
                labCard.addView(buildChipStrip(ctx, commandHistory, false), hsLp);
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
            boolean rootOk = privilegeMode.hasRoot();
            DesignSystem.setEnabledVisual(input, rootOk);
            customDebianInput = input;

            Runnable submit = () -> {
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
                    rootOk ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY);
            DesignSystem.setEnabledVisual(btnRun, rootOk);
            btnRun.setOnClickListener(v -> submit.run());

            LayoutParams inLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            inLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            LayoutParams pinLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pinLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            inputRow.addView(input, inLp);
            inputRow.addView(btnPin, pinLp);
            inputRow.addView(btnRun);
            labCard.addView(inputRow);
            body.addView(labCard);
        }

        // 5. Privilege Guidance Card when Root/Shizuku missing
        if (needsRootHint && !privilegeMode.hasRoot()) {
            LinearLayout authCard = DesignSystem.card(ctx, DesignSystem.SPACE_6);
            authCard.setBackground(DesignSystem.box(ctx,
                    DesignSystem.SURFACE_ELEVATED, DesignSystem.ACCENT_DEEP, DesignSystem.RADIUS_LG, 1));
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

            TextView btnAp = DesignSystem.chip(ctx, I18n.t("打开 APatch", "Open APatch"),
                    DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
            btnAp.setOnClickListener(v -> callbacks.onAuthorizePrivilege());
            LayoutParams apLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            apLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
            row.addView(btnAp, apLp);
            authCard.addView(row);
            body.addView(authCard);
        }
    }

    private HorizontalScrollView buildChipStrip(Context ctx, List<String> cmds, boolean pinned) {
        HorizontalScrollView hs = new HorizontalScrollView(ctx);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = DesignSystem.row(ctx);
        for (String cmd : cmds) {
            TextView chip = DesignSystem.chip(ctx, cmd,
                    pinned ? DesignSystem.ACCENT : DesignSystem.TEXT_SECONDARY,
                    pinned ? DesignSystem.ACCENT_TINT : DesignSystem.BG,
                    pinned ? DesignSystem.ACCENT_DEEP : DesignSystem.HAIRLINE);
            chip.setTypeface(Typeface.MONOSPACE);
            DesignSystem.setEnabledVisual(chip, privilegeMode.hasRoot());
            chip.setOnClickListener(v -> {
                if (customDebianInput != null) customDebianInput.setText(cmd);
                callbacks.onRunCustomDebian(cmd);
            });
            if (pinned) {
                chip.setOnLongClickListener(v -> {
                    callbacks.onRemoveSnippet(cmd);
                    return true;
                });
            }
            LayoutParams cLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            row.addView(chip, cLp);
        }
        hs.addView(row);
        return hs;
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
                DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP, DesignSystem.RADIUS_FULL, 1));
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
            buttons.add(buildActionBtn(ctx, action));
        }
        DesignSystem.populateAdaptiveGrid(ctx, gridHost, buttons,
                2, 3, 4, DesignSystem.SPACE_2, DesignSystem.SPACE_2);
        parent.addView(gridHost);
    }

    private View buildActionBtn(Context ctx, EntryAction action) {
        boolean enabled = action.type != ActionType.ROOT_ACTION
                || privilegeMode.hasRoot()
                || (privilegeMode.hasShell() && !BootstrapPlan.requiresRootOnly(action.target));
        ButtonVariant variant = (enabled && action.accent) ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY;
        TextView tv = DesignSystem.btn(ctx, action.label, variant);
        if (!enabled) {
            tv.setTextColor(DesignSystem.TEXT_TERTIARY);
        }
        DesignSystem.setEnabledVisual(tv, enabled);
        tv.setOnClickListener(v -> callbacks.onEntryAction(action));
        return tv;
    }

    private static ServiceItem findLiveItem(String id, TelemetrySnapshot snap) {
        if (snap == null) return null;
        for (ServiceItem item : ServiceCatalogMapper.map(snap)) {
            if (id.equals(item.id)) return item;
        }
        return null;
    }
}
