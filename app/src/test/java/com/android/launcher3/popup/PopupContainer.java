package com.android.launcher3.popup;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.shortcuts.DeepShortcutView;
import com.android.launcher3.views.BaseDragLayer;

/** Imitación: el de un icono, un widget o el escritorio. */
public class PopupContainer extends ArrowPopup {
    public static final int GROUP = Color.CYAN;
    public static final int WIDTH = 567;

    private final Rect target;
    /** Lo que el launcher mueve en el icono a la vez que lo cierra. */
    public float iconText;

    public PopupContainer(Context context, Object activityContext, BaseDragLayer layer, Rect target) {
        super(context, activityContext, layer);
        this.target = target;
    }

    @Override
    public void getTargetObjectLocation(Rect rect) {
        rect.set(target);
    }

    public LinearLayout group(boolean across) {
        LinearLayout group = new LinearLayout(getContext());
        group.setTag("popup_container_iterate_children");
        group.setOrientation(across ? HORIZONTAL : VERTICAL);
        GradientDrawable back = new GradientDrawable();
        back.setColor(GROUP);
        group.setBackground(back);
        group.setElevation(5f);
        LayoutParams params = new LayoutParams(across ? LayoutParams.MATCH_PARENT
                : LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        if (getChildCount() > 0) params.topMargin = 5;
        addView(group, params);
        return group;
    }

    public DeepShortcutView option(ViewGroup group, String name, int app) {
        DeepShortcutView option = new DeepShortcutView(getContext(), name, app);
        group.addView(option, new LayoutParams(WIDTH, LayoutParams.WRAP_CONTENT));
        return option;
    }

    /** Con muchas, algunas se quedan en su icono. */
    public ImageView small(ViewGroup group) {
        if (group.getChildCount() > 0) group.addView(new Space(getContext()), new LayoutParams(0, 1, 1f));
        ImageView small = new ImageView(getContext());
        small.setImageTintList(ColorStateList.valueOf(BubbleTextView.STOCK));
        group.addView(small, new LayoutParams(126, 126));
        return small;
    }

    @Override
    public void onCreateCloseAnimation(AnimatorSet set) {
        set.play(ObjectAnimator.ofFloat(this, "iconText", 0f, 1f).setDuration(100));
    }

    public void setIconText(float iconText) {
        this.iconText = iconText;
    }

    public View arrow() {
        return mArrow;
    }
}
