package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import com.op12.workstation.model.ServiceItem;

public final class DesignSystem {
    // Obsidian-Glass Engineering Palette anchored on #287B8F
    public static final int BG = Color.parseColor("#0B0F14");
    public static final int NAV_BG = Color.parseColor("#10161D");
    public static final int SURFACE = Color.parseColor("#131A22");
    public static final int SURFACE_ELEVATED = Color.parseColor("#1A232E");
    public static final int HAIRLINE = Color.parseColor("#1E2834");
    public static final int BORDER_SUBTLE = Color.parseColor("#273545");

    public static final int TEXT_PRIMARY = Color.parseColor("#EEF3F8");
    public static final int TEXT_SECONDARY = Color.parseColor("#98A7B8");
    public static final int TEXT_TERTIARY = Color.parseColor("#627387");

    public static final int ACCENT = Color.parseColor("#3CA2BA");
    public static final int ACCENT_DEEP = Color.parseColor("#287B8F");
    public static final int ACCENT_TINT = Color.parseColor("#243CA2BA");

    public static final int OK = Color.parseColor("#2EC28A");
    public static final int WARN = Color.parseColor("#E5A93B");
    public static final int ERR = Color.parseColor("#E55D5D");

    public static final int GUTTER_DP = 20;
    public static final int CARD_RADIUS_DP = 14;
    public static final int CONTROL_RADIUS_DP = 10;

    private DesignSystem() {}

    public static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()
        ));
    }

    public static GradientDrawable box(Context ctx, int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (strokeDp > 0) d.setStroke(dp(ctx, strokeDp), stroke);
        return d;
    }

    public static GradientDrawable dotBox(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    public static LinearLayout card(Context ctx, int padDp, int bottomMarginDp) {
        LinearLayout c = col(ctx);
        c.setBackground(box(ctx, SURFACE, HAIRLINE, CARD_RADIUS_DP, 1));
        int p = dp(ctx, padDp);
        c.setPadding(p, p, p, p);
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

    public static TextView tv(Context ctx, String text, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView mono(Context ctx, String text, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setFontFeatureSettings("tnum");
        return t;
    }

    public static TextView sectionLabel(Context ctx, String text) {
        TextView t = tv(ctx, text, 11.5f, TEXT_TERTIARY, true);
        t.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(ctx, 4);
        lp.topMargin = dp(ctx, 4);
        lp.bottomMargin = dp(ctx, 8);
        t.setLayoutParams(lp);
        return t;
    }

    public static TextView chip(Context ctx, String text, int textColor, int fill, int stroke) {
        TextView t = tv(ctx, text, 11.5f, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(box(ctx, fill, stroke, 999, 1));
        t.setPadding(dp(ctx, 11), dp(ctx, 5), dp(ctx, 11), dp(ctx, 5));
        Motion.attachPress(t);
        return t;
    }

    public static TextView btn(Context ctx, String text, boolean accent) {
        TextView t = tv(ctx, text, 12.5f, TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(box(ctx,
                accent ? ACCENT_DEEP : SURFACE_ELEVATED,
                accent ? ACCENT : BORDER_SUBTLE,
                CONTROL_RADIUS_DP, 1));
        t.setPadding(dp(ctx, 10), dp(ctx, 11), dp(ctx, 10), dp(ctx, 11));
        Motion.attachPress(t);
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
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 4));
        lp.topMargin = dp(ctx, 8);
        lp.bottomMargin = dp(ctx, 6);
        b.setLayoutParams(lp);
        return b;
    }

    public static LinearLayout twoColRow(Context ctx, View left, View right, int bottomMarginDp) {
        LinearLayout r = row(ctx);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(ctx, bottomMarginDp);
        r.setLayoutParams(rLp);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lLp.rightMargin = dp(ctx, 5);
        LinearLayout.LayoutParams riLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        riLp.leftMargin = dp(ctx, 5);
        r.addView(left, lLp);
        r.addView(right, riLp);
        return r;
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
}
