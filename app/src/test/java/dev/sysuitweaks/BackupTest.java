package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xhdpi")
public class BackupTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private final SharedPreferences prefs = SettingsProvider.prefs(context);

    private void fill() {
        var edit = prefs.edit().putInt(Prefs.PILL_ENABLED.key(), 1).putInt(Prefs.PILL_OPACITY.key(), 75)
                .putString(Prefs.ISLAND_TAP.key(), "APP").putInt(Moments.NIGHT_FROM.key(), 1290)
                .putString("auto:night", "own:Mío").putString("auto:mode:7", "look:glass")
                .putString(SettingsProvider.RESTART_REQUEST, "vieja");
        new AppRule(AppRule.Where.LOCKED, 0xFF30D158).put(edit, "a.b");
        edit.commit();
        Styles.save(context, new Styles.Style("Mío", Prefs.toBundle(prefs)));
    }

    /** Vuelve todo, y lo que se había puesto después se va. */
    @Test
    public void bringsEverythingBack() throws Exception {
        fill();
        String saved = Backup.write(context);
        assertFalse("no son ajustes", saved.contains("vieja"));
        Bundle before = Prefs.toBundle(prefs);

        Styles.delete(context, "Mío");
        Styles.save(context, new Styles.Style("Otro", new Bundle()));
        var edit = prefs.edit().clear().putInt(Prefs.BUBBLE_ENABLED.key(), 1)
                .putString("auto:mode:9", "look:vivid").putString("wallpaper_request", "1");
        new AppRule(AppRule.Where.PANEL, 0).put(edit, "c.d");
        edit.commit();

        Backup.read(saved).restore(context);
        Bundle now = Prefs.toBundle(prefs);
        before.remove(SettingsProvider.RESTART_REQUEST);
        assertEquals("lo que no son ajustes no se toca", "1", now.getString("wallpaper_request"));
        now.remove("wallpaper_request");
        assertEquals(before.keySet(), now.keySet());
        for (String key : before.keySet()) assertEquals(key, before.get(key), now.get(key));
        assertEquals(List.of("Mío"), Styles.all(context).stream().map(Styles.Style::name).toList());
        assertEquals(Map.of("a.b", new AppRule(AppRule.Where.LOCKED, 0xFF30D158)), AppRule.all(now));
    }

    @Test
    public void aStrangeFile_changesNothing() throws Exception {
        fill();
        String before = prefs.getAll().toString();
        String good = Backup.write(context);
        for (String bad : new String[] {"", "hola", "[]", "{}", "{\"format\":\"sysuitweaks-style\"}",
                "{\"format\":\"sysuitweaks-backup\"}",
                good.replace("sysuitweaks-style", "otro")}) {
            assertThrows(bad, JSONException.class, () -> Backup.read(bad));
        }
        assertEquals(before, prefs.getAll().toString());

        JSONObject odd = new JSONObject(good);
        odd.getJSONObject("settings").put(Prefs.PILL_OPACITY.key(), 99999)
                .put(Prefs.MOTION.key(), "NADA").put(SettingsProvider.RESTART_REQUEST, "ya");
        odd.getJSONObject("apps").put("x.y", "OTRA zz");
        odd.getJSONObject("moments").put("night", "own:No existe");
        Backup.read(odd.toString()).restore(context);
        Bundle now = Prefs.toBundle(prefs);
        assertEquals("dentro de sus límites", 100, now.getInt(Prefs.PILL_OPACITY.key()));
        assertEquals("NATURAL", now.getString(Prefs.MOTION.key()));
        assertEquals("vieja", now.getString(SettingsProvider.RESTART_REQUEST));
        assertEquals(1, AppRule.all(now).size());
        assertNull(now.getString("auto:night"));
        assertEquals("look:glass", now.getString("auto:mode:7"));
    }

    /** Desde la portada: se guarda en un archivo y, al abrirlo, pregunta antes de cambiar nada. */
    @Test
    public void thePageAsksFirst() {
        fill();
        SettingsActivity page = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        var files = Shadows.shadowOf(page.getContentResolver());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Uri uri = Uri.parse("content://archivos/copia");
        files.registerOutputStream(uri, out);
        page.backUp(uri);
        page.backUp(null); // Se ha echado atrás.
        assertTrue(out.size() > 0);

        prefs.edit().putInt(Prefs.PILL_OPACITY.key(), 5).commit();
        files.registerInputStream(uri, new ByteArrayInputStream(out.toByteArray()));
        page.askRestore(uri);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(5, prefs.getInt(Prefs.PILL_OPACITY.key(), 0));
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(75, prefs.getInt(Prefs.PILL_OPACITY.key(), 0));

        ShadowDialog.reset();
        files.registerInputStream(uri, new ByteArrayInputStream(
                "hola".getBytes(StandardCharsets.UTF_8)));
        page.askRestore(uri);
        page.askRestore(null);
        assertNull(ShadowDialog.getLatestDialog());
        assertEquals(View.VISIBLE, page.getWindow().getDecorView().getVisibility());
        assertNotEquals(0, prefs.getAll().size());
    }
}
