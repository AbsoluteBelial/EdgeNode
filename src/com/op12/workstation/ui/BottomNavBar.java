package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Typeface;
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
    private final View pill;
    private final LinearLayout[] items = new LinearLayout[3];
    private final ImageView[] icons = new ImageView[3];
    private final TextView[] texts = new TextView[3];
    private int selectedIdx = 0;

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
                DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP, DesignSystem.RADIUS_LG, 1));
        track.addView(pill, new FrameLayout.LayoutParams(
                DesignSystem.dp(ctx, 96), DesignSystem.dp(ctx, DesignSystem.SPACE_12),
                Gravity.CENTER_VERTICAL | Gravity.START));

        LinearLayout row = DesignSystem.row(ctx);
        row.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = DesignSystem.col(ctx);
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(DesignSystem.dp(ctx, DesignSystem.SPACE_12));
            item.setPadding(DesignSystem.dp(ctx, DesignSystem.SPACE_2),
                    DesignSystem.dp(ctx, DesignSystem.SPACE_1),
                    DesignSystem.dp(ctx, DesignSystem.SPACE_2),
                    DesignSystem.dp(ctx, DesignSystem.SPACE_1));
            item.setFocusable(true);
            item.setOnClickListener(v -> {
                if (selectedIdx != idx) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    setSelectedTab(idx, true);
                    onSelect.accept(idx);
                }
            });

            ImageView iv = new ImageView(ctx);
            iv.setImageResource(ICONS[i]);
            iv.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            int sz = DesignSystem.dp(ctx, DesignSystem.ICON_MD_DP);
            item.addView(iv, new LayoutParams(sz, sz));

            TextView tv = DesignSystem.tv(ctx, "",
                    DesignSystem.TYPE_CAPTION, DesignSystem.LH_CAPTION, DesignSystem.TEXT_TERTIARY, false);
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

    public void applyLanguage() {
        String[] labels = {
                I18n.t("遥测", "Telemetry"),
                I18n.t("服务", "Services"),
                I18n.t("调度", "Control")
        };
        for (int i = 0; i < 3; i++) {
            texts[i].setText(labels[i]);
            items[i].setContentDescription(labels[i]);
        }
    }

    public void setSelectedTab(int index, boolean animate) {
        selectedIdx = index;
        for (int i = 0; i < 3; i++) {
            boolean active = i == index;
            items[i].setSelected(active);
            icons[i].setColorFilter(active ? DesignSystem.ACCENT : DesignSystem.TEXT_TERTIARY);
            texts[i].setTextColor(active ? DesignSystem.TEXT_PRIMARY : DesignSystem.TEXT_TERTIARY);
            texts[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        positionPill(index, animate);
    }

    private void positionPill(int idx, boolean animate) {
        int innerW = track.getWidth() - track.getPaddingLeft() - track.getPaddingRight();
        if (innerW <= 0) return;
        int slotW = innerW / 3;
        int pillW = Math.max(DesignSystem.dp(getContext(), DesignSystem.SPACE_12),
                Math.min(DesignSystem.dp(getContext(), 112), slotW - DesignSystem.dp(getContext(), DesignSystem.SPACE_2)));
        ViewGroup.LayoutParams lp = pill.getLayoutParams();
        if (lp.width != pillW) {
            lp.width = pillW;
            pill.setLayoutParams(lp);
        }
        float targetX = idx * slotW + (slotW - pillW) * 0.5f;
        if (animate) {
            Motion.glidePill(pill, targetX);
        } else {
            pill.setTranslationX(targetX);
        }
    }
}
