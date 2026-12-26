package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.function.BiConsumer;

import dev.sysuitweaks.anim.Motion;

/** Un volumen: un tubo de pie lleno de líquido hasta donde toque, que se balancea al cambiar. */
@SuppressLint("ViewConstructor")
final class Tube extends View {
    static final int WIDTH_DP = 36;

    private static final int FILL_MS = 340;
    /** Lo que tarda Android en contestar tras soltarlo. */
    private static final int ANSWER_MS = 400;
    private static final int GLYPH_DP = 18;
    /** Del centro del icono y del número al extremo que tienen más cerca. */
    private static final int END_DP = 19;
    /** El cerco negro que lo separa de los que asoman por detrás. */
    private static final int RING_DP = 4;
    /** Lo vacío del tubo. Opaco: al salir se tapan unos a otros. */
    private static final int EMPTY = 0xFF2E2E2E;
    private static final int STEPS = 14;
    /** Las dos ondas: una va de lado a lado y la otra sube por el centro. */
    private static final int TILT_MS = 900;
    private static final int SWELL_MS = 620;
    private static final float LOOSE = 0.16f;
    /** Lo más que se empuja el líquido, en dp por segundo, y cuánto por cada tubo entero de cambio. */
    private static final float HARDEST = 46f;
    private static final float PUSH = 900f;
    /** Cerca de vacío o de lleno no le queda sitio para moverse. */
    private static final float SHALLOW = 0.1f;

    private final Runnable onMove;
    private final BiConsumer<Loudness, Integer> onLevel;
    private final Speaker speaker = new Speaker();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path glass = new Path();
    private final Path liquid = new Path();
    private final RectF tube = new RectF();
    private final Glide level = Glide.fraction(this::moved);
    private final Glide tilt = new Glide(this::moved, 1f);
    private final Glide swell = new Glide(this::moved, 1f);
    private final Runnable settle = this::settle;

    private Loudness what;
    private Motion motion = Motion.NATURAL;
    private float pace = 1f;
    private int color = Color.WHITE;
    private float grown = 1f;
    private float seen = 1f;
    private float lit = 1f;
    private boolean dragging;
    private float from;
    private float startedAt;
    private int asked;
    private int side = 1;

    /**
     * @param onMove se llama en cada fotograma en que se mueve
     * @param onLevel el nivel que pide el dedo
     */
    Tube(Context context, Runnable onMove, BiConsumer<Loudness, Integer> onLevel) {
        super(context);
        this.onMove = onMove;
        this.onLevel = onLevel;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFontFeatureSettings("tnum");
    }

    void setLook(Typeface face, int color, Motion motion, float pace) {
        paint.setTypeface(face);
        this.color = color;
        this.motion = motion;
        this.pace = pace;
        invalidate();
    }

    Loudness what() {
        return what;
    }

    /** @param glides si se ve subir desde donde estaba */
    void set(Loudness next, boolean glides) {
        what = next;
        setContentDescription(next.name());
        // Mientras lo lleva el dedo, manda el dedo.
        if (dragging) return;
        removeCallbacks(settle);
        if (glides) {
            splash(next.part() - level.target());
            level.springTo(next.part(), FILL_MS * pace);
        } else {
            level.set(next.part());
        }
        invalidate();
    }

    /** @param grown de una gota (0) a todo lo largo (1) */
    void setGrown(float grown) {
        if (this.grown == grown) return;
        this.grown = grown;
        invalidate();
    }

    /** @param seen 0..1, cuánto se ve lo que lleva escrito */
    void setSeen(float seen) {
        if (this.seen == seen) return;
        this.seen = seen;
        invalidate();
    }

    /** @param lit 0..1; apagado se confunde con lo negro de detrás, sin dejar ver a los otros */
    void setLit(float lit) {
        if (this.lit == lit) return;
        this.lit = lit;
        invalidate();
    }

    float level() {
        return level.get();
    }

    boolean isMoving() {
        return level.isMoving() || tilt.isMoving() || swell.isMoving();
    }

    /** Lo coge el dedo. */
    void take() {
        removeCallbacks(settle);
        dragging = true;
        from = level.get();
        asked = what.level();
    }

    /** @param down lo que ha bajado el dedo desde que lo cogió, en px */
    void drag(float down) {
        if (!dragging) return;
        float least = what.most() <= 0 ? 0f : (float) what.least() / what.most();
        float next = Math.max(least, Math.min(1f, from - down / Math.max(1, getHeight())));
        float before = level.get();
        if (next == before) return;
        if (next == least || next == 1f) {
            performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK);
        }
        splash(next - before);
        level.set(next);
        int at = what.at(next);
        if (at == asked) return;
        asked = at;
        onLevel.accept(what, at);
    }

    void release() {
        if (!dragging) return;
        dragging = false;
        // Android puede no haber hecho caso, p. ej. si avisa de que está muy alto.
        postDelayed(settle, ANSWER_MS);
    }

    private void settle() {
        if (!dragging) level.springTo(what.part(), FILL_MS * pace);
    }

    /** Empuja el líquido: cuanto más cambia, más se mueve. */
    private void splash(float change) {
        if (Math.abs(change) < 0.001f || !isShown()) return;
        float push = Math.max(-HARDEST, Math.min(HARDEST, PUSH * change)) * density();
        swell.kick(push, SWELL_MS * pace, motion.damping(LOOSE));
        // Una vez hacia cada lado, para que varias seguidas no lo dejen torcido.
        side = -side;
        tilt.kick(0.7f * side * Math.abs(push), TILT_MS * pace, motion.damping(LOOSE));
    }

    private void moved() {
        invalidate();
        onMove.run();
    }

    private static String words(float level) {
        return Math.round(100 * level) + "%";
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        Spoken.bar(info, level.target(), words(level.target()));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        float next = Spoken.asked(level.target(), action, arguments);
        if (Float.isNaN(next)) return super.performAccessibilityAction(action, arguments);
        int at = what.at(next);
        onLevel.accept(what, at);
        setStateDescription(words((float) at / Math.max(1, what.most()))); // Así lo lee.
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float half = getWidth() / 2f + (getHeight() - getWidth()) / 2f * Math.max(0f, grown);
        half = Math.min(half, getHeight() / 2f);
        tube.set(0f, getHeight() / 2f - half, getWidth(), getHeight() / 2f + half);
        float ring = RING_DP * density();
        float round = getWidth() / 2f + ring;
        paint.setColor(Color.BLACK);
        canvas.drawRoundRect(tube.left - ring, tube.top - ring, tube.right + ring,
                tube.bottom + ring, round, round, paint);
        glass.rewind();
        glass.addRoundRect(tube, getWidth() / 2f, getWidth() / 2f, Path.Direction.CW);
        pour();
        canvas.save();
        canvas.clipPath(glass);
        canvas.drawColor(Tone.mix(Color.BLACK, EMPTY, lit));
        paint.setColor(Tone.mix(Color.BLACK, color, lit));
        canvas.drawPath(liquid, paint);
        float seen = this.seen * lit * Math.max(0f, Math.min(1f, (grown - 0.55f) / 0.45f));
        if (seen > 0f) {
            // Negro sobre el líquido y blanco sobre lo vacío.
            canvas.save();
            canvas.clipPath(liquid);
            write(canvas, PillView.withAlpha(Color.BLACK, seen));
            canvas.restore();
            canvas.save();
            canvas.clipOutPath(liquid);
            write(canvas, PillView.withAlpha(Color.WHITE, seen));
            canvas.restore();
        }
        canvas.restore();
    }

    private void pour() {
        float now = Math.max(0f, Math.min(1f, level.get()));
        float still = tube.bottom - now * tube.height();
        float room = Math.min(1f, Math.min(now, 1f - now) / SHALLOW);
        liquid.rewind();
        liquid.moveTo(tube.left, tube.bottom);
        for (int i = 0; i <= STEPS; i++) {
            float across = (float) i / STEPS;
            double turn = Math.PI * across;
            float wave = (float) (tilt.get() * Math.cos(turn) + swell.get() * Math.cos(2 * turn));
            liquid.lineTo(tube.left + across * tube.width(), still + room * wave);
        }
        liquid.lineTo(tube.right, tube.bottom);
        liquid.close();
    }

    private void write(Canvas canvas, int color) {
        float end = END_DP * density();
        float size = GLYPH_DP * density();
        Drawable icon = what == null ? null : what.icon();
        canvas.save();
        canvas.translate(tube.centerX() - size / 2f, tube.bottom - end - size / 2f);
        if (icon == null) {
            speaker.draw(canvas, size, level.get(), color);
        } else {
            icon.setColorFilter(new PorterDuffColorFilter(color | 0xFF000000, PorterDuff.Mode.SRC_IN));
            icon.setAlpha(Color.alpha(color));
            icon.setBounds(0, 0, Math.round(size), Math.round(size));
            icon.draw(canvas);
        }
        canvas.restore();
        paint.setColor(color);
        paint.setTextSize(Type.fit(this, 13, 1.1f * 13 * density()));
        canvas.drawText(String.valueOf(Math.round(100 * level.get())), tube.centerX(),
                tube.top + end - (paint.ascent() + paint.descent()) / 2f, paint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> startedAt = event.getRawY();
            case MotionEvent.ACTION_MOVE -> {
                float down = event.getRawY() - startedAt;
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (!dragging && Math.abs(down) > slop) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    startedAt = event.getRawY();
                    down = 0f;
                    take();
                }
                drag(down);
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release();
            default -> { }
        }
        return true;
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }
}
