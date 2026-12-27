package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.os.Build;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * El volumen, al lado de los botones: el marco del móvil se estira hacia dentro como un líquido espeso
 * y deja ver un tubo con el nivel. Tirando de él, o tocándolo, se estira más y salen los demás.
 *
 * Se mide desde el borde hacia dentro, así que a la izquierda es lo mismo del revés. Va en su propia
 * ventana, por encima de todo: es igual con el móvil bloqueado, con el panel abierto o a pantalla
 * completa.
 */
@SuppressLint("ViewConstructor")
public final class VolumeView extends FrameLayout {
    /** De qué lado sale. */
    public enum Side { RIGHT, LEFT }

    public enum Fill { WHITE, ACCENT }

    public interface Listener {
        void onLevel(Loudness what, int level);

        /** @param mode como en AudioManager.RINGER_MODE_* */
        void onRinger(int mode);

        /** El dedo está aquí: que no se apague la pantalla. */
        default void onTouch() {}

        /** Dónde atiende al dedo; vacío si no se ve. */
        void onSpace(Region touchable);

        /** @return lo que hay que dejarlo a la vista, según lo que necesite el usuario */
        default int patience(int millis) {
            return millis;
        }
    }

    /** Ancho de la ventana que necesita, con su sombra. */
    public static final int WIDTH_DP = 320;

    /** Del borde de la pantalla al tubo, y de un tubo al siguiente. */
    private static final int GAP_DP = 8;
    private static final int BETWEEN_DP = 12;
    /** Lo que sobresale por los extremos del tubo; con todos fuera, sitio para el título y el timbre. */
    private static final int PAD_DP = 17;
    private static final int HEAD_DP = 46;
    private static final int FOOT_DP = 70;
    private static final int MARGIN_DP = 16;
    private static final int RINGER_DP = 40;
    /** Donde se junta con el borde de la pantalla se abre, como una gota pegada a un cristal. */
    private static final int FLARE_DP = 38;
    private static final int CORNER_DP = 34;
    private static final int LEAST_CORNER_DP = 14;
    private static final int SHADE_DP = 14;
    /** Un poco más redondo que un cuarto de círculo. */
    private static final float ROUND = 0.6f;
    /** Lo tendidos que tiene los hombros con un solo tubo; al salir los demás se ponen rectos. */
    private static final float SLOPE = 0.5f;
    /** Con menos lado que esto, la panza es la gota entera. */
    private static final int SIDE_DP = 60;
    /** Lo que se sale de la pantalla, para que ahí no se le vea el canto. */
    private static final int BEYOND_DP = 6;
    /** Fuera del dibujo pero cerca también vale para el dedo. */
    private static final int REACH_DP = 10;
    /** Lo que deja Android reservar en cada borde para que un gesto no sea el de volver. */
    private static final int KEPT_DP = 200;

    private static final int SHORT_MS = 1800;
    private static final int LONG_MS = 5000;
    private static final int BUSY_MS = 700;
    /** Primero asoma y enseguida se alarga; al irse, al revés. */
    private static final int COME_MS = 520;
    private static final float COME_BOUNCE = 0.6f;
    private static final int STRETCH_MS = 560;
    private static final float STRETCH_BOUNCE = 0.7f;
    private static final int LATER_MS = 70;
    private static final int GO_MS = 380;
    private static final int OPEN_MS = 480;
    private static final float OPEN_BOUNCE = 0.72f;
    private static final int CLOSE_MS = 260;
    private static final PathInterpolator CLOSING = new PathInterpolator(0.28f, 0f, 0.2f, 1f);
    /** Los empujones: la panza que hace al salir y lo que se mueve entero al pulsar, en dp por segundo. */
    private static final float BELLY = 95f;
    private static final float NUDGE = 55f;
    private static final float BUMP = 210f;
    private static final int WOBBLE_MS = 520;
    private static final float WOBBLE = 0.38f;
    /** Lo que sigue al dedo antes de que el resto le haga caso. */
    private static final float FOLLOWS = 0.35f;
    private static final int MOST_BELLY_DP = 22;
    private static final int TOUCHED_DP = 5;
    /** Si se suelta más cerca que esto, vuelve. */
    private static final int ENOUGH_DP = 36;
    private static final int THROW_DP = 400;
    /** En recorridos por segundo: por muy rápido que se tire, no se pasa de largo. */
    private static final float FASTEST = 7f;

    private final Listener listener;
    private final Surface surface = new Surface(this);
    private final Finger finger = new Finger();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF body = new RectF();
    /** El primero es el que mueven los botones; los demás salen de detrás. */
    private final List<Tube> tubes = new ArrayList<>();
    private final Segments ringer;

    private Bundle settings = Bundle.EMPTY;
    private Loudness.Mix mix;
    private boolean right = true;
    /** El nivel que había la última vez que se pulsó un botón, y de cuál era. */
    private int told = -1;
    private int toldStream = -1;
    private boolean wanted;
    private boolean isOpen;
    private boolean touching;
    private boolean pressed;
    private boolean dragging;
    private boolean pulling;
    /** A qué altura hace la panza. */
    private float bellyAt;
    private String title = "";
    private float roundness = 1f;
    private int length;
    private int fill = Color.WHITE;
    private Motion motion = Motion.NATURAL;
    private int slowdown = 1;
    private float pace = 1f;
    private boolean fast;

    private final Glide out = Glide.fraction(this::changed);
    private final Glide tall = Glide.fraction(this::changed);
    private final Glide open = new Glide(this::changed, 1f / 1000);
    private final Glide belly = new Glide(this::changed, 1f);
    private final Glide sway = new Glide(this::changed, 1f);
    /** Hacia arriba si es positivo. */
    private final Glide stretch = new Glide(this::changed, 1f);
    private final Glide[] all = {out, tall, open, belly, sway, stretch};

    private final Runnable leave = this::leave;
    private final Runnable lengthen = () -> tall.bounceTo(
            1f, STRETCH_MS * pace, motion.damping(STRETCH_BOUNCE));
    private final Runnable sink = () -> out.springTo(0f, GO_MS * pace);

    public VolumeView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setVisibility(GONE);
        setClipChildren(false);
        setMotionEventSplittingEnabled(false);
        ringer = new Segments(context, List.of("Silent", "Vibrate", "Ring"), mode -> {
            stay();
            listener.onRinger(mode);
        });
        ringer.setVisibility(INVISIBLE);
        addView(ringer);
        setSettings(Bundle.EMPTY);
    }

    /** Alto de la ventana que necesita, en px. */
    public static int height(Context context, Bundle settings) {
        return Math.round((above() + Prefs.VOLUME_LENGTH.get(settings) + FOOT_DP + FLARE_DP + SHADE_DP)
                * context.getResources().getDisplayMetrics().density);
    }

    /**
     * Dónde va su ventana para que el tubo quede centrado ahí sin salirse de la pantalla.
     *
     * @param part 0..1, de arriba abajo
     */
    public static int top(Context context, Bundle settings, int screen, float part) {
        float density = context.getResources().getDisplayMetrics().density;
        float middle = (above() + Prefs.VOLUME_LENGTH.get(settings) / 2f) * density;
        int most = Math.max(0, screen - height(context, settings));
        return Math.max(0, Math.min(most, Math.round(part * screen - middle)));
    }

    private static int above() {
        return SHADE_DP + FLARE_DP + HEAD_DP;
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        length = dp(Prefs.VOLUME_LENGTH.get(settings));
        roundness = Prefs.PILL_CORNERS.percent(settings);
        motion = Prefs.MOTION.get(settings);
        fill = Prefs.VOLUME_COLOR.get(settings) == Fill.ACCENT
                ? Tone.lighten(getContext().getColor(android.R.color.system_accent1_300), 0.45f)
                : Color.WHITE;
        surface.setSettings(settings);
        words.setTypeface(Type.of(this, settings, 600));
        words.setColor(Color.WHITE);
        ringer.setLook(Type.of(this, settings, 600), fill, 1f);
        setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        ringer.setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        setSlowdown(slowdown);
        requestLayout();
        invalidate();
    }

    /** @param slowdown 1 para la velocidad real */
    public void setSlowdown(int slowdown) {
        this.slowdown = slowdown;
        pace = slowdown * motion.pace();
        tubes.forEach(this::dress);
    }

    public void setSide(Side side) {
        if (right == (side == Side.RIGHT)) return;
        right = !right;
        requestLayout();
    }

    private void dress(Tube tube) {
        tube.setLook(Type.of(this, settings, 600), fill, motion, pace);
        tube.setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
    }

    public boolean isOut() {
        return wanted;
    }

    public boolean isOpen() {
        return isOpen;
    }

    /** Han cambiado, pero no hay por qué enseñarlos. */
    public void update(Loudness.Mix next) {
        // El de los botones va siempre junto al borde.
        List<Loudness> order = new ArrayList<>(List.of(next.main()));
        for (Loudness one : next.all()) if (one.stream() != next.main().stream()) order.add(one);
        // Con todos a la vista, cada uno se queda en su sitio.
        if (isOpen && mix != null && order.size() == tubes.size()) {
            order.sort(Comparator.comparingInt(one -> placeOf(one.stream())));
        }
        boolean same = order.size() == tubes.size();
        for (int i = 0; same && i < order.size(); i++) {
            same = order.get(i).stream() == tubes.get(i).what().stream();
        }
        if (!same) rebuild(order);
        for (int i = 0; i < order.size(); i++) tubes.get(i).set(order.get(i), same && wanted);
        if (title.isEmpty() || !isOpen) title = next.main().name();
        mix = next;
        ringer.select(next.ringer());
        if (wanted) invalidate();
    }

    private int placeOf(int stream) {
        for (int i = 0; i < tubes.size(); i++) if (tubes.get(i).what().stream() == stream) return i;
        return tubes.size();
    }

    private void rebuild(List<Loudness> order) {
        tubes.forEach(this::removeView);
        tubes.clear();
        for (int i = 0; i < order.size(); i++) {
            Tube tube = new Tube(getContext(), this::changed, (what, level) -> {
                title = what.name();
                stay();
                listener.onLevel(what, level);
            });
            dress(tube);
            tubes.add(tube);
            addView(tube, 0); // El primero queda encima.
        }
        place();
    }

    /** El usuario ha pulsado un botón de volumen. */
    public void show(Loudness.Mix next) {
        Loudness main = next.main();
        boolean other = toldStream != main.stream();
        boolean stuck = !other && told == main.level() && main.isAtEnd();
        boolean up = other || main.level() >= told && !(stuck && main.level() <= main.least());
        told = main.level();
        toldStream = main.stream();
        boolean first = !wanted;
        wanted = true;
        setVisibility(VISIBLE);
        update(next);
        if (first) {
            removeCallbacks(sink);
            bellyAt = middle();
            out.bounceTo(1f, COME_MS * pace, motion.damping(COME_BOUNCE));
            belly.kick(BELLY * density(), WOBBLE_MS * pace, motion.damping(WOBBLE));
            postDelayed(lengthen, (long) (LATER_MS * pace));
        } else if (stuck) {
            stretch.kick((up ? 1 : -1) * BUMP * density(), WOBBLE_MS * pace, motion.damping(WOBBLE));
        } else {
            sway.kick((up ? -1 : 1) * NUDGE * density(), WOBBLE_MS * pace, motion.damping(WOBBLE));
        }
        claim();
        stay();
    }

    public void hide() {
        if (!wanted) return;
        wanted = isOpen = touching = false;
        letGo();
        removeCallbacks(leave);
        removeCallbacks(lengthen);
        open.easeTo(0f, CLOSE_MS * pace, CLOSING);
        tall.springTo(0f, GO_MS * pace);
        postDelayed(sink, (long) (LATER_MS * pace));
        claim();
        changed();
    }

    /** Sin despedirse, p. ej. porque se apaga la pantalla. */
    public void vanish() {
        hide();
        removeCallbacks(sink);
        for (Glide glide : all) glide.set(0f);
        changed();
    }

    public void setOpen(boolean opens) {
        if (opens == isOpen || opens && !wanted) return;
        if (!opens) {
            hide();
            return;
        }
        unfold(0f);
    }

    /** @param speed a la que lo lleva el dedo hacia dentro, en recorridos por segundo */
    private void unfold(float speed) {
        isOpen = true;
        title = mix.main().name();
        open.throwTo(1f, speed, OPEN_MS * pace, motion.damping(OPEN_BOUNCE));
        if (belly.get() == 0f) {
            bellyAt = middle();
            belly.kick(BELLY * density(), WOBBLE_MS * pace, motion.damping(WOBBLE));
        }
        claim();
        stay();
    }

    /** Cada vez que se usa, vuelve a empezar la cuenta. */
    private void stay() {
        removeCallbacks(leave);
        postDelayed(leave, (long) slowdown * listener.patience(isOpen ? LONG_MS : SHORT_MS));
    }

    private void leave() {
        if (touching) postDelayed(leave, BUSY_MS); else hide();
    }

    private float middle() {
        return dp(above()) + length / 2f;
    }

    /** Lo que se mete en la pantalla con solo el tubo principal, y con todos. */
    private float narrow() {
        return dp(2 * GAP_DP + Tube.WIDTH_DP);
    }

    private float wide() {
        int count = Math.max(1, tubes.size());
        return dp(GAP_DP + count * (Tube.WIDTH_DP + BETWEEN_DP) - BETWEEN_DP + MARGIN_DP);
    }

    /** @param depth px desde el borde de la pantalla hacia dentro */
    private float x(float depth) {
        return right ? dp(WIDTH_DP) - depth : depth;
    }

    /** Dice dónde atiende al dedo cuando acabe de moverse. */
    private void claim() {
        Region region = new Region();
        List<Rect> kept = List.of();
        if (wanted) {
            float top = dp(above());
            Rect space = isOpen ? between(wide(), top - dp(HEAD_DP), top + length + dp(FOOT_DP))
                    : between(narrow() + dp(REACH_DP), top - dp(PAD_DP + REACH_DP),
                            top + length + dp(PAD_DP + REACH_DP));
            region.set(space);
            // Tirar de él desde el borde no es el gesto de volver.
            int half = Math.min(length + 2 * dp(PAD_DP), dp(KEPT_DP)) / 2;
            kept = List.of(new Rect(space.left, Math.round(middle()) - half,
                    space.right, Math.round(middle()) + half));
        }
        setSystemGestureExclusionRects(kept);
        listener.onSpace(region);
    }

    private Rect between(float depth, float top, float bottom) {
        return new Rect(Math.round(Math.min(x(0f), x(depth))), Math.round(top),
                Math.round(Math.max(x(0f), x(depth))), Math.round(bottom));
    }

    private boolean isIdle() {
        return !wanted && out.get() <= 0f && !out.isMoving() && out.target() == 0f;
    }

    private void changed() {
        place();
        boolean moving = false;
        for (Glide glide : all) moving |= glide.isMoving();
        for (Tube tube : tubes) moving |= tube.isMoving();
        hurry(moving);
        invalidate();
        // Sin nada que enseñar, su ventana desaparece y no gasta.
        if (isIdle()) setVisibility(GONE);
    }

    /** La pantalla va a su frecuencia más alta solo mientras se mueve. */
    private void hurry(boolean fast) {
        if (this.fast == fast || Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return;
        this.fast = fast;
        setRequestedFrameRate(fast ? REQUESTED_FRAME_RATE_CATEGORY_HIGH
                : REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
    }

    /** Lleva los tubos con el líquido: el principal sale del borde, y los demás de detrás de él. */
    private void place() {
        float opened = open.get();
        int inwards = right ? -1 : 1;
        float down = sway.get() - stretch.get() / 2f;
        // Primero sale el líquido, y cuando hay sitio se ve lo que lleva dentro.
        float inside = clamp((Math.min(out.get(), tall.get()) - 0.45f) / 0.35f);
        for (int i = 0; i < tubes.size(); i++) {
            Tube tube = tubes.get(i);
            float behind = i * dp(Tube.WIDTH_DP + BETWEEN_DP) * (Math.min(1.1f, opened) - 1f);
            tube.setTranslationX(inwards * (narrow() * (out.get() - 1f) + behind));
            tube.setTranslationY(down);
            tube.setGrown(Math.min(1f, tall.get()));
            tube.setLit(inside);
            // Hasta que no están a la vista no se escribe nada en ellos.
            tube.setSeen(i == 0 ? 1f : clamp((opened - 0.55f) / 0.35f));
            tube.setVisibility(i == 0 || opened > 0.02f ? VISIBLE : INVISIBLE);
        }
        float shown = clamp((opened - 0.65f) / 0.3f);
        ringer.setAlpha(shown);
        // Crece desde el borde con lo demás.
        ringer.setPivotX(right ? ringer.getWidth() : 0f);
        ringer.setScaleX(Math.max(0.5f, Math.min(1.05f, opened)));
        ringer.setTranslationY(down - (1f - shown) * dp(10));
        ringer.setVisibility(shown > 0f ? VISIBLE : INVISIBLE);
    }

    @Override
    protected void onMeasure(int width, int height) {
        int narrow = MeasureSpec.makeMeasureSpec(dp(Tube.WIDTH_DP), MeasureSpec.EXACTLY);
        int tall = MeasureSpec.makeMeasureSpec(length, MeasureSpec.EXACTLY);
        for (Tube tube : tubes) tube.measure(narrow, tall);
        ringer.measure(MeasureSpec.makeMeasureSpec(Math.round(wide()) - dp(GAP_DP + MARGIN_DP),
                MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(RINGER_DP), MeasureSpec.EXACTLY));
        setMeasuredDimension(dp(WIDTH_DP), height(getContext(), settings));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int from = dp(above());
        for (int i = 0; i < tubes.size(); i++) {
            put(tubes.get(i), dp(GAP_DP + i * (Tube.WIDTH_DP + BETWEEN_DP)), from);
        }
        put(ringer, dp(GAP_DP), from + length + dp(FOOT_DP - MARGIN_DP - RINGER_DP));
        place();
        claim();
        invalidate();
    }

    private void put(View view, int depth, int top) {
        int wide = view.getMeasuredWidth();
        int left = right ? dp(WIDTH_DP) - depth - wide : depth;
        view.layout(left, top, left + wide, top + view.getMeasuredHeight());
    }

    @Override
    protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        // Ha girado, o es otra densidad: ya saldrá donde toque.
        vanish();
        setSettings(settings);
    }

    private static float lerp(float from, float to, float progress) {
        return from + (to - from) * progress;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    /** El contorno: sale del borde, se redondea hacia dentro y vuelve a él. */
    private void outline() {
        float opened = open.get();
        float depth = Math.max(0f, narrow() * out.get() + (wide() - narrow()) * opened);
        // De gota a todo lo largo.
        float half = lerp(dp(GAP_DP), length / 2f + dp(PAD_DP), Math.max(0f, tall.get()));
        float more = clamp(opened) + Math.max(0f, opened - 1f) * 0.3f;
        float middle = middle() + sway.get();
        float top = middle - half - more * dp(HEAD_DP - PAD_DP) - Math.max(0f, stretch.get());
        float bottom = middle + half + more * dp(FOOT_DP - PAD_DP) + Math.max(0f, -stretch.get());

        float side = clamp((bottom - top - narrow()) / dp(SIDE_DP));
        depth = Math.max(0f, depth + (1f - side) * belly.get());
        float bulge = Math.max(-0.4f * depth, side * belly.get());

        float corner = lerp(0.62f * narrow(), Math.max(dp(LEAST_CORNER_DP), roundness * dp(CORNER_DP)),
                clamp(opened));
        float across = Math.min(corner, 0.62f * depth);
        float along = Math.min(corner, (bottom - top) / 2f);
        float flare = Math.min(dp(FLARE_DP), depth - across);
        float drop = dp(FLARE_DP);
        float slope = SLOPE * (float) Math.pow(1f - clamp(opened / 0.6f), 2);
        // Lo recto entre las dos curvas va igual de inclinado, y así no se nota dónde empieza.
        float fall = slope * (depth - across - flare);
        float edge = x(0f);
        float beyond = x(-dp(BEYOND_DP));

        shape.rewind();
        shape.moveTo(beyond, top - drop);
        shape.lineTo(edge, top - drop);
        shape.cubicTo(edge, top - drop + ROUND * drop,
                x(flare - ROUND * flare), top - slope * ROUND * flare, x(flare), top);
        shape.lineTo(x(depth - across), top + fall);
        shape.cubicTo(x(depth - across + ROUND * across), top + fall + slope * ROUND * across,
                x(depth), top + along - ROUND * along, x(depth), top + along);
        float start = top + along;
        float end = bottom - along;
        float at = Math.max(lerp(start, end, 0.2f), Math.min(lerp(start, end, 0.8f), bellyAt));
        shape.cubicTo(x(depth), lerp(start, at, 0.5f),
                x(depth + bulge), lerp(start, at, 0.5f), x(depth + bulge), at);
        shape.cubicTo(x(depth + bulge), lerp(at, end, 0.5f),
                x(depth), lerp(at, end, 0.5f), x(depth), end);
        shape.cubicTo(x(depth), bottom - along + ROUND * along,
                x(depth - across + ROUND * across), bottom - fall - slope * ROUND * across,
                x(depth - across), bottom - fall);
        shape.lineTo(x(flare), bottom);
        shape.cubicTo(x(flare - ROUND * flare), bottom + slope * ROUND * flare,
                edge, bottom + drop - ROUND * drop, edge, bottom + drop);
        shape.lineTo(beyond, bottom + drop);
        shape.close();
        float far = depth + Math.max(0f, bulge);
        body.set(Math.min(edge, x(far)), top, Math.max(edge, x(far)), bottom);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (mix == null || isIdle()) return;
        outline();
        if (body.width() < 1f) return;
        float strength = clamp(out.get());
        surface.shadow(canvas, shape, strength, SHADE_DP);
        paint.setColor(Color.BLACK);
        canvas.drawPath(shape, paint);
        int save = canvas.save();
        canvas.clipPath(shape);
        super.dispatchDraw(canvas);
        float shown = clamp((open.get() - 0.65f) / 0.3f);
        if (shown > 0f) {
            words.setAlpha(Math.round(255 * shown));
            words.setTextSize(Type.fit(this, 14, 1.3f * 14 * density()));
            // Encima del tubo que esté más a la izquierda, que aún puede estar llegando.
            float left = tubes.get(right ? tubes.size() - 1 : 0).getX();
            canvas.drawText(title, left + dp(2), dp(above() - MARGIN_DP) + sway.get(), words);
        }
        canvas.restoreToCount(save);
        surface.edge(canvas, shape, body, strength);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) touching = true;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) touching = false;
        if (action != MotionEvent.ACTION_OUTSIDE && wanted) {
            listener.onTouch();
            stay();
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        // Con uno solo, todo el dibujo es de donde cogerlo.
        if (!isOpen) return true;
        finger.track(event);
        return event.getActionMasked() == MotionEvent.ACTION_MOVE && inwards() < -slop() && isAcross();
    }

    /** Lo que ha ido el dedo desde el borde hacia dentro. */
    private float inwards() {
        return right ? -finger.right() : finger.right();
    }

    private boolean isAcross() {
        return Math.abs(finger.right()) > Math.abs(finger.down());
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_OUTSIDE) {
            // Uno solo se va enseguida; todos tapan lo de debajo.
            if (isOpen) hide();
            return false;
        }
        finger.track(event);
        if (!finger.isDown()) return false;
        switch (action) {
            case MotionEvent.ACTION_DOWN -> {
                pressed = wanted && !isOpen;
                if (pressed) reach(event.getY());
            }
            case MotionEvent.ACTION_MOVE -> move(event.getY());
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    end(action == MotionEvent.ACTION_UP);
            default -> { }
        }
        return true;
    }

    /** El líquido se acerca un poco al dedo. */
    private void reach(float y) {
        bellyAt = y;
        belly.springTo(dp(TOUCHED_DP), CLOSE_MS * pace);
    }

    private void move(float y) {
        if (dragging) {
            bellyAt = y;
            tubes.get(0).drag(finger.down());
            invalidate();
        } else if (pulling) {
            pull(y);
        } else if (Math.hypot(finger.right(), finger.down()) <= slop()) {
            return;
        } else if (isAcross() && inwards() < 0f) {
            hide(); // Devuelto al borde.
        } else if (pressed) {
            pulling = isAcross();
            dragging = !pulling;
            if (dragging) tubes.get(0).take();
            finger.restart();
        }
    }

    private void pull(float y) {
        float pulled = Math.max(0f, inwards());
        bellyAt = y;
        belly.set(Math.min(dp(MOST_BELLY_DP), dp(TOUCHED_DP) + FOLLOWS * pulled));
        open.set(Math.min(1f, pulled / (wide() - narrow())));
    }

    private void end(boolean up) {
        boolean tapped = up && pressed && !dragging && !pulling;
        boolean pulled = pulling;
        float far = inwards();
        float speed = pulled ? (right ? -1 : 1) * finger.speedRight() : 0f;
        letGo();
        finger.lift();
        if (tapped) {
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            unfold(0f);
        } else if (pulled) {
            float each = Math.max(-FASTEST, Math.min(FASTEST, speed / (wide() - narrow())));
            if (up && (far > dp(ENOUGH_DP) || speed > dp(THROW_DP)) && speed > -dp(THROW_DP)) {
                performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                unfold(each);
            } else {
                open.springTo(0f, each, CLOSE_MS * pace);
            }
        }
    }

    private void letGo() {
        if (dragging) tubes.get(0).release();
        pressed = dragging = pulling = false;
        belly.bounceTo(0f, WOBBLE_MS * pace, motion.damping(WOBBLE));
    }

    private int slop() {
        return ViewConfiguration.get(getContext()).getScaledTouchSlop();
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    private int dp(int value) {
        return Math.round(value * density());
    }
}
