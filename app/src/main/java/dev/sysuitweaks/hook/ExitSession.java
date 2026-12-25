package dev.sysuitweaks.hook;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.Pose;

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
    private final ExitEffect.Params params;
    private final Pose.Base clockBase;
    private final Pose.Base notificationsBase;
    private final Pose clockPose = new Pose();
    private final Pose notificationsPose = new Pose();
    private final AlphaHold clockAlpha;
    private final AlphaHold stackAlpha;
    private final List<AlphaHold> steady = new ArrayList<>();
    private Runnable timeout;
    private boolean started;
    private boolean released;
    private static ExitSession running;

    /** @return null si la pantalla de bloqueo no está a la vista (p. ej. tapada por el PIN) */
    static ExitSession create(View root, ExitEffect.Params params) {
        View clock = find(root, "keyguard_root_view");
        View notifications = find(root, "shared_notification_container");
        View stack = find(root, "notification_stack_scroller");
        if (clock == null || notifications == null) {
            Main.log("no se encuentran las vistas del bloqueo; se usa la animación original");
            return null;
        }
        if (!clock.isShown() || clock.getAlpha() < 0.1f) return null;
        return new ExitSession(root, clock, notifications, stack, params);
    }

    private ExitSession(View root, View clock, View notifications, View stack,
            ExitEffect.Params params) {
        this.root = root;
        this.params = params;
        clockBase = new Pose.Base(clock);
        notificationsBase = new Pose.Base(notifications);
        clockAlpha = new AlphaHold(clock);
        stackAlpha = stack == null ? null : new AlphaHold(stack);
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
        running = this;
        root.getViewTreeObserver().addOnPreDrawListener(this);
        root.postDelayed(timeout, TIMEOUT_MS + 2 * duration);
        root.invalidate();
    }

    void setProgress(float p) {
        if (released) return;
        started = true;
        params.pose(p, false, root.getWidth(), root.getHeight(), clockPose);
        params.pose(p, true, root.getWidth(), root.getHeight(), notificationsPose);
        root.invalidate();
    }

    static boolean isRunning() {
        return running != null;
    }

    /** Si el contenido del bloqueo aún se distingue. */
    boolean isVisible() {
        return !released && (!started || clockPose.alpha > 0f || notificationsPose.alpha > 0f);
    }

    @Override
    public boolean onPreDraw() {
        if (released) return true;
        // Antes de arrancar, las poses están en reposo y esto solo mantiene todo visible.
        clockAlpha.write(clockPose.alpha);
        if (stackAlpha != null) stackAlpha.write(notificationsPose.alpha);
        for (AlphaHold hold : steady) hold.write(1f);
        if (started) {
            clockBase.transform(clockPose);
            notificationsBase.transform(notificationsPose);
        }
        return true;
    }

    /** Devuelve todo a SystemUI. Se puede llamar más de una vez. */
    void release() {
        if (released) return;
        released = true;
        if (running == this) running = null;
        root.removeCallbacks(timeout);
        root.getViewTreeObserver().removeOnPreDrawListener(this);
        clockAlpha.restore();
        if (stackAlpha != null) stackAlpha.restore();
        for (AlphaHold hold : steady) hold.restore();
        clockBase.restoreTransform();
        notificationsBase.restoreTransform();
    }
}
