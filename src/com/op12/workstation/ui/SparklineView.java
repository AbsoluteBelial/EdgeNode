package com.op12.workstation.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import com.op12.workstation.util.I18n;
import java.util.Locale;

public final class SparklineView extends View {
    private static final int MAX_POINTS = 36;
    private static final float MIN_TEMP_C = 20.0f;
    private static final float MAX_TEMP_C = 48.0f;
    private static final float THROTTLE_LINE_C = 43.5f;

    private final float[] shellBuf = new float[MAX_POINTS];
    private final float[] battBuf = new float[MAX_POINTS];
    private int head = 0;
    private int count = 0;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint limitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shellFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint battPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path linePath = new Path();
    private final Path areaPath = new Path();
    private final float dotRadius;
    private final float padX;
    private final float padTop;
    private final float padBottom;
    private final float labelGap;

    public SparklineView(Context ctx) {
        super(ctx);
        dotRadius = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        padX = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        padTop = DesignSystem.dp(ctx, DesignSystem.SPACE_6);
        padBottom = DesignSystem.dp(ctx, DesignSystem.SPACE_6);
        labelGap = DesignSystem.dp(ctx, DesignSystem.SPACE_1);

        gridPaint.setColor(DesignSystem.HAIRLINE);
        gridPaint.setStrokeWidth(Math.max(1, DesignSystem.dp(ctx, 1)));

        limitPaint.setColor(DesignSystem.ERR);
        limitPaint.setAlpha(180);
        limitPaint.setStrokeWidth(Math.max(1, DesignSystem.dp(ctx, 1)));
        float dashOn = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        float dashOff = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        limitPaint.setPathEffect(new DashPathEffect(new float[]{dashOn, dashOff}, 0f));

        configureStroke(shellPaint, DesignSystem.WARN, ctx);
        configureStroke(battPaint, DesignSystem.ACCENT, ctx);

        dotPaint.setStyle(Paint.Style.FILL);
        labelPaint.setColor(DesignSystem.TEXT_TERTIARY);
        labelPaint.setTextSize(DesignSystem.sp(ctx, DesignSystem.TYPE_CAPTION));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    private static void configureStroke(Paint p, int color, Context ctx) {
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(DesignSystem.dp(ctx, DesignSystem.SPACE_05));
    }

    public void pushSample(double shellC, double battC) {
        shellBuf[head] = (float) shellC;
        battBuf[head] = (float) battC;
        head = (head + 1) % MAX_POINTS;
        if (count < MAX_POINTS) count++;
        setContentDescription(String.format(Locale.US,
                I18n.t("热力学趋势：壳温 %.1f 摄氏度，电池 %.1f 摄氏度",
                        "Thermal trend: Shell %.1f C, Battery %.1f C"),
                shellC, battC));
        if (getVisibility() == VISIBLE) invalidate();
    }

    public void applyLanguage() {
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (h > padTop + padBottom) {
            shellFillPaint.setShader(new LinearGradient(
                    0f, padTop, 0f, h - padBottom, 0x33EBAD3E, 0x00EBAD3E, Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float plotW = w - padX * 2f;
        float plotH = Math.max(1f, h - padTop - padBottom);
        float bottomY = padTop + plotH;

        canvas.drawLine(padX, bottomY, padX + plotW, bottomY, gridPaint);
        canvas.drawLine(padX, padTop + plotH * 0.5f, padX + plotW, padTop + plotH * 0.5f, gridPaint);

        float limitY = tempToY(THROTTLE_LINE_C, padTop, plotH);
        canvas.drawLine(padX, limitY, padX + plotW, limitY, limitPaint);
        canvas.drawText(I18n.t("43.5°C 软限频线", "43.5°C Thermal Cap"),
                padX, Math.max(labelPaint.getTextSize(), limitY - labelGap), labelPaint);

        if (count > 0) {
            drawSeries(canvas, battBuf, battPaint, null, padX, padTop, plotW, plotH, bottomY);
            drawSeries(canvas, shellBuf, shellPaint, shellFillPaint, padX, padTop, plotW, plotH, bottomY);
            int last = (head - 1 + MAX_POINTS) % MAX_POINTS;
            String legend = String.format(Locale.US,
                    I18n.t("壳温 %.1f°C · 电池 %.1f°C · %d/%d", "Shell %.1f°C · Batt %.1f°C · %d/%d"),
                    shellBuf[last], battBuf[last], count, MAX_POINTS);
            canvas.drawText(legend, padX, h - labelGap, labelPaint);
        }
    }

    private void drawSeries(Canvas canvas, float[] buf, Paint stroke, Paint fill,
                            float padL, float padT, float plotW, float plotH, float bottomY) {
        float stepX = plotW / (MAX_POINTS - 1);
        int startRing = (head - count + MAX_POINTS) % MAX_POINTS;
        if (count == 1) {
            dotPaint.setColor(stroke.getColor());
            canvas.drawCircle(padL + (MAX_POINTS - 1) * stepX, tempToY(buf[startRing], padT, plotH), dotRadius, dotPaint);
            return;
        }
        linePath.reset();
        if (fill != null) areaPath.reset();

        int slot = MAX_POINTS - count;
        float lastX = 0f;
        for (int i = 0; i < count; i++) {
            float x = padL + (slot + i) * stepX;
            float y = tempToY(buf[(startRing + i) % MAX_POINTS], padT, plotH);
            if (i == 0) {
                linePath.moveTo(x, y);
                if (fill != null) {
                    areaPath.moveTo(x, bottomY);
                    areaPath.lineTo(x, y);
                }
            } else {
                linePath.lineTo(x, y);
                if (fill != null) areaPath.lineTo(x, y);
            }
            lastX = x;
        }
        if (fill != null) {
            areaPath.lineTo(lastX, bottomY);
            areaPath.close();
            canvas.drawPath(areaPath, fill);
        }
        canvas.drawPath(linePath, stroke);
    }

    private static float tempToY(float tempC, float padT, float plotH) {
        float clamped = Math.max(MIN_TEMP_C, Math.min(MAX_TEMP_C, tempC));
        return padT + plotH * (1.0f - (clamped - MIN_TEMP_C) / (MAX_TEMP_C - MIN_TEMP_C));
    }
}
