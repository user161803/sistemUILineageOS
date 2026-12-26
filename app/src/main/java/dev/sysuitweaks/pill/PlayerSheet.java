package dev.sysuitweaks.pill;

import android.graphics.Insets;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import dev.sysuitweaks.Prefs;

/**
 * Abre y cierra el reproductor en que se convierte la píldora. Va por delante de las notificaciones y
 * por detrás del PIN, y deja libre el icono de la huella para poder desbloquear con él abierto.
 */
public final class PlayerSheet {
    private static final int GAP_DP = 16;
    /** Cuanto mayor, antes se cambia la píldora por el reproductor. */
    private static final float SWAP = 4f;
    /** Parte de la pantalla que hay que bajar el dedo para cerrarlo del todo. */
    private static final float DRAG = 0.5f;
    private static final int FLING_DP = 500;

    private final ViewGroup root;
    private final ViewGroup window;
    private final PlayerCard card;
    /** 0 cerrado, 1 abierto. */
    private final Slide progress;
    private Bundle settings = Bundle.EMPTY;
    private int slowdown = 1;

    /** @param root lo que contiene la píldora; ocupa toda su ventana */
    public PlayerSheet(ViewGroup root, View notifications, PlayerCard.Listener listener) {
        this.root = root;
        window = (ViewGroup) root.getParent();
        card = new PlayerCard(root.getContext(), listener);
        card.setVisibility(View.GONE);
        card.setDrag(new PlayerCard.Drag() {
            @Override
            public void onDrag(float down) {
                progress.set(1f - Math.min(1f, down / (DRAG * window.getHeight())));
            }

            @Override
            public void onRelease(float velocity) {
                boolean fling = Math.abs(velocity) > dp(FLING_DP);
                setOpen(fling ? velocity < 0f : progress.get() > 0.6f);
            }
        });
        progress = new Slide(() -> {
            if (progress().get() == 0f && progress().target() == 0f) card.setVisibility(View.GONE);
            root.invalidate();
        });
        View below = notifications != null && notifications.getParent() == window
                ? notifications : root;
        window.addView(card, window.indexOfChild(below) + 1, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private Slide progress() {
        return progress;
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

    /** @param lyrics las de lo que suena, o {@link Lyrics#NONE} */
    public void setLyrics(Lyrics lyrics) {
        card.setLyrics(lyrics);
    }

    public void setOpen(boolean open) {
        if (open && card.getVisibility() == View.GONE) {
            card.setAlpha(0f);
            card.setVisibility(View.VISIBLE);
        }
        progress.to(open ? 1f : 0f, (long) Prefs.PILL_CARD_DURATION.get(settings) * slowdown);
        root.invalidate();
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
        if (card.getVisibility() == View.GONE) return;
        if (alpha < 0.05f) {
            closeNow();
            return;
        }
        WindowInsets insets = card.getRootWindowInsets();
        Insets bars = insets == null ? Insets.NONE : insets.getInsets(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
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
        card.setShape(progress.get(), pill.boundsInParent(), pill);
        card.setAlpha(alpha * Math.min(1f, progress.get() * SWAP));
    }

    /** Lo que queda de la píldora: el reproductor la releva nada más empezar a crecer. */
    public float pillAlpha() {
        return Math.max(0f, 1f - progress.get() * SWAP);
    }

    /** Lo que queda del bloqueo: el reproductor es translúcido, así que se tiene que ir. */
    public float behindAlpha() {
        return Math.max(0f, 1f - progress.get() * 2f);
    }

    public void closeNow() {
        progress.set(0f);
        card.setVisibility(View.GONE);
    }

    private int dp(int value) {
        return Math.round(value * root.getResources().getDisplayMetrics().density);
    }
}
