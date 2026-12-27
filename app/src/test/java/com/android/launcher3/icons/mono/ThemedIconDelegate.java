package com.android.launcher3.icons.mono;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;

import com.android.launcher3.icons.FastBitmapDrawable;
import com.android.launcher3.icons.FastBitmapDrawableDelegate;

import de.robv.android.xposed.XposedBridge;

/** Imitación: un icono temático, de dos colores. */
public final class ThemedIconDelegate implements FastBitmapDrawableDelegate {
    public static final int BACK = 0xFF223344;
    public static final int FRONT = 0xFFCCDDEE;
    public static final Companion Companion = new Companion();

    public final int colorFg;
    private final Paint front = new Paint();

    ThemedIconDelegate(ThemedIconInfo info, Paint paint) {
        colorFg = info.colorFg;
        front.setColor(colorFg);
        paint.setColor(info.colorBg);
    }

    /** Como los crea el launcher. */
    public static FastBitmapDrawable icon(Context context) {
        ColorList colors = Companion.getColors(context);
        return new FastBitmapDrawable(
                new ThemedIconInfo(colors.iconBackgroundColor, colors.iconForegroundColor));
    }

    @Override
    public void drawContent(Canvas canvas, Rect rect, Paint paint) {
        canvas.drawRect(rect, paint);
        canvas.drawCircle(rect.exactCenterX(), rect.exactCenterY(), rect.width() / 4f, front);
    }

    @Override
    public void updateFilter(ColorFilter filter) {
        front.setColor(colorFg);
    }

    public static final class Companion {
        public ColorList getColors(Context context) {
            return (ColorList) XposedBridge.call(Companion.class, "getColors", this,
                    () -> new ColorList(BACK, FRONT, BACK, BACK, FRONT), context);
        }
    }
}
