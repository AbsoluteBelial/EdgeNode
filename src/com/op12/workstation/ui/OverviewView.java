package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.data.AlertEvaluator;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.model.AlertItem;
import com.op12.workstation.model.TelemetrySnapshot;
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
    private final LinearLayout heroCard;
    private final LinearLayout quickCard;
    private final LinearLayout quickContent;
    private final LinearLayout quickChipsRow;
    private final LinearLayout metricsHost;
    private final LinearLayout tileCpu, tileBatt, tileRam, tileUfs;
    private final LinearLayout thermCard;
    private final GradientDrawable heroDotBg;
    private final TextView heroTitle, heroSub, heroChevron;
    private final TextView lblUsb, valUsb, lblMode, valMode, lblTemp, valTemp;
    private final TextView txtOnlineSummary, btnQuick1, btnQuick2;
    private final TextView secHardware, secThermal, thTitle, txtGuardBadge;
    private final TextView lblCpu, valCpu, subCpu;
    private final TextView lblBatt, valBatt, subBatt;
    private final TextView lblRam, valRam, subRam;
    private final TextView lblUfs, valUfs, subUfs;
    private final ProgressBar barBatt, barRam, barUfs;
    private final SparklineView sparkline;

    private String heroTargetService = "";
    private boolean usbDrifted = false;

    public OverviewView(Context ctx, Callbacks callbacks) {
        super(ctx);
        this.callbacks = callbacks;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);

        root = DesignSystem.col(ctx);

        // 1. Hero Health Card + Quick Operational Strip (16:8 on Expanded, stacked on Compact/Medium)
        topHost = DesignSystem.col(ctx);
        heroCard = DesignSystem.card(ctx, DesignSystem.SPACE_0);
        heroCard.setBackground(DesignSystem.interactiveBox(
                ctx, DesignSystem.SURFACE, DesignSystem.SURFACE_PRESSED, DesignSystem.HAIRLINE, DesignSystem.RADIUS_LG));
        heroCard.setFocusable(true);
        Motion.attachPress(heroCard);
        heroCard.setOnClickListener(v -> {
            if ("usb_reset".equals(heroTargetService)) {
                callbacks.onFixUsb();
            } else if (!heroTargetService.isEmpty()) {
                callbacks.onOpenService(heroTargetService);
            } else {
                callbacks.onJumpServices();
            }
        });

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
        heroTop.addView(heroTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        heroChevron = DesignSystem.tv(ctx, "›",
                DesignSystem.TYPE_H1, DesignSystem.LH_H1, DesignSystem.TEXT_TERTIARY, false);
        heroChevron.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        heroTop.addView(heroChevron);
        heroCard.addView(heroTop);

        heroSub = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout.LayoutParams hsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hsLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        hsLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        heroCard.addView(heroSub, hsLp);

        heroCard.addView(DesignSystem.hairline(ctx, DesignSystem.SPACE_0));

        lblUsb = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valUsb = DesignSystem.mono(ctx, "--",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        lblMode = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valMode = DesignSystem.mono(ctx, "--",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        lblTemp = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valTemp = DesignSystem.mono(ctx, "--",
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
        ((LinearLayout.LayoutParams) strip.getLayoutParams()).topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        heroCard.addView(strip);

        // 2. Quick Operational Strip
        quickCard = DesignSystem.card(ctx, DesignSystem.SPACE_0);
        quickContent = DesignSystem.row(ctx);
        quickContent.setGravity(Gravity.CENTER_VERTICAL);
        txtOnlineSummary = DesignSystem.mono(ctx, "-- / 9",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_SECONDARY, true);
        txtOnlineSummary.setGravity(Gravity.CENTER_VERTICAL);
        txtOnlineSummary.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        txtOnlineSummary.setFocusable(true);
        txtOnlineSummary.setOnClickListener(v -> callbacks.onJumpServices());

        quickChipsRow = DesignSystem.row(ctx);
        quickChipsRow.setGravity(Gravity.CENTER_VERTICAL);
        btnQuick1 = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnQuick1.setOnClickListener(v -> {
            if (usbDrifted) callbacks.onFixUsb();
            else callbacks.onOpenService("debian");
        });
        LinearLayout.LayoutParams q1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        q1Lp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        quickChipsRow.addView(btnQuick1, q1Lp);

        btnQuick2 = DesignSystem.chip(ctx, "",
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnQuick2.setOnClickListener(v -> callbacks.onOpenService("obsidian"));
        quickChipsRow.addView(btnQuick2);

        quickCard.addView(quickContent);

        root.addView(topHost);

        // 3. Responsive Hardware Metrics Grid (2x2 on Compact, 4x1 on Medium/Expanded via 24-col grid)
        secHardware = DesignSystem.sectionLabel(ctx, "");
        root.addView(secHardware);

        lblCpu = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
        valCpu = kpiValue(ctx, "--");
        subCpu = DesignSystem.tv(ctx, "--",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        tileCpu = tile(ctx, lblCpu, valCpu, null, subCpu);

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
        mhLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_6);
        root.addView(metricsHost, mhLp);

        // 4. Thermal Sparkline Card
        secThermal = DesignSystem.sectionLabel(ctx, "");
        root.addView(secThermal);
        thermCard = DesignSystem.card(ctx, DesignSystem.SPACE_0);
        LinearLayout thermHdr = DesignSystem.row(ctx);
        thermHdr.setGravity(Gravity.CENTER_VERTICAL);
        thTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_PRIMARY, true);
        thermHdr.addView(thTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        txtGuardBadge = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.OK, true);
        thermHdr.addView(txtGuardBadge);
        thermCard.addView(thermHdr);

        sparkline = new SparklineView(ctx);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, DesignSystem.dp(ctx, 128));
        spLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        thermCard.addView(sparkline, spLp);
        root.addView(thermCard);

        addView(DesignSystem.maxWidthContainer(ctx, root, DesignSystem.MAX_WIDTH_DASHBOARD_DP));
        applyResponsiveLayout();
        applyLanguage();
    }

    public void applyResponsiveLayout() {
        Context ctx = getContext();
        DesignSystem.applyPagePadding(root);

        int padPx = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        heroCard.setPadding(padPx, padPx, padPx, padPx);
        quickCard.setPadding(padPx, padPx, padPx, padPx);
        tileCpu.setPadding(padPx, padPx, padPx, padPx);
        tileBatt.setPadding(padPx, padPx, padPx, padPx);
        tileRam.setPadding(padPx, padPx, padPx, padPx);
        tileUfs.setPadding(padPx, padPx, padPx, padPx);
        thermCard.setPadding(padPx, padPx, padPx, padPx);

        int gutterDp = DesignSystem.gridGutterDp(ctx);
        boolean expanded = DesignSystem.windowSizeClass(ctx) == DesignSystem.WindowSizeClass.EXPANDED;

        detach(txtOnlineSummary);
        detach(quickChipsRow);
        quickContent.removeAllViews();
        if (expanded) {
            quickContent.setOrientation(LinearLayout.VERTICAL);
            quickContent.setGravity(Gravity.START);
            quickContent.addView(txtOnlineSummary, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams qcLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qcLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
            quickContent.addView(quickChipsRow, qcLp);
        } else {
            quickContent.setOrientation(LinearLayout.HORIZONTAL);
            quickContent.setGravity(Gravity.CENTER_VERTICAL);
            quickContent.addView(txtOnlineSummary, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            quickContent.addView(quickChipsRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        detach(heroCard);
        detach(quickCard);
        topHost.removeAllViews();

        if (expanded) {
            topHost.addView(DesignSystem.gridRow24(ctx,
                    new View[]{heroCard, quickCard},
                    new int[]{16, 8},
                    gutterDp,
                    DesignSystem.SPACE_6));
        } else {
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
            topHost.addView(heroCard, hLp);

            LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_6);
            topHost.addView(quickCard, qLp);
        }

        DesignSystem.populateAdaptiveGrid(ctx, metricsHost,
                Arrays.asList(tileCpu, tileBatt, tileRam, tileUfs),
                2, 4, 4, gutterDp, gutterDp);
    }

    public void applyLanguage() {
        lblUsb.setText(I18n.t("USB 隔离", "USB Mode"));
        lblMode.setText(I18n.t("性能档位", "Profile"));
        lblTemp.setText(I18n.t("机身壳温", "Shell Temp"));
        secHardware.setText(I18n.t("核心硬件遥测", "HARDWARE TELEMETRY"));
        lblCpu.setText("CPU / GPU");
        lblBatt.setText(I18n.t("电池与旁路", "Battery & Bypass"));
        lblRam.setText(I18n.t("内存 · ZRAM", "Memory · ZRAM"));
        lblUfs.setText(I18n.t("UFS 4.0 存储", "UFS 4.0 Storage"));
        secThermal.setText(I18n.t("热力学趋势", "THERMAL TREND"));
        thTitle.setText(I18n.t("实时壳温 / 电池曲线", "Live Shell & Battery Curve"));
        btnQuick1.setText(usbDrifted ? I18n.t("修复 USB", "Fix USB") : I18n.t("Debian 实验台", "Debian Lab"));
        btnQuick2.setText(I18n.t("Obsidian 节点", "Obsidian"));
        if (heroTitle.getText().length() == 0) {
            heroTitle.setText(I18n.t("正在连接节点遥测...", "Connecting to node telemetry..."));
            heroSub.setText(I18n.t("等待本地只读桥接返回", "Awaiting local loopback bridge"));
        }
        sparkline.applyLanguage();
    }

    public void pushThermalSample(TelemetrySnapshot s) {
        sparkline.pushSample(s.shellTempC, s.battTempC);
    }

    public void render(TelemetrySnapshot s) {
        List<AlertItem> alerts = AlertEvaluator.evaluate(s);
        if (alerts.isEmpty()) {
            heroTargetService = "";
            heroDotBg.setColor(DesignSystem.OK);
            heroTitle.setText(I18n.t("边缘节点运行正常", "EdgeNode Healthy"));
            String ts = s.tailscaleIp.isEmpty() ? I18n.t("Tailscale 离线", "Tailscale offline") : ("Tailscale " + s.tailscaleIp);
            String ls = s.activeLeases.isEmpty()
                    ? I18n.t("无活跃租约", "No leases")
                    : (I18n.t("租约: ", "Leases: ") + String.join(", ", s.activeLeases));
            heroSub.setText(ts + " · " + ls);
        } else {
            AlertItem top = alerts.get(0);
            heroTargetService = top.serviceId;
            boolean crit = top.severity == AlertItem.Severity.CRITICAL;
            heroDotBg.setColor(crit ? DesignSystem.ERR : DesignSystem.WARN);
            String extra = alerts.size() > 1 ? (" (+" + (alerts.size() - 1) + ")") : "";
            heroTitle.setText(top.title + extra);
            heroSub.setText(top.detail);
        }

        usbDrifted = !s.usbClean;
        valUsb.setText(s.usbClean ? I18n.t("纯充电", "Charge") : s.usbFunction);
        valUsb.setTextColor(s.usbClean ? DesignSystem.OK : DesignSystem.WARN);
        btnQuick1.setText(usbDrifted ? I18n.t("修复 USB", "Fix USB") : I18n.t("Debian 实验台", "Debian Lab"));
        btnQuick1.setTextColor(usbDrifted ? DesignSystem.WARN : DesignSystem.ACCENT);

        valMode.setText(I18n.perfMode(s.perfMode) + (s.perfLock.isEmpty() ? "" : "*"));
        valMode.setTextColor("workstation".equals(s.perfMode) ? DesignSystem.ACCENT : DesignSystem.TEXT_PRIMARY);

        valTemp.setText(String.format(Locale.US, "%.1f°C", s.shellTempC));
        valTemp.setTextColor(s.thermalThrottled ? DesignSystem.ERR : DesignSystem.TEXT_PRIMARY);

        int online = ServiceCatalogMapper.countOnline(s);
        txtOnlineSummary.setText(String.format(Locale.US,
                I18n.t("节点在线 %d / 9", "Active Nodes %d / 9"), online));

        valCpu.setText(String.format(Locale.US, "X4 %.2fG", s.p7MaxGhz));
        subCpu.setText(String.format(Locale.US, "A720 %.2fG · GPU %dM", s.p2MaxGhz, s.gpuCurMhz));

        valBatt.setText(s.batteryCap + "%");
        Motion.animateProgress(barBatt, s.batteryCap);
        subBatt.setText(s.isBypassActive() ? I18n.t("80% 旁路供电", "80% Bypass Power") : s.batteryStatus);

        valRam.setText(String.format(Locale.US, "%.1f / %.0fG", s.ramUsedMb / 1024.0, s.ramTotalMb / 1024.0));
        Motion.animateProgress(barRam, s.ramUsedPct());
        subRam.setText(String.format(Locale.US, "ZRAM %.1f / %.0fG", s.swapUsedMb / 1024.0, s.swapTotalMb / 1024.0));

        valUfs.setText(s.ufsAvail + I18n.t(" 可用", " Free"));
        Motion.animateProgress(barUfs, s.ufsUsedPct);
        subUfs.setText(String.format(Locale.US, I18n.t("已用 %s · %d 篇笔记", "Used %s · %d notes"),
                s.ufsUsed, s.obsidianFiles));

        if (!s.guardRunning) {
            txtGuardBadge.setText(I18n.t("守护停止", "Guard Off"));
            txtGuardBadge.setTextColor(DesignSystem.ERR);
        } else if (s.thermalThrottled) {
            txtGuardBadge.setText(I18n.t("43.5°C 限频", "Throttling"));
            txtGuardBadge.setTextColor(DesignSystem.ERR);
        } else {
            txtGuardBadge.setText(I18n.t("43.5°C 守护正常", "43.5°C Guard OK"));
            txtGuardBadge.setTextColor(DesignSystem.OK);
        }
    }

    public void renderError(String errMsg) {
        heroDotBg.setColor(DesignSystem.ERR);
        heroTitle.setText(I18n.t("遥测通道离线", "Telemetry Offline"));
        heroSub.setText(errMsg);
    }

    private static TextView kpiValue(Context ctx, String text) {
        TextView t = DesignSystem.mono(ctx, text,
                DesignSystem.TYPE_KPI, DesignSystem.LH_KPI, DesignSystem.TEXT_PRIMARY, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private static LinearLayout stripCol(Context ctx, TextView k, TextView v) {
        LinearLayout col = DesignSystem.col(ctx);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        k.setGravity(Gravity.CENTER_HORIZONTAL);
        k.setSingleLine(true);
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
                DesignSystem.SURFACE, DesignSystem.HAIRLINE, DesignSystem.RADIUS_LG, 1));
        int p = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        card.setPadding(p, p, p, p);
        card.addView(label);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        card.addView(val, vLp);
        if (bar != null) {
            card.addView(bar);
            card.addView(sub);
        } else {
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
            card.addView(sub, sLp);
        }
        return card;
    }

    private static void detach(View v) {
        if (v.getParent() instanceof ViewGroup vg) {
            vg.removeView(v);
        }
    }
}
