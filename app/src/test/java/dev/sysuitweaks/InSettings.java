package dev.sysuitweaks;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Lo que comparten las pruebas de la app. */
abstract class InSettings {
    static <T extends View> List<T> views(Activity page, Class<T> type) {
        List<T> found = new ArrayList<>();
        views(page.getWindow().getDecorView(), type, found);
        return found;
    }

    static <T extends View> void views(View view, Class<T> type, List<T> into) {
        if (type.isInstance(view)) into.add(type.cast(view));
        if (!(view instanceof ViewGroup group)) return;
        for (int i = 0; i < group.getChildCount(); i++) views(group.getChildAt(i), type, into);
    }

    static SectionActivity section(String key, boolean advanced) {
        Bundle state = new Bundle();
        state.putBoolean("advanced", advanced);
        return Robolectric.buildActivity(SectionActivity.class,
                new Intent().putExtra(SectionActivity.SECTION, key)).setup(state).get();
    }

    static List<String> texts(Activity activity) {
        List<String> all = new ArrayList<>();
        collect(activity.getWindow().getDecorView(), all);
        return all;
    }

    static void collect(View view, List<String> into) {
        if (view instanceof TextView text) into.add(text.getText().toString());
        if (!(view instanceof ViewGroup group)) return;
        for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), into);
    }

    static Bitmap wallpaper() {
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

    static void idle(long millis) {
        // Fotograma a fotograma, como una pantalla real.
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    static void save(View view, String name) throws Exception {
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
