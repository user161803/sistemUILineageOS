package dev.sysuitweaks.hook;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.pill.SongBack;
import dev.sysuitweaks.pill.SongLine;

/**
 * El reproductor de los ajustes rápidos, con el fondo de los colores de la carátula y lo demás en blanco. Los
 * botones, los gestos y lo que se lee son los de Android.
 */
final class ControlsPlayer {
    private static final String PANEL =
            "com.android.systemui.media.controls.ui.controller.MediaControlPanel";
    private static final String COLOR =
            "com.android.systemui.media.controls.ui.animation.AnimatingColorTransition";
    private static final String[] TRANSITIONS = {"primaryColor$delegate", "onPrimaryColor$delegate"};
    /** Lo que mide una carátula para sacarle los colores. */
    private static final int ART = 96;
    /** Los botones, como un cristal sobre el fondo. */
    private static final int GLASS = 0x29FFFFFF;

    /** Un reproductor: hay uno por app. */
    private final class Card {
        final View player;
        final ImageView album;
        final ImageView play;
        final View place;
        final ImageView placeIcon;
        final TextView placeName;
        final SeekBar seek;
        final SongBack back;
        final SongLine line;
        final ViewOutlineProvider outline;
        final ViewOutlineProvider ours = new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline shape) {
                shape.setRoundRect(0, 0, view.getWidth(), view.getHeight(), back.corner());
            }
        };
        final Drawable foreground;
        final Drawable track;
        final Drawable thumb;
        Object art;
        boolean dressed;

        Card(Object holder) {
            player = view(holder, "player");
            album = (ImageView) view(holder, "albumView");
            play = (ImageView) view(holder, "actionPlayPause");
            place = view(holder, "seamlessButton");
            placeIcon = (ImageView) view(holder, "seamlessIcon");
            placeName = (TextView) view(holder, "seamlessText");
            seek = (SeekBar) view(holder, "seekBar");
            float density = player.getResources().getDisplayMetrics().density;
            back = new SongBack(density);
            line = new SongLine(density);
            outline = player.getOutlineProvider();
            foreground = album.getForeground();
            track = seek.getProgressDrawable();
            thumb = seek.getThumb();
        }

        private View view(Object holder, String name) {
            return (View) XposedHelpers.getObjectField(holder, name);
        }

        void dress() {
            back.setSettings(player.getContext(), settings);
            if (!dressed) {
                dressed = true;
                album.setForeground(back);
                album.setImageAlpha(0);
                player.setOutlineProvider(ours);
                track(line, new ColorDrawable(Color.TRANSPARENT));
            }
            player.invalidateOutline();
            paint();
        }

        private void track(Drawable line, Drawable thumb) {
            seek.setProgressDrawable(line);
            seek.setThumb(thumb);
            // Al ponerla se queda a cero hasta que cambie, y en pausa no cambia.
            int range = Math.max(1, seek.getMax() - seek.getMin());
            line.setLevel(Math.round(10_000f * (seek.getProgress() - seek.getMin()) / range));
        }

        /** Android los cambia poco a poco al cambiar de canción: se ponen otra vez detrás de él. */
        void paint() {
            ColorStateList white = ColorStateList.valueOf(Color.WHITE);
            ColorStateList glass = ColorStateList.valueOf(GLASS);
            play.setBackgroundTintList(glass);
            play.setImageTintList(white);
            place.setBackgroundTintList(glass);
            placeIcon.setImageTintList(white);
            placeName.setTextColor(Color.WHITE);
        }

        void undress(Object colors) {
            if (!dressed) return;
            dressed = false;
            album.setForeground(foreground);
            album.setImageAlpha(255);
            player.setOutlineProvider(outline);
            track(track, thumb);
            for (String name : TRANSITIONS) {
                Object transition = XposedHelpers.callMethod(
                        XposedHelpers.getObjectField(colors, name), "getValue");
                XposedHelpers.callMethod(XposedHelpers.getObjectField(transition, "applyColor"),
                        "invoke", (Object) XposedHelpers.getIntField(transition, "currentColor"));
            }
        }
    }

    private final Map<Object, Card> cards = new IdentityHashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Consumer<Runnable> guard;
    private ExecutorService worker;
    private Bundle settings = Bundle.EMPTY;
    private boolean on;

    ControlsPlayer(Consumer<Runnable> guard) {
        this.guard = guard;
    }

    void install(ClassLoader loader) {
        after(loader, PANEL, "bindPlayer", param -> bind(param.thisObject, param.args[0]));
        // Sus vistas llevan hasta él, así que no se olvidaría solo.
        after(loader, PANEL, "onDestroy", param -> cards.remove(param.thisObject));
        after(loader, COLOR, "onAnimationUpdate", param -> {
            for (Card card : cards.values()) if (card.dressed) card.paint();
        });
    }

    private void after(ClassLoader loader, String type, String method,
            Consumer<XC_MethodHook.MethodHookParam> step) {
        if (XposedBridge.hookAllMethods(XposedHelpers.findClass(type, loader), method,
                new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard.accept(() -> step.accept(param));
            }
        }).isEmpty()) {
            throw new NoSuchMethodError(type + "." + method);
        }
    }

    void set(boolean on, Bundle settings) {
        this.on = on;
        this.settings = settings;
        for (Map.Entry<Object, Card> one : new ArrayList<>(cards.entrySet())) {
            show(one.getKey(), one.getValue());
        }
    }

    private void show(Object panel, Card card) {
        if (on) card.dress();
        else card.undress(XposedHelpers.getObjectField(panel, "mColorSchemeTransition"));
    }

    private void bind(Object panel, Object song) {
        Object holder = XposedHelpers.getObjectField(panel, "mMediaViewHolder");
        if (holder == null || song == null) return;
        Card card = cards.get(panel);
        if (card == null || card.player != XposedHelpers.getObjectField(holder, "player")) {
            card = new Card(holder);
            cards.put(panel, card);
        }
        show(panel, card);
        // Sin saberlo, como si sonara.
        boolean playing = !Boolean.FALSE.equals(XposedHelpers.getObjectField(song, "isPlaying"));
        card.back.setPlaying(playing, card.player.isShown());
        Icon art = (Icon) XposedHelpers.getObjectField(song, "artwork");
        if (art == card.art) return;
        card.art = art;
        read(card, art);
    }

    /** En otro hilo: puede haber que cargarla. */
    private void read(Card card, Icon art) {
        if (worker == null) {
            worker = Executors.newSingleThreadExecutor(
                    task -> new Thread(task, "SysuiTweaksPlayer"));
        }
        Context context = card.player.getContext();
        worker.execute(() -> {
            SongBack.Colors colors = colors(context, art);
            handler.post(() -> guard.accept(() -> {
                // Mientras tanto puede haber cambiado de canción.
                if (card.art == art) card.back.setColors(colors, card.player.isShown());
            }));
        });
    }

    private static SongBack.Colors colors(Context context, Icon art) {
        try {
            Drawable picture = art == null ? null : art.loadDrawable(context);
            if (picture == null) return null;
            if (picture instanceof BitmapDrawable bitmap) {
                return SongBack.Colors.of(bitmap.getBitmap());
            }
            Bitmap drawn = Bitmap.createBitmap(ART, ART, Bitmap.Config.ARGB_8888);
            picture.setBounds(0, 0, ART, ART);
            picture.draw(new Canvas(drawn));
            return SongBack.Colors.of(drawn);
        } catch (RuntimeException e) {
            return null; // P. ej. si la app ya no deja leerla.
        }
    }
}
