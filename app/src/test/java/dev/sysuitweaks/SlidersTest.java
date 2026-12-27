package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.google.android.material.slider.Slider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;

import java.time.Duration;
import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SlidersTest extends InSettings {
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
}
