package dev.sysuitweaks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Notification;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;
import android.service.notification.NotificationListenerService.Ranking;
import android.service.notification.StatusBarNotification;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.android.systemui.statusbar.NotificationShelf;
import com.android.systemui.statusbar.notification.PhysicsPropertyAnimator;
import com.android.systemui.statusbar.notification.PhysicsPropertyAnimatorKt;
import com.android.systemui.statusbar.notification.collection.EntryAdapter;
import com.android.systemui.statusbar.notification.row.ActivatableNotificationView;
import com.android.systemui.statusbar.notification.row.ExpandableNotificationRow;
import com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowContentProvider;
import org.robolectric.util.ReflectionHelpers;

import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.NoteCard;

/** Las notificaciones del panel, con la ropa del módulo o con la de Android. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PanelHookTest {
    private static final int GREEN = 0xFF25D366;
    private static final int USUAL_SPACE = 5;

    private Activity activity;
    private NotificationStackScrollLayout stack;
    private float density;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        density = activity.getResources().getDisplayMetrics().density;
        ShadowContentProvider app = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(lpp.packageName);
        stack = new NotificationStackScrollLayout(activity);
        stack.mStatusBarState = 0;
        stack.mShelf = new NotificationShelf(activity);
        stack.addView(stack.mShelf, new FrameLayout.LayoutParams(1000, 100));
        activity.setContentView(stack);
        idle(50);
    }

    @Test
    public void offByDefault() {
        ExpandableNotificationRow row = post("a", GREEN);
        open(0.4f);
        assertNull(card(row));
        assertNull(row.getAnimationMatrix());
        assertEquals(28 * density, row.mRoundableState.maxRadius, 0f);
        assertEquals(0f, row.mRoundableState.topRoundness, 0f);
        assertSpaces(USUAL_SPACE);
        press(row, MotionEvent.ACTION_DOWN);
        idle(300);
        assertNull(row.getAnimationMatrix());
        assertNoErrors();
    }

    @Test
    public void itDressesThemAndUndressesThem() {
        ExpandableNotificationRow before = post("a", GREEN);
        enable();
        ExpandableNotificationRow after = post("b", GREEN);
        for (ExpandableNotificationRow row : new ExpandableNotificationRow[] {before, after}) {
            NoteCard card = card(row);
            assertNotNull(card);
            int[] colors = card.getColors();
            assertEquals("arriba, negra como la isla", 0, colors[0] & 0xFFFFFF);
            assertTrue("abajo, verde", Color.green(colors[2]) > Color.red(colors[2]));
            assertEquals("deja ver el panel desenfocado", 0.65f, Color.alpha(colors[2]) / 255f, 0.01f);
            assertRound(row, 1f);
        }
        assertNotNull("donde se recogen las que no caben, también", card(stack.mShelf));
        assertSpaces(Math.round(8 * density));

        // Android cambia de color o de tema por su cuenta.
        after.mBackgroundNormal.renew();
        assertNull(card(after));
        after.updateBackgroundTint();
        assertNotNull(card(after));
        assertRound(after, 1f);

        set(e -> e.putInt(Prefs.PANEL_SPLIT.key(), 0));
        assertRound(after, 0f);
        assertSpaces(USUAL_SPACE);

        after.setOnKeyguard(true);
        set(e -> e.putInt(Prefs.PANEL_ENABLED.key(), 0));
        assertNull(card(before));
        assertNull(card(after));
        assertNull(card(stack.mShelf));
        assertEquals("con el color que Android le ha dado mientras", ActivatableNotificationView.SOLID,
                layers(after).getColor().getDefaultColor());
        assertEquals(28 * density, after.mRoundableState.maxRadius, 0f);
        assertNoErrors();
    }

    @Test
    public void theCornersOfTheStyle() {
        ExpandableNotificationRow row = post("a", GREEN);
        set(e -> e.putInt(Prefs.PANEL_ENABLED.key(), 1).putInt(Prefs.PILL_CORNERS.key(), 50));
        assertEquals(14 * density, row.mRoundableState.maxRadius, 0.01f);
        assertEquals(14 * density, row.mBackgroundNormal.mCornerRadii[0], 0.01f);
        assertArrayEquals(row.mBackgroundNormal.mCornerRadii,
                ReflectionHelpers.getField(card(row), "radii"), 0f);
        assertNoErrors();
    }

    /** Las de los montones de Android siguen juntas, y las que traen su propio color lo conservan. */
    @Test
    public void whatBelongsToAndroidStays() {
        enable();
        ExpandableNotificationRow child = post("a", GREEN);
        child.mNotificationParent = post("bundle", GREEN);
        child.mNotificationParent.mIsBundle = true;
        child.setIsChildInGroup(true);
        assertNotNull(card(child));
        assertRound(child, 0f);
        child.mNotificationParent = null;
        child.setIsChildInGroup(false);
        assertRound(child, 1f);

        ExpandableNotificationRow painted = post("b", GREEN);
        painted.mBgTint = 0xFF804020;
        painted.updateBackgroundTint();
        assertNull("sin degradado", card(painted).getColors());
        assertEquals(0xFF804020, card(painted).getColor().getDefaultColor());
        assertNoErrors();
    }

    @Test
    public void aColorChosenForTheApp() {
        ExpandableNotificationRow row = post("a", GREEN);
        set(e -> {
            e.putInt(Prefs.PANEL_ENABLED.key(), 1).putString(Prefs.ISLAND_TINT.key(), "BLACK");
        });
        assertEquals("negra del todo", 0, card(row).getColors()[2] & 0xFFFFFF);
        set(e -> e.putString(Prefs.ISLAND_TINT.key(), "CONTENT"));
        int[] green = card(row).getColors();
        assertTrue(Color.green(green[2]) > 0);
        assertNoErrors();
    }

    @Test
    public void theyArriveOneAfterAnotherWithThePanel() {
        enable();
        ExpandableNotificationRow first = post("a", GREEN);
        ExpandableNotificationRow second = post("b", GREEN);
        ExpandableNotificationRow pinned = post("c", GREEN);
        pinned.pinned = true;
        open(0f);
        assertNull("cerrado no hay nada que mover", first.getAnimationMatrix());
        open(0.3f);
        assertTrue(scale(first) < 1f);
        assertTrue("la segunda llega después", scale(second) < scale(first));
        assertNull("un aviso no llega con el panel", pinned.getAnimationMatrix());
        float before = scale(second);
        open(0.6f);
        assertTrue(scale(second) > before);
        open(1f);
        assertNull(first.getAnimationMatrix());
        assertNull(second.getAnimationMatrix());

        open(0.5f);
        set(e -> e.putInt(Prefs.PANEL_ENABLED.key(), 0));
        assertNull("apagado a medias, no se queda encogida", first.getAnimationMatrix());
        assertNoErrors();
    }

    @Test
    public void theHiddenOnesDoNotStayHalfway() {
        enable();
        ExpandableNotificationRow first = post("a", GREEN);
        ExpandableNotificationRow below = post("b", GREEN);
        ExpandableNotificationRow moved = post("c", GREEN);
        open(1f);
        // Al cerrarse, Android deja de enseñar las de abajo antes de que acabe.
        open(0.4f);
        assertTrue(scale(below) < 1f);
        below.setVisibility(View.INVISIBLE);
        ((ViewGroup) moved.getParent()).removeView(moved);
        open(0f);
        open(0.5f);
        assertTrue("lista para cuando se vea", scale(below) > scale(first) - 0.1f);
        open(1f);
        below.setVisibility(View.VISIBLE);
        assertNull("al bajar por la lista sale entera", below.getAnimationMatrix());
        assertNull("la que ya no es de la lista, también", moved.getAnimationMatrix());
        assertNoErrors();
    }

    @Test
    public void theyFollowTheListWhileItIsHalfOpen() {
        enable();
        ExpandableNotificationRow row = post("a", GREEN);
        open(0.5f);
        float before = top(row);
        row.setTranslationY(300f);
        open(0.5f);
        assertEquals("se encoge donde está ahora", before + 300f, top(row), 0.5f);
        assertNoErrors();
    }

    /** @return dónde se ve la parte de arriba */
    private static float top(View row) {
        float[] point = {0f, row.getTranslationY()};
        row.getAnimationMatrix().mapPoints(point);
        return point[1];
    }

    @Test
    public void theySinkWhenPressed() {
        enable();
        ExpandableNotificationRow row = post("a", GREEN);
        open(1f);
        press(row, MotionEvent.ACTION_DOWN);
        idle(300);
        assertEquals(0.97f, scale(row), 0.005f);
        press(row, MotionEvent.ACTION_CANCEL);
        idle(1500);
        assertNull(row.getAnimationMatrix());

        row.mIsSummaryWithChildren = row.expanded = true;
        press(row, MotionEvent.ACTION_DOWN);
        idle(300);
        assertNull("un grupo abierto no se hunde entero", row.getAnimationMatrix());
        assertNoErrors();
    }

    @Test
    public void anOpenGroupComesApartWithTheTouch() throws Exception {
        enable();
        ExpandableNotificationRow group = post("group", GREEN);
        ExpandableNotificationRow first = row("first", GREEN);
        ExpandableNotificationRow last = row("last", GREEN);
        group.group(first, last);
        open(1f);
        idle(500);
        ExpandableNotificationRow.Children inside = group.mChildrenContainer;
        assertFilled(1f, group);
        assertFilled(0f, first, last);
        assertNull(inside.mGroupHeader.background);
        assertEquals(Math.round(4 * density), inside.mDividerHeight);

        // Android no cambia los fondos hasta que ha terminado de estirarlo: aquí ya se están separando.
        group.open(true, true);
        first.setTranslationY(120);
        idle(100);
        float half = fade(first);
        assertTrue("" + half, half > 0.2f && half < 0.95f);
        assertFilled(1f - half, group);
        assertFilled(half, last);
        NoteCard head = (NoteCard) inside.mGroupHeader.background;
        head.setBounds(0, 0, 1000, 170);
        assertEquals("la cabecera no pisa a la primera", 120 - inside.mDividerHeight,
                head.getBounds().height());
        first.setTranslationY(190);
        idle(1500);
        group.open(true, false);
        idle(500);
        assertFilled(0f, group);
        assertFilled(1f, first, last);
        assertRound(first, 1f);
        assertRound(last, 1f);
        assertTrue("la cabecera, vestida", inside.mGroupHeader.background instanceof NoteCard);
        assertEquals(first.mRoundableState.maxRadius,
                inside.mGroupHeaderWrapper.mRoundableState.maxRadius, 0f);
        assertNoErrors();
    }

    @Test
    public void aGroupComesBackTogetherWithoutJumps() {
        enable();
        ExpandableNotificationRow group = post("group", GREEN);
        ExpandableNotificationRow child = row("child", GREEN);
        group.group(child);
        open(1f);
        group.open(true, false);
        idle(1500);
        assertFilled(1f, child);

        group.open(false, true);
        assertEquals("no pierde el fondo de golpe", View.VISIBLE,
                child.mBackgroundNormal.getVisibility());
        float before = fade(child);
        for (int i = 0; i < 40; i++) {
            idle(16);
            float now = fade(child);
            assertTrue(before + " " + now, now <= before && before - now < 0.25f);
            before = now;
            // Android puede volver a decidirlo a medias.
            if (i == 5) group.updateBackgroundTint();
        }
        idle(1000);
        group.open(false, false);
        assertFilled("al terminar no vuelve a salir", 0f, child);
        assertFilled(1f, group);
        assertNull(group.mChildrenContainer.mGroupHeader.background);
        idle(200);
        assertFilled(0f, child);

        // La que sale del grupo vuelve a llevar la suya.
        group.mChildrenContainer.mAttachedChildren.remove(child);
        child.mNotificationParent = null;
        child.setIsChildInGroup(false);
        assertFilled(1f, child);
        assertNoErrors();
    }

    private static void assertFilled(float expected, ExpandableNotificationRow... rows) {
        for (ExpandableNotificationRow row : rows) assertFilled(null, expected, row);
    }

    private static void assertFilled(String why, float expected, ExpandableNotificationRow row) {
        assertEquals(why, expected, fade(row), 0.01f);
        assertEquals(why, expected > 0f ? View.VISIBLE : View.INVISIBLE,
                row.mBackgroundNormal.getVisibility());
    }

    private static float fade(ExpandableNotificationRow row) {
        return ReflectionHelpers.getField(card(row), "fade");
    }

    @Test
    public void anOpenGroupGoesBackToAndroid() {
        enable();
        ExpandableNotificationRow group = post("group", GREEN);
        ExpandableNotificationRow child = row("child", GREEN);
        group.group(child);
        open(1f);
        group.open(true, false);
        idle(1500);
        set(e -> e.putInt(Prefs.PANEL_ENABLED.key(), 0));
        idle(100);
        ExpandableNotificationRow.Children inside = group.mChildrenContainer;
        assertNull(card(group));
        assertEquals(View.INVISIBLE, group.mBackgroundNormal.getVisibility());
        assertEquals(View.VISIBLE, child.mBackgroundNormal.getVisibility());
        assertTrue(inside.mGroupHeader.background instanceof ColorDrawable);
        assertEquals(ExpandableNotificationRow.Children.USUAL_GAP, inside.mDividerHeight);
        assertNoErrors();
    }

    @Test
    public void aTouchNobodyTakesDoesNotSinkIt() {
        enable();
        ExpandableNotificationRow row = post("a", GREEN);
        row.setClickable(false);
        open(1f);
        press(row, MotionEvent.ACTION_DOWN);
        idle(300);
        assertNull(row.getAnimationMatrix());
        assertNoErrors();
    }

    @Test
    public void onTheLockScreen() {
        enable();
        ExpandableNotificationRow row = post("a", GREEN);
        row.setOnKeyguard(true);
        assertNotNull(card(row));
        assertEquals("sin nada desenfocado detrás, opaca", 255, Color.alpha(card(row).getColors()[2]));
        set(e -> e.putInt(Prefs.PANEL_LOCKED.key(), 0));
        assertNull(card(row));
        assertRound(row, 0f);
        set(e -> e.putInt(Prefs.PANEL_LOCKED.key(), 1));

        stack.mStatusBarState = 1;
        stack.mAmbientState.mDozeAmount = 1f;
        open(0f);
        assertEquals("negra en la pantalla siempre activa", 0f,
                ReflectionHelpers.<Float>getField(card(row), "awake"), 0f);
        stack.mStatusBarState = 0;
        row.setOnKeyguard(false);
        assertEquals("con la huella se desbloquea sin pasar por el bloqueo", 1f,
                ReflectionHelpers.<Float>getField(card(row), "awake"), 0f);
        set(e -> e.putInt(Prefs.PANEL_LOCKED.key(), 0));
        assertNotNull("en el panel sí", card(row));
        assertNoErrors();
    }

    /** Los muelles son de Android; el carácter, del estilo. */
    @Test
    public void theyMoveLikeTheStyle() {
        ExpandableNotificationRow row = post("a", GREEN);
        assertEquals(380f, spring(row, true).stiffness, 0f);
        enable();
        assertEquals("natural es como en Android", 380f, spring(row, true).stiffness, 0f);
        set(e -> e.putString(Prefs.MOTION.key(), Motion.CALM.name()));
        PhysicsPropertyAnimator.SpringForce calm = spring(row, true);
        assertTrue(calm.stiffness < 380f);
        assertEquals("sin un solo rebote", 1f, calm.damping, 0f);
        set(e -> e.putString(Prefs.MOTION.key(), Motion.CRISP.name()));
        assertTrue(spring(row, true).stiffness > 380f);
        assertNoErrors();
    }

    /** Android crea algunas fuera del hilo principal, donde no se puede tocar nada. */
    @Test
    public void madeOnAnotherThread() throws Exception {
        enable();
        ExpandableNotificationRow[] made = new ExpandableNotificationRow[1];
        Thread thread = new Thread(() -> made[0] = row("a", GREEN));
        thread.start();
        thread.join();
        assertNull(card(made[0]));
        made[0].updateBackgroundForGroupState();
        assertNotNull(card(made[0]));
        assertNoErrors();
    }

    @Test
    public void theyAreNotKept() throws Exception {
        enable();
        WeakReference<View> gone = new WeakReference<>(row("a", GREEN));
        for (int i = 0; i < 40 && gone.get() != null; i++) {
            System.gc();
            Thread.sleep(25);
        }
        assertNull("se quedaría en memoria para siempre", gone.get());
    }

    /** Si algo no es como se esperaba, todo vuelve a ser de Android y se dice una vez. */
    @Test
    public void ifSomethingFailsAndroidStays() {
        enable();
        ExpandableNotificationRow good = post("a", GREEN);
        open(0.5f);
        assertNotNull(card(good));
        ExpandableNotificationRow bad = post("b", GREEN);
        bad.mRoundableState = null;
        bad.updateBackgroundForGroupState();
        assertNull(card(good));
        assertNull(good.getAnimationMatrix());
        assertRound(good, 0f);
        assertSpaces(USUAL_SPACE);
        post("c", GREEN);
        open(1f);
        assertEquals(1, XposedBridge.LOG.stream()
                .filter(l -> l.contains("leaving the notifications as in Android")).count());
    }

    private void enable() {
        set(e -> e.putInt(Prefs.PANEL_ENABLED.key(), 1));
    }

    private ExpandableNotificationRow post(String key, int color) {
        ExpandableNotificationRow row = row(key, color);
        stack.addView(row, new FrameLayout.LayoutParams(1000, 190));
        idle(32);
        return row;
    }

    private ExpandableNotificationRow row(String key, int color) {
        Notification notification = new Notification.Builder(activity, "canal")
                .setSmallIcon(android.R.drawable.ic_dialog_email).setColor(color).build();
        StatusBarNotification sbn = new StatusBarNotification("app." + key, "app." + key,
                key.hashCode(), key, 1, 1, 0, notification, Process.myUserHandle(), 0);
        return new ExpandableNotificationRow(activity, new EntryAdapter(sbn, new Ranking()));
    }

    /** Lo que hace SystemUI con el dedo: abre un poco más y vuelve a dibujar. */
    private void open(float fraction) {
        stack.mAmbientState.mExpansionFraction = fraction;
        stack.getViewTreeObserver().dispatchOnPreDraw();
    }

    private static void press(View row, int action) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, 20, 20, 0);
        row.dispatchTouchEvent(event);
        event.recycle();
    }

    private static PhysicsPropertyAnimator.SpringForce spring(View row, boolean animated) {
        PhysicsPropertyAnimator.Companion.setProperty(row, "y", 10f, null, animated, null, null);
        return PhysicsPropertyAnimatorKt.obtainPropertyData(row, "y").animator.getSpring();
    }

    private static float scale(View row) {
        assertNotNull(row.getAnimationMatrix());
        float[] values = new float[9];
        row.getAnimationMatrix().getValues(values);
        return values[Matrix.MSCALE_X];
    }

    private static GradientDrawable layers(ActivatableNotificationView row) {
        return (GradientDrawable) ((LayerDrawable) row.mBackgroundNormal.mBackground).getDrawable(0);
    }

    private static NoteCard card(ActivatableNotificationView row) {
        return layers(row) instanceof NoteCard card ? card : null;
    }

    private static void assertRound(ActivatableNotificationView row, float expected) {
        assertEquals(expected, row.mRoundableState.topRoundness, 0f);
        assertEquals(expected, row.mRoundableState.bottomRoundness, 0f);
    }

    private void assertSpaces(int expected) {
        assertEquals(expected, stack.mPaddingBetweenElements);
        assertEquals(expected, stack.mStackScrollAlgorithm.mPaddingBetweenElements, 0f);
        assertEquals(expected, stack.mNotificationStackSizeCalculator.dividerHeight(), 0f);
    }

    /** Cambia ajustes y espera a que SystemUI tenga justo esos, no una lectura anterior. */
    private void set(Consumer<SharedPreferences.Editor> change) {
        SharedPreferences prefs = SettingsProvider.prefs(activity);
        int serial = prefs.getInt("serial", 0) + 1;
        SharedPreferences.Editor edit = prefs.edit().putInt("serial", serial);
        change.accept(edit);
        edit.apply();
        SettingsProvider.notifyChanged(activity);
        for (int i = 0; i < 200; i++) {
            boolean loaded = loadedSerial() == serial;
            await();
            if (loaded) return;
        }
        throw new AssertionError("no llegaron los ajustes: " + XposedBridge.LOG);
    }

    private static int loadedSerial() {
        Object settings = ReflectionHelpers.getStaticField(Main.class, "settings");
        return ((Bundle) XposedHelpers.getObjectField(settings, "current")).getInt("serial");
    }

    private static void await() {
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        idle(32);
    }

    private static void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private static void assertNoErrors() {
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().allMatch(
                l -> l.contains(": active: ") || l.contains("settings read")));
    }
}
