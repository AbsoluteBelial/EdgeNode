package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.op12.workstation.data.RuntimeLocator;
import com.op12.workstation.domain.BootstrapPlan.PrivilegeMode;
import com.op12.workstation.domain.ServiceActionPolicy;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.domain.ServiceFilter;
import com.op12.workstation.domain.ServiceFilter.Criteria;
import com.op12.workstation.domain.ServiceFilter.Result;
import com.op12.workstation.domain.ServiceFilter.StatusFilter;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.model.WatchdogStatus;
import com.op12.workstation.model.WatchdogStatus.ServiceSupervision;
import com.op12.workstation.util.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ServicesView extends ScrollView {
    public interface Callbacks {
        void onOpenService(String serviceId);
        void onInlineAction(String actionKey, String label);
    }

    private static final int ROW_MIN_HEIGHT_DP = 64;
    private static final int DIVIDER_INSET_DP = DesignSystem.SPACE_4 + DesignSystem.DOT_DP + DesignSystem.SPACE_3;

    private static final class RowHolder {
        final String serviceId;
        final View rowView;
        final View dividerBefore;
        final ServiceItem.Group group;
        final GradientDrawable dotBg;
        final TextView name;
        final TextView summary;
        final TextView status;
        final TextView quickBtn;
        String boundActionKey = "";
        String boundActionLabel = "";
        int lastDotColor = 0;
        Boolean lastQuickEnabled = null;

        RowHolder(String serviceId, View rowView, View dividerBefore, ServiceItem.Group group,
                  GradientDrawable dotBg, TextView name, TextView summary, TextView status, TextView quickBtn) {
            this.serviceId = serviceId;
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

    private static final class SearchGlyphView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int sizePx;

        SearchGlyphView(Context ctx) {
            super(ctx);
            this.sizePx = DesignSystem.dp(ctx, DesignSystem.ICON_SM_DP);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, DesignSystem.dp(ctx, 2)));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(DesignSystem.TEXT_TERTIARY);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setFocusedState(boolean focused) {
            int target = focused ? DesignSystem.ACCENT : DesignSystem.TEXT_TERTIARY;
            if (paint.getColor() != target) {
                paint.setColor(target);
                invalidate();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(sizePx, sizePx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.43f;
            float cy = h * 0.43f;
            float r = Math.min(w, h) * 0.27f;
            canvas.drawCircle(cx, cy, r, paint);
            float start = r * 0.72f;
            canvas.drawLine(cx + start, cy + start, w * 0.80f, h * 0.80f, paint);
        }
    }

    private final Callbacks callbacks;
    private final LinearLayout content;

    // Local search + linked filter controls (constructed once; never rebuilt during telemetry refresh)
    private final LinearLayout searchBox;
    private final SearchGlyphView searchGlyph;
    private final EditText searchInput;
    private final TextView btnClearSearch;
    private final SegmentedControl filterControl;
    private final TextView txtResultSummary;
    private final TextView btnQuickReset;

    // Recoverable empty state card
    private final LinearLayout emptyStateCard;
    private final TextView txtEmptyTitle;
    private final TextView txtEmptyHint;
    private final LinearLayout emptyActionsRow;
    private final TextView btnEmptyPrimary;
    private final TextView btnEmptySecondary;

    // Watchdog supervision card
    private final LinearLayout watchCard;
    private final LinearLayout watchActionsRow;
    private final ConsoleOutputCard watchDiagCard;
    private final TextView txtWatchTitle;
    private final TextView txtWatchPill;
    private final TextView txtWatchMeta;
    private final TextView btnWatchToggle;
    private final TextView btnWatchMode;
    private final TextView btnWatchDiag;

    // Service group sections
    private final Map<ServiceItem.Group, LinearLayout> groupHeaderRows = new EnumMap<>(ServiceItem.Group.class);
    private final Map<ServiceItem.Group, TextView> groupHeaders = new EnumMap<>(ServiceItem.Group.class);
    private final Map<ServiceItem.Group, TextView> groupCounts = new EnumMap<>(ServiceItem.Group.class);
    private final Map<ServiceItem.Group, LinearLayout> groupCards = new EnumMap<>(ServiceItem.Group.class);
    private final Map<String, RowHolder> holders = new HashMap<>(12);
    private final List<RowHolder> orderedHolders = new ArrayList<>(12);

    private boolean skeletonBuilt = false;
    private boolean suppressSearchWatch = false;
    private PrivilegeMode privilegeMode = PrivilegeMode.NONE;
    private boolean offlineDiagRootAllowed = false;
    private TelemetrySnapshot lastSnapshot = null;
    private List<ServiceItem> lastItems = Collections.emptyList();
    private Criteria filterCriteria = Criteria.DEFAULT;
    private Result lastFilterResult = ServiceFilter.filter(Collections.emptyList(), Criteria.DEFAULT);
    private boolean lastWatchEnabled = true;
    private String lastWatchMode = "enforce";
    private String[] lastFilterLabels = new String[]{"", "", ""};
    private int emptyPrimaryAction = 0;   // 1=clearQuery, 2=resetStatus, 3=resetAll
    private int emptySecondaryAction = 0; // 1=clearQuery, 2=resetStatus, 3=resetAll

    public ServicesView(Context ctx, Callbacks callbacks) {
        super(ctx);
        this.callbacks = callbacks;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);

        content = DesignSystem.col(ctx);

        // Unified single-layer search bar (level 2 surface directly on page canvas; no nested box)
        searchBox = DesignSystem.row(ctx);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(DesignSystem.box(ctx, DesignSystem.SURFACE, DesignSystem.BORDER_SUBTLE,
                DesignSystem.RADIUS_LG, DesignSystem.HAIRLINE_DP));
        searchBox.setPadding(DesignSystem.dp(ctx, DesignSystem.SPACE_3), 0,
                DesignSystem.dp(ctx, DesignSystem.SPACE_1), 0);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);

        searchGlyph = new SearchGlyphView(ctx);
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        searchBox.addView(searchGlyph, gLp);

        searchInput = new EditText(ctx);
        searchInput.setBackgroundColor(Color.TRANSPARENT);
        searchInput.setHintTextColor(DesignSystem.TEXT_TERTIARY);
        searchInput.setTextColor(DesignSystem.TEXT_PRIMARY);
        searchInput.setHighlightColor(DesignSystem.ACCENT_TINT);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, DesignSystem.TYPE_BODY);
        searchInput.setSingleLine(true);
        searchInput.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
        searchInput.setGravity(Gravity.CENTER_VERTICAL);
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setPadding(0, DesignSystem.dp(ctx, DesignSystem.SPACE_2),
                DesignSystem.dp(ctx, DesignSystem.SPACE_2), DesignSystem.dp(ctx, DesignSystem.SPACE_2));
        searchInput.setOnFocusChangeListener((v, hasFocus) -> {
            searchGlyph.setFocusedState(hasFocus);
            searchBox.setBackground(DesignSystem.box(ctx, DesignSystem.SURFACE,
                    hasFocus ? DesignSystem.FOCUS_RING : DesignSystem.BORDER_SUBTLE,
                    DesignSystem.RADIUS_LG,
                    hasFocus ? DesignSystem.SPACE_05 : DesignSystem.HAIRLINE_DP));
        });
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideSoftKeyboard();
                return true;
            }
            return false;
        });
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressSearchWatch) return;
                String raw = s == null ? "" : s.toString();
                setVisibilityIfChanged(btnClearSearch, raw.isEmpty() ? GONE : VISIBLE);
                filterCriteria = filterCriteria.withQuery(raw);
                applyFilter();
            }
        });
        searchBox.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnClearSearch = DesignSystem.textAction(ctx, "", DesignSystem.ACCENT);
        btnClearSearch.setVisibility(GONE);
        btnClearSearch.setOnClickListener(v -> clearSearchQuery());
        searchBox.addView(btnClearSearch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(searchBox, sbLp);

        // Unified 3-segment gliding filter control linked to live search
        filterControl = new SegmentedControl(ctx, 3, true, idx -> {
            StatusFilter target = StatusFilter.fromSegmentIndex(idx);
            if (filterCriteria.statusFilter != target) {
                filterCriteria = filterCriteria.withStatusFilter(target);
                applyFilter();
            }
        });
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        content.addView(filterControl, fLp);

        // Live result counter strip (unboxed; tabular numerals; one-tap reset when filtered)
        LinearLayout summaryRow = DesignSystem.row(ctx);
        summaryRow.setGravity(Gravity.CENTER_VERTICAL);
        summaryRow.setPadding(DesignSystem.dp(ctx, DesignSystem.SPACE_1), 0,
                DesignSystem.dp(ctx, DesignSystem.SPACE_1), 0);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);

        txtResultSummary = DesignSystem.tnum(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        summaryRow.addView(txtResultSummary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnQuickReset = DesignSystem.textAction(ctx, "", DesignSystem.ACCENT);
        btnQuickReset.setVisibility(GONE);
        btnQuickReset.setOnClickListener(v -> resetAllFilters());
        summaryRow.addView(btnQuickReset, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(summaryRow, srLp);

        // Recoverable empty state card (shown only when filter/search returns 0 matches from >0 services)
        emptyStateCard = DesignSystem.card(ctx, DesignSystem.SPACE_4);
        emptyStateCard.setVisibility(GONE);

        txtEmptyTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_H2, DesignSystem.LH_H2, DesignSystem.TEXT_PRIMARY, true);
        emptyStateCard.addView(txtEmptyTitle);

        txtEmptyHint = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout.LayoutParams ehLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ehLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        emptyStateCard.addView(txtEmptyHint, ehLp);

        btnEmptyPrimary = DesignSystem.btn(ctx, "", DesignSystem.ButtonVariant.PRIMARY);
        btnEmptyPrimary.setOnClickListener(v -> runEmptyAction(emptyPrimaryAction));
        btnEmptySecondary = DesignSystem.btn(ctx, "", DesignSystem.ButtonVariant.SECONDARY);
        btnEmptySecondary.setOnClickListener(v -> runEmptyAction(emptySecondaryAction));

        emptyActionsRow = DesignSystem.row(ctx);
        LinearLayout.LayoutParams eaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eaLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        emptyActionsRow.setLayoutParams(eaLp);
        emptyActionsRow.addView(btnEmptyPrimary, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams esLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        esLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        emptyActionsRow.addView(btnEmptySecondary, esLp);
        emptyStateCard.addView(emptyActionsRow);
        content.addView(emptyStateCard);

        // Watchdog Supervision Card (symmetric header + equal-width 3-col action bar, 48dp targets)
        watchCard = DesignSystem.card(ctx, DesignSystem.SPACE_4);
        LinearLayout wTop = DesignSystem.row(ctx);
        wTop.setGravity(Gravity.CENTER_VERTICAL);
        txtWatchTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_PRIMARY, true);
        txtWatchTitle.setMaxLines(2);
        txtWatchTitle.setEllipsize(TextUtils.TruncateAt.END);
        wTop.addView(txtWatchTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        txtWatchPill = DesignSystem.statusPill(ctx, "--", DesignSystem.TEXT_SECONDARY);
        LinearLayout.LayoutParams wpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wpLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        wTop.addView(txtWatchPill, wpLp);
        watchCard.addView(wTop);

        txtWatchMeta = DesignSystem.tnum(ctx, "",
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, false);
        LinearLayout.LayoutParams wmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wmLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        watchCard.addView(txtWatchMeta, wmLp);

        int touchMinPx = DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP);
        btnWatchToggle = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        btnWatchToggle.setMinHeight(touchMinPx);
        btnWatchToggle.setOnClickListener(v -> callbacks.onInlineAction(
                lastWatchEnabled ? "watch:pause" : "watch:resume",
                lastWatchEnabled ? I18n.t("暂停自愈", "Pause Heal") : I18n.t("恢复自愈", "Resume Heal")));

        btnWatchMode = DesignSystem.chip(ctx, "",
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnWatchMode.setMinHeight(touchMinPx);
        btnWatchMode.setOnClickListener(v -> callbacks.onInlineAction(
                "observe".equals(lastWatchMode) ? "watch:enforce" : "watch:observe",
                "observe".equals(lastWatchMode) ? I18n.t("切回自动恢复", "Enforce Mode") : I18n.t("切至仅观察", "Observe Mode")));

        btnWatchDiag = DesignSystem.chip(ctx, "",
                DesignSystem.TEXT_PRIMARY, DesignSystem.SURFACE_ELEVATED, DesignSystem.BORDER_SUBTLE);
        btnWatchDiag.setMinHeight(touchMinPx);
        btnWatchDiag.setOnClickListener(v -> callbacks.onInlineAction(
                "ui:watch-diag", I18n.t("只读巡检诊断", "Read-Only Watchdog Diag")));

        watchActionsRow = DesignSystem.gridRow24(ctx,
                new View[]{btnWatchToggle, btnWatchMode, btnWatchDiag},
                new int[]{8, 8, 8},
                DesignSystem.SPACE_2,
                DesignSystem.SPACE_0);
        ((LinearLayout.LayoutParams) watchActionsRow.getLayoutParams()).topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_3);
        watchCard.addView(watchActionsRow);
        content.addView(watchCard);

        watchDiagCard = new ConsoleOutputCard(ctx, DesignSystem.SPACE_4, null);
        content.addView(watchDiagCard);

        addView(DesignSystem.maxWidthContainer(ctx, content, DesignSystem.MAX_WIDTH_DASHBOARD_DP));
        applyResponsiveLayout();
        applyLanguage();
        filterControl.setSelectedIndex(0, false);
    }

    public void applyResponsiveLayout() {
        Context ctx = getContext();
        DesignSystem.applyPagePadding(content);
        int padPx = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        watchCard.setPadding(padPx, padPx, padPx, padPx);
        watchDiagCard.setPadding(padPx, padPx, padPx, padPx);
        emptyStateCard.setPadding(padPx, padPx, padPx, padPx);
    }

    public void setPrivilegeMode(PrivilegeMode mode) {
        this.privilegeMode = mode == null ? PrivilegeMode.NONE : mode;
        for (RowHolder h : orderedHolders) {
            updateQuickBtnEnabled(h);
        }
        updateWatchButtons();
    }

    public void setOfflineDiagRootAllowed(boolean allowed) {
        this.offlineDiagRootAllowed = allowed;
        updateWatchButtons();
    }

    public void showWatchDiag(String title, boolean ok, String output) {
        watchDiagCard.showOutput(title, ok, output);
    }

    private void updateWatchButtons() {
        boolean canWrite = privilegeMode.hasRoot();
        setEnabledIfChanged(btnWatchToggle, canWrite);
        setEnabledIfChanged(btnWatchMode, canWrite);
        setEnabledIfChanged(btnWatchDiag, canWrite || offlineDiagRootAllowed);
    }

    public void applyLanguage() {
        // Never call searchInput.setText() here so user input, cursor, and IME state survive language switches.
        searchInput.setHint(I18n.t("搜索服务名、别名或用途（如 ssh / 转码）", "Search name, alias, or purpose (e.g. ssh)"));
        searchInput.setContentDescription(I18n.t("搜索服务", "Search services"));
        setTextIfChanged(btnClearSearch, I18n.t("清除", "Clear"));
        btnClearSearch.setContentDescription(I18n.t("清空搜索关键词", "Clear search query"));
        setTextIfChanged(btnQuickReset, I18n.t("重置", "Reset"));
        btnQuickReset.setContentDescription(I18n.t("重置搜索与筛选", "Reset search and filter"));

        setTextIfChanged(btnWatchDiag, I18n.t("只读诊断", "RO Diag"));
        watchDiagCard.applyLanguage();
        setTextIfChanged(txtWatchTitle, I18n.t("服务巡检与自愈", "Service Supervision"));
        if (txtWatchMeta.getText().length() == 0) {
            setTextIfChanged(txtWatchMeta, I18n.t("等待遥测状态（桥离线时可点只读诊断）", "Waiting for telemetry (tap RO Diag if offline)"));
            setTextIfChanged(btnWatchToggle, I18n.t("暂停自愈", "Pause Heal"));
            setTextIfChanged(btnWatchMode, I18n.t("仅观察", "Observe"));
        }
        for (Map.Entry<ServiceItem.Group, TextView> e : groupHeaders.entrySet()) {
            setTextIfChanged(e.getValue(), e.getKey().title());
        }
        applyFilter();
    }

    public void render(TelemetrySnapshot snapshot) {
        this.lastSnapshot = snapshot;
        renderWatchBanner(snapshot);
        List<ServiceItem> items = ServiceCatalogMapper.map(snapshot);
        if (items.isEmpty()) {
            this.lastItems = Collections.emptyList();
            applyFilter();
            return;
        }
        if (!skeletonBuilt) {
            buildSkeleton(items);
            skeletonBuilt = true;
        }
        for (ServiceItem item : items) {
            RowHolder h = holders.get(item.id);
            if (h == null) continue;

            int stateColor = DesignSystem.colorForState(item.state);
            if (h.lastDotColor != stateColor) {
                h.dotBg.setColor(stateColor);
                h.status.setTextColor(stateColor);
                h.lastDotColor = stateColor;
            }
            setTextIfChanged(h.name, item.name);
            setTextIfChanged(h.summary, item.summary);
            setTextIfChanged(h.status, item.statusLabel);
            h.rowView.setContentDescription(item.name + ", " + item.statusLabel + ", " + item.summary);

            h.boundActionKey = item.actionKey;
            h.boundActionLabel = item.actionLabel;
            if (item.hasQuickAction()) {
                setVisibilityIfChanged(h.quickBtn, VISIBLE);
                setTextIfChanged(h.quickBtn, item.actionLabel);
                h.quickBtn.setContentDescription(item.name + " " + item.actionLabel);
                updateQuickBtnEnabled(h);
            } else {
                setVisibilityIfChanged(h.quickBtn, GONE);
            }
        }
        this.lastItems = items;
        applyFilter();
    }

    private void buildSkeleton(List<ServiceItem> items) {
        Context ctx = getContext();
        ServiceItem.Group[] groups = ServiceItem.Group.values();
        for (int gIdx = 0; gIdx < groups.length; gIdx++) {
            ServiceItem.Group group = groups[gIdx];
            LinearLayout hdrRow = DesignSystem.row(ctx);
            hdrRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
            hLp.rightMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
            hLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            hLp.bottomMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);

            TextView hdr = DesignSystem.tv(ctx, group.title(),
                    DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.TEXT_SECONDARY, true);
            hdrRow.addView(hdr, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView countTv = DesignSystem.tnum(ctx, "",
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, true);
            LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cntLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
            hdrRow.addView(countTv, cntLp);

            groupHeaderRows.put(group, hdrRow);
            groupHeaders.put(group, hdr);
            groupCounts.put(group, countTv);
            content.addView(hdrRow, hLp);

            int bottomMargin = (gIdx == groups.length - 1) ? DesignSystem.SPACE_0 : DesignSystem.SPACE_6;
            LinearLayout groupCard = DesignSystem.cardFlat(ctx, bottomMargin);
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
        name.setMaxLines(2);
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

        TextView status = DesignSystem.tnum(ctx, item.statusLabel,
                DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_SECONDARY, true);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.leftMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        row.addView(status, stLp);

        TextView quickBtn = DesignSystem.chip(ctx, "",
                DesignSystem.ACCENT, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP);
        quickBtn.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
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

        RowHolder holder = new RowHolder(item.id, row, dividerBefore, item.group, dotBg, name, summary, status, quickBtn);
        quickBtn.setOnClickListener(v -> {
            if (v.isEnabled() && !holder.boundActionKey.isEmpty()) {
                callbacks.onInlineAction(holder.boundActionKey, holder.boundActionLabel);
            }
        });
        holders.put(item.id, holder);
        orderedHolders.add(holder);
        return row;
    }

    private void applyFilter() {
        Result result = ServiceFilter.filter(lastItems, filterCriteria);
        this.lastFilterResult = result;

        updateFilterLabels(result);
        updateResultSummary(result);
        setVisibilityIfChanged(btnQuickReset, filterCriteria.hasAnyFilter() ? VISIBLE : GONE);
        setVisibilityIfChanged(watchCard, filterCriteria.hasQuery() ? GONE : VISIBLE);
        updateEmptyState(result);

        if (!skeletonBuilt) return;

        Map<ServiceItem.Group, Integer> totalByGroup = new EnumMap<>(ServiceItem.Group.class);
        for (RowHolder h : orderedHolders) {
            totalByGroup.merge(h.group, 1, Integer::sum);
        }

        for (ServiceItem.Group group : ServiceItem.Group.values()) {
            int visibleInGroup = 0;
            for (RowHolder h : orderedHolders) {
                if (h.group != group) continue;
                boolean show = result.containsId(h.serviceId);
                setVisibilityIfChanged(h.rowView, show ? VISIBLE : GONE);
                if (h.dividerBefore != null) {
                    setVisibilityIfChanged(h.dividerBefore, (show && visibleInGroup > 0) ? VISIBLE : GONE);
                }
                if (show) visibleInGroup++;
            }
            int gVis = visibleInGroup > 0 ? VISIBLE : GONE;
            LinearLayout hdrRow = groupHeaderRows.get(group);
            LinearLayout card = groupCards.get(group);
            TextView countTv = groupCounts.get(group);
            if (hdrRow != null) setVisibilityIfChanged(hdrRow, gVis);
            if (card != null) setVisibilityIfChanged(card, gVis);
            if (countTv != null && visibleInGroup > 0) {
                int groupTotal = totalByGroup.getOrDefault(group, visibleInGroup);
                String countText = filterCriteria.hasAnyFilter()
                        ? (visibleInGroup + " / " + groupTotal)
                        : String.valueOf(visibleInGroup);
                setTextIfChanged(countTv, countText);
            }
        }
    }

    private void updateFilterLabels(Result r) {
        String lblAll;
        String lblRun;
        String lblStandby;
        if (r.totalCount <= 0) {
            lblAll = I18n.t("全部", "All");
            lblRun = I18n.t("运行中", "Active");
            lblStandby = I18n.t("待机/异常", "Standby");
        } else {
            lblAll = I18n.t("全部 (" + r.queryAllCount + ")", "All (" + r.queryAllCount + ")");
            lblRun = I18n.t("运行中 (" + r.queryRunningCount + ")", "Active (" + r.queryRunningCount + ")");
            String standbyWord = (r.queryAttentionCount > 0)
                    ? I18n.t("待机/异常", "Idle/Alert")
                    : I18n.t("待机", "Standby");
            lblStandby = standbyWord + " (" + r.queryStandbyCount + ")";
        }
        if (!lblAll.equals(lastFilterLabels[0])
                || !lblRun.equals(lastFilterLabels[1])
                || !lblStandby.equals(lastFilterLabels[2])) {
            lastFilterLabels[0] = lblAll;
            lastFilterLabels[1] = lblRun;
            lastFilterLabels[2] = lblStandby;
            filterControl.setLabels(lblAll, lblRun, lblStandby);
        }
    }

    private void updateResultSummary(Result r) {
        String summary;
        boolean bridgeOffline = lastSnapshot == null && r.totalCount > 0;
        boolean servicesStale = !bridgeOffline && lastSnapshot != null && lastSnapshot.metrics != null && !lastSnapshot.metrics.servicesFresh;
        if (r.totalCount <= 0) {
            summary = I18n.t("等待遥测同步服务列表…", "Waiting for telemetry service list...");
        } else if (bridgeOffline && !filterCriteria.hasAnyFilter()) {
            summary = I18n.t(
                    "共 " + r.totalCount + " 项服务 · 遥测离线（仅本地目录）",
                    r.totalCount + " services · Telemetry offline (cached)");
        } else if (!filterCriteria.hasAnyFilter()) {
            String base = I18n.t(
                    "共 " + r.totalCount + " 项服务 · " + r.totalRunningCount + " 项运行中",
                    r.totalCount + " services · " + r.totalRunningCount + " active");
            if (r.totalAttentionCount > 0) {
                base += I18n.t(" · " + r.totalAttentionCount + " 项需关注", " · " + r.totalAttentionCount + " attention");
            }
            if (servicesStale) {
                base += I18n.t(" · 部分状态待刷新", " · Status refreshing");
            }
            summary = base;
        } else {
            String base = I18n.t(
                    "显示 " + r.matchedCount + " / " + r.totalCount + " 项服务",
                    "Showing " + r.matchedCount + " / " + r.totalCount + " services");
            if (r.matchedCount == 0 && r.queryAllCount > 0 && filterCriteria.hasStatusFilter()) {
                base += I18n.t(" · 全部状态有 " + r.queryAllCount + " 项匹配",
                        " · " + r.queryAllCount + " match in All");
            } else if (bridgeOffline) {
                base += I18n.t(" · 遥测离线", " · Telemetry offline");
            } else if (servicesStale) {
                base += I18n.t(" · 部分状态待刷新", " · Status refreshing");
            }
            summary = base;
        }
        setTextIfChanged(txtResultSummary, summary);
    }

    private void updateEmptyState(Result r) {
        if (!r.recoverableEmpty) {
            setVisibilityIfChanged(emptyStateCard, GONE);
            return;
        }
        setVisibilityIfChanged(emptyStateCard, VISIBLE);
        boolean hasQ = filterCriteria.hasQuery();
        boolean hasS = filterCriteria.hasStatusFilter();
        String shownQuery = filterCriteria.rawQuery.trim();

        if (hasQ && hasS && r.queryAllCount > 0) {
            setTextIfChanged(txtEmptyTitle, I18n.t("当前状态下无匹配服务", "No matches in this status"));
            setTextIfChanged(txtEmptyHint, I18n.t(
                    "「" + shownQuery + "」在当前状态筛选下为 0 项，在「全部」中有 " + r.queryAllCount + " 项匹配。",
                    "\"" + shownQuery + "\" has 0 matches in this filter, with " + r.queryAllCount + " in All."));
            emptyPrimaryAction = 2; // resetStatus
            emptySecondaryAction = 1; // clearQuery
            setTextIfChanged(btnEmptyPrimary, I18n.t("查看全部 (" + r.queryAllCount + ")", "Show All (" + r.queryAllCount + ")"));
            setTextIfChanged(btnEmptySecondary, I18n.t("清空搜索", "Clear Search"));
            setVisibilityIfChanged(btnEmptyPrimary, VISIBLE);
            setVisibilityIfChanged(btnEmptySecondary, VISIBLE);
        } else if (hasQ && hasS) {
            setTextIfChanged(txtEmptyTitle, I18n.t("未找到匹配的服务", "No matching services"));
            setTextIfChanged(txtEmptyHint, I18n.t(
                    "未找到与「" + shownQuery + "」相关的服务，可一键重置筛选或清空搜索关键词。",
                    "No service matches \"" + shownQuery + "\". Reset filters or clear search to restore the list."));
            emptyPrimaryAction = 3; // resetAll
            emptySecondaryAction = 1; // clearQuery
            setTextIfChanged(btnEmptyPrimary, I18n.t("重置筛选", "Reset All"));
            setTextIfChanged(btnEmptySecondary, I18n.t("清空搜索", "Clear Search"));
            setVisibilityIfChanged(btnEmptyPrimary, VISIBLE);
            setVisibilityIfChanged(btnEmptySecondary, VISIBLE);
        } else if (hasQ) {
            setTextIfChanged(txtEmptyTitle, I18n.t("未找到匹配的服务", "No matching services"));
            setTextIfChanged(txtEmptyHint, I18n.t(
                    "未找到与「" + shownQuery + "」相关的服务，可尝试英文名、端口或用途关键词，或清空搜索。",
                    "No service matches \"" + shownQuery + "\". Try an alias, port, or purpose, or clear search."));
            emptyPrimaryAction = 1; // clearQuery
            emptySecondaryAction = 0;
            setTextIfChanged(btnEmptyPrimary, I18n.t("清空搜索", "Clear Search"));
            setVisibilityIfChanged(btnEmptyPrimary, VISIBLE);
            setVisibilityIfChanged(btnEmptySecondary, GONE);
        } else {
            setTextIfChanged(txtEmptyTitle, I18n.t("当前筛选条件下无服务", "No services in this state"));
            setTextIfChanged(txtEmptyHint, I18n.t(
                    "当前没有处于该状态的服务，可切回「全部」查看全部 " + r.totalCount + " 项服务。",
                    "No services match this status filter. Switch to All to view all " + r.totalCount + " services."));
            emptyPrimaryAction = 2; // resetStatus
            emptySecondaryAction = 0;
            setTextIfChanged(btnEmptyPrimary, I18n.t("查看全部", "Show All"));
            setVisibilityIfChanged(btnEmptyPrimary, VISIBLE);
            setVisibilityIfChanged(btnEmptySecondary, GONE);
        }
    }

    private void runEmptyAction(int action) {
        if (action == 1) {
            clearSearchQuery();
        } else if (action == 2) {
            resetStatusFilter();
        } else if (action == 3) {
            resetAllFilters();
        }
    }

    private void clearSearchQuery() {
        filterCriteria = filterCriteria.clearQuery();
        if (searchInput.getText().length() > 0) {
            suppressSearchWatch = true;
            searchInput.setText("");
            suppressSearchWatch = false;
        }
        setVisibilityIfChanged(btnClearSearch, GONE);
        applyFilter();
    }

    private void resetStatusFilter() {
        filterCriteria = filterCriteria.resetStatusFilter();
        filterControl.setSelectedIndex(0, true);
        applyFilter();
    }

    private void resetAllFilters() {
        filterCriteria = Criteria.DEFAULT;
        filterControl.setSelectedIndex(0, true);
        if (searchInput.getText().length() > 0) {
            suppressSearchWatch = true;
            searchInput.setText("");
            suppressSearchWatch = false;
        }
        setVisibilityIfChanged(btnClearSearch, GONE);
        applyFilter();
    }

    private void hideSoftKeyboard() {
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) {
            imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        }
    }

    private void renderWatchBanner(TelemetrySnapshot s) {
        WatchdogStatus w = (s != null && s.metrics != null) ? s.metrics.watchdog : WatchdogStatus.ABSENT;
        setTextIfChanged(txtWatchTitle, I18n.t("服务巡检与自愈", "Service Supervision"));
        if (!w.capable) {
            setTextIfChanged(txtWatchPill, I18n.t("旧版后端", "Legacy"));
            DesignSystem.styleStatusPill(txtWatchPill, DesignSystem.TEXT_SECONDARY);
            setTextIfChanged(txtWatchMeta, I18n.t("当前手机未安装 v4.4 op12_watch，保持原只读遥测行为",
                    "v4.4 op12_watch not installed on device; standard telemetry active"));
            setVisibilityIfChanged(btnWatchToggle, GONE);
            setVisibilityIfChanged(btnWatchMode, GONE);
            updateWatchButtons();
            return;
        }
        setVisibilityIfChanged(btnWatchToggle, VISIBLE);
        setVisibilityIfChanged(btnWatchMode, VISIBLE);
        lastWatchEnabled = w.enabled;
        lastWatchMode = w.mode;

        if (!w.daemonAlive) {
            setTextIfChanged(txtWatchPill, I18n.t("守护停止", "Stopped"));
            DesignSystem.styleStatusPill(txtWatchPill, DesignSystem.ERR);
        } else if (!w.enabled) {
            setTextIfChanged(txtWatchPill, I18n.t("已暂停", "Paused"));
            DesignSystem.styleStatusPill(txtWatchPill, DesignSystem.WARN);
        } else if ("observe".equals(w.mode)) {
            setTextIfChanged(txtWatchPill, I18n.t("仅观察", "Observe"));
            DesignSystem.styleStatusPill(txtWatchPill, DesignSystem.ACCENT);
        } else if (!w.fresh) {
            setTextIfChanged(txtWatchPill, I18n.t("摘要过期", "Stale"));
            DesignSystem.styleStatusPill(txtWatchPill, DesignSystem.WARN);
        } else {
            setTextIfChanged(txtWatchPill, I18n.t("自愈守护中", "Active Heal"));
            DesignSystem.styleStatusPill(txtWatchPill, DesignSystem.OK);
        }

        ServiceSupervision mon = w.forUiServiceId("monitor");
        String monText = mon == null ? ""
                : (" · " + I18n.t("遥测桥: ", "Bridge: ") + mon.stateLabel());
        setTextIfChanged(txtWatchMeta, I18n.t(
                "第 " + w.cycles + " 轮 · " + (w.ageSec >= 0 ? w.ageSec + "s 前" : "待刷新") + monText,
                "Cycle " + w.cycles + " · " + (w.ageSec >= 0 ? w.ageSec + "s ago" : "pending") + monText));
        setTextIfChanged(btnWatchToggle, w.enabled ? I18n.t("暂停自愈", "Pause Heal") : I18n.t("恢复自愈", "Resume Heal"));
        setTextIfChanged(btnWatchMode, "observe".equals(w.mode) ? I18n.t("切自动恢复", "Enforce") : I18n.t("仅观察", "Observe"));
        updateWatchButtons();
    }

    public void clearLiveSnapshot() {
        this.lastSnapshot = null;
        for (RowHolder h : orderedHolders) {
            updateQuickBtnEnabled(h);
        }
        updateResultSummary(lastFilterResult);
    }

    private void updateQuickBtnEnabled(RowHolder h) {
        boolean needsPriv = h.boundActionKey.startsWith("svc:")
                || h.boundActionKey.startsWith("watch:")
                || h.boundActionKey.startsWith("deb:");
        boolean enabled = !needsPriv
                || ServiceActionPolicy.evaluate(
                        h.boundActionKey, lastSnapshot, RuntimeLocator.getDetected(), privilegeMode).allowed;
        if (h.lastQuickEnabled == null || h.lastQuickEnabled != enabled) {
            h.lastQuickEnabled = enabled;
            DesignSystem.setEnabledVisual(h.quickBtn, enabled);
        }
    }

    private static void setTextIfChanged(TextView tv, String text) {
        String safe = text == null ? "" : text;
        if (!safe.equals(tv.getText().toString())) {
            tv.setText(safe);
        }
    }

    private static void setVisibilityIfChanged(View v, int visibility) {
        if (v.getVisibility() != visibility) {
            v.setVisibility(visibility);
        }
    }

    private static void setEnabledIfChanged(View v, boolean enabled) {
        float targetAlpha = enabled ? 1f : 0.45f;
        if (v.isEnabled() != enabled || v.getAlpha() != targetAlpha) {
            DesignSystem.setEnabledVisual(v, enabled);
        }
    }
}
