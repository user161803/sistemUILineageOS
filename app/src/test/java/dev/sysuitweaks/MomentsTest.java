package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MomentsTest {
    private static final String WORK = new Moments.Mode("w", "Work", true).moment();
    private Context context;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        prefs = SettingsProvider.prefs(context);
        SettingsProvider.modes = List.of();
    }

    @After
    public void tearDown() {
        SettingsProvider.modes = List.of();
    }

    @Test
    public void nightCanCrossMidnight() {
        Bundle b = new Bundle();
        for (int hour = 0; hour < 24; hour++) {
            assertEquals("de serie, de 22 a 7", hour >= 22 || hour < 7,
                    Moments.isNight(b, false, hour * 60));
        }
        b.putInt(Moments.NIGHT_FROM.key(), 60);
        b.putInt(Moments.NIGHT_TO.key(), 6 * 60);
        assertFalse(Moments.isNight(b, true, 59));
        assertTrue(Moments.isNight(b, false, 60));
        assertTrue(Moments.isNight(b, false, 359));
        assertFalse(Moments.isNight(b, false, 360));
        b.putString(Moments.NIGHT_BY.key(), "DARK_THEME");
        assertTrue(Moments.isNight(b, true, 720));
        assertFalse(Moments.isNight(b, false, 120));
    }

    /** SystemUI recibe los valores ya hechos, y al acabar vuelve lo del usuario. */
    @Test
    public void theStyleGoesOnTopAndComesOff() {
        Bundle mine = new Bundle();
        mine.putInt(Prefs.PILL_OPACITY.key(), 35);
        Styles.save(context, new Styles.Style("Mío", mine));
        List<Moments.Choice> choices = Moments.choices(context);
        assertEquals(1 + Prefs.LOOKS.size() + 1, choices.size());
        var edit = prefs.edit().putInt(Prefs.PILL_OPACITY.key(), 80)
                .putInt(Prefs.PILL_ENABLED.key(), 1);
        Moments.put(edit, Moments.NIGHT, choices.get(choices.size() - 1));
        Moments.put(edit, WORK, choices.get(1));
        edit.commit();

        Bundle told = context.getContentResolver().call(
                SettingsProvider.URI, SettingsProvider.METHOD_GET, null, null);
        assertNull("sin nada que mande", Moments.ruling(told, List.of("mode:otro")));
        assertEquals(80, (int) Prefs.PILL_OPACITY.get(Moments.apply(told, null)));
        assertEquals("manda el primero", WORK,
                Moments.ruling(told, List.of("mode:otro", WORK, Moments.NIGHT)));
        Bundle night = Moments.apply(told, Moments.ruling(told, List.of(Moments.NIGHT)));
        assertEquals(35, (int) Prefs.PILL_OPACITY.get(night));
        assertTrue("no enciende ni apaga nada", Prefs.PILL_ENABLED.get(night));
        assertEquals("los de siempre siguen igual", 80, (int) Prefs.PILL_OPACITY.get(told));
        Bundle look = Moments.apply(told, WORK);
        assertTrue("incluido lo que lleva de serie", Prefs.LOOKS.get(0).isOn(look));
    }

    @Test
    public void aDeletedStyleChangesNothing() {
        Styles.save(context, new Styles.Style("Mío", new Bundle()));
        List<Moments.Choice> choices = Moments.choices(context);
        var edit = prefs.edit();
        Moments.put(edit, Moments.NIGHT, choices.get(choices.size() - 1));
        Moments.put(edit, WORK, choices.get(2));
        edit.commit();
        // Por si se borra sin pasar por la página, como al volver a una versión anterior.
        Styles.delete(context, "Mío");
        Bundle told = context.getContentResolver().call(
                SettingsProvider.URI, SettingsProvider.METHOD_GET, null, null);
        assertFalse(Moments.hasStyle(told, Moments.NIGHT));
        assertEquals(0, Moments.chosen(Moments.choices(context), Prefs.toBundle(prefs), Moments.NIGHT));

        edit = prefs.edit();
        Moments.forget(prefs, edit, "Mío");
        edit.commit();
        Bundle left = Prefs.toBundle(prefs);
        assertEquals(List.of("auto:" + WORK),
                left.keySet().stream().filter(key -> key.startsWith("auto:")).toList());
    }

    /** Las claves de los estilos listos se guardan: ni cambian ni se repiten. */
    @Test
    public void looksKeepTheirKeys() {
        assertEquals(List.of("subtle", "glass", "vivid", "minimal", "one"),
                Prefs.LOOKS.stream().map(Prefs.Look::key).toList());
    }

    @Test
    public void thePageShowsWhatRulesNow() throws Exception {
        MomentsActivity page = Robolectric.buildActivity(MomentsActivity.class).setup().get();
        assertFalse("nada que ajustar todavía", texts(page).contains("Night is"));
        assertFalse(texts(page).contains("With a mode on"));

        SettingsProvider.modes = List.of(new Moments.Mode("s", "Sleeping", false),
                new Moments.Mode("w", "Work", true));
        List<Moments.Choice> choices = Moments.choices(page);
        var edit = prefs.edit();
        Moments.put(edit, Moments.NIGHT, choices.get(1));
        Moments.put(edit, WORK, choices.get(2));
        edit.commit();
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        List<String> texts = texts(page);
        assertTrue(texts.toString(), texts.containsAll(List.of("Sleeping", "Work", "Night is")));
        assertTrue(texts.toString(), texts.contains("Right now: Work, with the style “"
                + choices.get(2).name() + "”"));
        page.setHour(Moments.NIGHT_FROM, 21 * 60 + 30);
        assertEquals(21 * 60 + 30, (int) Moments.NIGHT_FROM.get(Prefs.toBundle(prefs)));
        assertTrue(texts(page).toString(), texts(page).stream().anyMatch(t -> t.contains("30")));
        assertEquals("Right now: Work, with the style “" + choices.get(2).name() + "”",
                MomentsActivity.summary(page));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        save(page.getWindow().getDecorView(), "moments");

        prefs.edit().putString(Moments.NIGHT_BY.key(), "DARK_THEME").commit();
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        assertFalse("sin horas que elegir", texts(page).contains("From"));
        // Con el modo quitado, y sin tema oscuro, no manda ninguno.
        SettingsProvider.modes = List.of(new Moments.Mode("w", "Work", false));
        assertNull(MomentsActivity.ruling(page));
        assertEquals("At night, Work", MomentsActivity.summary(page));
    }

    private static List<String> texts(Activity page) {
        List<String> found = new ArrayList<>();
        collect(page.getWindow().getDecorView(), found);
        return found;
    }

    private static void collect(View view, List<String> found) {
        if (view instanceof TextView text) found.add(text.getText().toString());
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), found);
        }
    }

    private static void save(View view, String name) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        File file = new File("build/previews/" + name + ".png");
        file.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
