package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.function.Consumer;

import dev.sysuitweaks.anim.Motion;

/** Botón de un reproductor: se encoge al pulsarlo, y el de reanudar se transforma en el de pausar. */
@SuppressLint("ViewConstructor")
final class RoundButton extends View {
    /** Las dos mitades del dibujo, en pausar y en reanudar. */
    private static final float[][] PAUSE = {
            {6.8f, 5.8f, 9.2f, 5.8f, 9.2f, 18.2f, 6.8f, 18.2f},
            {14.8f, 5.8f, 17.2f, 5.8f, 17.2f, 18.2f, 14.8f, 18.2f}};
    private static final float[][] PLAY = {
            {8.8f, 6.4f, 13.2f, 9.2f, 13.2f, 14.8f, 8.8f, 17.6f},
            {13.2f, 9.2f, 17.6f, 12f, 17.6f, 12f, 13.2f, 14.8f}};
    private static final float[][] SKIP = {
            {6.8f, 7f, 10.4f, 9.5f, 10.4f, 14.5f, 6.8f, 17f},
            {10.4f, 9.5f, 14f, 12f, 14f, 12f, 10.4f, 14.5f},
            {16.9f, 6.8f, 17.3f, 6.8f, 17.3f, 17.2f, 16.9f, 17.2f}};
    private static final int MORPH_MS = 350;
    /** Se hunde de golpe y rebota al soltarlo. */
    private static final int PRESS_MS = 65;
    private static final int RELEASE_MS = 275;
    private static final float BOUNCE = 0.45f;
    /** El de pasar de canción sale disparado hacia su lado y vuelve; en unidades del dibujo. */
    private static final float SHOT_PER_SECOND = 90f;
    private static final int SHOT_MS = 380;
    private static final float SHOT_BOUNCE = 0.6f;

    private final PillView.Action action;
    private Motion motion = Motion.NATURAL;
    private final float size;
    /** Con las esquinas redondas. */
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Glide press = Glide.fraction(this::invalidate);
    /** 0 el de pausar, 1 el de reanudar. */
    private final Glide morph = Glide.fraction(this::invalidate);
    private final Glide shot = new Glide(this::invalidate, 1f / 20);

    /** @param sizeDp lado del dibujo; el botón ocupa lo que le den */
    RoundButton(Context context, PillView.Action action, int sizeDp,
            Consumer<PillView.Action> onClick) {
        super(context);
        this.action = action;
        size = sizeDp * getResources().getDisplayMetrics().density;
        round(pen);
        pen.setColor(Color.WHITE);
        setContentDescription(switch (action) {
            case PREVIOUS -> "Previous";
            case NEXT -> "Next";
            default -> "Pause";
        });
        setOnClickListener(v -> {
            if (action != PillView.Action.PLAY_PAUSE) {
                shot.kick(SHOT_PER_SECOND / motion.pace(), SHOT_MS * motion.pace(),
                        motion.damping(SHOT_BOUNCE));
            }
            onClick.accept(action);
        });
    }

    private static void round(Paint pen) {
        pen.setStyle(Paint.Style.FILL_AND_STROKE);
        pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStrokeWidth(1.6f);
    }

    void setMotion(Motion motion) {
        this.motion = motion;
    }

    void setPlaying(boolean playing) {
        setContentDescription(playing ? "Pause" : "Play");
        float next = playing ? 0f : 1f;
        if (isShown()) morph.springTo(next, MORPH_MS); else morph.set(next);
    }

    @Override
    public void setPressed(boolean pressed) {
        if (pressed == isPressed()) return;
        super.setPressed(pressed);
        if (pressed) press.springTo(1f, PRESS_MS); else press.bounceTo(0f, RELEASE_MS, motion.damping(BOUNCE));
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        Spoken.button(info);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float pressed = press.get();
        halo.setColor(PillView.withAlpha(Color.WHITE, 0.14f * Math.max(0f, pressed)));
        canvas.drawCircle(x, y, Math.min(x, y) * (0.72f + 0.22f * pressed), halo);
        float unit = size / 24f * (1f - 0.14f * pressed);
        canvas.translate(x, y);
        canvas.scale(action == PillView.Action.PREVIOUS ? -unit : unit, unit);
        canvas.translate(shot.get() - 12f, -12f);
        path.rewind();
        if (action == PillView.Action.PLAY_PAUSE) {
            toggle(path, morph.get());
        } else {
            for (float[] part : SKIP) add(path, part, part, 0f);
        }
        canvas.drawPath(path, pen);
    }

    /** Solo el dibujo, en el centro de un cuadrado de ese lado: 0 el de pausar, 1 el de reanudar. */
    static void drawToggle(Canvas canvas, float size, float morph, Path path, Paint pen) {
        round(pen);
        canvas.save();
        canvas.scale(size / 24f, size / 24f);
        path.rewind();
        toggle(path, morph);
        canvas.drawPath(path, pen);
        canvas.restore();
    }

    private static void toggle(Path path, float morph) {
        for (int i = 0; i < PAUSE.length; i++) add(path, PAUSE[i], PLAY[i], morph);
    }

    private static void add(Path path, float[] from, float[] to, float now) {
        for (int i = 0; i < from.length; i += 2) {
            float x = from[i] + (to[i] - from[i]) * now;
            float y = from[i + 1] + (to[i + 1] - from[i + 1]) * now;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
    }
}
