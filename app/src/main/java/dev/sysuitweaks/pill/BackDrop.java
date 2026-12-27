package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * El gesto de volver: una gota de plasma que sale del borde, con la flecha dentro. De cuánto se aleja, de
 * los muelles y de cuándo se vuelve se encarga Android; aquí solo se dibuja, y al llegar al punto en que
 * soltar ya vuelve se recoge, como si fuera a desprenderse, y la flecha se enciende.
 */
public final class BackDrop {
    /** Cómo está el gesto en este fotograma. */
    public static final class Pull {
        /** Lo que se aleja del borde, en px. */
        public float reach;
        /** 0..1; al soltar, Android la desvanece, y la gota vuelve al borde. */
        public float shown = 1f;
        /** Si al soltar se vuelve atrás. */
        public boolean ready;
        /** Lo que mide la flecha de largo, y de alto por cada lado, en px. */
        public float arrowLong;
        public float arrowHalf;
        public float arrowShown = 1f;
        /** Si apunta hacia dentro de la pantalla. */
        public boolean inwards = true;
        /** Dos flechas: el gesto largo de LineageOS. */
        public boolean twice;
    }

    /** Hasta dónde llega la de Android cuando ya se vuelve al soltar, en dp. */
    public static final float READY_DP = 62f;
    private static final float DEPTH_DP = 35f;
    private static final float MOST = 1.35f;
    /** La mitad de lo que ocupa en el borde: tensa mientras se tira, y recogida cuando ya está. */
    private static final float TENSE_DP = 30f;
    private static final float GATHERED_DP = 24f;
    private static final float FLARE_DP = 22f;
    /** Recién salida, o casi absorbida: un bulto y no una tira a lo largo del borde. */
    private static final float BUDDING = 0.55f;
    private static final float GROWN_DP = 24f;
    private static final float SLOPE = 0.16f;
    private static final float BEYOND_DP = 2f;
    private static final int SHADE_DP = 8;
    private static final float ARROW_DP = 2.6f;
    private static final float ARROW_AT = 0.53f;
    /** Lo que crece la flecha al encenderse. */
    private static final float ARROW_POP = 0.16f;
    private static final float WAITING = 0.62f;
    private static final int LIGHT_MS = 380;
    private static final float LIGHT_BOUNCE = 0.6f;
    private static final int DARKEN_MS = 240;

    private final View view;
    private final Surface surface;
    private final Outline outline;
    private final Plasma plasma = new Plasma();
    /** 0 tirando, 1 cuando soltar ya vuelve. */
    private final Glide lit;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private int on = Color.WHITE;
    private int around = Color.WHITE;
    /** Si este gesto acaba de empezar. */
    private boolean fresh;

    public BackDrop(View view) {
        this.view = view;
        surface = new Surface(view);
        outline = new Outline(view);
        lit = new Glide(view::invalidate, 1f / 250);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        motion = Prefs.MOTION.get(settings);
        surface.setSettings(settings);
        outline.setSettings(settings);
        recolor();
    }

    /** El color principal puede haber cambiado, o el tema. */
    public void recolor() {
        choose();
        view.invalidate();
    }

    private void choose() {
        // La gota es siempre negra, como todo el plasma.
        on = TileLook.of(view.getContext(), settings, true).on();
        around = Outline.color(view.getContext(), settings, on, false, Color.WHITE);
    }

    /** Sin esperar a que se apague: la siguiente vez empieza de cero. */
    public void stop() {
        lit.set(0f);
    }

    /**
     * @param edge dónde está el borde, en px
     * @param middle a qué altura va
     */
    public void draw(Canvas canvas, boolean left, float edge, float middle, Pull pull) {
        float size = Prefs.BACK_SIZE.percent(settings);
        float out = Math.max(0f, Math.min(MOST, pull.reach / dp(READY_DP)));
        light(pull.ready, out);
        float shown = Blob.clamp(pull.shown);
        float depth = dp(DEPTH_DP) * size * out * shown;
        if (depth < 1f) return;
        float gathered = lit.get();
        float grown = Blob.clamp(depth / (dp(GROWN_DP) * size));
        float half = dp(TENSE_DP + (GATHERED_DP - TENSE_DP) * gathered) * size
                * (BUDDING + (1f - BUDDING) * grown);
        plasma.depth = depth;
        plasma.from = middle - half;
        plasma.to = middle + half;
        plasma.corner = half;
        plasma.flare = dp(FLARE_DP) * size;
        plasma.slope = SLOPE + (plasma.softest() - SLOPE) * (1f - grown);
        plasma.bulge = 0f;
        plasma.bulgeAt = middle;
        plasma.beyond = dp(BEYOND_DP);
        plasma.pour(left ? Plasma.Edge.LEFT : Plasma.Edge.RIGHT, edge);

        float strength = Blob.clamp(depth / dp(12));
        surface.shadow(canvas, plasma.path, strength, SHADE_DP);
        paint.setColor(Color.BLACK);
        canvas.drawPath(plasma.path, paint);
        surface.edge(canvas, plasma.path, plasma.body, strength);
        // Más viva cuando ya está.
        outline.draw(canvas, plasma.path, around, strength * (0.45f + 0.55f * Blob.clamp(gathered)));
        drawArrow(canvas, edge, (left ? 1f : -1f) * depth, middle, size, pull);
    }

    private void light(boolean ready, float out) {
        float target = ready ? 1f : 0f;
        // Recién salida del borde es otro gesto: sin rastro del anterior, y quizá con otro fondo de pantalla.
        boolean starts = !ready && out < 0.12f;
        if (starts && !fresh) {
            lit.set(0f);
            choose();
        }
        fresh = starts;
        if (lit.target() == target) return;
        else if (ready) lit.bounceTo(1f, LIGHT_MS * motion.pace(), motion.damping(LIGHT_BOUNCE));
        else lit.springTo(0f, DARKEN_MS * motion.pace());
    }

    /** @param depth lo que sobresale la gota, negativo si es hacia la izquierda */
    private void drawArrow(Canvas canvas, float edge, float depth, float middle, float size, Pull pull) {
        // No cabe hasta que la gota no ha salido un poco.
        float room = Blob.clamp((Math.abs(depth) - dp(13) * size) / (dp(9) * size));
        float alpha = room * Blob.clamp(pull.arrowShown) * Blob.clamp(3f * pull.shown);
        if (alpha <= 0f) return;
        float gathered = Blob.clamp(lit.get());
        float scale = 0.92f * size * (1f + ARROW_POP * lit.get());
        float half = scale * pull.arrowHalf;
        // Hacia dónde apunta: 1 a la derecha.
        float way = Math.signum(depth) * (pull.inwards ? 1f : -1f);
        float across = way * scale * pull.arrowLong;
        float tip = edge + ARROW_AT * depth + across / 2f;
        line.setStrokeWidth(dp(ARROW_DP) * size);
        line.setColor(PillView.withAlpha(Tone.mix(Color.WHITE, on, gathered),
                alpha * (WAITING + (1f - WAITING) * gathered)));
        arrow.rewind();
        if (pull.twice) {
            float gap = way * 2f * line.getStrokeWidth();
            tip += gap / 2f;
            point(tip - gap, across, middle, half);
        }
        point(tip, across, middle, half);
        canvas.drawPath(arrow, line);
    }

    private void point(float tip, float across, float middle, float half) {
        arrow.moveTo(tip - across, middle - half);
        arrow.lineTo(tip, middle);
        arrow.lineTo(tip - across, middle + half);
    }

    private float dp(float value) {
        return value * view.getResources().getDisplayMetrics().density;
    }
}
