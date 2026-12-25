package dev.sysuitweaks.hook;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import dev.sysuitweaks.pill.PlayerCard;
import dev.sysuitweaks.pill.Track;

/**
 * Coloca los controles que se abren desde la píldora: justo encima del icono de la huella, por
 * delante de las notificaciones y por detrás del PIN.
 */
final class PlayerSheet {
    private static final int OPEN_MS = 300;
    private static final int MARGIN_DP = 16;
    private static final int GAP_DP = 12;
    private static final int MAX_WIDTH_DP = 420;

    private final ViewGroup root;
    private final ViewGroup window;
    private final PlayerCard card;
    private ValueAnimator animator;
    private boolean open;
    /** 0 cerrado, 1 abierto. */
    private float progress;

    /** @param root keyguard_root_view, que ocupa toda la ventana */
    PlayerSheet(ViewGroup root, View notifications, PlayerCard.Listener listener) {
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

    void setSettings(Bundle settings) {
        card.setSettings(settings);
    }

    void setTrack(Track track) {
        if (track == null) setOpen(false); else card.setTrack(track);
    }

    float progress() {
        return progress;
    }

    void setOpen(boolean open) {
        if (this.open == open) return;
        this.open = open;
        if (animator != null) animator.cancel();
        if (open) card.setVisibility(View.VISIBLE);
        animator = ValueAnimator.ofFloat(progress, open ? 1f : 0f);
        animator.setDuration(OPEN_MS);
        animator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            if (progress == 0f && !this.open) card.setVisibility(View.GONE);
            root.invalidate();
        });
        animator.start();
    }

    void remove() {
        if (animator != null) animator.cancel();
        window.removeView(card);
    }

    /** Cierra al tocar fuera. El toque sigue su curso: se puede desbloquear de una vez. */
    void onWindowTouch(MotionEvent event) {
        if (!open || event.getActionMasked() != MotionEvent.ACTION_DOWN) return;
        Rect bounds = new Rect();
        card.getHitRect(bounds);
        if (!bounds.contains((int) event.getX(), (int) event.getY())) setOpen(false);
    }

    /**
     * @param alpha visibilidad que SystemUI da al bloqueo; sin él los controles no pintan nada
     * @param lowest vistas que no se pueden tapar, de las que solo cuentan las de abajo
     */
    void follow(float alpha, View pill, View... lowest) {
        if (card.getVisibility() == View.GONE) return;
        if (alpha < 0.05f) {
            closeNow();
            return;
        }
        int width = Math.min(window.getWidth() - 2 * dp(MARGIN_DP), dp(MAX_WIDTH_DP));
        ViewGroup.LayoutParams params = card.getLayoutParams();
        if (params.width != width) {
            params.width = width;
            card.setLayoutParams(params);
        }
        int bottom = root.getHeight();
        for (View view : lowest) {
            if (view == null || view.getHeight() == 0 || view.getTop() < root.getHeight() / 2) {
                continue;
            }
            bottom = Math.min(bottom, view.getTop());
        }
        // Apaisado puede no caber: mejor tapar algo de abajo que salirse por arriba.
        float top = Math.max(dp(GAP_DP), bottom - dp(GAP_DP) - card.getHeight());
        float from = pill.getBottom() - card.getHeight();
        card.setPivotX(card.getWidth() / 2f);
        card.setPivotY(card.getHeight());
        card.setTranslationY(from + (top - from) * progress - card.getTop());
        card.setScaleX(0.6f + 0.4f * progress);
        card.setScaleY(0.6f + 0.4f * progress);
        // Hasta que se mida por primera vez no se sabe dónde va.
        card.setAlpha(card.getHeight() == 0 ? 0f : progress * alpha);
    }

    private void closeNow() {
        if (animator != null) animator.cancel();
        open = false;
        progress = 0f;
        card.setVisibility(View.GONE);
    }

    private int dp(int value) {
        return Math.round(value * root.getResources().getDisplayMetrics().density);
    }
}
