package com.android.systemui.globalactions;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ListAdapter;

import de.robv.android.xposed.XposedBridge;

/** Imitación: el submenú de apagar o de reiniciar, con el mismo fondo en la ventana y dentro. */
public abstract class GlobalActionsPowerDialog {
    public static Dialog create(Context context, ListAdapter adapter) {
        return (Dialog) XposedBridge.call(GlobalActionsPowerDialog.class, "create", null, () -> {
            GridLayout grid = new GridLayout(context);
            grid.setColumnCount(2);
            grid.setBackground(new GradientDrawable());
            for (int i = 0; i < adapter.getCount(); i++) grid.addView(adapter.getView(i, null, grid));
            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(1);
            dialog.setContentView(grid, new ViewGroup.LayoutParams(-2, -2));
            dialog.getWindow().setBackgroundDrawable(new GradientDrawable());
            return dialog;
        }, context, adapter);
    }
}
