package com.android.launcher3.popup;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.android.launcher3.views.BaseDragLayer;

import de.robv.android.xposed.XposedBridge;

/** Imitación: un menú con su flecha, colocado encima o debajo de algo. */
public abstract class ArrowPopup extends LinearLayout {
    public static final int ARROW = Color.YELLOW;

    public final View mArrow;
    public final Object mActivityContext;
    public AnimatorSet mOpenCloseAnimator;
    public boolean mDeferContainerRemoval;
    public boolean mIsOpen;
    public boolean mIsAboveIcon;
    public int stockAnimations;
    private final BaseDragLayer layer;

    protected ArrowPopup(Context context, Object activityContext, BaseDragLayer layer) {
        super(context);
        this.layer = layer;
        mActivityContext = activityContext;
        mArrow = new View(context);
        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);
    }

    public abstract void getTargetObjectLocation(Rect rect);

    public boolean isShortcutContainer(View view) {
        return "popup_container_iterate_children".equals(view.getTag());
    }

    public void show() {
        setVisibility(INVISIBLE);
        mIsOpen = true;
        Rect at = new Rect();
        getTargetObjectLocation(at);
        measure(0, 0);
        mIsAboveIcon = at.top - getMeasuredHeight() - 40 > 0;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        if (mIsAboveIcon) {
            params.gravity = Gravity.BOTTOM;
            params.bottomMargin = layer.getHeight() - at.top + 36;
        } else {
            params.topMargin = at.bottom + 36;
        }
        layer.addView(this, params);
        setX(at.left);
        layer.addView(mArrow, new FrameLayout.LayoutParams(32, 26));
        mArrow.setX(at.centerX() - 16);
        mArrow.setY(mIsAboveIcon ? at.top - 36 : at.bottom + 10);
        mArrow.setBackground(new ColorDrawable(ARROW));
        setElevation(5f);
        mArrow.setElevation(5f);
        animateOpen();
    }

    public void animateOpen() {
        setVisibility(VISIBLE);
        mOpenCloseAnimator = getOpenCloseAnimator(true, 200, 0, 83, 0, 83, null);
        mOpenCloseAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animator) {
                setAlpha(1f);
                mOpenCloseAnimator = null;
            }
        });
        mOpenCloseAnimator.start();
    }

    public void animateClose() {
        if (!mIsOpen) return;
        if (mOpenCloseAnimator != null) mOpenCloseAnimator.cancel();
        mIsOpen = false;
        mOpenCloseAnimator = getOpenCloseAnimator(false, 233, 150, 83, 150, 83, null);
        onCreateCloseAnimation(mOpenCloseAnimator);
        mOpenCloseAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animator) {
                mOpenCloseAnimator = null;
                if (mDeferContainerRemoval) setVisibility(INVISIBLE);
                else closeComplete();
            }
        });
        mOpenCloseAnimator.start();
    }

    public void onCreateCloseAnimation(AnimatorSet set) {}

    public AnimatorSet getOpenCloseAnimator(boolean opening, int scale, int fadeDelay, int fade,
            int childDelay, int childFade, Interpolator interpolator) {
        return (AnimatorSet) XposedBridge.call(ArrowPopup.class, "getOpenCloseAnimator", this, () -> {
            stockAnimations++;
            AnimatorSet set = new AnimatorSet();
            set.play(ObjectAnimator.ofFloat(this, View.ALPHA, opening ? 0f : 1f, opening ? 1f : 0f)
                    .setDuration(scale));
            return set;
        }, opening, scale, fadeDelay, fade, childDelay, childFade, interpolator);
    }

    public void closeComplete() {
        if (mOpenCloseAnimator != null) mOpenCloseAnimator.cancel();
        mOpenCloseAnimator = null;
        mIsOpen = false;
        layer.removeView(this);
        layer.removeView(mArrow);
    }
}
