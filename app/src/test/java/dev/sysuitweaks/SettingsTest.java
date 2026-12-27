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
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RadioButton;

import com.google.android.material.materialswitch.MaterialSwitch;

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

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.Curve;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.anim.Pose;
import dev.sysuitweaks.pill.CardLayout;
import dev.sysuitweaks.pill.IslandView;


@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsTest extends InSettings {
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

    /** El launcher hay que marcarlo aparte; de eso solo se habla donde hace falta. */
    @Test
    public void saysWhenTheLauncherIsMissing() {
        SectionActivity page = section("folders", true);
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        assertFalse("puede que tarde", texts(page).contains(page.getString(R.string.home_inactive)));
        idle(3000);
        assertTrue(texts(page).contains(page.getString(R.string.home_inactive)));
        assertTrue(texts(page).contains(page.getString(R.string.home_restart)));
        SettingsProvider.homePaused = true;
        try {
            SettingsProvider.onHomeRead.accept(BuildConfig.VERSION_CODE);
            assertTrue(texts(page).contains(page.getString(R.string.home_paused)));
        } finally {
            SettingsProvider.homePaused = false;
        }
        SettingsProvider.onHomeRead.accept(BuildConfig.VERSION_CODE - 1);
        assertTrue(texts(page).contains(page.getString(R.string.home_outdated)));
        SettingsProvider.onHomeRead.accept(BuildConfig.VERSION_CODE);
        assertFalse(texts(page).contains(page.getString(R.string.home_outdated)));

        // Al reiniciarlo, contesta el módulo que ya está allí.
        SettingsProvider.onHomeRead.accept(BuildConfig.VERSION_CODE - 1);
        ArrayList<View> found = new ArrayList<>();
        page.getWindow().getDecorView().findViewsWithText(
                found, page.getString(R.string.home_restart), View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        assertTrue(texts(page).contains(page.getString(R.string.home_restarting)));
        assertNotNull(SettingsProvider.prefs(page)
                .getString(SettingsProvider.HOME_RESTART_REQUEST, null));

        SectionActivity other = section("volume", true);
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        idle(3000);
        assertFalse(texts(other).contains(other.getString(R.string.home_inactive)));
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
            assertEquals(key, section.isOn(new Bundle()) != null,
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
        assertTrue(ask("style", SettingsProvider.METHOD_IS_ON).isEmpty());
        // Un efecto se apaga y, al volver, es el que era.
        SettingsProvider.prefs(context).edit()
                .putString(Prefs.EXIT_STYLE.key(), ExitEffect.TILT.name()).commit();
        Bundle exit = entry("exit");
        exit.putBoolean(SettingsProvider.ENTRY_ON, false);
        call(SettingsProvider.METHOD_TURN, exit);
        assertFalse(ask("exit", SettingsProvider.METHOD_IS_ON).getBoolean(SettingsProvider.ENTRY_ON));
        assertEquals("Off", ask("exit", SettingsProvider.METHOD_SUMMARY)
                .getString(SettingsProvider.ENTRY_SUMMARY));
        exit.putBoolean(SettingsProvider.ENTRY_ON, true);
        call(SettingsProvider.METHOD_TURN, exit);
        assertEquals("Fall back", ask("exit", SettingsProvider.METHOD_SUMMARY)
                .getString(SettingsProvider.ENTRY_SUMMARY));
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

    /** Todos los efectos se ven y se eligen, y ninguno se queda fuera de la página. */
    @Test
    public void effectsAreAllOnThePage() {
        for (String key : List.of("exit", "ripple", "bouncer")) {
            Prefs.Section section = Prefs.section(key);
            List<String> shown = new ArrayList<>(List.of("STOCK", "RANDOM"));
            for (var family : EffectPicker.families(section.style())) {
                family.effects().forEach(effect -> shown.add(effect.name()));
            }
            List<String> all = new ArrayList<>();
            for (Enum<?> effect : section.style().values()) all.add(effect.name());
            Collections.sort(shown);
            Collections.sort(all);
            assertEquals(all, shown);
        }
    }

    @Test
    public void effects_pickTurnOffAndShuffle() {
        SectionActivity page = section("bouncer", false);
        List<EffectTile> tiles = views(page, EffectTile.class);
        assertEquals(12, tiles.size());
        assertEquals("Cascade", chosen(tiles));
        List<MaterialSwitch> switches = views(page, MaterialSwitch.class);
        MaterialSwitch main = switches.get(0);
        MaterialSwitch shuffle = switches.get(1);
        assertTrue(main.isChecked());

        tiles.get(4).performClick(); // Tocar uno lo pone.
        assertEquals("Swirl", chosen(tiles));
        assertEquals(BouncerEffect.SPIN, Prefs.BOUNCER_STYLE.get(saved(page)));

        main.performClick();
        assertEquals("", chosen(tiles));
        assertEquals(BouncerEffect.STOCK, Prefs.BOUNCER_STYLE.get(saved(page)));
        main.performClick(); // Vuelve al que estaba.
        assertEquals("Swirl", chosen(tiles));

        shuffle.performClick();
        assertEquals("", chosen(tiles));
        assertEquals(BouncerEffect.RANDOM, Prefs.BOUNCER_STYLE.get(saved(page)));
        main.performClick(); // Apagada tampoco hay uno distinto cada vez.
        assertFalse(shuffle.isChecked());
        main.performClick();
        assertTrue(shuffle.isChecked());
        shuffle.performClick();
        assertEquals("Swirl", chosen(tiles));

        main.performClick();
        tiles.get(0).performClick(); // Elegir uno la enciende.
        assertTrue(main.isChecked());
        assertEquals("Zoom in", chosen(tiles));
        page.finish();
    }

    /** Las colocaciones se eligen viéndolas, y al elegir una aparece cuánto. */
    @Test
    public void recents_layoutIsChosenByLooking() {
        SettingsProvider.prefs(RuntimeEnvironment.getApplication()).edit()
                .putInt(Prefs.RECENTS_ENABLED.key(), 1).commit();
        SectionActivity page = section("recents", false);
        assertEquals("Side by side", chosen(views(page, EffectTile.class)));
        assertFalse(texts(page).contains("How much: 50%"));
        views(page, EffectTile.class).get(2).performClick();
        assertEquals(CardLayout.STACK, Prefs.RECENTS_LAYOUT.get(saved(page)));
        assertTrue(texts(page).contains("How much: 50%"));
        List<EffectTile> tiles = views(page, EffectTile.class);
        assertEquals("Stack", chosen(tiles));
        tiles.get(3).performClick();
        assertEquals("Wheel", chosen(tiles));
        page.finish();
    }

    private static Bundle saved(Activity page) {
        return Prefs.toBundle(SettingsProvider.prefs(page));
    }

    private static String chosen(List<EffectTile> tiles) {
        return tiles.stream().filter(View::isSelected)
                .map(tile -> tile.getContentDescription().toString())
                .collect(java.util.stream.Collectors.joining(", "));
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
}
