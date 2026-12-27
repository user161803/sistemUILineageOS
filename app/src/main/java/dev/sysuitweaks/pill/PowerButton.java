package dev.sysuitweaks.pill;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import dev.sysuitweaks.anim.Motion;

/**
 * Una de las acciones del menú de apagado: el icono en su círculo y lo que hace debajo. Nace un poco después
 * que la anterior, y al pulsarla el color sale del centro.
 */
final class PowerButton extends Drawable {
    private static final int BIRTH_MS = 440;
    private static final float BIRTH_BOUNCE = 0.62f;
    private static final float SMALLEST = 0.5f;
    private static final int PRESS_MS = 180;
    private static final int RELEASE_MS = 420;
    private static final float RELEASE_BOUNCE = 0.6f;
    private static final float SINKS = 0.06f;

    private final View item;
    private final ImageView icon;
    private final TextView label;
    /** El rojo de las emergencias, o 0 si es de las normales. */
    private final int own;
    private final Glide born;
    private final Glide press = new Glide(this::pressed, 1f / 250);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final Path clip = new Path();
    private final Matrix matrix = new Matrix();
    private TileLook look;
    private Motion motion = Motion.NATURAL;
    private float round = 1f;

    /** @param onChange se llama cada vez que hay que recolocarlo */
    PowerButton(View item, ImageView icon, TextView label, Runnable onChange) {
        this.item = item;
        this.icon = icon;
        this.label = label;
        ColorStateList tint = icon.getBackgroundTintList();
        own = tint == null ? 0 : tint.getDefaultColor();
        born = new Glide(onChange, 1f / 250);
        born.set(1f);
    }

    /** @param round 0..1, lo redondas que son las esquinas */
    void dress(TileLook look, Motion motion, float round) {
        this.look = look;
        this.motion = motion;
        this.round = round;
        icon.setBackground(this);
        icon.setBackgroundTintList(null);
        if (own == 0) label.setTextColor(look.ink());
        pressed();
    }

    /** Aún sin nacer. */
    void hide() {
        born.set(0f);
    }

    void sprout() {
        born.bounceTo(1f, BIRTH_MS * motion.pace(), motion.damping(BIRTH_BOUNCE));
    }

    void settle() {
        born.set(1f);
        press.set(0f);
    }

    boolean isMoving() {
        return born.isMoving() || press.isMoving();
    }

    /**
     * @param group lo que se mueve con la tarjeta, medido desde la esquina de ella
     * @param alpha 0..1, lo que se ve de lo de dentro
     */
    void place(Matrix group, float alpha) {
        float own = SMALLEST + (1f - SMALLEST) * born.get();
        matrix.setTranslate(item.getLeft(), item.getTop());
        matrix.preScale(own, own, item.getWidth() / 2f, item.getHeight() / 2f);
        matrix.postConcat(group);
        matrix.postTranslate(-item.getLeft(), -item.getTop());
        item.setAnimationMatrix(matrix.isIdentity() ? null : matrix);
        item.setTransitionAlpha(alpha * Blob.clamp(1.6f * born.get()));
    }

    void leave() {
        item.setAnimationMatrix(null);
        item.setTransitionAlpha(1f);
    }

    private void pressed() {
        if (look == null) return;
        // Las de emergencia ya traen el suyo.
        if (own == 0) {
            icon.setColorFilter(Tone.mix(look.ink(), look.onInk(),
                    Blob.clamp(2f * press.get() - 0.5f)) | 0xFF000000);
        }
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean down = false;
        for (int one : state) down |= one == android.R.attr.state_pressed;
        if (down == (press.target() == 1f)) return false;
        if (down) press.springTo(1f, PRESS_MS * motion.pace());
        else press.bounceTo(0f, RELEASE_MS * motion.pace(), motion.damping(RELEASE_BOUNCE));
        return true;
    }

    @Override
    public void draw(Canvas canvas) {
        shape.set(getBounds());
        float full = press.get();
        float less = SINKS * full / 2f;
        shape.inset(less * shape.width(), less * shape.height());
        float corner = Math.min(shape.width(), shape.height()) / 2f * round;
        paint.setColor(own == 0 ? look.badge() : own);
        canvas.drawRoundRect(shape, corner, corner, paint);
        if (full <= 0f) return;
        clip.rewind();
        clip.addRoundRect(shape, corner, corner, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        float reach = corner + (float) Math.hypot(
                shape.width() / 2f - corner, shape.height() / 2f - corner);
        paint.setColor(own == 0 ? look.on() : PillView.withAlpha(Color.WHITE, 0.25f));
        canvas.drawCircle(shape.centerX(), shape.centerY(), full * reach, paint);
        canvas.restoreToCount(save);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public void setAlpha(int alpha) {}

    /** Los colores de Android no se le ponen a este. */
    @Override
    public void setColorFilter(ColorFilter filter) {}
}
