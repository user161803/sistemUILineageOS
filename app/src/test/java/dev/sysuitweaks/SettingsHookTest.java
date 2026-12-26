package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;

/** La puerta que los Ajustes de Android tienen cerrada para las apps que no son del sistema. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SettingsHookTest {
    private static final String ENTRIES = "com.android.settings.action.IA_SETTINGS";

    @Before
    public void load() throws Throwable {
        XposedBridge.reset();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.settings";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
    }

    /** En Ajustes no se carga nada de lo de SystemUI. */
    @Test
    public void onlyTheEntriesAreInstalled() {
        assertEquals(List.of("SysuiTweaks: active: entries in Android Settings"),
                XposedBridge.LOG);
    }

    @Test
    public void ourEntriesPassAsSystemOnes_andNobodyElses() throws Exception {
        ResolveInfo ours = entry("dev.sysuitweaks");
        ResolveInfo other = entry("otra.app");
        query(new Intent(ENTRIES), List.of(ours, other));
        assertTrue(system(ours));
        assertEquals(false, system(other));
    }

    @Test
    public void otherQueriesAreLeftAlone() throws Exception {
        ResolveInfo ours = entry("dev.sysuitweaks");
        query(new Intent(Intent.ACTION_MAIN), List.of(ours));
        assertEquals(false, system(ours));
        query(new Intent(ENTRIES), null);
    }

    private static void query(Intent intent, List<ResolveInfo> found) throws Exception {
        XposedBridge.call(Class.forName("android.app.ApplicationPackageManager"),
                "queryIntentActivitiesAsUser", null, () -> found, intent, 0, 0);
    }

    private static ResolveInfo entry(String app) {
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = app;
        return info;
    }

    private static boolean system(ResolveInfo info) {
        return ReflectionHelpers.getField(info, "system");
    }
}
