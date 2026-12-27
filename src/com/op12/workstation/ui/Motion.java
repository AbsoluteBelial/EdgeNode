package com.op12.workstation.ui;

import android.animation.ObjectAnimator;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ProgressBar;

public final class Motion {
    public static final Interpolator EMPHASIZED = new PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f);
    public static final Interpolator STANDARD = new PathInterpolator(0.0f, 0.0f, 0.2f, 1.0f);

    private Motion() {}

    public static void switchTab(View out, View in, boolean forward) {
        if (out == in) return;
        float shift = DesignSystem.dp(in.getContext(), 24);
        out.animate().cancel();
        in.animate().cancel();

        out.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        out.animate()
                .alpha(0f)
                .translationX(forward ? -shift * 0.5f : shift * 0.5f)
                .setDuration(130L)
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
                .setDuration(220L)
                .setInterpolator(EMPHASIZED)
                .withEndAction(() -> in.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();
    }

    public static void pushDetail(View shell, View detail) {
        float shift = DesignSystem.dp(detail.getContext(), 32);
        shell.animate().cancel();
        detail.animate().cancel();

        shell.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        shell.animate()
                .alpha(0.25f)
                .scaleX(0.975f)
                .scaleY(0.975f)
                .setDuration(190L)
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
        detail.setScaleX(0.985f);
        detail.setScaleY(0.985f);
        detail.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        detail.animate()
                .alpha(1f)
                .translationX(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240L)
                .setInterpolator(EMPHASIZED)
                .withEndAction(() -> detail.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();
    }

    public static void popDetail(View shell, View detail) {
        float shift = DesignSystem.dp(detail.getContext(), 28);
        shell.animate().cancel();
        detail.animate().cancel();

        shell.setVisibility(View.VISIBLE);
        shell.setAlpha(0.25f);
        shell.setScaleX(0.975f);
        shell.setScaleY(0.975f);
        shell.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        shell.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220L)
                .setInterpolator(EMPHASIZED)
                .withEndAction(() -> shell.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();

        detail.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        detail.animate()
                .alpha(0f)
                .translationX(shift)
                .scaleX(0.985f)
                .scaleY(0.985f)
                .setDuration(170L)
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
        target.animate()
                .alpha(0.6f)
                .setDuration(85L)
                .setInterpolator(STANDARD)
                .withEndAction(() -> {
                    onMid.run();
                    target.animate()
                            .alpha(1f)
                            .setDuration(150L)
                            .setInterpolator(EMPHASIZED)
                            .start();
                }).start();
    }

    public static void glidePill(View pill, float targetX) {
        pill.animate().cancel();
        pill.animate()
                .translationX(targetX)
                .setDuration(220L)
                .setInterpolator(EMPHASIZED)
                .start();
    }

    public static void attachPress(View v) {
        v.setOnTouchListener((view, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                view.animate().scaleX(0.965f).scaleY(0.965f).setDuration(75L).setInterpolator(STANDARD).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(140L).setInterpolator(EMPHASIZED).start();
            }
            return false;
        });
    }

    public static void animateProgress(ProgressBar bar, int target) {
        int clamped = Math.max(0, Math.min(100, target));
        if (bar.getProgress() == clamped) return;
        ObjectAnimator anim = ObjectAnimator.ofInt(bar, "progress", bar.getProgress(), clamped);
        anim.setDuration(240L);
        anim.setInterpolator(STANDARD);
        anim.start();
    }
}
