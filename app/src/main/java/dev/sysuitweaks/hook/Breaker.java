package dev.sysuitweaks.hook;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.pm.ApplicationInfo;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.BuildConfig;

/**
 * Si SystemUI se cierra una y otra vez, aparta el módulo: puede que sea por él, y así el móvil se puede
 * usar. Sigue apartado, también tras reiniciar, hasta que se pida en la app o se instale otra versión.
 * Con el launcher, igual, y cada uno lleva su cuenta.
 */
final class Breaker {
    /** Android empieza a tomar medidas por su cuenta con alguno más. */
    static final int CRASHES = 3;
    static final long WITHIN_MS = 5 * 60_000;

    /** @param at en milisegundos, como {@link System#currentTimeMillis} */
    record Exit(boolean crash, long at) {}

    /** Existe mientras esté apartado, con la versión que lo estaba. */
    private final File mark;
    private final String app;

    /** @param process el que no puede quedarse sin abrir, que es el principal de esa app */
    Breaker(ApplicationInfo process) {
        app = process.packageName;
        mark = new File(process.deviceProtectedDataDir, "sysuitweaks_paused");
    }

    /** @return si no hay que tocar nada; se llama una vez, al arrancar */
    boolean isOpen() {
        try {
            if (mark.exists()) {
                if (version().equals(new String(Files.readAllBytes(mark.toPath())))) return true;
                close();
            }
            if (!isLooping(exits(), System.currentTimeMillis())) return false;
            Files.write(mark.toPath(), version().getBytes());
            return true;
        } catch (Throwable t) {
            Main.log("couldn't check for crashes", t);
            return false;
        }
    }

    /** Deja que el módulo vuelva en el próximo arranque. */
    void close() {
        if (!mark.delete()) Main.log("couldn't delete " + mark);
    }

    private static String version() {
        return String.valueOf(BuildConfig.VERSION_CODE);
    }

    /** @param exits de más a menos reciente */
    static boolean isLooping(List<Exit> exits, long now) {
        if (exits.size() < CRASHES) return false;
        List<Exit> last = exits.subList(0, CRASHES);
        return last.stream().allMatch(Exit::crash) && now - last.get(CRASHES - 1).at() < WITHIN_MS;
    }

    /** Cómo han acabado los anteriores. Reiniciarlo a propósito no cuenta como un fallo. */
    private List<Exit> exits() {
        // La Application del proceso todavía no existe.
        Context context = (Context) XposedHelpers.callMethod(XposedHelpers.callStaticMethod(
                XposedHelpers.findClass(
                        "android.app.ActivityThread", Context.class.getClassLoader()),
                "currentActivityThread"), "getSystemContext");
        return context.getSystemService(ActivityManager.class)
                .getHistoricalProcessExitReasons(app, 0, 0).stream()
                .filter(info -> app.equals(info.getProcessName())) // Tiene más procesos.
                .map(info -> new Exit(isCrash(info.getReason()), info.getTimestamp())).toList();
    }

    private static boolean isCrash(int reason) {
        return switch (reason) {
            case ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
                    ApplicationExitInfo.REASON_ANR,
                    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> true;
            default -> false;
        };
    }
}
