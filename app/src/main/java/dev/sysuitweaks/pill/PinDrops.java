package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Lo que se lleva escrito del PIN, como gotas: cada una se separa de la anterior, y al borrarla vuelve a ella.
 * Solo sabe cuántas hay, nunca cuáles.
 */
@SuppressLint("ViewConstructor")
public final class PinDrops extends View {
    private static final float RADIUS_DP = 7f;
    private static final float PITCH_DP = 27f;
    private static final float HOLE_DP = 3.5f;
    private static final float HOLE_ALPHA = 0.35f;
    /** Con qué tamaño sale de la anterior. */
    private static final float BUD = 0.55f;
    /** Lo que hay entre dos, en anchos, cuando la unión empieza a afinarse y cuando se rompe. */
    private static final float PARTS = 0.4f;
    private static final float BREAKS = 1.6f;
    private static final float THINNEST = 0.1f;
    private static final int BIRTH_MS = 420;
    private static final int MOVE_MS = 440;
    private static final float LOOSE = 0.62f;
    private static final int LEAVE_MS = 260;
    private static final int WRONG = 0xFFFF6B5E;
    private static final int BLUSH_MS = 110;
    /** El tirón que dan si no era, en dp por segundo. */
    private static final float SHAKE = 820f;
    private static final int SHAKE_MS = 150;
    private static final float SHAKE_LOOSE = 0.16f;
    private static final int HOLD_MS = 460;

    private final class Drop {
        /** Desde el centro, en px. */
        final Glide x = new Glide(PinDrops.this::invalidate, 0.25f);
        final Glide size = new Glide(PinDrops.this::invalidate, 1f / 250);
        boolean leaving;
    }

    /** Primero las que hay, por orden, y después las que se están yendo. */
    private final List<Drop> drops = new ArrayList<>();
    private final Glide shake = new Glide(this::invalidate, 0.25f);
    private final Glide wrong = Glide.fraction(this::invalidate);
    private final Runnable letGo = this::letGo;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Motion motion = Motion.NATURAL;
    private float slowdown = 1f;
    private int color = Color.WHITE;
    private int count;
    /** Cuántas van a ser, o 0 si no se sabe. */
    private int length;
    /** Se ha equivocado: se quedan un momento antes de irse. */
    private boolean holding;
    private boolean emptied;

    public PinDrops(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void dress(Bundle settings, float slowdown) {
        this.slowdown = slowdown;
        motion = Prefs.MOTION.get(settings);
        color = TileLook.of(getContext(), settings, true).on();
        invalidate();
    }

    /** @param length cuántas van a ser, si se sabe: entonces se ve el hueco de cada una */
    public void setLength(int length) {
        if (this.length == length) return;
        this.length = length;
        arrange();
        invalidate();
    }

    public int count() {
        return emptied ? 0 : count;
    }

    public void setCount(int next) {
        if (holding) {
            if (next == 0) {
                emptied = true;
                return;
            }
            if (next == count && !emptied) return;
            letGo();
        }
        if (next == count) return;
        if (next == 0) {
            while (count > 0) leave(false);
            return;
        }
        while (count > next) leave(true);
        while (count < next) add();
        arrange();
    }

    /** No era: se sacuden, se ponen rojas y se van juntas. Se llama a la vez que se vacía. */
    public void fail() {
        if (count == 0) return;
        wrong.springTo(1f, BLUSH_MS * slowdown);
        shake.kick(dp(SHAKE) / slowdown, SHAKE_MS * slowdown, SHAKE_LOOSE);
        holding = true;
        removeCallbacks(letGo);
        postDelayed(letGo, (long) (HOLD_MS * slowdown));
    }

    /** Sin nada escrito, y sin que se vea cómo se va. */
    public void clear() {
        removeCallbacks(letGo);
        holding = false;
        emptied = false;
        for (Drop drop : drops) {
            drop.x.stop();
            drop.size.stop();
        }
        drops.clear();
        count = 0;
        shake.set(0f);
        wrong.set(0f);
    }

    public boolean isMoving() {
        for (Drop drop : drops) if (drop.x.isMoving() || drop.size.isMoving()) return true;
        return shake.isMoving() || wrong.isMoving();
    }

    private void letGo() {
        removeCallbacks(letGo);
        holding = false;
        if (!emptied) return;
        emptied = false;
        while (count > 0) leave(false);
    }

    private void add() {
        if (wrong.target() != 0f) wrong.springTo(0f, LEAVE_MS * slowdown);
        Drop drop = new Drop();
        drops.add(count++, drop);
        if (count > 1) {
            drop.x.set(drops.get(count - 2).x.get());
            drop.size.set(BUD);
        } else {
            drop.x.set(at(0));
        }
        drop.size.bounceTo(1f, BIRTH_MS * motion.pace() * slowdown, motion.damping(LOOSE));
    }

    /** @param back si vuelve a la anterior; si no, se van todas al medio */
    private void leave(boolean back) {
        Drop drop = drops.get(--count);
        drop.leaving = true;
        drop.x.springTo(back && count > 0 ? at(count - 1) : 0f, LEAVE_MS * motion.pace() * slowdown);
        drop.size.springTo(0f, LEAVE_MS * motion.pace() * slowdown);
    }

    private void arrange() {
        for (int i = 0; i < count; i++) {
            drops.get(i).x.bounceTo(at(i), MOVE_MS * motion.pace() * slowdown, motion.damping(LOOSE));
        }
    }

    /** El sitio de esa, contando las que hay ahora. */
    private float at(int which) {
        int all = Math.max(length, count);
        return (which - (all - 1) / 2f) * pitch(all);
    }

    /** Un PIN puede ser muy largo. */
    private float pitch(int all) {
        float room = getWidth() - 4f * dp(RADIUS_DP);
        return room <= 0f || all < 2 ? dp(PITCH_DP) : Math.min(dp(PITCH_DP), room / (all - 1));
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        arrange();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        drops.removeIf(drop -> drop.leaving && !drop.size.isMoving());
        float y = getHeight() / 2f;
        int save = canvas.save();
        canvas.translate(getWidth() / 2f + shake.get(), 0f);
        for (int i = 0; i < length; i++) {
            float filled = i < count ? Blob.clamp(drops.get(i).size.get()) : 0f;
            paint.setColor(PillView.withAlpha(color, HOLE_ALPHA * (1f - filled)));
            if (filled < 1f) canvas.drawCircle(at(i), y, dp(HOLE_DP), paint);
        }
        paint.setColor(Tone.mix(color, WRONG, Blob.clamp(wrong.get())));
        for (int i = 0; i < drops.size(); i++) {
            float x = drops.get(i).x.get();
            float size = radius(i);
            canvas.drawCircle(x, y, size, paint);
            if (i > 0) join(canvas, drops.get(i - 1).x.get(), radius(i - 1), x, size, y);
        }
        canvas.restoreToCount(save);
    }

    private float radius(int which) {
        return dp(RADIUS_DP) * Math.max(0f, drops.get(which).size.get());
    }

    private void join(Canvas canvas, float one, float its, float other, float hers, float y) {
        if (its <= 0f || hers <= 0f || Math.abs(other - one) < 0.5f) return;
        float left = 1f - Neck.apart(Math.abs(other - one), its, hers, PARTS, BREAKS);
        if (left < THINNEST) return;
        path.rewind();
        boolean ordered = one < other;
        Neck.join(path, ordered ? one : other, ordered ? other : one, y, ordered ? its : hers,
                ordered ? hers : its, Math.min(its, hers) * left);
        canvas.drawPath(path, paint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
