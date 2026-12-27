package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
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
import java.util.List;
import java.util.Locale;

public final class OverviewView extends ScrollView {
    public interface Callbacks {
        void onOpenService(String serviceId);
        void onJumpServices();
        void onFixUsb();
    }

    private final Callbacks callbacks;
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

        LinearLayout root = DesignSystem.col(ctx);
        int g = DesignSystem.dp(ctx, DesignSystem.GUTTER_DP);
        root.setPadding(g, DesignSystem.dp(ctx, 8), g, DesignSystem.dp(ctx, 20));

        // 1. Hero Health Card (clickable -> jumps to alert target or Services)
        LinearLayout hero = DesignSystem.card(ctx, 16, 12);
        Motion.attachPress(hero);
        hero.setOnClickListener(v -> {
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
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(DesignSystem.dp(ctx, 9), DesignSystem.dp(ctx, 9));
        dLp.rightMargin = DesignSystem.dp(ctx, 10);
        heroTop.addView(heroDot, dLp);

        heroTitle = DesignSystem.tv(ctx, "", 15.5f, DesignSystem.TEXT_PRIMARY, true);
        heroTop.addView(heroTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        heroChevron = DesignSystem.tv(ctx, "›", 18f, DesignSystem.TEXT_TERTIARY, false);
        heroTop.addView(heroChevron);
        hero.addView(heroTop);

        heroSub = DesignSystem.tv(ctx, "", 12f, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout.LayoutParams hsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hsLp.topMargin = DesignSystem.dp(ctx, 4);
        hsLp.bottomMargin = DesignSystem.dp(ctx, 14);
        hero.addView(heroSub, hsLp);

        hero.addView(DesignSystem.hairline(ctx, 0));

        LinearLayout strip = DesignSystem.row(ctx);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = DesignSystem.dp(ctx, 12);
        strip.setLayoutParams(stLp);

        lblUsb = DesignSystem.tv(ctx, "", 11f, DesignSystem.TEXT_TERTIARY, false);
        valUsb = DesignSystem.mono(ctx, "--", 13.5f, DesignSystem.TEXT_PRIMARY, true);
        lblMode = DesignSystem.tv(ctx, "", 11f, DesignSystem.TEXT_TERTIARY, false);
        valMode = DesignSystem.mono(ctx, "--", 13.5f, DesignSystem.TEXT_PRIMARY, true);
        lblTemp = DesignSystem.tv(ctx, "", 11f, DesignSystem.TEXT_TERTIARY, false);
        valTemp = DesignSystem.mono(ctx, "--", 13.5f, DesignSystem.TEXT_PRIMARY, true);
        addStripCol(ctx, strip, lblUsb, valUsb);
        addStripCol(ctx, strip, lblMode, valMode);
        addStripCol(ctx, strip, lblTemp, valTemp);
        hero.addView(strip);
        root.addView(hero);

        // 2. Quick Operational Strip (1-tap access to live nodes or USB fix)
        LinearLayout quickCard = DesignSystem.card(ctx, 12, 14);
        LinearLayout qRow = DesignSystem.row(ctx);
        qRow.setGravity(Gravity.CENTER_VERTICAL);
        txtOnlineSummary = DesignSystem.mono(ctx, "-- / 9", 12f, DesignSystem.TEXT_SECONDARY, true);
        txtOnlineSummary.setOnClickListener(v -> callbacks.onJumpServices());
        qRow.addView(txtOnlineSummary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnQuick1 = DesignSystem.chip(ctx, "", DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnQuick1.setOnClickListener(v -> {
            if (usbDrifted) callbacks.onFixUsb();
            else callbacks.onOpenService("debian");
        });
        LinearLayout.LayoutParams q1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        q1Lp.rightMargin = DesignSystem.dp(ctx, 8);
        qRow.addView(btnQuick1, q1Lp);

        btnQuick2 = DesignSystem.chip(ctx, "", DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnQuick2.setOnClickListener(v -> callbacks.onOpenService("obsidian"));
        qRow.addView(btnQuick2);
        quickCard.addView(qRow);
        root.addView(quickCard);

        // 3. Symmetrical 2x2 Hardware Metrics Grid
        secHardware = DesignSystem.sectionLabel(ctx, "");
        root.addView(secHardware);

        lblCpu = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_TERTIARY, false);
        valCpu = DesignSystem.mono(ctx, "--", 17.5f, DesignSystem.TEXT_PRIMARY, true);
        subCpu = DesignSystem.tv(ctx, "--", 11f, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout tCpu = tile(ctx, lblCpu, valCpu, null, subCpu);

        lblBatt = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_TERTIARY, false);
        valBatt = DesignSystem.mono(ctx, "--%", 17.5f, DesignSystem.TEXT_PRIMARY, true);
        barBatt = DesignSystem.bar(ctx, DesignSystem.OK);
        subBatt = DesignSystem.tv(ctx, "--", 11f, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout tBatt = tile(ctx, lblBatt, valBatt, barBatt, subBatt);
        root.addView(DesignSystem.twoColRow(ctx, tCpu, tBatt, 10));

        lblRam = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_TERTIARY, false);
        valRam = DesignSystem.mono(ctx, "--", 17.5f, DesignSystem.TEXT_PRIMARY, true);
        barRam = DesignSystem.bar(ctx, DesignSystem.ACCENT);
        subRam = DesignSystem.tv(ctx, "--", 11f, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout tRam = tile(ctx, lblRam, valRam, barRam, subRam);

        lblUfs = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.TEXT_TERTIARY, false);
        valUfs = DesignSystem.mono(ctx, "--", 17.5f, DesignSystem.TEXT_PRIMARY, true);
        barUfs = DesignSystem.bar(ctx, DesignSystem.ACCENT_DEEP);
        subUfs = DesignSystem.tv(ctx, "--", 11f, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout tUfs = tile(ctx, lblUfs, valUfs, barUfs, subUfs);
        root.addView(DesignSystem.twoColRow(ctx, tRam, tUfs, 14));

        // 4. Thermal Sparkline Card
        secThermal = DesignSystem.sectionLabel(ctx, "");
        root.addView(secThermal);
        LinearLayout thermCard = DesignSystem.card(ctx, 16, 8);
        LinearLayout thermHdr = DesignSystem.row(ctx);
        thermHdr.setGravity(Gravity.CENTER_VERTICAL);
        thTitle = DesignSystem.tv(ctx, "", 13.5f, DesignSystem.TEXT_PRIMARY, true);
        thermHdr.addView(thTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        txtGuardBadge = DesignSystem.tv(ctx, "", 11.5f, DesignSystem.OK, true);
        thermHdr.addView(txtGuardBadge);
        thermCard.addView(thermHdr);

        sparkline = new SparklineView(ctx);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, DesignSystem.dp(ctx, 104));
        spLp.topMargin = DesignSystem.dp(ctx, 8);
        thermCard.addView(sparkline, spLp);
        root.addView(thermCard);

        addView(root);
        applyLanguage();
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
            heroSub.setText(ts + "  ·  " + ls);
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

    private static void addStripCol(Context ctx, LinearLayout row, TextView k, TextView v) {
        LinearLayout col = DesignSystem.col(ctx);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(k);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = DesignSystem.dp(ctx, 3);
        col.addView(v, lp);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private static LinearLayout tile(Context ctx, TextView label, TextView val, ProgressBar bar, TextView sub) {
        LinearLayout card = DesignSystem.col(ctx);
        card.setBackground(DesignSystem.box(ctx, DesignSystem.SURFACE, DesignSystem.HAIRLINE, DesignSystem.CARD_RADIUS_DP, 1));
        int p = DesignSystem.dp(ctx, 14);
        card.setPadding(p, p, p, p);
        card.addView(label);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = DesignSystem.dp(ctx, 4);
        card.addView(val, vLp);
        if (bar != null) card.addView(bar);
        card.addView(sub);
        return card;
    }
}
