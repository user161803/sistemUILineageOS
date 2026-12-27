package com.android.systemui.statusbar.phone;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import java.util.HashSet;
import java.util.Set;

import de.robv.android.xposed.XposedBridge;

/** Imitación: cada icono lleva su nombre de etiqueta, y los de la lista no ocupan sitio. */
public class StatusIconContainer extends LinearLayout {
    public static final int ICON = 40;

    public final Set<String> mIgnoredSlots = new HashSet<>();
    public final Set<String> placed = new HashSet<>();

    public StatusIconContainer(Context context) {
        super(context);
    }

    @Override
    protected void onMeasure(int width, int height) {
        XposedBridge.call(StatusIconContainer.class, "onMeasure", this, () -> {
            int shown = 0;
            for (int i = 0; i < getChildCount(); i++) {
                if (!mIgnoredSlots.contains((String) getChildAt(i).getTag())) shown++;
            }
            setMeasuredDimension(shown * ICON, ICON);
            return null;
        }, width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        XposedBridge.call(StatusIconContainer.class, "onLayout", this, () -> {
            placed.clear();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.layout(0, 0, ICON, ICON);
                if (!mIgnoredSlots.contains((String) child.getTag())) {
                    placed.add((String) child.getTag());
                }
            }
            return null;
        }, changed, l, t, r, b);
    }
}
