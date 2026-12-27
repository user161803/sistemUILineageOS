package dev.sysuitweaks.pill;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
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
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import dev.sysuitweaks.AppRule;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Isla alrededor de la cámara: en reposo es el propio agujero, y cuando pasa algo se ensancha para
 * contarlo. Al tocarla se mete en la cámara y de ella cae una tarjeta, que se abre debajo; las
 * notificaciones y las llamadas caen solas. Deslizándola a los lados se cambia lo que cuenta. Ocupa todo el ancho de su ventana, pero solo atiende al dedo
 * donde se ve.
 *
 * <p>Los tiempos y los rebotes son los de Droidbubble con su velocidad de serie.
 */
@SuppressLint("ViewConstructor")
public final class IslandView extends FrameLayout {
    public interface Listener {
        void onOpen(Happening what);

        void onDeed(Happening what, Happening.Deed deed);

        default void onReply(Happening what, Happening.Deed deed, String text) {}

        /** El teclado solo sale si la ventana puede tener el foco. */
        default void onWriting(boolean writing) {}

        /** @param level 0..1, la intensidad de la linterna */
        default void onLevel(float level) {}

        /** El usuario ha quitado de en medio la notificación que había caído. */
        default void onDismiss(Happening what) {}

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

    /** Lo que hace al tocarla o mantenerla pulsada. Si con lo que enseña no se puede, la tarjeta. */
    public enum Gesture { CARD, APP, PLAY_PAUSE, NOTHING }

    /** Lo que hace al deslizarla a los lados. */
    public enum Swipe {
        SWITCH,
        /** Si lo que enseña no es música, cambia de actividad. */
        SONG,
        NOTHING
    }

    /** Qué se queda con la isla si hay varias cosas; las llamadas van siempre delante. */
    public enum First { AUTO, MUSIC, NEWEST }

    /** De dónde sale el color de la tarjeta y del borde. */
    public enum Tint { CONTENT, ACCENT, BLACK }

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
    /** Al deslizarla, la segunda se mete, cambia lo de dentro y vuelve a separarse. */
    private static final int MERGE_MS = 200;
    private static final int TRADE_WAIT_MS = 214;
    private static final int TRADE_MS = 200;
    private static final int TRADE_DP = 14;
    /** Lo más que sigue al dedo, y lo que hay que deslizar para que cambie. */
    private static final int TUG_DP = 14;
    private static final int SWIPE_DP = 20;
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
    /** Lo que sobresale de serie de la cámara por arriba y por abajo. */
    private static final int RIM_DP = 3;
    private static final float OUTLINE_DP = 1.5f;
    /** Lo claro que tiene que ser el borde para verse sobre negro. */
    private static final float OUTLINE_LUMINANCE = 0.25f;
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
    private static final int NOTE_LINES = 3;
    private static final int DEED_DP = 42;
    /** El meneo del icono al avisar de un cambio, en grados. */
    private static final float SHAKE_PER_SECOND = 420f;
    private static final int SHAKE_MS = 260;
    private static final float SHAKE_BOUNCE = 0.16f;
    private static final float TINT_LUMINANCE = 0.035f;
    /** Lo más que crece la letra junto a la cámara: ahí el sitio es el que es. */
    private static final float LARGEST = 1.3f;
    /** Lo que se deja siempre a cada lado para el reloj y los iconos del sistema. */
    private static final int BAR_DP = 56;
    /** Acción de TalkBack propia, con un número que Android no usa. */
    private static final int ACTION_SWITCH = 0x7e000001;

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
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF inner = new RectF();
    private final Camera camera = new Camera();
    private final RenderNode hazed = new RenderNode("island");
    private final RenderNode misted = new RenderNode("tarjeta");
    private final Finger finger = new Finger();
    private final Pulse pulse = new Pulse(this);
    private final Artwork artwork = new Artwork(this, this::recolor);
    private final Equalizer equalizer = new Equalizer(this, BEAT_MS);
    private final FaceScan scan = new FaceScan(this, this::changed);

    private final Handle handle;
    private final LinearLayout body;
    private final LinearLayout names;
    private final TextView title;
    private final TextView text;
    private final LinearLayout seek;
    private final SeekLine line;
    private final LinearLayout buttons;
    private final RoundButton play;
    private final LevelBar level;
    private final LinearLayout deeds;
    private final LinearLayout reply;
    private final EditText field;
    private final TextView sender;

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
    /** La que el usuario ha puesto delante deslizando, hasta que llegue algo más importante. */
    private Happening preferred;
    /** La que va a ponerse delante en cuanto la segunda se haya metido, o null. */
    private Happening upcoming;
    private boolean trading;
    /** Hacia dónde se va lo que había: 1 a la izquierda, -1 a la derecha, 0 se funde en el sitio. */
    private int way;
    /** La última que ha caído sola: si el usuario la recoge, no vuelve a caer. */
    private String fallen;
    /** El botón de responder que se ha pulsado, mientras se escribe. */
    private Happening.Deed writing;
    private boolean keyboard;
    private boolean touching;
    /** TalkBack está leyendo algo de aquí. */
    private boolean explored;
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
    /** Lo que tira de ella el dedo hacia un lado, en px. */
    private final Glide tug = new Glide(this::changed, 1f);
    /** Lo desenfocado que está lo de dentro de la isla y de la tarjeta. */
    private final Glide haze = Glide.fraction(this::changed);
    private final Glide mist = Glide.fraction(this::changed);
    /** Los grados que lleva girados la carátula. */
    private final Glide flip = new Glide(this::flipped, 1f);
    /** Lo ladeado que está el icono de un aviso, en grados. */
    private final Glide shake = new Glide(this::changed, 0.1f);
    private final Glide[] all = {
            grown, drop, open, apart, swap, side, recoil, flare, tug, haze, mist, flip, shake};
    private boolean both;
    /** Lo que ocupaba la isla en la barra de estado antes de la notificación. */
    private int claimed;
    private boolean brackets;
    /** Lo que sobresale de la cámara, en px. */
    private int rim;
    private boolean outlined;
    private Tint tinted = Tint.CONTENT;
    private Map<String, AppRule> rules = Map.of();
    /** 0..1, lo redondeadas que van la tarjeta y lo de dentro. La isla lo va siempre, como la cámara. */
    private float roundness = 1f;
    private boolean fast;
    private Motion motion = Motion.NATURAL;
    private int slowdown = 1;
    /** Por cuánto se multiplican todos los tiempos. */
    private float pace = 1f;

    private final Runnable tick = this::tick;
    private final Runnable throb = this::invalidate;
    private final Runnable bloom =
            () -> open.bounceTo(1f, OPEN_MS * pace, motion.damping(OPEN_BOUNCE));
    private final Runnable shoot = () -> flare.kick(
            FLARE_DP_PER_SECOND * density() / pace, FLARE_MS * pace, motion.damping(FLARE_BOUNCE));
    private final Runnable lean = () -> recoil.easeTo(-RECOIL_DP * density(), RECOIL_MS * pace, SMOOTH);
    private final Runnable split = this::split;
    private final Runnable hold = this::hold;
    private final Runnable trade = this::trade;
    private final Runnable traded = this::traded;
    private Happening touched;
    private MotionEvent began;
    private boolean pulling;
    private boolean dragging;
    private boolean swiping;

    public IslandView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setVisibility(GONE);
        // Ocupa mucho más de lo que se ve: TalkBack usa el mando y lo de dentro de la tarjeta.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        handle = new Handle(context);
        // Al volver de escribir se queda con el foco, y Android oscurecería toda su ventana.
        setDefaultFocusHighlightEnabled(false);
        words.setTextAlign(Paint.Align.RIGHT);
        words.setFontFeatureSettings("tnum");
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeWidth(BRACKET_STROKE_DP * density());
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(OUTLINE_DP * density());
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
        // Lo mismo que dice el mando.
        names.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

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
        level = new LevelBar(context, listener::onLevel);
        deeds = new LinearLayout(context);

        field = new EditText(context);
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        field.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setOnEditorActionListener((v, action, event) -> {
            sendReply();
            return true;
        });
        field.setPadding(dp(16), 0, dp(16), 0);
        sender = new DeedButton(context);
        sender.setText("Send");
        sender.setGravity(Gravity.CENTER);
        sender.setPadding(dp(16), 0, dp(16), 0);
        sender.setOnClickListener(v -> sendReply());
        reply = new LinearLayout(context);
        reply.setBaselineAligned(false); // Son de letra distinta: bailarían.
        reply.addView(field, new LinearLayout.LayoutParams(0, dp(DEED_DP), 1f));
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(DEED_DP));
        sendParams.leftMargin = dp(8);
        reply.addView(sender, sendParams);
        reply.setPadding(0, dp(12), 0, dp(4));
        reply.setVisibility(GONE);

        body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(names);
        body.addView(seek);
        body.addView(buttons);
        body.addView(level, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)));
        LinearLayout.LayoutParams deedsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        // Los botones llevan su propio aire: que el primero y el último lleguen al borde.
        deedsParams.leftMargin = deedsParams.rightMargin = -dp(4);
        body.addView(deeds, deedsParams);
        body.addView(reply);
        body.setPadding(dp(PADDING_DP), dp(PADDING_DP), dp(PADDING_DP), dp(12));
        body.setAlpha(0f);
        body.setVisibility(INVISIBLE);
        LayoutParams params = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.leftMargin = params.rightMargin = dp(MARGIN_DP);
        addView(body, params);
        addView(handle, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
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
        rim = dp(Prefs.ISLAND_SIZE.get(settings));
        outlined = Prefs.ISLAND_OUTLINE.get(settings);
        tinted = Prefs.ISLAND_TINT.get(settings);
        roundness = Prefs.PILL_CORNERS.percent(settings);
        motion = Prefs.MOTION.get(settings);
        rules = AppRule.all(settings);
        setSlowdown(slowdown);
        surface.setSettings(settings);
        setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        line.setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        words.setTypeface(Type.of(this, settings, 600));
        style(title, 17, 700, 1f);
        style(text, 14, 500, PlayerCard.SOFT);
        style(field, 15, 500, 1f);
        field.setHintTextColor(PillView.withAlpha(Color.WHITE, 0.5f));
        style(sender, 14, 600, 1f);
        field.setBackground(round(PillView.withAlpha(Color.WHITE, 0.14f)));
        sender.setBackground(ripple(round(Happening.Kind.RINGING.color)));
        deeds.setTag(null); // Se rehacen: cambian la letra y las esquinas.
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
        pace = slowdown * motion.pace();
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
        int kept = find(items, preferred);
        for (Happening item : items.subList(0, kept < 0 ? items.size() : kept)) {
            if (!item.kind().isBrief() && find(this.items, item) < 0) preferred = null;
        }
        this.items = List.copyOf(items);
        boolean still = false;
        for (Happening item : items) still |= item.key().equals(fallen);
        if (!still) fallen = null;
        arrange(true);
    }

    /** Si el usuario la tiene entre manos: no es momento de quitársela. */
    public boolean isBusy() {
        return touching || writing != null || explored;
    }

    public boolean isWriting() {
        return writing != null;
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

    private static int find(List<Happening> items, Happening wanted) {
        for (int i = 0; i < items.size(); i++) if (items.get(i).isSameAs(wanted)) return i;
        return -1;
    }

    /** Las que se quedan: entre ellas se cambia deslizando. */
    private List<Happening> lasting() {
        List<Happening> lasting = new ArrayList<>();
        for (Happening item : items) if (!item.kind().isBrief()) lasting.add(item);
        return lasting;
    }

    /** Decide qué se ve y pone en marcha lo que tenga que moverse. */
    private void arrange(boolean moves) {
        boolean wanted = wanted();
        Happening next = main;
        Happening rest = null;
        boolean falls = false;
        if (wanted) {
            next = items.get(0);
            falls = next.kind().pops() && !next.key().equals(fallen);
            if (falls) {
                fallen = next.key();
                chosen = fallen;
            }
            List<Happening> lasting = lasting();
            int home = Math.max(0, find(lasting, preferred));
            // Lo pasajero se ve aunque haya otra elegida.
            for (int i = items.size() - 1; i >= 0 && preferred != null; i--) {
                if (items.get(i).kind().isBrief()) next = items.get(i);
            }
            if (!next.kind().isBrief()) next = lasting.get(home);
            for (Happening item : items) if (item.key().equals(chosen)) next = item;
            int at = find(lasting, next);
            // La segunda es la que saldría al deslizar hacia la izquierda.
            if (at < 0 && !lasting.isEmpty()) rest = lasting.get(home);
            else if (lasting.size() > 1) rest = lasting.get((at + 1) % lasting.size());
        }
        if (next == null) return;
        if (wanted) setVisibility(VISIBLE);
        boolean other = !next.isSameAs(main);
        if (other && main != null && isShown() && isOut()) {
            leaving = main;
            swap.set(0f);
            swap.springTo(1f, (way == 0 ? SWAP_MS : TRADE_MS) * pace);
        } else if (other) {
            leaving = null;
            swap.set(1f);
        }
        if (other || !wanted) setOpenQuietly(false);
        if (wanted && next.kind() == Happening.Kind.NOTICE
                && (other || !next.text().equals(main.text()))) {
            shake.set(0f);
            shake.kick(SHAKE_PER_SECOND / pace, SHAKE_MS * pace, motion.damping(SHAKE_BOUNCE));
        }
        if (wanted && next.kind() == Happening.Kind.FACE) {
            scan.show(next.look(), other || !isOut(), pace);
        }
        if (isOpen && isShown() && isOtherSong(main, next)) {
            flip.set(0f);
            flip.easeTo(TURNS + TOO_FAR, FLIP_MS * pace, FLIPPING);
        }
        main = next;
        if (falls) {
            // Si había otra abierta, se cambia a la vista: que llegue desenfocada.
            mist.set(1f);
            setOpenQuietly(true);
        }
        // Mientras se cierra sigue enseñando lo suyo.
        if (isOpen || !isCardOut() || card == null || card.isSameAs(next)) card = next;
        Happening beside = rest != null ? rest : second;
        if (next.track() != null) artwork.set(next.track().art(), !isShown() || other);
        else if (beside != null && beside.track() != null) {
            artwork.set(beside.track().art(), !isShown());
        }
        recolor();
        fill();

        float wide = sideOf(next);
        if (moves && isShown() && isOut()) {
            side.bounceTo(wide, SPLIT_MS * pace, motion.damping(SPLIT_BOUNCE));
        } else {
            side.set(wide);
        }
        // Abierta, la isla y la segunda se quedan dentro de la cámara. Una notificación solo es tarjeta.
        grow(wanted && !isOpen && next.kind() != Happening.Kind.NOTE ? 1f : 0f, moves);
        // Justo antes de separarla: hasta entonces, cualquier cosa que se mueva la da por recogida.
        if (rest != null) second = rest;
        part(rest != null && !isOpen && !trading, moves);
        claim(wanted, rest != null && !isOpen);
        handle.show(wanted, next);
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
            after(FLARE_WAIT_MS, shoot);
        } else {
            flare.set(0f);
        }
        if (isOpen) grown.bounceTo(target, TUCK_MS * pace, motion.damping(TUCK_BOUNCE));
        else grown.bounceTo(target, SPLIT_MS * pace, motion.damping(SPLIT_BOUNCE));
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
            after(RECOIL_WAIT_MS, lean);
            after(RECOIL_WAIT_MS + RECOIL_MS, split);
        } else if (trading) {
            apart.easeTo(0f, MERGE_MS * pace, SMOOTH);
            recoil.easeTo(0f, MERGE_MS * pace, SMOOTH);
        } else {
            apart.springTo(0f, TUCK_MS * pace);
            recoil.springTo(0f, TUCK_MS * pace);
        }
    }

    /** Espera su turno al paso que vayan las animaciones; si están quitadas, no espera. */
    private void after(int millis, Runnable what) {
        removeCallbacks(what);
        long wait = (long) (millis * pace * ValueAnimator.getDurationScale());
        if (wait > 0) postDelayed(what, wait); else what.run();
    }

    /** @param step 1 para poner delante la siguiente, -1 para la anterior */
    private void cycle(int step) {
        Happening next = next(step);
        if (trading || next == null) return;
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        upcoming = next;
        trading = true;
        way = step;
        part(false, true);
        after(TRADE_WAIT_MS, trade);
    }

    /** @return la que se pondría delante, o null si no hay otra */
    private Happening next(int step) {
        List<Happening> lasting = lasting();
        int at = find(lasting, main);
        return at < 0 || lasting.size() < 2 ? null
                : lasting.get(Math.floorMod(at + step, lasting.size()));
    }

    /** Con la segunda ya dentro, nadie ve que cambia. */
    private void trade() {
        preferred = upcoming;
        upcoming = null;
        arrange(true);
        after(TRADE_MS, traded);
    }

    private void traded() {
        trading = false;
        way = 0;
        arrange(true);
    }

    private void split() {
        apart.bounceTo(1f, SPLIT_MS * pace, motion.damping(SPLIT_BOUNCE));
        recoil.bounceTo(0f, UNRECOIL_MS * pace, motion.damping(UNRECOIL_BOUNCE));
    }

    private static boolean isOtherSong(Happening before, Happening now) {
        return before != null && before.isSameAs(now) && before.track() != null && now.track() != null
                && !(before.track().title() + before.track().artist())
                        .equals(now.track().title() + now.track().artist());
    }

    /** Tras pasarse de las dos vueltas, vuelve atrás; y dos vueltas son ninguna. */
    private void flipped() {
        if (!flip.isMoving() && flip.get() > TURNS) {
            flip.bounceTo(TURNS, UNFLIP_MS * pace, motion.damping(FLIP_BOUNCE));
        } else if (!flip.isMoving() && flip.get() == TURNS) {
            flip.set(0f);
        }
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
        stopWriting();
        removeCallbacks(bloom);
        if (opens) {
            chosen = main.key();
            card = main;
            recolor();
            fill();
            body.setVisibility(VISIBLE);
            title.setSelected(ValueAnimator.areAnimatorsEnabled());
            drop.bounceTo(1f, OPEN_MS * pace, motion.damping(OPEN_BOUNCE));
            after(BLOOM_MS, bloom);
        } else {
            chosen = null;
            open.easeTo(0f, CLOSE_MS * pace, CLOSING);
            drop.easeTo(0f, RISE_MS * pace, CLOSING);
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
            // La notificación se va enseguida: que el reloj no se mueva dos veces.
            if (main.kind() != Happening.Kind.NOTE) claimed = Math.round(2f * (half + extra + sides));
            width = claimed;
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
        claimed = width;
        handle.place();
        listener.onSpace(region, width);
        rest();
    }

    private float thickness() {
        // Más de lo que hay hasta el borde de la pantalla se cortaría.
        return hole.height() + 2 * Math.min(rim, Math.max(dp(RIM_DP), hole.top));
    }

    /** No depende de su alto: la tarjeta va siempre debajo de la cámara. */
    private float openTop() {
        return hole.top - dp(RIM_DP) + dp(DROP_DP);
    }

    private float openBottom() {
        return openTop() + body.getMeasuredHeight();
    }

    private float sideOf(Happening item) {
        float room = thickness();
        String words = side(item);
        if (words == null) return room;
        float most = (getWidth() - hole.width()) / 2f - dp(BAR_DP);
        float wide = Math.max(room, measure(words, TIME_SP) + dp(20));
        return getWidth() == 0 ? wide : Math.min(wide, Math.max(room, most));
    }

    /** Con ceros, para que no cambie de ancho con cada cifra. */
    private float measure(String side, int size) {
        words.setTextSize(Type.fit(this, size, LARGEST * size * density()));
        return words.measureText(side.replaceAll("[0-9]", "0"));
    }

    /** @return lo que se escribe a la derecha, o null si va un dibujo */
    private static String side(Happening item) {
        if (item.clock() != null) return item.clock().text();
        if (item.kind() == Happening.Kind.NOTICE) return item.text();
        return item.kind() == Happening.Kind.CHARGING ? percent(item) : null;
    }

    private static String percent(Happening item) {
        return Math.round(100 * item.progress()) + "%";
    }

    private static String describe(Happening item) {
        String side = side(item);
        StringBuilder words = new StringBuilder(item.title());
        if (!item.text().isEmpty()) words.append(", ").append(item.text());
        if (side != null && !side.equals(item.text())) words.append(", ").append(side);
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
        boolean alone = !music && (card.kind() == Happening.Kind.NOTICE
                || side(card) == null && card.progress() < 0f);
        String side = side(card);
        int beside = music ? dp(40) : side == null ? dp(88)
                : Math.max(dp(88), Math.round(measure(side, TIME_OPEN_SP)) + dp(12));
        names.setPadding(dp(music ? ART_DP : ICON_DP) + dp(12), 0, alone ? 0 : beside, 0);
        spread(card.kind() == Happening.Kind.NOTE);
        names.setMinimumHeight(dp(ROW_DP));
        seek.setVisibility(music && track.duration() > 0 ? VISIBLE : GONE);
        buttons.setVisibility(music ? VISIBLE : GONE);
        if (music) {
            line.setTrack(track);
            play.setPlaying(track.playing());
        }
        boolean levels = card.kind() == Happening.Kind.TORCH && card.progress() >= 0f;
        level.setVisibility(levels ? VISIBLE : GONE);
        if (levels) {
            level.setColor(color(card));
            level.setLevel(card.progress());
        }
        if (card.deeds().equals(deeds.getTag())) return;
        deeds.setTag(card.deeds());
        deeds.removeAllViews();
        for (Happening.Deed deed : card.deeds()) deeds.addView(button(deed));
        deeds.setVisibility(card.deeds().isEmpty() || writing != null ? GONE : VISIBLE);
        deeds.setPadding(0, dp(12), 0, dp(4));
    }

    /** Lo que dice una notificación se lee entero, no pasando de lado. */
    private void spread(boolean lines) {
        if (lines == (text.getMaxLines() == NOTE_LINES)) return;
        text.setSingleLine(!lines);
        if (lines) text.setMaxLines(NOTE_LINES);
        text.setEllipsize(lines ? TextUtils.TruncateAt.END : TextUtils.TruncateAt.MARQUEE);
        text.setHorizontalFadingEdgeEnabled(!lines);
        text.setLineSpacing(lines ? dp(2) : 0f, 1f);
    }

    /** Volver a poner el mismo texto reiniciaría su desplazamiento. */
    private static void put(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    private View button(Happening.Deed deed) {
        TextView button = new DeedButton(getContext());
        button.setText(deed.label());
        button.setGravity(Gravity.CENTER);
        style(button, 14, 600, 1f);
        shrink(button);
        button.setBackground(ripple(round(deed.ends() ? Happening.Kind.RECORDING.color
                : deed.starts() ? Happening.Kind.RINGING.color
                : PillView.withAlpha(Color.WHITE, 0.16f))));
        button.setPadding(dp(10), 0, dp(10), 0);
        Happening owner = card;
        button.setOnClickListener(v -> {
            if (deed.reply() != null) write(deed); else listener.onDeed(owner, deed);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(DEED_DP), 1f);
        params.leftMargin = params.rightMargin = dp(4);
        button.setLayoutParams(params);
        return button;
    }

    /** Con la letra del sistema grande, antes de cortar lo que pone lo encoge, hasta su tamaño normal. */
    private void shrink(TextView button) {
        int least = Math.round(14 * density());
        int most = Math.round(Math.min(button.getTextSize(), LARGEST * least));
        if (most <= least) return;
        button.setAutoSizeTextTypeUniformWithConfiguration(
                least, most, 1, android.util.TypedValue.COMPLEX_UNIT_PX);
    }

    private GradientDrawable round(int color) {
        GradientDrawable back = new GradientDrawable();
        back.setCornerRadius(roundness * dp(DEED_DP) / 2f);
        back.setColor(color);
        return back;
    }

    private static RippleDrawable ripple(GradientDrawable back) {
        return new RippleDrawable(
                ColorStateList.valueOf(PillView.withAlpha(Color.WHITE, 0.25f)), back, null);
    }

    /** Cambia los botones por el hueco de escribir. */
    private void write(Happening.Deed deed) {
        if (!isOpen) return;
        writing = deed;
        keyboard = false;
        CharSequence hint = deed.reply()[0].getLabel();
        field.setHint(TextUtils.isEmpty(hint) ? deed.label() : hint);
        field.setText("");
        deeds.setVisibility(GONE);
        reply.setVisibility(VISIBLE);
        listener.onWriting(true);
        field.requestFocus();
        showKeyboard();
    }

    /** Hasta que la ventana no tiene el foco, no hace caso. */
    private void showKeyboard() {
        if (writing == null || !hasWindowFocus()) return;
        post(() -> {
            if (writing != null) keys().showSoftInput(field, 0);
        });
    }

    private InputMethodManager keys() {
        return getContext().getSystemService(InputMethodManager.class);
    }

    private void sendReply() {
        String words = field.getText().toString().trim();
        if (writing == null || words.isEmpty()) return;
        Happening.Deed deed = writing;
        Happening what = card;
        stopWriting();
        listener.onReply(what, deed, words);
    }

    private void stopWriting() {
        if (writing == null) return;
        writing = null;
        keys().hideSoftInputFromWindow(getWindowToken(), 0);
        field.clearFocus();
        reply.setVisibility(GONE);
        deeds.setVisibility(deeds.getChildCount() == 0 ? GONE : VISIBLE);
        listener.onWriting(false);
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) showKeyboard();
    }

    /** Al esconder el teclado, con atrás o como sea, se deja de escribir. */
    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        boolean shown = insets.isVisible(WindowInsets.Type.ime());
        if (keyboard && !shown) post(this::stopWriting);
        keyboard = shown;
        return super.onApplyWindowInsets(insets);
    }

    /** Se hunde de golpe al pulsarlo y rebota al soltarlo. */
    private static final class DeedButton extends TextView {
        private final Glide press = Glide.fraction(this::squeeze);

        DeedButton(Context context) {
            super(context);
            setMaxLines(1); // Con setSingleLine() no podría encogerse.
            setEllipsize(TextUtils.TruncateAt.END);
            setIncludeFontPadding(false);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            Spoken.button(info);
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

    /**
     * Lo que lee y toca TalkBack en lugar de la isla: está justo donde ella, o encima del título de la
     * tarjeta. Ni se dibuja ni atiende al dedo, que va por su cuenta.
     */
    private final class Handle extends View {
        Handle(Context context) {
            super(context);
            setFocusable(false);
            setVisibility(INVISIBLE);
        }

        void show(boolean wanted, Happening what) {
            if (!wanted) explored = false;
            setVisibility(wanted ? VISIBLE : INVISIBLE);
            // Un aviso se va enseguida: que lo diga sin tener que ir a buscarlo.
            setAccessibilityLiveRegion(what.kind() == Happening.Kind.NOTICE
                    ? ACCESSIBILITY_LIVE_REGION_POLITE : ACCESSIBILITY_LIVE_REGION_NONE);
            String words = describe(what);
            if (!words.contentEquals(String.valueOf(getContentDescription()))) {
                setContentDescription(words);
            }
        }

        void place() {
            if (main == null || hole.isEmpty()) return;
            if (isOpen) {
                place(dp(MARGIN_DP), openTop(), IslandView.this.getWidth() - dp(MARGIN_DP),
                        openTop() + body.getPaddingTop() + names.getMeasuredHeight());
                return;
            }
            float half = hole.width() / 2f + sideOf(main);
            place(hole.centerX() - half, hole.centerY() - thickness() / 2f,
                    hole.centerX() + half, hole.centerY() + thickness() / 2f);
        }

        /** También en sus medidas: si al recolocar la isla encogiera un instante, perdería el foco. */
        private void place(float left, float top, float right, float bottom) {
            LayoutParams params = (LayoutParams) getLayoutParams();
            params.leftMargin = Math.round(left);
            params.topMargin = Math.round(top);
            params.width = Math.max(0, Math.round(right) - params.leftMargin);
            params.height = Math.max(0, Math.round(bottom) - params.topMargin);
            measure(MeasureSpec.makeMeasureSpec(params.width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(params.height, MeasureSpec.EXACTLY));
            layout(params.leftMargin, params.topMargin, params.leftMargin + params.width,
                    params.topMargin + params.height);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (main == null || !wanted()) return;
            info.setContentDescription(describe(main)); // El reloj sigue corriendo.
            if (!main.kind().opens()) return;
            Spoken.button(info);
            info.setClickable(true);
            if (isOpen) {
                if (leads(main)) Spoken.says(info, AccessibilityNodeInfo.ACTION_CLICK, "Open the app");
                Spoken.says(info, AccessibilityNodeInfo.ACTION_COLLAPSE, "Close");
                Spoken.says(info, AccessibilityNodeInfo.ACTION_DISMISS, "Close");
                return;
            }
            Gesture tap = meant(Prefs.ISLAND_TAP, main);
            Gesture hold = meant(Prefs.ISLAND_HOLD, main);
            info.setClickable(tap != Gesture.NOTHING);
            if (tap != Gesture.NOTHING) {
                Spoken.says(info, AccessibilityNodeInfo.ACTION_CLICK, words(tap, main));
            }
            // Con lo que sea que hagan los gestos, siempre se puede abrir.
            Spoken.says(info, AccessibilityNodeInfo.ACTION_EXPAND, "Show more");
            if (hold != Gesture.NOTHING && hold != tap) {
                info.setLongClickable(true);
                Spoken.says(info, AccessibilityNodeInfo.ACTION_LONG_CLICK, words(hold, main));
            }
            Happening next = next(1);
            if (next != null) Spoken.says(info, ACTION_SWITCH, "Switch to " + next.title());
        }

        @Override
        public boolean performAccessibilityAction(int action, Bundle arguments) {
            if (main == null || !wanted()) return super.performAccessibilityAction(action, arguments);
            switch (action) {
                case AccessibilityNodeInfo.ACTION_CLICK -> {
                    if (isOpen) go(main); else act(Prefs.ISLAND_TAP, main);
                }
                case AccessibilityNodeInfo.ACTION_LONG_CLICK -> {
                    if (isOpen) go(main); else act(Prefs.ISLAND_HOLD, main);
                }
                case AccessibilityNodeInfo.ACTION_EXPAND -> expand(main);
                case AccessibilityNodeInfo.ACTION_COLLAPSE, AccessibilityNodeInfo.ACTION_DISMISS ->
                        putAway();
                case ACTION_SWITCH -> cycle(1);
                default -> {
                    return super.performAccessibilityAction(action, arguments);
                }
            }
            return true;
        }
    }

    /** Si detrás hay una app que abrir. */
    private static boolean leads(Happening what) {
        return what.kind() != Happening.Kind.NOTICE && what.kind() != Happening.Kind.CHARGING
                && what.kind() != Happening.Kind.TORCH;
    }

    private Gesture meant(Prefs.EnumPref<Gesture> gesture, Happening what) {
        Gesture chosen = gesture.get(settings);
        boolean can = switch (chosen) {
            case APP -> leads(what);
            case PLAY_PAUSE -> what.track() != null;
            case CARD, NOTHING -> true;
        };
        return can ? chosen : Gesture.CARD;
    }

    private static String words(Gesture gesture, Happening what) {
        return switch (gesture) {
            case CARD -> "Show more";
            case APP -> "Open the app";
            case PLAY_PAUSE -> what.track().playing() ? "Pause" : "Play";
            case NOTHING -> "";
        };
    }

    private void act(Prefs.EnumPref<Gesture> gesture, Happening what) {
        if (!wanted() || !what.kind().opens()) return;
        Gesture meant = meant(gesture, what);
        if (meant == Gesture.NOTHING) return;
        performHapticFeedback(gesture == Prefs.ISLAND_HOLD ? HapticFeedbackConstants.LONG_PRESS
                : HapticFeedbackConstants.CONTEXT_CLICK);
        switch (meant) {
            case CARD -> expand(what);
            case APP -> go(what);
            case PLAY_PAUSE -> listener.onAction(PillView.Action.PLAY_PAUSE);
            default -> { }
        }
    }

    /** Cierra la tarjeta; si era una notificación, se va del todo. */
    private void putAway() {
        if (!isOpen) return;
        Happening what = main;
        explored = false;
        setOpen(false);
        if (what.kind() == Happening.Kind.NOTE) listener.onDismiss(what);
    }

    /** Mientras TalkBack esté leyendo la tarjeta, no se le quita. */
    @Override
    public boolean onRequestSendAccessibilityEvent(View child, AccessibilityEvent event) {
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) explored = true;
        if (type == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED) explored = false;
        return super.onRequestSendAccessibilityEvent(child, event);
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

    /** @return el que ha elegido el usuario para su app, o 0. La música lleva el de su carátula. */
    private int chosen(Happening item) {
        return item.kind() == Happening.Kind.MUSIC ? 0
                : rules.getOrDefault(item.app(), AppRule.NONE).color();
    }

    private int color(Happening item) {
        if (item.kind() == Happening.Kind.MUSIC) return artwork.palette.main();
        if (item.kind() == Happening.Kind.FACE) return scan.color();
        return chosen(item) != 0 ? chosen(item) : item.color();
    }

    /** El que da color a su tarjeta y a su borde. */
    private int tintOf(Happening item) {
        if (chosen(item) != 0) return chosen(item);
        return switch (tinted) {
            case CONTENT -> color(item);
            case ACCENT -> getContext().getColor(android.R.color.system_accent1_300);
            case BLACK -> Color.BLACK;
        };
    }

    private int outlineOf(Happening item) {
        return tinted == Tint.BLACK && chosen(item) == 0 ? Color.GRAY
                : Tone.lighten(tintOf(item), OUTLINE_LUMINANCE);
    }

    private void drawOutline(Canvas canvas, RectF shape, float corner, int color, float alpha) {
        if (!outlined || alpha <= 0f) return;
        float half = outline.getStrokeWidth() / 2f;
        inner.set(shape);
        inner.inset(half, half);
        outline.setColor(PillView.withAlpha(color, alpha));
        float round = Math.max(0f, corner - half);
        canvas.drawRoundRect(inner, round, round, outline);
    }

    /** Arriba es negra, como la isla de la que sale. */
    private void recolor() {
        if (card == null) return;
        int end = Tone.darken(tintOf(card), TINT_LUMINANCE);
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
        haze.easeTo(clear ? 0f : 1f, (clear ? HAZE_OUT_MS : HAZE_IN_MS) * pace, SMOOTH);
        mist.easeTo(isOpen && open.get() > 0.32f ? 0f : 1f, MIST_MS * pace, SMOOTH);
        if (swap.get() >= 1f) leaving = null;
        if (!both && apart.get() <= 0f) second = null;
        boolean moving = false;
        for (Glide glide : all) moving |= glide.isMoving();
        hurry(moving || scan.isMoving());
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
        if (isOpen) claim(wanted(), false); else handle.place();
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
        float x = hole.centerX() + (recoil.get() + tug.get()) * clamp(out);
        compact.set(x - width, hole.centerY() - height, x + width, hole.centerY() + height);

        opened.set(dp(MARGIN_DP), openTop(), getWidth() - dp(MARGIN_DP), openBottom());
        float size = Math.max(0f, open.get());
        float fallen = Math.max(0f, drop.get());
        // Cae como una gota, y es la gota la que crece.
        float ball = thickness() * lerp(1f, 1.35f, clamp(fallen));
        // Al pasarse no llega a tocar los lados de la pantalla.
        float half = Math.min(lerp(ball, opened.width(), size),
                opened.width() + 1.6f * dp(MARGIN_DP)) / 2f;
        float tall = lerp(thickness(), opened.height(), size);
        float middle = lerp(hole.centerX(), opened.centerX(), clamp(fallen));
        float top = lerp(hole.centerY() - thickness() / 2f, openTop(), fallen);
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
            float far = way * dp(TRADE_DP);
            if (leaving != null) {
                inside.save();
                inside.translate(-far * swapped, 0f);
                drawInside(inside, leaving, alpha * (1f - swapped));
                inside.restore();
            }
            inside.save();
            inside.translate(far * (1f - swapped), 0f);
            drawInside(inside, main, alpha * swapped);
            inside.restore();
        });
        canvas.restoreToCount(save);
        drawOutline(canvas, compact, corner, leaving == null ? outlineOf(main)
                : Tone.mix(outlineOf(leaving), outlineOf(main), clamp(swap.get())), alpha);
    }

    private void drawCard(Canvas canvas) {
        float now = clamp(open.get());
        // Al volver se funde con la isla, que ya está saliendo.
        float alpha = isOpen ? 1f : clamp((now - 0.05f) / 0.95f);
        if (alpha <= 0f || shape.width() < 1f) return;
        float corner = Math.min(Math.min(shape.width(), shape.height()) / 2f,
                lerp(thickness() / 2f, roundness * dp(CORNER_DP), now));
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
        if (outlined) drawOutline(canvas, shape, corner, outlineOf(card), now * alpha);
        else surface.edge(canvas, shape, corner, now * alpha);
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
        // Al tirar de la isla, la segunda va detrás como atada con una goma.
        float x = hole.centerX() + rest * now + 0.5f * tug.get();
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
        // Hasta que se suelta de la isla son una sola cosa.
        float loose = clamp((x - radius - compact.right) / (NECK_DP * density()));
        drawOutline(canvas, other, radius, outlineOf(second), loose * alpha);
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
        if (item.track() != null) {
            drawBeat(canvas, item, alpha);
        } else if (item.kind() == Happening.Kind.FACE) {
            canvas.save();
            canvas.translate(glyph.left, glyph.top);
            scan.drawMark(canvas, size, alpha, wanted());
            canvas.restore();
        } else if (item.progress() >= 0f) {
            drawRing(canvas, item, alpha, 0f);
        } else {
            drawDot(canvas, color(item), glyph.centerX(), y, size / 5f,
                    item.kind() == Happening.Kind.RINGING, alpha);
        }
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
        drawLeft(canvas, card, music ? roundness * dp(ART_CORNER_DP) : size / 2f, alpha);
        canvas.restore();
        float right = opened.right - dp(PADDING_DP);
        String side = side(card);
        if (side != null) {
            // Un aviso ya lo dice debajo del título.
            if (card.kind() == Happening.Kind.NOTICE) return;
            drawSide(canvas, card, side, right, y, TIME_OPEN_SP, alpha);
            return;
        }
        if (!music && card.progress() < 0f) return;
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
        words.setTextSize(Type.fit(this, size, LARGEST * size * density()));
        words.setColor(PillView.withAlpha(color(item), alpha));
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
        paint.setColor(PillView.withAlpha(color(item), 0.28f * alpha));
        canvas.drawOval(glyph, paint);
        paint.setColor(PillView.withAlpha(color(item), alpha));
        canvas.drawArc(glyph, -90f, 360f * clamp(item.progress()), false, paint);
        paint.setStyle(Paint.Style.FILL);
        if (now <= 0f) return;
        words.setTextSize(Type.fit(this, 13, LARGEST * 13 * density()));
        words.setColor(PillView.withAlpha(Color.WHITE, alpha));
        String number = String.valueOf(Math.round(100 * item.progress()));
        canvas.drawText(number, glyph.centerX() + words.measureText(number) / 2f,
                glyph.centerY() - (words.ascent() + words.descent()) / 2f, words);
    }

    private void drawDot(Canvas canvas, int color, float x, float y, float radius, boolean beats,
            float alpha) {
        float throb = beats ? throb() : 1f;
        paint.setColor(PillView.withAlpha(color, lerp(0.35f, 1f, throb) * alpha));
        canvas.drawCircle(x, y, radius * lerp(0.94f, 1f, throb), paint);
    }

    /** El punto de grabar late: se apaga y se enciende. */
    private float throb() {
        if (!wanted() || !ValueAnimator.areAnimatorsEnabled()) return 1f;
        float phase = SystemClock.uptimeMillis() % (2 * THROB_MS) / (float) THROB_MS;
        removeCallbacks(throb);
        postDelayed(throb, BEAT_MS);
        return SMOOTH.getInterpolation(phase < 1f ? phase : 2f - phase);
    }

    /** Lo que lo identifica: la carátula, el icono de la app o su silueta. */
    private void drawLeft(Canvas canvas, Happening item, float corner, float alpha) {
        if (alpha <= 0f) return;
        int color = color(item);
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
                drawDot(canvas, color, size / 2f, size / 2f, size / 4f, true, alpha);
            }
            case PROGRESS, NOTE -> drawIcon(canvas, item, 0f, size, alpha);
            case FACE -> scan.drawFace(canvas, size, alpha, wanted());
            default -> {
                paint.setColor(PillView.withAlpha(color, 0.25f * alpha));
                canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
                if (item.icon() != null) {
                    item.icon().setColorFilter(
                            new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                }
                if (item.kind() == Happening.Kind.NOTICE) {
                    canvas.rotate(shake.get(), size / 2f, size / 2f);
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
    public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> touching = true;
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = false;
            default -> { }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (!isOpen) return true;
        finger.track(event);
        if (event.getActionMasked() != MotionEvent.ACTION_MOVE || line.isDragging()
                || level.isDragging()) return false;
        boolean up = -finger.down() > slop() && -finger.down() > Math.abs(finger.right());
        if (up) grab();
        return up;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_OUTSIDE) {
            // Lo que cae solo llega mientras se usa otra cosa: seguir usándola no lo quita.
            if (main != null && !main.kind().pops()) setOpen(false);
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
        pulling = dragging = swiping = false;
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
        } else if (swiping) {
            tug.set(stretch(finger.right()));
        } else if (touched != null
                && Math.hypot(finger.right(), finger.down()) > slop()) {
            boolean down = finger.down() > Math.abs(finger.right());
            boolean aside = Math.abs(finger.right()) > Math.abs(finger.down());
            letGo();
            if (isOpen) {
                if (!down) grab();
            } else if (down && began != null) {
                pulling = true;
                listener.onPull(began);
                listener.onPull(event);
            } else if (aside && Prefs.ISLAND_SWIPE.get(settings) != Swipe.NOTHING) {
                swiping = true;
            }
        }
    }

    /** Cuanto más se tira, más se resiste. */
    private float stretch(float right) {
        float most = dp(TUG_DP);
        return Math.signum(right) * most * (1f - (float) Math.exp(-Math.abs(right) / (3f * most)));
    }

    private void swiped(boolean up) {
        float right = finger.right();
        float speed = up ? finger.speedRight() : 0f;
        boolean flung = Math.abs(speed) > dp(FLING_DP) && speed * right > 0f;
        tug.bounceTo(0f, UNRECOIL_MS * pace, motion.damping(UNRECOIL_BOUNCE));
        if (!up || !flung && Math.abs(right) <= dp(SWIPE_DP)) return;
        if (main.track() != null && Prefs.ISLAND_SWIPE.get(settings) == Swipe.SONG) {
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            listener.onAction(right < 0f ? PillView.Action.NEXT : PillView.Action.PREVIOUS);
        } else {
            cycle(right < 0f ? 1 : -1);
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
        } else if (swiping) {
            swiped(up);
        } else if (dragging) {
            float speed = up ? finger.speedDown() : 0f;
            boolean closes = Math.abs(speed) > dp(FLING_DP) ? speed < 0f : open.get() <= STAYS;
            float perSecond = speed / Math.max(1f, opened.height() - compact.height());
            if (closes) {
                isOpen = false;
                chosen = null;
                stopWriting();
                open.springTo(0f, perSecond, LET_GO_MS);
                drop.springTo(0f, perSecond, LET_GO_MS);
                if (main.kind() == Happening.Kind.NOTE) listener.onDismiss(main);
                arrange(true);
            } else {
                open.springTo(1f, perSecond, LET_GO_MS);
                drop.springTo(1f, perSecond, LET_GO_MS);
            }
        } else if (up && touched != null) {
            Happening what = touched;
            if (isOpen) go(what); else act(Prefs.ISLAND_TAP, what);
        }
        letGo();
        if (began != null) began.recycle();
        began = null;
        pulling = dragging = swiping = false;
        finger.lift();
    }

    /** Ya no es un toque. */
    private void letGo() {
        removeCallbacks(hold);
        press.throwTo(0f, 0f, 2 * PRESS_MS);
        touched = null;
    }

    /** De serie va directo a la app, sin pasar por la tarjeta; ya abierta, siempre. */
    private void hold() {
        Happening what = touched;
        letGo();
        if (what == null || !wanted()) return;
        if (!isOpen) {
            act(Prefs.ISLAND_HOLD, what);
            return;
        }
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        go(what);
    }

    private void go(Happening what) {
        setOpen(false);
        listener.onOpen(what);
    }

    private void expand(Happening what) {
        if (!wanted() || !what.kind().opens()) return;
        if (!what.isSameAs(main)) {
            chosen = what.key();
            arrange(true);
        }
        setOpen(true);
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
