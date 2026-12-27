package com.android.systemui.media.controls.ui.view;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Imitación: las vistas del reproductor. */
public final class MediaViewHolder {
    public final FrameLayout player;
    public final ImageView albumView;
    public final ImageButton actionPlayPause;
    public final LinearLayout seamlessButton;
    public final ImageView seamlessIcon;
    public final TextView seamlessText;
    public final SeekBar seekBar;

    public MediaViewHolder(Context context) {
        player = new FrameLayout(context);
        player.setBackground(rounded());
        player.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        player.setClipToOutline(true);
        albumView = new ImageView(context);
        albumView.setImageDrawable(new ColorDrawable(Color.RED));
        player.addView(albumView, new FrameLayout.LayoutParams(-1, -1));
        actionPlayPause = new ImageButton(context);
        actionPlayPause.setBackground(rounded());
        actionPlayPause.setImageDrawable(new ColorDrawable(Color.WHITE));
        FrameLayout.LayoutParams right = new FrameLayout.LayoutParams(130, 130, 0x35);
        right.setMargins(0, 40, 40, 0);
        player.addView(actionPlayPause, right);
        seamlessButton = new LinearLayout(context);
        seamlessButton.setBackground(rounded());
        seamlessIcon = new ImageView(context);
        seamlessText = new TextView(context);
        seamlessText.setText("This phone");
        seamlessButton.addView(seamlessIcon);
        seamlessButton.addView(seamlessText);
        player.addView(seamlessButton, new FrameLayout.LayoutParams(-2, -2));
        seekBar = new SeekBar(context);
        seekBar.setProgress(40);
        player.addView(seekBar, new FrameLayout.LayoutParams(-1, 120, 0x50));
    }

    private static GradientDrawable rounded() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.WHITE);
        shape.setCornerRadius(60f);
        return shape;
    }
}
