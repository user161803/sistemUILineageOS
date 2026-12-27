package com.android.launcher3.icons;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;

/** Imitación: el del reloj, que da la hora. */
public final class ClockDrawableWrapper {
    public static final class ClockAnimationInfo implements FastBitmapDrawableDelegate.DelegateFactory {
        public final int themeFgColor;
        public final Shader shader;

        public ClockAnimationInfo(int front, Shader shader) {
            themeFgColor = front;
            this.shader = shader;
        }

        @Override
        public FastBitmapDrawableDelegate newDelegate(Paint paint) {
            return new ClockDrawableDelegate(this);
        }
    }

    public static final class ClockDrawableDelegate implements FastBitmapDrawableDelegate {
        public final ClockAnimationInfo animInfo;
        public final int themedFgColor;
        public int painted;

        ClockDrawableDelegate(ClockAnimationInfo info) {
            animInfo = info;
            themedFgColor = painted = info.themeFgColor;
        }

        @Override
        public void drawContent(Canvas canvas, Rect rect, Paint paint) {}

        @Override
        public void updateFilter(ColorFilter filter) {
            painted = themedFgColor;
        }
    }
}
