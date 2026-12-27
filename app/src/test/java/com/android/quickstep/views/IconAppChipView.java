package com.android.quickstep.views;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.RectEvaluator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

/** Imitación: el icono y el nombre de una app encima de su tarjeta. Al abrir su menú se ensancha. */
public final class IconAppChipView extends FrameLayout {
    public static final int STOCK = 0xFF37393E;
    public static final int TEXT = Color.YELLOW;
    static final TimeInterpolator EMPHASIZED = new PathInterpolator(0.2f, 0f, 0f, 1f);
    static final int NARROW = 410;
    static final int WIDE = 567;
    static final int LOW = 95;
    static final int HIGH = 137;
    static final int MARGIN = 21;

    private final Rect backgroundRelativeLtrLocation = new Rect();
    private final RectEvaluator evaluator = new RectEvaluator(backgroundRelativeLtrLocation);
    private AnimatorSet animator;
    public final TextView appTitle;
    public final ImageView iconArrowView;
    public final IconView iconView;

    IconAppChipView(Context context) {
        super(context);
        setBackground(new ColorDrawable(STOCK));
        setElevation(10f);
        setClipToOutline(true);
        iconView = new IconView(context);
        addView(iconView, at(37, 63));
        appTitle = new TextView(context);
        appTitle.setSingleLine();
        appTitle.setGravity(Gravity.CENTER_VERTICAL);
        appTitle.setTextColor(TEXT);
        addView(appTitle, at(121, 200));
        iconArrowView = new ImageView(context);
        iconArrowView.setBackground(new ColorDrawable(Color.MAGENTA));
        iconArrowView.setImageTintList(ColorStateList.valueOf(TEXT));
        addView(iconArrowView, at(347, 63));
        setIconOrientation();
    }

    private static LayoutParams at(int left, int width) {
        LayoutParams at = new LayoutParams(width, 63, Gravity.CENTER_VERTICAL | Gravity.LEFT);
        at.leftMargin = left;
        return at;
    }

    public void setIconOrientation() {
        backgroundRelativeLtrLocation.set(narrow());
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(backgroundRelativeLtrLocation, 73.5f);
            }
        });
    }

    private static Rect narrow() {
        Rect rect = new Rect(0, 0, NARROW, LOW);
        rect.offset(MARGIN, MARGIN);
        return rect;
    }

    public Rect location() {
        return new Rect(backgroundRelativeLtrLocation);
    }

    public Drawable getDrawable() {
        return iconView.getDrawable();
    }

    AnimatorSet revealAnim(boolean opening) {
        if (animator != null && animator.isStarted()) animator.cancel();
        Rect from = new Rect(backgroundRelativeLtrLocation);
        animator = new AnimatorSet();
        ValueAnimator shape = ValueAnimator.ofObject(evaluator, from,
                opening ? new Rect(0, 0, WIDE, HIGH) : narrow());
        shape.addUpdateListener(moving -> invalidateOutline());
        ObjectAnimator size = ObjectAnimator.ofFloat(iconView, SCALE_X, opening ? 1.33f : 1f);
        ObjectAnimator arrow = ObjectAnimator.ofFloat(iconArrowView, SCALE_Y, opening ? -1f : 1f);
        if (opening) animator.playTogether(shape, size, arrow);
        else animator.playTogether(new Reveal(), shape, size, arrow);
        animator.setInterpolator(EMPHASIZED);
        return animator;
    }

    /** Como el que recorta el nombre, que lo mueve otro hilo: en marcha no se deja tocar. */
    private static final class Reveal extends Animator {
        private boolean started;
        private long duration = 300;

        @Override
        public long getStartDelay() {
            return 0;
        }

        @Override
        public void setStartDelay(long startDelay) {}

        @Override
        public Animator setDuration(long duration) {
            this.duration = duration;
            return this;
        }

        @Override
        public long getDuration() {
            return duration;
        }

        @Override
        public void setInterpolator(TimeInterpolator value) {
            if (started) throw new IllegalStateException("Animator has already started");
        }

        @Override
        public void start() {
            started = true;
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                for (AnimatorListener listener : List.copyOf(getListeners())) listener.onAnimationEnd(this);
            }, duration);
        }

        @Override
        public boolean isRunning() {
            return false;
        }
    }
}
