package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowContentProvider;

import java.util.function.BooleanSupplier;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.MainColor;

/** Lo que SystemUI le cuenta al launcher por medio de la app, y a nadie más. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HomeLinkTest extends InSystemUi {
    private static final String SYSTEMUI = "com.android.systemui";
    private static final String LAUNCHER = "com.android.launcher3";
    private static final int ORANGE = 0xFFE07A30;

    @After
    public void tearDown() {
        MainColor.setCover(null);
    }

    private void as(String app) {
        ShadowContentProvider provider = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        provider.setCallingPackage(app);
    }

    private Bundle ask(String app, int has) {
        as(app);
        Bundle told = new Bundle();
        told.putInt(SettingsProvider.IMAGE_ID, has);
        return activity.getContentResolver().call(
                SettingsProvider.URI, SettingsProvider.METHOD_GET, "41", told);
    }

    private SharedPreferences kept() {
        return activity.createDeviceProtectedStorageContext()
                .getSharedPreferences("home", Context.MODE_PRIVATE);
    }

    private void await(BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 200 && !done.getAsBoolean(); i++) {
            Thread.sleep(20);
            idle(32);
        }
        assertTrue(XposedBridge.LOG.toString(), done.getAsBoolean());
    }

    private void wallpaper(int color) throws Exception {
        Bitmap image = Bitmap.createBitmap(540, 1212, Bitmap.Config.ARGB_8888);
        image.eraseColor(color);
        WallpaperManager.getInstance(activity).setBitmap(image);
    }

    @Test
    public void onlyTheLauncherGetsIt_andTheImageOnlyOnce() throws Exception {
        load();
        wallpaper(ORANGE);
        set(p -> p.putInt("pill_enabled", 1));
        idle(200);
        assertTrue("sin nada encendido allí, no se cuenta nada", kept().getAll().isEmpty());

        set(p -> p.putInt("folders_enabled", 1));
        await(() -> kept().contains(SettingsProvider.IMAGE_ID));
        Bundle first = ask(LAUNCHER, -1);
        int id = first.getInt(SettingsProvider.IMAGE_ID);
        Bitmap image = first.getParcelable(SettingsProvider.IMAGE, Bitmap.class);
        assertNotNull(image);
        assertEquals(Color.red(ORANGE), Color.red(image.getPixel(9, 9)), 12);
        assertEquals(0, first.getInt(SettingsProvider.COVER));
        assertFalse("ya la tiene", ask(LAUNCHER, id).containsKey(SettingsProvider.IMAGE));

        Bundle other = ask("otra.app", -1);
        for (String key : new String[] {SettingsProvider.IMAGE, SettingsProvider.IMAGE_ID,
                SettingsProvider.COVER, SettingsProvider.MOMENT}) {
            assertFalse(key, other.containsKey(key));
        }

        // Empieza una canción: solo cambia el color.
        as(SYSTEMUI);
        MainColor.setCover(Color.MAGENTA);
        set(p -> p.putInt("pill_enabled", 0));
        await(() -> kept().getInt(SettingsProvider.COVER, 0) == Color.MAGENTA);
        Bundle later = ask(LAUNCHER, id);
        assertEquals(id, later.getInt(SettingsProvider.IMAGE_ID));
        assertFalse(later.containsKey(SettingsProvider.IMAGE));
        assertNoErrors();
    }

    @Test
    public void onlySystemUiCanTell() {
        load();
        as("otra.app");
        Bundle told = new Bundle();
        told.putInt(SettingsProvider.COVER, Color.RED);
        activity.getContentResolver().call(
                SettingsProvider.URI, SettingsProvider.METHOD_HOME, null, told);
        assertTrue(kept().getAll().isEmpty());
    }

    private void tell(Bundle told) {
        as(SYSTEMUI);
        activity.getContentResolver().call(
                SettingsProvider.URI, SettingsProvider.METHOD_HOME, null, told);
        as(LAUNCHER);
        // Aquí quien llama es el mismo para todos los hilos: si el launcher ha leído entre medias, lo ha
        // hecho como SystemUI. Que lo haga otra vez.
        SettingsProvider.notifyChanged(activity);
    }

    private static Object scenery() {
        return XposedHelpers.callMethod(
                XposedHelpers.getStaticObjectField(Main.class, "home"), "scenery");
    }

    /** Le llega al momento, y de noche con el estilo elegido para entonces. */
    @Test
    public void theLauncherUsesIt() throws Exception {
        load(LAUNCHER, Activity.class);
        set(p -> {
            p.putInt("folders_enabled", 1);
            Moments.put(p, Moments.NIGHT, Moments.choices(activity).get(2));
        });
        assertNull(scenery());
        Bundle told = new Bundle();
        Bitmap image = Bitmap.createBitmap(54, 121, Bitmap.Config.ARGB_8888);
        image.eraseColor(ORANGE);
        told.putParcelable(SettingsProvider.IMAGE, image);
        told.putInt(SettingsProvider.COVER, Color.MAGENTA);
        told.putString(SettingsProvider.MOMENT, Moments.NIGHT);
        tell(told);
        await(() -> scenery() != null);
        assertEquals(Color.MAGENTA, MainColor.cover());
        // Lo cuenta otro hilo, un poco después.
        await(() -> logged("with the style for " + Moments.NIGHT));

        // Uno animado: no se sabe cómo es, y se pinta liso.
        told = new Bundle();
        told.putParcelable(SettingsProvider.IMAGE, null);
        tell(told);
        await(() -> scenery() == null);
        assertEquals(0, MainColor.cover());
        assertNoErrors();
    }
}
