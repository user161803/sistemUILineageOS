package dev.sysuitweaks.pill;

import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;

import dev.sysuitweaks.anim.Motion;

/** La batería: una cápsula como la isla, tumbada y con tanto líquido como carga quede. */
public final class Cell extends Drawable {
    /** Cómo es la batería de la barra de estado. */
    public enum Look { NUMBER, PLAIN, ANDROID }

    /**
     * @param level 0..1
     * @param saving con el ahorro de batería
     */
    public record Charge(float level, boolean plugged, boolean saving) {
        private Mood mood() {
            if (plugged) return Mood.PLUGGED;
            if (saving) return Mood.SAVING;
            return level <= LOW ? Mood.LOW : Mood.USUAL;
        }
    }

    /** Con qué color se llena, sobre algo oscuro y sobre algo claro. */
    private enum Mood {
        USUAL(0, 0), PLUGGED(0xFF30D158, 0xFF28A745), SAVING(0xFFFFD60A, 0xFFD69E00),
        LOW(0xFFFF453A, 0xFFE0281E);

        final int light;
        final int dark;

        Mood(int light, int dark) {
            this.light = light;
            this.dark = dark;
        }
    }

    /** En sp, como los demás iconos de la barra: crecen con la letra del sistema. */
    private static final float WIDTH = 27f;
    private static final float HEIGHT = 14f;
    /** Android avisa de que queda poca justo ahí. */
    private static final float LOW = 0.2f;
    private static final float EMPTY = 0.34f;
    private static final float LETTER = 0.79f;
    private static final float BOLT = 0.62f;
    private static final float BOLT_GAP = 0.03f;
    /** Lo que se deja libre entre los dos extremos, que son redondos. */
    private static final float MARGIN = 0.6f;
    private static final int STEPS = 18;
    private static final int FILL_MS = 520;
    private static final int MOOD_MS = 380;
    /** Las dos ondas del líquido, como las del volumen. */
    private static final int TILT_MS = 1100;
    private static final int SWELL_MS = 760;
    private static final float LOOSE = 0.15f;
    /** Con cuánta fuerza se mueve, en altos por segundo: un punto más o menos, y al enchufarlo. */
    private static final float NUDGE = 1.2f;
    private static final float SPLASH = 3.1f;
    /** Cerca de vacía o de llena no le queda sitio para moverse. */
    private static final float SHALLOW = 0.12f;

    private final int width;
    private final int height;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path glass = new Path();
    private final Path liquid = new Path();
    private final Path bolt = new Path();
    private final RectF body = new RectF();
    private final Glide level = Glide.fraction(this::invalidateSelf);
    private final Glide plug = Glide.fraction(this::invalidateSelf);
    private final Glide change = Glide.fraction(this::invalidateSelf);
    private final Glide tilt = new Glide(this::invalidateSelf, 1f);
    private final Glide swell = new Glide(this::invalidateSelf, 1f);

    private Motion motion = Motion.NATURAL;
    private boolean counts = true;
    private int tint = Color.WHITE;
    private Charge charge = new Charge(1f, false, false);
    private Mood before = Mood.USUAL;
    private Mood mood = Mood.USUAL;
    private int slowdown = 1;
    private int side = 1;

    public Cell(Context context) {
        width = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, WIDTH,
                context.getResources().getDisplayMetrics()));
        height = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, HEIGHT,
                context.getResources().getDisplayMetrics()));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(LETTER * height);
        paint.setLetterSpacing(-0.03f);
        // En una caja de 10 x 16; las puntas las redondea el trazo.
        bolt.moveTo(6.4f, 0.6f);
        bolt.lineTo(0.8f, 9.2f);
        bolt.lineTo(4.4f, 9.2f);
        bolt.lineTo(3.6f, 15.4f);
        bolt.lineTo(9.2f, 6.8f);
        bolt.lineTo(5.6f, 6.8f);
        bolt.close();
        paint.setStrokeJoin(Paint.Join.ROUND);
        change.set(1f);
        level.set(1f);
    }

    /** @param counts si lleva el número */
    public void setLook(Typeface face, boolean counts, Motion motion) {
        paint.setTypeface(face);
        this.counts = counts;
        this.motion = motion;
        invalidateSelf();
    }

    /** @param slowdown 1 para la velocidad real */
    public void setSlowdown(int slowdown) {
        this.slowdown = slowdown;
    }

    /** @param tint el de los iconos que tiene al lado */
    public void setTone(int tint) {
        if (this.tint == tint) return;
        this.tint = tint;
        invalidateSelf();
    }

    public Charge charge() {
        return charge;
    }

    /** @param glides si se ve cambiar */
    public void set(Charge next, boolean glides) {
        if (next.equals(charge)) return;
        boolean plugs = next.plugged && !charge.plugged;
        charge = next;
        if (next.mood() != mood) {
            before = mood;
            mood = next.mood();
            change.set(glides ? 0f : 1f);
            change.springTo(1f, MOOD_MS * motion.pace() * slowdown);
        }
        float pace = motion.pace() * slowdown;
        if (glides) {
            level.springTo(next.level, FILL_MS * pace);
            plug.bounceTo(next.plugged ? 1f : 0f, FILL_MS * pace, motion.damping(0.6f));
            splash((plugs ? SPLASH : NUDGE) * height / slowdown, pace);
        } else {
            level.set(next.level);
            plug.set(next.plugged ? 1f : 0f);
            tilt.set(0f);
            swell.set(0f);
        }
        invalidateSelf();
    }

    private void splash(float push, float pace) {
        swell.kick(push, SWELL_MS * pace, motion.damping(LOOSE));
        // Una vez hacia cada lado, para que varias seguidas no lo dejen torcido.
        side = -side;
        tilt.kick(0.8f * side * push, TILT_MS * pace, motion.damping(LOOSE));
    }

    boolean isMoving() {
        return level.isMoving() || plug.isMoving() || change.isMoving() || tilt.isMoving()
                || swell.isMoving();
    }

    /** Para teñir la de Android, que solo sabe ser blanca o negra. */
    public static ColorFilter tinting(int color) {
        int plain = color & 0xFFFFFF;
        // Lo que sea blanco pasa a ser de ese color; o, si es oscuro, lo que sea negro.
        return Color.luminance(color) > 0.5f ? new LightingColorFilter(plain, 0)
                : new LightingColorFilter(0xFFFFFF - plain, plain);
    }

    @Override
    public int getIntrinsicWidth() {
        return width;
    }

    @Override
    public int getIntrinsicHeight() {
        return height;
    }

    private int color(Mood mood) {
        if (mood == Mood.USUAL) return tint | 0xFF000000;
        return Color.luminance(tint) > 0.4f ? mood.light : mood.dark;
    }

    @Override
    public void draw(Canvas canvas) {
        float left = getBounds().exactCenterX() - width / 2f;
        float top = getBounds().exactCenterY() - height / 2f;
        body.set(left, top, left + width, top + height);
        glass.rewind();
        glass.addRoundRect(body, height / 2f, height / 2f, Path.Direction.CW);
        pour();
        int solid = tint | 0xFF000000;
        int fill = Tone.mix(color(before), color(mood), Math.min(1f, change.get()));
        // En una capa: el número se recorta del líquido y deja ver lo de detrás.
        int layer = canvas.saveLayerAlpha(body, mood == Mood.USUAL && !change.isMoving()
                ? Color.alpha(tint) : 255);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(PillView.withAlpha(solid, EMPTY));
        canvas.drawPath(glass, paint);
        canvas.save();
        canvas.clipPath(glass);
        paint.setColor(fill);
        canvas.drawPath(liquid, paint);
        canvas.restore();
        float bolted = Math.max(0f, plug.get());
        if (counts || bolted > 0f) {
            canvas.save();
            canvas.clipPath(liquid);
            paint.setBlendMode(BlendMode.DST_OUT);
            write(canvas, Color.BLACK, bolted);
            paint.setBlendMode(null);
            canvas.restore();
            canvas.save();
            canvas.clipOutPath(liquid);
            write(canvas, solid, bolted);
            canvas.restore();
        }
        canvas.restoreToCount(layer);
    }

    private void pour() {
        float now = Math.max(0f, Math.min(1f, level.get()));
        float still = body.left + now * body.width();
        float room = Math.min(1f, Math.min(now, 1f - now) / SHALLOW);
        liquid.rewind();
        liquid.moveTo(body.left, body.top);
        for (int i = 0; i <= STEPS; i++) {
            float down = (float) i / STEPS;
            double turn = Math.PI * down;
            float wave = (float) (tilt.get() * Math.cos(turn) + swell.get() * Math.cos(2 * turn));
            liquid.lineTo(still + room * wave, body.top + down * body.height());
        }
        liquid.lineTo(body.left, body.bottom);
        liquid.close();
    }

    /** El número y, si está cargando, el rayo a su lado; juntos quedan en el centro. */
    private void write(Canvas canvas, int color, float bolted) {
        paint.setColor(color);
        String number = counts ? String.valueOf(Math.round(100 * level.get())) : "";
        float letters = paint.measureText(number);
        float scale = BOLT * height / 16f;
        float beside = (10f * scale + (counts ? BOLT_GAP * height : 0f)) * Math.min(1f, bolted);
        float x = body.centerX() - (letters + beside) / 2f;
        // El 100 con el rayo no cabe a su tamaño.
        float fit = Math.min(1f, (width - MARGIN * height) / (letters + beside));
        canvas.scale(fit, fit, body.centerX(), body.centerY());
        if (counts) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawText(number, x, body.centerY() + capHeight() / 2f, paint);
        }
        if (bolted <= 0f) return;
        canvas.save();
        canvas.translate(x + letters + beside - 5f * scale, body.centerY());
        canvas.scale(scale * bolted, scale * bolted);
        canvas.translate(-5f, -8f);
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(1.2f);
        canvas.drawPath(bolt, paint);
        canvas.restore();
    }

    /** Lo que mide un número de alto: casi lo mismo que una mayúscula. */
    private float capHeight() {
        return 0.71f * paint.getTextSize();
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
