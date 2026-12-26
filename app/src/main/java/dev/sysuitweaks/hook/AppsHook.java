package dev.sysuitweaks.hook;

import android.service.notification.StatusBarNotification;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.AppRule;

/**
 * Esconde del bloqueo las notificaciones de las apps que el usuario no quiere ver allí. Se lo dice a
 * quien ya lo decide en SystemUI, y así faltan también en la pantalla siempre activa y no la encienden.
 * En el panel siguen estando.
 */
final class AppsHook {
    private static final String VISIBILITY = "com.android.systemui.statusbar.notification"
            + ".interruption.KeyguardNotificationVisibilityProviderImpl";
    private static final String LOCKED = "isLockedOrLocking";

    void install(ClassLoader loader) {
        Class<?> type = XposedHelpers.findClass(VISIBILITY, loader);
        XposedHelpers.findMethodExact(type, LOCKED);
        XC_MethodHook hook = new XC_MethodHook() {
            private boolean works = true;

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!works || !Boolean.FALSE.equals(param.getResult())) return;
                try {
                    if (hides(param.thisObject, param.args[0])) param.setResult(true);
                } catch (Throwable t) {
                    works = false;
                    Main.log("apps: Android decides again what the lock screen shows", t);
                }
            }
        };
        if (XposedBridge.hookAllMethods(type, "shouldHideNotification", hook).isEmpty()) {
            throw new NoSuchMethodError(VISIBILITY + ".shouldHideNotification");
        }
    }

    private static boolean hides(Object visibility, Object entry) {
        StatusBarNotification sbn = (StatusBarNotification) XposedHelpers.getObjectField(entry, "mSbn");
        return !AppRule.of(Main.prefs(), sbn.getPackageName()).where().locked()
                && !LiveNotes.insists(sbn.getNotification())
                && (boolean) XposedHelpers.callMethod(visibility, LOCKED);
    }
}
