package dev.sysuitweaks.pill;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;
import java.util.function.BooleanSupplier;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Una tecla del PIN, con el material de la píldora. La vista, lo que escribe y cuándo se ve son de Android:
 * aquí solo se le cambia el fondo y el color, y se mueve con una matriz aparte.
 */
public final class PinKey {
    private static final float SMALLEST = 0.4f;
    private static final int BIRTH_MS = 520;
    private static final float BIRTH_BOUNCE = 0.62f;
    private static final float SWELL = 0.09f;
    private static final int PRESS_MS = 150;
    private static final int RELEASE_MS = 460;
    private static final float RELEASE_BOUNCE = 0.5f;
    private static final int LIGHT_MS = 170;
    private static final int DARKEN_MS = 440;
    private static final int PUSH_MS = 200;
    /** Lo que deja Android de una apagada. */
    private static final float OFF_ICON = 0.38f;
    private static final float OFF_BACK = 0.18f;

    private final View view;
    private final List<TextView> texts;
    private final BooleanSupplier shows;
    private final Back back = new Back();
    private final Surface surface;
    private final Outline outline;
    private final Glide born = new Glide(this::move, 1f / 250);
    private final Glide press = new Glide(this::move, 1f / 500);
    /** Lo que la llena el color, desde donde se ha tocado. */
    private final Glide lit = Glide.fraction(this::light);
    /** Lo que la apartan las de al lado, en px. */
    private final Glide aside = new Glide(this::move, 0.25f);
    private final Glide below = new Glide(this::move, 0.25f);
    private final Runnable birth = this::birth;
    private final Matrix matrix = new Matrix();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final Path clip = new Path();
    /** Se le avisa al tocarla y al soltarla. */
    private PinPad pad;
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private float slowdown = 1f;
    private boolean dressed;
    private boolean pressed;
    /** Lo que tenía de Android. */
    private Drawable stock;
    private final ColorStateList[] stockColors;
    private int base = Color.BLACK;
    private Ink ink = new Ink(Color.WHITE, 0f);
    private int on = Color.WHITE;
    private int onInk = Color.BLACK;
    private int tint;
    private int iconTint;
    private boolean stale;
    private float touchX;
    private float touchY;

    /**
     * @param texts lo que lleva escrito; vacío si lleva un icono
     * @param shows si se puede ver cuál se toca: Android deja esconderlo
     */
    public PinKey(View view, List<TextView> texts, BooleanSupplier shows) {
        this.view = view;
        this.texts = texts;
        this.shows = shows;
        stockColors = new ColorStateList[texts.size()];
        surface = new Surface(view);
        outline = new Outline(view);
        born.set(1f);
    }

    void setPad(PinPad pad) {
        this.pad = pad;
    }

    void dress(Bundle settings, float slowdown) {
        this.settings = settings;
        this.slowdown = slowdown;
        motion = Prefs.MOTION.get(settings);
        surface.setSettings(settings);
        outline.setSettings(settings);
        stale = true;
        dressed = true;
        keepBack();
        follow();
    }

    void undress() {
        if (!dressed) return;
        dressed = false;
        view.removeCallbacks(birth);
        for (Glide glide : new Glide[] {press, lit, aside, below}) glide.set(0f);
        born.set(1f);
        pressed = false;
        view.setAnimationMatrix(null);
        if (view.getBackground() == back) view.setBackground(stock);
        for (int i = 0; i < stockColors.length; i++) {
            if (stockColors[i] != null) texts.get(i).setTextColor(stockColors[i]);
            stockColors[i] = null;
        }
        if (view instanceof ImageView image) image.clearColorFilter();
        tint = 0;
        iconTint = 0;
    }

    void setScenery(Scenery scenery) {
        surface.setScenery(scenery);
        stale = true;
        view.invalidate();
    }

    void recolor() {
        stale = true;
        view.invalidate();
    }

    /** Nace como una gota, pasado ese rato. */
    void enter(long delay) {
        if (!dressed) return;
        for (Glide glide : new Glide[] {press, lit, aside, below}) glide.set(0f);
        pressed = false;
        born.set(0f);
        view.removeCallbacks(birth);
        view.postDelayed(birth, delay);
    }

    private void birth() {
        born.bounceTo(1f, BIRTH_MS * motion.pace() * slowdown, motion.damping(BIRTH_BOUNCE));
    }

    /** La de al lado se ha hinchado, o ya no. */
    void push(float x, float y) {
        boolean leaving = x != 0f || y != 0f;
        float time = (leaving ? PUSH_MS : RELEASE_MS) * motion.pace() * slowdown;
        float damping = leaving ? 1f : motion.damping(RELEASE_BOUNCE);
        aside.bounceTo(x, time, damping);
        below.bounceTo(y, time, damping);
    }

    /** Se llama antes de dibujar cada fotograma. */
    void follow() {
        if (!dressed) return;
        keepBack();
        shape.set(0f, 0f, view.getWidth(), view.getHeight());
        if (surface.look(shape) || stale) {
            stale = false;
            choose();
            view.invalidate();
        }
        color();
    }

    boolean isMoving() {
        for (Glide glide : new Glide[] {born, press, lit, aside, below}) if (glide.isMoving()) return true;
        return false;
    }

    /** Android le pone otro al cambiar de modo; el que es transparente se queda. */
    private void keepBack() {
        Drawable now = view.getBackground();
        if (now == back) return;
        stock = now;
        if (now instanceof GradientDrawable) view.setBackground(back);
    }

    private void choose() {
        Context context = view.getContext();
        int art = MainColor.cover() == 0 ? Color.BLACK : MainColor.cover();
        base = PillView.baseColor(context, settings, art);
        ink = Ink.on(settings, base, surface.behind(), 0f, 1f);
        TileLook look = TileLook.of(context, settings, ink.text() != Color.BLACK);
        on = look.on();
        onInk = look.onInk();
        outline.setColor(outline.color(on, false, ink.text()), true);
    }

    /** Lo que lleva escrito, según lo llena que esté. */
    private void color() {
        // De golpe casi: a medio camino no se leería sobre ninguno de los dos.
        int now = Tone.mix(ink.text(), onInk, Blob.clamp(6f * lit.get() - 2.5f)) | 0xFF000000;
        boolean changed = now != tint;
        tint = now;
        for (int i = 0; i < stockColors.length; i++) {
            TextView text = texts.get(i);
            if (!changed && text.getCurrentTextColor() == now) continue;
            // Si no es el nuestro, lo acaba de poner Android.
            if (stockColors[i] == null || !changed) stockColors[i] = text.getTextColors();
            text.setTextColor(now);
        }
        if (!(view instanceof ImageView image)) return;
        // Android atenúa el icono con su tinte, que este color tapa.
        int icon = PillView.withAlpha(now, iconStrength());
        if (icon == iconTint) return;
        iconTint = icon;
        image.setColorFilter(icon, PorterDuff.Mode.SRC_IN);
    }

    /** Lo que Android deja ver del icono: apagada, el fondo se va más que él. */
    private float iconStrength() {
        if (view.getBackground() != back) return 1f;
        float strength = back.getAlpha() / 255f;
        return view.isEnabled() ? strength : Math.min(1f, strength * OFF_ICON / OFF_BACK);
    }

    private void onState(boolean down) {
        if (pressed == down || down && !shows.getAsBoolean()) return;
        pressed = down;
        float pace = motion.pace() * slowdown;
        if (down) {
            press.springTo(1f, PRESS_MS * pace);
            lit.springTo(1f, LIGHT_MS * pace);
        } else {
            press.bounceTo(0f, RELEASE_MS * pace, motion.damping(RELEASE_BOUNCE));
            lit.springTo(0f, DARKEN_MS * pace);
        }
        if (pad != null) pad.onPress(this, down);
    }

    private void light() {
        view.invalidate();
    }

    private void move() {
        if (!dressed) return;
        float scale = (SMALLEST + (1f - SMALLEST) * born.get()) * (1f + SWELL * press.get());
        matrix.setScale(scale, scale, view.getWidth() / 2f, view.getHeight() / 2f);
        matrix.postTranslate(aside.get(), below.get());
        view.setAnimationMatrix(matrix.isIdentity() ? null : matrix);
    }

    private void draw(Canvas canvas, float corner, float strength) {
        if (strength <= 0f || shape.isEmpty()) return;
        surface.draw(canvas, shape, corner, base, ink.opacity(), strength);
        float full = Blob.clamp(lit.get());
        if (full > 0f) {
            clip.rewind();
            clip.addRoundRect(shape, corner, corner, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(clip);
            // Al soltarla no se encoge: se apaga.
            float reach = pressed ? full : 1f;
            paint.setColor(PillView.withAlpha(on, strength * (pressed ? 1f : full)));
            canvas.drawCircle(touchX, touchY, reach * farthest(), paint);
            canvas.restoreToCount(save);
            surface.edge(canvas, shape, corner, strength * full);
        }
        outline.draw(canvas, shape, corner, outline.shown(), strength);
    }

    /** Desde donde se ha tocado hasta la esquina más lejana. */
    private float farthest() {
        return (float) Math.hypot(Math.max(touchX, shape.width() - touchX),
                Math.max(touchY, shape.height() - touchY));
    }

    private final class Back extends Loan {
        @Override
        float corner() {
            return Math.min(view.getWidth(), view.getHeight()) / 2f
                    * Prefs.PILL_CORNERS.percent(settings);
        }

        @Override
        void paint(Canvas canvas, RectF bounds, float corner, float strength) {
            shape.set(bounds);
            PinKey.this.draw(canvas, corner, strength);
        }

        @Override
        public void setHotspot(float x, float y) {
            touchX = x;
            touchY = y;
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean down = false;
            for (int one : state) down |= one == android.R.attr.state_pressed;
            onState(down);
            return true;
        }
    }
}
