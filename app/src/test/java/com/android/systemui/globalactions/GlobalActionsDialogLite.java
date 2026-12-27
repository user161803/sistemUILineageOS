package com.android.systemui.globalactions;

import android.app.Dialog;

import de.robv.android.xposed.XposedBridge;

/** Imitación: quien abre, anima y cierra el menú de apagado. */
public final class GlobalActionsDialogLite {
    private GlobalActionsDialogLite() {}

    public static final class ActionsDialogLiteDelegate {
        private final GlobalActionsLayout layout;
        /** Cuántas veces lo ha animado Android. */
        public int animated;

        public ActionsDialogLiteDelegate(GlobalActionsLayout layout) {
            this.layout = layout;
        }

        public void show(Dialog dialog) {
            layout.updateList();
            dialog.show();
            startAnimation(dialog, true, null);
        }

        public void dismiss(Dialog dialog) {
            startAnimation(dialog, false, dialog::dismiss);
        }

        public void startAnimation(Dialog dialog, boolean enters, Runnable end) {
            XposedBridge.call(ActionsDialogLiteDelegate.class, "startAnimation", this, () -> {
                animated++;
                if (end != null) end.run();
                return null;
            }, dialog, enters, end);
        }
    }
}
