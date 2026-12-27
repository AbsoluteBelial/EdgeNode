package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.domain.BootstrapPlan;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ServicesView extends ScrollView {
    public interface Callbacks {
        void onOpenService(String serviceId);
        void onInlineAction(String actionKey, String label);
    }

    private static final int ROW_MIN_HEIGHT_DP = 56;
    // SPACE_4 (16) left pad + DOT_DP (8) + SPACE_3 (12) gap = 36dp exact text alignment
    private static final int DIVIDER_INSET_DP = DesignSystem.SPACE_4 + DesignSystem.DOT_DP + DesignSystem.SPACE_3;

    private static final class RowHolder {
        final View rowView;
        final View dividerBefore;
        final ServiceItem.Group group;
        final GradientDrawable dotBg;
        final TextView name;
        final TextView summary;
        final TextView status;
        final TextView quickBtn;
        ServiceItem.State state = ServiceItem.State.IDLE;
        String boundActionKey = "";
        String boundActionLabel = "";
        int lastDotColor = 0;

        RowHolder(View rowView, View dividerBefore, ServiceItem.Group group,
                  GradientDrawable dotBg, TextView name, TextView summary, TextView status, TextView quickBtn) {
            this.rowView = rowView;
            this.dividerBefore = dividerBefore;
            this.group = group;
            this.dotBg = dotBg;
            this.name = name;
            this.summary = summary;
            this.status = status;
            this.quickBtn = quickBtn;
        }
    }

    private final Callbacks callbacks;
    private final LinearLayout content;
    private final TextView[] filterBtns = new TextView[3];
    private final GradientDrawable activeFilterBg;
    private final Map<ServiceItem.Group, TextView> groupHeaders = new HashMap<>(4);
    private final Map<ServiceItem.Group, LinearLayout> groupCards = new HashMap<>(4);
    private final Map<String, RowHolder> holders = new HashMap<>(12);
    private final List<RowHolder> orderedHolders = new ArrayList<>(12);
    private boolean skeletonBuilt = false;
    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private int filterMode = 0;

    public ServicesView(Context ctx, Callbacks callbacks) {
        super(ctx);
        this.callbacks = callbacks;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);

        activeFilterBg = DesignSystem.activeSegmentBg(ctx);

        content = DesignSystem.col(ctx);

        // Unified 3-segment status filter strip
        LinearLayout filterTrack = DesignSystem.segmentTrack(ctx);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        filterTrack.setLayoutParams(fLp);

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView b = DesignSystem.segmentBtn(ctx, true);
            b.setOnClickListener(v -> {
                if (filterMode != idx) {
                    filterMode = idx;
                    updateFilterStyle();
                    applyFilter();
                }
            });
            filterBtns[i] = b;
            filterTrack.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        content.addView(filterTrack);

        addView(DesignSystem.maxWidthContainer(ctx, content, DesignSystem.MAX_WIDTH_DASHBOARD_DP));
        applyResponsiveLayout();
        applyLanguage();
        updateFilterStyle();
    }

    public void applyResponsiveLayout() {
        DesignSystem.applyPagePadding(content);
    }

    public void setPrivilegeMode(PrivilegeMode mode) {
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        for (RowHolder h : orderedHolders) {
            updateQuickBtnEnabled(h);
        }
    }

    public void applyLanguage() {
        filterBtns[0].setText(I18n.t("全部 (10)", "All (10)"));
        filterBtns[1].setText(I18n.t("运行中", "Active"));
        filterBtns[2].setText(I18n.t("待机 / 异常", "Idle / Alert"));
        for (Map.Entry<ServiceItem.Group, TextView> e : groupHeaders.entrySet()) {
            e.getValue().setText(e.getKey().title());
        }
    }

    public void render(TelemetrySnapshot snapshot) {
        List<ServiceItem> items = ServiceCatalogMapper.map(snapshot);
        if (items.isEmpty()) return;
        if (!skeletonBuilt) {
            buildSkeleton(items);
            skeletonBuilt = true;
        }
        int activeCount = 0;
        for (ServiceItem item : items) {
            RowHolder h = holders.get(item.id);
            if (h == null) continue;
            h.state = item.state;
            if (isRunningState(item.state)) activeCount++;

            int stateColor = DesignSystem.colorForState(item.state);
            if (h.lastDotColor != stateColor) {
                h.dotBg.setColor(stateColor);
                h.status.setTextColor(stateColor);
                h.lastDotColor = stateColor;
            }
            if (!item.name.equals(h.name.getText().toString())) h.name.setText(item.name);
            if (!item.summary.equals(h.summary.getText().toString())) h.summary.setText(item.summary);
            if (!item.statusLabel.equals(h.status.getText().toString())) h.status.setText(item.statusLabel);

            h.boundActionKey = item.actionKey;
            h.boundActionLabel = item.actionLabel;
            if (item.hasQuickAction()) {
                h.quickBtn.setVisibility(VISIBLE);
                if (!item.actionLabel.equals(h.quickBtn.getText().toString())) {
                    h.quickBtn.setText(item.actionLabel);
                }
                updateQuickBtnEnabled(h);
            } else {
                h.quickBtn.setVisibility(GONE);
            }
        }
        filterBtns[1].setText(I18n.t("运行中 (" + activeCount + ")", "Active (" + activeCount + ")"));
        int idleCount = items.size() - activeCount;
        filterBtns[2].setText(I18n.t("待机 (" + idleCount + ")", "Idle (" + idleCount + ")"));
        applyFilter();
    }

    private void buildSkeleton(List<ServiceItem> items) {
        Context ctx = getContext();
        for (ServiceItem.Group group : ServiceItem.Group.values()) {
            TextView hdr = DesignSystem.sectionLabel(ctx, group.title());
            groupHeaders.put(group, hdr);
            content.addView(hdr);

            LinearLayout groupCard = DesignSystem.cardFlat(ctx, DesignSystem.SPACE_6);
            groupCards.put(group, groupCard);
            boolean first = true;
            for (ServiceItem item : items) {
                if (item.group != group) continue;
                View divider = null;
                if (!first) {
                    divider = DesignSystem.hairline(ctx, DIVIDER_INSET_DP);
                    groupCard.addView(divider);
                }
                groupCard.addView(createRow(ctx, item, divider));
                first = false;
            }
            content.addView(groupCard);
        }
    }

    private View createRow(Context ctx, ServiceItem item, View dividerBefore) {
        LinearLayout row = DesignSystem.row(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(DesignSystem.dp(ctx, ROW_MIN_HEIGHT_DP));
        row.setFocusable(true);
        int hPad = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        int vPad = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        row.setPadding(hPad, vPad, hPad, vPad);
        Motion.attachPress(row);
        row.setOnClickListener(v -> callbacks.onOpenService(item.id));

        GradientDrawable dotBg = DesignSystem.dotBox(DesignSystem.TEXT_TERTIARY);
        View dot = new View(ctx);
        dot.setBackground(dotBg);
        dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                DesignSystem.dp(ctx, DesignSystem.DOT_DP), DesignSystem.dp(ctx, DesignSystem.DOT_DP));
        dLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        row.addView(dot, dLp);

        LinearLayout mid = DesignSystem.col(ctx);
        TextView name = DesignSystem.tv(ctx, item.name,
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        TextView summary = DesignSystem.tv(ctx, item.summary,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        summary.setMaxLines(2);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        mid.addView(name);
        mid.addView(summary, sLp);
        row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView status = DesignSystem.tv(ctx, item.statusLabel,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, true);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        row.addView(status, stLp);

        TextView quickBtn = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        row.addView(quickBtn, qLp);

        TextView chevron = DesignSystem.tv(ctx, "›",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_TERTIARY, false);
        chevron.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        row.addView(chevron, cLp);

        RowHolder holder = new RowHolder(row, dividerBefore, item.group, dotBg, name, summary, status, quickBtn);
        quickBtn.setOnClickListener(v -> {
            if (!holder.boundActionKey.isEmpty()) {
                callbacks.onInlineAction(holder.boundActionKey, holder.boundActionLabel);
            }
        });
        holders.put(item.id, holder);
        orderedHolders.add(holder);
        return row;
    }

    private void updateFilterStyle() {
        for (int i = 0; i < 3; i++) {
            boolean active = i == filterMode;
            filterBtns[i].setSelected(active);
            filterBtns[i].setTextColor(active ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_SECONDARY);
            filterBtns[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            filterBtns[i].setBackground(active ? activeFilterBg : null);
        }
    }

    private void applyFilter() {
        if (!skeletonBuilt) return;
        for (ServiceItem.Group group : ServiceItem.Group.values()) {
            int visibleInGroup = 0;
            for (RowHolder h : orderedHolders) {
                if (h.group != group) continue;
                boolean show = matchesFilter(h.state);
                h.rowView.setVisibility(show ? VISIBLE : GONE);
                if (h.dividerBefore != null) {
                    h.dividerBefore.setVisibility(show && visibleInGroup > 0 ? VISIBLE : GONE);
                }
                if (show) visibleInGroup++;
            }
            int gVis = visibleInGroup > 0 ? VISIBLE : GONE;
            TextView hdr = groupHeaders.get(group);
            LinearLayout card = groupCards.get(group);
            if (hdr != null) hdr.setVisibility(gVis);
            if (card != null) card.setVisibility(gVis);
        }
    }

    private boolean matchesFilter(ServiceItem.State state) {
        if (filterMode == 0) return true;
        if (filterMode == 1) return isRunningState(state);
        return !isRunningState(state);
    }

    private static boolean isRunningState(ServiceItem.State state) {
        return state == ServiceItem.State.RUNNING || state == ServiceItem.State.ACTIVE;
    }

    private void updateQuickBtnEnabled(RowHolder h) {
        boolean needsPriv = h.boundActionKey.startsWith("svc:");
        boolean enabled = !needsPriv
                || privilegeMode.hasRoot()
                || (privilegeMode.hasShell() && !BootstrapPlan.requiresRootOnly(h.boundActionKey));
        DesignSystem.setEnabledVisual(h.quickBtn, enabled);
    }
}
