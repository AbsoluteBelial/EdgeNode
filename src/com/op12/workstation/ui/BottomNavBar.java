package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.op12.workstation.R;
import com.op12.workstation.util.I18n;
import java.util.function.IntConsumer;

public final class BottomNavBar extends LinearLayout {
    private static final int[] ICONS = {
            R.drawable.ic_nav_overview,
            R.drawable.ic_nav_services,
            R.drawable.ic_nav_control
    };
    private static final int NAV_MAX_WIDTH_DP = 640;

    private final FrameLayout track;
    private final LinearLayout row;
    private final View pill;
    private final LinearLayout[] items = new LinearLayout[3];
    private final ImageView[] icons = new ImageView[3];
    private final TextView[] texts = new TextView[3];
    private final View servicesBadgeDot;
    private final GradientDrawable servicesBadgeBg;
    private int selectedIdx = 0;
    private boolean hasServicesBadge = false;

    public BottomNavBar(Context ctx, IntConsumer onSelect) {
        super(ctx);
        setOrientation(VERTICAL);
        setBackgroundColor(DesignSystem.NAV_BG);
        addView(DesignSystem.hairline(ctx, DesignSystem.SPACE_0));

        track = new FrameLayout(ctx);
        int hPad = DesignSystem.dp(ctx, DesignSystem.SPACE_4);
        int vPad = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        track.setPadding(hPad, vPad, hPad, vPad);

        pill = new View(ctx);
        pill.setBackground(DesignSystem.box(ctx,
                DesignSystem.ACCENT_TINT,
                DesignSystem.blendOver(DesignSystem.ACCENT_TINT, DesignSystem.ACCENT, 0.18f),
                DesignSystem.RADIUS_FULL, DesignSystem.HAIRLINE_DP));
        pill.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        track.addView(pill, new FrameLayout.LayoutParams(
                DesignSystem.dp(ctx, DesignSystem.PILL_MIN_WIDTH_DP),
                DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP),
                Gravity.CENTER_VERTICAL | Gravity.START));

        servicesBadgeBg = DesignSystem.dotRingBox(ctx, DesignSystem.WARN, DesignSystem.NAV_BG);
        servicesBadgeBg.setStroke(Math.max(2, DesignSystem.dp(ctx, DesignSystem.SPACE_05)), DesignSystem.NAV_BG);
        servicesBadgeDot = new View(ctx);
        servicesBadgeDot.setBackground(servicesBadgeBg);
        servicesBadgeDot.setVisibility(GONE);
        servicesBadgeDot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        row = DesignSystem.row(ctx);
        row.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = DesignSystem.col(ctx);
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            item.setMinimumWidth(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            item.setPadding(DesignSystem.dp(ctx, DesignSystem.SPACE_2),
                    DesignSystem.dp(ctx, DesignSystem.SPACE_1),
                    DesignSystem.dp(ctx, DesignSystem.SPACE_2),
                    DesignSystem.dp(ctx, DesignSystem.SPACE_1));
            item.setBackground(DesignSystem.focusRingOverlay(ctx, DesignSystem.RADIUS_FULL));
            item.setFocusable(true);
            Motion.attachPress(item);
            item.setOnClickListener(v -> {
                if (selectedIdx != idx) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    setSelectedTab(idx, true);
                    onSelect.accept(idx);
                }
            });

            int sz = DesignSystem.dp(ctx, DesignSystem.ICON_MD_DP);
            ImageView iv = new ImageView(ctx);
            iv.setImageResource(ICONS[i]);
            iv.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

            if (i == 1) {
                FrameLayout iconWrap = new FrameLayout(ctx);
                iconWrap.addView(iv, new FrameLayout.LayoutParams(sz, sz, Gravity.CENTER));
                int dotSz = DesignSystem.dp(ctx, DesignSystem.BADGE_DOT_DP);
                FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(dotSz, dotSz, Gravity.TOP | Gravity.END);
                iconWrap.addView(servicesBadgeDot, bLp);
                int wrapW = sz + DesignSystem.dp(ctx, DesignSystem.SPACE_2);
                item.addView(iconWrap, new LayoutParams(wrapW, sz));
            } else {
                item.addView(iv, new LayoutParams(sz, sz));
            }

            TextView tv = DesignSystem.tv(ctx, "",
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams tLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
            item.addView(tv, tLp);

            items[i] = item;
            icons[i] = iv;
            texts[i] = tv;
            row.addView(item, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        track.addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout host = DesignSystem.maxWidthContainer(ctx, track, NAV_MAX_WIDTH_DP);
        LayoutParams hLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        addView(host, hLp);

        track.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> positionPill(selectedIdx, false));
        applyLanguage();
        setSelectedTab(0, false);
    }

    public void setServicesBadge(int colorOrZero) {
        hasServicesBadge = colorOrZero != 0;
        if (!hasServicesBadge) {
            servicesBadgeDot.setVisibility(GONE);
        } else {
            servicesBadgeBg.setColor(colorOrZero);
            servicesBadgeDot.setVisibility(VISIBLE);
        }
        updateAccessibilityDescriptions();
    }

    public void applyLanguage() {
        String[] labels = {
                I18n.t("遥测", "Telemetry"),
                I18n.t("服务", "Services"),
                I18n.t("调度", "Control")
        };
        for (int i = 0; i < 3; i++) {
            texts[i].setText(labels[i]);
        }
        updateAccessibilityDescriptions();
    }

    private void updateAccessibilityDescriptions() {
        for (int i = 0; i < 3; i++) {
            String base = texts[i].getText().toString();
            if (i == 1 && hasServicesBadge) {
                items[i].setContentDescription(base + ", " + I18n.t("有待处理状态", "attention needed"));
            } else {
                items[i].setContentDescription(base);
            }
        }
    }

    public void setSelectedTab(int index, boolean animate) {
        selectedIdx = index;
        for (int i = 0; i < 3; i++) {
            boolean active = i == index;
            items[i].setSelected(active);
            icons[i].setColorFilter(active ? DesignSystem.ACCENT : DesignSystem.TEXT_TERTIARY);
            icons[i].setAlpha(active ? 1f : 0.90f);
            texts[i].setTextColor(active ? DesignSystem.ACCENT_DEEP : DesignSystem.TEXT_TERTIARY);
            texts[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        positionPill(index, animate);
    }

    private void positionPill(int idx, boolean animate) {
        int innerW = track.getWidth() - track.getPaddingLeft() - track.getPaddingRight();
        if (innerW <= 0) return;
        int slotW = innerW / 3;
        int pillW = Math.max(DesignSystem.dp(getContext(), DesignSystem.TOUCH_MIN_DP),
                Math.min(DesignSystem.dp(getContext(), DesignSystem.PILL_MAX_WIDTH_DP),
                        slotW - DesignSystem.dp(getContext(), DesignSystem.SPACE_3)));
        int pillH = Math.max(DesignSystem.dp(getContext(), DesignSystem.TOUCH_MIN_DP), row.getHeight());
        ViewGroup.LayoutParams lp = pill.getLayoutParams();
        boolean resized = lp.width != pillW || lp.height != pillH;
        if (resized) {
            lp.width = pillW;
            lp.height = pillH;
            pill.setLayoutParams(lp);
        }
        float slotLeft = (items[idx] != null && items[idx].getWidth() > 0)
                ? items[idx].getLeft()
                : idx * slotW;
        float itemW = (items[idx] != null && items[idx].getWidth() > 0)
                ? items[idx].getWidth()
                : slotW;
        float targetX = slotLeft + (itemW - pillW) * 0.5f;
        if (animate && !resized) {
            Motion.glidePill(pill, targetX);
        } else {
            pill.animate().cancel();
            pill.setTranslationX(targetX);
        }
    }
}
