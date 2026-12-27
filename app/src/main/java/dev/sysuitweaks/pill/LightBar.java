package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import dev.sysuitweaks.anim.Motion;

/** El brillo: el tubo de líquido del volumen, tumbado, con un sol al que le crecen los rayos. */
@SuppressLint("ViewConstructor")
public final class LightBar extends View {
    public interface Listener {
        /** @param level 0..1, lo que pide el dedo */
        void onLevel(float level);

        /** El dedo lo ha soltado. */
        void onDone();
    }

    /** Lo mismo que el botón de brillo automático que tiene al lado. */
    public static final int HEIGHT_DP = 52;
    private static final int END_DP = 26;
    private static final int SUN_DP = 24;
    private static final int LETTER_SP = 14;
    private static final int FILL_MS = 340;
    private static final int HOLD_MS = 260;
    /** Lo que tarda Android en contestar tras soltarlo. */
    private static final int ANSWER_MS = 400;
    private static final int STEPS = 18;
    private static final int TILT_MS = 900;
    private static final int SWELL_MS = 620;
    private static final float LOOSE = 0.16f;
    /** Lo más que se empuja el líquido, en dp por segundo, y cuánto por toda la barra de cambio. */
    private static final float HARDEST = 60f;
    private static final float PUSH = 1100f;
    /** Cerca de vacío o de lleno no le queda sitio para moverse. */
    private static final float SHALLOW = 0.06f;
    private static final int RAYS = 8;
    /** Lo que se mueve el dedo antes de que se lo quede la barra: menos que lo que espera el panel. */
    private static final float EAGER = 0.5f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path glass = new Path();
    private final Path liquid = new Path();
    private final RectF body = new RectF();
    private final Glide level = Glide.fraction(this::invalidate);
    private final Glide tilt = new Glide(this::invalidate, 1f);
    private final Glide swell = new Glide(this::invalidate, 1f);
    /** 1 mientras lo lleva el dedo: entonces dice cuánto hay. */
    private final Glide held = Glide.fraction(this::invalidate);
    private final Runnable settle = this::settle;

    private Listener listener;
    private TileLook look = TileLook.stock(true);
    private Motion motion = Motion.NATURAL;
    private float pace = 1f;
    /** El que dice Android; NaN hasta que lo diga. */
    private float told = Float.NaN;
    private boolean down;
    private boolean dragging;
    private float from;
    private float startX;
    private float startY;
    private int side = 1;

    public LightBar(Context context) {
        super(context);
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setFontFeatureSettings("tnum");
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("Brightness");
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** @param slowdown 1 para la velocidad real */
    public void setLook(Typeface face, TileLook look, Motion motion, int slowdown) {
        paint.setTypeface(face);
        this.look = look;
        this.motion = motion;
        pace = motion.pace() * slowdown;
        invalidate();
    }

    /** @param next 0..1, el que hay en el móvil */
    public void set(float next) {
        if (next == told) return;
        boolean first = Float.isNaN(told);
        told = next;
        // Mientras lo lleva el dedo, manda el dedo; y al soltarlo, hasta que Android conteste.
        if (dragging) return;
        removeCallbacks(settle);
        if (first || !isShown()) {
            level.set(next);
        } else {
            splash(next - level.target());
            level.springTo(next, FILL_MS * pace);
        }
    }

    float level() {
        return level.get();
    }

    boolean isMoving() {
        return level.isMoving() || tilt.isMoving() || swell.isMoving() || held.isMoving();
    }

    private void settle() {
        if (!dragging && !Float.isNaN(told)) level.springTo(told, FILL_MS * pace);
    }

    /** Empuja el líquido: cuanto más cambia, más se mueve. */
    private void splash(float change) {
        if (Math.abs(change) < 0.002f || !isShown()) return;
        float push = Math.max(-HARDEST, Math.min(HARDEST, PUSH * change)) * density();
        swell.kick(push, SWELL_MS * pace, motion.damping(LOOSE));
        // Una vez hacia cada lado, para que varias seguidas no lo dejen torcido.
        side = -side;
        tilt.kick(0.7f * side * Math.abs(push), TILT_MS * pace, motion.damping(LOOSE));
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), width),
                resolveSize(Math.round(HEIGHT_DP * density()), height));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        body.set(0f, 0f, getWidth(), getHeight());
        float corner = Math.min(body.height() / 2f, look.corner() * density()
                * HEIGHT_DP / TileLook.HEIGHT_DP);
        glass.rewind();
        glass.addRoundRect(body, corner, corner, Path.Direction.CW);
        pour();
        canvas.save();
        canvas.clipPath(glass);
        canvas.drawColor(look.off());
        paint.setColor(look.on());
        canvas.drawPath(liquid, paint);
        // De un color sobre el líquido, y de otro sobre lo vacío.
        canvas.save();
        canvas.clipPath(liquid);
        write(canvas, look.onInk());
        canvas.restore();
        canvas.save();
        canvas.clipOutPath(liquid);
        write(canvas, look.ink());
        canvas.restore();
        if (Color.alpha(look.line()) > 0) {
            // La mitad de fuera se recorta.
            pen.setStrokeWidth(2f * TileLook.LINE_DP * density());
            pen.setColor(look.line());
            canvas.drawPath(glass, pen);
        }
        canvas.restore();
    }

    private boolean isMirrored() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** @param along desde donde empieza la barra, en px */
    private float x(float along) {
        return isMirrored() ? getWidth() - along : along;
    }

    private void pour() {
        float now = Math.max(0f, Math.min(1f, level.get()));
        float still = now * body.width();
        float room = Math.min(1f, Math.min(now, 1f - now) / SHALLOW);
        liquid.rewind();
        liquid.moveTo(x(0f), body.top);
        for (int i = 0; i <= STEPS; i++) {
            float down = (float) i / STEPS;
            double turn = Math.PI * down;
            float wave = (float) (tilt.get() * Math.cos(turn) + swell.get() * Math.cos(2 * turn));
            liquid.lineTo(x(still + room * wave), body.top + down * body.height());
        }
        liquid.lineTo(x(0f), body.bottom);
        liquid.close();
    }

    private void write(Canvas canvas, int color) {
        float end = END_DP * density();
        sun(canvas, x(end), body.centerY(), SUN_DP * density(), color);
        float shown = Math.max(0f, Math.min(1f, held.get()));
        if (shown <= 0f) return;
        paint.setColor(PillView.withAlpha(color, shown));
        paint.setTextSize(Type.fit(this, LETTER_SP, 1.3f * LETTER_SP * density()));
        paint.setTextAlign(isMirrored() ? Paint.Align.LEFT : Paint.Align.RIGHT);
        canvas.drawText(words(level.get()), x(body.width() - 0.75f * end),
                body.centerY() - (paint.ascent() + paint.descent()) / 2f, paint);
    }

    /** Cuanta más luz, más largos los rayos, y dan un poco de vuelta. */
    private void sun(Canvas canvas, float x, float y, float size, int color) {
        float now = Math.max(0f, Math.min(1f, level.get()));
        paint.setColor(color);
        canvas.drawCircle(x, y, size * (0.17f + 0.035f * now), paint);
        pen.setColor(color);
        pen.setStrokeWidth(0.085f * size);
        float near = size * (0.32f + 0.01f * now);
        float far = near + size * (0.012f + 0.11f * now);
        canvas.save();
        canvas.rotate(90f * now, x, y);
        for (int i = 0; i < RAYS; i++) {
            canvas.drawLine(x, y - near, x, y - far, pen);
            canvas.rotate(360f / RAYS, x, y);
        }
        canvas.restore();
    }

    private static String words(float level) {
        return Math.round(100 * Math.max(0f, Math.min(1f, level))) + "%";
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (isEnabled()) Spoken.bar(info, level.target(), words(level.target()));
        else info.setStateDescription(words(level.target()));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        float next = isEnabled() ? Spoken.asked(level.target(), action, arguments) : Float.NaN;
        if (Float.isNaN(next)) return super.performAccessibilityAction(action, arguments);
        jump(next);
        setStateDescription(words(next)); // Así lo lee.
        return true;
    }

    /** De una vez hasta ahí, como si se arrastrara. */
    private void jump(float next) {
        splash(next - level.target());
        level.springTo(next, FILL_MS * pace);
        if (listener != null) {
            listener.onLevel(next);
            listener.onDone();
        }
        answer();
    }

    private void answer() {
        removeCallbacks(settle);
        // Android puede no haber hecho caso, p. ej. si el móvil está muy caliente.
        postDelayed(settle, ANSWER_MS);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() && !down) return false; // Android explica por qué no se puede.
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                down = true;
                startX = event.getX();
                startY = event.getY();
                held.springTo(1f, HOLD_MS * pace);
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!down) return true;
                float along = event.getX() - startX;
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (!dragging && Math.abs(along) > EAGER * slop
                        && Math.abs(along) > Math.abs(event.getY() - startY)) {
                    // En vertical se sigue pudiendo cerrar el panel desde aquí.
                    getParent().requestDisallowInterceptTouchEvent(true);
                    dragging = true;
                    removeCallbacks(settle);
                    from = level.get();
                    startX = event.getX();
                    along = 0f;
                }
                if (dragging) drag(isMirrored() ? -along : along);
            }
            case MotionEvent.ACTION_UP -> {
                if (!dragging && down && Math.hypot(event.getX() - startX, event.getY() - startY)
                        <= ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    float at = event.getX() / Math.max(1, getWidth());
                    jump(Math.max(0f, Math.min(1f, isMirrored() ? 1f - at : at)));
                }
                release();
            }
            case MotionEvent.ACTION_CANCEL -> release();
            default -> { }
        }
        return true;
    }

    private void drag(float along) {
        float before = level.get();
        float next = Math.max(0f, Math.min(1f, from + along / Math.max(1, getWidth())));
        if (next == before) return;
        if (next == 0f || next == 1f) {
            performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK);
        }
        splash(next - before);
        level.set(next);
        if (listener != null) listener.onLevel(next);
    }

    private void release() {
        down = false;
        held.springTo(0f, 2 * HOLD_MS * pace);
        if (!dragging) return;
        dragging = false;
        if (listener != null) {
            // Otra vez: entretanto Android ha podido contestar a una de las de antes, y se quedaría con esa.
            listener.onLevel(level.get());
            listener.onDone();
        }
        answer();
    }

    @Override
    protected void onDetachedFromWindow() {
        // Si el panel se cierra con el dedo puesto, que no se quede esperándolo.
        if (dragging) release();
        down = false;
        removeCallbacks(settle);
        super.onDetachedFromWindow();
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }
}
