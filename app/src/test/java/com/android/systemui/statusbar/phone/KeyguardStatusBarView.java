package com.android.systemui.statusbar.phone;

import android.content.Context;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.android.systemui.statusbar.phone.ui.TintedIconManager;

import de.robv.android.xposed.XposedBridge;

/** Imitación. */
public class KeyguardStatusBarView extends FrameLayout {
    public final TextView mCarrierLabel;
    /** Con un fondo de pantalla oscuro; con uno claro, los iconos son oscuros. */
    public boolean overDark = true;

    public KeyguardStatusBarView(Context context) {
        super(context);
        mCarrierLabel = new TextView(context);
        addView(mCarrierLabel);
    }

    public void onThemeChanged(TintedIconManager icons) {
        XposedBridge.call(KeyguardStatusBarView.class, "onThemeChanged", this, () -> {
            int color = overDark ? 0xFFFFFFFF : 0x99000000;
            mCarrierLabel.setTextColor(color);
            if (icons != null) icons.setTint(color, overDark ? 0xFF000000 : 0xFFFFFFFF);
            return null;
        }, icons);
    }
}
