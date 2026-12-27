package dev.sysuitweaks.hook;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.PowerCard;

/**
 * El menú de apagado, con el material de la isla. Las acciones y sus vistas las pone Android. Cuando lo abre
 * el botón de encendido lo anima él mismo, fundiéndolo y apartándolo unos píxeles: eso se cambia entero.
 * Desde los ajustes rápidos crece del botón que se ha tocado, y así se queda.
 */
final class PowerHook {
    private static final String PACKAGE = "com.android.systemui.globalactions.";
    private static final int BLUR_DP = 28;
    /** Desenfocado ya se distingue bien: con menos sombra se ve lo que hay detrás. */
    private static final float DIM_WITH_BLUR = 0.38f;

    private final Map<View, PowerCard> cards = new HashMap<>();
    private Bundle settings = Bundle.EMPTY;
    private boolean broken;

    void install(ClassLoader loader) {
        XposedHelpers.findAndHookMethod(PACKAGE + "GlobalActionsLayout", loader, "updateList",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        guard(() -> dress(((View) param.thisObject).findViewById(android.R.id.list)));
                    }
                });
        Main.onSettingsChanged(() -> settings = Main.prefs());
        try {
            moveInOurWay(loader);
        } catch (Throwable t) {
            Main.log("power menu without: coming out of the edge", t);
        }
        try {
            dressSubmenu(loader);
        } catch (Throwable t) {
            Main.log("power menu without: its submenus", t);
        }
    }

    private void moveInOurWay(ClassLoader loader) {
        Class<?> menu = XposedHelpers.findClass(
                PACKAGE + "GlobalActionsDialogLite$ActionsDialogLiteDelegate", loader);
        if (XposedBridge.hookAllMethods(menu, "startAnimation", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                Dialog dialog = (Dialog) param.args[0];
                PowerCard card = cards.get(dialog.findViewById(android.R.id.list));
                // Sin animaciones, o con uno que no se ha vestido, lo de siempre.
                if (card == null || broken || !ValueAnimator.areAnimatorsEnabled()) return;
                boolean enters = (boolean) param.args[1];
                Runnable end = (Runnable) param.args[2];
                if (guard(() -> {
                    if (enters) enter(dialog, card);
                    else card.leave(end == null ? () -> { } : end);
                })) param.setResult(null);
            }
        }).isEmpty()) throw new NoSuchMethodError("startAnimation");
    }

    /** Los de apagar y de reiniciar: una ventana más pequeña, con acciones iguales. */
    private void dressSubmenu(ClassLoader loader) {
        Class<?> maker = XposedHelpers.findClass(PACKAGE + "GlobalActionsPowerDialog", loader);
        if (XposedBridge.hookAllMethods(maker, "create", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.getResult() instanceof Dialog dialog)) return;
                guard(() -> {
                    ViewGroup content = dialog.findViewById(android.R.id.content);
                    PowerCard card = dress((ViewGroup) content.getChildAt(0));
                    if (card == null) return;
                    card.fitsItsWindow();
                    // Android le pone el mismo fondo a la ventana, que asomaría por las esquinas.
                    dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                    if (ValueAnimator.areAnimatorsEnabled()) card.sprout(60);
                });
            }
        }).isEmpty()) throw new NoSuchMethodError("GlobalActionsPowerDialog.create");
    }

    /** Un fallo aquí devuelve el de Android; nunca debe tumbar SystemUI, ni dejar sin apagar el móvil. */
    private boolean guard(Runnable action) {
        if (broken) return false;
        try {
            action.run();
            return true;
        } catch (Throwable t) {
            broken = true;
            Main.log("the power menu has failed and is Android's again", t);
            for (PowerCard card : cards.values()) {
                try {
                    card.undress();
                } catch (Throwable ignored) {
                    // Ya se ha registrado el fallo original.
                }
            }
            cards.clear();
            return false;
        }
    }

    /** @return null si no toca */
    private PowerCard dress(ViewGroup list) {
        if (!Prefs.POWER_ENABLED.get(settings)) return null;
        PowerCard card = cards.get(list);
        if (card == null) {
            card = new PowerCard(list);
            cards.put(list, card);
            // Android hace uno nuevo cada vez que se abre.
            list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {}

                @Override
                public void onViewDetachedFromWindow(View view) {
                    PowerCard gone = cards.remove(view);
                    if (gone != null) gone.settle();
                }
            });
        }
        card.dress(settings);
        return card;
    }

    private void enter(Dialog dialog, PowerCard card) {
        Window window = dialog.getWindow();
        View screen = window.getDecorView();
        boolean blurs = Prefs.POWER_BLUR.get(settings) && screen.getContext()
                .getSystemService(WindowManager.class).isCrossWindowBlurEnabled();
        float usual = window.getAttributes().dimAmount;
        float dim = blurs ? Math.min(usual, DIM_WITH_BLUR) : usual;
        int radius = blurs
                ? Math.round(BLUR_DP * screen.getResources().getDisplayMetrics().density) : 0;
        if (blurs) window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        card.enter(screen, screen.getDisplay() == null ? 0 : screen.getDisplay().getRotation(),
                new PowerCard.Veil() {
                    private int shown = -1;

                    @Override
                    public void set(float amount) {
                        // Cada cambio es una vuelta por el gestor de ventanas: solo los que se notan.
                        int step = Math.round(40 * amount);
                        if (step == shown) return;
                        shown = step;
                        WindowManager.LayoutParams params = window.getAttributes();
                        params.dimAmount = dim * step / 40f;
                        params.setBlurBehindRadius(radius * step / 40);
                        try {
                            window.setAttributes(params);
                        } catch (IllegalArgumentException e) {
                            // Se acaba de cerrar: ya no hay nada que oscurecer.
                        }
                    }
                }, blurs);
    }
}
