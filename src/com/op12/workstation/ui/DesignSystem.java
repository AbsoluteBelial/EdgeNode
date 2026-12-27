package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import com.op12.workstation.model.ServiceItem;
import java.util.List;

/**
 * Unified EdgeNode UI Design System.
 * Foundation: Apple HIG (clarity, 44dp touch targets, WCAG AA >= 4.5:1 contrast)
 * Spacing: Single 4dp atomic base + 8dp layout rhythm (Fluent 2 + Atlassian + Carbon)
 * Grid & Responsive: M3 window size classes (<600 / 600-839 / >=840) + Ant Design 24-col grid
 */
public final class DesignSystem {
    public enum WindowSizeClass {
        COMPACT,
        MEDIUM,
        EXPANDED
    }

    public enum ButtonVariant {
        PRIMARY,
        SECONDARY,
        TINTED,
        DANGER
    }

    // Obsidian-Glass Engineering Palette (all text pairs >= 4.5:1 WCAG AA)
    public static final int BG = Color.parseColor("#0B0F14");
    public static final int NAV_BG = Color.parseColor("#10161D");
    public static final int SURFACE = Color.parseColor("#131A22");
    public static final int SURFACE_ELEVATED = Color.parseColor("#1A232E");
    public static final int SURFACE_PRESSED = Color.parseColor("#212C3A");
    public static final int HAIRLINE = Color.parseColor("#1E2834");
    public static final int BORDER_SUBTLE = Color.parseColor("#2B394A");

    public static final int TEXT_PRIMARY = Color.parseColor("#EEF3F8");
    public static final int TEXT_SECONDARY = Color.parseColor("#A3B3C6");
    public static final int TEXT_TERTIARY = Color.parseColor("#8698AD");

    public static final int ACCENT = Color.parseColor("#4AB4CC");
    public static final int ACCENT_DEEP = Color.parseColor("#1F6E82");
    public static final int ACCENT_PRESSED = Color.parseColor("#19596A");
    public static final int ACCENT_TINT = Color.parseColor("#244AB4CC");
    public static final int FOCUS_RING = Color.parseColor("#66CBE0");

    public static final int OK = Color.parseColor("#34C78F");
    public static final int WARN = Color.parseColor("#EBAD3E");
    public static final int ERR = Color.parseColor("#F06A6A");
    public static final int ERR_TINT = Color.parseColor("#24F06A6A");

    // Single Spacing Ruler (Base = 4dp; Layout Rhythm = 8dp multiples)
    public static final int SPACE_0 = 0;
    public static final int SPACE_05 = 2;   // Optical nudge / hairline gap only
    public static final int SPACE_1 = 4;    // Component micro
    public static final int SPACE_2 = 8;    // Component tight / condensed grid gutter
    public static final int SPACE_3 = 12;   // Component standard internal
    public static final int SPACE_4 = 16;   // Component loose / narrow gutter / compact margin
    public static final int SPACE_6 = 24;   // Layout rhythm / standard gutter / medium margin
    public static final int SPACE_8 = 32;   // Major section gap / expanded margin
    public static final int SPACE_10 = 40;
    public static final int SPACE_12 = 48;

    // Unified Radius Scale (4 levels only)
    public static final int RADIUS_SM = 4;
    public static final int RADIUS_MD = 8;
    public static final int RADIUS_LG = 12;
    public static final int RADIUS_FULL = 999;

    // Unified Typography Scale (12sp floor, 4dp baseline-aligned line heights)
    public static final float TYPE_H1 = 20f;
    public static final int LH_H1 = 28;
    public static final float TYPE_KPI = 18f;
    public static final int LH_KPI = 24;
    public static final float TYPE_H2 = 16f;
    public static final int LH_H2 = 24;
    public static final float TYPE_BODY = 14f;
    public static final int LH_BODY = 20;
    public static final float TYPE_CODE = 13f;
    public static final int LH_CODE = 20;
    public static final float TYPE_CAPTION = 12f;
    public static final int LH_CAPTION = 16;

    // Unified Control Heights & Touch Targets (Apple HIG 44dp)
    public static final int TOUCH_MIN_DP = 44;
    public static final int CONTROL_SM_DP = 36;
    public static final int CONTROL_MD_DP = 44;
    public static final int ICON_MD_DP = 24;
    public static final int DOT_DP = 8;

    // Material 3 Window Size Class Thresholds (dp)
    public static final int BP_MEDIUM_DP = 600;
    public static final int BP_EXPANDED_DP = 840;
    public static final int MAX_WIDTH_FORM_DP = 840;
    public static final int MAX_WIDTH_DASHBOARD_DP = 1120;

    private DesignSystem() {}

    public static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()
        ));
    }

    public static float sp(Context ctx, float sp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, sp, ctx.getResources().getDisplayMetrics()
        );
    }

    public static WindowSizeClass windowSizeClass(Context ctx) {
        int widthDp = ctx.getResources().getConfiguration().screenWidthDp;
        if (widthDp >= BP_EXPANDED_DP) return WindowSizeClass.EXPANDED;
        if (widthDp >= BP_MEDIUM_DP) return WindowSizeClass.MEDIUM;
        return WindowSizeClass.COMPACT;
    }

    public static int pageMarginDp(Context ctx) {
        return switch (windowSizeClass(ctx)) {
            case COMPACT -> SPACE_4;
            case MEDIUM -> SPACE_6;
            case EXPANDED -> SPACE_8;
        };
    }

    public static int gridGutterDp(Context ctx) {
        return switch (windowSizeClass(ctx)) {
            case COMPACT, MEDIUM -> SPACE_4;
            case EXPANDED -> SPACE_6;
        };
    }

    public static int cardPaddingDp(Context ctx) {
        return windowSizeClass(ctx) == WindowSizeClass.EXPANDED ? SPACE_6 : SPACE_4;
    }

    public static void applyPagePadding(View pageRoot) {
        Context ctx = pageRoot.getContext();
        int m = dp(ctx, pageMarginDp(ctx));
        pageRoot.setPadding(m, dp(ctx, SPACE_4), m, dp(ctx, SPACE_8));
    }

    public static void applyTopBarPadding(View topBar, int systemTopInsetPx) {
        Context ctx = topBar.getContext();
        int m = dp(ctx, pageMarginDp(ctx));
        topBar.setPadding(m, systemTopInsetPx + dp(ctx, SPACE_3), m, dp(ctx, SPACE_3));
    }

    public static FrameLayout maxWidthContainer(Context ctx, View child, int maxWidthDp) {
        MaxWidthFrameLayout wrapper = new MaxWidthFrameLayout(ctx, dp(ctx, maxWidthDp));
        wrapper.addView(child, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        return wrapper;
    }

    public static GradientDrawable box(Context ctx, int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (strokeDp > 0) d.setStroke(Math.max(1, dp(ctx, strokeDp)), stroke);
        return d;
    }

    public static Drawable interactiveBox(Context ctx, int fill, int pressedFill, int stroke, int radiusDp) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{-android.R.attr.state_enabled},
                box(ctx, SURFACE, HAIRLINE, radiusDp, 1));
        sld.addState(new int[]{android.R.attr.state_focused},
                box(ctx, fill, FOCUS_RING, radiusDp, 2));
        sld.addState(new int[]{android.R.attr.state_pressed},
                box(ctx, pressedFill, stroke, radiusDp, 1));
        sld.addState(new int[0],
                box(ctx, fill, stroke, radiusDp, 1));
        return sld;
    }

    public static GradientDrawable dotBox(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    public static LinearLayout card(Context ctx, int bottomMarginDp) {
        LinearLayout c = col(ctx);
        c.setBackground(box(ctx, SURFACE, HAIRLINE, RADIUS_LG, 1));
        int p = dp(ctx, cardPaddingDp(ctx));
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, bottomMarginDp);
        c.setLayoutParams(lp);
        return c;
    }

    public static LinearLayout cardFlat(Context ctx, int bottomMarginDp) {
        LinearLayout c = col(ctx);
        c.setBackground(box(ctx, SURFACE, HAIRLINE, RADIUS_LG, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, bottomMarginDp);
        c.setLayoutParams(lp);
        return c;
    }

    public static LinearLayout row(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    public static LinearLayout col(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static TextView tv(Context ctx, String text, float sp, int lineHeightDp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLineHeight(dp(ctx, lineHeightDp));
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView mono(Context ctx, String text, float sp, int lineHeightDp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLineHeight(dp(ctx, lineHeightDp));
        t.setTextColor(color);
        t.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setFontFeatureSettings("tnum");
        return t;
    }

    public static TextView sectionLabel(Context ctx, String text) {
        TextView t = tv(ctx, text, TYPE_CAPTION, LH_CAPTION, TEXT_TERTIARY, true);
        t.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(ctx, SPACE_1);
        lp.topMargin = dp(ctx, SPACE_2);
        lp.bottomMargin = dp(ctx, SPACE_2);
        t.setLayoutParams(lp);
        return t;
    }

    public static TextView chip(Context ctx, String text, int textColor, int fill, int stroke) {
        TextView t = tv(ctx, text, TYPE_CAPTION, LH_CAPTION, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(ctx, CONTROL_SM_DP));
        t.setMinWidth(dp(ctx, TOUCH_MIN_DP));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setBackground(interactiveBox(ctx, fill, SURFACE_PRESSED, stroke, RADIUS_FULL));
        t.setPadding(dp(ctx, SPACE_3), dp(ctx, SPACE_2), dp(ctx, SPACE_3), dp(ctx, SPACE_2));
        t.setFocusable(true);
        Motion.attachPress(t);
        return t;
    }

    public static TextView textAction(Context ctx, String text, int color) {
        TextView t = tv(ctx, text, TYPE_CAPTION, LH_CAPTION, color, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(ctx, TOUCH_MIN_DP));
        t.setMinWidth(dp(ctx, TOUCH_MIN_DP));
        t.setPadding(dp(ctx, SPACE_2), 0, dp(ctx, SPACE_2), 0);
        t.setFocusable(true);
        Motion.attachPress(t);
        return t;
    }

    public static TextView btn(Context ctx, String text, ButtonVariant variant) {
        TextView t = tv(ctx, text, TYPE_BODY, LH_BODY, TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(ctx, CONTROL_MD_DP));
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(ctx, SPACE_4), dp(ctx, SPACE_2), dp(ctx, SPACE_4), dp(ctx, SPACE_2));
        t.setFocusable(true);
        applyButtonStyle(t, variant);
        Motion.attachPress(t);
        return t;
    }

    public static void applyButtonStyle(TextView t, ButtonVariant variant) {
        Context ctx = t.getContext();
        switch (variant) {
            case PRIMARY -> {
                t.setTextColor(TEXT_PRIMARY);
                t.setBackground(interactiveBox(ctx, ACCENT_DEEP, ACCENT_PRESSED, ACCENT, RADIUS_MD));
            }
            case SECONDARY -> {
                t.setTextColor(TEXT_PRIMARY);
                t.setBackground(interactiveBox(ctx, SURFACE_ELEVATED, SURFACE_PRESSED, BORDER_SUBTLE, RADIUS_MD));
            }
            case TINTED -> {
                t.setTextColor(ACCENT);
                t.setBackground(interactiveBox(ctx, ACCENT_TINT, SURFACE_PRESSED, ACCENT_DEEP, RADIUS_MD));
            }
            case DANGER -> {
                t.setTextColor(ERR);
                t.setBackground(interactiveBox(ctx, SURFACE, ERR_TINT, ERR, RADIUS_MD));
            }
        }
    }

    public static EditText input(Context ctx, String hint, boolean mono) {
        EditText e = new EditText(ctx);
        e.setHint(hint);
        e.setHintTextColor(TEXT_TERTIARY);
        e.setTextColor(TEXT_PRIMARY);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, mono ? TYPE_CODE : TYPE_BODY);
        if (mono) e.setTypeface(Typeface.MONOSPACE);
        e.setSingleLine(true);
        e.setMinHeight(dp(ctx, CONTROL_MD_DP));
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setBackground(interactiveBox(ctx, BG, BG, BORDER_SUBTLE, RADIUS_MD));
        e.setPadding(dp(ctx, SPACE_3), dp(ctx, SPACE_2), dp(ctx, SPACE_3), dp(ctx, SPACE_2));
        return e;
    }

    public static LinearLayout segmentTrack(Context ctx) {
        LinearLayout seg = row(ctx);
        seg.setBackground(box(ctx, BG, HAIRLINE, RADIUS_MD, 1));
        int sp = dp(ctx, SPACE_1);
        seg.setPadding(sp, sp, sp, sp);
        return seg;
    }

    public static TextView segmentBtn(Context ctx, boolean compactText) {
        TextView b = tv(ctx, "",
                compactText ? TYPE_CAPTION : TYPE_BODY,
                compactText ? LH_CAPTION : LH_BODY,
                TEXT_SECONDARY, false);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(ctx, CONTROL_SM_DP));
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setPadding(dp(ctx, SPACE_2), dp(ctx, SPACE_2), dp(ctx, SPACE_2), dp(ctx, SPACE_2));
        b.setFocusable(true);
        Motion.attachPress(b);
        return b;
    }

    public static GradientDrawable activeSegmentBg(Context ctx) {
        return box(ctx, ACCENT_DEEP, ACCENT, RADIUS_MD, 1);
    }

    public static TextView consoleBox(Context ctx) {
        TextView t = mono(ctx, "", TYPE_CODE, LH_CODE, TEXT_PRIMARY, false);
        t.setBackground(box(ctx, BG, HAIRLINE, RADIUS_MD, 1));
        int p = dp(ctx, SPACE_3);
        t.setPadding(p, p, p, p);
        t.setTextIsSelectable(true);
        return t;
    }

    public static View hairline(Context ctx, int leftInsetDp) {
        View line = new View(ctx);
        line.setBackgroundColor(HAIRLINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
        lp.leftMargin = dp(ctx, leftInsetDp);
        line.setLayoutParams(lp);
        return line;
    }

    public static ProgressBar bar(Context ctx, int color) {
        ProgressBar b = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        b.setMax(100);
        b.setProgress(0);
        b.getProgressDrawable().setTint(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, SPACE_1));
        lp.topMargin = dp(ctx, SPACE_2);
        lp.bottomMargin = dp(ctx, SPACE_2);
        b.setLayoutParams(lp);
        return b;
    }

    /**
     * 24-column responsive grid row (Ant Design 24-col + Carbon gutter discipline).
     * Each entry in spans24 is a column weight out of 24 (e.g. {12, 12}, {6, 6, 6, 6}, {16, 8}).
     */
    public static LinearLayout gridRow24(Context ctx, View[] items, int[] spans24, int gutterDp, int bottomMarginDp) {
        LinearLayout r = row(ctx);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(ctx, bottomMarginDp);
        r.setLayoutParams(rLp);
        int gPx = dp(ctx, gutterDp);
        for (int i = 0; i < items.length; i++) {
            int span = (spans24 != null && i < spans24.length) ? spans24[i] : Math.max(1, 24 / items.length);
            LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, span);
            if (i < items.length - 1) cellLp.rightMargin = gPx;
            r.addView(items[i], cellLp);
        }
        return r;
    }

    /**
     * Reflows a list of equal cards/actions into 24-column rows based on M3 window size class.
     */
    public static void populateAdaptiveGrid(Context ctx, LinearLayout container, List<View> items,
                                            int compactCols, int mediumCols, int expandedCols,
                                            int gutterDp, int rowGapDp) {
        container.removeAllViews();
        if (items.isEmpty()) return;
        int cols = switch (windowSizeClass(ctx)) {
            case COMPACT -> compactCols;
            case MEDIUM -> mediumCols;
            case EXPANDED -> expandedCols;
        };
        cols = Math.max(1, Math.min(cols, items.size()));
        int gPx = dp(ctx, gutterDp);
        for (int i = 0; i < items.size(); i += cols) {
            boolean hasNextRow = i + cols < items.size();
            LinearLayout r = row(ctx);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (hasNextRow) rLp.bottomMargin = dp(ctx, rowGapDp);
            r.setLayoutParams(rLp);

            int rowCount = Math.min(cols, items.size() - i);
            int span = Math.max(1, 24 / cols);
            for (int c = 0; c < rowCount; c++) {
                View child = items.get(i + c);
                if (child.getParent() instanceof ViewGroup vg) {
                    vg.removeView(child);
                }
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, span);
                if (c < cols - 1) cellLp.rightMargin = gPx;
                r.addView(child, cellLp);
            }
            // Balance trailing partial row so items align strictly to the 24-col grid tracks
            for (int pad = rowCount; pad < cols; pad++) {
                View spacer = new View(ctx);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, 0, span);
                if (pad < cols - 1) sLp.rightMargin = gPx;
                r.addView(spacer, sLp);
            }
            container.addView(r);
        }
    }

    public static void setEnabledVisual(View v, boolean enabled) {
        v.setEnabled(enabled);
        v.setAlpha(enabled ? 1f : 0.45f);
    }

    public static int colorForState(ServiceItem.State state) {
        return switch (state) {
            case RUNNING -> OK;
            case ACTIVE -> ACCENT;
            case IDLE -> TEXT_TERTIARY;
            case DEFERRED -> WARN;
            case STOPPED, ALERT -> ERR;
        };
    }

    private static final class MaxWidthFrameLayout extends FrameLayout {
        private final int maxWidthPx;

        MaxWidthFrameLayout(Context ctx, int maxWidthPx) {
            super(ctx);
            this.maxWidthPx = maxWidthPx;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int pad = (maxWidthPx > 0 && width > maxWidthPx) ? (width - maxWidthPx) / 2 : 0;
            if (getPaddingLeft() != pad || getPaddingRight() != pad) {
                setPadding(pad, getPaddingTop(), pad, getPaddingBottom());
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }
}
