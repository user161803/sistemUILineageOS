package com.android.systemui.keyguard.ui.view;

import android.R.attr;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.StateSet;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import de.robv.android.xposed.XposedBridge;

/** Imitación: las mismas capas y los mismos estados; los dibujos, un color para cada uno. */
public final class DeviceEntryIconView extends FrameLayout {
    public enum IconType { LOCK, UNLOCK, FINGERPRINT, NONE }

    public final ImageView bgView;
    public final ImageView iconView;
    public final View touchHandlingView;

    public DeviceEntryIconView(Context context, Object touchHandlingViewLogger) {
        super(context, null, 0);
        touchHandlingView = new View(context);
        iconView = new ImageView(context, null);
        bgView = new ImageView(context, null);
        XposedBridge.call(DeviceEntryIconView.class, "<init>", this, () -> {
            StateListDrawable icons = new StateListDrawable();
            icons.addState(getIconState(IconType.LOCK, false), new ColorDrawable(Color.RED));
            icons.addState(getIconState(IconType.UNLOCK, false), new ColorDrawable(Color.GREEN));
            icons.addState(getIconState(IconType.FINGERPRINT, false), new ColorDrawable(Color.WHITE));
            icons.addState(getIconState(IconType.LOCK, true), new ColorDrawable(Color.RED));
            icons.addState(getIconState(IconType.UNLOCK, true), new ColorDrawable(Color.GREEN));
            icons.addState(getIconState(IconType.FINGERPRINT, true), new ColorDrawable(Color.GRAY));
            icons.addState(StateSet.WILD_CARD, new ColorDrawable(Color.TRANSPARENT));
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(0xFF1E1F25);
            bgView.setImageDrawable(circle);
            addView(bgView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            bgView.setAlpha(0f);
            iconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iconView.setImageDrawable(icons);
            addView(iconView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            addView(touchHandlingView,
                    new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            return null;
        }, context, touchHandlingViewLogger);
    }

    public static int[] getIconState(IconType type, boolean aod) {
        int state = switch (type) {
            case LOCK -> attr.state_first;
            case UNLOCK -> attr.state_last;
            case FINGERPRINT -> attr.state_middle;
            case NONE -> 0;
        };
        if (state == 0) return StateSet.NOTHING;
        return new int[] {state, aod ? attr.state_single : -attr.state_single};
    }
}
