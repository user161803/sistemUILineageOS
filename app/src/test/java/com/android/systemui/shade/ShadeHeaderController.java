package com.android.systemui.shade;

import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.TextView;

import de.robv.android.xposed.XposedBridge;

/** Imitación: la cabecera del panel. */
public class ShadeHeaderController {
    public final ViewGroup mView;
    private final TextView clock;
    private final ViewGroup icons;
    private final ViewGroup battery;

    public ShadeHeaderController(ViewGroup view, TextView clock, ViewGroup icons, ViewGroup battery) {
        mView = view;
        this.clock = clock;
        this.icons = icons;
        this.battery = battery;
    }

    public void onInit() {
        XposedBridge.call(ShadeHeaderController.class, "onInit", this, () -> {
            icons.addView(battery);
            return null;
        });
    }

    /** Lo que hace al cambiar de tema. */
    public static void access$updateColors(ShadeHeaderController self) {
        XposedBridge.call(ShadeHeaderController.class, "access$updateColors", null, () -> {
            self.clock.setTypeface(Typeface.SERIF);
            self.clock.setTextColor(0xFF111111);
            return null;
        }, self);
    }
}
