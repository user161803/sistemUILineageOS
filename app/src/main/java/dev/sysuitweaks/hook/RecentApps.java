package dev.sysuitweaks.hook;

import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

/**
 * Qué apps han mandado notificaciones últimamente, para que la app las enseñe las primeras. Solo en
 * memoria: se olvida al reiniciar SystemUI.
 */
final class RecentApps {
    private static final int MOST = 24;
    /** Paquete y cuándo fue la última. */
    private static final Map<String, Long> SEEN = new HashMap<>();

    private RecentApps() {}

    static synchronized void saw(StatusBarNotification sbn) {
        SEEN.merge(sbn.getPackageName(), sbn.getPostTime(), Math::max);
    }

    /** @return las más recientes primero */
    static synchronized ArrayList<String> list() {
        return new ArrayList<>(SEEN.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                .limit(MOST).map(Map.Entry::getKey).toList());
    }
}
