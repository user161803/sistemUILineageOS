package com.android.launcher3.views;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import com.android.launcher3.allapps.ActivityAllAppsContainerView;

/** Imitación: lo que hay entre el escritorio y el cajón, y donde se pinta su fondo. */
public class ScrimView extends View {
    public ActivityAllAppsContainerView drawer;
    public float scale = 1f;

    public ScrimView(Context context) {
        super(context);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (drawer != null) drawer.drawOnScrimWithScaleAndBottomOffset(canvas, scale, 0);
    }
}
