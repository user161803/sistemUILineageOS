package dev.sysuitweaks.hook;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;
import dev.sysuitweaks.BuildConfig;
import dev.sysuitweaks.Prefs;

public final class Main implements IXposedHookLoadPackage {
    private static final String SYSTEMUI = "com.android.systemui";

    private static XSharedPreferences prefs;

    @Override
    public void handleLoadPackage(LoadPackageParam lpp) {
        if (!SYSTEMUI.equals(lpp.packageName) || !SYSTEMUI.equals(lpp.processName)) return;
        prefs = new XSharedPreferences(BuildConfig.APPLICATION_ID, Prefs.FILE);
        // Por separado: si una versión de SystemUI rompe uno, los demás siguen funcionando.
        install("salida del bloqueo", () -> new ExitHook().install(lpp.classLoader));
        install("huella y rostro", () -> new RippleHook().install(lpp.classLoader));
        install("PIN y patrón", () -> new BouncerHook().install(lpp.classLoader));
    }

    private static void install(String name, Runnable hook) {
        try {
            hook.run();
            log("activo: " + name);
        } catch (Throwable t) {
            log("NO disponible en esta versión: " + name, t);
        }
    }

    /** Preferencias al día, para que los cambios se apliquen sin reiniciar SystemUI. */
    static XSharedPreferences prefs() {
        if (prefs.hasFileChanged()) prefs.reload();
        return prefs;
    }

    static void log(String message) {
        XposedBridge.log("SysuiTweaks: " + message);
    }

    static void log(String message, Throwable t) {
        log(message);
        XposedBridge.log(t);
    }

    /**
     * Lee un estado de SystemUI. R8 suele eliminar los getters triviales y deja solo el campo, así
     * que se prueba primero el método y luego el campo. Si no hay ninguno, lanza un error: es
     * mejor conservar la animación original que decidir a ciegas.
     */
    static boolean flag(Object target, String method, String field) {
        try {
            return (boolean) XposedHelpers.callMethod(target, method);
        } catch (NoSuchMethodError e) {
            if (field == null) throw e;
            return XposedHelpers.getBooleanField(target, field);
        }
    }

    static Object fieldOrNull(Object target, String field) {
        try {
            return XposedHelpers.getObjectField(target, field);
        } catch (Throwable t) {
            return null;
        }
    }
}
