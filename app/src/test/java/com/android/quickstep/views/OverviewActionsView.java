package com.android.quickstep.views;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Imitación: los botones de debajo de las tarjetas. */
public class OverviewActionsView extends FrameLayout {
    public static final int STOCK = Color.CYAN;
    public static final int TEXT = Color.YELLOW;

    public final LinearLayout mActionButtons;
    public final Button mScreenshot;
    public final Button mSplitButton;
    public final Button mSaveAppPairButton;

    public OverviewActionsView(Context context) {
        super(context);
        mActionButtons = new LinearLayout(context);
        mScreenshot = button("Screenshot");
        mActionButtons.addView(mScreenshot);
        mSplitButton = button("Split");
        mSplitButton.setVisibility(View.GONE);
        mActionButtons.addView(mSplitButton);
        LayoutParams at = new LayoutParams(LayoutParams.WRAP_CONTENT, 126,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = 180;
        addView(mActionButtons, at);
        mSaveAppPairButton = button("Save app pair");
        mSaveAppPairButton.setVisibility(View.GONE);
        addView(mSaveAppPairButton);
    }

    public Button button(String name) {
        Button button = new Button(getContext());
        button.setText(name);
        button.setTextColor(TEXT);
        GradientDrawable back = new GradientDrawable();
        back.setColor(STOCK);
        button.setBackground(back);
        button.setStateListAnimator(null);
        ColorDrawable icon = new ColorDrawable(Color.WHITE);
        icon.setBounds(0, 0, 40, 40);
        button.setCompoundDrawablesRelative(icon, null, null, null);
        button.setCompoundDrawableTintList(ColorStateList.valueOf(TEXT));
        return button;
    }
}
