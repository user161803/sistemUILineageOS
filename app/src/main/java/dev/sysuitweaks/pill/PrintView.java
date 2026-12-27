package dev.sysuitweaks.pill;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * El icono de la huella, y el candado cuando no vale con ella. Va dentro del de Android, que es quien lo
 * coloca, lo aparta para no quemar la pantalla y lo desvanece.
 *
 * Mientras se lee el dedo, lo que hay justo debajo no se mueve: solo lo que lo rodea.
 */
public final class PrintView extends View {
    public enum Figure { NONE, PRINT, LOCK, OPEN }

    /** Lo que mide lo de detrás, y hasta dónde llega con el dedo encima, en veces la vista. */
    private static final float REST = 0.8f;
    private static final float PRESSED = 1.34f;
    private static final int PRESS_MS = 420;
    private static final float PRESS_BOUNCE = 0.62f;
    private static final int RELEASE_MS = 433;
    private static final float RELEASE_BOUNCE = 0.62f;
    /** Lo que tarda la línea en cerrarse: algo más de lo que suele tardar en leerse. */
    private static final int READ_MS = 520;
    private static final int OPEN_UP_MS = 260;
    private static final float RING_GAP_DP = 5f;
    private static final float RING_WIDTH_DP = 3f;
    private static final float TRACK = 0.16f;
    /** Al acertar: lo que se aleja la línea, y lo que tarda. */
    private static final float ESCAPE_DP = 26f;
    private static final int PASS_MS = 360;
    private static final int BACK_MS = 900;
    private static final int DRAW_MS = 620;
    private static final int ERASE_MS = 240;
    private static final int SHACKLE_MS = 420;
    private static final float SHACKLE_BOUNCE = 0.5f;
    private static final int WAVE_MS = 720;
    private static final int WRONG = 0xFFFF6B5E;
    private static final int BLUSH_MS = 110;
    /** El tirón que da si no era, en dp por segundo. */
    private static final float SHAKE = 820f;
    private static final int SHAKE_MS = 150;
    private static final float SHAKE_LOOSE = 0.16f;
    private static final int HOLD_MS = 460;
    /** En la pantalla siempre activa, más fino: gasta menos y no la quema. */
    private static final float ASLEEP = 0.55f;
    private static final float ON_DARK = 0.45f;
    private static final float ON_LIGHT = 0.16f;
    private static final float CONTRAST = 4f;

    private final Glide print = Glide.fraction(this::invalidate);
    private final Glide lock = Glide.fraction(this::invalidate);
    private final Glide open = new Glide(this::invalidate, 1f / 250);
    private final Glide press = new Glide(this::invalidate, 1f / 250);
    private final Glide read = Glide.fraction(this::invalidate);
    private final Glide gone = Glide.fraction(this::invalidate);
    private final Glide wave = Glide.fraction(this::invalidate);
    private final Glide shake = new Glide(this::invalidate, 0.25f);
    private final Glide wrong = Glide.fraction(this::invalidate);
    private final Glide[] all = {print, lock, open, press, read, gone, wave, shake, wrong};
    private final Runnable calm = () -> wrong.springTo(0f, RELEASE_MS);
    /** Si después de acertar sigue ahí, p. ej. porque hay que deslizar para entrar. */
    private final Runnable comeBack = this::comeBack;

    private final Surface surface = new Surface(this);
    private final Outline outline = new Outline(this);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF icon = new RectF();
    private final RectF shape = new RectF();
    private final RectF around = new RectF();
    private final Path shackle = new Path();
    private final PathMeasure shackleMeasure = new PathMeasure();
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private PrintArt printArt = PrintArt.print(PrintStyle.LINES);
    private PrintArt lockArt = PrintArt.lock(PrintStyle.LINES);
    private Figure figure = Figure.NONE;
    private boolean drop;
    private boolean ring;
    private boolean entrance;
    private float size = 1f;
    private float corners = 1f;
    private float slowdown = 1f;
    /** 0 despierto, 1 en la pantalla siempre activa. */
    private float doze;
    /** El que le pone Android. */
    private int tint = Color.WHITE;
    private int art = Color.BLACK;
    private int base = Color.BLACK;
    private Ink ink = new Ink(Color.WHITE, 0f);
    private int color = Color.WHITE;
    private boolean fast;

    public PrintView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Se puede repetir cada vez que cambian los ajustes. */
    public void dress(Bundle settings, float slowdown) {
        this.settings = settings;
        this.slowdown = slowdown;
        motion = Prefs.MOTION.get(settings);
        PrintStyle style = Prefs.PRINT_STYLE.get(settings);
        printArt = PrintArt.print(style);
        lockArt = PrintArt.lock(style);
        size = Prefs.PRINT_SIZE.percent(settings);
        corners = Prefs.PILL_CORNERS.percent(settings);
        drop = Prefs.PRINT_DROP.get(settings);
        ring = Prefs.PRINT_RING.get(settings);
        entrance = Prefs.PRINT_ENTRANCE.get(settings);
        surface.setSettings(settings);
        outline.setSettings(settings);
        recolor();
    }

    /** @param scenery lo que hay detrás de todo, o null si no se sabe */
    public void setScenery(Scenery scenery) {
        surface.setScenery(scenery);
        recolor();
    }

    /** Dónde va el dibujo dentro de la vista, en px. */
    public void setIcon(float left, float top, float right, float bottom) {
        if (icon.left == left && icon.top == top && icon.right == right && icon.bottom == bottom) return;
        icon.set(left, top, right, bottom);
        invalidate();
    }

    /** @param atOnce si nadie lo está viendo, o el móvil está dormido */
    public void show(Figure figure, boolean atOnce) {
        this.figure = figure;
        boolean locked = figure == Figure.LOCK || figure == Figure.OPEN;
        if (atOnce) {
            for (Glide glide : all) glide.stop();
            print.set(figure == Figure.PRINT ? 1f : 0f);
            lock.set(locked ? 1f : 0f);
            open.set(figure == Figure.OPEN ? 1f : 0f);
            return;
        }
        turn(print, figure == Figure.PRINT);
        turn(lock, locked);
        // Uno recién dibujado ya sale como tiene que estar.
        if (lock.get() == 0f) open.set(figure == Figure.OPEN ? 1f : 0f);
        else if (locked) {
            open.bounceTo(figure == Figure.OPEN ? 1f : 0f, millis(SHACKLE_MS),
                    motion.damping(SHACKLE_BOUNCE));
        }
    }

    public Figure figure() {
        return figure;
    }

    private void turn(Glide glide, boolean on) {
        glide.springTo(on ? 1f : 0f, millis(on ? DRAW_MS : ERASE_MS));
    }

    /** Acaba de verse: se dibuja, o la recorre una onda si ya estaba en la pantalla siempre activa. */
    public void enter(boolean wasThere) {
        if (!wasThere) rest();
        if (!entrance || figure == Figure.NONE) return;
        if (wasThere) {
            wave.set(0f);
            wave.easeTo(1f, millis(WAVE_MS), new LinearInterpolator());
            return;
        }
        Glide now = figure == Figure.PRINT ? print : lock;
        now.set(0f);
        now.springTo(1f, millis(DRAW_MS));
    }

    /** Ha dejado de verse: lo que estuviera a medias no sigue la próxima vez. */
    public void rest() {
        removeCallbacks(calm);
        removeCallbacks(comeBack);
        for (Glide glide : new Glide[] {press, read, gone, wave, shake, wrong}) glide.set(0f);
        show(figure, true);
        hurry(false);
    }

    /** El dedo está encima. */
    public void press() {
        if (gone.target() == 1f) return;
        press.bounceTo(1f, millis(PRESS_MS), motion.damping(PRESS_BOUNCE));
        read.set(0f);
        read.easeTo(1f, millis(READ_MS), new DecelerateInterpolator(1.4f));
    }

    public void release() {
        if (gone.target() == 1f) return;
        press.bounceTo(0f, millis(RELEASE_MS), motion.damping(RELEASE_BOUNCE));
        read.springTo(0f, millis(OPEN_UP_MS));
    }

    /** No era. */
    public void fail() {
        removeCallbacks(calm);
        wrong.springTo(1f, millis(BLUSH_MS));
        shake.kick(SHAKE * density(), millis(SHAKE_MS), SHAKE_LOOSE);
        postDelayed(calm, (long) millis(HOLD_MS));
    }

    /** Era: las líneas se recogen y la que rodeaba el dedo se abre y se va. */
    public void pass() {
        if (gone.target() == 1f) return;
        read.set(1f);
        gone.easeTo(1f, millis(PASS_MS), new DecelerateInterpolator(1.6f));
        removeCallbacks(comeBack);
        postDelayed(comeBack, (long) millis(BACK_MS));
    }

    private void comeBack() {
        press.set(0f);
        read.set(0f);
        gone.springTo(0f, millis(DRAW_MS));
    }

    public boolean isMoving() {
        for (Glide glide : all) if (glide.isMoving()) return true;
        return outline.isMoving();
    }

    /**
     * Se llama antes de dibujar cada fotograma.
     *
     * @param tint el que le pone Android, que sabe si el fondo de pantalla es claro
     * @param art el de la carátula que enseña la píldora, o negro si no hay
     */
    public void follow(float doze, int tint, int art) {
        if (this.doze != doze || this.tint != tint || this.art != art) {
            this.doze = doze;
            this.tint = tint;
            this.art = art;
            recolor();
        }
        settle(0f);
        if (drop && doze < 1f && surface.look(shape)) recolor();
        hurry(isMoving());
    }

    /** El color principal o el del fondo han cambiado. */
    public void recolor() {
        base = PillView.baseColor(getContext(), settings, art);
        ink = drop ? Ink.on(settings, base, surface.behind(), doze, 1f)
                : new Ink(Color.luminance(tint) > 0.4f ? Color.WHITE : Color.BLACK, 0f);
        boolean dark = ink.text() != Color.BLACK;
        boolean mine = Prefs.PRINT_COLOR.get(settings) == MainColor.Use.MAIN;
        int wanted = mine ? Outline.main(getContext(), settings) : tint | 0xFF000000;
        if (drop && doze < 1f) {
            // El de Android cuenta con el fondo de pantalla, no con lo que se le pone detrás.
            int behind = surface.behind() == 0 ? base
                    : Tone.mix(surface.behind(), base, ink.opacity());
            color = readable(wanted, behind, dark);
        } else {
            color = !mine ? wanted : dark ? Tone.lighten(wanted, ON_DARK) : Tone.darken(wanted, ON_LIGHT);
        }
        outline.setColor(outline.color(color, false, ink.text()), true);
        invalidate();
    }

    /** El mismo tono, tan claro o tan oscuro como haga falta para distinguirse de lo que tiene detrás. */
    private static int readable(int color, int behind, boolean dark) {
        float around = Color.luminance(behind) + 0.05f;
        return dark ? Tone.lighten(color, Math.min(1f, Math.max(ON_DARK, CONTRAST * around - 0.05f)))
                : Tone.darken(color, Math.max(0f, Math.min(ON_LIGHT, around / CONTRAST - 0.05f)));
    }

    /** Lo que ocupa lo de detrás. */
    private void settle(float more) {
        float whole = Math.min(getWidth(), getHeight());
        float half = whole / 2f * (REST * size + (PRESSED - REST * size) * Math.max(0f, press.get())) + more;
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        shape.set(x - half, y - half, x + half, y + half);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float awake = 1f - doze;
        float left = 1f - Blob.clamp(gone.get());
        settle(0f);
        int now = Tone.mix(color, WRONG, Blob.clamp(wrong.get())) | 0xFF000000;
        int save = canvas.save();
        canvas.translate(shake.get(), 0f);
        // Con el dedo encima se redondea del todo, como lo que va a leer.
        float corner = shape.width() / 2f * (corners + (1f - corners) * Blob.clamp(press.get()));
        if (drop && awake * left > 0f) {
            surface.draw(canvas, shape, corner, base, ink.opacity(), awake * left);
            outline.draw(canvas, shape, corner, now, awake * left);
        }
        if (ring) drawRing(canvas, corner, now, left);
        drawFigure(canvas, now, left);
        canvas.restoreToCount(save);
    }

    /** Desde arriba y por los dos lados a la vez, hasta cerrarse por debajo del dedo. */
    private void drawRing(Canvas canvas, float corner, int now, float left) {
        float shown = Blob.clamp(read.get());
        if (shown <= 0f || left <= 0f) return;
        float escape = 1f - left;
        float out = (RING_GAP_DP + RING_WIDTH_DP / 2f + ESCAPE_DP * escape) * density();
        around.set(shape);
        around.inset(-out, -out);
        line.setStrokeWidth(RING_WIDTH_DP * density() * (1f - 0.6f * escape));
        line.setColor(PillView.withAlpha(now, TRACK * left * Blob.clamp(4f * shown)));
        canvas.drawOval(around, line);
        line.setColor(PillView.withAlpha(now, left * Blob.clamp(5f * shown)));
        canvas.drawArc(around, -90f - 180f * shown, 360f * shown, false, line);
    }

    private void drawFigure(Canvas canvas, int now, float left) {
        if (icon.isEmpty()) return;
        float scale = Math.min(icon.width(), icon.height()) / PrintArt.SIDE * size;
        float thick = 1f - (1f - ASLEEP) * doze;
        canvas.translate(icon.centerX(), icon.centerY());
        canvas.scale(scale, scale);
        canvas.translate(-PrintArt.SIDE / 2f, -PrintArt.SIDE / 2f);
        paint.setColor(now);
        float passing = wave.get();
        printArt.draw(canvas, paint, Blob.clamp(print.get()) * left, passing, thick);
        float locked = Blob.clamp(lock.get()) * left;
        lockArt.draw(canvas, paint, locked, passing, thick);
        lockArt.drawShackle(canvas, paint, shackle, shackleMeasure, locked, open.get(), thick);
    }

    /** La pantalla va a su frecuencia más alta solo mientras se mueve. */
    private void hurry(boolean fast) {
        if (this.fast == fast || Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return;
        this.fast = fast;
        setRequestedFrameRate(fast ? REQUESTED_FRAME_RATE_CATEGORY_HIGH
                : REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
    }

    private float millis(int millis) {
        return millis * motion.pace() * slowdown;
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    /** Para las pruebas: con qué se dibuja, y lo que se ve de cada cosa, de 0 a 1. */
    public int color() {
        return color;
    }

    public float printed() {
        return print.get() * (1f - gone.get());
    }

    public float locked() {
        return lock.get();
    }

    public float reading() {
        return read.get();
    }

    public float wrong() {
        return wrong.get();
    }
}
