package com.op12.workstation.ui;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ProgressBar;
import java.util.WeakHashMap;

/**
 * Native Android GPU-composited micro-interaction primitives.
 * Grounded in strong ease-out (0.23, 1, 0.32, 1), critically-damped spring release (bounce=0),
 * interruptible cancellation, asymmetric exits, reduced-motion and power-save gating.
 */
public final class Motion {
    private static final Interpolator EASE_OUT = new PathInterpolator(0.23f, 1.0f, 0.32f, 1.0f);
    public static final Interpolator DECEL = EASE_OUT;

    /**
     * Critically damped spring curve (dampingRatio=1.0, bounce=0, zero overshoot):
     * f(t) = (1 - (1 + wt) * exp(-wt)) normalized to [0, 1] with w = 8.0.
     */
    private static final float SPRING_OMEGA = 8.0f;
    private static final float SPRING_NORM = (float) (1.0 - (1.0 + SPRING_OMEGA) * Math.exp(-SPRING_OMEGA));
    private static final Interpolator SPRING_CRIT = t -> {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        double wt = SPRING_OMEGA * t;
        double v = 1.0 - (1.0 + wt) * Math.exp(-wt);
        return (float) Math.min(1.0, v / SPRING_NORM);
    };

    private static final WeakHashMap<ProgressBar, ObjectAnimator> PROGRESS_ANIMS = new WeakHashMap<>();

    private static final long DURATION_PRESS = 110L;
    private static final long DURATION_FAST = 130L;
    private static final long DURATION_EXIT = 150L;
    private static final long DURATION_BASE = 200L;
    private static final long DURATION_SLOW = 230L;

    private Motion() {}

    public static boolean isReducedMotion(Context ctx) {
        if (ctx == null) return true;
        try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            if (scale <= 0f) return true;
        } catch (Exception ignored) {
            // Fall through to power-save check
        }
        try {
            PowerManager pm = ctx.getSystemService(PowerManager.class);
            if (pm != null && pm.isPowerSaveMode()) return true;
        } catch (Exception ignored) {
            // Ignore restricted context lookup
        }
        return false;
    }

    public static void switchTab(View out, View in, boolean forward) {
        if (out == in) return;
        out.animate().cancel();
        in.animate().cancel();
        if (isReducedMotion(in.getContext())) {
            out.setVisibility(View.GONE);
            out.setAlpha(1f);
            out.setTranslationX(0f);
            out.setLayerType(View.LAYER_TYPE_NONE, null);
            in.setVisibility(View.VISIBLE);
            in.setAlpha(1f);
            in.setTranslationX(0f);
            in.setLayerType(View.LAYER_TYPE_NONE, null);
            return;
        }

        float shift = DesignSystem.dp(in.getContext(), DesignSystem.SPACE_4);
        out.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        out.animate()
                .alpha(0f)
                .translationX(forward ? -shift * 0.45f : shift * 0.45f)
                .setDuration(DURATION_FAST)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> {
                    out.setVisibility(View.GONE);
                    out.setAlpha(1f);
                    out.setTranslationX(0f);
                    out.setLayerType(View.LAYER_TYPE_NONE, null);
                }).start();

        in.setVisibility(View.VISIBLE);
        in.setAlpha(0f);
        in.setTranslationX(forward ? shift : -shift);
        in.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        in.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(DURATION_BASE)
                .setInterpolator(SPRING_CRIT)
                .withEndAction(() -> in.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();
    }

    public static void pushDetail(View shell, View detail) {
        shell.animate().cancel();
        detail.animate().cancel();
        if (isReducedMotion(detail.getContext())) {
            shell.setVisibility(View.GONE);
            shell.setAlpha(1f);
            shell.setScaleX(1f);
            shell.setScaleY(1f);
            shell.setLayerType(View.LAYER_TYPE_NONE, null);
            detail.setVisibility(View.VISIBLE);
            detail.setAlpha(1f);
            detail.setTranslationX(0f);
            detail.setLayerType(View.LAYER_TYPE_NONE, null);
            return;
        }

        float shift = DesignSystem.dp(detail.getContext(), DesignSystem.SPACE_8);
        shell.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        shell.animate()
                .alpha(0.25f)
                .scaleX(0.985f)
                .scaleY(0.985f)
                .setDuration(DURATION_EXIT)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> {
                    shell.setVisibility(View.GONE);
                    shell.setAlpha(1f);
                    shell.setScaleX(1f);
                    shell.setScaleY(1f);
                    shell.setLayerType(View.LAYER_TYPE_NONE, null);
                }).start();

        detail.setVisibility(View.VISIBLE);
        detail.setAlpha(0f);
        detail.setTranslationX(shift);
        detail.setScaleX(1f);
        detail.setScaleY(1f);
        detail.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        detail.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(DURATION_SLOW)
                .setInterpolator(SPRING_CRIT)
                .withEndAction(() -> detail.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();
    }

    public static void popDetail(View shell, View detail) {
        shell.animate().cancel();
        detail.animate().cancel();
        if (isReducedMotion(detail.getContext())) {
            detail.setVisibility(View.GONE);
            detail.setAlpha(1f);
            detail.setTranslationX(0f);
            detail.setLayerType(View.LAYER_TYPE_NONE, null);
            shell.setVisibility(View.VISIBLE);
            shell.setAlpha(1f);
            shell.setScaleX(1f);
            shell.setScaleY(1f);
            shell.setLayerType(View.LAYER_TYPE_NONE, null);
            return;
        }

        float shift = DesignSystem.dp(detail.getContext(), DesignSystem.SPACE_8);
        shell.setVisibility(View.VISIBLE);
        shell.setAlpha(0.25f);
        shell.setScaleX(0.985f);
        shell.setScaleY(0.985f);
        shell.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        shell.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(DURATION_BASE)
                .setInterpolator(SPRING_CRIT)
                .withEndAction(() -> shell.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();

        detail.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        detail.animate()
                .alpha(0f)
                .translationX(shift)
                .setDuration(DURATION_EXIT)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> {
                    detail.setVisibility(View.GONE);
                    detail.setAlpha(1f);
                    detail.setTranslationX(0f);
                    detail.setLayerType(View.LAYER_TYPE_NONE, null);
                }).start();
    }

    public static void fadeSwap(View target, Runnable onMid) {
        target.animate().cancel();
        if (isReducedMotion(target.getContext())) {
            onMid.run();
            target.setAlpha(1f);
            return;
        }
        target.animate()
                .alpha(0.65f)
                .setDuration(DURATION_PRESS)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> {
                    onMid.run();
                    target.animate()
                            .alpha(1f)
                            .setDuration(DURATION_FAST)
                            .setInterpolator(EASE_OUT)
                            .start();
                }).start();
    }

    public static void glidePill(View pill, float targetX) {
        pill.animate().cancel();
        if (isReducedMotion(pill.getContext())) {
            pill.setTranslationX(targetX);
            return;
        }
        pill.animate()
                .translationX(targetX)
                .setDuration(DURATION_BASE)
                .setInterpolator(SPRING_CRIT)
                .start();
    }

    public static void showToastPill(View pill) {
        pill.animate().cancel();
        pill.setVisibility(View.VISIBLE);
        if (isReducedMotion(pill.getContext())) {
            pill.setAlpha(1f);
            pill.setScaleX(1f);
            pill.setScaleY(1f);
            pill.setTranslationY(0f);
            return;
        }
        pill.setAlpha(0f);
        pill.setScaleX(0.96f);
        pill.setScaleY(0.96f);
        pill.setTranslationY(DesignSystem.dp(pill.getContext(), DesignSystem.SPACE_2));
        pill.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(DURATION_BASE)
                .setInterpolator(SPRING_CRIT)
                .start();
    }

    public static void hideToastPill(View pill) {
        pill.animate().cancel();
        if (isReducedMotion(pill.getContext())) {
            pill.setVisibility(View.GONE);
            pill.setAlpha(1f);
            pill.setScaleX(1f);
            pill.setScaleY(1f);
            pill.setTranslationY(0f);
            return;
        }
        pill.animate()
                .alpha(0f)
                .scaleX(0.96f)
                .scaleY(0.96f)
                .translationY(DesignSystem.dp(pill.getContext(), DesignSystem.SPACE_2))
                .setDuration(DURATION_EXIT)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> {
                    pill.setVisibility(View.GONE);
                    pill.setAlpha(1f);
                    pill.setScaleX(1f);
                    pill.setScaleY(1f);
                    pill.setTranslationY(0f);
                }).start();
    }

    public static void attachPress(View v) {
        v.setOnTouchListener((view, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (!view.isEnabled()) return false;
                view.animate().cancel();
                if (!isReducedMotion(view.getContext())) {
                    view.animate().scaleX(0.97f).scaleY(0.97f)
                            .setDuration(DURATION_PRESS).setInterpolator(EASE_OUT).start();
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.animate().cancel();
                // Always restore scale even if the view was disabled mid-press.
                if (!isReducedMotion(view.getContext())) {
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(DURATION_FAST).setInterpolator(SPRING_CRIT).start();
                } else {
                    view.setScaleX(1f);
                    view.setScaleY(1f);
                }
            }
            return false;
        });
    }

    public static void animateProgress(ProgressBar bar, int target) {
        int clamped = Math.max(0, Math.min(100, target));
        ObjectAnimator prev = PROGRESS_ANIMS.remove(bar);
        if (prev != null) prev.cancel();
        if (bar.getProgress() == clamped) return;
        if (isReducedMotion(bar.getContext())
                || !bar.isAttachedToWindow()
                || bar.getWindowVisibility() != View.VISIBLE
                || bar.getVisibility() != View.VISIBLE) {
            bar.setProgress(clamped);
            return;
        }
        ObjectAnimator anim = ObjectAnimator.ofInt(bar, "progress", bar.getProgress(), clamped);
        anim.setDuration(DURATION_BASE);
        anim.setInterpolator(EASE_OUT);
        PROGRESS_ANIMS.put(bar, anim);
        anim.start();
    }
}
