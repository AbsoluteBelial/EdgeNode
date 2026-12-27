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

    private final FrameLayout track;
    private final View pill;
    private final ImageView[] icons = new ImageView[3];
    private final TextView[] texts = new TextView[3];
    private int selectedIdx = 0;

    public BottomNavBar(Context ctx, IntConsumer onSelect) {
        super(ctx);
        setOrientation(VERTICAL);
        setBackgroundColor(DesignSystem.NAV_BG);
        addView(DesignSystem.hairline(ctx, 0));

        track = new FrameLayout(ctx);
        int hPad = DesignSystem.dp(ctx, 14);
        int vPad = DesignSystem.dp(ctx, 8);
        track.setPadding(hPad, vPad, hPad, vPad);

        pill = new View(ctx);
        pill.setBackground(DesignSystem.box(ctx, DesignSystem.ACCENT_TINT, DesignSystem.ACCENT_DEEP, 12, 1));
        track.addView(pill, new FrameLayout.LayoutParams(
                DesignSystem.dp(ctx, 92), DesignSystem.dp(ctx, 48), Gravity.CENTER_VERTICAL | Gravity.START));

        LinearLayout row = DesignSystem.row(ctx);
        row.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = DesignSystem.col(ctx);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, DesignSystem.dp(ctx, 6), 0, DesignSystem.dp(ctx, 6));
            item.setOnClickListener(v -> {
                if (selectedIdx != idx) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    setSelectedTab(idx, true);
                    onSelect.accept(idx);
                }
            });

            ImageView iv = new ImageView(ctx);
            iv.setImageResource(ICONS[i]);
            int sz = DesignSystem.dp(ctx, 20);
            item.addView(iv, new LayoutParams(sz, sz));

            TextView tv = DesignSystem.tv(ctx, "", 11f, DesignSystem.TEXT_TERTIARY, false);
            LayoutParams tLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = DesignSystem.dp(ctx, 3);
            item.addView(tv, tLp);

            icons[i] = iv;
            texts[i] = tv;
            row.addView(item, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        track.addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(track);

        track.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> positionPill(selectedIdx, false));
        applyLanguage();
        setSelectedTab(0, false);
    }

    public void applyLanguage() {
        texts[0].setText(I18n.t("遥测", "Telemetry"));
        texts[1].setText(I18n.t("服务", "Services"));
        texts[2].setText(I18n.t("调度", "Control"));
    }

    public void setSelectedTab(int index, boolean animate) {
        selectedIdx = index;
        for (int i = 0; i < 3; i++) {
            boolean active = i == index;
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
        int pillW = Math.min(DesignSystem.dp(getContext(), 98), slotW - DesignSystem.dp(getContext(), 10));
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
