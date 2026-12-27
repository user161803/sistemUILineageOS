package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Proxy;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BackdropTest {
    /** Android solo manda la zona desenfocada si cambia de sitio; quieta, se perdería sin volver. */
    @Test
    public void keepsAskingForBlurWhileStill() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View view = new View(new Blurring(activity));
        activity.setContentView(view);
        view.layout(0, 0, 400, 800);
        Backdrop backdrop = new Backdrop(view);
        backdrop.attach();
        Drawable blur = ReflectionHelpers.getField(backdrop, "blur");
        assertEquals("BackgroundBlurDrawable", blur.getClass().getSimpleName());

        RectF full = new RectF(0, 0, 400, 800);
        Rect last = new Rect();
        for (int i = 0; i < 6; i++) {
            SystemClock.sleep(500);
            Rect now = draw(backdrop, blur, full, 1f);
            assertEquals("pero no en cada fotograma", now, draw(backdrop, blur, full, 1f));
            assertNotEquals("la vuelve a mandar en el dibujo " + i, last, now);
            assertEquals("cubre la pantalla y no deja borde", new Rect(0, 0, 400, 800),
                    new Rect(now.left, now.top, Math.min(400, now.right), now.bottom));
            last.set(now);
        }

        // A medio abrir se vería temblar el borde, y ahí ya cambia sola.
        RectF half = new RectF(50, 300, 350, 700);
        for (int i = 0; i < 2; i++) {
            assertEquals(new Rect(50, 300, 350, 700), draw(backdrop, blur, half, 0.5f));
        }
        assertSame("no se ha pasado al color liso", blur, ReflectionHelpers.getField(backdrop, "blur"));
    }

    private static Rect draw(Backdrop backdrop, Drawable blur, RectF shape, float progress) {
        backdrop.draw(new Accelerated(), shape, 0f, 60, Color.RED, Color.BLACK,
                Color.BLUE, -1f, 0.5f, progress, 1f);
        return blur.copyBounds();
    }

    /** El desenfoque solo se usa al pintar con la GPU, que aquí no hay. */
    private static final class Accelerated extends Canvas {
        Accelerated() {
            super(Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888));
        }

        @Override
        public boolean isHardwareAccelerated() {
            return true;
        }

        @Override
        public void drawRenderNode(RenderNode node) {}
    }

    private static final class Blurring extends ContextWrapper {
        Blurring(Context base) {
            super(base);
        }

        @Override
        public Object getSystemService(String name) {
            Object service = super.getSystemService(name);
            if (!WINDOW_SERVICE.equals(name)) return service;
            return Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {WindowManager.class}, (proxy, method, args) ->
                            method.getName().equals("isCrossWindowBlurEnabled") ? (Object) true
                                    : method.invoke(service, args));
        }
    }
}
