package com.android.quickstep.views;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.widget.FrameLayout;

import com.android.quickstep.FullscreenDrawParams;
import com.android.quickstep.task.thumbnail.TaskThumbnailView;

import de.robv.android.xposed.XposedBridge;

import java.util.ArrayList;
import java.util.List;

/** Imitación: la tarjeta de una app, o de dos en la pantalla dividida. */
public class TaskView extends FrameLayout {
    private final FullscreenDrawParams thumbnailFullscreenParams;
    private float fullscreenProgress;
    private float taskOffsetTranslationX;
    /** Donde está sin que la aparten. */
    public float place;
    public final List<TaskThumbnailView> thumbs = new ArrayList<>();
    public final List<IconAppChipView> chips = new ArrayList<>();
    /** Lo que mueve el menú en la tarjeta. */
    public float menuOpen;

    public TaskView(Context context, Drawable... icons) {
        super(context);
        setClipChildren(false);
        thumbnailFullscreenParams = new FullscreenDrawParams(context);
        for (int i = 0; i < icons.length; i++) {
            FrameLayout content = new FrameLayout(context);
            TaskThumbnailView thumb = new TaskThumbnailView(context);
            content.addView(thumb);
            LayoutParams at = new LayoutParams(LayoutParams.MATCH_PARENT,
                    icons.length == 1 ? LayoutParams.MATCH_PARENT : 800);
            at.topMargin = 847 * i;
            addView(content, at);
            thumbs.add(thumb);
        }
        for (int i = 0; i < icons.length; i++) {
            IconAppChipView chip = new IconAppChipView(context);
            chip.iconView.setDrawable(icons[i]);
            chip.appTitle.setText("App " + i);
            LayoutParams at = new LayoutParams(IconAppChipView.WIDE, IconAppChipView.HIGH);
            at.leftMargin = 10;
            at.topMargin = 10 + 847 * i;
            addView(chip, at);
            chips.add(chip);
        }
        updateFullscreenParams();
    }

    void setTaskOffsetTranslationX(float x) {
        taskOffsetTranslationX = x;
        setTranslationX(place + x);
    }

    /** Para las pruebas: cuántas veces se ha abierto. */
    public int opened;

    public void touch() {
        onClick();
    }

    private void onClick() {
        XposedBridge.call(TaskView.class, "onClick", this, () -> {
            opened++;
            return null;
        });
    }

    public final void setFullscreenProgress(float progress) {
        if (progress == fullscreenProgress) return;
        fullscreenProgress = progress;
        for (IconAppChipView chip : chips) chip.setAlpha(progress > 0.1f ? 0f : 1f);
        updateFullscreenParams();
    }

    public void updateFullscreenParams() {
        thumbnailFullscreenParams.setProgress(fullscreenProgress, 1f, getScaleX());
        for (TaskThumbnailView thumb : thumbs) {
            thumb.setCornerRadius(thumbnailFullscreenParams.getCurrentCornerRadius());
        }
    }
}
