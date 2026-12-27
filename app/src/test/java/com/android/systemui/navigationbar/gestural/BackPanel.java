package com.android.systemui.navigationbar.gestural;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import de.robv.android.xposed.XposedBridge;

/** Imitación: la flecha de volver, con los valores que Android mueve con sus muelles. */
public class BackPanel extends View {
    public final class AnimatedFloat {
        public float pos;
        public float restingPosition;

        AnimatedFloat(float value) {
            pos = restingPosition = value;
        }
    }

    public boolean isLeftPanel = true;
    public boolean arrowsPointLeft;
    public boolean triggerLongSwipe;
    public AnimatedFloat horizontalTranslation = new AnimatedFloat(0f);
    public AnimatedFloat verticalTranslation = new AnimatedFloat(0f);
    public AnimatedFloat scale = new AnimatedFloat(1f);
    public AnimatedFloat scalePivotX = new AnimatedFloat(0f);
    public AnimatedFloat backgroundWidth = new AnimatedFloat(0f);
    public AnimatedFloat backgroundAlpha = new AnimatedFloat(1f);
    public AnimatedFloat backgroundEdgeCornerRadius = new AnimatedFloat(0f);
    public AnimatedFloat arrowLength = new AnimatedFloat(0f);
    public AnimatedFloat arrowHeight = new AnimatedFloat(0f);
    public AnimatedFloat arrowAlpha = new AnimatedFloat(1f);
    /** Cuántas veces ha dibujado, se vea o no: ahí mide cuánto tarda. */
    public int drawn;

    public BackPanel(Context context) {
        super(context);
    }

    @Override
    public void onDraw(Canvas canvas) {
        // El gancho puede cambiar dónde se dibuja.
        Object[] args = {canvas};
        XposedBridge.call(BackPanel.class, "onDraw", this, () -> {
            drawn++;
            Paint paint = new Paint();
            paint.setColor(Color.GREEN);
            ((Canvas) args[0]).drawRect(0f, 0f, 20f, 20f, paint);
            return null;
        }, args);
    }
}
