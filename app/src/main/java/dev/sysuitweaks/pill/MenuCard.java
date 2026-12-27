package dev.sysuitweaks.pill;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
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
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * El menú que sale al mantener pulsado un icono: una sola tarjeta que brota de él como una {@link Drop gota},
 * con las opciones entrando una detrás de otra, primero las que más cerca le quedan. Las vistas, el sitio y
 * lo que hace cada opción son de Android.
 */
public final class MenuCard {
    private static final float CORNER_DP = 30f;
    private static final float LEAST_CORNER_DP = 12f;
    private static final int SHADE_DP = 18;
    /** Lo que sobresale por arriba y por abajo, para que las opciones no toquen el borde. */
    private static final float ROOM_DP = 4f;
    private static final float TOUCH_INSET_DP = 4f;
    private static final float TOUCH = 0.14f;
    private static final float SOFT = 0.72f;
    private static final float SEAM = 0.12f;
    private static final float SEAM_SIDE_DP = 18f;

    private static final int OPEN_MS = 430;
    private static final float OPEN_BOUNCE = 0.76f;
    private static final int CLOSE_MS = 230;
    private static final int GROW_MS = 340;
    private static final int ROWS_WAIT_MS = 80;
    private static final int ROW_EACH_MS = 32;
    /** Con muchas, van más seguidas: la última tampoco puede hacer esperar. */
    private static final int ROWS_MOST_MS = 180;
    private static final int ROW_MS = 400;
    private static final float ROW_BOUNCE = 0.68f;
    private static final float ROW_SMALLEST = 0.7f;
    private static final float ROW_RISE_DP = 12f;
    /** En qué parte del camino se ve ella del todo, y desde cuál lo de dentro. */
    private static final float SHOWS = 0.18f;
    private static final float INSIDE_FROM = 0.3f;
    private static final float INSIDE_LATE = 0.5f;
    private static final float INSIDE_FOR = 0.4f;
    /** Colocarlo la primera vez cuesta: que ese rato no se salte lo que se iba a ver. */
    private static final float LONGEST_STEP_MS = 34f;

    private final ViewGroup view;
    private final Pane pane;
    private final Drop drop = new Drop();
    private final RectF icon = new RectF();
    private final RectF whole = new RectF();
    private final RectF now = new RectF();
    private final Matrix group = new Matrix();
    private final Matrix matrix = new Matrix();
    private final Paint seam = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Row> rows = new ArrayList<>();
    /** A qué altura se separan los grupos. */
    private final List<Float> seams = new ArrayList<>();
    /** Lo que ha crecido desde que se le añadió algo estando abierta, y cuánto le faltaba por cada lado. */
    private final Glide grown = new Glide(this::arrange, 1f / 300);
    private float missingAbove;
    private float missingBelow;
    /** Dónde estaba la vista entonces. */
    private float laidAt;
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private int slowdown = 1;
    private float opacity;
    /** Lo que tapa lo de donde sale, que en realidad está debajo; null si nada. */
    private Path cover;
    /** Lo que sobresale por arriba. */
    private float room = ROOM_DP;
    /** 0 en el icono, 1 en su sitio, y lo que cambia por milisegundo. */
    private float part;
    private float speed;
    /** Cuánto lleva abriéndose, en milisegundos. */
    private float opened;

    private static final class Row {
        final View view;
        /** Si ha llegado con la tarjeta ya abierta. */
        final boolean late;
        /** Cuándo empieza a salir. */
        float wait;
        float born;
        float x;
        float y;

        Row(View view, boolean late) {
            this.view = view;
            this.late = late;
        }
    }

    /** @param view la de Android; tiene que llevar de fondo {@link #back} */
    public MenuCard(ViewGroup view) {
        this.view = view;
        pane = new Pane(view);
        grown.set(1f);
    }

    /** @param scenery el fondo de inicio, o null si no se sabe cómo es */
    public void dress(Bundle settings, Scenery scenery) {
        this.settings = settings;
        motion = Prefs.MOTION.get(settings);
        pane.dress(settings, scenery);
    }

    /** Para verla más despacio en la vista previa. */
    public void setSlowdown(int slowdown) {
        this.slowdown = slowdown;
    }

    /** Cuando sale de algo que tiene que seguir viéndose por encima de ella. */
    public void comeFrom(Path cover) {
        this.cover = cover;
        view.invalidate();
    }

    /** @param app el de la línea, o 0 si es el del estilo */
    public void setColor(int app) {
        pane.setColor(app);
    }

    /** Pegada a lo de arriba, no sobresale por ahí. */
    public void setSnug() {
        room = 0f;
    }

    /** Lo que la pinta. No ocupa nada: el sitio de lo de dentro es cosa de Android. */
    public Drawable back() {
        return new Back();
    }

    /**
     * Se llama cada vez que Android la coloca, ya con todo en su sitio.
     *
     * @param from el icono del que sale, medido desde ella
     * @param options las que hay, en cualquier orden
     * @param seams dónde acaba un grupo y empieza otro
     */
    public void lay(RectF from, List<View> options, List<Float> seams) {
        boolean first = whole.isEmpty();
        // Si crece hacia arriba, lo que se mueve es su esquina: hay que mirarla desde fuera.
        float top = view.getTop() + view.getTranslationY();
        float wasAbove = whole.top + laidAt;
        float wasBelow = whole.bottom + laidAt;
        laidAt = top;
        icon.set(from);
        whole.set(0f, -dp(room), view.getWidth(), view.getHeight() + dp(ROOM_DP));
        this.seams.clear();
        this.seams.addAll(seams);
        boolean added = false;
        for (View option : options) {
            if (rows.stream().anyMatch(row -> row.view == option)) continue;
            rows.add(new Row(option, !first));
            added = true;
        }
        rows.removeIf(row -> !options.contains(row.view));
        for (Row row : rows) {
            row.x = 0f;
            row.y = 0f;
            for (View up = row.view; up != view; up = (View) up.getParent()) {
                row.x += up.getLeft();
                row.y += up.getTop();
            }
        }
        if (first) {
            order();
            opacity = pane.choose(whole, true).opacity();
            if (!pane.surface.covers()) opacity = Math.max(opacity, Pane.LEAST_OPACITY);
        } else if (added || wasAbove != whole.top + top || wasBelow != whole.bottom + top) {
            float left = 1f - grown.get();
            missingAbove = wasAbove - whole.top - top + left * missingAbove;
            missingBelow = wasBelow - whole.bottom - top + left * missingBelow;
            grown.set(0f);
            grown.springTo(1f, GROW_MS * pace());
        }
        arrange();
    }

    /** Primero, las que están más cerca del icono. */
    private void order() {
        rows.sort(Comparator.comparingDouble((Row row) ->
                        Math.abs(row.y + row.view.getHeight() / 2f - icon.centerY()))
                .thenComparingDouble(row ->
                        Math.abs(row.x + row.view.getWidth() / 2f - icon.centerX())));
        float each = Math.min(ROW_EACH_MS, (float) ROWS_MOST_MS / Math.max(1, rows.size() - 1));
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).wait = (ROWS_WAIT_MS + i * each) * pace();
        }
    }

    /** Con qué se escribe en ella; se sabe cuando ya está colocada. */
    public int ink() {
        return pane.ink().text();
    }

    /** Y lo que importa menos. */
    public int soft() {
        return PillView.withAlpha(ink(), SOFT);
    }

    /** Lo que se ilumina al tocar una opción, con las esquinas que le tocan dentro de la tarjeta. */
    public Drawable touch() {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(Math.max(dp(6f), corner() - dp(TOUCH_INSET_DP)));
        RippleDrawable touch = new RippleDrawable(
                ColorStateList.valueOf(PillView.withAlpha(ink(), TOUCH)), null, mask);
        int inset = Math.round(dp(TOUCH_INSET_DP));
        touch.setLayerInset(touch.findIndexByLayerId(android.R.id.mask), inset, 0, inset, 0);
        return touch;
    }

    private float corner() {
        return dp(Math.max(LEAST_CORNER_DP, CORNER_DP * Prefs.PILL_CORNERS.percent(settings)));
    }

    private float pace() {
        return motion.pace() * slowdown;
    }

    /** Lo que la abre, o la cierra desde donde esté. Si se cancela, se queda donde haya llegado. */
    public ValueAnimator animator(boolean opening) {
        Clock clock = new Clock(opening);
        ValueAnimator animator = ValueAnimator.ofFloat(0f, clock.lasts);
        animator.setDuration(Math.round(clock.lasts));
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(clock);
        animator.addListener(clock);
        return animator;
    }

    private final class Clock extends AnimatorListenerAdapter
            implements ValueAnimator.AnimatorUpdateListener {
        final boolean opening;
        final float lasts;
        private final float millis;
        private final float damping = motion.damping(OPEN_BOUNCE);
        /** De dónde sale al cerrarse, y a qué velocidad iba. */
        private final float from = part;
        private final float with = speed;
        private float passed;
        private float seen;
        private boolean cancelled;

        Clock(boolean opening) {
            this.opening = opening;
            millis = opening ? OPEN_MS * pace() : CLOSE_MS * Math.min(1f, motion.pace()) * slowdown;
            lasts = !opening ? Glide.settles(millis, 1f) : Math.max(Glide.settles(millis, damping),
                    (ROWS_WAIT_MS + ROWS_MOST_MS) * pace()
                            + Glide.settles(ROW_MS * pace(), motion.damping(ROW_BOUNCE)));
        }

        @Override
        public void onAnimationUpdate(ValueAnimator animator) {
            float at = (float) animator.getAnimatedValue();
            float step = Math.min(at - seen, LONGEST_STEP_MS);
            seen = at;
            if (step <= 0f) return;
            passed += step;
            float was = part;
            part = opening ? Glide.bounced(passed, millis, damping)
                    : Math.max(0f, Glide.returned(passed, millis, from, with));
            speed = (part - was) / step;
            if (opening) opened = passed;
            arrange();
        }

        @Override
        public void onAnimationCancel(Animator animator) {
            cancelled = true;
        }

        @Override
        public void onAnimationEnd(Animator animator) {
            if (cancelled) return;
            part = opening ? 1f : 0f;
            speed = 0f;
            if (opening) opened = Float.MAX_VALUE;
            arrange();
        }
    }

    /** 0 en el icono, 1 del todo abierta; al llegar se pasa un poco. */
    public float part() {
        return part;
    }

    /** Deja lo de dentro como lo tenía Android. */
    public void undress() {
        grown.stop();
        whole.setEmpty();
        for (Row row : rows) {
            row.view.setAnimationMatrix(null);
            row.view.setTransitionAlpha(1f);
        }
        rows.clear();
        seams.clear();
    }

    /** Dónde va la tarjeta ahora, y lo de dentro con ella. */
    private void arrange() {
        if (whole.isEmpty()) return;
        now.set(icon.left + (whole.left - icon.left) * part, icon.top + (whole.top - icon.top) * part,
                icon.right + (whole.right - icon.right) * part,
                icon.bottom + (whole.bottom - icon.bottom) * part);
        float round = Math.min(icon.width(), icon.height()) / 2f;
        drop.set(now, round + (corner() - round) * Blob.clamp(part));
        drop.bend(icon, whole, part);
        RectF shape = drop.shape;
        float scale = Math.min(shape.width() / whole.width(), shape.height() / whole.height());
        group.setTranslate(-whole.centerX(), -whole.centerY());
        group.postScale(scale, scale);
        group.postTranslate(shape.centerX(), shape.centerY());
        float inside = inside();
        for (Row row : rows) place(row, inside);
        float left = 1f - grown.get();
        shape.top += left * missingAbove;
        shape.bottom += left * missingBelow;
        view.invalidate();
    }

    private float inside() {
        // Lo de dentro no lo tapa nada: que no asome por encima de lo que la tapa a ella.
        return Blob.clamp((part - (cover == null ? INSIDE_FROM : INSIDE_LATE)) / INSIDE_FOR);
    }

    private void place(Row row, float inside) {
        // Al cerrarse, cada una se va desde donde estuviera.
        row.born = row.late ? grown.get() : opened == Float.MAX_VALUE ? 1f
                : Glide.bounced(opened - row.wait, ROW_MS * pace(), motion.damping(ROW_BOUNCE));
        float own = ROW_SMALLEST + (1f - ROW_SMALLEST) * row.born;
        float rise = (1f - row.born) * dp(ROW_RISE_DP);
        matrix.setTranslate(row.x, row.y);
        matrix.preScale(own, own, row.view.getWidth() / 2f, row.view.getHeight() / 2f);
        matrix.postTranslate(0f, icon.centerY() > whole.centerY() ? rise : -rise);
        matrix.postConcat(group);
        matrix.postTranslate(-row.x, -row.y);
        row.view.setAnimationMatrix(matrix.isIdentity() ? null : matrix);
        row.view.setTransitionAlpha(inside * Blob.clamp(1.6f * row.born));
    }

    private void draw(Canvas canvas, float strength) {
        if (whole.isEmpty() || part <= 0f) return;
        int save = canvas.save();
        if (cover != null) canvas.clipOutPath(cover);
        drop.draw(canvas, pane, opacity, SHADE_DP, dp(2 * SHADE_DP),
                strength * Blob.clamp(part / SHOWS));
        canvas.restoreToCount(save);
        if (seams.isEmpty()) return;
        seam.setColor(PillView.withAlpha(ink(), strength * SEAM * inside()));
        seam.setStrokeWidth(dp(1f));
        canvas.save();
        canvas.concat(group);
        for (float at : seams) {
            canvas.drawLine(dp(SEAM_SIDE_DP), at, whole.right - dp(SEAM_SIDE_DP), at, seam);
        }
        canvas.restore();
    }

    private final class Back extends Drawable {
        private int alpha = 255;

        @Override
        public void draw(Canvas canvas) {
            MenuCard.this.draw(canvas, alpha / 255f);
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
        public void setColorFilter(ColorFilter filter) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private float dp(float value) {
        return value * view.getResources().getDisplayMetrics().density;
    }
}
