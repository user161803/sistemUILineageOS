package com.android.systemui.statusbar.policy;

import android.content.Context;
import android.graphics.Rect;
import android.text.TextUtils;
import android.widget.TextView;

import com.android.systemui.plugins.DarkIconDispatcher;

import java.util.ArrayList;

import de.robv.android.xposed.XposedBridge;

/** Imitación: la hora se la pone la prueba. */
public class Clock extends TextView implements DarkIconDispatcher.DarkReceiver {
    public static CharSequence time = "9:41";
    public boolean mShowSeconds;

    public Clock(Context context) {
        super(context);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateClock(false);
    }

    public void updateClock(boolean always) {
        XposedBridge.call(Clock.class, "updateClock", this, () -> {
            if (always || !TextUtils.equals(time, getText())) setText(time);
            return null;
        }, always);
    }

    @Override
    public void onDarkChanged(ArrayList<Rect> areas, float intensity, int tint) {
        setTextColor(DarkIconDispatcher.getTint(areas, this, tint));
    }
}
