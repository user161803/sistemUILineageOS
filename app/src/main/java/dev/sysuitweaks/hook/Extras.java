package dev.sysuitweaks.hook;

import android.app.ActivityManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.CrossIcon;

/** Lo que se elige debajo de las tarjetas: qué botones hay, y la memoria que queda. */
final class Extras {
    private static final int MEMORY_MS = 1500;
    private static final float MEMORY_DP = 30f;
    private static final float GAP_DP = 14f;
    private static final float EDGE_DP = 14f;
    private static final float TEXT_DP = 13f;
    private static final float BETWEEN_DP = 16f;

    private final ViewGroup recents;
    private final ViewGroup below;
    private final LinearLayout row;
    /** El de hacer una captura, que es el que siempre está. */
    private final Button first;
    private final Method clearAll;
    private Button clear;
    private TextView memory;
    private boolean hidden;
    private long asked;

    private Extras(ViewGroup recents, ViewGroup below, LinearLayout row, Button first, Method clearAll) {
        this.recents = recents;
        this.below = below;
        this.row = row;
        this.first = first;
        this.clearAll = clearAll;
    }

    /** @return null si los botones no están donde se espera */
    static Extras in(ViewGroup recents, ViewGroup below, Method clearAll) {
        for (int i = 0; i < below.getChildCount(); i++) {
            if (below.getChildAt(i) instanceof LinearLayout row && row.getChildCount() > 0
                    && row.getChildAt(0) instanceof Button first) {
                return new Extras(recents, below, row, first, clearAll);
            }
        }
        return null;
    }

    private float dp(float value) {
        return value * below.getResources().getDisplayMetrics().density;
    }

    /** Se llama antes de cada fotograma con las recientes a la vista. */
    void follow(Bundle settings) {
        boolean on = Prefs.RECENTS_ENABLED.get(settings);
        boolean hide = on && !Prefs.RECENTS_SCREENSHOT.get(settings);
        if (hide != hidden) {
            hidden = hide;
            first.setVisibility(hide ? View.GONE : View.VISIBLE);
        }
        if (on && Prefs.RECENTS_CLEAR.get(settings)) clear(hide);
        else if (clear != null) {
            row.removeView(clear);
            clear = null;
        }
        if (on && Prefs.RECENTS_MEMORY.get(settings)) memory();
        else if (memory != null) {
            below.removeView(memory);
            memory = null;
        }
    }

    private void clear(boolean alone) {
        if (clear == null) {
            // Con el tema de los suyos sale igual que ellos.
            clear = new Button(row.getContext());
            clear.setText(name());
            clear.setTextSize(TypedValue.COMPLEX_UNIT_PX, first.getTextSize());
            clear.setTypeface(first.getTypeface());
            Drawable icon = new CrossIcon();
            Drawable theirs = first.getCompoundDrawablesRelative()[0];
            int size = theirs == null ? Math.round(dp(20)) : theirs.getBounds().width();
            icon.setBounds(0, 0, size, size);
            clear.setCompoundDrawablesRelative(icon, null, null, null);
            clear.setCompoundDrawablePadding(first.getCompoundDrawablePadding());
            clear.setCompoundDrawableTintList(first.getCompoundDrawableTintList());
            clear.setOnClickListener(view -> {
                try {
                    clearAll.invoke(recents, view);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Main.log("couldn't close the recent apps", e);
                }
            });
            row.addView(clear, new LinearLayout.LayoutParams(
                    first.getLayoutParams().width, first.getLayoutParams().height));
        }
        LinearLayout.LayoutParams at = (LinearLayout.LayoutParams) clear.getLayoutParams();
        int beside = alone ? 0 : Math.round(dp(BETWEEN_DP));
        if (at.getMarginStart() != beside) {
            at.setMarginStart(beside);
            clear.setLayoutParams(at);
        }
        // Con dos apps en la tarjeta, el launcher enseña otros botones en su lugar.
        if (clear.isEnabled() != first.isEnabled()) clear.setEnabled(first.isEnabled());
    }

    /** Como lo llama el launcher al final de la lista. */
    private CharSequence name() {
        Context context = recents.getContext();
        @SuppressWarnings("DiscouragedApi")
        int own = context.getResources().getIdentifier(
                "recents_clear_all", "string", context.getPackageName());
        return own == 0 ? "Clear all" : context.getText(own);
    }

    private void memory() {
        if (memory == null) {
            memory = new TextView(row.getContext());
            memory.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(TEXT_DP));
            memory.setTypeface(first.getTypeface());
            memory.setGravity(Gravity.CENTER);
            memory.setSingleLine();
            memory.setPadding(Math.round(dp(EDGE_DP)), 0, Math.round(dp(EDGE_DP)), 0);
            memory.setTextColor(ColorStateList.valueOf(Color.WHITE));
            // Tiene uno para que se vista como los botones.
            memory.setBackground(new ColorDrawable(Color.TRANSPARENT));
            below.addView(memory, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                    Math.round(dp(MEMORY_DP)), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            asked = 0;
        }
        FrameLayout.LayoutParams at = (FrameLayout.LayoutParams) memory.getLayoutParams();
        int under = ((ViewGroup.MarginLayoutParams) row.getLayoutParams()).bottomMargin
                - at.height - Math.round(dp(GAP_DP));
        if (at.bottomMargin != under) {
            at.bottomMargin = under;
            memory.setLayoutParams(at);
            // Si debajo de los botones no cabe, mejor que no salga a que los tape.
            memory.setVisibility(under < 0 ? View.INVISIBLE : View.VISIBLE);
        }
        // El launcher aparece y desaparece la fila, no lo que hay alrededor.
        float seen = row.getVisibility() == View.VISIBLE ? row.getAlpha() : 0f;
        if (memory.getAlpha() != seen) memory.setAlpha(seen);
        long now = SystemClock.uptimeMillis();
        if (seen == 0f || under < 0 || asked != 0 && now - asked < MEMORY_MS) return;
        asked = now;
        memory.postInvalidateDelayed(MEMORY_MS);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        memory.getContext().getSystemService(ActivityManager.class).getMemoryInfo(info);
        String text = Formatter.formatShortFileSize(memory.getContext(), info.availMem) + " free";
        if (!text.contentEquals(memory.getText())) memory.setText(text);
    }
}
