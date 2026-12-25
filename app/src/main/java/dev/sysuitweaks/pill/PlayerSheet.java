package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import dev.sysuitweaks.Prefs;

/**
 * Coloca los controles en que se convierte la píldora: en su sitio, debajo del icono de la huella, o
 * encima si no caben. Van por delante de las notificaciones y por detrás del PIN.
 */
public final class PlayerSheet {
    private static final int MARGIN_DP = 12;
    private static final int MIN_GAP_DP = 4;
    private static final int GAP_DP = 12;
    private static final int MAX_WIDTH_DP = 420;
    /** Cuanto mayor, antes se cambia la píldora por el panel. */
    private static final float SWAP = 4f;

    private final ViewGroup root;
    private final ViewGroup window;
    private final PlayerCard card;
    private ValueAnimator animator;
    private boolean open;
    /** 0 cerrado, 1 abierto. */
    private float progress;
    private boolean coversShortcuts;
    private Bundle settings = Bundle.EMPTY;
    private int slowdown = 1;

    /** @param root lo que contiene la píldora; ocupa toda su ventana */
    public PlayerSheet(ViewGroup root, View notifications, PlayerCard.Listener listener) {
        this.root = root;
        window = (ViewGroup) root.getParent();
        card = new PlayerCard(root.getContext(), listener);
        card.setVisibility(View.GONE);
        View below = notifications != null && notifications.getParent() == window
                ? notifications : root;
        window.addView(card, window.indexOfChild(below) + 1, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));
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

    public void setOpen(boolean open) {
        if (this.open == open) return;
        this.open = open;
        if (animator != null) animator.cancel();
        if (open) card.setVisibility(View.VISIBLE);
        animator = ValueAnimator.ofFloat(progress, open ? 1f : 0f);
        animator.setDuration((long) Prefs.PILL_CARD_DURATION.get(settings) * slowdown);
        animator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            if (progress == 0f && !this.open) card.setVisibility(View.GONE);
            root.invalidate();
        });
        animator.start();
    }

    public void remove() {
        if (animator != null) animator.cancel();
        window.removeView(card);
    }

    /** Cierra al tocar fuera. El toque sigue su curso: se puede desbloquear de una vez. */
    public void onWindowTouch(MotionEvent event) {
        if (!open || event.getActionMasked() != MotionEvent.ACTION_DOWN) return;
        Rect bounds = new Rect();
        card.getHitRect(bounds);
        if (!bounds.contains((int) event.getX(), (int) event.getY())) setOpen(false);
    }

    /**
     * @param alpha visibilidad que SystemUI da al bloqueo; sin él los controles no pintan nada
     * @param fingerprint icono de la huella o del candado
     */
    public void follow(float alpha, PillView pill, View fingerprint, View start) {
        coversShortcuts = false;
        if (card.getVisibility() == View.GONE) return;
        if (alpha < 0.05f) {
            closeNow();
            return;
        }
        int width = Math.round(Prefs.PILL_CARD_WIDTH.percent(settings)
                * Math.min(window.getWidth() - 2 * dp(MARGIN_DP), dp(MAX_WIDTH_DP)));
        ViewGroup.LayoutParams params = card.getLayoutParams();
        if (params.width != width) {
            params.width = width;
            card.setLayoutParams(params);
        }
        int height = card.getHeight();
        // Hasta que se mida por primera vez no se sabe dónde va.
        if (height == 0) {
            card.setAlpha(0f);
            return;
        }

        boolean hasIcon = isLow(fingerprint);
        int free = root.getHeight() - height - (hasIcon ? fingerprint.getBottom() : 0);
        float top;
        if (free >= 2 * dp(MIN_GAP_DP)) {
            // Donde está la píldora, tapando los atajos.
            coversShortcuts = true;
            top = root.getHeight() - height - Math.min(dp(MARGIN_DP), free / 2f);
        } else {
            // No cabe debajo de la huella: encima. Apaisado puede no caber tampoco, y entonces
            // mejor tapar algo de abajo que salirse por arriba.
            int bottom = Math.min(hasIcon ? fingerprint.getTop() : root.getHeight(),
                    isLow(start) ? start.getTop() : root.getHeight());
            top = Math.max(dp(GAP_DP), bottom - dp(GAP_DP) - height);
        }

        // Crece desde la píldora, que al empezar tiene que caer dentro.
        RectF from = pill.boundsInParent();
        float first = Math.max(from.bottom - height, Math.min(from.top, top));
        float y = first + (top - first) * progress;
        card.setTranslationY(y - card.getTop());
        from.offset(-card.getLeft(), -y);
        card.setShape(progress, from, pill);
        card.setAlpha(alpha * Math.min(1f, progress * SWAP));
    }

    /** Lo que queda de la píldora: el panel la releva nada más empezar a crecer. */
    public float pillAlpha() {
        return Math.max(0f, 1f - progress * SWAP);
    }

    /** El panel es translúcido, así que los atajos que tapa se tienen que ir. */
    public float shortcutsAlpha() {
        return coversShortcuts ? Math.max(0f, 1f - progress * 2f) : 1f;
    }

    private boolean isLow(View view) {
        return view != null && view.getHeight() > 0 && view.getTop() >= root.getHeight() / 2;
    }

    public void closeNow() {
        if (animator != null) animator.cancel();
        open = false;
        progress = 0f;
        card.setVisibility(View.GONE);
    }

    private int dp(int value) {
        return Math.round(value * root.getResources().getDisplayMetrics().density);
    }
}
