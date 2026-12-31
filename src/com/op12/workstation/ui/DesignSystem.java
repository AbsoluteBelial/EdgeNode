package com.op12.workstation.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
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
 * Unified EdgeNode UI Design System (Layer A structural tokens + porcelain blue-teal engineering craft).
 * Foundation: Apple HIG clarity, 48dp touch targets, WCAG AA >= 4.5:1 text & >= 3:1 essential UI contrast.
 * Spacing: Single 4dp atomic base + 8dp layout rhythm (Fluent 2 + Atlassian + Carbon).
 * Grid & Responsive: M3 window size classes (<600 / 600-839 / >=840) + Ant Design 24-col grid.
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

    // Porcelain Light Engineering Palette + Blue-Teal Accent (WCAG AA >= 4.5:1 text, >= 3:1 essential graphics)
    public static final int BG = Color.parseColor("#F5F8FC");
    public static final int NAV_BG = Color.parseColor("#FFFFFF");
    public static final int SURFACE = Color.parseColor("#FFFFFF");
    public static final int SURFACE_ELEVATED = Color.parseColor("#EEF4FB");
    public static final int SURFACE_PRESSED = Color.parseColor("#E2ECF8");
    public static final int HAIRLINE = Color.parseColor("#E1E9F4");
    public static final int BORDER_SUBTLE = Color.parseColor("#C2D1E3");
    static final int INPUT_BORDER = Color.parseColor("#7D91AA");

    public static final int TEXT_PRIMARY = Color.parseColor("#0F1C2E");
    public static final int TEXT_SECONDARY = Color.parseColor("#3B4E68");
    public static final int TEXT_TERTIARY = Color.parseColor("#50647F");

    public static final int ACCENT = Color.parseColor("#0C629B");
    public static final int ACCENT_DEEP = Color.parseColor("#0A5385");
    public static final int ACCENT_PRESSED = Color.parseColor("#084169");
    public static final int ACCENT_TINT = Color.parseColor("#E6F2FC");
    public static final int FOCUS_RING = Color.parseColor("#0F76B8");
    public static final int ON_ACCENT = Color.parseColor("#FFFFFF");

    // Restrained Porcelain-Blue & Seafoam-Teal Hero Energy Tokens (zero AI purple/neon haze)
    public static final int HERO_START = Color.parseColor("#EFF7FC");
    public static final int HERO_MID = Color.parseColor("#E8F6F4");
    public static final int HERO_END = Color.parseColor("#F7FAFD");
    public static final int ENERGY_BLUE = Color.parseColor("#0C629B");
    public static final int ENERGY_CYAN = Color.parseColor("#0E7C7B");
    public static final int ENERGY_VIOLET = Color.parseColor("#1E7499");

    public static final int OK = Color.parseColor("#13734B");
    public static final int OK_TINT = Color.parseColor("#E6F6EE");
    public static final int OK_BORDER = Color.parseColor("#A7DFC4");
    public static final int WARN = Color.parseColor("#8C5200");
    public static final int WARN_TINT = Color.parseColor("#FEF4E2");
    public static final int WARN_BORDER = Color.parseColor("#F0CE8E");
    public static final int ERR = Color.parseColor("#BE201D");
    public static final int ERR_TINT = Color.parseColor("#FCEBE9");
    public static final int ERR_BORDER = Color.parseColor("#F2B8B5");

    // Light Console Surface
    public static final int CONSOLE_BG = Color.parseColor("#F1F5FA");
    public static final int CONSOLE_TEXT = Color.parseColor("#172538");
    public static final int CONSOLE_BORDER = Color.parseColor("#D5E0EE");

    // Single Spacing Ruler (Base = 4dp; Layout Rhythm = 8dp multiples)
    public static final int SPACE_0 = 0;
    public static final int HAIRLINE_DP = 1;
    public static final int SPACE_05 = 2;   // Optical nudge / hairline gap only
    public static final int SPACE_1 = 4;    // Component micro
    public static final int SPACE_2 = 8;    // Component tight / condensed grid gutter
    public static final int SPACE_3 = 12;   // Component standard internal
    public static final int SPACE_4 = 16;   // Component loose / narrow gutter / compact margin
    public static final int SPACE_6 = 24;   // Layout rhythm / standard gutter / medium margin
    public static final int SPACE_8 = 32;   // Major section gap / expanded margin
    public static final int SPACE_12 = 48;

    // Unified Radius Scale (4 levels only)
    public static final int RADIUS_SM = 4;
    public static final int RADIUS_MD = 8;
    public static final int RADIUS_LG = 12;
    public static final int RADIUS_FULL = 999;

    // Unified Typography Scale (13sp floor, 3 body/UI steps: 13/14/16 + display 18/20)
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
    public static final float TYPE_CAPTION = 13f;
    public static final int LH_CAPTION = 20;

    // Unified Control Heights & Touch Targets (48dp primary touch target, 8dp rhythm)
    public static final int TOUCH_MIN_DP = 48;
    public static final int CONTROL_SM_DP = 40;
    public static final int CONTROL_MD_DP = 48;
    public static final int ICON_SM_DP = 24;
    public static final int ICON_MD_DP = 24;
    public static final int DOT_DP = 8;
    public static final int BADGE_DOT_DP = DOT_DP;
    public static final int CHART_HEIGHT_DP = 136;
    public static final int PILL_MIN_WIDTH_DP = 96;
    public static final int PILL_MAX_WIDTH_DP = 112;
    public static final int STEP_DETAIL_MAX_DP = 144;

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

    static int scaledLineHeightPx(Context ctx, int lineHeightDp) {
        return Math.max(dp(ctx, lineHeightDp), Math.round(sp(ctx, lineHeightDp)));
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

    /**
     * Scoped atmospheric surface strictly for the Overview Hero Health Card.
     * Healthy uses luminous porcelain-blue to seafoam-teal; WARN/ERR uses a 8% semantic wash into SURFACE.
     */
    public static Drawable heroSurface(Context ctx, int statusColor) {
        boolean warningOrErr = statusColor == WARN || statusColor == ERR;
        int[] normalColors = warningOrErr
                ? new int[]{blendOver(SURFACE, statusColor, 0.08f), SURFACE}
                : new int[]{HERO_START, HERO_MID, HERO_END};
        int border = blendOver(BORDER_SUBTLE, statusColor, 0.28f);

        GradientDrawable normal = new GradientDrawable(GradientDrawable.Orientation.TL_BR, normalColors);
        normal.setCornerRadius(dp(ctx, RADIUS_LG));
        normal.setStroke(Math.max(1, dp(ctx, HAIRLINE_DP)), border);

        GradientDrawable pressed = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{blendOver(SURFACE_PRESSED, statusColor, 0.08f), SURFACE_PRESSED});
        pressed.setCornerRadius(dp(ctx, RADIUS_LG));
        pressed.setStroke(Math.max(1, dp(ctx, HAIRLINE_DP)), border);

        GradientDrawable focused = new GradientDrawable(GradientDrawable.Orientation.TL_BR, normalColors);
        focused.setCornerRadius(dp(ctx, RADIUS_LG));
        focused.setStroke(Math.max(2, dp(ctx, SPACE_05)), FOCUS_RING);

        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
        sld.addState(new int[0], normal);
        return sld;
    }

    /** Translucent press/focus overlay + crisp hairline border over NodeEnergyBackdropView. */
    public static Drawable heroForeground(Context ctx, int statusColor) {
        int border = blendOver(BORDER_SUBTLE, statusColor, 0.28f);
        GradientDrawable normal = box(ctx, Color.TRANSPARENT, border, RADIUS_LG, HAIRLINE_DP);
        GradientDrawable pressed = box(ctx, Color.argb(18, Color.red(ACCENT), Color.green(ACCENT), Color.blue(ACCENT)),
                border, RADIUS_LG, HAIRLINE_DP);
        GradientDrawable focused = box(ctx, Color.TRANSPARENT, FOCUS_RING, RADIUS_LG, SPACE_05);

        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
        sld.addState(new int[0], normal);
        return sld;
    }

    static Drawable focusRingOverlay(Context ctx, int radiusDp) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused},
                box(ctx, Color.TRANSPARENT, FOCUS_RING, radiusDp, SPACE_05));
        sld.addState(new int[0],
                box(ctx, Color.TRANSPARENT, Color.TRANSPARENT, radiusDp, SPACE_0));
        return sld;
    }

    static int blendOver(int base, int tint, float ratio) {
        int br = Color.red(base), bg = Color.green(base), bb = Color.blue(base);
        int tr = Color.red(tint), tg = Color.green(tint), tb = Color.blue(tint);
        int r = Math.round(br + (tr - br) * ratio);
        int g = Math.round(bg + (tg - bg) * ratio);
        int b = Math.round(bb + (tb - bb) * ratio);
        return Color.rgb(r, g, b);
    }

    public static Drawable interactiveBox(Context ctx, int fill, int pressedFill, int stroke, int radiusDp) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{-android.R.attr.state_enabled},
                box(ctx, SURFACE_ELEVATED, HAIRLINE, radiusDp, HAIRLINE_DP));
        sld.addState(new int[]{android.R.attr.state_focused},
                box(ctx, fill, FOCUS_RING, radiusDp, SPACE_05));
        sld.addState(new int[]{android.R.attr.state_pressed},
                box(ctx, pressedFill, stroke, radiusDp, HAIRLINE_DP));
        sld.addState(new int[0],
                box(ctx, fill, stroke, radiusDp, HAIRLINE_DP));
        return sld;
    }

    public static GradientDrawable dotBox(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    public static GradientDrawable dotRingBox(Context ctx, int color, int ringColor) {
        GradientDrawable d = dotBox(color);
        d.setStroke(Math.max(1, dp(ctx, HAIRLINE_DP)), ringColor);
        return d;
    }

    public static LinearLayout card(Context ctx, int bottomMarginDp) {
        LinearLayout c = col(ctx);
        c.setBackground(box(ctx, SURFACE, HAIRLINE, RADIUS_LG, HAIRLINE_DP));
        c.setElevation(0f);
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
        c.setBackground(box(ctx, SURFACE, HAIRLINE, RADIUS_LG, HAIRLINE_DP));
        c.setElevation(0f);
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
        t.setLineHeight(scaledLineHeightPx(ctx, lineHeightDp));
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Proportional sans-serif with tabular numerals (mandatory for CJK + number lines). */
    public static TextView tnum(Context ctx, String text, float sp, int lineHeightDp, int color, boolean bold) {
        TextView t = tv(ctx, text, sp, lineHeightDp, color, bold);
        t.setFontFeatureSettings("tnum");
        return t;
    }

    public static TextView mono(Context ctx, String text, float sp, int lineHeightDp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLineHeight(scaledLineHeightPx(ctx, lineHeightDp));
        t.setTextColor(color);
        t.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setFontFeatureSettings("tnum");
        return t;
    }

    public static TextView sectionLabel(Context ctx, String text) {
        TextView t = tv(ctx, text, TYPE_BODY, LH_BODY, TEXT_SECONDARY, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(ctx, SPACE_1);
        lp.topMargin = dp(ctx, SPACE_2);
        lp.bottomMargin = dp(ctx, SPACE_2);
        t.setLayoutParams(lp);
        return t;
    }

    /** Quiet unboxed typographic semantic status readout (reserves bordered shapes for interactive controls). */
    public static TextView statusPill(Context ctx, String text, int textColor) {
        TextView t = tnum(ctx, text, TYPE_CAPTION, LH_CAPTION, textColor, true);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    public static void styleStatusPill(TextView pill, int textColor) {
        pill.setTextColor(textColor);
    }

    /** Transient floating toast feedback banner (elevated overlay surface). */
    public static TextView toastPill(Context ctx, String text, int textColor, int fill, int stroke) {
        TextView t = tv(ctx, text, TYPE_CAPTION, LH_CAPTION, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setBackground(box(ctx, fill, stroke, RADIUS_FULL, HAIRLINE_DP));
        t.setPadding(dp(ctx, SPACE_4), dp(ctx, SPACE_2), dp(ctx, SPACE_4), dp(ctx, SPACE_2));
        return t;
    }

    public static void styleToastPill(TextView pill, int textColor, int fill, int stroke) {
        pill.setTextColor(textColor);
        pill.setBackground(box(pill.getContext(), fill, stroke, RADIUS_FULL, HAIRLINE_DP));
    }

    public static TextView chip(Context ctx, String text, int textColor, int fill, int stroke) {
        TextView t = tv(ctx, text, TYPE_CAPTION, LH_CAPTION, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(ctx, TOUCH_MIN_DP));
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
        t.setBackground(focusRingOverlay(ctx, RADIUS_MD));
        t.setFocusable(true);
        Motion.attachPress(t);
        return t;
    }

    public static TextView btn(Context ctx, String text, ButtonVariant variant) {
        TextView t = tv(ctx, text, TYPE_BODY, LH_BODY, TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(ctx, CONTROL_MD_DP));
        t.setMinWidth(dp(ctx, TOUCH_MIN_DP));
        t.setMaxLines(3);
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
                t.setTextColor(onSolidTextColors());
                t.setBackground(interactiveBox(ctx, ACCENT, ACCENT_PRESSED, ACCENT_DEEP, RADIUS_MD));
            }
            case SECONDARY -> {
                t.setTextColor(TEXT_PRIMARY);
                t.setBackground(interactiveBox(ctx, SURFACE_ELEVATED, SURFACE_PRESSED, BORDER_SUBTLE, RADIUS_MD));
            }
            case TINTED -> {
                t.setTextColor(ACCENT_DEEP);
                t.setBackground(interactiveBox(ctx, ACCENT_TINT, SURFACE_PRESSED,
                        blendOver(ACCENT_TINT, ACCENT, 0.30f), RADIUS_MD));
            }
            case DANGER -> {
                t.setTextColor(onSolidTextColors());
                t.setBackground(interactiveBox(ctx, ERR, blendOver(ERR, Color.BLACK, 0.16f), ERR, RADIUS_MD));
            }
        }
    }

    private static ColorStateList onSolidTextColors() {
        return new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
                new int[]{TEXT_TERTIARY, ON_ACCENT});
    }

    public static EditText input(Context ctx, String hint, boolean mono) {
        EditText e = new EditText(ctx);
        e.setHint(hint);
        e.setHintTextColor(TEXT_TERTIARY);
        e.setTextColor(TEXT_PRIMARY);
        e.setHighlightColor(ACCENT_TINT);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, mono ? TYPE_CODE : TYPE_BODY);
        if (mono) e.setTypeface(Typeface.MONOSPACE);
        e.setSingleLine(true);
        e.setMinHeight(dp(ctx, CONTROL_MD_DP));
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setBackground(interactiveBox(ctx, BG, BG, INPUT_BORDER, RADIUS_MD));
        e.setPadding(dp(ctx, SPACE_3), dp(ctx, SPACE_2), dp(ctx, SPACE_3), dp(ctx, SPACE_2));
        return e;
    }

    /** Concentric inner pill radius: track RADIUS_MD (8dp) - padding SPACE_1 (4dp) = RADIUS_SM (4dp). */
    public static GradientDrawable activeSegmentBg(Context ctx) {
        return box(ctx, SURFACE, blendOver(BORDER_SUBTLE, ACCENT, 0.25f), RADIUS_SM, HAIRLINE_DP);
    }

    public static TextView consoleBox(Context ctx) {
        TextView t = mono(ctx, "", TYPE_CODE, LH_CODE, CONSOLE_TEXT, false);
        t.setBackground(box(ctx, CONSOLE_BG, CONSOLE_BORDER, RADIUS_MD, HAIRLINE_DP));
        int p = dp(ctx, SPACE_3);
        t.setPadding(p, p, p, p);
        t.setTextIsSelectable(true);
        return t;
    }

    public static View hairline(Context ctx, int leftInsetDp) {
        View line = new View(ctx);
        line.setBackgroundColor(HAIRLINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, HAIRLINE_DP)));
        lp.leftMargin = dp(ctx, leftInsetDp);
        line.setLayoutParams(lp);
        return line;
    }

    public static View divider(Context ctx, int topDp, int bottomDp) {
        View line = hairline(ctx, SPACE_0);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) line.getLayoutParams();
        lp.topMargin = dp(ctx, topDp);
        lp.bottomMargin = dp(ctx, bottomDp);
        return line;
    }

    public static <V extends View> V withTop(Context ctx, V v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, topDp);
        v.setLayoutParams(lp);
        return v;
    }

    public static LinearLayout cardHeader(Context ctx, String title, View trailing) {
        LinearLayout hdr = row(ctx);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = tv(ctx, title, TYPE_BODY, LH_BODY, TEXT_PRIMARY, true);
        hdr.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) hdr.addView(trailing);
        return hdr;
    }

    public static ProgressBar bar(Context ctx, int color) {
        ProgressBar b = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        b.setMax(100);
        b.setProgress(0);
        applyRoundedProgress(ctx, b, color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, SPACE_1));
        lp.topMargin = dp(ctx, SPACE_2);
        lp.bottomMargin = dp(ctx, SPACE_2);
        b.setLayoutParams(lp);
        return b;
    }

    public static ProgressBar compactBar(Context ctx, int color) {
        ProgressBar b = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        b.setMax(100);
        b.setProgress(0);
        applyRoundedProgress(ctx, b, color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, SPACE_1));
        lp.topMargin = dp(ctx, SPACE_1);
        b.setLayoutParams(lp);
        return b;
    }

    private static void applyRoundedProgress(Context ctx, ProgressBar b, int color) {
        GradientDrawable track = new GradientDrawable();
        track.setColor(HAIRLINE);
        track.setCornerRadius(dp(ctx, RADIUS_FULL));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(color);
        fill.setCornerRadius(dp(ctx, RADIUS_FULL));
        ClipDrawable clip = new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{track, clip});
        ld.setId(0, android.R.id.background);
        ld.setId(1, android.R.id.progress);
        b.setProgressDrawable(ld);
    }

    /**
     * 24-column responsive grid row (Ant Design 24-col + Carbon gutter discipline).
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
