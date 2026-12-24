package com.android.systemui.biometrics;

import android.animation.Animator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Point;
import android.view.View;

import de.robv.android.xposed.XposedBridge;

public class AuthRippleView extends View {
    public boolean drawRipple;
    public boolean drawDwell;
    public int stockDwells;
    public Point origin = new Point(200, 600);
    public Animator unlockedRippleAnimator;
    public int lockScreenColorVal = 0xFF00FF00;
    public int stockRipples;

    public AuthRippleView(Context context) {
        super(context);
    }

    @Override
    public void onDraw(Canvas canvas) {
        XposedBridge.call(AuthRippleView.class, "onDraw", this, () -> {
            if (drawRipple) stockRipples++;
            if (drawDwell) stockDwells++;
            return null;
        }, canvas);
    }
}
