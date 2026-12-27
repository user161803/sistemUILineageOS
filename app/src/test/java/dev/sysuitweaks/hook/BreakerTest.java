package dev.sysuitweaks.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivityManager;
import org.robolectric.shadows.ShadowContentProvider;
import org.robolectric.shadows.ShadowProcess;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.SettingsProvider;
import dev.sysuitweaks.SettingsProviderAccess;
import dev.sysuitweaks.hook.Breaker.Exit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BreakerTest {
    private static final String SYSTEMUI = "com.android.systemui";
    private static final String LAUNCHER = "com.android.launcher3";

    private final Context context = RuntimeEnvironment.getApplication();
    private ApplicationInfo systemUi;
    private long now;

    @Before
    public void setUp() throws Exception {
        XposedBridge.reset();
        systemUi = new ApplicationInfo(context.getApplicationInfo());
        systemUi.packageName = SYSTEMUI;
        systemUi.deviceProtectedDataDir = Files.createTempDirectory("systemui").toString();
        now = System.currentTimeMillis();
        ShadowContentProvider app = Shadow.extract(context.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(SYSTEMUI);
    }

    @Test
    public void onlyCrashesInARowCount() {
        assertFalse("recién encendido", Breaker.isLooping(List.of(), 0));
        assertFalse(Breaker.isLooping(exits(1000, 2000), 0));
        assertTrue(Breaker.isLooping(exits(1000, 20_000, 40_000), 0));
        assertTrue(Breaker.isLooping(exits(1000, 20_000, 40_000, 90_000_000), 0));
        assertFalse("hace mucho", Breaker.isLooping(exits(1000, 20_000, Breaker.WITHIN_MS), 0));
        List<Exit> restarted = List.of(new Exit(false, -500), new Exit(true, -1000),
                new Exit(true, -2000), new Exit(true, -3000));
        assertFalse("el último fue a propósito", Breaker.isLooping(restarted, 0));
    }

    private static List<Exit> exits(long... ago) {
        return Arrays.stream(ago).mapToObj(one -> new Exit(true, -one)).toList();
    }

    /** Apartado sigue apartado tras reiniciar, hasta que la app pida que vuelva. */
    @Test
    public void staysOutUntilTheAppAsks() throws Exception {
        crash("com.android.systemui:screenshot", ApplicationExitInfo.REASON_CRASH, 100);
        assertFalse("ese es otro proceso", new Breaker(systemUi).isOpen());
        for (int i = 3; i > 0; i--) {
            crash(SYSTEMUI, i == 2 ? ApplicationExitInfo.REASON_CRASH_NATIVE
                    : ApplicationExitInfo.REASON_CRASH, 10_000L * i);
        }
        load();
        assertTrue(XposedBridge.LOG.toString(),
                XposedBridge.LOG.stream().noneMatch(l -> l.contains(": active: ")));
        crash(SYSTEMUI, ApplicationExitInfo.REASON_SIGNALED, 0);
        assertTrue("también tras reiniciar", new Breaker(systemUi).isOpen());

        // La app lo sabe, y al pedir que se reinicie vuelve.
        await(() -> XposedBridge.LOG.stream().anyMatch(l -> l.contains("waiting for the app")));
        assertTrue(SettingsProviderAccess.paused());
        ShadowProcess.clearKilledProcesses();
        SettingsProviderAccess.askRestart(context, "ahora");
        await(() -> ShadowProcess.wasKilled(android.os.Process.myPid()));
        assertFalse(new Breaker(systemUi).isOpen());
        XposedBridge.LOG.clear();
        load();
        assertEquals(14, XposedBridge.LOG.stream().filter(l -> l.contains(": active: ")).count());
        await(() -> !SettingsProviderAccess.paused());
    }

    /** Si el que se cierra es el launcher, SystemUI sigue como si nada, y al revés. */
    @Test
    public void eachProcessHasItsOwnCount() throws Exception {
        ApplicationInfo launcher = new ApplicationInfo(context.getApplicationInfo());
        launcher.packageName = LAUNCHER;
        launcher.deviceProtectedDataDir = Files.createTempDirectory("launcher").toString();
        for (int i = 3; i > 0; i--) crash(LAUNCHER, ApplicationExitInfo.REASON_CRASH, 10_000L * i);
        load();
        assertEquals(14, XposedBridge.LOG.stream().filter(l -> l.contains(": active: ")).count());
        // Aquí comparten la app, que solo puede creer que la llama uno.
        await(() -> XposedBridge.LOG.stream().anyMatch(l -> l.contains("settings read")));
        XposedBridge.LOG.clear();
        ShadowContentProvider app = Shadow.extract(context.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(LAUNCHER);
        load(launcher);
        assertTrue(XposedBridge.LOG.toString(),
                XposedBridge.LOG.stream().noneMatch(l -> l.contains(": active: ")));
        await(SettingsProviderAccess::homePaused);
        assertFalse(SettingsProviderAccess.paused());
        // Su botón es otro.
        ShadowProcess.clearKilledProcesses();
        SettingsProviderAccess.askHomeRestart(context, "ahora");
        await(() -> ShadowProcess.wasKilled(android.os.Process.myPid()));
        crash(LAUNCHER, ApplicationExitInfo.REASON_SIGNALED, 0);
        assertFalse(new Breaker(launcher).isOpen());
    }

    @Test
    public void anotherVersionGetsItsChance() throws Exception {
        File mark = new File(systemUi.deviceProtectedDataDir, "sysuitweaks_paused");
        Files.write(mark.toPath(), "1".getBytes());
        assertFalse(new Breaker(systemUi).isOpen());
        assertFalse(mark.exists());
    }

    private void load() throws Exception {
        load(systemUi);
    }

    private void load(ApplicationInfo app) throws Exception {
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = app.packageName;
        lpp.classLoader = getClass().getClassLoader();
        lpp.appInfo = app;
        new Main().handleLoadPackage(lpp);
    }

    /** Las últimas van primero, como en Android. */
    private void crash(String process, int reason, long ago) {
        Context system = (Context) XposedHelpers.callMethod(XposedHelpers.callStaticMethod(
                XposedHelpers.findClass(
                        "android.app.ActivityThread", Context.class.getClassLoader()),
                "currentActivityThread"), "getSystemContext");
        ActivityManager manager = system.getSystemService(ActivityManager.class);
        assertNotNull(manager);
        Shadows.shadowOf(manager).addApplicationExitInfo((Object)
                ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder().setProcessName(process)
                        .setReason(reason).setTimestamp(now - ago).build());
    }

    private interface Check {
        boolean isDone();
    }

    private static void await(Check check) throws InterruptedException {
        for (int i = 0; i < 300; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (check.isDone()) return;
            Thread.sleep(10);
        }
        throw new AssertionError(XposedBridge.LOG.toString());
    }
}
