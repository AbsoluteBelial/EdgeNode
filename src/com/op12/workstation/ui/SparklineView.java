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
    private static final float BASE_MAX_TEMP_C = 48.0f;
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
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint limitLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path linePath = new Path();
    private final Path areaPath = new Path();
    private final float dotRadius;
    private final float haloRadius;
    private final float legendDotRadius;
    private final float padX;
    private final float padTop;
    private final float padBottom;
    private final float labelGap;

    public SparklineView(Context ctx) {
        super(ctx);
        dotRadius = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        haloRadius = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        legendDotRadius = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        padX = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        padTop = DesignSystem.dp(ctx, DesignSystem.SPACE_6);
        padBottom = DesignSystem.dp(ctx, DesignSystem.SPACE_6);
        labelGap = DesignSystem.dp(ctx, DesignSystem.SPACE_1);

        int hairlinePx = Math.max(1, DesignSystem.dp(ctx, DesignSystem.HAIRLINE_DP));
        gridPaint.setColor(DesignSystem.HAIRLINE);
        gridPaint.setStrokeWidth(hairlinePx);

        limitPaint.setColor(DesignSystem.ERR);
        limitPaint.setAlpha(180);
        limitPaint.setStrokeWidth(hairlinePx);
        float dashOn = DesignSystem.dp(ctx, DesignSystem.SPACE_2);
        float dashOff = DesignSystem.dp(ctx, DesignSystem.SPACE_1);
        limitPaint.setPathEffect(new DashPathEffect(new float[]{dashOn, dashOff}, 0f));

        configureStroke(shellPaint, DesignSystem.WARN, ctx);
        configureStroke(battPaint, DesignSystem.ACCENT, ctx);

        dotPaint.setStyle(Paint.Style.FILL);
        haloPaint.setStyle(Paint.Style.FILL);

        float captionPx = DesignSystem.sp(ctx, DesignSystem.TYPE_CAPTION);
        labelPaint.setColor(DesignSystem.TEXT_TERTIARY);
        labelPaint.setTextSize(captionPx);
        limitLabelPaint.setColor(DesignSystem.ERR);
        limitLabelPaint.setAlpha(210);
        limitLabelPaint.setTextSize(captionPx);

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
            int warnRgb = DesignSystem.WARN & 0x00FFFFFF;
            shellFillPaint.setShader(new LinearGradient(
                    0f, padTop, 0f, h - padBottom,
                    warnRgb | 0x26000000, warnRgb, Shader.TileMode.CLAMP));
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
        float maxTemp = computeDynamicMaxTemp();

        canvas.drawLine(padX, bottomY, padX + plotW, bottomY, gridPaint);
        canvas.drawLine(padX, padTop + plotH * 0.5f, padX + plotW, padTop + plotH * 0.5f, gridPaint);

        float limitY = tempToY(THROTTLE_LINE_C, maxTemp, padTop, plotH);
        canvas.drawLine(padX, limitY, padX + plotW, limitY, limitPaint);
        canvas.drawText(I18n.t("43.5°C 软限频线", "43.5°C Cap"),
                padX, Math.max(limitLabelPaint.getTextSize(), limitY - labelGap), limitLabelPaint);

        // Show dynamic ceiling label on the top-right when auto-scaled above default 48C
        if (maxTemp > BASE_MAX_TEMP_C + 0.5f) {
            String ceilStr = String.format(Locale.US, "%.0f°C", maxTemp);
            float tw = labelPaint.measureText(ceilStr);
            canvas.drawText(ceilStr, padX + plotW - tw, labelPaint.getTextSize(), labelPaint);
        }

        if (count > 0) {
            drawSeries(canvas, battBuf, battPaint, null, maxTemp, padX, padTop, plotW, plotH, bottomY);
            drawSeries(canvas, shellBuf, shellPaint, shellFillPaint, maxTemp, padX, padTop, plotW, plotH, bottomY);

            int last = (head - 1 + MAX_POINTS) % MAX_POINTS;
            float legendY = h - labelGap;
            float dotCenterY = legendY - labelPaint.getTextSize() * 0.32f;
            float cursorX = padX + legendDotRadius;

            dotPaint.setColor(DesignSystem.WARN);
            canvas.drawCircle(cursorX, dotCenterY, legendDotRadius, dotPaint);
            cursorX += legendDotRadius + labelGap * 1.5f;
            String shellTxt = String.format(Locale.US, I18n.t("壳温 %.1f°C", "Shell %.1f°C"), shellBuf[last]);
            canvas.drawText(shellTxt, cursorX, legendY, labelPaint);
            cursorX += labelPaint.measureText(shellTxt) + labelGap * 3.5f;

            dotPaint.setColor(DesignSystem.ACCENT);
            canvas.drawCircle(cursorX, dotCenterY, legendDotRadius, dotPaint);
            cursorX += legendDotRadius + labelGap * 1.5f;
            String battTxt = String.format(Locale.US, I18n.t("电池 %.1f°C", "Batt %.1f°C"), battBuf[last]);
            canvas.drawText(battTxt, cursorX, legendY, labelPaint);

            String sampleTxt = count + "/" + MAX_POINTS;
            float sw = labelPaint.measureText(sampleTxt);
            canvas.drawText(sampleTxt, padX + plotW - sw, legendY, labelPaint);
        }
    }

    private float computeDynamicMaxTemp() {
        float peak = BASE_MAX_TEMP_C;
        int startRing = (head - count + MAX_POINTS) % MAX_POINTS;
        for (int i = 0; i < count; i++) {
            int idx = (startRing + i) % MAX_POINTS;
            if (shellBuf[idx] > peak) peak = shellBuf[idx];
            if (battBuf[idx] > peak) peak = battBuf[idx];
        }
        if (peak <= BASE_MAX_TEMP_C) return BASE_MAX_TEMP_C;
        return (float) (Math.ceil((peak + 2.5f) / 2.0) * 2.0);
    }

    private void drawSeries(Canvas canvas, float[] buf, Paint stroke, Paint fill, float maxTemp,
                            float padL, float padT, float plotW, float plotH, float bottomY) {
        float stepX = plotW / (MAX_POINTS - 1);
        int startRing = (head - count + MAX_POINTS) % MAX_POINTS;
        if (count == 1) {
            float x = padL + (MAX_POINTS - 1) * stepX;
            float y = tempToY(buf[startRing], maxTemp, padT, plotH);
            drawEndpointDot(canvas, x, y, stroke.getColor());
            return;
        }
        linePath.reset();
        if (fill != null) areaPath.reset();

        int slot = MAX_POINTS - count;
        float lastX = 0f;
        float lastY = 0f;
        for (int i = 0; i < count; i++) {
            float x = padL + (slot + i) * stepX;
            float y = tempToY(buf[(startRing + i) % MAX_POINTS], maxTemp, padT, plotH);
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
            lastY = y;
        }
        if (fill != null) {
            areaPath.lineTo(lastX, bottomY);
            areaPath.close();
            canvas.drawPath(areaPath, fill);
        }
        canvas.drawPath(linePath, stroke);
        drawEndpointDot(canvas, lastX, lastY, stroke.getColor());
    }

    private void drawEndpointDot(Canvas canvas, float x, float y, int color) {
        haloPaint.setColor(color);
        haloPaint.setAlpha(48);
        canvas.drawCircle(x, y, haloRadius, haloPaint);
        dotPaint.setColor(color);
        canvas.drawCircle(x, y, dotRadius * 0.8f, dotPaint);
    }

    private static float tempToY(float tempC, float maxTemp, float padT, float plotH) {
        float clamped = Math.max(MIN_TEMP_C, Math.min(maxTemp, tempC));
        return padT + plotH * (1.0f - (clamped - MIN_TEMP_C) / (maxTemp - MIN_TEMP_C));
    }
}
