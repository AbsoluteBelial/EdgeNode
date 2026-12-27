package com.op12.workstation.ui;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ProgressBar;

public final class Motion {
    public static final Interpolator EMPHASIZED = new PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f);
    public static final Interpolator STANDARD = new PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f);

    public static final long DURATION_FAST = 120L;
    public static final long DURATION_BASE = 200L;
    public static final long DURATION_SLOW = 280L;

    private Motion() {}

    public static boolean isReducedMotion(Context ctx) {
        try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale == 0f;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static void switchTab(View out, View in, boolean forward) {
        if (out == in) return;
        out.animate().cancel();
        in.animate().cancel();
        if (isReducedMotion(in.getContext())) {
            out.setVisibility(View.GONE);
            out.setAlpha(1f);
            out.setTranslationX(0f);
            in.setVisibility(View.VISIBLE);
            in.setAlpha(1f);
            in.setTranslationX(0f);
            return;
        }

        float shift = DesignSystem.dp(in.getContext(), DesignSystem.SPACE_6);
        out.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        out.animate()
                .alpha(0f)
                .translationX(forward ? -shift * 0.5f : shift * 0.5f)
                .setDuration(DURATION_FAST)
                .setInterpolator(STANDARD)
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
                .setInterpolator(EMPHASIZED)
                .withEndAction(() -> in.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();
    }

    public static void pushDetail(View shell, View detail) {
        shell.animate().cancel();
        detail.animate().cancel();
        if (isReducedMotion(detail.getContext())) {
            shell.setVisibility(View.GONE);
            detail.setVisibility(View.VISIBLE);
            detail.setAlpha(1f);
            detail.setTranslationX(0f);
            return;
        }

        float shift = DesignSystem.dp(detail.getContext(), DesignSystem.SPACE_8);
        shell.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        shell.animate()
                .alpha(0.25f)
                .scaleX(0.98f)
                .scaleY(0.98f)
                .setDuration(DURATION_BASE)
                .setInterpolator(STANDARD)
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
        detail.setScaleX(0.99f);
        detail.setScaleY(0.99f);
        detail.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        detail.animate()
                .alpha(1f)
                .translationX(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(DURATION_SLOW)
                .setInterpolator(EMPHASIZED)
                .withEndAction(() -> detail.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();
    }

    public static void popDetail(View shell, View detail) {
        shell.animate().cancel();
        detail.animate().cancel();
        if (isReducedMotion(detail.getContext())) {
            detail.setVisibility(View.GONE);
            shell.setVisibility(View.VISIBLE);
            shell.setAlpha(1f);
            return;
        }

        float shift = DesignSystem.dp(detail.getContext(), DesignSystem.SPACE_8);
        shell.setVisibility(View.VISIBLE);
        shell.setAlpha(0.25f);
        shell.setScaleX(0.98f);
        shell.setScaleY(0.98f);
        shell.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        shell.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(DURATION_BASE)
                .setInterpolator(EMPHASIZED)
                .withEndAction(() -> shell.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();

        detail.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        detail.animate()
                .alpha(0f)
                .translationX(shift)
                .scaleX(0.99f)
                .scaleY(0.99f)
                .setDuration(DURATION_BASE)
                .setInterpolator(STANDARD)
                .withEndAction(() -> {
                    detail.setVisibility(View.GONE);
                    detail.setAlpha(1f);
                    detail.setTranslationX(0f);
                    detail.setScaleX(1f);
                    detail.setScaleY(1f);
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
                .alpha(0.6f)
                .setDuration(DURATION_FAST)
                .setInterpolator(STANDARD)
                .withEndAction(() -> {
                    onMid.run();
                    target.animate()
                            .alpha(1f)
                            .setDuration(DURATION_FAST)
                            .setInterpolator(EMPHASIZED)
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
                .setInterpolator(EMPHASIZED)
                .start();
    }

    public static void attachPress(View v) {
        v.setOnTouchListener((view, ev) -> {
            if (!view.isEnabled()) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (!isReducedMotion(view.getContext())) {
                    view.animate().scaleX(0.97f).scaleY(0.97f)
                            .setDuration(DURATION_FAST).setInterpolator(STANDARD).start();
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (!isReducedMotion(view.getContext())) {
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(DURATION_FAST).setInterpolator(EMPHASIZED).start();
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
        if (bar.getProgress() == clamped) return;
        if (isReducedMotion(bar.getContext())) {
            bar.setProgress(clamped);
            return;
        }
        ObjectAnimator anim = ObjectAnimator.ofInt(bar, "progress", bar.getProgress(), clamped);
        anim.setDuration(DURATION_BASE);
        anim.setInterpolator(STANDARD);
        anim.start();
    }
}
