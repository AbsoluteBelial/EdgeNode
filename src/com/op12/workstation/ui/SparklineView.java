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

    public SparklineView(Context ctx) {
        super(ctx);
        dotRadius = DesignSystem.dp(ctx, 3);
        gridPaint.setColor(DesignSystem.HAIRLINE);
        gridPaint.setStrokeWidth(DesignSystem.dp(ctx, 1));

        limitPaint.setColor(DesignSystem.ERR);
        limitPaint.setAlpha(155);
        limitPaint.setStrokeWidth(DesignSystem.dp(ctx, 1));
        limitPaint.setPathEffect(new DashPathEffect(new float[]{10f, 8f}, 0f));

        configureStroke(shellPaint, DesignSystem.WARN, ctx);
        configureStroke(battPaint, DesignSystem.ACCENT, ctx);

        dotPaint.setStyle(Paint.Style.FILL);
        labelPaint.setColor(DesignSystem.TEXT_TERTIARY);
        labelPaint.setTextSize(DesignSystem.dp(ctx, 11));
    }

    private static void configureStroke(Paint p, int color, Context ctx) {
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(DesignSystem.dp(ctx, 2));
    }

    public void pushSample(double shellC, double battC) {
        shellBuf[head] = (float) shellC;
        battBuf[head] = (float) battC;
        head = (head + 1) % MAX_POINTS;
        if (count < MAX_POINTS) count++;
        if (getVisibility() == VISIBLE) invalidate();
    }

    public void applyLanguage() {
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (h > 42) {
            shellFillPaint.setShader(new LinearGradient(
                    0f, 18f, 0f, h - 24f, 0x30E5A93B, 0x00E5A93B, Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float padL = 6f, padR = 6f, padT = 18f, padB = 24f;
        float plotW = w - padL - padR;
        float plotH = h - padT - padB;
        float bottomY = padT + plotH;

        canvas.drawLine(padL, bottomY, padL + plotW, bottomY, gridPaint);
        canvas.drawLine(padL, padT + plotH * 0.5f, padL + plotW, padT + plotH * 0.5f, gridPaint);

        float limitY = tempToY(THROTTLE_LINE_C, padT, plotH);
        canvas.drawLine(padL, limitY, padL + plotW, limitY, limitPaint);
        canvas.drawText(I18n.t("43.5°C 软限频线", "43.5°C Thermal Cap"), padL + 2f, limitY - 5f, labelPaint);

        if (count > 0) {
            drawSeries(canvas, battBuf, battPaint, null, padL, padT, plotW, plotH, bottomY);
            drawSeries(canvas, shellBuf, shellPaint, shellFillPaint, padL, padT, plotW, plotH, bottomY);
            int last = (head - 1 + MAX_POINTS) % MAX_POINTS;
            String legend = String.format(Locale.US,
                    I18n.t("壳温 %.1f°C  ·  电池 %.1f°C  ·  %d/%d", "Shell %.1f°C  ·  Batt %.1f°C  ·  %d/%d"),
                    shellBuf[last], battBuf[last], count, MAX_POINTS);
            canvas.drawText(legend, padL + 2f, h - 4f, labelPaint);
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
