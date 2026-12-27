package dev.sysuitweaks.pill;

import android.graphics.Insets;
import android.os.Bundle;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Abre y cierra el reproductor en que se convierte la píldora. Va por delante de las notificaciones y
 * por detrás del PIN, y deja libre el icono de la huella para poder desbloquear con él abierto.
 */
public final class PlayerSheet {
    private static final int GAP_DP = 16;
    /** Cuanto mayor, antes se cambia la píldora por el reproductor. */
    private static final float SWAP = 8f;
    /** El plasma es opaco: si se cruzaran despacio se vería lo de detrás. */
    private static final float SOONER = 4f;
    private static final int FLING_DP = 500;
    private static final float CLOSED = 0.005f;
    /** Lo que encoge la píldora cuando el reproductor se cierra lanzado, y como mucho. */
    private static final float SQUASH = 1.5f;
    private static final float SQUASHED = 0.92f;

    private final ViewGroup root;
    private final ViewGroup window;
    private final PlayerCard card;
    /** 0 cerrado, 1 abierto. Al cerrarse lanzado baja un poco de 0. */
    private final Glide progress = new Glide(this::changed, 1f / 2000);
    /** Lo que recorre su borde de arriba, que es el que lleva el dedo. */
    private float travel;
    private float grabbed;
    private Bundle settings = Bundle.EMPTY;
    private int slowdown = 1;
    private final Pulse pulse;

    /** @param root lo que contiene la píldora; ocupa toda su ventana */
    public PlayerSheet(ViewGroup root, View notifications, PlayerCard.Listener listener) {
        this.root = root;
        window = (ViewGroup) root.getParent();
        card = new PlayerCard(root.getContext(), listener);
        card.setVisibility(View.GONE);
        card.setDrag(new PlayerCard.Drag() {
            @Override
            public boolean isMoving() {
                return progress.isMoving();
            }

            @Override
            public void onGrab() {
                grab();
            }

            @Override
            public void onDrag(float down) {
                drag(down);
            }

            @Override
            public void onRelease(float velocity) {
                release(velocity);
            }
        });
        pulse = new Pulse(card);
        View below = notifications != null && notifications.getParent() == window
                ? notifications : root;
        window.addView(card, window.indexOfChild(below) + 1, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** TalkBack lo dice al abrirse, y se mete dentro. */
    public void setSpokenTitle(String title) {
        card.setAccessibilityPaneTitle(title);
    }

    private void changed() {
        // Al final del recorrido ya solo se ve la píldora, y no puede quedarse con los toques.
        if (progress.get() < CLOSED && progress.target() == 0f) card.setVisibility(View.GONE);
        root.invalidate();
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        card.setSettings(settings);
    }

    /** @param slowdown 1 para la velocidad real */
    public void setSlowdown(int slowdown) {
        this.slowdown = slowdown;
    }

    public void setTrack(Track track) {
        if (track == null) setOpen(false); else card.setTrack(track);
    }

    /** @param scenery lo que hay detrás del todo, o null si no se sabe */
    public void setScenery(Scenery scenery) {
        card.setScenery(scenery);
    }

    /** @param lyrics las de lo que suena, o {@link Lyrics#NONE} */
    public void setLyrics(Lyrics lyrics) {
        card.setLyrics(lyrics);
    }

    public void setOpen(boolean open) {
        if (open) show();
        // Abierto ocupa la pantalla entera: ahí un rebote no se vería, solo tardaría más.
        progress.bounceTo(open ? 1f : 0f, millis(), open ? 1f : motion().settling());
        root.invalidate();
    }

    private void show() {
        if (card.getVisibility() != View.GONE) return;
        card.setAlpha(0f);
        card.setVisibility(View.VISIBLE);
    }

    private Motion motion() {
        return Prefs.MOTION.get(settings);
    }

    private float millis() {
        return (float) Prefs.PILL_CARD_DURATION.get(settings) * slowdown;
    }

    /** Lo coge el dedo, esté como esté: aún cerrado, abierto o a medio camino. */
    public void grab() {
        progress.stop();
        grabbed = Math.max(0f, progress.get());
        pulse.start(grabbed > 0.5f);
    }

    /** @param down lo que ha bajado el dedo desde que lo cogió; negativo si ha subido */
    public void drag(float down) {
        float next = Math.max(0f, Math.min(1f, grabbed - down / travel()));
        if (next > 0f) show();
        progress.set(next);
        pulse.at(next > 0.5f);
    }

    /** @param velocity hacia abajo, en píxeles por segundo */
    public void release(float velocity) {
        float speed = -velocity / travel();
        boolean fling = Math.abs(velocity) > dp(FLING_DP);
        boolean open = fling ? velocity < 0f : Glide.landing(progress.get(), speed) > 0.5f;
        if (open) show();
        progress.throwTo(open ? 1f : 0f, speed, millis(), open ? 1f
                : fling ? motion().damping(Glide.THROWN) : motion().settling());
        root.invalidate();
    }

    private float travel() {
        return travel > 0f ? travel : Math.max(1, window.getHeight());
    }

    public boolean isMoving() {
        return progress.isMoving();
    }

    public boolean isOpen() {
        return progress.target() > 0f;
    }

    public void remove() {
        progress.set(0f);
        window.removeView(card);
    }

    /**
     * @param alpha visibilidad que SystemUI da al bloqueo; sin él el reproductor no pinta nada
     * @param fingerprint icono de la huella o del candado
     */
    public void follow(float alpha, PillView pill, View fingerprint) {
        travel = pill.getY();
        if (card.getVisibility() == View.GONE) return;
        if (alpha < 0.05f) {
            closeNow();
            return;
        }
        WindowInsets insets = card.getRootWindowInsets();
        Insets bars = insets == null ? Insets.NONE : insets.getInsets(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        RoundedCorner corner = insets == null ? null
                : insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT);
        card.setScreenCorner(corner == null ? 0 : corner.getRadius());
        boolean low = fingerprint != null && fingerprint.getHeight() > 0
                && fingerprint.getTop() >= root.getHeight() / 2;
        int bottom = low ? window.getHeight() - fingerprint.getTop() : dp(GAP_DP);
        card.setSpace(bars.top + dp(GAP_DP / 2), bottom + dp(GAP_DP));
        card.setLyricsSpace(low ? fingerprint.getBottom() + dp(GAP_DP / 2) : 0,
                low ? window.getHeight() - bars.bottom - dp(GAP_DP / 2) : 0);
        card.setFingerprint(low ? fingerprint : null);
        // Hasta que se mida no se sabe dónde va nada. Una vez a la vista ya no se esconde: algo que se
        // recoloque dentro lo haría parpadear.
        if (card.getHeight() == 0 || card.getAlpha() == 0f && card.isLayoutRequested()) {
            card.setAlpha(0f);
            return;
        }
        card.setShape(shown(), pill);
        card.setAlpha(alpha * Math.min(1f, shown() * SWAP * (pill.flows() ? SOONER : 1f)));
    }

    private float shown() {
        return Math.max(0f, Math.min(1f, progress.get()));
    }

    /** Lo que queda de la píldora: el reproductor la releva nada más empezar a crecer. */
    public float pillAlpha() {
        return Math.max(0f, 1f - shown() * SWAP);
    }

    /** Lo que queda del bloqueo: el reproductor es translúcido, así que se tiene que ir. */
    public float behindAlpha() {
        return Math.max(0f, 1f - shown() * 2f);
    }

    /** 0..1, lo lejos que se va el bloqueo mientras tanto. */
    public float depth() {
        return Math.min(1f, shown() * 2f);
    }

    /** Tamaño de la píldora: acusa el golpe cuando el reproductor le cae encima. */
    public float pillScale() {
        return Math.max(SQUASHED, 1f + SQUASH * Math.min(0f, progress.get()));
    }

    public void closeNow() {
        progress.set(0f);
        card.setVisibility(View.GONE);
    }

    private int dp(int value) {
        return Math.round(value * root.getResources().getDisplayMetrics().density);
    }
}
