package dev.sysuitweaks;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.Pose;
import dev.sysuitweaks.anim.RippleEffect;
import dev.sysuitweaks.pill.BubbleView;
import dev.sysuitweaks.pill.Happening;
import dev.sysuitweaks.pill.IslandView;
import dev.sysuitweaks.pill.Loudness;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.PrintStyle;
import dev.sysuitweaks.pill.PrintView;
import dev.sysuitweaks.pill.PlayerCard;
import dev.sysuitweaks.pill.PlayerSheet;
import dev.sysuitweaks.pill.Scenery;
import dev.sysuitweaks.pill.Shortcut;
import dev.sysuitweaks.pill.Track;
import dev.sysuitweaks.pill.VolumeView;

/** Móvil en miniatura que reproduce los efectos con el mismo código que usa SystemUI. */
public final class PreviewView extends FrameLayout {
    static final int WIDTH_DP = 170;
    static final int HEIGHT_DP = 260;
    private static final long RESET_DELAY_MS = 500;
    /** Escala de los accesos rápidos: a tamaño real no cabría la píldora. */
    private static final float SHORTCUTS_SCALE = 0.6f;
    private static final int SHORTCUTS_WIDTH_DP = 283;
    private static final int SHORTCUTS_HEIGHT_DP = 433;
    private static final int SHORTCUTS_BOTTOM_DP = 24;
    /** El sensor, y lo que hay de su borde al dibujo. */
    private static final int PRINT_DP = 78;
    private static final int PRINT_GAP_DP = 16;
    private static final int PRINT_BOTTOM_DP = 104;
    /** La cámara de mentira de la isla. */
    private static final int CAMERA_DP = 30;
    private static final int CAMERA_TOP_DP = 14;
    private static final int ACCENT = 0xFF9CE5E8;

    private final float zoom;
    private Bitmap wallpaper;
    private final View home;
    private final View clock;
    private final View notifications;
    private final Pose.Base clockBase;
    private final Pose.Base notificationsBase;
    private final View keypad;
    private final RippleLayer ripple;
    private final Runnable reset = this::showLockscreen;
    private final FrameLayout shortcuts;
    private final Shortcut[] sides = new Shortcut[2];
    private final PillView pill;
    /** Lo que se veía la última vez que nacieron la píldora y la burbuja. */
    private String born = "";
    private final BubbleView bubble;
    private final List<Drawable> samples = List.of(dot(0xFF25D366), dot(0xFF4285F4),
            dot(0xFFEA4335), dot(0xFFFBBC04), dot(0xFF8E24AA), dot(0xFF00ACC1), dot(0xFFFF7043),
            dot(0xFF5C6BC0));
    private final PlayerSheet sheet;
    private final Runnable open = () -> setOpen(true);
    private final Runnable close = () -> setOpen(false);
    private final Runnable announce = this::announce;
    private final View camera = shape(0xFF000000, dp(CAMERA_DP / 2));
    private final IslandView island;
    private final VolumeView volume;
    private final PanelPreview panel;
    private final ControlsPreview controls;
    private final BackPreview back;
    private final PowerPreview power;
    private final FoldersPreview folders;
    private final MenuPreview menu;
    private final DrawerPreview drawer;
    private final DeskPreview icons;
    private final RecentsPreview recents;
    private final PinPreview pin;
    private final PrintView print;
    private final StatusPreview status;
    private final Runnable openIsland;
    private final Runnable closeIsland;
    private final Runnable charge;
    private Track track;
    private final ViewTreeObserver.OnPreDrawListener follow = this::followSheet;
    private final int[] place = new int[2];
    private Scenery scenery;
    private Animator running;

    /** @param zoom 1 para {@link #WIDTH_DP} x {@link #HEIGHT_DP} */
    public PreviewView(Context context, float zoom) {
        super(context);
        this.zoom = zoom;
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mini(20));
            }
        });
        setClipToOutline(true);

        home = grid(4, 4, 24, 0x66FFFFFF, false);
        keypad = grid(4, 3, 34, 0x40FFFFFF, true);
        clock = clock();
        notifications = notifications();
        clockBase = new Pose.Base(clock);
        notificationsBase = new Pose.Base(notifications);
        ripple = new RippleLayer(context);
        addView(home, centered());
        addView(clock, matchParent());
        addView(notifications, matchParent());
        addView(keypad, centered());
        addView(ripple, matchParent());
        pill = new PillView(context);
        bubble = new BubbleView(context, new BubbleView.Listener() {
            @Override
            public void onTap() {}

            @Override
            public void onDrag(float up) {}

            @Override
            public void onRelease(float velocity) {}
        });
        status = new StatusPreview(context, dp(CAMERA_TOP_DP) + dp(CAMERA_DP) / 2,
                dp(CAMERA_DP));
        island = new IslandView(context, new IslandView.Listener() {
            @Override
            public void onOpen(Happening what) {}

            @Override
            public void onDeed(Happening what, Happening.Deed deed) {}

            @Override
            public void onAction(PillView.Action action) {}

            @Override
            public void onSeek(long position) {}

            @Override
            public void onPull(MotionEvent event) {}

            @Override
            public void onSpace(Region touchable, int width) {}

            @Override
            public void onGrow(int beyond) {
                status.makeRoom(beyond);
            }

            @Override
            public void onScreenChange() {}
        });
        volume = new VolumeView(context, new VolumeView.Listener() {
            @Override
            public void onLevel(Loudness what, int level) {}

            @Override
            public void onRinger(int mode) {}

            @Override
            public void onSpace(Region touchable) {}
        });
        panel = new PanelPreview(context);
        controls = new ControlsPreview(context, sampleArt());
        back = new BackPreview(context);
        power = new PowerPreview(context);
        folders = new FoldersPreview(context);
        menu = new MenuPreview(context);
        drawer = new DrawerPreview(context);
        icons = new DeskPreview(context);
        recents = new RecentsPreview(context);
        pin = new PinPreview(context);
        print = new PrintView(context);
        openIsland = () -> island.setOpen(true);
        closeIsland = () -> island.setOpen(false);
        charge = () -> island.setItems(List.of(Happening.charging(0.83f, ""), music()));
        shortcuts = shortcuts();
        addView(shortcuts, new LayoutParams(
                dp(SHORTCUTS_WIDTH_DP), dp(SHORTCUTS_HEIGHT_DP)));
        sheet = new PlayerSheet((ViewGroup) pill.getParent(), null, new PlayerCard.Listener() {
            @Override
            public void onAction(PillView.Action action) {}

            @Override
            public void onSeek(long position) {}

            @Override
            public void onClose() {}
        });
        showLockscreen();
    }

    /** Es un dibujo: se toca entero. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return true;
    }

    /** Y a TalkBack le basta con saberlo. */
    @Override
    public void addChildrenForAccessibility(ArrayList<View> children) {}

    /** @param slowdown 1 para la velocidad real */
    public void play(Prefs.Section section, Bundle settings, int slowdown) {
        keysAtRest = section.style() == Prefs.BOUNCER_STYLE;
        stop();
        MainColor.setCover(sampleArt());
        if (section.key().equals("style")) tour(settings, slowdown);
        else if (section.key().equals("island")) showIsland(settings, slowdown);
        else if (section.key().equals("status")) showStatus(settings, slowdown);
        else if (section.key().equals("panel")) showPanel(settings, slowdown);
        else if (section.key().equals("controls")) showControls(settings, slowdown);
        else if (section.key().equals("volume")) showVolume(settings, slowdown);
        else if (section.key().equals("back")) showBack(settings, slowdown);
        else if (section.key().equals("power")) showPower(settings, slowdown);
        else if (section.key().equals("folders")) showFolders(settings, slowdown);
        else if (section.key().equals("menu")) showMenu(settings, slowdown);
        else if (section.key().equals("drawer")) showDrawer(settings, slowdown);
        else if (section.key().equals("desk")) showDesk(settings, slowdown);
        else if (section.key().equals("recents")) showRecents(settings, slowdown);
        else if (section.key().equals("pin")) showPin(settings, slowdown);
        else if (section.key().equals("print")) showPrint(settings, slowdown);
        else if (section.key().equals("shortcuts")) showShortcuts(section, settings, slowdown);
        else if (section.style() == null) showPill(section, settings, slowdown);
        else if (section.style() == Prefs.EXIT_STYLE) playExit(settings, slowdown);
        else if (section.style() == Prefs.RIPPLE_STYLE) playRipple(settings, slowdown);
        else playBouncer(settings, slowdown);
    }

    /**
     * Una notificación de esa app: cómo cae de la isla y, después, cómo la anuncia la burbuja. Cada
     * cosa solo si está encendida y la app puede salir allí.
     */
    void playApp(String app, String name, Drawable icon, Bundle settings) {
        stop();
        AppRule.Where where = AppRule.of(settings, app).where();
        String who = getContext().getString(R.string.sample_message);
        unlocked(settings, 1);
        boolean drops = where.unlocked() && Prefs.ISLAND_ENABLED.get(settings)
                && Prefs.ISLAND_BANNERS.get(settings);
        if (drops) {
            Happening note = new Happening(Happening.Kind.NOTE, app, app, who,
                    getContext().getString(R.string.sample_text), icon, null, -1f, null,
                    List.of(), null);
            later(500, () -> island.setItems(List.of(note)));
            later(3200, () -> island.setItems(List.of()));
        }
        // Si solo hay algo que ver en el bloqueo, directamente allí.
        later(drops || !where.locked() ? 4000 : 0, () -> {
            stop();
            boolean gathers = Prefs.BUBBLE_ENABLED.get(settings);
            boolean tells = where.locked();
            Bundle quiet = new Bundle(settings);
            quiet.putInt(Prefs.PILL_ENABLED.key(), 0);
            showPill(Prefs.section("pill"), quiet, 1);
            if (!gathers) notifications.setVisibility(tells ? VISIBLE : INVISIBLE);
            if (!gathers || !tells) return;
            later(700, () -> bubble.announce(new BubbleView.Item(
                    name, who, icon, AppRule.of(settings, app).color())));
        });
    }

    /** Se mantiene uno pulsado hasta que se enciende, y otra vez para apagarlo. */
    private void showShortcuts(Prefs.Section section, Bundle settings, int slowdown) {
        showPill(section, settings, slowdown);
        if (!Prefs.SHORTCUTS_ENABLED.get(settings)) return;
        long held = ViewConfiguration.getLongPressTimeout();
        for (int i = 0; i < 2; i++) {
            boolean on = i == 0;
            long start = 900 + i * (held + 2100);
            View torch = sides[0].view();
            later(start, () -> {
                torch.setLongClickable(true);
                torch.setPressed(true);
            });
            later(start + held, () -> torch.setActivated(on));
            later(start + held + 220, () -> torch.setPressed(false));
        }
    }

    /**
     * Aparece, un dedo que no es, y otro que sí.
     *
     * @return lo que tarda, en milisegundos
     */
    private long showPrint(Bundle settings, int slowdown) {
        showPill(Prefs.section("print"), settings, slowdown);
        boolean on = Prefs.PRINT_ENABLED.get(settings);
        Bundle look = settings;
        if (!on) {
            // Más o menos el de Android: las líneas y nada más.
            look = new Bundle(settings);
            look.putString(Prefs.PRINT_STYLE.key(), PrintStyle.LINES.name());
            look.putString(Prefs.PRINT_COLOR.key(), MainColor.Use.ANDROID.name());
            look.putInt(Prefs.PRINT_SIZE.key(), 100);
            for (Prefs.BoolPref extra : List.of(
                    Prefs.PRINT_DROP, Prefs.PRINT_RING, Prefs.PRINT_ENTRANCE)) {
                look.putInt(extra.key(), 0);
            }
        }
        print.setVisibility(VISIBLE);
        print.dress(look, slowdown);
        print.show(PrintView.Figure.PRINT, true);
        print.enter(false);
        if (!on) return 0;
        long first = 700 + 700L * slowdown;
        long wrong = first + 560L * slowdown;
        later(first, print::press);
        later(wrong, print::fail);
        later(wrong + 260L * slowdown, print::release);
        long second = wrong + 700 + 900L * slowdown;
        later(second, print::press);
        later(second + 560L * slowdown, print::pass);
        return second + 600 + 900L * slowdown;
    }

    /** Como los de Android, o con el material de la píldora. */
    private void dressSides(Bundle settings) {
        for (Shortcut side : sides) {
            if (Prefs.SHORTCUTS_ENABLED.get(settings)) side.dress(settings);
            else side.undress();
        }
    }

    private void showSides(boolean visible) {
        for (Shortcut side : sides) side.view().setVisibility(visible ? VISIBLE : INVISIBLE);
    }

    private void showPill(Prefs.Section section, Bundle settings, int slowdown) {
        shortcuts.setVisibility(VISIBLE);
        dressSides(settings);
        pill.setVisibility(Prefs.PILL_ENABLED.get(settings) ? VISIBLE : INVISIBLE);
        pill.setSettings(settings);
        int room = SHORTCUTS_WIDTH_DP - 2 * (16 + 48 + 8);
        pill.setMaxWidth(Math.round(dp(room) * Prefs.PILL_WIDTH.percent(settings)));
        LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, pill.heightPx(),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = dp(SHORTCUTS_BOTTOM_DP + 24) - pill.heightPx() / 2;
        pill.setLayoutParams(params);
        float sunk = pill.sinks(params.bottomMargin);
        pill.setTranslationY(sunk - dp(Prefs.PILL_OFFSET.get(settings)));
        track = sampleTrack();
        pill.setTrack(track);
        showBubble(settings, pill.getVisibility() == VISIBLE, sunk);
        // Nacen al llegar a su sección o al encenderlas, no con cada ajuste que se toca.
        String now = section.key() + pill.getVisibility() + bubble.getVisibility();
        if (!now.equals(born)) {
            born = now;
            pill.appear(false, true);
            pill.appear(true, false);
            bubble.appear(false, true);
            bubble.appear(true, false);
        }
        sheet.setSettings(settings);
        sheet.setSlowdown(slowdown);
        sheet.setTrack(track);
        if (section.key().equals("bubble")) {
            postDelayed(announce, 700);
            return;
        }
        if (section.key().equals("shortcuts") || section.key().equals("print")) return;
        if (!Prefs.opensControls(settings)) return;
        // Un rato cerrada, para ver también los ajustes de la píldora.
        postDelayed(open, 700);
        postDelayed(close, 700 + 1500
                + (long) Prefs.PILL_CARD_DURATION.get(settings) * slowdown);
    }

    private Track sampleTrack() {
        return new Track(getContext().getString(R.string.sample_title),
                getContext().getString(R.string.sample_artist), sampleArt(), true,
                80_000, SystemClock.elapsedRealtime(), 1f, 200_000, true);
    }

    /** El móvil en uso, con la isla sin nada que contar. */
    private void unlocked(Bundle settings, int slowdown) {
        shortcuts.setVisibility(VISIBLE);
        pill.setVisibility(INVISIBLE);
        bubble.setVisibility(INVISIBLE);
        clock.setVisibility(INVISIBLE);
        notifications.setVisibility(INVISIBLE);
        showSides(false);
        home.setAlpha(1f);
        camera.setVisibility(VISIBLE);
        if (Prefs.STATUS_ENABLED.get(settings)) status.setSettings(settings, ACCENT, slowdown);
        float middle = dp(SHORTCUTS_WIDTH_DP) / 2f;
        island.setHole(new RectF(middle - dp(CAMERA_DP) / 2f, dp(CAMERA_TOP_DP),
                middle + dp(CAMERA_DP) / 2f, dp(CAMERA_TOP_DP + CAMERA_DP)));
        island.setSettings(settings);
        island.setSlowdown(slowdown);
    }

    /**
     * Aparece, se abre, se cierra y avisa de la carga; y luego, en el bloqueo, busca la cara y enseña la
     * linterna. Con lo que esté activado.
     *
     * @return lo que tarda, en milisegundos
     */
    private long showIsland(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        if (!Prefs.ISLAND_ENABLED.get(settings)) return 0;
        track = sampleTrack();
        boolean music = Prefs.ISLAND_MUSIC.get(settings);
        if (music) {
            island.setItems(List.of(music()));
            postDelayed(openIsland, 700 + 500L * slowdown);
            postDelayed(closeIsland, 2700 + 1000L * slowdown);
        }
        if (Prefs.ISLAND_CHARGING.get(settings)) {
            postDelayed(charge, music ? 3500 + 1500L * slowdown : 300);
        }
        long unlocked = (music ? 3700 + 1500L * slowdown : 0)
                + (Prefs.ISLAND_CHARGING.get(settings) ? 1800 : 0);
        if (!Prefs.ISLAND_LOCKED.get(settings)) return unlocked;
        later(unlocked, () -> island.setItems(List.of()));
        later(unlocked + 500L * slowdown, () -> lockWithIsland(settings, slowdown));
        return unlocked + 500L * slowdown
                + (Prefs.ISLAND_FACE.get(settings) ? 2900 + 300L * slowdown : 300) + 1500;
    }

    private void lockWithIsland(Bundle settings, int slowdown) {
        home.setAlpha(0f);
        clock.setVisibility(VISIBLE);
        dressSides(settings);
        showSides(true);
        Happening light = Happening.torch(0.6f, icon("ic_qs_flashlight"), () -> { });
        List<Happening> lasts = Prefs.ISLAND_TORCH.get(settings) ? List.of(light) : List.of();
        if (!Prefs.ISLAND_FACE.get(settings)) {
            later(300, () -> island.setItems(lasts));
            return;
        }
        later(300, () -> island.setItems(List.of(Happening.face(Happening.Look.LOOKING))));
        later(1700, () -> island.setItems(List.of(Happening.face(Happening.Look.KNOWN))));
        later(2900 + 300L * slowdown, () -> island.setItems(lasts));
    }

    /** La barra sola y, si hay isla, cómo le deja sitio. */
    private void showStatus(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        status.setSettings(settings, ACCENT, slowdown);
        long told = status.play(settings, this::later);
        if (!Prefs.ISLAND_ENABLED.get(settings)) return;
        track = sampleTrack();
        later(told, () -> island.setItems(List.of(music())));
        later(told + 1600 + 500L * slowdown, () -> island.setItems(List.of()));
    }

    /** @return lo que tarda, en milisegundos */
    private long showPanel(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        return Prefs.PANEL_ENABLED.get(settings) ? panel.play(settings, slowdown, this::later) : 0;
    }

    /** @return lo que tarda, en milisegundos */
    private long showControls(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        return Prefs.CONTROLS_ENABLED.get(settings)
                ? controls.play(settings, slowdown, this::later) : 0;
    }

    /**
     * Como si se pulsara tres veces el botón de subir; después se tira de él.
     *
     * @return lo que tarda, en milisegundos
     */
    private long showVolume(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        if (!Prefs.VOLUME_ENABLED.get(settings)) return 0;
        VolumeView.Side side = Prefs.VOLUME_SIDE.get(settings);
        LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.TOP | (side == VolumeView.Side.RIGHT ? Gravity.RIGHT : Gravity.LEFT));
        params.topMargin = VolumeView.top(getContext(), settings, dp(SHORTCUTS_HEIGHT_DP),
                Prefs.VOLUME_HEIGHT.percent(settings));
        volume.setSettings(settings);
        volume.setSlowdown(slowdown);
        volume.setSide(side);
        volume.setLayoutParams(params);
        for (int i = 0; i < 3; i++) {
            Loudness media = new Loudness(3, "Media", null, 9 + 3 * i, 0, 25);
            Loudness.Mix mix = new Loudness.Mix(media, List.of(media,
                    new Loudness(2, "Ring", icon("ic_audio_ring_notif"), 5, 0, 7),
                    new Loudness(5, "Notifications", icon("ic_audio_notification"), 3, 0, 7),
                    new Loudness(4, "Alarms", icon("ic_audio_alarm"), 6, 1, 7)), 2);
            later(500 + 400L * i * slowdown, () -> volume.show(mix));
        }
        later(500 + 1700L * slowdown, () -> volume.setOpen(true));
        later(500 + 3900L * slowdown, volume::hide);
        return 700 + 4400L * slowdown;
    }

    /** @return lo que tarda, en milisegundos */
    private long showBack(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        return Prefs.BACK_ENABLED.get(settings) ? back.play(settings, slowdown, this::later) : 0;
    }

    /** @return lo que tarda, en milisegundos */
    private long showPower(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        return Prefs.POWER_ENABLED.get(settings) ? power.play(settings, slowdown, this::later) : 0;
    }

    /** @return lo que tarda, en milisegundos */
    private long showFolders(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        if (!Prefs.FOLDERS_ENABLED.get(settings)) return 0;
        home.setAlpha(0f); // Lleva el suyo.
        return folders.play(settings, slowdown, this::later);
    }

    /** @return lo que tarda, en milisegundos */
    private long showMenu(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        if (!Prefs.MENU_ENABLED.get(settings)) return 0;
        home.setAlpha(0f);
        return menu.play(settings, slowdown, this::later);
    }

    /** @return lo que tarda, en milisegundos */
    private long showDrawer(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        if (!Prefs.DRAWER_ENABLED.get(settings)) return 0;
        home.setAlpha(0f);
        return drawer.play(settings, slowdown, this::later);
    }

    private void showPin(Bundle settings, int slowdown) {
        if (!Prefs.PIN_ENABLED.get(settings)) {
            playBouncer(settings, slowdown);
            return;
        }
        clock.setVisibility(INVISIBLE);
        notifications.setVisibility(INVISIBLE);
        shortcuts.setVisibility(VISIBLE);
        showSides(false);
        pill.setVisibility(INVISIBLE);
        bubble.setVisibility(INVISIBLE);
        pin.play(settings, slowdown, this::later);
    }

    /** @return lo que tarda, en milisegundos */
    private long showDesk(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        if (!Prefs.DESK_ENABLED.get(settings)) return 0;
        home.setAlpha(0f);
        return icons.play(settings, slowdown, this::later);
    }

    private void showRecents(Bundle settings, int slowdown) {
        unlocked(settings, slowdown);
        if (!Prefs.RECENTS_ENABLED.get(settings)) return;
        home.setAlpha(0f);
        recents.play(settings, slowdown, this::later);
    }

    /** Uno de Android; en SystemUI son los suyos. Null si no está. */
    @SuppressLint("DiscouragedApi")
    private Drawable icon(String name) {
        int id = Resources.getSystem().getIdentifier(name, "drawable", "android");
        return id == 0 ? null : getContext().getDrawable(id).mutate();
    }

    private Happening music() {
        return Happening.music("", track, null);
    }

    private void showBubble(Bundle settings, boolean above, float sunk) {
        boolean gathers = Prefs.BUBBLE_ENABLED.get(settings);
        bubble.setVisibility(gathers ? VISIBLE : INVISIBLE);
        notifications.setVisibility(gathers ? INVISIBLE : VISIBLE);
        bubble.setSettings(settings);
        bubble.setContent(samples, 12);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, bubble.heightPx(),
                Gravity.BOTTOM);
        params.bottomMargin = dp(SHORTCUTS_BOTTOM_DP + 24) - bubble.heightPx() / 2;
        bubble.setLayoutParams(params);
        bubble.setTranslationY(pill.getTranslationY() - (above
                ? pill.heightPx() / 2f + dp(8) + bubble.heightPx() / 2f : sunk));
    }

    static Drawable dot(int color) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        return dot;
    }

    private void setOpen(boolean open) {
        sheet.setOpen(open);
    }

    private FrameLayout shortcuts() {
        // Una pantalla en pequeño: la fila de abajo, y encima los controles al abrirse.
        FrameLayout screen = new FrameLayout(getContext());
        FrameLayout row = new FrameLayout(getContext());
        for (int i = 0; i < 2; i++) {
            LayoutParams params = new LayoutParams(dp(48), dp(48),
                    Gravity.BOTTOM | (i == 0 ? Gravity.LEFT : Gravity.RIGHT));
            params.leftMargin = params.rightMargin = dp(16);
            params.bottomMargin = dp(SHORTCUTS_BOTTOM_DP);
            ImageView side = new ImageView(getContext());
            side.setScaleType(ImageView.ScaleType.FIT_CENTER);
            side.setPadding(dp(12), dp(12), dp(12), dp(12));
            side.setBackground(disc(0x59FFFFFF, dp(24)));
            side.setImageDrawable(getContext().getDrawable(
                    i == 0 ? R.drawable.ic_sample_torch : R.drawable.ic_sample_camera).mutate());
            sides[i] = new Shortcut(side);
            row.addView(side, params);
        }
        row.addView(pill);
        row.addView(bubble);
        LayoutParams sensor = new LayoutParams(dp(PRINT_DP), dp(PRINT_DP),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sensor.bottomMargin = dp(PRINT_BOTTOM_DP);
        print.setIcon(dp(PRINT_GAP_DP), dp(PRINT_GAP_DP),
                dp(PRINT_DP - PRINT_GAP_DP), dp(PRINT_DP - PRINT_GAP_DP));
        row.addView(print, sensor);
        row.setClipChildren(false); // Sus sombras se salen un poco.
        screen.addView(row, matchParent());
        screen.addView(menu, matchParent());
        screen.addView(drawer, matchParent());
        screen.addView(icons, matchParent());
        screen.addView(recents, matchParent());
        screen.addView(pin, matchParent());
        screen.addView(folders, matchParent()); // La barra de estado no es del launcher: sigue encima.
        screen.addView(status, matchParent());
        screen.addView(panel, matchParent());
        screen.addView(controls, matchParent());
        LayoutParams hole = new LayoutParams(dp(CAMERA_DP), dp(CAMERA_DP),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hole.topMargin = dp(CAMERA_TOP_DP);
        screen.addView(camera, hole);
        screen.addView(island, new LayoutParams(
                LayoutParams.MATCH_PARENT, dp(IslandView.HEIGHT_DP)));
        screen.addView(volume);
        screen.addView(back, matchParent());
        screen.addView(power, matchParent());
        screen.setPivotX(0f);
        screen.setPivotY(0f);
        screen.setScaleX(SHORTCUTS_SCALE * zoom);
        screen.setScaleY(SHORTCUTS_SCALE * zoom);
        return screen;
    }

    private void announce() {
        bubble.announce(new BubbleView.Item(getContext().getString(R.string.sample_app),
                getContext().getString(R.string.sample_message), dot(0xFF25D366), 0));
    }

    /** @param wallpaper el del móvil, o null si no se sabe: entonces lleva uno inventado */
    void setWallpaper(Bitmap wallpaper) {
        this.wallpaper = wallpaper;
        paintBackground();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        paintBackground();
    }

    private void paintBackground() {
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0) return;
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        if (wallpaper == null) {
            Paint paint = new Paint();
            paint.setShader(new LinearGradient(0, 0, 0, height, 0xFF123B4A, 0xFF1F6F68,
                    Shader.TileMode.CLAMP));
            canvas.drawPaint(paint);
        } else {
            // Llena la pantalla y se recorta lo que sobra, como hace Android.
            float scale = Math.max((float) width / wallpaper.getWidth(),
                    (float) height / wallpaper.getHeight());
            canvas.translate((width - scale * wallpaper.getWidth()) / 2f,
                    (height - scale * wallpaper.getHeight()) / 2f);
            canvas.scale(scale, scale);
            canvas.drawBitmap(wallpaper, 0f, 0f, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        setBackground(new BitmapDrawable(getResources(), image));
        scenery = Scenery.of(image, width, height);
        pill.setScenery(scenery);
        bubble.setScenery(scenery);
        sheet.setScenery(scenery);
        panel.setScenery(scenery);
        controls.setScenery(scenery);
        power.setScenery(scenery);
        folders.setScenery(scenery);
        menu.setScenery(scenery);
        drawer.setScenery(scenery);
        recents.setScenery(scenery);
        pin.setScenery(scenery);
        print.setScenery(scenery);
        for (Shortcut side : sides) side.setScenery(scenery);
    }

    private boolean followSheet() {
        if (shortcuts.getVisibility() != VISIBLE) return true;
        if (scenery != null) {
            getLocationOnScreen(place);
            scenery.startAt(place[0], place[1]);
        }
        pill.setEdge(((View) pill.getParent()).getHeight() - pill.getY());
        pill.look();
        bubble.look();
        sheet.follow(1f, pill, null);
        pill.setTransitionAlpha(sheet.pillAlpha());
        pill.setVeil(1f - sheet.pillAlpha());
        for (Shortcut side : sides) {
            side.follow(pill.getVisibility() == VISIBLE ? pill.artColor() : 0xFF000000);
            side.view().setTransitionAlpha(sheet.behindAlpha());
        }
        if (print.getVisibility() == VISIBLE) {
            print.follow(0f, 0xFFFFFFFF, pill.getVisibility() == VISIBLE ? pill.artColor() : 0xFF000000);
        }
        bubble.setTransitionAlpha(sheet.behindAlpha());
        clock.setTransitionAlpha(sheet.behindAlpha());
        notifications.setTransitionAlpha(sheet.behindAlpha());
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(follow);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(follow);
        removeCallbacks(open);
        removeCallbacks(close);
        removeCallbacks(announce);
        for (Runnable step : steps) removeCallbacks(step);
        stopIsland();
        super.onDetachedFromWindow();
    }

    private void stopIsland() {
        removeCallbacks(openIsland);
        removeCallbacks(closeIsland);
        removeCallbacks(charge);
        island.setItems(List.of());
        volume.vanish();
        panel.stop();
        controls.stop();
        back.stop();
        power.stop();
        folders.stop();
        menu.stop();
        drawer.stop();
        icons.stop();
        recents.stop();
        pin.stop();
        status.setVisibility(INVISIBLE);
        camera.setVisibility(INVISIBLE);
        showSides(true);
        for (Shortcut side : sides) {
            side.view().setPressed(false);
            side.view().setActivated(false);
        }
    }

    private static Bitmap sampleArt() {
        Bitmap art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        paint.setShader(new LinearGradient(0, 0, 64, 64, 0xFFFF7043, 0xFF8E24AA,
                Shader.TileMode.CLAMP));
        new Canvas(art).drawPaint(paint);
        return art;
    }

    private void playExit(Bundle settings, int slowdown) {
        ExitEffect.Params params = new ExitEffect.Params(settings);
        Pose pose = new Pose();
        run(params.duration * slowdown, p -> {
            params.pose(p, false, getWidth(), getHeight(), pose);
            if (params.style == ExitEffect.STOCK) pose.alpha = Math.max(0f, 1f - 2f * p);
            clockBase.apply(pose);
            params.pose(p, true, getWidth(), getHeight(), pose);
            if (params.style == ExitEffect.STOCK) pose.alpha = Math.max(0f, 1f - 4f * p);
            notificationsBase.apply(pose);
            home.setAlpha(p);
            home.setScaleX(0.95f + 0.05f * p);
            home.setScaleY(0.95f + 0.05f * p);
        });
    }

    private void playRipple(Bundle settings, int slowdown) {
        ripple.params = new RippleEffect.Params(settings);
        ripple.accent = MainColor.light(settings, ACCENT);
        if (ripple.params.style == RippleEffect.STOCK) {
            Bundle similar = new Bundle();
            similar.putString(Prefs.RIPPLE_STYLE.key(), RippleEffect.GLOW.name());
            similar.putInt(Prefs.RIPPLE_DURATION.key(), 800);
            ripple.params = new RippleEffect.Params(similar);
        }
        run(ripple.params.duration * slowdown, p -> {
            ripple.progress = p;
            ripple.invalidate();
        });
    }

    private void playBouncer(Bundle settings, int slowdown) {
        clock.setVisibility(INVISIBLE);
        notifications.setVisibility(INVISIBLE);
        keypad.setVisibility(VISIBLE);
        BouncerEffect.Params chosen = new BouncerEffect.Params(settings);
        if (chosen.style == BouncerEffect.STOCK) {
            Bundle similar = new Bundle();
            similar.putString(Prefs.BOUNCER_STYLE.key(), BouncerEffect.SLIDE_UP.name());
            chosen = new BouncerEffect.Params(similar);
        }
        BouncerEffect.Params params = chosen;
        // Un instante para que se vea el teclado antes de que se vaya.
        play = () -> running = params.play(keypad, (long) params.duration * slowdown,
                RESET_DELAY_MS, () -> postDelayed(reset, RESET_DELAY_MS + 50));
        postDelayed(play, 350);
    }

    /** En la página del PIN no hay reloj: se está escribiendo. */
    private boolean keysAtRest;
    private Runnable play;
    /** Lo que queda por enseñar en el paseo de {@link #tour}. */
    private final List<Runnable> steps = new ArrayList<>();

    private void later(long millis, Runnable step) {
        steps.add(step);
        postDelayed(step, millis);
    }

    /**
     * El estilo lo comparten todas las partes: las enseña una detrás de otra, encendidas o no. La
     * huella, el bloqueo, el reproductor, el desbloqueo, la isla con la barra de estado, los ajustes rápidos, el
     * panel, el volumen, el gesto de volver, el menú de apagado, las carpetas, el de mantener pulsado, el
     * cajón de apps y el escritorio.
     */
    private void tour(Bundle chosen, int slowdown) {
        Bundle settings = new Bundle(chosen);
        for (Prefs.BoolPref on : List.of(Prefs.PILL_ENABLED, Prefs.PILL_SWIPE, Prefs.BUBBLE_ENABLED,
                Prefs.SHORTCUTS_ENABLED,
                Prefs.ISLAND_ENABLED, Prefs.ISLAND_MUSIC, Prefs.STATUS_ENABLED,
                Prefs.CONTROLS_ENABLED, Prefs.PANEL_ENABLED, Prefs.VOLUME_ENABLED,
                Prefs.BACK_ENABLED, Prefs.POWER_ENABLED, Prefs.FOLDERS_ENABLED,
                Prefs.MENU_ENABLED, Prefs.DRAWER_ENABLED, Prefs.DESK_ENABLED,
                Prefs.RECENTS_ENABLED, Prefs.PIN_ENABLED, Prefs.PRINT_ENABLED)) {
            settings.putInt(on.key(), 1);
        }
        later(showPrint(settings, slowdown), () -> {
            stop();
            tourOn(settings, slowdown);
        });
    }

    private void tourOn(Bundle settings, int slowdown) {
        showPill(Prefs.section("pill"), settings, slowdown);
        long player = (long) Prefs.PILL_CARD_DURATION.get(settings) * slowdown;
        long unlock = 700 + 1500 + 2 * player + 600;
        long exit = unlock + PinPreview.lasts(slowdown);
        long home = exit + (long) Prefs.EXIT_DURATION.get(settings) * slowdown + 200;
        later(unlock, () -> {
            stop();
            showPin(settings, slowdown);
        });
        later(exit, () -> {
            stop();
            playExit(settings, slowdown);
        });
        later(home, () -> {
            stop();
            later(showIsland(settings, slowdown), () -> {
                stop();
                later(showControls(settings, slowdown), () -> {
                    stop();
                    later(showPanel(settings, slowdown), () -> {
                        stop();
                        later(showVolume(settings, slowdown), () -> {
                            stop();
                            later(showBack(settings, slowdown), () -> {
                                stop();
                                later(showPower(settings, slowdown), () -> {
                                    stop();
                                    later(showFolders(settings, slowdown), () -> {
                                        stop();
                                        later(showMenu(settings, slowdown), () -> {
                                            stop();
                                            later(showDrawer(settings, slowdown), () -> {
                                                stop();
                                                later(showDesk(settings, slowdown), () -> {
                                                    stop();
                                                    showRecents(settings, slowdown);
                                                });
                                            });
                                        });
                                    });
                                });
                            });
                        });
                    });
                });
            });
        });
    }

    private interface Frame {
        void at(float progress);
    }

    private void run(int duration, Frame frame) {
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setInterpolator(new LinearInterpolator());
        animator.setDuration(duration);
        animator.addUpdateListener(a -> frame.at((float) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                postDelayed(reset, RESET_DELAY_MS);
            }
        });
        running = animator;
        animator.start();
    }

    private void stop() {
        if (running != null) running.cancel();
        removeCallbacks(play);
        removeCallbacks(reset);
        removeCallbacks(open);
        removeCallbacks(close);
        removeCallbacks(announce);
        for (Runnable step : steps) removeCallbacks(step);
        steps.clear();
        shortcuts.animate().cancel();
        shortcuts.setAlpha(1f);
        stopIsland();
        sheet.closeNow();
        print.rest();
        print.setVisibility(INVISIBLE);
        showLockscreen();
    }

    private void showLockscreen() {
        clockBase.restore();
        notificationsBase.restore();
        clock.setTransitionAlpha(1f);
        notifications.setTransitionAlpha(1f);
        clock.setVisibility(keysAtRest ? INVISIBLE : VISIBLE);
        notifications.setVisibility(keysAtRest ? INVISIBLE : VISIBLE);
        keypad.setVisibility(keysAtRest ? VISIBLE : INVISIBLE);
        home.setAlpha(0f);
        shortcuts.setVisibility(INVISIBLE);
        ripple.progress = 1f;
        ripple.invalidate();
    }

    private View clock() {
        TextView view = new TextView(getContext());
        view.setText("12:45");
        view.setTextColor(0xFFFFFFFF);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, mini(44)); // No crece con la letra del sistema.
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        view.setPadding(0, mini(28), 0, 0);
        return view;
    }

    private View notifications() {
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(mini(14), mini(120), mini(14), 0);
        for (int i = 0; i < 2; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, mini(40));
            params.bottomMargin = mini(6);
            list.addView(shape(0x59FFFFFF, mini(12)), params);
        }
        return list;
    }

    private GridLayout grid(int rows, int columns, int sizeDp, int color, boolean keys) {
        GridLayout grid = new GridLayout(getContext());
        grid.setRowCount(rows);
        grid.setColumnCount(columns);
        for (int i = 0; i < rows * columns; i++) {
            View cell = shape(color, mini(sizeDp / 2));
            // BouncerEffect reconoce las teclas por ser pulsables, igual que en SystemUI.
            cell.setClickable(keys);
            cell.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = params.height = mini(sizeDp);
            params.setMargins(mini(6), mini(6), mini(6), mini(6));
            grid.addView(cell, params);
        }
        return grid;
    }

    private View shape(int color, int radius) {
        View view = new View(getContext());
        view.setBackground(disc(color, radius));
        return view;
    }

    private static Drawable disc(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(radius);
        return background;
    }

    private static LayoutParams matchParent() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    }

    private static LayoutParams centered() {
        return new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
    }

    /** Medidas del móvil en miniatura, que crecen con él. */
    private int mini(int value) {
        return Math.round(value * zoom * getResources().getDisplayMetrics().density);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class RippleLayer extends View {
        RippleEffect.Params params;
        float progress = 1f;
        int accent = ACCENT;

        RippleLayer(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (params == null) return;
            params.draw(canvas, progress, getWidth() / 2f, getHeight() * 0.82f,
                    getWidth(), getHeight(), accent);
        }
    }
}
