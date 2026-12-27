package dev.sysuitweaks.hook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.Cell;
import dev.sysuitweaks.pill.Type;

/**
 * La batería de la barra de estado, la del bloqueo y la de encima del panel. Se dibuja sobre la de Android,
 * que sigue ahí sin verse: así sigue siendo él quien dice dónde va, cuándo se enseña y qué pasa al tocarla.
 */
final class BarBattery {
    /** Lo que se le ha cambiado a cada una, para poder devolvérselo. */
    private static final class Place {
        final WeakReference<View> bar;
        final int width;
        final int height;
        final CharSequence description;
        Cell cell;
        int color = Color.WHITE;

        Place(View bar, View battery) {
            this.bar = new WeakReference<>(bar);
            ViewGroup.LayoutParams params = battery.getLayoutParams();
            width = params.width;
            height = params.height;
            description = battery.getContentDescription();
        }
    }

    private final Consumer<Runnable> guard;
    private final Map<ViewGroup, Place> places = new WeakHashMap<>();
    private final BroadcastReceiver charges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            guard.accept(() -> onCharge(context, intent));
        }
    };
    /** La que se esté escuchando, o null. */
    private Context listening;
    private Cell.Charge charge = new Cell.Charge(1f, false, false);
    private Bundle settings = Bundle.EMPTY;
    private boolean on;
    /** Si el color que llevan los iconos no es de Android. */
    private boolean tinted;

    BarBattery(Consumer<Runnable> guard) {
        this.guard = guard;
    }

    /**
     * @param battery la de Android
     * @param color el de lo que tiene al lado
     */
    void add(View bar, ViewGroup battery, int color) {
        Place place = places.get(battery);
        if (place == null) places.put(battery, place = new Place(bar, battery));
        place.color = color;
        listen();
        dress(battery, place);
    }

    void set(Bundle settings, boolean on, boolean tinted) {
        this.settings = settings;
        this.on = on;
        this.tinted = tinted;
        listen();
        for (Map.Entry<ViewGroup, Place> one : new ArrayList<>(places.entrySet())) {
            dress(one.getKey(), one.getValue());
        }
    }

    interface Tint {
        /** @return null si aún no se sabe */
        Integer of(View battery);
    }

    void tint(View bar, Tint tint) {
        for (Map.Entry<ViewGroup, Place> one : places.entrySet()) {
            Place place = one.getValue();
            if (place.bar.get() != bar) continue;
            Integer color = tint.of(one.getKey());
            if (color == null || color == place.color) continue;
            place.color = color;
            color(one.getKey(), place);
        }
    }

    private boolean isDrawn() {
        return on && Prefs.STATUS_BATTERY.get(settings) != Cell.Look.ANDROID;
    }

    private void listen() {
        boolean wanted = isDrawn() && !places.isEmpty();
        if (wanted == (listening != null)) return;
        if (!wanted) {
            listening.unregisterReceiver(charges);
            listening = null;
            return;
        }
        Context context = places.keySet().iterator().next().getContext().getApplicationContext();
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        Intent now = context.registerReceiver(charges, filter, Context.RECEIVER_NOT_EXPORTED);
        listening = context;
        if (now != null) read(context, now);
    }

    private void onCharge(Context context, Intent intent) {
        if (!read(context, intent)) return;
        for (Map.Entry<ViewGroup, Place> one : places.entrySet()) {
            Cell cell = one.getValue().cell;
            if (cell == null) continue;
            cell.set(charge, one.getKey().isShown());
            describe(one.getKey());
        }
    }

    /** @return si ha cambiado algo que se vea */
    private boolean read(Context context, Intent intent) {
        Cell.Charge before = charge;
        boolean saving = context.getSystemService(PowerManager.class).isPowerSaveMode();
        charge = Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())
                ? new Cell.Charge(intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
                        / (float) Math.max(1, intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)),
                        intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0, saving)
                : new Cell.Charge(charge.level(), charge.plugged(), saving);
        return !charge.equals(before);
    }

    private void dress(ViewGroup battery, Place place) {
        if (isDrawn()) {
            if (place.cell == null) {
                place.cell = new Cell(battery.getContext());
                place.cell.set(charge, false);
                battery.setForeground(place.cell);
                // Lo de dentro lo crea Compose cuando le parece.
                battery.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                    @Override
                    public void onChildViewAdded(View parent, View child) {
                        child.setAlpha(0f);
                    }

                    @Override
                    public void onChildViewRemoved(View parent, View child) {}
                });
                show(battery, 0f);
                resize(battery, place.cell.getIntrinsicWidth(), place.cell.getIntrinsicHeight());
                describe(battery);
            }
            place.cell.setLook(Type.of(battery, settings, 700),
                    Prefs.STATUS_BATTERY.get(settings) == Cell.Look.NUMBER,
                    Prefs.MOTION.get(settings));
        } else if (place.cell != null) {
            place.cell = null;
            battery.setForeground(null);
            battery.setOnHierarchyChangeListener(null);
            show(battery, 1f);
            resize(battery, place.width, place.height);
            battery.setContentDescription(place.description);
        }
        color(battery, place);
    }

    private static void show(ViewGroup battery, float alpha) {
        for (int i = 0; i < battery.getChildCount(); i++) battery.getChildAt(i).setAlpha(alpha);
    }

    private static void resize(View battery, int width, int height) {
        ViewGroup.LayoutParams params = battery.getLayoutParams();
        params.width = width;
        params.height = height;
        battery.setLayoutParams(params);
    }

    /** Lo de Android ya no se ve, y TalkBack no lee lo que no se ve. */
    private void describe(View battery) {
        battery.setContentDescription("Battery at " + Math.round(100 * charge.level()) + "%"
                + (charge.plugged() ? ", charging" : ""));
    }

    private void color(View battery, Place place) {
        if (place.cell != null) place.cell.setTone(place.color);
        if (place.cell != null || !on || !tinted) {
            battery.setLayerType(View.LAYER_TYPE_NONE, null);
            return;
        }
        Paint paint = new Paint();
        paint.setColorFilter(Cell.tinting(place.color));
        battery.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }
}
