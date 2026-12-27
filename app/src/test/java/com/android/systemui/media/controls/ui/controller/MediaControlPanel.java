package com.android.systemui.media.controls.ui.controller;

import android.content.Context;

import com.android.systemui.media.controls.shared.model.MediaData;
import com.android.systemui.media.controls.ui.animation.ColorSchemeTransition;
import com.android.systemui.media.controls.ui.view.MediaViewHolder;

import de.robv.android.xposed.XposedBridge;

/** Imitación: el reproductor de una app. */
public final class MediaControlPanel {
    public MediaViewHolder mMediaViewHolder;
    public ColorSchemeTransition mColorSchemeTransition;

    public MediaControlPanel(Context context) {
        mMediaViewHolder = new MediaViewHolder(context);
        mColorSchemeTransition = new ColorSchemeTransition(mMediaViewHolder);
    }

    public void bindPlayer(MediaData data, String key) {
        XposedBridge.call(MediaControlPanel.class, "bindPlayer", this, () -> null, data, key);
    }

    public void onDestroy() {
        XposedBridge.call(MediaControlPanel.class, "onDestroy", this, () -> null);
    }
}
