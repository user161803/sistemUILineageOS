package dev.sysuitweaks.hook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;

/** Los dibujos que ya trae Android, para que la isla hable como el resto del sistema. */
final class SystemIcons {
    private SystemIcons() {}

    /** @return null si esta versión de Android no lo trae */
    @SuppressLint("DiscouragedApi")
    static Drawable get(Context context, String name) {
        int id = Resources.getSystem().getIdentifier(name, "drawable", "android");
        Drawable found = id == 0 ? null : context.getDrawable(id);
        return found == null ? null : found.mutate();
    }
}
