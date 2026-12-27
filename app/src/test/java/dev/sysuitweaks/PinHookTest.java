package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.android.keyguard.KeyguardPINView;
import com.android.keyguard.KeyguardPinBasedInputViewController;
import com.android.keyguard.NumPadButton;
import com.android.keyguard.NumPadKey;
import com.android.keyguard.PinShapeHintingView;
import com.android.keyguard.PinShapeNonHintingView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.List;

import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.PinDrops;

/** El teclado del PIN, con lo que hace SystemUI con él imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PinHookTest extends InSystemUi {
    private KeyguardPINView pad;
    private NumPadKey five;
    private NumPadKey six;
    private NumPadButton delete;
    private PinShapeNonHintingView shapes;
    private Drawable stock;

    @Before
    public void setUp() {
        load();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        pad = new KeyguardPINView(activity);
        root.addView(pad, new FrameLayout.LayoutParams(900, 1400));
        five = (NumPadKey) pad.mViews[2][1];
        six = (NumPadKey) pad.mViews[2][2];
        delete = (NumPadButton) pad.mViews[4][0];
        shapes = (PinShapeNonHintingView) pad.mPasswordEntry.mPinShapeInput;
        stock = five.getBackground();
        frames(64);
    }

    private void on() {
        set(p -> p.putInt("pin_enabled", 1));
    }

    /** Aquí Android no siempre avisa antes de dibujar. */
    private void frames(long millis) {
        for (long t = 0; t < millis; t += 16) {
            idle(16);
            pad.getViewTreeObserver().dispatchOnPreDraw();
        }
    }

    private void show() {
        pad.startAppearAnimation();
        frames(1500);
    }

    private void touch(View key, int action) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, 70f, 150f, 0);
        key.dispatchTouchEvent(event);
        event.recycle();
    }

    private void type(int digits) {
        for (int i = 0; i < digits; i++) {
            shapes.append();
            frames(96);
        }
    }

    private PinDrops drops() {
        for (int i = 0; i < pad.mPasswordEntry.getChildCount(); i++) {
            if (pad.mPasswordEntry.getChildAt(i) instanceof PinDrops drops) return drops;
        }
        return null;
    }

    /** Las que quedan, contando las que se van; se quitan al dibujar. */
    private int left() {
        shot(pad, 0.4f, "pin-al-final");
        return ((List<?>) XposedHelpers.getObjectField(drops(), "drops")).size();
    }

    private static float[] matrix(View view) {
        float[] values = new float[9];
        Matrix matrix = view.getAnimationMatrix();
        (matrix == null ? new Matrix() : matrix).getValues(values);
        return values;
    }

    /** Lo que ha crecido por el centro. */
    private static float scale(View view) {
        return matrix(view)[Matrix.MSCALE_X];
    }

    @Test
    public void offByDefault() {
        show();
        assertSame(stock, five.getBackground());
        touch(five, MotionEvent.ACTION_DOWN);
        frames(400);
        assertEquals("la de Android", 1f, five.mAnimator.expanded, 0f);
        assertNull(drops());
        assertEquals(1f, shapes.getAlpha(), 0f);
        assertNoErrors();
    }

    @Test
    public void theKeysAreBornRowByRow() {
        on();
        pad.startAppearAnimation();
        frames(64);
        assertTrue("la primera, antes", scale(pad.mViews[1][1]) > scale(pad.mViews[4][1]));
        assertEquals(0.4f, scale(pad.mViews[4][0]), 0.01f);
        shot(pad, 0.4f, "pin-naciendo");
        frames(1500);
        for (int i = 0; i < 12; i++) assertNull(pad.mViews[1 + i / 3][i % 3].getAnimationMatrix());
        assertNotEquals(stock, five.getBackground());
        shot(pad, 0.4f, "pin-quieto");
        assertNoErrors();
    }

    @Test
    public void aTouchSwellsItAndMovesTheOthersAside() {
        on();
        show();
        touch(five, MotionEvent.ACTION_DOWN);
        frames(500);
        shot(pad, 0.4f, "pin-tocando");
        assertEquals(1.09f, scale(five), 0.003f);
        assertEquals("la de al lado", dp(3), matrix(six)[Matrix.MTRANS_X], 0.7f);
        assertEquals(0f, matrix(six)[Matrix.MTRANS_Y], 0f);
        assertTrue("la de debajo", matrix(pad.mViews[3][1])[Matrix.MTRANS_Y] > dp(2));
        assertNull("la última fila no llega", pad.mViews[4][1].getAnimationMatrix());
        assertEquals("Android no la toca", 0f, five.mAnimator.expanded, 0f);
        assertNotEquals("se lee sobre el color", Color.WHITE, five.mDigitText.getCurrentTextColor());
        touch(five, MotionEvent.ACTION_UP);
        frames(1500);
        assertNull(five.getAnimationMatrix());
        assertNull(six.getAnimationMatrix());
        assertEquals(Color.WHITE, five.mDigitText.getCurrentTextColor());
        assertNoErrors();
    }

    /** La fila de la llamada de emergencia tiene huecos y no es del teclado. */
    @Test
    public void theEmergencyRowIsLeftAlone() {
        on();
        show();
        assertNull(pad.mEcaView.getBackground());
        assertNull(pad.mEcaView.getAnimationMatrix());
        assertEquals(1f, pad.mEcaView.getAlpha(), 0f);
        assertNoErrors();
    }

    /** Al bloquearse por intentos, Android las atenúa. */
    @Test
    public void disabledKeysAreDim() {
        on();
        show();
        Bitmap before = shot(pad, 0.4f, "pin-quieto");
        for (int i = 0; i < 12; i++) pad.mViews[1 + i / 3][i % 3].setEnabled(false);
        show();
        assertFalse(before.sameAs(shot(pad, 0.4f, "pin-apagado")));
        assertEquals(0.38f, five.mDigitText.getAlpha(), 0.01f);
        assertEquals(45, five.getBackground().getAlpha());
        assertNoErrors();
    }

    /** Con la privacidad mejorada de Android no se puede saber cuál se ha tocado. */
    @Test
    public void enhancedPrivacyShowsNothing() {
        on();
        show();
        Bitmap before = shot(pad, 0.4f, "pin-quieto");
        five.mAnimationsEnabled = false;
        touch(five, MotionEvent.ACTION_DOWN);
        frames(200);
        assertTrue(before.sameAs(shot(pad, 0.4f, "pin-privado")));
        assertNull(six.getAnimationMatrix());
        touch(five, MotionEvent.ACTION_UP);
        frames(200);
        assertTrue(before.sameAs(shot(pad, 0.4f, "pin-privado")));
        assertNoErrors();
    }

    @Test
    public void whatYouTypeIsDrops() {
        on();
        show();
        assertEquals("las de Android no se ven", 0f, shapes.getAlpha(), 0f);
        type(1);
        assertEquals(1, drops().count());
        shapes.append();
        frames(80);
        shot(pad, 0.4f, "pin-separandose");
        type(2);
        assertEquals(4, drops().count());
        frames(1000);
        assertFalse(drops().isMoving());
        shot(pad, 0.4f, "pin-cuatro");
        shapes.delete();
        frames(1000);
        assertEquals(3, drops().count());
        assertNoErrors();
    }

    @Test
    public void aWrongOneShakesAndLeaves() {
        on();
        show();
        type(4);
        frames(800);
        new KeyguardPinBasedInputViewController(pad).wrong();
        assertNoErrors();
        frames(160);
        shot(pad, 0.4f, "pin-mal");
        assertEquals(0, drops().count());
        assertTrue("aún se ven", drops().isMoving());
        frames(1500);
        assertFalse(drops().isMoving());
        assertEquals(0, left());
        // Se escribe otra vez, y ya no están rojas.
        type(2);
        assertEquals(2, drops().count());
        frames(800);
        assertEquals(0f, ((Glide) XposedHelpers.getObjectField(drops(), "wrong")).get(), 0f);
        assertNoErrors();
    }

    /** Se teclea antes de que se hayan ido las de antes. */
    @Test
    public void typingAtOnceAfterAWrongOne() {
        on();
        show();
        type(4);
        new KeyguardPinBasedInputViewController(pad).wrong();
        assertNoErrors();
        frames(200);
        type(1);
        assertEquals(1, drops().count());
        frames(1500);
        assertEquals(1, left());
        assertNoErrors();
    }

    /** Si se sabe cuántas van a ser, se ven los huecos. */
    @Test
    public void withAKnownLengthThereAreHoles() {
        on();
        PinShapeHintingView six = new PinShapeHintingView(activity);
        pad.mPasswordEntry.setShapes(six);
        show();
        assertEquals(0f, six.getAlpha(), 0f);
        six.append();
        six.append();
        frames(1000);
        assertEquals(2, drops().count());
        shot(pad, 0.4f, "pin-huecos");
        pad.mPasswordEntry.setShapes(shapes);
        frames(64);
        assertEquals(0f, shapes.getAlpha(), 0f);
        assertEquals("y la otra, como estaba", 1f, six.getAlpha(), 0f);
        assertNoErrors();
    }

    @Test
    public void thePinIsNeverRead() throws Exception {
        String source = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "src/main/java/dev/sysuitweaks/hook/PinHook.java")));
        assertFalse(source.contains("mText\"") || source.contains("mTextChars") || source.contains("mDigit\""));
    }

    @Test
    public void androidsDropsIfYouPrefer() {
        set(p -> p.putInt("pin_enabled", 1).putInt("pin_drops", 0));
        show();
        assertNull(drops());
        assertEquals(1f, shapes.getAlpha(), 0f);
        set(p -> p.putInt("pin_drops", 1));
        frames(64);
        assertNotNull(drops());
        assertNoErrors();
    }

    /** Al cambiar de tema Android rehace sus animaciones y sus colores. */
    @Test
    public void aThemeChangeDoesNotBringAndroidsBack() {
        on();
        show();
        five.mAnimator.reloadColors();
        five.mDigitText.setTextColor(Color.GREEN);
        five.invalidate();
        frames(64);
        assertEquals(Color.WHITE, five.mDigitText.getCurrentTextColor());
        touch(five, MotionEvent.ACTION_DOWN);
        frames(300);
        assertEquals(0f, five.mAnimator.expanded, 0f);
        touch(five, MotionEvent.ACTION_UP);
        set(p -> p.putInt("pin_enabled", 0));
        assertEquals("el nuevo de Android", Color.GREEN, five.mDigitText.getCurrentTextColor());
        assertNoErrors();
    }

    /** Con el PIN que se acepta solo, borrar no tiene fondo. */
    @Test
    public void theTransparentKeyStaysTransparent() {
        on();
        show();
        ColorDrawable nothing = new ColorDrawable(Color.TRANSPARENT);
        delete.setBackground(nothing);
        frames(64);
        assertSame(nothing, delete.getBackground());
        GradientDrawable back = new GradientDrawable();
        delete.setBackground(back);
        frames(64);
        assertNotEquals(back, delete.getBackground());
        set(p -> p.putInt("pin_enabled", 0));
        assertSame(back, delete.getBackground());
        assertNoErrors();
    }

    @Test
    public void turningItOffGivesEverythingBack() {
        on();
        show();
        type(2);
        Object nothing = five.mAnimator.mExpandAnimatorSet;
        set(p -> p.putInt("pin_enabled", 0));
        assertSame(stock, five.getBackground());
        assertNull(five.getAnimationMatrix());
        assertEquals(NumPadKey.STOCK, five.mDigitText.getCurrentTextColor());
        assertNotEquals(nothing, five.mAnimator.mExpandAnimatorSet);
        assertNull(drops());
        assertEquals(1f, shapes.getAlpha(), 0f);
        assertTrue(pad.getClipChildren());
        touch(five, MotionEvent.ACTION_DOWN);
        frames(400);
        assertEquals(1f, five.mAnimator.expanded, 0f);
        assertNoErrors();
    }

    @Test
    public void aFailureBringsAndroidsBack() {
        on();
        show();
        pad.mViews[1][0] = null;
        XposedHelpers.setObjectField(drops(), "drops", null);
        shapes.append();
        frames(64);
        assertTrue(logged("the PIN pad has failed"));
        assertSame(stock, five.getBackground());
    }
}
