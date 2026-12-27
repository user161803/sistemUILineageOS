package com.android.keyguard;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageButton;

/** Imitación: borrar y aceptar. */
@SuppressLint("AppCompatCustomView")
public class NumPadButton extends ImageButton {
    public NumPadAnimator mAnimator = new NumPadAnimator();

    public NumPadButton(Context context) {
        super(context);
        setBackground(new GradientDrawable());
        GradientDrawable icon = new GradientDrawable();
        icon.setSize(60, 60);
        icon.setColor(Color.WHITE);
        setImageDrawable(icon);
        setPadding(80, 80, 80, 80);
    }

    /** El icono se atenúa con su tinte; sin fondo no hay animación. */
    void setProgress(float progress) {
        if (!(getBackground() instanceof GradientDrawable)) return;
        int alpha = (int) (255f * progress * (isEnabled() ? 1f : 0.38f));
        getDrawable().mutate().setTint(alpha << 24 | NumPadKey.STOCK & 0xFFFFFF);
        getBackground().mutate().setAlpha((int) (255f * progress * (isEnabled() ? 1f : 0.18f)));
    }
}
