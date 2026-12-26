package dev.sysuitweaks.hook;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import dev.sysuitweaks.pill.Happening;

/** La linterna, la encienda quien la encienda. */
final class Torch extends CameraManager.TorchCallback {
    private static final int NONE = -1;

    private final CameraManager cameras;
    private final Context context;
    private final Consumer<Happening> onChange;
    /** Cada orden a la cámara tarda; en el hilo principal se vería a tirones. */
    private final ExecutorService orders = Executors.newSingleThreadExecutor();
    /** El último nivel que ha pedido el dedo y aún no se ha mandado. */
    private final AtomicInteger wanted = new AtomicInteger(NONE);
    /** La cámara que alumbra, o null. */
    private String lit;
    private int level;
    /** 1 si solo se puede encender y apagar. */
    private int most = 1;

    /** @param onChange recibe null al apagarse; en el hilo principal */
    Torch(Context context, Consumer<Happening> onChange) {
        this.context = context;
        this.onChange = onChange;
        cameras = context.getSystemService(CameraManager.class);
    }

    void start(Handler handler) {
        cameras.registerTorchCallback(this, handler);
    }

    void stop() {
        cameras.unregisterTorchCallback(this);
        orders.shutdown();
    }

    @Override
    public void onTorchModeChanged(String camera, boolean enabled) {
        if (enabled) {
            lit = camera;
            most = most(camera);
            level = most > 1 ? strength(camera) : 1;
        } else if (camera.equals(lit)) {
            lit = null;
        } else {
            return;
        }
        tell();
    }

    @Override
    public void onTorchStrengthLevelChanged(String camera, int next) {
        if (!camera.equals(lit)) return;
        level = next;
        tell();
    }

    private void tell() {
        onChange.accept(lit == null ? null : Happening.torch(
                most > 1 ? (float) level / most : -1f,
                SystemIcons.get(context, "ic_qs_flashlight"), this::turnOff));
    }

    private int most(String camera) {
        try {
            CameraCharacteristics about = cameras.getCameraCharacteristics(camera);
            Integer most = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                most = about.get(CameraCharacteristics.FLASH_TORCH_STRENGTH_MAX_LEVEL);
            }
            if (most == null) most = about.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
            return most == null ? 1 : most;
        } catch (CameraAccessException | RuntimeException e) {
            return 1;
        }
    }

    private int strength(String camera) {
        try {
            return cameras.getTorchStrengthLevel(camera);
        } catch (CameraAccessException | RuntimeException e) {
            return most;
        }
    }

    /** @param part 0..1; nunca llega a apagarla */
    void setLevel(float part) {
        String camera = lit;
        if (camera == null || most <= 1) return;
        int next = Math.max(1, Math.round(part * most));
        // Con una orden pendiente basta con cambiarle el nivel.
        if (wanted.getAndSet(next) != NONE) return;
        order(() -> {
            int now = wanted.getAndSet(NONE);
            if (now != NONE) cameras.turnOnTorchWithStrengthLevel(camera, now);
        });
    }

    private void turnOff() {
        String camera = lit;
        if (camera != null) order(() -> cameras.setTorchMode(camera, false));
    }

    private interface Order {
        void send() throws CameraAccessException;
    }

    private void order(Order order) {
        orders.execute(() -> {
            try {
                order.send();
            } catch (CameraAccessException | RuntimeException e) {
                // Otra app se ha quedado con la cámara: ya avisará de que se ha apagado.
                Main.log("isla: la linterna no atiende: " + e);
            }
        });
    }
}
