package com.android.systemui.media.controls.shared.model;

import android.graphics.drawable.Icon;

/** Imitación. */
public final class MediaData {
    public final Icon artwork;
    public final Boolean isPlaying;

    public MediaData(Icon artwork, Boolean isPlaying) {
        this.artwork = artwork;
        this.isPlaying = isPlaying;
    }
}
