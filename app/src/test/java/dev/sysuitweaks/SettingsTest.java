package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.TextView;

import com.google.android.material.slider.Slider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowContentProvider;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import dev.sysuitweaks.anim.Curve;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.anim.Pose;
import dev.sysuitweaks.anim.RippleEffect;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.IslandView;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsTest {
    @Test
    public void namesMatchEnums() {
        var res = Robolectric.buildActivity(SettingsActivity.class).get().getResources();
        for (Prefs.Section section : Prefs.SECTIONS) {
            if (section.style() != null) check(res, section.style());
            for (Prefs.Row row : section.rows()) {
                if (row.setting() instanceof Prefs.EnumPref<?> pref) check(res, pref);
                if (row.setting() instanceof Prefs.IntPref pref) {
                    assertEquals(pref.key(), 0, pref.fallback() % pref.step());
                    assertEquals(pref.key(), 0, pref.min() % pref.step());
                    assertEquals(pref.key(), 0, pref.max() % pref.step());
                    res.getString(pref.label(), 1);
                }
            }
        }
    }

    private static void check(Resources res, Prefs.EnumPref<?> pref) {
        assertEquals(pref.key(), pref.values().length, res.getStringArray(pref.names()).length);
    }

    /** Con cualquier combinación, el bloqueo empieza intacto y acaba invisible. */
    @Test
    public void everyExitCombination_startsAtRestAndEndsInvisible() {
        Pose pose = new Pose();
        for (ExitEffect style : ExitEffect.values()) {
            if (style == ExitEffect.STOCK || style == ExitEffect.INSTANT) continue;
            for (Curve curve : Curve.values()) {
                for (int extreme : new int[] {0, 1}) {
                    Bundle b = new Bundle();
                    b.putString(Prefs.EXIT_STYLE.key(), style.name());
                    b.putString(Prefs.EXIT_CURVE.key(), curve.name());
                    for (Prefs.Row row : Prefs.SECTIONS.get(0).rows()) {
                        if (row.setting() instanceof Prefs.IntPref pref) {
                            b.putInt(pref.key(), extreme == 0 ? pref.min() : pref.max());
                        }
                    }
                    ExitEffect.Params params = new ExitEffect.Params(b);
                    for (boolean notifications : new boolean[] {false, true}) {
                        String at = style + " " + curve + " " + extreme + " " + notifications;
                        params.pose(0f, notifications, 1080, 2400, pose);
                        assertEquals(at, 1f, pose.alpha, 1e-4f);
                        assertEquals(at, 1f, pose.scale, 1e-4f);
                        assertEquals(at, 0f, pose.x, 1e-2f);
                        assertEquals(at, 0f, pose.y, 1e-2f);
                        assertEquals(at, 0f, pose.rotation, 1e-2f);
                        params.pose(ExitEffect.GONE_AT, notifications, 1080, 2400, pose);
                        assertEquals(at, 0f, pose.alpha, 1e-4f);
                    }
                }
            }
        }
    }

    /** Cada estilo listo se reconoce al ponerlo, y retocarlo lo deja sin marcar. */
    @Test
    public void looks_applyAndAreRecognised() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).get();
        assertTrue("de serie es el primero", Prefs.LOOKS.get(0).isOn(new Bundle()));
        for (Prefs.Look look : Prefs.LOOKS) {
            var edit = SettingsProvider.prefs(activity).edit();
            look.put(edit);
            edit.commit();
            Bundle now = Prefs.toBundle(SettingsProvider.prefs(activity));
            for (Prefs.Look other : Prefs.LOOKS) assertEquals(other == look, other.isOn(now));
            now.putInt(Prefs.PILL_OPACITY.key(), 85);
            assertFalse(look.isOn(now));
        }
    }

    /** Uno propio guarda cómo se ve y se mueve todo, y nada de lo demás. */
    @Test
    public void ownStyles_bringEverythingBack() throws Exception {
        SectionActivity page = section("style", true);
        var prefs = SettingsProvider.prefs(page);
        prefs.edit().putString(Prefs.MOTION.key(), "CALM").putString(Prefs.EXIT_STYLE.key(), "SPIN")
                .putInt(Prefs.PILL_OPACITY.key(), 75).putInt(Prefs.ISLAND_SIZE.key(), 6)
                .putInt(Prefs.ISLAND_ENABLED.key(), 1).commit();
        Styles.save(page, new Styles.Style("Noche", Prefs.toBundle(prefs)));
        assertEquals("Noche", Styles.current(page, Prefs.toBundle(prefs)).name());

        var edit = prefs.edit().putInt(Prefs.ISLAND_ENABLED.key(), 0)
                .putString(Prefs.ISLAND_TAP.key(), "APP").remove(Prefs.EXIT_STYLE.key());
        Prefs.LOOKS.get(1).put(edit);
        edit.commit();
        assertNull(Styles.current(page, Prefs.toBundle(prefs)));

        edit = prefs.edit();
        Styles.all(page).get(0).put(edit);
        edit.commit();
        Bundle now = Prefs.toBundle(prefs);
        assertEquals(ExitEffect.SPIN, Prefs.EXIT_STYLE.get(now));
        assertEquals(75, Prefs.PILL_OPACITY.get(now));
        assertEquals(6, Prefs.ISLAND_SIZE.get(now));
        assertFalse("qué está encendido no es estilo", Prefs.ISLAND_ENABLED.get(now));
        assertEquals("ni los gestos", IslandView.Gesture.APP, Prefs.ISLAND_TAP.get(now));

        Styles.delete(page, "Noche");
        assertTrue(Styles.all(page).isEmpty());
        assertEquals("borrarlo no cambia nada", 75, Prefs.PILL_OPACITY.get(Prefs.toBundle(prefs)));
    }

    /** Un estilo listo dice qué partes siguen el color principal, no cuál es. */
    @Test
    public void aLook_keepsTheMainColor() {
        SectionActivity page = section("style", false);
        var prefs = SettingsProvider.prefs(page);
        var edit = prefs.edit().putString(Prefs.MAIN_COLOR.key(), "CUSTOM")
                .putInt(Prefs.MAIN_HUE.key(), 30);
        Prefs.Look one = Prefs.LOOKS.get(4);
        one.put(edit);
        edit.commit();
        Bundle now = Prefs.toBundle(prefs);
        assertTrue(one.isOn(now));
        assertEquals("CUSTOM", now.getString(Prefs.MAIN_COLOR.key()));
        assertEquals("ACCENT", now.getString(Prefs.VOLUME_COLOR.key()));
        assertTrue(new Styles.Style("Mío", now).all().containsKey(Prefs.MAIN_COLOR.key()));
    }

    /** Si SystemUI se cerraba sin parar, la app lo cuenta y deja volver a encender el módulo. */
    @Test
    public void saysWhenTheModuleTurnedItselfOff() {
        SectionActivity page = section("style", false);
        SettingsProvider.paused = true;
        try {
            SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
            assertTrue(texts(page).contains(page.getString(R.string.paused)));
            assertTrue(texts(page).contains(page.getString(R.string.resume)));
        } finally {
            SettingsProvider.paused = false;
        }
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        assertFalse(texts(page).contains(page.getString(R.string.paused)));
    }

    /** Uno guardado antes de que hubiera color principal no lo toca, y se sigue reconociendo. */
    @Test
    public void anOldStyle_leavesNewSettingsAlone() throws Exception {
        SectionActivity page = section("style", false);
        var prefs = SettingsProvider.prefs(page);
        Styles.Style old = Styles.read("{\"format\":\"sysuitweaks-style\",\"name\":\"Viejo\","
                + "\"values\":{\"pill_opacity\":60}}");
        prefs.edit().putString(Prefs.VOLUME_COLOR.key(), "ACCENT").commit();
        var edit = prefs.edit();
        old.put(edit);
        edit.commit();
        Bundle now = Prefs.toBundle(prefs);
        assertEquals(60, Prefs.PILL_OPACITY.get(now));
        assertEquals("ACCENT", now.getString(Prefs.VOLUME_COLOR.key()));
        assertTrue(old.isOn(now));
        assertEquals(List.of(Prefs.PILL_OPACITY.key()), List.copyOf(old.all().keySet()));
    }

    /** Se exporta a un archivo, y en otro móvil se importa igual. */
    @Test
    public void stylesTravelInAFile() throws Exception {
        SectionActivity page = section("style", false);
        StylePicker picker = ReflectionHelpers.getField(page, "picker");
        var prefs = SettingsProvider.prefs(page);
        prefs.edit().putInt(Prefs.PILL_OPACITY.key(), 75).commit();
        picker.save("  Noche 🌙\n ");
        idle(50);
        assertTrue(texts(page).contains("Noche 🌙"));
        File file = File.createTempFile("estilo", ".json");
        var out = new FileOutputStream(file);
        Uri uri = Uri.parse("content://archivos/estilo");
        Shadows.shadowOf(page.getContentResolver()).registerOutputStream(uri, out);
        picker.export(uri);
        String json = new String(Files.readAllBytes(file.toPath()),
                StandardCharsets.UTF_8);
        assertTrue(json, json.contains("Noche 🌙"));

        prefs.edit().putInt(Prefs.PILL_OPACITY.key(), 10).commit();
        importing(page, picker, json);
        assertEquals(75, Prefs.PILL_OPACITY.get(Prefs.toBundle(prefs)));
        assertEquals("no pisa el que ya había", List.of("Noche 🌙", "Noche 🌙 2"),
                Styles.all(page).stream().map(Styles.Style::name).toList());
        picker.importFrom(null); // Se ha echado atrás.
        picker.export(null);
    }

    /** Un archivo lo puede haber escrito cualquiera: ni rompe nada ni toca lo que no es estilo. */
    @Test
    public void aStrangeFile_changesNothingElse() {
        SectionActivity page = section("style", false);
        StylePicker picker = ReflectionHelpers.getField(page, "picker");
        var prefs = SettingsProvider.prefs(page);
        idle(100);
        Bundle before = Prefs.toBundle(prefs);
        for (String bad : new String[] {"", "hola", "[]", "{}", "{\"format\":\"otro\"}",
                "{\"format\":\"sysuitweaks-style\",\"name\":\" \",\"values\":{}}",
                "{\"format\":\"sysuitweaks-style\",\"name\":\"a\"}",
                "{\"format\":\"sysuitweaks-style\",\"name\":\"a\",\"values\":{},\"x\":\""
                        + "x".repeat(Styles.MOST_BYTES) + "\"}"}) {
            importing(page, picker, bad);
        }
        assertTrue(Styles.all(page).isEmpty());
        assertEquals(before.toString(), Prefs.toBundle(prefs).toString());

        importing(page, picker, "{\"format\":\"sysuitweaks-style\",\"name\":\"" + "n".repeat(500)
                + "\",\"values\":{\"pill_opacity\":99999,\"motion\":\"NADA\",\"exit_duration\":\"x\","
                + "\"pill_height\":-5,\"island_enabled\":1,\"restart_request\":\"ya\"}}");
        Bundle now = Prefs.toBundle(prefs);
        assertEquals(40, Styles.all(page).get(0).name().length());
        assertEquals("dentro de sus límites", 100, now.getInt(Prefs.PILL_OPACITY.key()));
        assertEquals(Prefs.PILL_HEIGHT.min(), now.getInt(Prefs.PILL_HEIGHT.key()));
        assertEquals(400, Prefs.EXIT_DURATION.get(now));
        assertEquals(Motion.NATURAL, Prefs.MOTION.get(now));
        assertFalse(Prefs.ISLAND_ENABLED.get(now));
        assertNull(now.getString(SettingsProvider.RESTART_REQUEST));
    }

    private static void importing(SectionActivity page, StylePicker picker, String text) {
        Uri uri = Uri.parse("content://archivos/" + text.hashCode());
        Shadows.shadowOf(page.getContentResolver()).registerInputStream(uri,
                new ByteArrayInputStream(
                        text.getBytes(StandardCharsets.UTF_8)));
        picker.importFrom(uri);
        idle(50);
    }

    /** El carácter elegido llega al desbloqueo, salvo que se haya elegido una curva. */
    @Test
    public void motionAlsoReachesTheUnlock() {
        assertNotEquals(scaleHalfway("NATURAL", "AUTO"), scaleHalfway("CALM", "AUTO"), 1e-3f);
        assertEquals(scaleHalfway("NATURAL", "LINEAR"), scaleHalfway("CALM", "LINEAR"), 0f);
    }

    private static float scaleHalfway(String motion, String curve) {
        Bundle b = new Bundle();
        b.putString(Prefs.MOTION.key(), motion);
        b.putString(Prefs.EXIT_CURVE.key(), curve);
        Pose pose = new Pose();
        new ExitEffect.Params(b).pose(0.4f, false, 1080, 2400, pose);
        return pose.scale;
    }

    /** Un valor que otra versión guardó entre dos pasos no puede cerrar la app. */
    @Test
    public void oddValuesDoNotBreakTheSliders() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).get();
        SettingsProvider.prefs(activity).edit().putInt(Prefs.PILL_ENABLED.key(), 1)
                .putInt(Prefs.PILL_OPACITY.key(), 37).putInt(Prefs.PILL_HEIGHT.key(), 9999).commit();
        SectionActivity shown = section("pill", true);
        idle(50);
        View window = shown.getWindow().getDecorView();
        window.draw(new Canvas(Bitmap.createBitmap(
                window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888)));
    }

    /** Con el dedo, como se usan: al soltarlos la página puede tener que cambiar lo que enseña. */
    @Test
    public void everySliderCanBeDragged() {
        // Si no, el texto que pasa de lado en la vista previa no acabaría nunca.
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Context context = RuntimeEnvironment.getApplication();
        SettingsProvider.prefs(context).edit().putInt(Prefs.PILL_ENABLED.key(), 1)
                .putInt(Prefs.BUBBLE_ENABLED.key(), 1).putInt(Prefs.ISLAND_ENABLED.key(), 1)
                .putString(Prefs.EXIT_STYLE.key(), "CUSTOM")
                .putString(Prefs.MAIN_COLOR.key(), "CUSTOM")
                .putString(Prefs.RIPPLE_COLOR.key(), "CUSTOM").commit();
        for (Prefs.Section one : Prefs.SECTIONS) {
            SectionActivity page = section(one.key(), true);
            // Si no, a los dos segundos sale un aviso arriba y se corre todo.
            SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
            idle(50);
            int sliders = views(page, Slider.class).size();
            for (int i = 0; i < sliders; i++) {
                Slider slider = views(page, Slider.class).get(i);
                float value = slider.getValue();
                drag(page, slider);
                String at = one.key() + ": " + slider.getContentDescription();
                assertNotEquals(at, value, slider.getValue(), 0f);
                assertTrue(at + " sigue en su sitio", slider.isAttachedToWindow());
                assertEquals(at, sliders, views(page, Slider.class).size());
                assertEquals(at, 1, Collections.frequency(texts(page),
                        String.valueOf(slider.getContentDescription())));
            }
        }
    }

    private static void drag(Activity page, View view) {
        view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight()), true);
        idle(50);
        int[] at = new int[2];
        view.getLocationInWindow(at);
        float y = at[1] + view.getHeight() / 2f;
        View window = page.getWindow().getDecorView();
        long began = SystemClock.uptimeMillis();
        for (int i = 0; i <= 8; i++) {
            int action = i == 0 ? MotionEvent.ACTION_DOWN
                    : i == 8 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            MotionEvent event = MotionEvent.obtain(began, SystemClock.uptimeMillis(), action,
                    at[0] + view.getWidth() * (0.2f + 0.08f * Math.min(i, 7)), y, 0);
            window.dispatchTouchEvent(event);
            event.recycle();
            if (i < 8) idle(16);
        }
        idle(400);
    }

    private static <T extends View> List<T> views(Activity page, Class<T> type) {
        List<T> found = new ArrayList<>();
        views(page.getWindow().getDecorView(), type, found);
        return found;
    }

    private static <T extends View> void views(View view, Class<T> type, List<T> into) {
        if (type.isInstance(view)) into.add(type.cast(view));
        if (!(view instanceof ViewGroup group)) return;
        for (int i = 0; i < group.getChildCount(); i++) views(group.getChildAt(i), type, into);
    }

    @Test
    public void appRules_travelWithTheSettings() {
        SharedPreferences prefs = SettingsProvider.prefs(RuntimeEnvironment.getApplication());
        AppRule rule = new AppRule(AppRule.Where.LOCKED, 0xFF30D158);
        var edit = prefs.edit();
        rule.put(edit, "a.b");
        new AppRule(AppRule.Where.EVERYWHERE, 0xFFFF453A).put(edit, "solo.color");
        edit.putString("app:rara", "OTRA zz").putString("app:vacia", "").putString("app:x", "PANEL q")
                .commit();
        Bundle b = Prefs.toBundle(prefs);
        assertEquals(rule, AppRule.of(b, "a.b"));
        assertEquals(AppRule.NONE, AppRule.of(b, "a"));
        assertEquals("de otra versión", AppRule.NONE, AppRule.of(b, "rara"));
        assertEquals(Map.of("a.b", rule, "solo.color",
                new AppRule(AppRule.Where.EVERYWHERE, 0xFFFF453A)), AppRule.all(b));
        edit = prefs.edit();
        AppRule.NONE.put(edit, "a.b");
        edit.commit();
        assertFalse("sin regla no queda nada", prefs.contains("app:a.b"));
        // Un estilo se puede pasar a otra persona: no puede contar qué apps hay.
        assertFalse(Styles.write(new Styles.Style("Mío", b)).contains("app:"));
    }

    /** Arriba las que ya tienen regla, luego las que han avisado hace poco, y después el resto. */
    @Test
    public void appsPage_putsFirstWhatMatters() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        for (String label : List.of("Correo", "Banco", "Ávila", "Dibujo")) install(context, label);
        var edit = SettingsProvider.prefs(context).edit();
        new AppRule(AppRule.Where.PANEL, 0xFF0A84FF).put(edit, "t.dibujo");
        edit.commit();
        SettingsProvider.recentApps = List.of("no.se.ve", "t.correo", "t.dibujo");
        AppsActivity page = Robolectric.buildActivity(AppsActivity.class).setup().get();
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        for (int i = 0; i < 100 && !texts(page).contains("Banco"); i++) {
            Thread.sleep(20);
            idle(32);
        }
        List<String> texts = texts(page);
        assertEquals(texts.toString(), List.of("With their own rules", "Dibujo",
                "Only in the notification panel", "Recent notifications", "Correo", "Other apps",
                "Ávila", "Banco"), texts.subList(texts.indexOf("With their own rules"), texts.size()));
        save(page.getWindow().getDecorView(), "apps_list");
        assertTrue(texts(Robolectric.buildActivity(SettingsActivity.class).setup().get())
                .contains("1 with its own rules"));
        SettingsProvider.recentApps = List.of();
    }

    @Test
    public void appPage_changesItsRule() throws Exception {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Context context = RuntimeEnvironment.getApplication();
        install(context, "Correo");
        SharedPreferences prefs = SettingsProvider.prefs(context);
        prefs.edit().putInt(Prefs.ISLAND_ENABLED.key(), 1).putInt(Prefs.BUBBLE_ENABLED.key(), 1)
                .commit();
        AppActivity page = Robolectric.buildActivity(AppActivity.class,
                new Intent().putExtra(AppActivity.APP, "t.correo")).setup().get();
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        assertEquals("Correo", page.getTitle().toString());
        List<RadioButton> places = views(page, RadioButton.class);
        assertEquals(AppRule.Where.values().length, places.size());
        assertTrue(places.get(0).isChecked());
        for (AppRule.Where where : AppRule.Where.values()) {
            places.get(where.ordinal()).performClick();
            assertEquals(where, AppRule.of(Prefs.toBundle(prefs), "t.correo").where());
            assertEquals(1, places.stream().filter(RadioButton::isChecked).count());
        }
        Resources res = page.getResources();
        int[] colors = res.getIntArray(R.array.app_colors);
        String[] names = res.getStringArray(R.array.app_color_names);
        assertEquals(colors.length, names.length);
        assertEquals(AppRule.Where.values().length, res.getStringArray(R.array.app_where_names).length);
        assertEquals(AppRule.Where.values().length,
                res.getStringArray(R.array.app_where_details).length);
        for (int i = 0; i < colors.length; i++) {
            View swatch = described(page, names[i]);
            swatch.performClick();
            assertTrue(names[i], swatch.isSelected());
            assertEquals("lo demás se queda", new AppRule(AppRule.Where.PANEL, colors[i]),
                    AppRule.of(Prefs.toBundle(prefs), "t.correo"));
        }
        described(page, "Green").performClick();
        places.get(0).performClick();
        idle(1500);
        save(page.getWindow().getDecorView(), "app_island");
        idle(4300);
        save(page.getWindow().getDecorView(), "app_bubble");
        places.get(3).performClick();
        idle(1500);
        save(page.getWindow().getDecorView(), "app_panel");

        page.reset();
        assertFalse(prefs.contains("app:t.correo"));
        assertTrue(views(page, RadioButton.class).get(0).isChecked());
    }

    private static void install(Context context, String label) {
        ApplicationInfo app = new ApplicationInfo();
        app.packageName = "t." + label.toLowerCase(java.util.Locale.ROOT);
        app.nonLocalizedLabel = label;
        PackageInfo info = new PackageInfo();
        info.packageName = app.packageName;
        info.applicationInfo = app;
        var packages = Shadows.shadowOf(context.getPackageManager());
        packages.installPackage(info);
        ResolveInfo opens = new ResolveInfo();
        opens.activityInfo = new ActivityInfo();
        opens.activityInfo.packageName = app.packageName;
        opens.activityInfo.name = "Main";
        opens.activityInfo.applicationInfo = app;
        packages.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER), opens);
    }

    private static View described(Activity page, String description) {
        return views(page, View.class).stream()
                .filter(view -> description.contentEquals(String.valueOf(view.getContentDescription())))
                .findFirst().orElseThrow();
    }

    /** Solo SystemUI puede dar el fondo de pantalla, y la petición se cierra al llegar. */
    @Test
    public void wallpaperComesOnlyFromSystemUi() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertNotNull(SettingsProvider.prefs(activity)
                .getString(SettingsProvider.WALLPAPER_REQUEST, null));
        ShadowContentProvider provider = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        Bundle answer = new Bundle();
        answer.putParcelable(SettingsProvider.IMAGE,
                Bitmap.createBitmap(54, 120, Bitmap.Config.ARGB_8888));
        SettingsProvider.wallpaper = null;
        provider.setCallingPackage("otra.app");
        activity.getContentResolver().call(
                SettingsProvider.URI, SettingsProvider.METHOD_WALLPAPER, null, answer);
        idle(50);
        assertNull(SettingsProvider.wallpaper);
        provider.setCallingPackage("com.android.systemui");
        activity.getContentResolver().call(
                SettingsProvider.URI, SettingsProvider.METHOD_WALLPAPER, null, answer);
        idle(50);
        assertEquals(54, SettingsProvider.wallpaper.getWidth());
        assertNull(SettingsProvider.prefs(activity)
                .getString(SettingsProvider.WALLPAPER_REQUEST, null));
        SettingsProvider.wallpaper = null;
    }

    /** Deja capturas en app/build/previews para revisar los efectos a ojo. */
    @Test
    public void renderPreviews() throws Exception {
        // Sin esto cada fotograma adelanta el reloj y la animación acaba al instante.
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class)
                .setup().get();
        idle(100);
        SettingsProvider.prefs(activity).edit()
                .putString(Prefs.EXIT_STYLE.key(), "CUSTOM")
                .putString(Prefs.RIPPLE_COLOR.key(), "CUSTOM")
                .putInt(Prefs.ISLAND_ENABLED.key(), 1)
                .putInt(Prefs.VOLUME_ENABLED.key(), 1)
                .putInt(Prefs.PANEL_ENABLED.key(), 1)
                .putInt(Prefs.PILL_ENABLED.key(), 1).apply();
        for (Prefs.Section one : Prefs.SECTIONS) {
            SectionActivity shown = section(one.key(), true);
            SettingsProvider.onSystemUiRead.accept(
                    one.key().equals("ripple") ? 3 : BuildConfig.VERSION_CODE);
            idle(400);
            save(shown.getWindow().getDecorView(), "settings_" + one.key());
        }
        SettingsActivity home = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        idle(400);
        save(home.getWindow().getDecorView(), "settings_home");

        // De noche y con el fondo de pantalla del móvil.
        RuntimeEnvironment.setQualifiers("+night");
        SettingsProvider.wallpaper = wallpaper();
        SectionActivity night = section("pill", false);
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        idle(400);
        save(night.getWindow().getDecorView(), "settings_night");
        SettingsProvider.wallpaper = null;
        RuntimeEnvironment.setQualifiers("+notnight");

        PreviewView preview = new PreviewView(activity, 1f);
        activity.setContentView(preview, new android.view.ViewGroup.LayoutParams(380, 580));
        idle(50);
        for (Prefs.Section section : Prefs.SECTIONS) {
            if (section.key().equals("island")) {
                Bundle b = new Bundle();
                b.putInt(Prefs.ISLAND_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(900);
                save(preview, "island_preview");
                idle(1500);
                save(preview, "island_preview_open");
                idle(3300);
                save(preview, "island_preview_charging");
                continue;
            }
            if (section.key().equals("status")) {
                Bundle b = new Bundle();
                preview.play(section, b, 1);
                idle(400);
                save(preview, "status_preview_off");
                b.putInt(Prefs.STATUS_ENABLED.key(), 1);
                b.putInt(Prefs.ISLAND_ENABLED.key(), 1);
                b.putString(Prefs.STATUS_COLOR.key(), MainColor.Use.MAIN.name());
                preview.play(section, b, 1);
                idle(1040);
                save(preview, "status_preview_minute");
                idle(1300);
                save(preview, "status_preview_plugged");
                idle(4200);
                save(preview, "status_preview_island");
                continue;
            }
            if (section.key().equals("controls")) {
                Bundle b = new Bundle();
                View tiles = views(activity, ControlsPreview.class).get(0);
                preview.play(section, b, 1);
                idle(1500);
                assertEquals("apagado no se ve", View.INVISIBLE, tiles.getVisibility());
                b.putInt(Prefs.CONTROLS_ENABLED.key(), 1);
                b.putString(Prefs.CONTROLS_COLOR.key(), MainColor.Use.MAIN.name());
                preview.play(section, b, 1);
                idle(420);
                save(preview, "controls_preview_opening");
                idle(900);
                save(preview, "controls_preview");
                idle(3600);
                save(preview, "controls_preview_song");
                b = new Bundle(b);
                b.putInt(Prefs.CONTROLS_TILES.key(), 0);
                b.putInt(Prefs.CONTROLS_LIGHT.key(), 0);
                b.putInt(Prefs.CONTROLS_SONG.key(), 0);
                preview.play(section, b, 1);
                idle(1800);
                save(preview, "controls_preview_stock");
                b = new Bundle();
                b.putInt(Prefs.CONTROLS_ENABLED.key(), 1);
                b.putInt(Prefs.OUTLINE.key(), 1);
                preview.play(section, b, 1);
                idle(3000);
                save(preview, "controls_preview_outline");
                continue;
            }
            if (section.key().equals("shortcuts")) {
                Bundle b = new Bundle();
                preview.play(section, b, 1);
                idle(1500);
                save(preview, "shortcuts_preview_off");
                b.putInt(Prefs.SHORTCUTS_ENABLED.key(), 1);
                b.putInt(Prefs.PILL_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(900 + 250);
                save(preview, "shortcuts_preview_hold");
                idle(1000);
                save(preview, "shortcuts_preview_on");
                continue;
            }
            if (section.key().equals("back")) {
                Bundle b = new Bundle();
                preview.play(section, b, 1);
                idle(1500);
                save(preview, "back_preview_off");
                b.putInt(Prefs.BACK_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(900);
                save(preview, "back_preview_left");
                idle(2400);
                save(preview, "back_preview_ready");
                idle(1500);
                save(preview, "back_preview_gone");
                continue;
            }
            if (section.key().equals("power")) {
                Bundle b = new Bundle();
                View menu = views(activity, PowerPreview.class).get(0);
                preview.play(section, b, 1);
                idle(1500);
                assertEquals("apagado no sale", View.INVISIBLE, menu.getVisibility());
                b.putInt(Prefs.POWER_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(300 + 110);
                save(preview, "power_preview_neck");
                idle(1300);
                assertEquals(View.VISIBLE, menu.getVisibility());
                save(preview, "power_preview_open");
                idle(500);
                save(preview, "power_preview_press");
                idle(2500);
                assertEquals("y se va", View.INVISIBLE, menu.getVisibility());
                // Se puede cambiar de ajuste a medias, y también sin desenfoque.
                b.putInt(Prefs.POWER_BLUR.key(), 0);
                preview.play(section, b, 1);
                idle(400);
                preview.play(section, b, 1);
                idle(1500);
                save(preview, "power_preview_clear");
                continue;
            }
            if (section.key().equals("panel")) {
                Bundle b = new Bundle();
                View cards = views(activity, PanelPreview.class).get(0);
                assertEquals("cerrado no se ve", View.INVISIBLE, cards.getVisibility());
                preview.play(section, b, 1);
                idle(1500);
                assertEquals("y apagado tampoco", View.INVISIBLE, cards.getVisibility());
                b.putInt(Prefs.PANEL_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(480);
                save(preview, "panel_preview_opening");
                idle(900);
                save(preview, "panel_preview");
                idle(700);
                save(preview, "panel_preview_new");
                b = new Bundle(b);
                b.putInt(Prefs.PANEL_SPLIT.key(), 0);
                b.putInt(Prefs.OUTLINE.key(), 1);
                preview.play(section, b, 1);
                idle(2600);
                save(preview, "panel_preview_joined");
                continue;
            }
            if (section.key().equals("volume")) {
                Bundle b = new Bundle();
                b.putInt(Prefs.VOLUME_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(1700);
                save(preview, "volume_preview");
                idle(1600);
                save(preview, "volume_preview_open");
                b.putString(Prefs.VOLUME_SIDE.key(), "LEFT");
                b.putInt(Prefs.VOLUME_HEIGHT.key(), 70);
                b.putString(Prefs.VOLUME_COLOR.key(), "ACCENT");
                preview.play(section, b, 1);
                idle(1700);
                save(preview, "volume_preview_left");
                continue;
            }
            if (section.key().equals("style")) {
                for (Prefs.Look look : Prefs.LOOKS) {
                    var edit = activity.getSharedPreferences("aspecto", 0).edit();
                    look.put(edit);
                    edit.commit();
                    preview.play(section, Prefs.toBundle(
                            activity.getSharedPreferences("aspecto", 0)), 1);
                    idle(500);
                    save(preview, "look_" + activity.getString(look.name()));
                }
                preview.play(section, new Bundle(), 1);
                idle(400);
                save(preview, "style_lock");
                idle(1200);
                save(preview, "style_player");
                idle(2250);
                save(preview, "style_unlock");
                idle(1000);
                save(preview, "style_island");
                idle(1300);
                save(preview, "style_card");
                continue;
            }
            if (section.style() == null) {
                Bundle b = new Bundle();
                b.putInt(Prefs.PILL_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(300);
                save(preview, "pill_closed");
                idle(1000);
                save(preview, "pill_open");
                idle(2000);
                save(preview, "pill_closed_again");
                continue;
            }
            for (Enum<?> style : section.style().values()) {
                Bundle b = new Bundle();
                b.putString(section.style().key(), style.name());
                if (style == RippleEffect.CONFETTI || style == RippleEffect.SPIRAL) {
                    b.putString(Prefs.RIPPLE_COLOR.key(), "RAINBOW");
                }
                preview.play(section, b, 1);
                idle(section.style() == Prefs.BOUNCER_STYLE ? 350 + 130 : 200);
                save(preview, section.style().key().split("_")[0] + "_" + style.name());
            }
        }
    }

    private static SectionActivity section(String key, boolean advanced) {
        Bundle state = new Bundle();
        state.putBoolean("advanced", advanced);
        return Robolectric.buildActivity(SectionActivity.class,
                new Intent().putExtra(SectionActivity.SECTION, key)).setup(state).get();
    }

    /** Las entradas del manifiesto llevan todo lo que piden los Ajustes de Android. */
    @Test
    public void entriesInAndroidSettings_openTheirSection() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageManager packages = context.getPackageManager();
        ActivityInfo[] all = packages.getPackageInfo(context.getPackageName(),
                PackageManager.GET_ACTIVITIES | PackageManager.GET_META_DATA).activities;
        int entries = 0;
        for (ActivityInfo info : all) {
            Bundle data = info.metaData;
            if (data == null || !data.containsKey("com.android.settings.category")) continue;
            entries++;
            assertTrue(info.name, info.exported);
            // La de gestos es la única de esas páginas que no tiene grupos.
            boolean gestures = data.getString("com.android.settings.category").endsWith(".gestures");
            assertEquals(info.name, !gestures, data.containsKey("com.android.settings.group_key"));
            assertTrue(info.name, data.containsKey("com.android.settings.order"));
            assertFalse(info.name, context.getString(
                    data.getInt("com.android.settings.keywords")).isEmpty());
            String key = data.getString(SettingsProvider.ENTRY);
            if (key == null) {
                assertEquals(SettingsActivity.class.getName(), info.targetActivity);
                continue;
            }
            Prefs.Section section = Prefs.section(key);
            assertNotNull(key, section);
            assertEquals(key, section.title(), info.labelRes);
            assertEquals(key, SettingsProvider.URI.toString(),
                    data.getString("com.android.settings.summary_uri"));
            assertEquals(key, section.main() != null,
                    data.containsKey("com.android.settings.switch_uri"));
            SectionActivity opened = Robolectric.buildActivity(SectionActivity.class,
                    new Intent().setComponent(new ComponentName(context, info.name)))
                    .create().get();
            assertEquals(context.getString(section.title()), opened.getTitle().toString());
        }
        assertEquals(12, entries);
    }

    /** Los Ajustes de Android ven cómo está cada parte y pueden encenderla; las demás apps no. */
    @Test
    public void androidSettings_canReadAndSwitchTheParts() {
        Context context = RuntimeEnvironment.getApplication();
        ShadowContentProvider provider = Shadow.extract(context.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        assertEquals("Off", ask("island", SettingsProvider.METHOD_SUMMARY)
                .getString(SettingsProvider.ENTRY_SUMMARY));
        assertEquals("Zoom in", ask("exit", SettingsProvider.METHOD_SUMMARY)
                .getString(SettingsProvider.ENTRY_SUMMARY));
        Bundle turnOn = entry("island");
        turnOn.putBoolean(SettingsProvider.ENTRY_ON, true);

        provider.setCallingPackage("otra.app");
        assertTrue(call(SettingsProvider.METHOD_TURN, turnOn)
                .getBoolean(SettingsProvider.ENTRY_FAILED));
        assertFalse(ask("island", SettingsProvider.METHOD_IS_ON)
                .getBoolean(SettingsProvider.ENTRY_ON));

        provider.setCallingPackage("com.android.settings");
        assertFalse(call(SettingsProvider.METHOD_TURN, turnOn)
                .getBoolean(SettingsProvider.ENTRY_FAILED));
        assertTrue(ask("island", SettingsProvider.METHOD_IS_ON)
                .getBoolean(SettingsProvider.ENTRY_ON));
        assertTrue(Prefs.ISLAND_ENABLED.get(Prefs.toBundle(SettingsProvider.prefs(context))));
        assertEquals("On", ask("island", SettingsProvider.METHOD_SUMMARY)
                .getString(SettingsProvider.ENTRY_SUMMARY));

        // Lo que no existe, o no se enciende, no cambia nada ni rompe a quien pregunta.
        assertNull(ask("nada", SettingsProvider.METHOD_IS_ON));
        assertTrue(ask("exit", SettingsProvider.METHOD_IS_ON).isEmpty());
    }

    private static Bundle ask(String key, String method) {
        return call(method, entry(key));
    }

    private static Bundle entry(String key) {
        Bundle extras = new Bundle();
        extras.putString(SettingsProvider.ENTRY, key);
        return extras;
    }

    private static Bundle call(String method, Bundle extras) {
        return RuntimeEnvironment.getApplication().getContentResolver().call(SettingsProvider.URI,
                method, SettingsProvider.URI + "/" + method, extras);
    }

    /** Lo que se cambia en una página se ve al volver a la portada. */
    @Test
    public void homeShowsWhatChangedElsewhere() {
        var home = Robolectric.buildActivity(SettingsActivity.class).setup();
        assertFalse(texts(home.get()).contains("On"));
        home.pause().stop();
        SettingsProvider.prefs(home.get()).edit().putInt(Prefs.PILL_ENABLED.key(), 1).commit();
        home.restart().start().resume();
        assertEquals(1, Collections.frequency(texts(home.get()), "On"));
    }

    private static List<String> texts(Activity activity) {
        List<String> all = new ArrayList<>();
        collect(activity.getWindow().getDecorView(), all);
        return all;
    }

    private static void collect(View view, List<String> into) {
        if (view instanceof TextView text) into.add(text.getText().toString());
        if (!(view instanceof ViewGroup group)) return;
        for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), into);
    }

    private static Bitmap wallpaper() {
        Bitmap image = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        canvas.drawColor(0xFF7A3B2E);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 12; i++) {
            paint.setColor(i % 2 == 0 ? 0xFFF2B25C : 0xFF2E4A7A);
            canvas.drawCircle(i * 137 % 540, i * 263 % 1200, 60 + i * 7, paint);
        }
        return image;
    }

    private static void idle(long millis) {
        // Fotograma a fotograma, como una pantalla real.
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private static void save(View view, String name) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(
                view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        File dir = new File("build/previews");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
