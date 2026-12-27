package com.android.systemui.globalactions;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.util.List;
import java.util.function.Supplier;

import de.robv.android.xposed.XposedBridge;

/** Imitación: la lista de acciones, que se rehace entera cada vez. */
public class GlobalActionsLayout extends LinearLayout {
    public Supplier<List<View>> adapter;

    public GlobalActionsLayout(Context context) {
        super(context);
    }

    public final void updateList() {
        XposedBridge.call(GlobalActionsLayout.class, "updateList", this, () -> {
            ViewGroup list = findViewById(android.R.id.list);
            list.removeAllViews();
            for (View item : adapter.get()) list.addView(item);
            return null;
        });
    }
}
