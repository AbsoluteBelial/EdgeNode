package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.IntConsumer;

/**
 * Gliding-indicator SegmentedControl with concentric geometry (track 8dp - padding 4dp = pill 4dp),
 * >= 48dp touch targets, large-font wrapping resilience, and critically-damped glide motion.
 */
public final class SegmentedControl extends FrameLayout {
    private final View pill;
    private final LinearLayout row;
    private final TextView[] buttons;
    private final IntConsumer onSelect;
    private int selectedIdx = 0;
    private boolean interactive = true;

    public SegmentedControl(Context ctx, int count, boolean compactText, IntConsumer onSelect) {
        super(ctx);
        this.onSelect = onSelect;
        this.buttons = new TextView[count];

        setBackground(DesignSystem.box(ctx, DesignSystem.SURFACE_ELEVATED, DesignSystem.HAIRLINE,
                DesignSystem.RADIUS_MD, DesignSystem.HAIRLINE_DP));
        int pad = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        setPadding(pad, pad, pad, pad);

        pill = new View(ctx);
        pill.setBackground(DesignSystem.activeSegmentBg(ctx));
        pill.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(pill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START | Gravity.CENTER_VERTICAL));

        row = DesignSystem.row(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < count; i++) {
            final int idx = i;
            TextView b = DesignSystem.tv(ctx, "",
                    compactText ? DesignSystem.TYPE_CAPTION : DesignSystem.TYPE_BODY,
                    compactText ? DesignSystem.LH_CAPTION : DesignSystem.LH_BODY,
                    DesignSystem.TEXT_SECONDARY, false);
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(DesignSystem.dp(ctx, DesignSystem.TOUCH_MIN_DP));
            b.setMaxLines(2);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setPadding(DesignSystem.dp(ctx, DesignSystem.SPACE_2), DesignSystem.dp(ctx, DesignSystem.SPACE_1),
                    DesignSystem.dp(ctx, DesignSystem.SPACE_2), DesignSystem.dp(ctx, DesignSystem.SPACE_1));
            b.setBackground(DesignSystem.focusRingOverlay(ctx, DesignSystem.RADIUS_SM));
            b.setFocusable(true);
            b.setOnClickListener(v -> {
                if (!interactive) return;
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                setSelectedIndex(idx, true);
                if (this.onSelect != null) {
                    this.onSelect.accept(idx);
                }
            });
            buttons[i] = b;
            row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> syncPill(false));
        updateSelectionVisuals(false);
    }

    public void setLabels(String... labels) {
        int n = Math.min(buttons.length, labels.length);
        for (int i = 0; i < n; i++) {
            buttons[i].setText(labels[i]);
            buttons[i].setContentDescription(labels[i]);
        }
    }

    public void setSelectedIndex(int index, boolean animate) {
        if (index < 0 || index >= buttons.length) return;
        boolean changed = selectedIdx != index;
        selectedIdx = index;
        updateSelectionVisuals(animate && changed);
    }

    public void setInteractive(boolean enabled) {
        this.interactive = enabled;
        DesignSystem.setEnabledVisual(this, enabled);
        for (TextView b : buttons) {
            b.setEnabled(enabled);
        }
    }

    private void updateSelectionVisuals(boolean animate) {
        for (int i = 0; i < buttons.length; i++) {
            boolean active = i == selectedIdx;
            buttons[i].setSelected(active);
            buttons[i].setTextColor(active ? DesignSystem.ACCENT_DEEP : DesignSystem.TEXT_SECONDARY);
            buttons[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        syncPill(animate);
    }

    private void syncPill(boolean animate) {
        int innerW = getWidth() - getPaddingLeft() - getPaddingRight();
        int innerH = Math.max(getHeight() - getPaddingTop() - getPaddingBottom(), row.getHeight());
        if (innerW <= 0 || innerH <= 0 || buttons.length == 0) return;

        TextView activeBtn = buttons[selectedIdx];
        int segW = (activeBtn != null && activeBtn.getWidth() > 0)
                ? activeBtn.getWidth()
                : (innerW / buttons.length);
        float targetX = (activeBtn != null && activeBtn.getWidth() > 0)
                ? activeBtn.getLeft()
                : (selectedIdx * segW);

        ViewGroup.LayoutParams lp = pill.getLayoutParams();
        boolean resized = lp.width != segW || lp.height != innerH;
        if (resized) {
            lp.width = segW;
            lp.height = innerH;
            pill.setLayoutParams(lp);
        }
        if (animate && !resized) {
            Motion.glidePill(pill, targetX);
        } else {
            pill.animate().cancel();
            pill.setTranslationX(targetX);
        }
    }
}
