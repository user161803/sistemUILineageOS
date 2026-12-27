package dev.sysuitweaks.pill;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * La tarjeta del menú de apagado. Las vistas, lo que hay y lo que hace cada cosa son de Android: aquí se le
 * cambia el fondo, y se mueve. Sale como una gota del borde donde está el botón de encendido, llega a su
 * sitio y se abre; al irse, vuelve por donde ha venido.
 */
public final class PowerCard {
    /** Lo de detrás: se desenfoca y se oscurece. */
    public interface Veil {
        /** @param amount 0 nada, 1 del todo */
        void set(float amount);
    }

    /** Sin desenfoque detrás se transparentarían las letras de otra cosa. */
    private static final float LEAST_OPACITY = 0.92f;
    private static final float CORNER_DP = 44f;
    private static final float LEAST_CORNER_DP = 14f;
    private static final int SHADE_DP = 22;
    private static final float DROP_DP = 52f;
    /** A qué altura está el botón de encendido de un Pixel, con el móvil de pie. */
    private static final float BUTTON_AT = 0.31f;
    /** Sale pegada al borde: hasta dónde estira el cuello, y en qué parte del viaje se suelta y se recoge. */
    private static final float NECK_DP = 34f;
    private static final float NECK_THIN = 0.2f;
    private static final float NECK_FLARE_DP = 26f;
    private static final float NECK_SLOPE = 0.2f;
    private static final float LETS_GO = 0.5f;
    private static final float GONE = 0.82f;
    private static final int COME_MS = 470;
    private static final float COME_BOUNCE = 0.8f;
    private static final int OPEN_WAIT_MS = 50;
    private static final int OPEN_MS = 520;
    private static final float OPEN_BOUNCE = 0.74f;
    private static final int SPROUT_WAIT_MS = 130;
    private static final int SPROUT_EACH_MS = 34;
    private static final int VEIL_MS = 380;
    private static final int LEAVE_MS = 280;
    /** Primero se encoge, y así el borde se la traga entera. */
    private static final float SHRINKS_FIRST = 0.7f;

    private final ViewGroup view;
    /** El de Android, para devolvérselo. */
    private final Drawable stock;
    private final Back back = new Back();
    private final Surface surface;
    private final Outline outline;
    private final List<PowerButton> buttons = new ArrayList<>();
    /** 0 en el borde, 1 en su sitio. */
    private final Glide out = new Glide(this::arrange, 1f / 500);
    /** 0 una gota, 1 del todo abierta. */
    private final Glide open = new Glide(this::arrange, 1f / 500);
    private final Glide veiled = Glide.fraction(this::arrange);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final Matrix group = new Matrix();
    private final Plasma neck = new Plasma();
    private final Path whole = new Path();
    private final Path blob = new Path();
    /** El borde del que sale, medido desde la tarjeta, o null si ya ha llegado. */
    private Plasma.Edge edge;
    private float edgeAt;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private TileLook look;
    private int around;
    private Veil veil;
    private boolean blurred;
    private View screen;
    private int rotation;
    private int slowdown = 1;
    private boolean fits;

    /** @param view la de Android que lleva el fondo y, dentro, las acciones */
    public PowerCard(ViewGroup view) {
        this.view = view;
        stock = view.getBackground();
        surface = new Surface(view);
        outline = new Outline(view);
        out.set(1f);
        open.set(1f);
        // Antes de medirse no se sabe de dónde sale, y al girar cambia.
        view.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, h) -> arrange());
    }

    /** Su ventana mide lo mismo que ella: la sombra saldría cortada por las esquinas. */
    public void fitsItsWindow() {
        fits = true;
    }

    /** Se puede repetir: Android rehace las acciones cuando cambia alguna. */
    public void dress(Bundle settings) {
        this.settings = settings;
        motion = Prefs.MOTION.get(settings);
        surface.setSettings(settings);
        outline.setSettings(settings);
        boolean dark = (view.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        look = TileLook.of(view.getContext(), settings, dark);
        around = Outline.color(view.getContext(), settings, look.on(), false, look.ink());
        back.setCornerRadii(null);
        if (view.getBackground() != back) view.setBackground(back);
        // La sombra de Android sería la de la tarjeta entera, aunque aún sea una gota.
        view.setOutlineProvider(null);
        // La gota sale de fuera de ella, y la sombra se le sale siempre.
        for (ViewGroup up = view; up != null;
                up = up.getParent() instanceof ViewGroup parent ? parent : null) {
            up.setClipChildren(false);
            up.setClipToPadding(false);
        }
        buttons.clear();
        for (int i = 0; i < view.getChildCount(); i++) {
            View item = view.getChildAt(i);
            if (!(item.findViewById(android.R.id.icon) instanceof ImageView icon)
                    || !(item.findViewById(android.R.id.message) instanceof TextView label)) continue;
            PowerButton button = new PowerButton(item, icon, label, this::arrange);
            button.dress(look, motion, Prefs.PILL_CORNERS.percent(settings));
            buttons.add(button);
        }
        arrange();
    }

    /** Lo deja todo como lo tenía Android. */
    public void undress() {
        if (veil != null) veil.set(0f);
        settle();
        view.setBackground(stock);
        view.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        for (PowerButton button : buttons) button.leave();
    }

    /** Para verla más despacio en la vista previa. */
    public void setSlowdown(int slowdown) {
        this.slowdown = slowdown;
    }

    /**
     * @param screen la que ocupa toda la pantalla
     * @param rotation la de la pantalla, que dice en qué borde queda el botón
     * @param blurs si ese velo desenfoca
     */
    public void enter(View screen, int rotation, Veil veil, boolean blurs) {
        this.screen = screen;
        this.rotation = rotation;
        this.veil = veil;
        blurred = blurs;
        out.set(0f);
        open.set(0f);
        veiled.set(0f);
        float pace = pace();
        out.bounceTo(1f, COME_MS * pace, motion.damping(COME_BOUNCE));
        veiled.springTo(1f, VEIL_MS * pace);
        handler.postDelayed(() -> open.bounceTo(1f, OPEN_MS * pace, motion.damping(OPEN_BOUNCE)),
                (long) (OPEN_WAIT_MS * pace));
        sprout(SPROUT_WAIT_MS);
    }

    /** Solo lo de dentro, una cosa detrás de otra: para quien ya se abra de otra manera. */
    public void sprout(int wait) {
        float pace = pace();
        for (int i = 0; i < buttons.size(); i++) {
            PowerButton button = buttons.get(i);
            button.hide();
            handler.postDelayed(button::sprout, (long) ((wait + i * SPROUT_EACH_MS) * pace));
        }
    }

    /** @param end se llama siempre, una vez, cuando ya no se ve */
    public void leave(Runnable end) {
        handler.removeCallbacksAndMessages(null);
        float pace = Math.min(1f, motion.pace()) * slowdown;
        open.springTo(0f, SHRINKS_FIRST * LEAVE_MS * pace);
        out.springTo(0f, LEAVE_MS * pace);
        veiled.springTo(0f, LEAVE_MS * pace);
        handler.postDelayed(() -> {
            try {
                settle();
            } finally {
                end.run();
            }
        }, (long) (LEAVE_MS * pace));
    }

    private float pace() {
        return motion.pace() * slowdown;
    }

    /** Deja de moverse, donde esté, y suelta lo de detrás. */
    public void settle() {
        veil = null;
        handler.removeCallbacksAndMessages(null);
        for (Glide glide : new Glide[] {out, open, veiled}) glide.stop();
        for (PowerButton button : buttons) button.settle();
    }

    public boolean isMoving() {
        for (Glide glide : new Glide[] {out, open, veiled}) {
            if (glide.isMoving()) return true;
        }
        for (PowerButton button : buttons) {
            if (button.isMoving()) return true;
        }
        return false;
    }

    /** Dónde va la tarjeta ahora, y lo de dentro con ella. */
    private void arrange() {
        if (veil != null) veil.set(Blob.clamp(veiled.get()));
        float wide = view.getWidth();
        float high = view.getHeight();
        if (wide == 0f || high == 0f) return;
        float there = out.get();
        float opened = Math.max(0f, open.get());
        float drop = dp(DROP_DP);
        float width = drop + (wide - drop) * opened;
        float height = drop + (high - drop) * opened;
        float x = wide / 2f;
        float y = high / 2f;
        edge = null;
        if (screen != null && there != 1f) {
            float left = 0f;
            float top = 0f;
            for (View up = view; up != screen; up = (View) up.getParent()) {
                left += up.getLeft();
                top += up.getTop();
                if (!(up.getParent() instanceof View)) break;
            }
            // Fuera del todo: la gota asoma al empezar a moverse.
            x += (1f - there) * (startX(drop) - left - x);
            y += (1f - there) * (startY(drop) - top - y);
            switch (rotation) {
                case android.view.Surface.ROTATION_90 -> { } // Arriba, donde no se estira nada.
                case android.view.Surface.ROTATION_180 -> stick(Plasma.Edge.LEFT, -left);
                case android.view.Surface.ROTATION_270 ->
                        stick(Plasma.Edge.BOTTOM, screen.getHeight() - top);
                default -> stick(Plasma.Edge.RIGHT, screen.getWidth() - left);
            }
        }
        shape.set(x - width / 2f, y - height / 2f, x + width / 2f, y + height / 2f);
        float scale = Math.min(width / wide, height / high);
        group.setScale(scale, scale);
        group.postTranslate(x - scale * wide / 2f, y - scale * high / 2f);
        float inside = Blob.clamp((opened - 0.35f) / 0.4f);
        for (PowerButton button : buttons) button.place(group, inside);
        view.invalidate();
    }

    private void stick(Plasma.Edge edge, float at) {
        this.edge = edge;
        edgeAt = at;
    }

    /**
     * Lo que la une al borde, según lo lejos que esté: primero la envuelve, luego se estira y adelgaza, y
     * al soltarse vuelve al borde.
     *
     * @return si hay algo que pintar en {@link #neck}
     */
    private boolean stretch() {
        float back = Blob.clamp((out.get() - LETS_GO) / (GONE - LETS_GO));
        if (edge == null || back == 1f) return false;
        float gap = switch (edge) {
            case LEFT -> shape.left - edgeAt;
            case RIGHT -> edgeAt - shape.right;
            case BOTTOM -> edgeAt - shape.bottom;
        };
        boolean upright = edge != Plasma.Edge.BOTTOM;
        float across = upright ? shape.width() : shape.height();
        float half = (upright ? shape.height() : shape.width()) / 2f;
        float far = Blob.clamp(gap / dp(NECK_DP));
        // Llega hasta dentro de ella, para que se fundan.
        neck.depth = gap <= 0f ? 0.6f * (across + gap)
                : Math.min(gap, dp(NECK_DP)) + Math.min(across / 3f, dp(12));
        neck.depth *= 1f - back * back * (3f - 2f * back);
        if (neck.depth < 1f) return false;
        float thin = 1f - (1f - NECK_THIN) * (float) Math.sqrt(far);
        float middle = upright ? shape.centerY() : shape.centerX();
        neck.from = middle - thin * half;
        neck.to = middle + thin * half;
        neck.corner = thin * half;
        neck.flare = dp(NECK_FLARE_DP);
        neck.slope = NECK_SLOPE + (neck.softest() - NECK_SLOPE) * back;
        neck.bulge = 0f;
        neck.bulgeAt = middle;
        neck.beyond = dp(2);
        neck.pour(edge, edgeAt);
        return true;
    }

    private float startX(float drop) {
        return switch (rotation) {
            case android.view.Surface.ROTATION_90 -> BUTTON_AT * screen.getWidth();
            case android.view.Surface.ROTATION_180 -> -drop;
            case android.view.Surface.ROTATION_270 -> (1f - BUTTON_AT) * screen.getWidth();
            default -> screen.getWidth() + drop;
        };
    }

    private float startY(float drop) {
        return switch (rotation) {
            case android.view.Surface.ROTATION_90 -> -drop;
            case android.view.Surface.ROTATION_180 -> (1f - BUTTON_AT) * screen.getHeight();
            case android.view.Surface.ROTATION_270 -> screen.getHeight() + drop;
            default -> BUTTON_AT * screen.getHeight();
        };
    }

    private float dp(float value) {
        return value * view.getResources().getDisplayMetrics().density;
    }

    private final class Back extends Loan {
        @Override
        float corner() {
            return dp(Math.max(LEAST_CORNER_DP, CORNER_DP * Prefs.PILL_CORNERS.percent(settings)));
        }

        @Override
        void paint(Canvas canvas, RectF bounds, float corner, float strength) {
            // Al abrirse desde los ajustes rápidos es Android quien la hace crecer.
            boolean mine = bounds.width() == view.getWidth() && bounds.height() == view.getHeight()
                    && !shape.isEmpty();
            RectF now = mine ? shape : bounds;
            float drop = Math.min(now.width(), now.height()) / 2f;
            float round = Math.min(drop, mine
                    ? dp(DROP_DP) / 2f + (corner - dp(DROP_DP) / 2f) * Blob.clamp(open.get()) : corner);
            int color = look.off();
            float opacity = Color.alpha(color) / 255f;
            if (!blurred) opacity = Math.max(opacity, LEAST_OPACITY);
            paint.setColor(PillView.withAlpha(color | 0xFF000000, opacity * strength));
            if (mine && stretch()) {
                blob.rewind();
                blob.addRoundRect(now, round, round, Path.Direction.CW);
                whole.op(neck.path, blob, Path.Op.UNION);
                surface.shadow(canvas, whole, strength, SHADE_DP);
                canvas.drawPath(whole, paint);
                surface.edge(canvas, whole, now, strength);
                outline.draw(canvas, whole, around, strength);
                return;
            }
            if (!fits) surface.shadow(canvas, now, round, strength, SHADE_DP);
            canvas.drawRoundRect(now, round, round, paint);
            surface.edge(canvas, now, round, strength);
            outline.draw(canvas, now, round, around, strength);
        }
    }
}
