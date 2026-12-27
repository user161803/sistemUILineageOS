package com.android.quickstep.views;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.android.quickstep.util.TaskCornerRadius;

import de.robv.android.xposed.XposedBridge;

/** Imitación: el menú de una app en recientes, que se destapa debajo de su nombre. */
public class TaskMenuView extends LinearLayout {
    public static final int STOCK = Color.CYAN;
    public static final int ROW = Color.MAGENTA;
    public static final int TEXT = Color.YELLOW;

    private final TaskView task;
    private final LinearLayout options;
    private AnimatorSet openCloseAnimator;
    private ValueAnimator revealAnimator;
    private float menuTranslationYBeforeOpen;
    public boolean mIsOpen;

    public TaskMenuView(Context context, TaskView task) {
        super(context);
        this.task = task;
        setOrientation(VERTICAL);
        setVisibility(INVISIBLE);
        setClipToOutline(true);
        ScrollView scroll = new ScrollView(context);
        options = new LinearLayout(context);
        options.setOrientation(VERTICAL);
        scroll.addView(options);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout getOptionLayout() {
        return options;
    }

    private IconAppChipView getIconView() {
        return task.chips.get(0);
    }

    public LinearLayout option(String name) {
        LinearLayout option = new LinearLayout(getContext());
        option.setGravity(Gravity.CENTER_VERTICAL);
        option.setBackground(new ColorDrawable(ROW));
        View icon = new View(getContext());
        icon.setBackground(new ColorDrawable(Color.WHITE));
        icon.setBackgroundTintList(ColorStateList.valueOf(TEXT));
        LayoutParams at = new LayoutParams(52, 52);
        at.leftMargin = 42;
        option.addView(icon, at);
        TextView text = new TextView(getContext());
        text.setText(name);
        text.setTextColor(TEXT);
        LayoutParams beside = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        beside.leftMargin = 31;
        option.addView(text, beside);
        options.addView(option, new LayoutParams(LayoutParams.MATCH_PARENT, 126));
        return option;
    }

    public void show(ViewGroup layer) {
        layer.addView(this, new FrameLayout.LayoutParams(IconAppChipView.WIDE,
                LayoutParams.WRAP_CONTENT));
        options.setBackground(new ColorDrawable(STOCK));
        setBackground(new ColorDrawable(STOCK));
        setElevation(10f);
        setPivotX(0f);
        setPivotY(0f);
        setTranslationX(task.getLeft() + task.getTranslationX() + 10);
        setTranslationY(task.getTop() + 10 + IconAppChipView.HIGH + 5);
        post(() -> {
            menuTranslationYBeforeOpen = getTranslationY();
            animateOpenOrClosed(false, true);
            mIsOpen = true;
        });
    }

    public void close() {
        animateOpenOrClosed(true, true);
    }

    @Override
    public ViewOutlineProvider getOutlineProvider() {
        return new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        TaskCornerRadius.get(view.getContext()));
            }
        };
    }

    private void animateOpenOrClosed(boolean closing, boolean animated) {
        XposedBridge.call(TaskMenuView.class, "animateOpenOrClosed", this, () -> {
            run(closing, animated);
            return null;
        }, closing, animated);
    }

    private void run(boolean closing, boolean animated) {
        if (!getIconView().isAttachedToWindow()) return;
        if (openCloseAnimator != null && openCloseAnimator.isRunning()) openCloseAnimator.cancel();
        revealAnimator = reveal(closing);
        revealAnimator.setInterpolator(IconAppChipView.EMPHASIZED);
        revealAnimator.addUpdateListener(moving -> {
            float part = moving.getAnimatedFraction();
            task.menuOpen = closing ? 1f - part : part;
        });
        AnimatorSet all = new AnimatorSet();
        all.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationStart(Animator animator) {
                setVisibility(VISIBLE);
            }

            @Override
            public void onAnimationCancel(Animator animator) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animator) {
                if (closing && !cancelled) closeComplete();
            }
        });
        AnimatorSet.Builder with = all.play(revealAnimator);
        if (!closing) {
            setAlpha(0f);
            options.setPivotX(0f);
            options.setPivotY(0f);
            options.setScaleX(0.8f);
            options.setScaleY(0.8f);
            options.setAlpha(0f);
        }
        with.with(ObjectAnimator.ofFloat(this, View.TRANSLATION_Y,
                closing ? menuTranslationYBeforeOpen : menuTranslationYBeforeOpen + 8));
        with.with(ObjectAnimator.ofFloat(options, View.SCALE_X, closing ? 0.8f : 1f));
        with.with(ObjectAnimator.ofFloat(options, View.SCALE_Y, closing ? 0.8f : 1f));
        with.with(ObjectAnimator.ofFloat(options, View.ALPHA, closing ? 0f : 1f));
        with.with(ObjectAnimator.ofFloat(this, View.ALPHA, closing ? 0f : 1f));
        with.with(getIconView().revealAnim(!closing));
        all.setDuration(!animated ? 0 : closing ? 333 : 417);
        all.start();
        openCloseAnimator = all;
    }

    private ValueAnimator reveal(boolean closing) {
        RectF now = new RectF(0f, 0f, IconAppChipView.NARROW, getHeight() * 0.8f);
        ValueAnimator reveal = ValueAnimator.ofFloat(closing ? 1f : 0f, closing ? 0f : 1f);
        reveal.addListener(new AnimatorListenerAdapter() {
            private boolean clipped;
            private ViewOutlineProvider old;

            @Override
            public void onAnimationStart(Animator animator) {
                clipped = getClipToOutline();
                old = getOutlineProvider();
                setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        Rect rect = new Rect();
                        now.round(rect);
                        outline.setRoundRect(rect, 40f);
                    }
                });
                setClipToOutline(true);
            }

            @Override
            public void onAnimationEnd(Animator animator) {
                setOutlineProvider(old);
                setClipToOutline(clipped);
            }
        });
        reveal.addUpdateListener(moving -> {
            float part = (float) moving.getAnimatedValue();
            now.right = IconAppChipView.NARROW + (getWidth() - IconAppChipView.NARROW) * part;
            now.bottom = getHeight() * (0.8f + 0.2f * part);
            invalidateOutline();
        });
        return reveal;
    }

    public void closeComplete() {
        mIsOpen = false;
        ((ViewGroup) getParent()).removeView(this);
        revealAnimator = null;
    }
}
