package dev.sysuitweaks.hook;

import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

public final class Main implements IXposedHookLoadPackage {
    private static final String SYSTEMUI = "com.android.systemui";
    private static final String SETTINGS = "com.android.settings";

    private static RemoteSettings settings;
    private static CoverColor cover;
    private static final List<IntConsumer> ISLAND = new ArrayList<>();

    @Override
    public void handleLoadPackage(LoadPackageParam lpp) {
        if (SETTINGS.equals(lpp.packageName)) {
            install("entries in Android Settings",
                    () -> new SettingsHook().install(lpp.classLoader));
        }
        if (!SYSTEMUI.equals(lpp.packageName) || !SYSTEMUI.equals(lpp.processName)) return;
        // SystemUI se vuelve a cargar a sí mismo con otro ClassLoader, donde no están sus clases.
        if (!hasClass(lpp.classLoader, "com.android.systemui.shade.NotificationShadeWindowView")) {
            return;
        }
        Breaker breaker = new Breaker(lpp.appInfo);
        boolean paused = breaker.isOpen();
        settings = new RemoteSettings(paused ? breaker : null);
        settings.start();
        if (paused) {
            log("SystemUI kept crashing, so the module is off until you turn it back on in the app");
            return;
        }
        ISLAND.clear();
        cover = new CoverColor();
        cover.start();
        // Por separado: si una versión de SystemUI rompe uno, los demás siguen funcionando.
        install("lock screen exit", () -> new ExitHook().install(lpp.classLoader));
        install("fingerprint and face", () -> new RippleHook().install(lpp.classLoader));
        install("PIN and pattern", () -> new BouncerHook().install(lpp.classLoader));
        install("pill", () -> new PillHook().install(lpp.classLoader));
        install("lock screen shortcuts", () -> new ShortcutsHook().install(lpp.classLoader));
        install("island", () -> new IslandHook().install(lpp.classLoader));
        install("volume", () -> new VolumeHook().install(lpp.classLoader));
        install("notification panel", () -> new PanelHook().install(lpp.classLoader));
        install("status bar", () -> new StatusBarHook().install(lpp.classLoader));
        install("quick settings", () -> new ControlsHook().install(lpp.classLoader));
        install("back gesture", () -> new BackHook().install(lpp.classLoader));
        install("power menu", () -> new PowerHook().install(lpp.classLoader));
        install("rules for each app", () -> new AppsHook().install(lpp.classLoader));
    }

    private static boolean hasClass(ClassLoader loader, String name) {
        try {
            loader.loadClass(name);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static void install(String name, Runnable hook) {
        try {
            hook.run();
            log("active: " + name);
        } catch (Throwable t) {
            log("NOT available on this version: " + name, t);
        }
    }

    /** Preferencias al día, para que los cambios se apliquen sin reiniciar SystemUI. */
    static Bundle prefs() {
        return settings.get();
    }

    /** Avisa en el hilo principal cada vez que llegan ajustes. */
    static void onSettingsChanged(Runnable listener) {
        settings.listeners.add(listener);
    }

    /** Avisa en el hilo principal cuando el color principal sale de otra carátula. */
    static void onCoverChanged(Runnable listener) {
        cover.listeners.add(listener);
    }

    /** Avisa en el hilo principal de lo que sobresale la isla de la cámara, en cada fotograma en que cambia. */
    static void onIslandMoves(IntConsumer listener) {
        ISLAND.add(listener);
    }

    /** @param beyond entre los dos lados, en px; 0 si no está */
    static void islandMoved(int beyond) {
        for (IntConsumer listener : ISLAND) listener.accept(beyond);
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
