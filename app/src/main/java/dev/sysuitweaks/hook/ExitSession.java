package dev.sysuitweaks.hook;

import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.anim.ExitEffect;

/**
 * Controla el aspecto del bloqueo durante un desbloqueo.
 *
 * SystemUI desvanece por su cuenta el reloj y las notificaciones en 80-200 ms. En vez de anular
 * cada una de esas animaciones, se escribe nuestro valor justo antes de dibujar cada fotograma y
 * se recuerda el último que quiso poner SystemUI, para devolverlo al acabar.
 */
final class ExitSession implements ViewTreeObserver.OnPreDrawListener {
    /** Margen para que arranque o termine la animación antes de soltar las vistas. */
    private static final long TIMEOUT_MS = 1500;

    private static final class AlphaHold {
        final View view;
        /** Alfa al empezar: lo que se ve cuando nuestro multiplicador es 1. */
        final float start;
        /** Último valor puesto por SystemUI. */
        float system;
        float written;

        AlphaHold(View view) {
            this.view = view;
            start = system = written = view.getAlpha();
        }

        void write(float multiplier) {
            if (view.getAlpha() != written) system = view.getAlpha();
            view.setAlpha(start * multiplier);
            written = view.getAlpha();
        }

        void restore() {
            if (view.getAlpha() == written) view.setAlpha(system);
        }
    }

    private final View root;
    private final View clock;
    private final View notifications;
    private final ExitEffect style;
    private final float intensity;
    private final float clockScale;
    private final float clockY;
    private final float notificationsScale;
    private final float notificationsY;
    private final List<AlphaHold> fading = new ArrayList<>();
    private final List<AlphaHold> steady = new ArrayList<>();
    private final ExitEffect.Pose pose = new ExitEffect.Pose();
    private Runnable timeout;
    private boolean started;
    private boolean released;

    /** @return null si la pantalla de bloqueo no está a la vista (p. ej. tapada por el PIN) */
    static ExitSession create(View root, ExitEffect style, float intensity) {
        View clock = find(root, "keyguard_root_view");
        View notifications = find(root, "shared_notification_container");
        View stack = find(root, "notification_stack_scroller");
        if (clock == null || notifications == null) {
            Main.log("no se encuentran las vistas del bloqueo; se usa la animación original");
            return null;
        }
        if (!clock.isShown() || clock.getAlpha() < 0.1f) return null;
        return new ExitSession(root, clock, notifications, stack, style, intensity);
    }

    ExitSession(View root, View clock, View notifications, View stack,
            ExitEffect style, float intensity) {
        this.root = root;
        this.clock = clock;
        this.notifications = notifications;
        this.style = style;
        this.intensity = intensity;
        clockScale = clock.getScaleX();
        clockY = clock.getTranslationY();
        notificationsScale = notifications.getScaleX();
        notificationsY = notifications.getTranslationY();
        fading.add(new AlphaHold(clock));
        if (stack != null) fading.add(new AlphaHold(stack));
        // SystemUI también desvanece algunos hijos además del contenedor.
        if (clock instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                steady.add(new AlphaHold(group.getChildAt(i)));
            }
        }
    }

    private static View find(View root, String name) {
        int id = root.getResources().getIdentifier(name, "id", "com.android.systemui");
        return id == 0 ? null : root.findViewById(id);
    }

    /**
     * Mantiene el bloqueo visible hasta que arranque la animación.
     *
     * @param onTimeout red de seguridad por si SystemUI no llega a terminar el desbloqueo
     */
    void hold(long duration, Runnable onTimeout) {
        timeout = onTimeout;
        root.getViewTreeObserver().addOnPreDrawListener(this);
        root.postDelayed(timeout, TIMEOUT_MS + 2 * duration);
        root.invalidate();
    }

    void setProgress(float p) {
        if (released) return;
        started = true;
        style.pose(p, intensity, root.getHeight(), pose);
        root.invalidate();
    }

    /** Si el contenido del bloqueo aún se distingue. */
    boolean isVisible() {
        return !released && (!started || pose.alpha > 0f);
    }

    @Override
    public boolean onPreDraw() {
        if (released) return true;
        float alpha = started ? pose.alpha : 1f;
        for (AlphaHold hold : fading) hold.write(alpha);
        for (AlphaHold hold : steady) hold.write(1f);
        if (started) {
            transform(clock, clockScale * pose.scale, clockY + pose.clockY);
            transform(notifications, notificationsScale * pose.scale,
                    notificationsY + pose.notificationsY);
            if (style == ExitEffect.BLUR && pose.blur > 0f) {
                RenderEffect blur = RenderEffect.createBlurEffect(
                        pose.blur, pose.blur, Shader.TileMode.DECAL);
                clock.setRenderEffect(blur);
                notifications.setRenderEffect(blur);
            }
        }
        return true;
    }

    /** Devuelve todo a SystemUI. Se puede llamar más de una vez. */
    void release() {
        if (released) return;
        released = true;
        root.removeCallbacks(timeout);
        root.getViewTreeObserver().removeOnPreDrawListener(this);
        for (AlphaHold hold : fading) hold.restore();
        for (AlphaHold hold : steady) hold.restore();
        transform(clock, clockScale, clockY);
        transform(notifications, notificationsScale, notificationsY);
        if (style == ExitEffect.BLUR) {
            clock.setRenderEffect(null);
            notifications.setRenderEffect(null);
        }
    }

    private static void transform(View view, float scale, float y) {
        view.setScaleX(scale);
        view.setScaleY(scale);
        view.setTranslationY(y);
    }
}
