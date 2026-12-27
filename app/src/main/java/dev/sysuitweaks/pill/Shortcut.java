package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Un acceso directo del bloqueo, con el material de la píldora. La vista, el icono, el sitio y lo que
 * hace son de Android: aquí solo se le cambia el fondo, que se entera por su estado de si está pulsado o
 * encendido, y se mueve entero sin tocar nada que Android también mueva.
 */
public final class Shortcut {
    /** Por debajo de esto no se ve: al volver, nace otra vez. */
    private static final float UNSEEN = 0.02f;
    /** Lo que sigue creciendo mientras se mantiene pulsado. */
    private static final float CHARGE = 0.06f;
    private static final int RELEASE_MS = 433;
    private static final float RELEASE_BOUNCE = 0.54f;
    private static final int LIGHT_MS = 460;
    private static final float LIGHT_BOUNCE = 0.74f;
    private static final int DARKEN_MS = 320;
    private static final int FADE_MS = 420;
    /** La línea que se cierra: lo separada que va, su grosor y lo que se abre al acabar, en dp. */
    private static final int RING_GAP = 3;
    private static final float RING_WIDTH = 2.5f;
    private static final int RING_ESCAPE = 9;
    private static final int ESCAPE_MS = 420;
    private static final float TRACK = 0.16f;

    private final ImageView view;
    /** El de Android, para devolvérselo. */
    private final Drawable stock;
    private final Back back = new Back();
    private final Surface surface;
    private final Outline outline;
    private final Blob blob;
    /** 0 apagado, 1 encendido. */
    private final Glide lit = new Glide(this::repaint, 1f / 250);
    /** 0 recién pulsado, 1 cuando ya ha hecho lo suyo. */
    private final Glide hold = new Glide(this::held, 1f / 250);
    /** Al acabar, la línea se abre y se va. */
    private final Glide escape = Glide.fraction(this::repaint);
    /** De un color de la píldora al siguiente. */
    private final Glide fade = Glide.fraction(this::repaint);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final RectF around = new RectF();
    private final Path clip = new Path();
    private final Path ring = new Path();
    private final Path part = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final Matrix matrix = new Matrix();
    /** Lo que lo aleja la píldora al abrir el reproductor. */
    private final Matrix away = new Matrix();
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private boolean dressed;
    private boolean seen;
    private boolean pressed;
    /** Si la última vez se ha llegado al final. */
    private boolean done;
    private boolean fast;
    private int before = Color.BLACK;
    private int art = Color.BLACK;
    private int base = Color.BLACK;
    private Ink ink = new Ink(Color.WHITE, 0f);
    private int on = Color.WHITE;
    private int onInk = Color.BLACK;
    /** Para qué tinta se han elegido esos dos; 0 si hay que volver a mirarlo. */
    private int chosenFor;
    private int tint;

    public Shortcut(ImageView view) {
        this.view = view;
        stock = view.getBackground();
        surface = new Surface(view);
        outline = new Outline(view);
        blob = new Blob(view, this::resize);
        fade.set(1f);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    public ImageView view() {
        return view;
    }

    /**
     * Aleja una vista del bloqueo. Si es uno de estos, sumado a lo que se mueva él.
     *
     * @param matrix desde la esquina de la vista, o null para dejarla en su sitio
     */
    public static void recede(View view, Matrix matrix) {
        if (view.getBackground() instanceof Back back) back.recede(matrix);
        else view.setAnimationMatrix(matrix);
    }

    /** Se puede repetir cada vez que cambian los ajustes. */
    public void dress(Bundle settings) {
        this.settings = settings;
        motion = Prefs.MOTION.get(settings);
        blob.setMotion(motion);
        surface.setSettings(settings);
        outline.setSettings(settings);
        back.setCornerRadii(null);
        chosenFor = 0;
        if (!dressed) {
            dressed = true;
            seen = false;
            blob.appear(false, true);
            view.setBackground(back);
            // Si no, al desvanecerse Android recorta la sombra y la línea.
            view.forceHasOverlappingRendering(false);
        }
        resize();
    }

    /** Lo deja todo como lo tenía Android. */
    public void undress() {
        if (!dressed) return;
        dressed = false;
        for (Glide glide : new Glide[] {lit, hold, escape, fade}) glide.stop();
        blob.settle();
        view.setBackground(stock);
        view.clearColorFilter();
        view.setAnimationMatrix(away.isIdentity() ? null : away);
        view.forceHasOverlappingRendering(true);
        hurry(false);
        tint = 0;
    }

    /** @param scenery lo que hay detrás de todo, o null si no se sabe */
    public void setScenery(Scenery scenery) {
        surface.setScenery(scenery);
        chosenFor = 0;
        repaint();
    }

    /** El color principal o el del fondo han cambiado. */
    public void recolor() {
        chosenFor = 0;
        repaint();
    }

    /**
     * Se llama antes de dibujar cada fotograma.
     *
     * @param art el de la carátula que enseña la píldora, o negro si no hay
     */
    public void follow(int art) {
        if (!dressed) return;
        boolean visible = view.getVisibility() == View.VISIBLE && view.getAlpha() > UNSEEN;
        if (visible != seen) {
            seen = visible;
            blob.appear(visible, !visible);
            if (!visible) settle();
        }
        if (!visible) return;
        if (art != this.art) {
            before = Tone.mix(before, this.art, Blob.clamp(fade.get()));
            this.art = art;
            fade.set(0f);
            fade.springTo(1f, FADE_MS * motion.pace());
        }
        shape.set(0f, 0f, view.getWidth(), view.getHeight());
        if (surface.look(shape)) repaint();
        choose();
        hurry(isMoving());
    }

    public boolean isMoving() {
        for (Glide glide : new Glide[] {lit, hold, escape, fade}) {
            if (glide.isMoving()) return true;
        }
        return blob.isMoving() || outline.isMoving();
    }

    /** Todo a su sitio: si el móvil se duerme a medias, al despertar no sigue por donde iba. */
    private void settle() {
        done = false;
        hold.set(0f);
        escape.set(0f);
        lit.set(lit.target());
        fade.set(1f);
        blob.release();
        hurry(false);
    }

    /** Con qué se pinta. Aparte de dibujar: cambiar el icono pide otro fotograma. */
    private void choose() {
        int cover = Tone.mix(before, art, Blob.clamp(fade.get()));
        base = PillView.baseColor(view.getContext(), settings, cover);
        ink = Ink.on(settings, base, surface.behind(), 0f, 1f);
        if (chosenFor != ink.text()) {
            chosenFor = ink.text();
            TileLook look = TileLook.of(view.getContext(), settings, ink.text() != Color.BLACK);
            on = look.on();
            onInk = look.onInk();
        }
        int now = Tone.mix(ink.text(), onInk, Blob.clamp(2f * lit.get() - 0.5f)) | 0xFF000000;
        if (now == tint) return;
        tint = now;
        // Por encima del tinte que le pone Android cada vez que lo actualiza.
        view.setColorFilter(now);
    }

    private void onState(boolean pressed, boolean activated) {
        float target = activated ? 1f : 0f;
        if (!seen) lit.set(target);
        else if (activated) lit.bounceTo(1f, LIGHT_MS * motion.pace(), motion.damping(LIGHT_BOUNCE));
        else lit.springTo(0f, DARKEN_MS * motion.pace());
        if (this.pressed == pressed) return;
        this.pressed = pressed;
        if (!pressed) {
            blob.release();
            if (!done) letGo();
            return;
        }
        if (!seen) return;
        blob.press(false);
        // Los que no hay que mantener, con el toque hacen lo suyo.
        if (!view.isLongClickable() || !Prefs.SHORTCUTS_RING.get(settings)) return;
        done = false;
        escape.set(0f);
        hold.set(0f);
        // Android cuenta siempre lo mismo, también con las animaciones aceleradas.
        float scale = ValueAnimator.getDurationScale();
        if (scale > 0f) {
            hold.easeTo(1f, ViewConfiguration.getLongPressTimeout() / scale, new LinearInterpolator());
        }
    }

    private void letGo() {
        hold.bounceTo(0f, RELEASE_MS * motion.pace(), motion.damping(RELEASE_BOUNCE));
    }

    private void held() {
        if (pressed && !done && hold.get() >= 1f) {
            done = true;
            escape.easeTo(1f, ESCAPE_MS * motion.pace(), new DecelerateInterpolator(1.6f));
            blob.release();
            letGo();
        }
        resize();
    }

    private void repaint() {
        back.invalidateSelf();
    }

    /** Con una matriz aparte: la escala y el sitio son de Android, que los usa para lo suyo. */
    private void resize() {
        if (!dressed) return;
        float scale = blob.scale() * (1f + CHARGE * hold.get());
        matrix.setScale(scale, scale, view.getWidth() / 2f, view.getHeight() / 2f);
        matrix.postConcat(away);
        view.setAnimationMatrix(matrix.isIdentity() ? null : matrix);
        repaint();
    }

    /** La pantalla va a su frecuencia más alta solo mientras se mueve. */
    private void hurry(boolean fast) {
        if (this.fast == fast || Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return;
        this.fast = fast;
        view.setRequestedFrameRate(fast ? View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                : View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
    }

    private void draw(Canvas canvas, float corner, float strength) {
        if (strength <= 0f || shape.isEmpty()) return;
        surface.draw(canvas, shape, corner, base, ink.opacity(), strength);
        float full = lit.get();
        if (full > 0f) {
            paint.setColor(PillView.withAlpha(on, strength));
            fill(canvas, corner, full);
            surface.edge(canvas, shape, corner, strength * Blob.clamp(full));
        }
        outline.setColor(outline.color(on, false, ink.text()), !seen);
        outline.draw(canvas, shape, corner, outline.shown(), strength);
        float glow = blob.glow() * strength;
        if (glow > 0f) {
            paint.setColor(PillView.withAlpha(ink.text(), glow));
            canvas.drawRoundRect(shape, corner, corner, paint);
        }
        if (done) drawEscape(canvas, corner, strength);
        else if (hold.get() > 0f) drawHold(canvas, corner, strength);
    }

    /** El color sale del centro hasta llenarlo. */
    private void fill(Canvas canvas, float corner, float full) {
        if (full >= 1f) {
            canvas.drawRoundRect(shape, corner, corner, paint);
            return;
        }
        float reach = corner + (float) Math.hypot(shape.width() / 2f - corner, shape.height() / 2f - corner);
        clip.rewind();
        clip.addRoundRect(shape, corner, corner, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        canvas.drawCircle(shape.centerX(), shape.centerY(), full * reach, paint);
        canvas.restoreToCount(save);
    }

    /** La línea que se va cerrando, desde arriba y como un reloj, sobre otra muy tenue. */
    private void drawHold(Canvas canvas, float corner, float strength) {
        float so = Blob.clamp(hold.get());
        float round = surround(RING_GAP, corner);
        line.setStrokeWidth(RING_WIDTH * density());
        line.setColor(PillView.withAlpha(ink.text(), TRACK * strength * Blob.clamp(4f * so)));
        canvas.drawRoundRect(around, round, round, line);
        trace(round);
        part.rewind();
        measure.setPath(ring, false);
        measure.getSegment(0f, so * measure.getLength(), part, true);
        line.setColor(PillView.withAlpha(on, strength * Blob.clamp(5f * so)));
        canvas.drawPath(part, line);
    }

    private void drawEscape(Canvas canvas, float corner, float strength) {
        float gone = Blob.clamp(escape.get());
        if (gone >= 1f) return;
        float round = surround(RING_GAP + RING_ESCAPE * gone, corner);
        line.setStrokeWidth(RING_WIDTH * density() * (1f - 0.6f * gone));
        line.setColor(PillView.withAlpha(on, strength * (1f - gone)));
        canvas.drawRoundRect(around, round, round, line);
    }

    /** @return las esquinas que tiene a esa distancia, en dp */
    private float surround(float gap, float corner) {
        float out = (gap + RING_WIDTH / 2f) * density();
        around.set(shape);
        around.inset(-out, -out);
        return corner == 0f ? 0f : corner + out;
    }

    /** El contorno, empezando por el centro de arriba. */
    private void trace(float round) {
        float wide = 2f * round;
        ring.rewind();
        ring.moveTo(around.centerX(), around.top);
        ring.lineTo(around.right - round, around.top);
        ring.arcTo(around.right - wide, around.top, around.right, around.top + wide, -90f, 90f, false);
        ring.lineTo(around.right, around.bottom - round);
        ring.arcTo(around.right - wide, around.bottom - wide, around.right, around.bottom, 0f, 90f, false);
        ring.lineTo(around.left + round, around.bottom);
        ring.arcTo(around.left, around.bottom - wide, around.left + wide, around.bottom, 90f, 90f, false);
        ring.lineTo(around.left, around.top + round);
        ring.arcTo(around.left, around.top, around.left + wide, around.top + wide, 180f, 90f, false);
        ring.close();
    }

    private float density() {
        return view.getResources().getDisplayMetrics().density;
    }

    /**
     * Al abrir una app desde aquí, Android toma prestado el fondo para que crezca hasta ser la app: lee
     * y cambia sus esquinas, su tamaño y su transparencia. Solo sabe hacerlo con uno de estos.
     */
    private final class Back extends GradientDrawable {
        private int alpha = 255;

        void recede(Matrix matrix) {
            if (matrix == null) away.reset();
            else away.set(matrix);
            resize();
        }

        @Override
        public void draw(Canvas canvas) {
            shape.set(getBounds());
            float[] borrowed = getCornerRadii();
            Shortcut.this.draw(canvas, borrowed != null ? borrowed[0] : getCornerRadius(), alpha / 255f);
        }

        /** Las de la vista: Android lo pregunta con el fondo ya estirado, y luego se las devuelve. */
        @Override
        public float getCornerRadius() {
            return Math.min(view.getWidth(), view.getHeight()) / 2f
                    * Prefs.PILL_CORNERS.percent(settings);
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean pressed = false;
            boolean activated = false;
            for (int one : state) {
                pressed |= one == android.R.attr.state_pressed;
                activated |= one == android.R.attr.state_activated;
            }
            onState(pressed, activated);
            return true;
        }

        @Override
        public void setAlpha(int alpha) {
            if (this.alpha == alpha) return;
            this.alpha = alpha;
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return alpha;
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        /** El color de Android no se le pone a este. */
        @Override
        public void setTintList(ColorStateList tint) {}

        @Override
        public void setTintBlendMode(BlendMode mode) {}

        @Override
        public void setColorFilter(ColorFilter filter) {}
    }
}
