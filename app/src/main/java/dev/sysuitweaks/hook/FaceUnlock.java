package dev.sysuitweaks.hook;

import android.os.Handler;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.pill.Happening;
import dev.sysuitweaks.pill.Happening.Look;

/**
 * El reconocimiento facial de Android. Mira cuándo empieza a buscar y cómo acaba, que es lo que SystemUI ya
 * sabe, y quita el aro que dibuja alrededor de la cámara: va por encima de todo y taparía la isla.
 */
final class FaceUnlock {
    private static final String REPOSITORY =
            "com.android.systemui.deviceentry.data.repository.DeviceEntryFaceAuthRepositoryImpl";
    private static final String RING = "com.android.systemui.FaceScanningOverlay";
    /** Al poner el dedo también busca la cara, por si acaso. */
    private static final String BY_FINGER = "FACE_AUTH_TRIGGERED_UDFPS_POINTER_DOWN";
    /** Si acaba antes, ni sale: sería un parpadeo. Con el dedo, lo normal es que acabe la huella. */
    private static final long WAIT_MS = 250;
    private static final long FINGER_WAIT_MS = 900;
    private static final long KNOWN_MS = 1500;
    private static final long UNKNOWN_MS = 1200;
    /** Lo que se deja ver la señal si se desbloquea justo entonces. */
    private static final long LEAVE_MS = 250;
    /** Android se rinde a los tres segundos; por si alguna vez no avisa. */
    private static final long LOST_MS = 6000;
    /** De BiometricFaceConstants, oculta: demasiados intentos, por un rato o hasta poner el PIN. */
    private static final int LOCKED_OUT = 7;
    private static final int LOCKED_OUT_FOR_GOOD = 9;

    private final Handler handler;
    private final Consumer<Runnable> onMain;
    private final Consumer<Happening> onChange;
    private final BooleanSupplier isThere;
    private final Runnable looking = () -> tell(Look.LOOKING);
    private final Runnable over = () -> tell(null);
    private volatile boolean wanted;
    private volatile boolean byFinger;
    private Look now;

    /**
     * @param onMain lleva lo que sea al hilo principal
     * @param onChange recibe null cuando no hay nada que enseñar
     * @param isThere si la isla del bloqueo está puesta
     */
    FaceUnlock(Handler handler, Consumer<Runnable> onMain, Consumer<Happening> onChange,
            BooleanSupplier isThere) {
        this.handler = handler;
        this.onMain = onMain;
        this.onChange = onChange;
        this.isThere = isThere;
    }

    void install(ClassLoader loader) {
        Class<?> callback = XposedHelpers.findClass(REPOSITORY + "$faceAuthCallback$1", loader);
        Class<?> faces = XposedHelpers.findClass("android.hardware.face.FaceManager", loader);
        IslandHook.hook(loader, REPOSITORY, "requestAuthenticate", 2, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                byFinger = BY_FINGER.equals(String.valueOf(param.args[0]));
            }
        });
        after(callback, "onAuthenticationSucceeded", args -> end(Look.KNOWN));
        after(callback, "onAuthenticationFailed", args -> end(Look.UNKNOWN));
        after(callback, "onAuthenticationError", args -> {
            int code = (int) args[0];
            end(code == LOCKED_OUT || code == LOCKED_OUT_FOR_GOOD ? Look.UNKNOWN : null);
        });
        // Lo último: si algo de lo anterior falta, que no se quede buscando.
        XposedBridge.hookAllMethods(faces, "authenticate", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                for (Object arg : param.args) {
                    if (callback.isInstance(arg)) onMain.accept(FaceUnlock.this::begin);
                }
            }
        });
    }

    /** SystemUI lo dibuja en su propio hilo, y también al pedir la cara dentro de una app: ese se queda. */
    void hideRing(ClassLoader loader) {
        Class<?> ring = XposedHelpers.findClass(RING, loader);
        XposedHelpers.findField(ring, "authController");
        XposedHelpers.findAndHookMethod(ring, "enableShowProtection", boolean.class,
                new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!wanted || !isThere.getAsBoolean() || !(boolean) param.args[0]) return;
                Object prompt = XposedHelpers.getObjectField(param.thisObject, "authController");
                if (!(boolean) XposedHelpers.callMethod(prompt, "isShowing")) param.args[0] = false;
            }
        });
    }

    private void after(Class<?> type, String method, Consumer<Object[]> action) {
        if (XposedBridge.hookAllMethods(type, method, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                onMain.accept(() -> action.accept(param.args));
            }
        }).isEmpty()) throw new NoSuchMethodError(type.getName() + "." + method);
    }

    void setWanted(boolean wanted) {
        this.wanted = wanted;
        if (!wanted) end(null);
    }

    private void begin() {
        if (!wanted) return;
        forget();
        handler.postDelayed(looking, byFinger ? FINGER_WAIT_MS : WAIT_MS);
        handler.postDelayed(over, LOST_MS);
    }

    private void end(Look result) {
        forget();
        // Con el dedo puesto, si no ha llegado a verse que buscaba, no hay por qué decir que no la ha visto.
        boolean unseen = result == Look.UNKNOWN && byFinger && now != Look.LOOKING;
        if (!wanted || result == null || unseen) {
            tell(null);
            return;
        }
        tell(result);
        handler.postDelayed(over, result == Look.KNOWN ? KNOWN_MS : UNKNOWN_MS);
    }

    /** Se ha desbloqueado. */
    void leave() {
        if (now == null) {
            forget();
            return;
        }
        if (now != Look.KNOWN) {
            end(null);
            return;
        }
        handler.removeCallbacks(over);
        handler.postDelayed(over, LEAVE_MS);
    }

    private void forget() {
        handler.removeCallbacks(looking);
        handler.removeCallbacks(over);
    }

    private void tell(Look next) {
        if (now == next) return;
        now = next;
        onChange.accept(next == null ? null : Happening.face(next));
    }
}
