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
        return load(context, Resources.getSystem().getIdentifier(name, "drawable", "android"));
    }

    /** Los de SystemUI; si alguno ya no está, null. */
    @SuppressLint("DiscouragedApi")
    static Drawable own(Context context, String name) {
        return load(context, context.getResources().getIdentifier(
                name, "drawable", context.getPackageName()));
    }

    private static Drawable load(Context context, int id) {
        Drawable found = id == 0 ? null : context.getDrawable(id);
        return found == null ? null : found.mutate();
    }
}
