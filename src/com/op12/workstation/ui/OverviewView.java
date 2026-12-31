package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.data.AlertEvaluator;
import com.op12.workstation.data.RuntimeLocator;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.NotesAccess;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.WorkflowReadiness;
import com.op12.workstation.model.AlertItem;
import com.op12.workstation.model.DebianTaskSummary.BackupStatusInfo;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.TranscodeSummary;
import com.op12.workstation.util.I18n;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class OverviewView extends ScrollView {
    public interface Callbacks {
        void onOpenService(String serviceId);
        void onJumpServices();
        void onFixUsb();
    }

    private final Callbacks callbacks;
    private final LinearLayout root;
    private final LinearLayout topHost;
    private final FrameLayout heroFrame;
    private final NodeEnergyBackdropView nodeBackdrop;
    private final LinearLayout heroCard;
    private final LinearLayout quickCard;
    private final LinearLayout quickContent;
    private final LinearLayout quickHeaderRow;
    private final LinearLayout quickChipsRow;
    private final LinearLayout metricsHost;
    private final LinearLayout workflowHost;
    private final LinearLayout wfNotesTile, wfMediaTile, wfComputeTile, wfBackupTile;
    private final TextView secWorkflows;
    private final TextView wfNotesTitle, wfNotesStatus, wfNotesSub;
    private final TextView wfMediaTitle, wfMediaStatus, wfMediaSub;
    private final TextView wfComputeTitle, wfComputeStatus, wfComputeSub;
    private final TextView wfBackupTitle, wfBackupStatus, wfBackupSub;
    private final GradientDrawable wfNotesDot, wfMediaDot, wfComputeDot, wfBackupDot;
    private final LinearLayout tileCpu, tileBatt, tileRam, tileUfs;
    private final LinearLayout thermCard;
    private final LinearLayout policyCard;
    private final TextView policyTitle, policySource, pressure, thermalState;
    private final TextView[] clusterLabels = new TextView[4];
    private final TextView[] freq = new TextView[4];
    private final ProgressBar[] policyBars = new ProgressBar[4];
    private final android.os.PowerManager power;
    private final GradientDrawable heroDotBg;
    private final TextView heroTitle, heroSub, heroAttention, heroChevron;
    private final TextView lblUsb, valUsb, lblMode, valMode, lblTemp, valTemp;
    private final TextView txtOnlineSummary, txtOnlineChevron, btnQuick1, btnQuick2;
    private final TextView secHardware, secThermal, thTitle, txtGuardBadge;
    private final TextView lblCpu, valCpu, subCpu;
    private final TextView lblBatt, valBatt, subBatt;
    private final TextView lblRam, valRam, subRam;
    private final TextView lblUfs, valUfs, subUfs;
    private final ProgressBar barCpu, barBatt, barRam, barUfs;
    private final SparklineView sparkline;

    private String heroTargetService = "";
    private String quick1Target = "debian";
    private int lastHeroSurfaceColor = 0;
    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private NotesAccess.ProbeState notesProbeState = NotesAccess.ProbeState.UNCHECKED;
    private BackupStatusInfo backupStatus = BackupStatusInfo.UNVERIFIED;
    private TelemetrySnapshot lastSnapshot = null;

    public OverviewView(Context ctx, Callbacks callbacks) {
        super(ctx);
        this.callbacks = callbacks;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);

        root = DesignSystem.col(ctx);

        // 1. Primary Focal Zone: Hero Health & Attention Card + Symmetric Operational Bar
        topHost = DesignSystem.col(ctx);
        heroFrame = new FrameLayout(ctx);
        heroFrame.setClipToOutline(true);
        heroFrame.setElevation(Math.max(1, DesignSystem.dp(ctx, DesignSystem.HAIRLINE_DP)));
        heroFrame.setFocusable(true);
        Motion.attachPress(heroFrame);
        heroFrame.setOnClickListener(v -> {
            if ("usb_reset".equals(heroTargetService)) {
                callbacks.onFixUsb();
            } else if (!heroTargetService.isEmpty()) {
                callbacks.onOpenService(heroTargetService);
            } else {
                callbacks.onJumpServices();
            }
        });

        nodeBackdrop = new NodeEnergyBackdropView(ctx);
        heroFrame.addView(nodeBackdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        heroCard = DesignSystem.col(ctx);
        int heroPadPx = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        heroCard.setPadding(heroPadPx, heroPadPx, heroPadPx, heroPadPx);
        heroFrame.addView(heroCard, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        applyHeroSurface(DesignSystem.ACCENT);

        LinearLayout heroTop = DesignSystem.row(ctx);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        heroDotBg = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
        View heroDot = new View(ctx);
        heroDot.setBackground(heroDotBg);
        heroDot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                DesignSystem.dp(ctx, DesignSystem.DOT_DP), DesignSystem.dp(ctx, DesignSystem.DOT_DP));
        dLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        heroTop.addView(heroDot, dLp);

        heroTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_PRIMARY, true);
        heroTitle.setMaxLines(2);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroTop.addView(heroTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        heroChevron = DesignSystem.tv(ctx, "›",
                DesignSystem.TYPE_H1, DesignSystem.LH_H1, DesignSystem.TEXT_TERTIARY, false);
        heroChevron.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        chLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        heroTop.addView(heroChevron, chLp);
        heroCard.addView(heroTop);

        heroSub = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        heroSub.setMaxLines(3);
        heroSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams hsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hsLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        heroCard.addView(heroSub, hsLp);

        heroAttention = DesignSystem.tnum(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.WARN, true);
        heroAttention.setMaxLines(2);
        heroAttention.setEllipsize(TextUtils.TruncateAt.END);
        heroAttention.setVisibility(GONE);
        LinearLayout.LayoutParams haLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        haLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        heroCard.addView(heroAttention, haLp);

        heroCard.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_3));

        lblUsb = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valUsb = DesignSystem.tnum(ctx, "--",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        lblMode = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valMode = DesignSystem.tnum(ctx, "--",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        lblTemp = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valTemp = DesignSystem.tnum(ctx, "--",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);

        LinearLayout strip = DesignSystem.gridRow24(ctx,
                new View[]{
                        stripCol(ctx, lblUsb, valUsb),
                        stripCol(ctx, lblMode, valMode),
                        stripCol(ctx, lblTemp, valTemp)
                },
                new int[]{8, 8, 8},
                DesignSystem.SPACE_2,
                DesignSystem.SPACE_0);
        heroCard.addView(strip);

        // 2. Symmetric Quick Operational Strip (flush with 2-col workflow grid below)
        quickCard = DesignSystem.card(ctx, DesignSystem.SPACE_0);
        quickContent = DesignSystem.col(ctx);

        quickHeaderRow = DesignSystem.row(ctx);
        quickHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        quickHeaderRow.setMinimumHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        quickHeaderRow.setBackground(DesignSystem.focusRingOverlay(ctx, DesignSystem.RADIUS_MD));
        quickHeaderRow.setFocusable(true);
        Motion.attachPress(quickHeaderRow);
        quickHeaderRow.setOnClickListener(v -> callbacks.onJumpServices());

        txtOnlineSummary = DesignSystem.tnum(ctx, "-- / 9",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        txtOnlineSummary.setMaxLines(2);
        quickHeaderRow.addView(txtOnlineSummary, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        txtOnlineChevron = DesignSystem.tv(ctx, "›",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_TERTIARY, false);
        txtOnlineChevron.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ocLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ocLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        quickHeaderRow.addView(txtOnlineChevron, ocLp);

        btnQuick1 = DesignSystem.btn(ctx, "", DesignSystem.ButtonVariant.TINTED);
        btnQuick1.setOnClickListener(v -> {
            if ("usb_reset".equals(quick1Target)) callbacks.onFixUsb();
            else callbacks.onOpenService(quick1Target);
        });

        btnQuick2 = DesignSystem.btn(ctx, "", DesignSystem.ButtonVariant.SECONDARY);
        btnQuick2.setOnClickListener(v -> callbacks.onOpenService("obsidian"));

        quickChipsRow = DesignSystem.gridRow24(ctx,
                new View[]{btnQuick1, btnQuick2},
                new int[]{12, 12},
                DesignSystem.SPACE_2,
                DesignSystem.SPACE_0);
        ((LinearLayout.LayoutParams) quickChipsRow.getLayoutParams()).topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);

        quickContent.addView(quickHeaderRow);
        quickContent.addView(quickChipsRow);
        quickCard.addView(quickContent);
        root.addView(topHost);

        // 2b. Primary Above-the-Fold Hub: Four Daily Workflows (W01-W04)
        secWorkflows = DesignSystem.sectionLabel(ctx, "");
        root.addView(secWorkflows);

        wfNotesTitle = DesignSystem.tv(ctx, "", DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        wfNotesDot = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
        wfNotesStatus = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        wfNotesSub = DesignSystem.tv(ctx, "", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        wfNotesTile = workflowTile(ctx, wfNotesTitle, wfNotesDot, wfNotesStatus, wfNotesSub, () -> callbacks.onOpenService("debian"));

        wfMediaTitle = DesignSystem.tv(ctx, "", DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        wfMediaDot = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
        wfMediaStatus = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        wfMediaSub = DesignSystem.tv(ctx, "", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        wfMediaTile = workflowTile(ctx, wfMediaTitle, wfMediaDot, wfMediaStatus, wfMediaSub, () -> callbacks.onOpenService("mediacodec"));

        wfComputeTitle = DesignSystem.tv(ctx, "", DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        wfComputeDot = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
        wfComputeStatus = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        wfComputeSub = DesignSystem.tv(ctx, "", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        wfComputeTile = workflowTile(ctx, wfComputeTitle, wfComputeDot, wfComputeStatus, wfComputeSub, () -> callbacks.onOpenService("debian"));

        wfBackupTitle = DesignSystem.tv(ctx, "", DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        wfBackupDot = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
        wfBackupStatus = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        wfBackupSub = DesignSystem.tv(ctx, "", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        wfBackupTile = workflowTile(ctx, wfBackupTitle, wfBackupDot, wfBackupStatus, wfBackupSub, () -> callbacks.onOpenService("obsidian"));

        workflowHost = DesignSystem.col(ctx);
        LinearLayout.LayoutParams wfhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wfhLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        root.addView(workflowHost, wfhLp);

        // Visual tier separator between primary operational hub and secondary telemetry
        root.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_2, DesignSystem.SPACE_3));

        // 3. Secondary Layer: Hardware Resource Metrics Grid (symmetric 4 flat tiles)
        secHardware = secondarySectionLabel(ctx, "");
        root.addView(secHardware);

        lblCpu = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valCpu = kpiValue(ctx, "--");
        barCpu = DesignSystem.bar(ctx, DesignSystem.ACCENT);
        subCpu = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        tileCpu = tile(ctx, lblCpu, valCpu, barCpu, subCpu);

        lblBatt = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valBatt = kpiValue(ctx, "--%");
        barBatt = DesignSystem.bar(ctx, DesignSystem.OK);
        subBatt = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        tileBatt = tile(ctx, lblBatt, valBatt, barBatt, subBatt);

        lblRam = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valRam = kpiValue(ctx, "--");
        barRam = DesignSystem.bar(ctx, DesignSystem.ACCENT);
        subRam = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        tileRam = tile(ctx, lblRam, valRam, barRam, subRam);

        lblUfs = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valUfs = kpiValue(ctx, "--");
        barUfs = DesignSystem.bar(ctx, DesignSystem.ACCENT_DEEP);
        subUfs = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        tileUfs = tile(ctx, lblUfs, valUfs, barUfs, subUfs);

        metricsHost = DesignSystem.col(ctx);
        LinearLayout.LayoutParams mhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mhLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        root.addView(metricsHost, mhLp);

        // 3b. CPU Cluster Clocks & Memory Pressure Card
        power = ctx.getSystemService(android.os.PowerManager.class);
        policyCard = DesignSystem.card(ctx, DesignSystem.SPACE_4);
        policyCard.setVisibility(GONE);
        policyTitle = DesignSystem.tv(ctx, "", DesignSystem.TYPE_H2, DesignSystem.LH_H2,
                DesignSystem.TEXT_PRIMARY, true);
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        policyCard.addView(policyTitle, ptLp);

        int[] clusterColors = {DesignSystem.TEXT_TERTIARY, DesignSystem.TEXT_SECONDARY, DesignSystem.ACCENT_DEEP, DesignSystem.ACCENT};
        for (int i = 0; i < freq.length; i++) {
            LinearLayout itemCol = DesignSystem.col(ctx);
            int vPad = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
            itemCol.setPadding(0, vPad, 0, vPad);

            LinearLayout row = DesignSystem.row(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            clusterLabels[i] = DesignSystem.tv(ctx, "", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION,
                    DesignSystem.TEXT_SECONDARY, false);
            row.addView(clusterLabels[i],
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            freq[i] = DesignSystem.mono(ctx, "—", DesignSystem.TYPE_CODE, DesignSystem.LH_CODE,
                    DesignSystem.TEXT_PRIMARY, true);
            freq[i].setGravity(Gravity.END);
            row.addView(freq[i]);
            itemCol.addView(row);

            policyBars[i] = DesignSystem.compactBar(ctx, clusterColors[i]);
            itemCol.addView(policyBars[i]);
            policyCard.addView(itemCol);
        }

        policyCard.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));

        pressure = DesignSystem.tnum(ctx, "", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION,
                DesignSystem.TEXT_SECONDARY, false);
        policyCard.addView(pressure);
        root.addView(policyCard);

        // 4. Thermal Sparkline Card (last card bottomMargin = 0 for uniform screen-end breathing)
        secThermal = secondarySectionLabel(ctx, "");
        root.addView(secThermal);
        thermCard = DesignSystem.card(ctx, DesignSystem.SPACE_0);
        LinearLayout thermHdr = DesignSystem.row(ctx);
        thermHdr.setGravity(Gravity.CENTER_VERTICAL);
        thTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_PRIMARY, true);
        thermHdr.addView(thTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        txtGuardBadge = DesignSystem.statusPill(ctx, "", DesignSystem.OK);
        thermHdr.addView(txtGuardBadge);
        thermCard.addView(thermHdr);

        sparkline = new SparklineView(ctx);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, DesignSystem.dp(ctx, DesignSystem.CHART_HEIGHT_DP));
        spLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        thermCard.addView(sparkline, spLp);

        thermCard.addView(DesignSystem.divider(ctx, DesignSystem.SPACE_3, DesignSystem.SPACE_2));

        thermalState = DesignSystem.tv(ctx, "", DesignSystem.TYPE_CAPTION, DesignSystem.LH_BODY,
                DesignSystem.TEXT_SECONDARY, true);
        policySource = DesignSystem.tv(ctx, "", DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION,
                DesignSystem.TEXT_TERTIARY, false);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        thermCard.addView(thermalState);
        thermCard.addView(policySource, psLp);
        root.addView(thermCard);

        addView(DesignSystem.maxWidthContainer(ctx, root, DesignSystem.MAX_WIDTH_DASHBOARD_DP));
        applyResponsiveLayout();
        applyLanguage();
    }

    private static TextView secondarySectionLabel(Context ctx, String text) {
        TextView t = DesignSystem.tv(ctx, text,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        lp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        lp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        t.setLayoutParams(lp);
        return t;
    }

    private void applyHeroSurface(int statusColor) {
        if (lastHeroSurfaceColor == statusColor) return;
        boolean initial = lastHeroSurfaceColor == 0;
        lastHeroSurfaceColor = statusColor;
        heroFrame.setBackground(DesignSystem.heroSurface(getContext(), statusColor));
        heroFrame.setForeground(DesignSystem.heroForeground(getContext(), statusColor));
        if (initial) {
            nodeBackdrop.setToneStatic(statusColor);
        } else {
            nodeBackdrop.pulse(statusColor);
        }
    }

    public void applyResponsiveLayout() {
        Context ctx = getContext();
        DesignSystem.applyPagePadding(root);

        int padPx = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        for (LinearLayout c : new LinearLayout[]{heroCard, quickCard, tileCpu, tileBatt, tileRam, tileUfs, thermCard, policyCard}) {
            c.setPadding(padPx, padPx, padPx, padPx);
        }

        int gutterDp = DesignSystem.gridGutterDp(ctx);
        boolean expanded = DesignSystem.windowSizeClass(ctx) == DesignSystem.WindowSizeClass.EXPANDED;

        detach(heroFrame);
        detach(quickCard);
        topHost.removeAllViews();

        if (expanded) {
            topHost.addView(DesignSystem.gridRow24(ctx,
                    new View[]{heroFrame, quickCard},
                    new int[]{16, 8},
                    gutterDp,
                    DesignSystem.SPACE_6));
        } else {
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
            topHost.addView(heroFrame, hLp);

            LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_6);
            topHost.addView(quickCard, qLp);
        }

        DesignSystem.populateAdaptiveGrid(ctx, workflowHost,
                Arrays.asList(wfNotesTile, wfMediaTile, wfComputeTile, wfBackupTile),
                2, 4, 4, gutterDp, gutterDp);

        DesignSystem.populateAdaptiveGrid(ctx, metricsHost,
                Arrays.asList(tileCpu, tileBatt, tileRam, tileUfs),
                2, 4, 4, gutterDp, gutterDp);
    }

    public void applyLanguage() {
        lblUsb.setText(I18n.t("USB 隔离", "USB Mode"));
        lblMode.setText(I18n.t("性能档位", "Profile"));
        lblTemp.setText(I18n.t("机身壳温", "Shell Temp"));
        secWorkflows.setText(I18n.t("日常工作流", "Daily workflows"));
        wfNotesTitle.setText(I18n.t("笔记检索", "Notes Search"));
        wfMediaTitle.setText(I18n.t("媒体工作站", "Media Studio"));
        wfComputeTitle.setText(I18n.t("离线计算", "Offline Compute"));
        wfBackupTitle.setText(I18n.t("备份恢复", "Backup & Restore"));
        secHardware.setText(I18n.t("次级遥测 · 硬件资源", "Secondary telemetry · Resources"));
        lblCpu.setText("CPU / GPU");
        policyTitle.setText(I18n.t("CPU 频率 · 当前 / 上限", "CPU Clocks · Live / Cap"));
        clusterLabels[0].setText(I18n.t("能效核 ×2", "Efficiency ×2"));
        clusterLabels[1].setText(I18n.t("性能核 A ×3", "Performance A ×3"));
        clusterLabels[2].setText(I18n.t("性能核 B ×2", "Performance B ×2"));
        clusterLabels[3].setText(I18n.t("超大核 ×1", "Prime ×1"));
        lblBatt.setText(I18n.t("电池与限充", "Battery & Limit"));
        lblRam.setText(I18n.t("内存 · ZRAM", "Memory · ZRAM"));
        lblUfs.setText(I18n.t("存储空间", "Storage"));
        secThermal.setText(I18n.t("次级遥测 · 热力学趋势", "Secondary telemetry · Thermal"));
        thTitle.setText(I18n.t("实时壳温 / 电池曲线", "Live Shell & Battery"));
        updateQuick1Label();
        btnQuick2.setText(I18n.t("Obsidian 节点", "Obsidian"));
        if (heroTitle.getText().length() == 0) {
            heroTitle.setText(I18n.t("正在连接节点遥测...", "Connecting to node telemetry..."));
            heroSub.setText(I18n.t("等待本地只读桥接返回", "Awaiting local loopback bridge"));
        }
        sparkline.applyLanguage();
    }

    private void updateQuick1Label() {
        Context ctx = getContext();
        if ("usb_reset".equals(quick1Target)) {
            btnQuick1.setText(I18n.t("修复 USB 纯充电", "Fix USB Charge"));
            btnQuick1.setTextColor(DesignSystem.WARN);
            btnQuick1.setBackground(DesignSystem.interactiveBox(ctx,
                    DesignSystem.WARN_TINT, DesignSystem.SURFACE_PRESSED, DesignSystem.WARN_BORDER, DesignSystem.RADIUS_MD));
        } else if ("mediacodec".equals(quick1Target)) {
            btnQuick1.setText(I18n.t("查看转码队列", "Transcode Queue"));
            DesignSystem.applyButtonStyle(btnQuick1, DesignSystem.ButtonVariant.TINTED);
        } else {
            btnQuick1.setText(I18n.t("Debian 实验台", "Debian Lab"));
            DesignSystem.applyButtonStyle(btnQuick1, DesignSystem.ButtonVariant.TINTED);
        }
    }

    public void pushThermalSample(TelemetrySnapshot s) {
        if (s.shellTempC > 0 && s.battTempC > 0) sparkline.pushSample(s.shellTempC, s.battTempC);
    }

    public void setPrivilegeMode(PrivilegeMode mode) {
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        if (lastSnapshot != null) {
            renderWorkflowHub(lastSnapshot);
        }
    }

    public void setWorkflowContext(NotesAccess.ProbeState notesState, BackupStatusInfo backupStatus) {
        this.notesProbeState = notesState == null ? NotesAccess.ProbeState.UNCHECKED : notesState;
        this.backupStatus = backupStatus == null ? BackupStatusInfo.UNVERIFIED : backupStatus;
        if (lastSnapshot != null) {
            renderWorkflowHub(lastSnapshot);
        }
    }

    public void render(TelemetrySnapshot s) {
        this.lastSnapshot = s;
        workflowHost.setAlpha(1f);
        metricsHost.setAlpha(1f);
        policyCard.setAlpha(1f);
        quickCard.setAlpha(1f);
        thermCard.setAlpha(1f);
        List<AlertItem> alerts = AlertEvaluator.evaluate(s);
        if (alerts.isEmpty()) {
            heroTargetService = "";
            heroDotBg.setColor(DesignSystem.OK);
            applyHeroSurface(DesignSystem.OK);
            heroTitle.setText(I18n.t("边缘节点运行正常", "EdgeNode Healthy"));
            String meshIp = ServiceActionPolicy.meshIp(s);
            String ts = (!meshIp.isEmpty() || s.tailscaleConnected)
                    ? I18n.t("Tailscale 已连接", "Tailscale connected")
                    : I18n.t("Tailscale 离线", "Tailscale offline");
            String ls = s.activeLeases.isEmpty()
                    ? I18n.t("无活跃租约", "No leases")
                    : (I18n.t("租约: ", "Leases: ") + String.join(", ", s.activeLeases));
            heroSub.setText(ts + " · " + ls);
            heroAttention.setVisibility(GONE);
        } else {
            AlertItem top = alerts.get(0);
            heroTargetService = top.serviceId;
            boolean crit = top.severity == AlertItem.Severity.CRITICAL;
            int statusColor = crit ? DesignSystem.ERR : DesignSystem.WARN;
            heroDotBg.setColor(statusColor);
            applyHeroSurface(statusColor);
            heroTitle.setText(top.title);
            heroSub.setText(top.detail);
            if (alerts.size() > 1) {
                int extraCount = alerts.size() - 1;
                AlertItem second = alerts.get(1);
                heroAttention.setTextColor(statusColor);
                heroAttention.setText(I18n.t(
                        "另有 " + extraCount + " 项待处理 · " + second.title,
                        "+" + extraCount + " more to review · " + second.title));
                heroAttention.setVisibility(VISIBLE);
            } else {
                heroAttention.setVisibility(GONE);
            }
        }
        heroFrame.setContentDescription(heroTitle.getText() + ", " + heroSub.getText());

        boolean usbDrifted = s.metrics.usbFresh && !s.usbClean;
        TranscodeSummary tc = s.metrics.transcode;
        boolean tcAttention = tc != null && tc.capable
                && (tc.running > 0 || tc.queued > 0 || tc.waiting > 0 || tc.interrupted > 0 || tc.failed > 0);
        quick1Target = usbDrifted ? "usb_reset" : (tcAttention ? "mediacodec" : "debian");
        updateQuick1Label();

        valUsb.setText(!s.metrics.usbFresh ? "—" : s.usbClean ? I18n.t("纯充电", "Charge") : s.usbFunction);
        valUsb.setTextColor(s.usbClean ? DesignSystem.OK : DesignSystem.WARN);

        valMode.setText(I18n.perfMode(s.perfMode) + (s.perfLock.isEmpty() ? "" : "*"));
        valMode.setTextColor("workstation".equals(s.perfMode) ? DesignSystem.ACCENT : DesignSystem.TEXT_PRIMARY);

        valTemp.setText(s.shellTempC > 0 ? String.format(Locale.US, "%.1f°C", s.shellTempC) : "—");
        valTemp.setTextColor(s.thermalThrottled ? DesignSystem.ERR : DesignSystem.TEXT_PRIMARY);

        renderWorkflowHub(s);

        int online = ServiceCatalogMapper.countOnline(s);
        if (!s.metrics.servicesFresh) {
            txtOnlineSummary.setText(I18n.t("服务状态刷新中", "Refreshing services"));
        } else if (!alerts.isEmpty()) {
            txtOnlineSummary.setText(String.format(Locale.US,
                    I18n.t("节点在线 %d / 9 · 待处理 %d 项", "Nodes %d / 9 · %d attention"),
                    online, alerts.size()));
        } else {
            txtOnlineSummary.setText(String.format(Locale.US,
                    I18n.t("节点在线 %d / 9 · 查看全部服务", "Active Nodes %d / 9 · View Services"), online));
        }

        var m = s.metrics;
        boolean fourPolicies = m.v2 && m.p0Ghz > 0 && m.p2Ghz > 0 && m.p5Ghz > 0 && m.p7Ghz > 0;
        policyCard.setVisibility(fourPolicies ? VISIBLE : GONE);
        if (fourPolicies) {
            policyRow(0, m.p0Ghz, s.p0MaxGhz);
            policyRow(1, m.p2Ghz, s.p2MaxGhz);
            policyRow(2, m.p5Ghz, s.p5MaxGhz);
            policyRow(3, m.p7Ghz, s.p7MaxGhz);
            pressure.setText(String.format(Locale.US, I18n.t("交换空间 %.1f / %.0f GiB", "Swap %.1f / %.0f GiB"),
                    s.swapUsedMb / 1024.0, s.swapTotalMb / 1024.0)
                    + (m.psiMemory < 0 ? "" : String.format(Locale.US, "  ·  PSI 10s %.2f%%", m.psiMemory)));
        }

        valCpu.setText(m.p7Ghz > 0 ? String.format(Locale.US, "%.2f GHz", m.p7Ghz)
                : String.format(Locale.US, I18n.t("上限 %.2f GHz", "Max %.2f GHz"), s.p7MaxGhz));
        int cpuPct = (m.p7Ghz > 0 && s.p7MaxGhz > 0)
                ? (int) Math.round(Math.min(100.0, (m.p7Ghz / s.p7MaxGhz) * 100.0))
                : Math.max(0, m.gpuBusy);
        Motion.animateProgress(barCpu, cpuPct);
        subCpu.setText("GPU " + s.gpuCurMhz + " MHz" + (m.gpuBusy >= 0 ? " · " + m.gpuBusy + "%" : ""));

        valBatt.setText(s.batteryCap + "%");
        Motion.animateProgress(barBatt, s.batteryCap);
        String charge = m.chargingPaused ? I18n.t("限充中", "Paused")
                : s.isNotCharging() ? I18n.t("停止充电", "Not charging") : s.batteryStatus;
        subBatt.setText(charge + (m.volts > 0 ? String.format(Locale.US, " · %.2f V", m.volts) : ""));

        valRam.setText(String.format(Locale.US, "%.1f / %.1f G", s.ramUsedMb / 1024.0, s.ramTotalMb / 1024.0));
        Motion.animateProgress(barRam, s.ramUsedPct());
        subRam.setText(m.zramGiB > 0 && m.zramRatio > 0
                ? String.format(Locale.US, "ZRAM %.2f G · %.1f×", m.zramGiB, m.zramRatio)
                : String.format(Locale.US, "Swap %.1f / %.0f G", s.swapUsedMb / 1024.0, s.swapTotalMb / 1024.0));

        valUfs.setText(m.storageFresh ? s.ufsAvail + I18n.t(" 可用", " Free") : "—");
        Motion.animateProgress(barUfs, m.storageFresh ? s.ufsUsedPct : 0);
        subUfs.setText(m.vaultReady ? String.format(Locale.US, I18n.t("已用 %s · %d 篇笔记", "Used %s · %d notes"),
                s.ufsUsed, s.obsidianFiles) : I18n.t("镜像未就绪", "Mirror pending"));

        thermalState.setVisibility(m.v2 ? VISIBLE : GONE);
        policySource.setVisibility(m.v2 && m.serviceAge >= 0 ? VISIBLE : GONE);
        if (m.v2) {
            int status = power == null ? -1 : power.getCurrentThermalStatus();
            String label = switch (status) {
                case 0 -> I18n.t("正常", "Normal");
                case 1 -> I18n.t("轻度", "Light");
                case 2 -> I18n.t("中度", "Moderate");
                case -1 -> "—";
                default -> I18n.t("严重", "Severe") + " (" + status + ")";
            };
            thermalState.setTextColor(status >= 3 ? DesignSystem.ERR : status > 0 ? DesignSystem.WARN : DesignSystem.TEXT_SECONDARY);
            thermalState.setText((m.socC <= 0 ? "CPU —" : String.format(Locale.US, I18n.t("CPU 最高 %.1f°C", "CPU peak %.1f°C"), m.socC))
                    + I18n.t("  ·  系统热状态 ", "  ·  Thermal ") + label);
            if (m.serviceAge >= 0) {
                policySource.setText(I18n.t("服务采样 ", "Services ") + m.serviceAge + I18n.t(" 秒前", "s ago"));
            }
        }

        if (!s.guardRunning) {
            txtGuardBadge.setText(I18n.t("守护停止", "Guard Off"));
            DesignSystem.styleStatusPill(txtGuardBadge, DesignSystem.ERR);
        } else if (s.thermalThrottled) {
            txtGuardBadge.setText(I18n.t("温控限频", "Throttling"));
            DesignSystem.styleStatusPill(txtGuardBadge, DesignSystem.ERR);
        } else {
            txtGuardBadge.setText(I18n.t("守护运行中", "Guard Active"));
            DesignSystem.styleStatusPill(txtGuardBadge, DesignSystem.OK);
        }
    }

    private void policyRow(int index, double current, double limit) {
        freq[index].setText(String.format(Locale.US, "%.2f / %.2f GHz", current, limit));
        int pct = limit > 0 ? (int) Math.round(Math.min(100.0, (current / limit) * 100.0)) : 0;
        Motion.animateProgress(policyBars[index], pct);
    }

    public void renderError(String errMsg) {
        this.lastSnapshot = null;
        workflowHost.setAlpha(0.55f);
        metricsHost.setAlpha(0.55f);
        policyCard.setAlpha(0.55f);
        quickCard.setAlpha(0.55f);
        thermCard.setAlpha(0.55f);
        applyWorkflowHub(WorkflowReadiness.stale());
        txtOnlineSummary.setText(I18n.t("数据已过期 · 点击查看服务", "Stale data · View Services"));
        valTemp.setText("—");
        valUsb.setText("—");
        valMode.setText("—");
        heroTargetService = "";
        quick1Target = "debian";
        updateQuick1Label();
        heroDotBg.setColor(DesignSystem.ERR);
        applyHeroSurface(DesignSystem.ERR);
        heroTitle.setText(I18n.t("遥测数据已过期", "Stale telemetry"));
        heroSub.setText(errMsg);
        heroAttention.setVisibility(GONE);
    }

    private void renderWorkflowHub(TelemetrySnapshot s) {
        applyWorkflowHub(WorkflowReadiness.evaluate(
                s, RuntimeLocator.getDetected(), privilegeMode, notesProbeState, backupStatus));
    }

    private void applyWorkflowHub(WorkflowReadiness.HubState hub) {
        bindWorkflowCard(wfNotesTile, wfNotesTitle, wfNotesDot, wfNotesStatus, wfNotesSub, hub.notes);
        bindWorkflowCard(wfMediaTile, wfMediaTitle, wfMediaDot, wfMediaStatus, wfMediaSub, hub.media);
        bindWorkflowCard(wfComputeTile, wfComputeTitle, wfComputeDot, wfComputeStatus, wfComputeSub, hub.compute);
        bindWorkflowCard(wfBackupTile, wfBackupTitle, wfBackupDot, wfBackupStatus, wfBackupSub, hub.backup);
    }

    private static void bindWorkflowCard(View tile, TextView title, GradientDrawable dot,
                                         TextView pill, TextView sub, WorkflowReadiness.CardState state) {
        int color = switch (state.tone) {
            case OK -> DesignSystem.OK;
            case ACCENT -> DesignSystem.ACCENT;
            case WARN -> DesignSystem.WARN;
            case MUTED -> DesignSystem.TEXT_TERTIARY;
        };
        dot.setColor(color);
        pill.setText(state.pill);
        DesignSystem.styleStatusPill(pill, color);
        sub.setText(state.subtitle);
        tile.setContentDescription(title.getText() + ", " + state.pill + ", " + state.subtitle);
    }

    private static LinearLayout workflowTile(Context ctx, TextView title, GradientDrawable dotBg,
                                             TextView pill, TextView sub, Runnable onTap) {
        LinearLayout card = DesignSystem.col(ctx);
        card.setBackground(DesignSystem.interactiveBox(ctx,
                DesignSystem.SURFACE, DesignSystem.SURFACE_PRESSED, DesignSystem.HAIRLINE, DesignSystem.RADIUS_LG));
        card.setMinimumHeight(DesignSystem.dp(ctx, 84));
        int p = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        card.setPadding(p, p, p, p);
        card.setFocusable(true);
        Motion.attachPress(card);
        card.setOnClickListener(v -> onTap.run());

        LinearLayout hdr = DesignSystem.row(ctx);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View dot = new View(ctx);
        dot.setBackground(dotBg);
        dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int dotPx = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dotPx, dotPx);
        dLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        dLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        hdr.addView(dot, dLp);
        hdr.addView(pill);
        card.addView(hdr);

        sub.setMaxLines(2);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        card.addView(sub, sLp);
        return card;
    }

    private static TextView kpiValue(Context ctx, String text) {
        TextView t = DesignSystem.tnum(ctx, text,
                DesignSystem.TYPE_KPI, DesignSystem.LH_KPI, DesignSystem.TEXT_PRIMARY, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private static LinearLayout stripCol(Context ctx, TextView k, TextView v) {
        LinearLayout col = DesignSystem.col(ctx);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        k.setGravity(Gravity.CENTER_HORIZONTAL);
        k.setMaxLines(2);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(k, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        col.addView(v, lp);
        return col;
    }

    private static LinearLayout tile(Context ctx, TextView label, TextView val, ProgressBar bar, TextView sub) {
        LinearLayout card = DesignSystem.col(ctx);
        card.setBackground(DesignSystem.box(ctx,
                DesignSystem.SURFACE, DesignSystem.HAIRLINE, DesignSystem.RADIUS_LG, DesignSystem.HAIRLINE_DP));
        int p = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        card.setPadding(p, p, p, p);
        card.addView(label);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        card.addView(val, vLp);
        if (bar != null) {
            card.addView(bar);
        }
        sub.setMaxLines(2);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(sub);
        return card;
    }

    private static void detach(View v) {
        if (v.getParent() instanceof ViewGroup vg) {
            vg.removeView(v);
        }
    }
}
