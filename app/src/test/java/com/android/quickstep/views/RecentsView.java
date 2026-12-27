package com.android.quickstep.views;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.widget.Button;
import android.widget.FrameLayout;

import de.robv.android.xposed.XposedBridge;

/** Imitación: unas tarjetas en fila, y al final el botón de cerrarlas. */
public class RecentsView extends FrameLayout {
    public static final int CARD_WIDTH = 734;
    public static final int CARD_HEIGHT = 1647;
    private static final int STEP = CARD_WIDTH + 42;

    private OverviewActionsView mActionsView;
    public final Button clearAll;

    public RecentsView(Context context) {
        super(context);
        setClipChildren(false);
        clearAll = new Button(context);
        clearAll.setText("Clear all");
        clearAll.setBackground(new ColorDrawable(Color.CYAN));
        clearAll.setAlpha(0f);
        addView(clearAll, new LayoutParams(300, 126));
    }

    /** Llega más tarde, cuando el launcher ya está montado. */
    public void init(OverviewActionsView actions) {
        mActionsView = actions;
    }

    /** @param place 0 en medio; las demás, a la izquierda */
    public void add(TaskView card, int place) {
        LayoutParams at = new LayoutParams(CARD_WIDTH, CARD_HEIGHT);
        at.leftMargin = (1080 - CARD_WIDTH) / 2;
        at.topMargin = 280;
        addView(card, at);
        card.setTranslationX(-place * STEP);
    }

    @Override
    protected void onAttachedToWindow() {
        XposedBridge.call(RecentsView.class, "onAttachedToWindow", this, () -> {
            super.onAttachedToWindow();
            return null;
        });
    }
}
