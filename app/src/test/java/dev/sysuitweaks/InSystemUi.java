package dev.sysuitweaks;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.HardwareRenderer;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;

import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowContentProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;

/** Lo que comparten las pruebas de los ganchos: el módulo cargado, los ajustes, el tiempo y las láminas. */
abstract class InSystemUi {
    Activity activity;

    final void load() {
        load("com.android.systemui", Activity.class);
    }

    /** @param process la app en la que se mete el módulo */
    final void load(String process, Class<? extends Activity> screen) {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        activity = Robolectric.buildActivity(screen).setup().get();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = process;
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
        ShadowContentProvider app = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(lpp.packageName);
    }

    final void set(Consumer<SharedPreferences.Editor> change) {
        SharedPreferences prefs = SettingsProvider.prefs(activity);
        int serial = prefs.getInt("serial", 0) + 1;
        SharedPreferences.Editor edit = prefs.edit().putInt("serial", serial);
        change.accept(edit);
        edit.apply();
        SettingsProvider.notifyChanged(activity);
        for (int i = 0; i < 200; i++) {
            Object settings = XposedHelpers.getStaticObjectField(Main.class, "settings");
            boolean there = ((Bundle) XposedHelpers.getObjectField(settings, "current"))
                    .getInt("serial") == serial;
            try {
                Thread.sleep(20); // Los lee otro hilo.
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            idle(32);
            if (there) return;
        }
        throw new AssertionError("no llegaron los ajustes: " + XposedBridge.LOG);
    }

    final void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    final int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    static void assertNoErrors() {
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().allMatch(
                l -> l.contains(": active: ") || l.contains("settings read")));
    }

    static boolean logged(String what) {
        return XposedBridge.LOG.stream().anyMatch(l -> l.contains(what));
    }

    static Bitmap wallpaper(int width, int height) {
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, width, height, 0xFF2F6E8F, 0xFFB06A7E,
                Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        return image;
    }

    /** Como se ve, sobre un fondo cualquiera; dibujado con la GPU. */
    final Bitmap shot(View view, float dim, String name) {
        int width = view.getWidth();
        int height = view.getHeight();
        RenderNode node = new RenderNode("prueba");
        node.setPosition(0, 0, width, height);
        Canvas canvas = node.beginRecording();
        canvas.drawBitmap(wallpaper(width, height), 0f, 0f, null);
        canvas.drawColor(Math.round(255 * dim) << 24);
        view.draw(canvas);
        node.endRecording();
        Bitmap image;
        try (ImageReader reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1)) {
            HardwareRenderer renderer = new HardwareRenderer();
            renderer.setSurface(reader.getSurface());
            renderer.setContentRoot(node);
            renderer.createRenderRequest().syncAndDraw();
            try (Image shot = reader.acquireNextImage()) {
                Image.Plane plane = shot.getPlanes()[0];
                Bitmap wide = Bitmap.createBitmap(
                        plane.getRowStride() / 4, height, Bitmap.Config.ARGB_8888);
                wide.copyPixelsFromBuffer(plane.getBuffer());
                image = Bitmap.createBitmap(wide, 0, 0, width, height);
            } finally {
                renderer.destroy();
            }
        }
        File dir = new File("build/previews");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        return image;
    }
}
