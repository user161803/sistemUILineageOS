package dev.sysuitweaks.hook;

import android.content.Intent;
import android.content.pm.ResolveInfo;

import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.BuildConfig;

/**
 * Hace que los Ajustes de Android enseñen nuestras entradas. Ya saben mostrar las de otras apps
 * que las declaran en su manifiesto, con su icono, su resumen, su interruptor y su sitio en el
 * buscador; pero descartan las que no vienen con el sistema. Aquí solo se les dice que esta sí.
 */
final class SettingsHook {
    private static final String ENTRIES = "com.android.settings.action.IA_SETTINGS";

    void install(ClassLoader loader) {
        Class<?> packages = XposedHelpers.findClass(
                "android.app.ApplicationPackageManager", loader);
        // Se engancha Android y no a Ajustes: a este, R8 le cambia los métodos en cada versión.
        if (XposedBridge.hookAllMethods(packages, "queryIntentActivitiesAsUser",
                new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.args[0] instanceof Intent intent)
                        || !ENTRIES.equals(intent.getAction())
                        || !(param.getResult() instanceof List<?> found)) {
                    return;
                }
                for (Object one : found) {
                    if (one instanceof ResolveInfo info && info.activityInfo != null
                            && BuildConfig.APPLICATION_ID.equals(info.activityInfo.packageName)) {
                        XposedHelpers.setBooleanField(info, "system", true);
                    }
                }
            }
        }).isEmpty()) {
            throw new NoSuchMethodError("queryIntentActivitiesAsUser");
        }
    }
}
