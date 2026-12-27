package com.android.systemui.statusbar.phone;

import android.animation.ArgbEvaluator;
import android.graphics.Rect;

import com.android.systemui.plugins.DarkIconDispatcher;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedBridge;

/** Imitación: tiñe todo lo que se le apunte. */
public class DarkIconDispatcherImpl implements DarkIconDispatcher {
    public static final int LIGHT = 0xFFFFFFFF;
    public static final int DARK = 0x99000000;

    public int mLightModeIconColorSingleTone = LIGHT;
    public int mDarkModeIconColorSingleTone = DARK;
    public int mIconTint = LIGHT;
    public float mDarkIntensity;
    public final ArrayList<Rect> mTintAreas = new ArrayList<>();
    public final List<DarkReceiver> mReceivers = new ArrayList<>();

    public void addDarkReceiver(DarkReceiver receiver) {
        XposedBridge.call(DarkIconDispatcherImpl.class, "addDarkReceiver", this, () -> {
            mReceivers.add(receiver);
            receiver.onDarkChanged(mTintAreas, mDarkIntensity, mIconTint);
            return null;
        }, receiver);
    }

    public void applyDarkIntensity(float intensity) {
        XposedBridge.call(DarkIconDispatcherImpl.class, "applyDarkIntensity", this, () -> {
            mDarkIntensity = intensity;
            mIconTint = (int) new ArgbEvaluator().evaluate(intensity,
                    mLightModeIconColorSingleTone, mDarkModeIconColorSingleTone);
            applyIconTint();
            return null;
        }, intensity);
    }

    public void setIconsDarkArea(ArrayList<Rect> areas) {
        XposedBridge.call(DarkIconDispatcherImpl.class, "setIconsDarkArea", this, () -> {
            mTintAreas.clear();
            mTintAreas.addAll(areas);
            applyIconTint();
            return null;
        }, areas);
    }

    private void applyIconTint() {
        for (DarkReceiver receiver : mReceivers) {
            receiver.onDarkChanged(mTintAreas, mDarkIntensity, mIconTint);
        }
    }
}
