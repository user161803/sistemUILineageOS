package dev.sysuitweaks.pill;

import android.animation.TimeInterpolator;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

import dev.sysuitweaks.Prefs;

/**
 * Isla alrededor de la cámara: en reposo es el propio agujero, y cuando pasa algo se ensancha para
 * contarlo. Al tocarla se mete en la cámara y de ella cae una tarjeta, que se abre debajo. Ocupa todo el
 * ancho de su ventana, pero solo atiende al dedo donde se ve.
 *
 * <p>Los tiempos y los rebotes son los de Droidbubble con su velocidad de serie.
 */
@SuppressLint("ViewConstructor")
public final class IslandView extends FrameLayout {
    public interface Listener {
        void onOpen(Happening what);

        void onDeed(PendingIntent intent);

        void onAction(PillView.Action action);

        void onSeek(long position);

        /** El dedo tira de la barra de estado; llega el gesto entero, desde el principio. */
        void onPull(MotionEvent event);

        /**
         * @param touchable dónde atiende al dedo
         * @param width lo que ocupa en la barra de estado; 0 si no se ve
         */
        void onSpace(Region touchable, int width);

        /** Ha entrado en su ventana, o la pantalla ha girado. */
        void onScreenChange();
    }

    /** Alto de la ventana que necesita, con su sombra. */
    public static final int HEIGHT_DP = 300;

    /** Lo que se separa de la cámara o vuelve a ella: la isla y la segunda. */
    private static final int SPLIT_MS = 502;
    private static final float SPLIT_BOUNCE = 0.63f;
    private static final int TUCK_MS = 460;
    private static final float TUCK_BOUNCE = 0.82f;
    /** La tarjeta: primero cae y enseguida empieza a crecer. */
    private static final int OPEN_MS = 460;
    private static final float OPEN_BOUNCE = 0.74f;
    private static final int BLOOM_MS = 69;
    private static final int CLOSE_MS = 271;
    private static final int RISE_MS = 286;
    private static final TimeInterpolator CLOSING = new PathInterpolator(0.28f, 0f, 0.2f, 1f);
    private static final TimeInterpolator SMOOTH = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
    /** Al soltarla con el dedo sigue con la velocidad que lleve. */
    private static final int LET_GO_MS = 420;
    private static final int SWAP_MS = 350;
    private static final int PRESS_MS = 200;
    /** Antes de soltar la segunda, la isla coge impulso hacia el otro lado. */
    private static final int RECOIL_WAIT_MS = 43;
    private static final int RECOIL_MS = 107;
    private static final float RECOIL_DP = 7.5f;
    private static final int UNRECOIL_MS = 433;
    private static final float UNRECOIL_BOUNCE = 0.54f;
    /** Los paréntesis salen despedidos cuando la isla ya casi ha salido. */
    private static final int FLARE_WAIT_MS = 100;
    private static final int FLARE_MS = 557;
    private static final float FLARE_BOUNCE = 0.65f;
    private static final float FLARE_DP_PER_SECOND = 168f;
    /** Lo de dentro llega desenfocado y se aclara. */
    private static final int HAZE_DP = 10;
    private static final int HAZE_IN_MS = 157;
    private static final int HAZE_OUT_MS = 343;
    private static final int MIST_DP = 15;
    private static final int MIST_MS = 207;
    /** Al cambiar de canción la carátula da dos vueltas, se pasa un poco y vuelve. */
    private static final int FLIP_MS = 390;
    private static final int UNFLIP_MS = 293;
    private static final float FLIP_BOUNCE = 0.56f;
    private static final int TURNS = 720;
    private static final int TOO_FAR = 18;
    private static final TimeInterpolator FLIPPING = new PathInterpolator(0.22f, 0.9f, 0.3f, 1f);
    /** Media vuelta del latido del punto de grabar. */
    private static final int THROB_MS = 650;
    /** Lo que sobresale de la cámara por arriba y por abajo. */
    private static final int RIM_DP = 3;
    /** Aire alrededor de lo que lleva dentro. */
    private static final int INSET_DP = 6;
    private static final int GAP_DP = 6;
    private static final int MARGIN_DP = 10;
    private static final int PADDING_DP = 18;
    private static final int CORNER_DP = 36;
    private static final int ROW_DP = 60;
    /** De lo alto de la isla a lo alto de la tarjeta: queda debajo de la cámara. */
    private static final int DROP_DP = 52;
    private static final int BRACKET_GAP_DP = 4;
    private static final float BRACKET_DP = 5f;
    private static final float BRACKET_STROKE_DP = 2.25f;
    /** Separadas más que esto, ya no las une nada. */
    private static final float NECK_DP = 4.8f;
    private static final int ART_DP = 60;
    private static final int ICON_DP = 46;
    private static final int ART_CORNER_DP = 12;
    private static final int TIME_SP = 14;
    private static final int TIME_OPEN_SP = 24;
    private static final int FLING_DP = 300;
    /** Al soltarla por encima de esto sigue abierta. */
    private static final float STAYS = 0.7f;
    private static final int BEAT_MS = 50;
    private static final float TINT_LUMINANCE = 0.035f;

    private final Listener listener;
    private final Surface surface = new Surface(this);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final Path clip = new Path();
    private final Path bolt = new Path();
    private final RectF hole = new RectF();
    private final RectF shape = new RectF();
    private final RectF compact = new RectF();
    private final RectF opened = new RectF();
    private final RectF other = new RectF();
    private final RectF glyph = new RectF();
    private final Path neck = new Path();
    private final Path bracket = new Path();
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Camera camera = new Camera();
    private final RenderNode hazed = new RenderNode("isla");
    private final RenderNode misted = new RenderNode("tarjeta");
    private final Finger finger = new Finger();
    private final Pulse pulse = new Pulse(this);
    private final Artwork artwork = new Artwork(this, this::recolor);
    private final Equalizer equalizer = new Equalizer(this, BEAT_MS);

    private final LinearLayout body;
    private final LinearLayout names;
    private final TextView title;
    private final TextView text;
    private final LinearLayout seek;
    private final SeekLine line;
    private final LinearLayout buttons;
    private final RoundButton play;
    private final LinearLayout deeds;

    private Bundle settings = Bundle.EMPTY;
    private List<Happening> items = List.of();
    /** La que se ve, o la última que se vio mientras se encoge. */
    private Happening main;
    private Happening second;
    /** Lo que enseña la tarjeta, o lo último que enseñó mientras se cierra. */
    private Happening card;
    /** La que se está yendo al cambiar de una a otra. */
    private Happening leaving;
    /** La que ha abierto el usuario, aunque no sea la más importante. */
    private String chosen;
    private boolean tucked;
    private boolean isOpen;
    /** 0 dentro de la cámara, 1 ensanchada. */
    private final Glide grown = Glide.fraction(this::changed);
    /** La tarjeta: 0 en la cámara, 1 en su sitio. */
    private final Glide drop = new Glide(this::changed, 1f / 1000);
    /** La tarjeta: 0 del tamaño de la cámara, 1 del todo. */
    private final Glide open = new Glide(this::changed, 1f / 1000);
    /** 1 con la segunda ya separada. */
    private final Glide apart = Glide.fraction(this::changed);
    private final Glide swap = Glide.fraction(this::changed);
    private final Glide press = Glide.fraction(this::invalidate);
    /** Lo que se ensancha a cada lado, en px. */
    private final Glide side = new Glide(this::changed, 1f);
    /** Lo que se aparta la isla a un lado y lo que salen los paréntesis, en px. */
    private final Glide recoil = new Glide(this::changed, 1f);
    private final Glide flare = new Glide(this::changed, 1f);
    /** Lo desenfocado que está lo de dentro de la isla y de la tarjeta. */
    private final Glide haze = Glide.fraction(this::changed);
    private final Glide mist = Glide.fraction(this::changed);
    /** Los grados que lleva girados la carátula. */
    private final Glide flip = new Glide(this::flipped, 1f);
    private final Glide[] all = {grown, drop, open, apart, swap, side, recoil, flare, haze, mist, flip};
    private boolean both;
    private boolean brackets;
    private boolean fast;
    private int slowdown = 1;

    private final Runnable tick = this::tick;
    private final Runnable throb = this::invalidate;
    private final Runnable bloom = () -> open.bounceTo(1f, OPEN_MS * slowdown, OPEN_BOUNCE);
    private final Runnable shoot = () -> flare.kick(
            FLARE_DP_PER_SECOND * density() / slowdown, FLARE_MS * slowdown, FLARE_BOUNCE);
    private final Runnable lean = () -> recoil.easeTo(-RECOIL_DP * density(), RECOIL_MS * slowdown, SMOOTH);
    private final Runnable split = this::split;
    private final Runnable hold = this::hold;
    private Happening touched;
    private MotionEvent began;
    private boolean pulling;
    private boolean dragging;

    public IslandView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setVisibility(GONE);
        // Para TalkBack; el dedo va por su cuenta.
        setClickable(true);
        setLongClickable(true);
        words.setTextAlign(Paint.Align.RIGHT);
        words.setFontFeatureSettings("tnum");
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeWidth(BRACKET_STROKE_DP * density());
        float[] points = {13.5f, 2.5f, 5.5f, 13.6f, 11f, 13.6f, 10.5f, 21.5f, 18.5f, 10.4f, 13f, 10.4f};
        bolt.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) bolt.lineTo(points[i], points[i + 1]);
        bolt.close();

        title = label();
        text = label();
        names = new LinearLayout(context);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setGravity(Gravity.CENTER_VERTICAL);
        names.addView(title);
        names.addView(text);

        TextView elapsed = label();
        TextView total = label();
        elapsed.setEllipsize(null); // Los que se desplazan recolocan todo al cambiar.
        total.setEllipsize(null);
        line = new SeekLine(context, elapsed, total, listener::onSeek);
        seek = new LinearLayout(context);
        seek.setGravity(Gravity.CENTER_VERTICAL);
        seek.addView(elapsed);
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(0, dp(36), 1f);
        lineParams.leftMargin = lineParams.rightMargin = dp(12);
        seek.addView(line, lineParams);
        seek.addView(total);

        buttons = new LinearLayout(context);
        buttons.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        buttons.setGravity(Gravity.CENTER);
        play = new RoundButton(context, PillView.Action.PLAY_PAUSE, 42, listener::onAction);
        addButton(new RoundButton(context, PillView.Action.PREVIOUS, 32, listener::onAction));
        addButton(play);
        addButton(new RoundButton(context, PillView.Action.NEXT, 32, listener::onAction));
        for (int i = 0; i < buttons.getChildCount(); i++) ((RoundButton) buttons.getChildAt(i)).lively();
        deeds = new LinearLayout(context);

        body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(names);
        body.addView(seek);
        body.addView(buttons);
        body.addView(deeds);
        body.setPadding(dp(PADDING_DP), dp(PADDING_DP), dp(PADDING_DP), dp(12));
        body.setAlpha(0f);
        body.setVisibility(INVISIBLE);
        LayoutParams params = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.leftMargin = params.rightMargin = dp(MARGIN_DP);
        addView(body, params);
        haze.set(1f);
        mist.set(1f);
        setSettings(Bundle.EMPTY);
    }

    private void addButton(RoundButton button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(60), dp(54));
        params.leftMargin = params.rightMargin = dp(10);
        buttons.addView(button, params);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        brackets = Prefs.ISLAND_BRACKETS.get(settings);
        surface.setSettings(settings);
        setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        line.setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        words.setTypeface(Type.of(this, settings, 600));
        style(title, 17, 700, 1f);
        style(text, 14, 500, PlayerCard.SOFT);
        for (int i = 0; i < seek.getChildCount(); i++) {
            if (!(seek.getChildAt(i) instanceof TextView time)) continue;
            time.setTextSize(12);
            time.setTypeface(Type.of(this, settings, 500));
            time.setFontFeatureSettings("tnum");
        }
        fill();
        arrange(false);
    }

    /** @param slowdown 1 para la velocidad real */
    public void setSlowdown(int slowdown) {
        this.slowdown = slowdown;
    }

    /** @param hole la cámara, en coordenadas de esta vista */
    public void setHole(RectF hole) {
        if (this.hole.equals(hole)) return;
        this.hole.set(hole);
        requestLayout();
        arrange(false);
    }

    /** @param tucked si no debe verse, p. ej. a pantalla completa o con el móvil bloqueado */
    public void setTucked(boolean tucked) {
        if (this.tucked == tucked) return;
        this.tucked = tucked;
        arrange(true);
    }

    /** @param items de más a menos importante */
    public void setItems(List<Happening> items) {
        this.items = List.copyOf(items);
        arrange(true);
    }

    public boolean isOpen() {
        return isOpen;
    }

    /** Si no queda nada que dibujar. */
    private boolean isIdle() {
        return !wanted() && !isOut() && !grown.isMoving() && !drop.isMoving() && !open.isMoving();
    }

    private boolean isOut() {
        return grown.get() > 0f || isCardOut();
    }

    private boolean isCardOut() {
        return isOpen || drop.get() > 0f || open.get() > 0f;
    }

    private boolean wanted() {
        return !tucked && !items.isEmpty() && !hole.isEmpty();
    }

    /** Decide qué se ve y pone en marcha lo que tenga que moverse. */
    private void arrange(boolean moves) {
        boolean wanted = wanted();
        Happening next = main;
        Happening rest = null;
        if (wanted) {
            next = items.get(0);
            for (Happening item : items) if (item.key().equals(chosen)) next = item;
            for (Happening item : items) {
                if (item.isSameAs(next) || item.kind() == Happening.Kind.CHARGING) continue;
                rest = item;
                break;
            }
        }
        if (next == null) return;
        if (wanted) setVisibility(VISIBLE);
        boolean other = !next.isSameAs(main);
        if (other && main != null && isShown() && isOut()) {
            leaving = main;
            swap.set(0f);
            swap.springTo(1f, SWAP_MS * slowdown);
        } else if (other) {
            leaving = null;
            swap.set(1f);
        }
        if (other || !wanted) setOpenQuietly(false);
        if (isOpen && isShown() && isOtherSong(main, next)) {
            flip.set(0f);
            flip.easeTo(TURNS + TOO_FAR, FLIP_MS * slowdown, FLIPPING);
        }
        main = next;
        // Mientras se cierra sigue enseñando lo suyo.
        if (isOpen || !isCardOut() || card == null || card.isSameAs(next)) card = next;
        if (rest != null) second = rest;
        if (next.track() != null) artwork.set(next.track().art(), !isShown() || other);
        else if (second != null && second.track() != null) {
            artwork.set(second.track().art(), !isShown());
        }
        recolor();
        fill();

        float wide = sideOf(next);
        if (moves && isShown() && isOut()) side.bounceTo(wide, SPLIT_MS * slowdown, SPLIT_BOUNCE);
        else side.set(wide);
        // Abierta, la isla y la segunda se quedan dentro de la cámara.
        grow(wanted && !isOpen ? 1f : 0f, moves);
        part(rest != null && !isOpen, moves);
        claim(wanted, rest != null && !isOpen);
        setContentDescription(describe(next));
        tick();
        invalidate();
    }

    /** La isla sale de la cámara o vuelve a ella. */
    private void grow(float target, boolean moves) {
        if (grown.target() == target && (moves || grown.isMoving() || grown.get() == target)) return;
        removeCallbacks(shoot);
        if (!moves && !grown.isMoving()) {
            grown.set(target);
            return;
        }
        if (target > 0f) {
            postDelayed(shoot, FLARE_WAIT_MS * (long) slowdown);
        } else {
            flare.set(0f);
        }
        if (isOpen) grown.bounceTo(target, TUCK_MS * slowdown, TUCK_BOUNCE);
        else grown.bounceTo(target, SPLIT_MS * slowdown, SPLIT_BOUNCE);
    }

    /** La segunda se separa de la isla o vuelve a ella. */
    private void part(boolean parts, boolean moves) {
        if (both == parts) return;
        both = parts;
        removeCallbacks(lean);
        removeCallbacks(split);
        if (!moves && !apart.isMoving()) {
            recoil.set(0f);
            apart.set(parts ? 1f : 0f);
        } else if (parts) {
            postDelayed(lean, RECOIL_WAIT_MS * (long) slowdown);
            postDelayed(split, (RECOIL_WAIT_MS + RECOIL_MS) * (long) slowdown);
        } else {
            apart.springTo(0f, TUCK_MS * slowdown);
            recoil.springTo(0f, TUCK_MS * slowdown);
        }
    }

    private void split() {
        apart.bounceTo(1f, SPLIT_MS * slowdown, SPLIT_BOUNCE);
        recoil.bounceTo(0f, UNRECOIL_MS * slowdown, UNRECOIL_BOUNCE);
    }

    private static boolean isOtherSong(Happening before, Happening now) {
        return before != null && before.isSameAs(now) && before.track() != null && now.track() != null
                && !(before.track().title() + before.track().artist())
                        .equals(now.track().title() + now.track().artist());
    }

    /** Tras pasarse de las dos vueltas, vuelve atrás; y dos vueltas son ninguna. */
    private void flipped() {
        if (!flip.isMoving() && flip.get() > TURNS) flip.bounceTo(TURNS, UNFLIP_MS * slowdown, FLIP_BOUNCE);
        else if (!flip.isMoving() && flip.get() == TURNS) flip.set(0f);
        changed();
    }

    public void setOpen(boolean open) {
        if (open && !wanted() || isOpen == open) return;
        setOpenQuietly(open);
        arrange(true);
    }

    private void setOpenQuietly(boolean opens) {
        if (isOpen == opens) return;
        isOpen = opens;
        removeCallbacks(bloom);
        if (opens) {
            chosen = main.key();
            card = main;
            recolor();
            fill();
            body.setVisibility(VISIBLE);
            title.setSelected(true);
            drop.bounceTo(1f, OPEN_MS * slowdown, OPEN_BOUNCE);
            postDelayed(bloom, BLOOM_MS * (long) slowdown);
        } else {
            chosen = null;
            open.easeTo(0f, CLOSE_MS * slowdown, CLOSING);
            drop.easeTo(0f, RISE_MS * slowdown, CLOSING);
        }
    }

    /** Dice dónde atiende al dedo y cuánto ocupa cuando acabe de moverse. */
    private void claim(boolean wanted, boolean both) {
        Region region = new Region();
        int width = 0;
        if (wanted) {
            float half = hole.width() / 2f + sideOf(main);
            float extra = both ? dp(GAP_DP) + thickness() : 0f;
            float sides = brackets ? dp(BRACKET_GAP_DP) + BRACKET_DP * density() : 0f;
            width = Math.round(2f * (half + extra + sides));
            if (isOpen) {
                region.set(dp(MARGIN_DP), Math.round(openTop()), getWidth() - dp(MARGIN_DP),
                        Math.round(openBottom()));
            } else {
                // Hasta el borde de la pantalla: ahí es donde cae el dedo.
                region.set(Math.round(hole.centerX() - half), 0,
                        Math.round(hole.centerX() + half + extra),
                        Math.round(hole.centerY() + thickness() / 2f) + dp(4));
            }
        }
        listener.onSpace(region, width);
        rest();
    }

    private float thickness() {
        return hole.height() + 2 * dp(RIM_DP);
    }

    private float openTop() {
        return hole.centerY() - thickness() / 2f + dp(DROP_DP);
    }

    private float openBottom() {
        return openTop() + body.getMeasuredHeight();
    }

    private float sideOf(Happening item) {
        float room = thickness();
        String words = side(item);
        if (words == null) return room;
        this.words.setTextSize(sp(TIME_SP));
        // Con ceros, para que no cambie de ancho con cada cifra.
        return Math.max(room, this.words.measureText(words.replaceAll("[0-9]", "0")) + dp(20));
    }

    /** @return lo que se escribe a la derecha, o null si va un dibujo */
    private static String side(Happening item) {
        if (item.clock() != null) return item.clock().text();
        return item.kind() == Happening.Kind.CHARGING ? percent(item) : null;
    }

    private static String percent(Happening item) {
        return Math.round(100 * item.progress()) + " %";
    }

    private static String describe(Happening item) {
        String side = side(item);
        StringBuilder words = new StringBuilder(item.title());
        if (!item.text().isEmpty()) words.append(", ").append(item.text());
        if (side != null) words.append(", ").append(side);
        return words.toString();
    }

    /** Escribe en la tarjeta lo que toque. */
    private void fill() {
        if (card == null) return;
        put(title, card.title());
        put(text, card.text());
        text.setVisibility(card.text().isEmpty() ? GONE : VISIBLE);
        Track track = card.track();
        boolean music = track != null;
        names.setPadding(dp(music ? ART_DP : ICON_DP) + dp(12), 0,
                dp(music ? 40 : 88), 0);
        names.setMinimumHeight(dp(ROW_DP));
        seek.setVisibility(music && track.duration() > 0 ? VISIBLE : GONE);
        buttons.setVisibility(music ? VISIBLE : GONE);
        if (music) {
            line.setTrack(track);
            play.setPlaying(track.playing());
        }
        if (card.deeds().equals(deeds.getTag())) return;
        deeds.setTag(card.deeds());
        deeds.removeAllViews();
        for (Happening.Deed deed : card.deeds()) deeds.addView(button(deed));
        deeds.setVisibility(card.deeds().isEmpty() ? GONE : VISIBLE);
        deeds.setPadding(0, dp(12), 0, dp(4));
    }

    /** Volver a poner el mismo texto reiniciaría su desplazamiento. */
    private static void put(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    private View button(Happening.Deed deed) {
        int color = deed.ends() ? Happening.Kind.RECORDING.color : Color.WHITE;
        TextView button = new DeedButton(getContext());
        button.setText(deed.label());
        button.setGravity(Gravity.CENTER);
        style(button, 14, 600, 1f);
        GradientDrawable back = new GradientDrawable();
        back.setCornerRadius(dp(21));
        back.setColor(deed.ends() ? color : PillView.withAlpha(color, 0.16f));
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(PillView.withAlpha(Color.WHITE, 0.25f)), back, null));
        button.setPadding(dp(10), 0, dp(10), 0);
        button.setOnClickListener(v -> listener.onDeed(deed.intent()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(42), 1f);
        params.leftMargin = params.rightMargin = dp(4);
        button.setLayoutParams(params);
        return button;
    }

    /** Se hunde de golpe al pulsarlo y rebota al soltarlo. */
    private static final class DeedButton extends TextView {
        private final Glide press = Glide.fraction(this::squeeze);

        DeedButton(Context context) {
            super(context);
            setSingleLine();
            setEllipsize(TextUtils.TruncateAt.END);
            setIncludeFontPadding(false);
        }

        private void squeeze() {
            setScaleX(1f - 0.08f * press.get());
            setScaleY(1f - 0.08f * press.get());
        }

        @Override
        public void setPressed(boolean pressed) {
            if (pressed == isPressed()) return;
            super.setPressed(pressed);
            if (pressed) press.springTo(1f, 65); else press.bounceTo(0f, 275, 0.48f);
        }
    }

    private TextView label() {
        TextView view = new TextView(getContext());
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        view.setMarqueeRepeatLimit(-1);
        view.setHorizontalFadingEdgeEnabled(true);
        view.setFadingEdgeLength(dp(14));
        view.setIncludeFontPadding(false);
        return view;
    }

    private void style(TextView view, int size, int weight, float alpha) {
        view.setTextSize(size);
        view.setTypeface(Type.of(this, settings, weight));
        view.setTextColor(PillView.withAlpha(Color.WHITE, alpha));
    }

    private int color(Happening item) {
        return item.kind() == Happening.Kind.MUSIC ? artwork.palette.main() : item.kind().color;
    }

    /** Arriba es negra, como la isla de la que sale. */
    private void recolor() {
        if (card == null) return;
        int end = Tone.darken(color(card), TINT_LUMINANCE);
        tint.setShader(new LinearGradient(0f, 0f, 0f, 1f,
                new int[] {Color.BLACK, Color.BLACK, end}, new float[] {0f, 0.3f, 1f},
                Shader.TileMode.CLAMP));
        invalidate();
    }

    private void changed() {
        if (!isCardOut()) {
            body.setVisibility(INVISIBLE);
            title.setSelected(false);
        }
        // Se aclara lo que ya tiene sitio, y se emborrona lo que se va.
        boolean clear = wanted() && !isOpen && grown.get() > 0.72f && open.get() < 0.25f;
        haze.easeTo(clear ? 0f : 1f, (clear ? HAZE_OUT_MS : HAZE_IN_MS) * slowdown, SMOOTH);
        mist.easeTo(isOpen && open.get() > 0.32f ? 0f : 1f, MIST_MS * slowdown, SMOOTH);
        if (swap.get() >= 1f) leaving = null;
        if (!both && apart.get() <= 0f) second = null;
        boolean moving = false;
        for (Glide glide : all) moving |= glide.isMoving();
        hurry(moving);
        invalidate();
        rest();
    }

    /** Sin nada que enseñar, su ventana desaparece y no gasta. */
    private void rest() {
        if (isIdle()) setVisibility(GONE);
    }

    /** La pantalla va a su frecuencia más alta solo mientras se mueve. */
    private void hurry(boolean fast) {
        if (this.fast == fast || Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return;
        this.fast = fast;
        setRequestedFrameRate(fast ? REQUESTED_FRAME_RATE_CATEGORY_HIGH
                : REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
    }

    /** Pone al día los relojes y la barra, y se repite mientras haga falta. */
    private void tick() {
        removeCallbacks(tick);
        if (main == null || !wanted() || !isShown()) return;
        invalidate();
        if (main.track() != null && isOpen) {
            line.tick();
            postDelayed(tick, 500);
        } else if (main.clock() != null && main.clock().still() == null) {
            // Al pasar de 9:59 a 10:00 necesita más sitio.
            side.springTo(sideOf(main), SPLIT_MS);
            postDelayed(tick, main.clock().untilNext());
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        listener.onScreenChange();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (isVisible) tick(); else removeCallbacks(tick);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        body.offsetTopAndBottom(Math.round(openTop()) - body.getTop());
        if (isOpen) claim(wanted(), false);
        invalidate();
    }

    @Override
    protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        setSettings(settings);
        listener.onScreenChange();
    }

    private static float lerp(float from, float to, float progress) {
        return from + (to - from) * progress;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    /** Las formas de este fotograma: la isla, la tarjeta abierta del todo y la tarjeta como va. */
    private void measure() {
        float out = Math.max(0f, grown.get());
        float swell = 1f + 0.05f * press.get();
        // De alto llega enseguida; el rebote es a lo ancho.
        float height = lerp(hole.height() - 2f, thickness(), clamp(3f * out)) / 2f * swell;
        float width = lerp(hole.width() - 2f, hole.width() + 2f * side.get(), out) / 2f * swell;
        float x = hole.centerX() + recoil.get() * clamp(out);
        compact.set(x - width, hole.centerY() - height, x + width, hole.centerY() + height);

        opened.set(dp(MARGIN_DP), openTop(), getWidth() - dp(MARGIN_DP), openBottom());
        float size = Math.max(0f, open.get());
        float fallen = Math.max(0f, drop.get());
        // Cae como una gota, y es la gota la que crece.
        float ball = thickness() * lerp(1f, 1.35f, clamp(fallen));
        float half = lerp(ball, opened.width(), size) / 2f;
        float tall = lerp(thickness(), opened.height(), size);
        float middle = lerp(hole.centerX(), opened.centerX(), clamp(fallen));
        float top = lerp(openTop() - dp(DROP_DP), openTop(), fallen);
        shape.set(middle - half, top, middle + half, top + tall);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (main == null || hole.isEmpty() || isIdle()) return;
        measure();
        drawSecond(canvas);
        if (isCardOut()) drawCard(canvas);
        drawCompact(canvas);
        if (brackets) drawBrackets(canvas);
    }

    private void drawCompact(Canvas canvas) {
        float corner = compact.height() / 2f;
        paint.setColor(Color.BLACK);
        canvas.drawRoundRect(compact, corner, corner, paint);
        float alpha = clamp(2f * grown.get() - 0.6f) * clamp(1f - (isOpen ? 3f : 1.8f) * open.get());
        if (alpha <= 0f) return;
        int save = clipTo(canvas, compact, corner);
        blurred(canvas, hazed, compact, dp(HAZE_DP) * haze.get(), inside -> {
            float swapped = leaving == null ? 1f : clamp(swap.get());
            if (leaving != null) drawInside(inside, leaving, alpha * (1f - swapped));
            drawInside(inside, main, alpha * swapped);
        });
        canvas.restoreToCount(save);
    }

    private void drawCard(Canvas canvas) {
        float now = clamp(open.get());
        // Al volver se funde con la isla, que ya está saliendo.
        float alpha = isOpen ? 1f : clamp((now - 0.05f) / 0.95f);
        if (alpha <= 0f || shape.width() < 1f) return;
        float corner = Math.min(Math.min(shape.width(), shape.height()) / 2f,
                lerp(thickness() / 2f, dp(CORNER_DP), now));
        surface.shadow(canvas, shape, corner, now, 24);
        paint.setColor(PillView.withAlpha(Color.BLACK, alpha));
        canvas.drawRoundRect(shape, corner, corner, paint);
        matrix.setScale(1f, Math.max(1f, shape.height()));
        matrix.postTranslate(0f, shape.top);
        tint.getShader().setLocalMatrix(matrix);
        tint.setAlpha(Math.round(255 * now * alpha));
        canvas.drawRoundRect(shape, corner, corner, tint);

        // El contenido llega cuando ya hay sitio.
        float shown = isOpen ? clamp((now - 0.3f) / 0.7f) : clamp((now - 0.45f) / 0.55f);
        body.setAlpha(shown);
        if (shown > 0f) {
            int save = clipTo(canvas, shape, corner);
            blurred(canvas, misted, shape, dp(MIST_DP) * mist.get(), inside -> {
                inside.save();
                float scale = shape.width() / Math.max(1f, opened.width()) * (0.94f + 0.06f * shown);
                inside.translate(shape.centerX(), shape.top);
                inside.scale(scale, scale);
                inside.translate(-opened.centerX(), -opened.top);
                drawInCard(inside, shown);
                super.dispatchDraw(inside);
                inside.restore();
            });
            canvas.restoreToCount(save);
        }
        surface.edge(canvas, shape, corner, now * alpha);
    }

    private int clipTo(Canvas canvas, RectF shape, float corner) {
        clip.rewind();
        clip.addRoundRect(shape, corner, corner, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        return save;
    }

    /** Dibuja lo que sea desenfocado; sin tarjeta gráfica, tal cual. */
    private static void blurred(Canvas canvas, RenderNode node, RectF where, float radius,
            Consumer<Canvas> what) {
        if (radius < 1f || !canvas.isHardwareAccelerated()) {
            what.accept(canvas);
            return;
        }
        int left = (int) Math.floor(where.left);
        int top = (int) Math.floor(where.top);
        node.setPosition(left, top, (int) Math.ceil(where.right), (int) Math.ceil(where.bottom));
        node.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
        Canvas inside = node.beginRecording();
        try {
            inside.translate(-left, -top);
            what.accept(inside);
        } finally {
            node.endRecording();
        }
        canvas.drawRenderNode(node);
    }

    /** La segunda sale de dentro de la isla y se queda en un círculo a su derecha. */
    private void drawSecond(Canvas canvas) {
        float now = apart.get();
        float alpha = clamp(1f - 4f * open.get()) * clamp(2f * grown.get());
        if (second == null || now <= 0f || alpha <= 0f) return;
        float radius = thickness() / 2f;
        float rest = hole.width() / 2f + side.get() + dp(GAP_DP) + radius;
        float x = hole.centerX() + rest * now;
        float y = hole.centerY();
        other.set(x - radius, y - radius, x + radius, y + radius);
        paint.setColor(PillView.withAlpha(Color.BLACK, alpha));
        canvas.drawOval(other, paint);
        drawNeck(canvas, compact.right - radius, x, y, radius, alpha);
        glyph.set(other);
        glyph.inset(dp(INSET_DP), dp(INSET_DP));
        // Lo que lleva se ve cuando ya asoma.
        float shown = clamp((x + radius - compact.right - 0.7f * radius) / (1.1f * radius));
        drawLeft(canvas, second, glyph.width() / 2f, shown * alpha);
    }

    /** Mientras se separan las une un hilo, como dos gotas. */
    private void drawNeck(Canvas canvas, float from, float to, float y, float radius, float alpha) {
        float gap = to - from - 2f * radius;
        float limit = NECK_DP * density();
        if (gap <= -0.35f * radius || gap >= limit) return;
        float torn = clamp(gap / limit);
        torn = torn * torn * (3f - 2f * torn);
        double angle = lerp(1f, 0.28f, torn);
        float sin = (float) Math.sin(angle);
        float cos = (float) Math.cos(angle);
        float left = from + radius * cos;
        float right = to - radius * cos;
        // Sale de cada círculo siguiendo su borde, y se estrecha en medio.
        float reach = 0.5f * (right - left) * lerp(0.6f, 0.94f, torn) / Math.max(0.15f, sin);
        float waist = Math.max(0f, radius * sin - reach * cos);
        neck.rewind();
        neck.moveTo(left, y - radius * sin);
        neck.cubicTo(left + reach * sin, y - waist, right - reach * sin, y - waist,
                right, y - radius * sin);
        neck.lineTo(right, y + radius * sin);
        neck.cubicTo(right - reach * sin, y + waist, left + reach * sin, y + waist,
                left, y + radius * sin);
        neck.close();
        paint.setColor(PillView.withAlpha(Color.BLACK, alpha * (1f - torn * torn)));
        canvas.drawPath(neck, paint);
    }

    private void drawBrackets(Canvas canvas) {
        float alpha = clamp(4f * grown.get()) * clamp(1f - 3.5f * open.get());
        if (alpha <= 0f) return;
        float out = Math.max(0f, flare.get());
        float stroke = pen.getStrokeWidth();
        float bend = BRACKET_DP * density() - stroke + 0.2f * out;
        float half = Math.max(8f * density(), 0.26f * thickness()) - stroke / 2f;
        float away = dp(BRACKET_GAP_DP) + out + stroke / 2f;
        float right = Math.max(compact.right,
                second == null || apart.get() <= 0f ? 0f : other.right);
        pen.setColor(PillView.withAlpha(Color.BLACK, alpha));
        drawBracket(canvas, compact.left - away, -bend, half);
        drawBracket(canvas, right + away, bend, half);
    }

    private void drawBracket(Canvas canvas, float x, float bend, float half) {
        float y = hole.centerY();
        bracket.rewind();
        bracket.moveTo(x, y - half);
        // Una curva pasa a tres cuartos de sus puntos de control.
        bracket.cubicTo(x + bend / 0.75f, y - 0.55f * half, x + bend / 0.75f, y + 0.55f * half,
                x, y + half);
        canvas.drawPath(bracket, pen);
    }

    /** Lo que se ve en la isla, a los lados de la cámara. */
    private void drawInside(Canvas canvas, Happening item, float alpha) {
        if (alpha <= 0f) return;
        float size = compact.height() - 2f * dp(INSET_DP);
        float y = compact.centerY();
        float left = compact.left + dp(INSET_DP);
        glyph.set(left, y - size / 2f, left + size, y + size / 2f);
        drawLeft(canvas, item, size / 2f, alpha);
        String side = side(item);
        if (side != null) {
            drawSide(canvas, item, side, compact.right - dp(10), y, TIME_SP, alpha);
            return;
        }
        float right = compact.right - dp(INSET_DP);
        glyph.set(right - size, y - size / 2f, right, y + size / 2f);
        if (item.track() != null) drawBeat(canvas, item, alpha); else drawRing(canvas, item, alpha, 0f);
    }

    /** Lo que la tarjeta lleva dibujado a los lados del texto. */
    private void drawInCard(Canvas canvas, float alpha) {
        boolean music = card.track() != null;
        float size = dp(music ? ART_DP : ICON_DP);
        float left = opened.left + dp(PADDING_DP);
        float y = opened.top + dp(PADDING_DP) + dp(ROW_DP) / 2f;
        glyph.set(left, y - size / 2f, left + size, y + size / 2f);
        canvas.save();
        if (music && flip.get() != 0f) turn(canvas, flip.get());
        drawLeft(canvas, card, music ? dp(ART_CORNER_DP) : size / 2f, alpha);
        canvas.restore();
        float right = opened.right - dp(PADDING_DP);
        String side = side(card);
        if (side != null) {
            drawSide(canvas, card, side, right, y, TIME_OPEN_SP, alpha);
            return;
        }
        float width = dp(music ? 28 : ICON_DP);
        glyph.set(right - width, y - width / 2f, right, y + width / 2f);
        if (music) drawBeat(canvas, card, alpha); else drawRing(canvas, card, alpha, 1f);
    }

    /** Gira lo que se dibuje en {@link #glyph} como una moneda. */
    private void turn(Canvas canvas, float degrees) {
        camera.save();
        camera.setLocation(0f, 0f, -8f * density());
        camera.rotateY(degrees);
        camera.getMatrix(matrix);
        camera.restore();
        matrix.preTranslate(-glyph.centerX(), -glyph.centerY());
        matrix.postTranslate(glyph.centerX(), glyph.centerY());
        canvas.concat(matrix);
    }

    private void drawSide(Canvas canvas, Happening item, String side, float right, float y, int size,
            float alpha) {
        words.setTextSize(sp(size));
        words.setColor(PillView.withAlpha(item.kind().color, alpha));
        canvas.drawText(side, right, y - (words.ascent() + words.descent()) / 2f, words);
    }

    private void drawBeat(Canvas canvas, Happening item, float alpha) {
        paint.setColor(PillView.withAlpha(Tone.lighten(color(item), 0.45f), alpha));
        canvas.save();
        canvas.translate(glyph.left, glyph.top);
        equalizer.draw(canvas, glyph.width(), paint, item.track().playing() && wanted());
        canvas.restore();
    }

    private void drawRing(Canvas canvas, Happening item, float alpha, float now) {
        float stroke = lerp(dp(3), dp(4), now);
        glyph.inset(stroke, stroke);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(PillView.withAlpha(item.kind().color, 0.28f * alpha));
        canvas.drawOval(glyph, paint);
        paint.setColor(PillView.withAlpha(item.kind().color, alpha));
        canvas.drawArc(glyph, -90f, 360f * clamp(item.progress()), false, paint);
        paint.setStyle(Paint.Style.FILL);
        if (now <= 0f) return;
        words.setTextSize(sp(13));
        words.setColor(PillView.withAlpha(Color.WHITE, alpha));
        String number = String.valueOf(Math.round(100 * item.progress()));
        canvas.drawText(number, glyph.centerX() + words.measureText(number) / 2f,
                glyph.centerY() - (words.ascent() + words.descent()) / 2f, words);
    }

    /** El punto de grabar late: se apaga y se enciende. */
    private float throb() {
        if (!wanted()) return 1f;
        float phase = SystemClock.uptimeMillis() % (2 * THROB_MS) / (float) THROB_MS;
        removeCallbacks(throb);
        postDelayed(throb, BEAT_MS);
        return SMOOTH.getInterpolation(phase < 1f ? phase : 2f - phase);
    }

    /** Lo que lo identifica: la carátula, el icono de la app o su silueta. */
    private void drawLeft(Canvas canvas, Happening item, float corner, float alpha) {
        if (alpha <= 0f) return;
        int color = item.kind().color;
        float size = glyph.width();
        canvas.save();
        canvas.translate(glyph.left, glyph.top);
        switch (item.kind()) {
            case MUSIC -> {
                paint.setColor(PillView.withAlpha(Color.WHITE, 0.12f * alpha * (1f - artwork.filled())));
                canvas.drawRoundRect(0f, 0f, size, size, corner, corner, paint);
                paint.setColor(PillView.withAlpha(Color.WHITE, alpha));
                artwork.draw(canvas, size, corner, 0.62f * size, paint);
            }
            case CHARGING -> {
                paint.setColor(PillView.withAlpha(color, alpha));
                canvas.scale(size / 24f, size / 24f);
                canvas.drawPath(bolt, paint);
            }
            case RECORDING -> {
                paint.setColor(PillView.withAlpha(color, 0.25f * alpha));
                canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
                float throb = throb();
                paint.setColor(PillView.withAlpha(color, lerp(0.35f, 1f, throb) * alpha));
                canvas.drawCircle(size / 2f, size / 2f, size / 4f * lerp(0.94f, 1f, throb), paint);
            }
            case PROGRESS -> drawIcon(canvas, item, 0f, size, alpha);
            default -> {
                paint.setColor(PillView.withAlpha(color, 0.25f * alpha));
                canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
                if (item.icon() != null) {
                    item.icon().setColorFilter(
                            new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                }
                drawIcon(canvas, item, 0.2f * size, size, alpha);
            }
        }
        canvas.restore();
    }

    private static void drawIcon(Canvas canvas, Happening item, float inset, float size,
            float alpha) {
        if (item.icon() == null) return;
        item.icon().setBounds(Math.round(inset), Math.round(inset), Math.round(size - inset),
                Math.round(size - inset));
        item.icon().setAlpha(Math.round(255 * alpha));
        item.icon().draw(canvas);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (!isOpen) return true;
        finger.track(event);
        if (event.getActionMasked() != MotionEvent.ACTION_MOVE || line.isDragging()) return false;
        boolean up = -finger.down() > slop() && -finger.down() > Math.abs(finger.right());
        if (up) grab();
        return up;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_OUTSIDE) {
            setOpen(false);
            return false;
        }
        finger.track(event);
        if (!finger.isDown()) return false;
        switch (action) {
            case MotionEvent.ACTION_DOWN -> begin(event);
            case MotionEvent.ACTION_MOVE -> move(event);
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> end(event);
            default -> { }
        }
        return true;
    }

    private int slop() {
        return ViewConfiguration.get(getContext()).getScaledTouchSlop();
    }

    private void begin(MotionEvent event) {
        pulling = dragging = false;
        if (!isOpen && !isOnIsland(event)) return;
        touched = !isOpen && second != null && event.getX() > hole.centerX() + hole.width() / 2f
                + sideOf(main) + dp(GAP_DP) / 2f ? second : main;
        postDelayed(hold, ViewConfiguration.getLongPressTimeout());
        if (isOpen) return;
        began = MotionEvent.obtain(event);
        press.springTo(1f, PRESS_MS);
    }

    private boolean isOnIsland(MotionEvent event) {
        return wanted() && event.getY() < hole.centerY() + thickness();
    }

    private void move(MotionEvent event) {
        if (pulling) {
            listener.onPull(event);
        } else if (dragging) {
            float height = Math.max(1f, opened.height() - compact.height());
            // Hacia abajo se resiste.
            float down = finger.down() / height;
            float at = down > 0f ? 1f + 0.06f * Math.min(1f, down) : Math.max(0f, 1f + down);
            open.set(at);
            drop.set(at);
            pulse.at(open.get() > STAYS);
        } else if (touched != null
                && Math.hypot(finger.right(), finger.down()) > slop()) {
            boolean down = finger.down() > Math.abs(finger.right());
            letGo();
            if (isOpen) {
                if (!down) grab();
            } else if (down && began != null) {
                pulling = true;
                listener.onPull(began);
                listener.onPull(event);
            }
        }
    }

    private void grab() {
        dragging = true;
        touched = null;
        finger.restart();
        removeCallbacks(bloom);
        open.stop();
        drop.stop();
        pulse.start(true);
    }

    private void end(MotionEvent event) {
        boolean up = event.getActionMasked() == MotionEvent.ACTION_UP;
        if (pulling) {
            listener.onPull(event);
        } else if (dragging) {
            float speed = up ? finger.speedDown() : 0f;
            boolean closes = Math.abs(speed) > dp(FLING_DP) ? speed < 0f : open.get() <= STAYS;
            float perSecond = speed / Math.max(1f, opened.height() - compact.height());
            if (closes) {
                isOpen = false;
                chosen = null;
                open.springTo(0f, perSecond, LET_GO_MS);
                drop.springTo(0f, perSecond, LET_GO_MS);
                arrange(true);
            } else {
                open.springTo(1f, perSecond, LET_GO_MS);
                drop.springTo(1f, perSecond, LET_GO_MS);
            }
        } else if (up && touched != null) {
            Happening what = touched;
            if (isOpen) go(what); else expand(what);
        }
        letGo();
        if (began != null) began.recycle();
        began = null;
        pulling = dragging = false;
        finger.lift();
    }

    /** Ya no es un toque. */
    private void letGo() {
        removeCallbacks(hold);
        press.throwTo(0f, 0f, 2 * PRESS_MS);
        touched = null;
    }

    /** Mantener pulsada va directo a la app, sin pasar por la tarjeta. */
    private void hold() {
        Happening what = touched;
        letGo();
        if (what == null || !wanted()) return;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        go(what);
    }

    private void go(Happening what) {
        setOpen(false);
        listener.onOpen(what);
    }

    private void expand(Happening what) {
        if (!wanted()) return;
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        if (!what.isSameAs(main)) {
            chosen = what.key();
            arrange(true);
        }
        setOpen(true);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (main == null || !wanted()) return true;
        if (isOpen) go(main); else expand(main);
        return true;
    }

    @Override
    public boolean performLongClick() {
        if (main != null && wanted()) go(main);
        return true;
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private float sp(int value) {
        return android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                value, getResources().getDisplayMetrics());
    }
}
