package com.android.systemui.media.controls.ui.animation;

import android.content.res.ColorStateList;

import com.android.systemui.media.controls.ui.view.MediaViewHolder;

import kotlin.Lazy;
import kotlin.LazyKt;
import kotlin.Unit;

/** Imitación: qué vistas lleva cada color de la carátula. */
public final class ColorSchemeTransition {
    public static final int PRIMARY = 0xFFABCDEF;
    public static final int ON_PRIMARY = 0xFF123456;

    public final Lazy<AnimatingColorTransition> primaryColor$delegate;
    public final Lazy<AnimatingColorTransition> onPrimaryColor$delegate;

    public ColorSchemeTransition(MediaViewHolder holder) {
        primaryColor$delegate = LazyKt.lazyOf(new AnimatingColorTransition(PRIMARY, color -> {
            holder.actionPlayPause.setBackgroundTintList(ColorStateList.valueOf(color));
            holder.seamlessButton.setBackgroundTintList(ColorStateList.valueOf(color));
            return Unit.INSTANCE;
        }));
        onPrimaryColor$delegate = LazyKt.lazyOf(new AnimatingColorTransition(ON_PRIMARY, color -> {
            holder.actionPlayPause.setImageTintList(ColorStateList.valueOf(color));
            holder.seamlessText.setTextColor(color);
            holder.seamlessIcon.setImageTintList(ColorStateList.valueOf(color));
            return Unit.INSTANCE;
        }));
    }
}
