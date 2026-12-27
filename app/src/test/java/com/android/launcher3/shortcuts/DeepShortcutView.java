package com.android.launcher3.shortcuts;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.android.launcher3.BubbleTextView;

/** Imitación: una opción del menú, con su icono, su nombre y, a veces, lo que la añade al escritorio. */
public class DeepShortcutView extends FrameLayout {
    public static final int STOCK = Color.MAGENTA;

    public final BubbleTextView mBubbleText;
    public final View mIconView;
    public final ImageView mAddButton;

    /** @param app el color de su icono si es de una app, o 0 si es de las del sistema */
    public DeepShortcutView(Context context, String name, int app) {
        super(context);
        GradientDrawable back = new GradientDrawable();
        back.setColor(STOCK);
        setBackground(back);
        setElevation(5f);
        mBubbleText = new BubbleTextView(context);
        mBubbleText.setText(name);
        mBubbleText.setGravity(Gravity.CENTER_VERTICAL);
        mBubbleText.setPadding(142, 0, 20, 0);
        addView(mBubbleText, new LayoutParams(LayoutParams.MATCH_PARENT, 137));
        mIconView = new View(context);
        mIconView.setBackground(new ColorDrawable(app != 0 ? app : Color.WHITE));
        if (app == 0) mIconView.setBackgroundTintList(ColorStateList.valueOf(BubbleTextView.STOCK));
        LayoutParams at = new LayoutParams(52, 52, Gravity.CENTER_VERTICAL);
        at.leftMargin = 45;
        addView(mIconView, at);
        mAddButton = new ImageView(context);
        mAddButton.setVisibility(app == 0 ? GONE : VISIBLE);
        addView(mAddButton, new LayoutParams(126, 126, Gravity.END | Gravity.CENTER_VERTICAL));
    }
}
