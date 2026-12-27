package com.android.systemui.plugins;

import android.graphics.Rect;
import android.view.View;

import java.util.ArrayList;
import java.util.Collection;

/** Imitación. */
public interface DarkIconDispatcher {
    interface DarkReceiver {
        void onDarkChanged(ArrayList<Rect> areas, float intensity, int tint);
    }

    /** Fuera de las zonas claras, blanco. */
    static int getTint(Collection<Rect> areas, View view, int tint) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        int middle = at[0] + view.getWidth() / 2;
        return areas.isEmpty() || areas.stream().anyMatch(
                area -> area.left <= middle && middle < area.right) ? tint : 0xFFFFFFFF;
    }
}
