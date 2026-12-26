package dev.sysuitweaks.hook;

import android.annotation.SuppressLint;
import android.app.NotificationManager;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothLeAudio;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;

import java.util.function.Consumer;

import dev.sysuitweaks.pill.Happening;

/** Lo que cambia de golpe en el móvil y se cuenta un momento: auriculares, sonido, modo avión... */
final class Notices extends BroadcastReceiver {
    private static final int BLUE = 0xFF5AA9FF;
    private static final int PURPLE = 0xFFA99BFF;
    private static final int ORANGE = 0xFFFF9F0A;
    private static final int RED = 0xFFFF6961;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int OFF = 0xFFB4B4BA;

    private final Context context;
    private final Consumer<Happening> onNotice;
    private int ringer;
    private boolean quiet;

    Notices(Context context, Consumer<Happening> onNotice) {
        this.context = context;
        this.onNotice = onNotice;
    }

    void start() {
        ringer = context.getSystemService(AudioManager.class).getRingerMode();
        quiet = isQuiet();
        IntentFilter filter = new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
        filter.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        filter.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        filter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        filter.addAction(BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED);
        // Los de Bluetooth no salen de Android sino de su propia app, y a uno sin exportar no le
        // llegan. No hay peligro: ninguno de estos lo puede mandar una app cualquiera.
        context.registerReceiver(this, filter, Context.RECEIVER_EXPORTED);
    }

    void stop() {
        context.unregisterReceiver(this);
    }

    @Override
    public void onReceive(Context ignored, Intent intent) {
        // Al empezar a escuchar llega el último que hubo.
        if (isInitialStickyBroadcast()) return;
        try {
            Happening notice = read(intent);
            if (notice != null) onNotice.accept(notice);
        } catch (RuntimeException e) {
            Main.log("isla: no se entiende el aviso " + intent.getAction(), e);
        }
    }

    private Happening read(Intent intent) {
        return switch (String.valueOf(intent.getAction())) {
            case AudioManager.RINGER_MODE_CHANGED_ACTION -> ringer(
                    intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, ringer));
            case NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> quiet();
            case Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                boolean on = intent.getBooleanExtra("state", false);
                yield notice("Modo avión", on ? "Activado" : "Desactivado", "ic_qs_airplane",
                        on ? ORANGE : OFF);
            }
            case BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                    BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED -> headphones(intent);
            default -> null;
        };
    }

    private Happening ringer(int next) {
        if (next == ringer) return null;
        ringer = next;
        // No molestar también calla el timbre, y ya lo cuenta él.
        if (isQuiet()) return null;
        return switch (next) {
            case AudioManager.RINGER_MODE_SILENT ->
                    notice("Timbre", "Silencio", "ic_audio_ring_notif_mute", RED);
            case AudioManager.RINGER_MODE_VIBRATE ->
                    notice("Timbre", "Vibración", "ic_audio_ring_notif_vibrate", WHITE);
            default -> notice("Timbre", "Sonido", "ic_audio_ring_notif", WHITE);
        };
    }

    private boolean isQuiet() {
        return context.getSystemService(NotificationManager.class).getCurrentInterruptionFilter()
                > NotificationManager.INTERRUPTION_FILTER_ALL;
    }

    private Happening quiet() {
        boolean next = isQuiet();
        if (next == quiet) return null;
        quiet = next;
        return notice("No molestar", next ? "Activado" : "Desactivado", "ic_qs_dnd",
                next ? PURPLE : OFF);
    }

    /** SystemUI ya tiene el permiso de Bluetooth. */
    @SuppressLint("MissingPermission")
    private Happening headphones(Intent intent) {
        int state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1);
        boolean on = state == BluetoothProfile.STATE_CONNECTED;
        BluetoothDevice device = intent.getParcelableExtra(
                BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
        // Entre medias pasa por «conectando», y si no llega a conectar no hay nada que contar.
        int before = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1);
        boolean off = state == BluetoothProfile.STATE_DISCONNECTED
                && before != BluetoothProfile.STATE_CONNECTING;
        if (device == null || !on && !off) return null;
        String name = device.getAlias();
        return notice(name == null ? "Bluetooth" : name, on ? "Conectado" : "Desconectado",
                "ic_qs_bluetooth", on ? BLUE : OFF);
    }

    private Happening notice(String title, String text, String icon, int color) {
        return Happening.notice(title, text, SystemIcons.get(context, icon), color);
    }
}
