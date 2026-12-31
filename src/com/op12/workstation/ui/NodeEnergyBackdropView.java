package com.op12.workstation.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.PowerManager;
import android.view.View;

/**
 * Restrained porcelain blue-teal node-trajectory backdrop for the Overview hero card.
 * Zero continuous power drain: runs a single non-repeating 900ms convergence pulse on attach
 * or state change, then rests as a static composition. Strictly stops on off-screen,
 * invisible, focus-loss, reduced-motion, or power-save mode. Zero allocations in onDraw.
 */
public final class NodeEnergyBackdropView extends View {
    private static final long PULSE_DURATION_MS = 900L;
    private static final int ARC_COUNT = 3;
    private static final int PARTICLE_COUNT = 16;

    // Deterministic node layout along 3 converging trajectories on the right ambient zone
    private static final int[] NODE_ARC = {
            0, 0, 0, 0, 0, 0,
            1, 1, 1, 1, 1,
            2, 2, 2, 2, 2
    };
    private static final float[] NODE_T = {
            0.34f, 0.48f, 0.62f, 0.76f, 0.88f, 0.96f,
            0.30f, 0.46f, 0.64f, 0.80f, 0.93f,
            0.38f, 0.55f, 0.70f, 0.85f, 0.95f
    };
    private static final float[] NODE_OFFSET_DP = {
            -4f, 5f, -3f, 2f, -1f, 0f,
            6f, -5f, 3f, -2f, 1f,
            -5f, 4f, -2f, 3f, 0f
    };
    private static final float[] NODE_RADIUS_DP = {
            1.5f, 2.0f, 1.7f, 2.6f, 1.9f, 3.1f,
            1.4f, 2.2f, 1.7f, 2.4f, 2.0f,
            1.6f, 1.9f, 2.3f, 1.7f, 2.7f
    };
    private static final int[] NODE_ROLE = {
            0, 1, 0, 2, 1, 0,
            1, 0, 2, 1, 2,
            2, 1, 0, 2, 1
    };
    private static final int[] NODE_ALPHA = {
            58, 88, 72, 108, 82, 126,
            56, 94, 74, 104, 88,
            60, 82, 102, 76, 114
    };
    private static final boolean[] NODE_HALO = {
            false, false, false, true, false, true,
            false, true, false, false, false,
            false, false, true, false, true
    };

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPrimaryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowSecondaryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowTertiaryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path[] arcPaths = new Path[ARC_COUNT];
    private final float[] ax0 = new float[ARC_COUNT];
    private final float[] ay0 = new float[ARC_COUNT];
    private final float[] ax1 = new float[ARC_COUNT];
    private final float[] ay1 = new float[ARC_COUNT];
    private final float[] ax2 = new float[ARC_COUNT];
    private final float[] ay2 = new float[ARC_COUNT];

    private final float density;
    private final PowerManager powerManager;
    private final int[] paletteColors = new int[3];
    private final int[] bgGradientColors = new int[3];

    private ValueAnimator pulseAnimator;
    private float progress = 1f;
    private int toneColor = DesignSystem.ACCENT;
    private boolean hasPlayedAttachPulse = false;
    private boolean compactCornerMode = false;

    public NodeEnergyBackdropView(Context ctx) {
        super(ctx);
        this.density = ctx.getResources().getDisplayMetrics().density;
        this.powerManager = ctx.getSystemService(PowerManager.class);

        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);

        bgPaint.setStyle(Paint.Style.FILL);
        glowPrimaryPaint.setStyle(Paint.Style.FILL);
        glowSecondaryPaint.setStyle(Paint.Style.FILL);
        glowTertiaryPaint.setStyle(Paint.Style.FILL);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setStrokeWidth(Math.max(1f, 1.25f * density));

        haloPaint.setStyle(Paint.Style.FILL);
        particlePaint.setStyle(Paint.Style.FILL);

        for (int i = 0; i < ARC_COUNT; i++) {
            arcPaths[i] = new Path();
        }
        resolveTonePalette(toneColor);
    }

    public void setToneStatic(int color) {
        if (this.toneColor == color) return;
        this.toneColor = color;
        resolveTonePalette(color);
        rebuildShaders(getWidth(), getHeight());
        invalidate();
    }

    public void pulse(int color) {
        boolean colorChanged = this.toneColor != color;
        this.toneColor = color;
        if (colorChanged) {
            resolveTonePalette(color);
            rebuildShaders(getWidth(), getHeight());
        }
        startPulse();
    }

    private void resolveTonePalette(int tone) {
        if (tone == DesignSystem.ERR) {
            bgGradientColors[0] = DesignSystem.blendOver(DesignSystem.SURFACE, DesignSystem.ERR, 0.06f);
            bgGradientColors[1] = DesignSystem.BG;
            bgGradientColors[2] = DesignSystem.SURFACE;
            paletteColors[0] = DesignSystem.ERR;
            paletteColors[1] = DesignSystem.WARN;
            paletteColors[2] = DesignSystem.TEXT_TERTIARY;
        } else if (tone == DesignSystem.WARN) {
            bgGradientColors[0] = DesignSystem.blendOver(DesignSystem.SURFACE, DesignSystem.WARN, 0.06f);
            bgGradientColors[1] = DesignSystem.BG;
            bgGradientColors[2] = DesignSystem.SURFACE;
            paletteColors[0] = DesignSystem.WARN;
            paletteColors[1] = DesignSystem.ENERGY_CYAN;
            paletteColors[2] = DesignSystem.TEXT_TERTIARY;
        } else {
            bgGradientColors[0] = DesignSystem.HERO_START;
            bgGradientColors[1] = DesignSystem.HERO_MID;
            bgGradientColors[2] = DesignSystem.HERO_END;
            paletteColors[0] = DesignSystem.ENERGY_BLUE;
            paletteColors[1] = DesignSystem.ENERGY_CYAN;
            paletteColors[2] = DesignSystem.ENERGY_VIOLET;
        }
    }

    private void startPulse() {
        cancelAnimator();
        if (!canAnimate()) {
            progress = 1f;
            invalidate();
            return;
        }
        progress = 0f;
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f);
        pulseAnimator.setRepeatCount(0);
        pulseAnimator.setDuration(PULSE_DURATION_MS);
        pulseAnimator.setInterpolator(Motion.DECEL);
        pulseAnimator.addUpdateListener(anim -> {
            progress = (float) anim.getAnimatedValue();
            invalidate();
        });
        pulseAnimator.start();
    }

    private boolean canAnimate() {
        if (!isAttachedToWindow()) return false;
        if (!isShown() || getVisibility() != VISIBLE || getWindowVisibility() != VISIBLE) return false;
        if (Motion.isReducedMotion(getContext())) return false;
        return powerManager == null || !powerManager.isPowerSaveMode();
    }

    private void cancelAnimator() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!hasPlayedAttachPulse) {
            hasPlayedAttachPulse = true;
            startPulse();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimator();
        progress = 1f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            cancelAnimator();
            progress = 1f;
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) {
            cancelAnimator();
            progress = 1f;
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) {
            cancelAnimator();
            progress = 1f;
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;

        float widthDp = w / Math.max(1f, density);
        float fontScale = getResources().getConfiguration().fontScale;
        compactCornerMode = widthDp < 280f || fontScale >= 1.25f;

        rebuildGeometry(w, h);
        rebuildShaders(w, h);
    }

    private void rebuildGeometry(int w, int h) {
        // Keep trajectories & focal cluster in the calm mid-right pocket so the top-right chevron stays clear.
        float leftBound = compactCornerMode ? w * 0.72f : w * 0.58f;
        float bottomCap = compactCornerMode ? h * 0.60f : h * 0.66f;
        float focalX = w * 0.85f;
        float focalY = compactCornerMode ? h * 0.48f : h * 0.48f;

        // Arc 0: sweeping mid-upper trajectory staying below the header chevron line
        ax0[0] = leftBound;
        ay0[0] = h * 0.36f;
        ax1[0] = w * 0.74f;
        ay1[0] = h * 0.34f;
        ax2[0] = focalX;
        ay2[0] = focalY;

        // Arc 1: balanced mid-arc converging from lower-center-right
        ax0[1] = leftBound + (w - leftBound) * 0.10f;
        ay0[1] = bottomCap * 0.88f;
        ax1[1] = w * 0.77f;
        ay1[1] = compactCornerMode ? h * 0.52f : h * 0.56f;
        ax2[1] = focalX + w * 0.03f;
        ay2[1] = focalY + h * 0.05f;

        // Arc 2: outer lower-right arc rising gently toward constellation focal zone
        ax0[2] = w * 0.68f;
        ay0[2] = bottomCap;
        ax1[2] = w * 0.83f;
        ay1[2] = compactCornerMode ? h * 0.58f : h * 0.62f;
        ax2[2] = w * 0.90f;
        ay2[2] = focalY - h * 0.02f;

        for (int i = 0; i < ARC_COUNT; i++) {
            arcPaths[i].reset();
            arcPaths[i].moveTo(ax0[i], ay0[i]);
            arcPaths[i].quadTo(ax1[i], ay1[i], ax2[i], ay2[i]);
        }
    }

    private void rebuildShaders(int w, int h) {
        if (w <= 0 || h <= 0) return;
        bgPaint.setShader(new LinearGradient(
                0f, 0f, w, h,
                bgGradientColors,
                new float[]{0f, 0.54f, 1f},
                Shader.TileMode.CLAMP));

        float r1 = Math.max(w, h) * 0.30f;
        glowPrimaryPaint.setShader(new RadialGradient(
                w * 0.84f, h * 0.46f, r1,
                withAlpha(paletteColors[0], 10), withAlpha(paletteColors[0], 0),
                Shader.TileMode.CLAMP));

        float r2 = Math.max(w, h) * 0.25f;
        glowSecondaryPaint.setShader(new RadialGradient(
                w * 0.74f, h * 0.54f, r2,
                withAlpha(paletteColors[1], 8), withAlpha(paletteColors[1], 0),
                Shader.TileMode.CLAMP));

        float r3 = Math.max(w, h) * 0.22f;
        glowTertiaryPaint.setShader(new RadialGradient(
                w * 0.89f, h * 0.58f, r3,
                withAlpha(paletteColors[2], 7), withAlpha(paletteColors[2], 0),
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // 1. Calm porcelain blue-teal base gradient
        canvas.drawRect(0f, 0f, w, h, bgPaint);

        // 2. Restrained translucent glow pools strictly in the right ambient zone
        canvas.drawRect(0f, 0f, w, h, glowPrimaryPaint);
        canvas.drawRect(0f, 0f, w, h, glowSecondaryPaint);
        canvas.drawRect(0f, 0f, w, h, glowTertiaryPaint);

        float alphaScale = compactCornerMode ? 0.50f : 1f;
        float settleBoost = 0.72f + 0.28f * progress;

        // 3. Converging orbital trajectories
        for (int i = 0; i < ARC_COUNT; i++) {
            int arcColor = paletteColors[i % paletteColors.length];
            arcPaint.setColor(arcColor);
            arcPaint.setAlpha(Math.round((30 + i * 5) * alphaScale * settleBoost));
            canvas.drawPath(arcPaths[i], arcPaint);
        }

        // 4. Deterministic constellation nodes gliding along arcs to resting positions
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            int arcIdx = NODE_ARC[i];
            float endT = NODE_T[i];
            float startT = Math.max(0.05f, endT - 0.20f);
            float t = startT + (endT - startT) * progress;
            float omt = 1f - t;

            float x = omt * omt * ax0[arcIdx]
                    + 2f * omt * t * ax1[arcIdx]
                    + t * t * ax2[arcIdx];
            float y = omt * omt * ay0[arcIdx]
                    + 2f * omt * t * ay1[arcIdx]
                    + t * t * ay2[arcIdx]
                    + NODE_OFFSET_DP[i] * density * (1f - 0.35f * progress);

            int c = paletteColors[NODE_ROLE[i]];
            int alpha = Math.round(NODE_ALPHA[i] * alphaScale * (0.45f + 0.55f * progress));
            float radius = NODE_RADIUS_DP[i] * density;

            if (NODE_HALO[i]) {
                haloPaint.setColor(c);
                haloPaint.setAlpha(Math.round(alpha * 0.22f));
                canvas.drawCircle(x, y, radius * 2.2f, haloPaint);
            }
            particlePaint.setColor(c);
            particlePaint.setAlpha(alpha);
            canvas.drawCircle(x, y, radius, particlePaint);
        }
    }

    private static int withAlpha(int rgb, int alpha) {
        return Color.argb(alpha, Color.red(rgb), Color.green(rgb), Color.blue(rgb));
    }
}
