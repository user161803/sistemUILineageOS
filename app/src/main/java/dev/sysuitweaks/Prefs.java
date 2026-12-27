package dev.sysuitweaks;

import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Bundle;

import org.json.JSONObject;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.Curve;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.anim.RippleEffect;
import dev.sysuitweaks.pill.CardLayout;
import dev.sysuitweaks.pill.Cell;
import dev.sysuitweaks.pill.IslandView;
import dev.sysuitweaks.pill.Linger;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.Material;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.PrintStyle;
import dev.sysuitweaks.pill.Type;
import dev.sysuitweaks.pill.VolumeView;

/**
 * Todos los ajustes: clave, valor por defecto, límites y en qué pantalla salen. Lo usan la app
 * y los hooks, así que un ajuste nuevo solo se declara aquí.
 */
public final class Prefs {
    public sealed interface Setting permits IntPref, BoolPref, EnumPref {
        String key();
    }

    /** @param label texto con un %1$d para el valor */
    public record IntPref(String key, int label, int fallback, int min, int max, int step)
            implements Setting {
        public int get(Bundle b) {
            return Math.max(min, Math.min(max, b.getInt(key, fallback)));
        }

        public float percent(Bundle b) {
            return get(b) / 100f;
        }
    }

    public record BoolPref(String key, int label, boolean fallback) implements Setting {
        public boolean get(Bundle b) {
            return b.getInt(key, fallback ? 1 : 0) != 0;
        }
    }

    /** @param names string-array en el mismo orden que el enum */
    public record EnumPref<E extends Enum<E>>(String key, int label, int names, E fallback)
            implements Setting {
        public E get(Bundle b) {
            for (E value : values()) {
                if (value.name().equals(b.getString(key))) return value;
            }
            return fallback;
        }

        public E[] values() {
            return fallback.getDeclaringClass().getEnumConstants();
        }
    }

    /** Un control de la app; {@code when} decide si tiene sentido con los ajustes actuales. */
    public record Row(Setting setting, boolean advanced, Predicate<Bundle> when) {}

    /**
     * @param key con la que la piden las entradas de los Ajustes de Android; ver el manifiesto
     * @param style lista principal, o null si en vez de estilos tiene un interruptor o solo filas
     */
    public record Section(String key, int title, EnumPref<?> style, List<Row> rows) {
        /** El que la enciende entera, que va el primero; null si no se apaga. */
        BoolPref main() {
            return style == null && rows.get(0).setting() instanceof BoolPref pref ? pref : null;
        }

        /** Si está encendida, o null si no se puede apagar. */
        Boolean isOn(Bundle b) {
            if (style != null) return !style.get(b).name().equals("STOCK");
            BoolPref main = main();
            return main == null ? null : main.get(b);
        }

        /** Las que son un efecto vuelven al que tenían. */
        void turn(SharedPreferences prefs, SharedPreferences.Editor edit, boolean on) {
            if (style == null) edit.putInt(main().key(), on ? 1 : 0);
            else swap(prefs, edit, "_off", on ? null : "STOCK");
        }

        /** Un efecto distinto cada vez, o el que había. */
        void shuffle(SharedPreferences prefs, SharedPreferences.Editor edit, boolean on) {
            swap(prefs, edit, "_last", on ? "RANDOM" : null);
        }

        /** @param next el que lo sustituye, apuntando cuál era; o null para volver a ese */
        private void swap(SharedPreferences prefs, SharedPreferences.Editor edit, String where,
                String next) {
            String now = style.get(toBundle(prefs)).name();
            if (next == null) {
                String before = prefs.getString(style.key() + where, now);
                edit.putString(style.key(), before.equals(now) ? style.fallback().name() : before);
            } else if (!now.equals(next)) {
                edit.putString(style.key() + where, now).putString(style.key(), next);
            }
        }

        /** Cómo está, en una palabra o dos. */
        String summary(Resources resources, Bundle b) {
            BoolPref main = main();
            if (main != null) return resources.getString(main.get(b) ? R.string.on : R.string.off);
            if (style == null) {
                return resources.getString(LOOKS.stream().filter(look -> look.isOn(b)).findFirst()
                        .map(Look::name).orElse(R.string.look_custom));
            }
            Enum<?> now = style.get(b);
            if (now.name().equals("STOCK")) return resources.getString(R.string.off);
            return resources.getStringArray(style.names())[now.ordinal()];
        }
    }

    public static final EnumPref<ExitEffect> EXIT_STYLE = new EnumPref<>(
            "exit_style", R.string.style, R.array.exit_names, ExitEffect.ZOOM);
    public static final IntPref EXIT_DURATION =
            new IntPref("exit_duration", R.string.duration, 400, 100, 1500, 10);
    public static final IntPref EXIT_INTENSITY =
            new IntPref("exit_intensity", R.string.intensity, 50, 0, 100, 5);
    public static final EnumPref<Curve> EXIT_CURVE = new EnumPref<>(
            "exit_curve", R.string.curve, R.array.curve_names, Curve.AUTO);
    public static final IntPref EXIT_STAGGER =
            new IntPref("exit_stagger", R.string.exit_stagger, 0, 0, 60, 5);
    public static final IntPref EXIT_FADE_START =
            new IntPref("exit_fade_start", R.string.fade_start, 0, 0, 90, 5);
    public static final IntPref EXIT_SCALE =
            new IntPref("exit_scale", R.string.scale, 130, 0, 300, 5);
    public static final IntPref EXIT_X = new IntPref("exit_x", R.string.move_x, 0, -100, 100, 5);
    public static final IntPref EXIT_Y = new IntPref("exit_y", R.string.move_y, -20, -100, 100, 5);
    public static final IntPref EXIT_ROTATION =
            new IntPref("exit_rotation", R.string.rotation, 0, -360, 360, 5);
    public static final IntPref EXIT_TILT =
            new IntPref("exit_tilt", R.string.tilt, 0, -90, 90, 5);
    public static final IntPref EXIT_FLIP =
            new IntPref("exit_flip", R.string.flip, 0, -90, 90, 5);
    public static final IntPref EXIT_BLUR =
            new IntPref("exit_blur", R.string.blur, 0, 0, 100, 5);
    public static final BoolPref EXIT_MIRROR = new BoolPref("exit_mirror", R.string.mirror, false);

    public static final EnumPref<RippleEffect> RIPPLE_STYLE = new EnumPref<>(
            "ripple_style", R.string.style, R.array.ripple_names, RippleEffect.RINGS);
    /** SystemUI retira la onda a los 800 ms. */
    public static final IntPref RIPPLE_DURATION =
            new IntPref("ripple_duration", R.string.duration, 600, 150, 800, 10);
    public static final EnumPref<RippleEffect.ColorMode> RIPPLE_COLOR = new EnumPref<>(
            "ripple_color", R.string.color, R.array.color_names, RippleEffect.ColorMode.ACCENT);
    public static final IntPref RIPPLE_HUE =
            new IntPref("ripple_hue", R.string.hue, 180, 0, 360, 5);
    public static final IntPref RIPPLE_SATURATION =
            new IntPref("ripple_saturation", R.string.saturation, 70, 0, 100, 5);
    public static final IntPref RIPPLE_BRIGHTNESS =
            new IntPref("ripple_brightness", R.string.brightness, 100, 10, 100, 5);
    public static final IntPref RIPPLE_OPACITY =
            new IntPref("ripple_opacity", R.string.opacity, 70, 10, 100, 5);
    public static final IntPref RIPPLE_SIZE =
            new IntPref("ripple_size", R.string.size, 50, 10, 100, 5);
    public static final IntPref RIPPLE_REACH =
            new IntPref("ripple_reach", R.string.reach, 100, 10, 150, 5);
    public static final IntPref RIPPLE_RINGS =
            new IntPref("ripple_rings", R.string.rings, 3, 1, 10, 1);
    public static final IntPref RIPPLE_PARTICLES =
            new IntPref("ripple_particles", R.string.particles, 50, 10, 150, 5);
    public static final EnumPref<Curve> RIPPLE_CURVE = new EnumPref<>(
            "ripple_curve", R.string.curve, R.array.curve_names, Curve.AUTO);
    public static final BoolPref RIPPLE_HIDE_DWELL =
            new BoolPref("ripple_hide_dwell", R.string.hide_dwell, false);

    public static final EnumPref<BouncerEffect> BOUNCER_STYLE = new EnumPref<>(
            "bouncer_style", R.string.style, R.array.bouncer_names, BouncerEffect.CASCADE);
    /** El móvil no se desbloquea hasta que acaba: por eso el máximo es bajo. */
    public static final IntPref BOUNCER_DURATION =
            new IntPref("bouncer_duration", R.string.duration, 250, 50, 800, 10);
    public static final IntPref BOUNCER_INTENSITY =
            new IntPref("bouncer_intensity", R.string.intensity, 50, 0, 100, 5);
    public static final EnumPref<BouncerEffect.Order> BOUNCER_ORDER = new EnumPref<>(
            "bouncer_order", R.string.order, R.array.order_names, BouncerEffect.Order.TOP_DOWN);
    public static final IntPref BOUNCER_STAGGER =
            new IntPref("bouncer_stagger", R.string.key_stagger, 50, 0, 80, 5);
    public static final EnumPref<Curve> BOUNCER_CURVE = new EnumPref<>(
            "bouncer_curve", R.string.curve, R.array.curve_names, Curve.AUTO);

    public static final BoolPref PILL_ENABLED =
            new BoolPref("pill_enabled", R.string.pill_enabled, false);
    public static final EnumPref<PillView.Shape> PILL_SHAPE = new EnumPref<>(
            "pill_shape", R.string.pill_shape, R.array.pill_shape_names, PillView.Shape.FLOATING);
    public static final BoolPref PILL_HIDE_PLAYER =
            new BoolPref("pill_hide_player", R.string.pill_hide_player, true);
    public static final EnumPref<Material> PILL_MATERIAL = new EnumPref<>(
            "pill_material", R.string.pill_material, R.array.pill_material_names, Material.FROSTED);
    public static final EnumPref<PillView.Background> PILL_BACKGROUND = new EnumPref<>(
            "pill_background", R.string.pill_background, R.array.pill_background_names,
            PillView.Background.DARK);
    public static final IntPref PILL_OPACITY =
            new IntPref("pill_opacity", R.string.pill_opacity, 35, 0, 100, 5);
    public static final EnumPref<PillView.Content> PILL_CONTENT = new EnumPref<>(
            "pill_content", R.string.pill_content, R.array.pill_content_names,
            PillView.Content.TITLE_ARTIST);
    public static final EnumPref<PillView.Icon> PILL_ICON = new EnumPref<>(
            "pill_icon", R.string.pill_icon, R.array.pill_icon_names, PillView.Icon.ART);
    public static final EnumPref<PillView.Action> PILL_TAP = new EnumPref<>(
            "pill_tap", R.string.pill_tap, R.array.pill_action_names, PillView.Action.PLAY_PAUSE);
    public static final EnumPref<PillView.Action> PILL_LONG_PRESS = new EnumPref<>(
            "pill_long_press", R.string.pill_long_press, R.array.pill_action_names,
            PillView.Action.EXPAND);
    public static final BoolPref PILL_SWIPE =
            new BoolPref("pill_swipe", R.string.pill_swipe, true);
    public static final BoolPref PLAYER_LYRICS =
            new BoolPref("player_lyrics", R.string.player_lyrics, true);
    public static final BoolPref PLAYER_LYRICS_BLUR =
            new BoolPref("player_lyrics_blur", R.string.player_lyrics_blur, true);
    public static final IntPref PLAYER_LYRICS_SIZE =
            new IntPref("player_lyrics_size", R.string.player_lyrics_size, 20, 14, 30, 2);
    public static final BoolPref PLAYER_TINT =
            new BoolPref("player_tint", R.string.player_tint, true);
    public static final BoolPref PLAYER_FLOW =
            new BoolPref("player_flow", R.string.player_flow, true);
    public static final IntPref PLAYER_BLUR =
            new IntPref("player_blur", R.string.player_blur, 30, 0, 100, 5);
    public static final IntPref PLAYER_DIM =
            new IntPref("player_dim", R.string.player_dim, 50, 0, 100, 5);
    public static final IntPref PILL_CARD_DURATION =
            new IntPref("pill_card_duration", R.string.pill_card_duration, 400, 50, 1500, 50);
    public static final BoolPref PILL_AOD = new BoolPref("pill_aod", R.string.pill_aod, false);
    public static final EnumPref<PillView.TextColor> PILL_TEXT_COLOR = new EnumPref<>(
            "pill_text_color", R.string.pill_text_color, R.array.pill_text_color_names,
            PillView.TextColor.AUTO);
    public static final BoolPref PILL_FONT = new BoolPref("pill_font", R.string.pill_font, true);
    public static final IntPref PILL_TEXT_SIZE =
            new IntPref("pill_text_size", R.string.pill_text_size, 14, 10, 20, 1);
    public static final IntPref PILL_HEIGHT =
            new IntPref("pill_height", R.string.pill_height, 40, 28, 60, 2);
    public static final IntPref PILL_WIDTH =
            new IntPref("pill_width", R.string.pill_width, 100, 40, 100, 5);
    public static final IntPref PILL_CORNERS =
            new IntPref("pill_corners", R.string.pill_corners, 100, 0, 100, 5);
    public static final IntPref PILL_OFFSET =
            new IntPref("pill_offset", R.string.pill_offset, 0, -30, 100, 2);
    public static final BoolPref PILL_BORDER =
            new BoolPref("pill_border", R.string.pill_border, false);
    public static final BoolPref PILL_PROGRESS =
            new BoolPref("pill_progress", R.string.pill_progress, false);
    public static final EnumPref<Linger> PILL_LINGER = new EnumPref<>(
            "pill_linger", R.string.pill_linger, R.array.pill_linger_names, Linger.TEN);
    /** El texto de indicaciones ocupa el mismo sitio que la píldora. */
    public static final BoolPref PILL_YIELD =
            new BoolPref("pill_yield", R.string.pill_yield, true);

    public static final BoolPref BUBBLE_ENABLED =
            new BoolPref("bubble_enabled", R.string.bubble_enabled, false);
    public static final IntPref BUBBLE_ICONS =
            new IntPref("bubble_icons", R.string.bubble_icons, 4, 0, 8, 1);
    /** 0 para no anunciarlas. */
    public static final IntPref BUBBLE_ANNOUNCE =
            new IntPref("bubble_announce", R.string.bubble_announce, 4, 0, 15, 1);
    public static final BoolPref BUBBLE_AOD =
            new BoolPref("bubble_aod", R.string.bubble_aod, true);
    public static final IntPref BUBBLE_HEIGHT =
            new IntPref("bubble_height", R.string.bubble_height, 34, 24, 52, 2);
    public static final IntPref BUBBLE_DURATION =
            new IntPref("bubble_duration", R.string.bubble_duration, 450, 100, 1500, 50);

    /** Lo comparten la píldora, la burbuja, el reproductor, la isla y las animaciones al desbloquear. */
    public static final EnumPref<Motion> MOTION = new EnumPref<>(
            "motion", R.string.motion, R.array.motion_names, Motion.NATURAL);
    public static final BoolPref HAPTICS = new BoolPref("haptics", R.string.haptics, true);

    public static final BoolPref ISLAND_ENABLED =
            new BoolPref("island_enabled", R.string.island_enabled, false);
    public static final BoolPref ISLAND_MUSIC =
            new BoolPref("island_music", R.string.island_music, true);
    public static final BoolPref ISLAND_NOTES =
            new BoolPref("island_notes", R.string.island_notes, true);
    public static final BoolPref ISLAND_CHARGING =
            new BoolPref("island_charging", R.string.island_charging, true);
    public static final BoolPref ISLAND_BANNERS =
            new BoolPref("island_banners", R.string.island_banners, true);
    public static final BoolPref ISLAND_TORCH =
            new BoolPref("island_torch", R.string.island_torch, true);
    public static final BoolPref ISLAND_NOTICES =
            new BoolPref("island_notices", R.string.island_notices, true);
    /** Lo que allí no se ve en otro sitio: la linterna y los avisos pasajeros. */
    public static final BoolPref ISLAND_LOCKED =
            new BoolPref("island_locked", R.string.island_locked, true);
    public static final BoolPref ISLAND_FACE =
            new BoolPref("island_face", R.string.island_face, true);
    public static final BoolPref ISLAND_CHIPS =
            new BoolPref("island_chips", R.string.island_chips, true);
    public static final BoolPref ISLAND_BRACKETS =
            new BoolPref("island_brackets", R.string.island_brackets, true);
    /** Con el móvil en uso, la música en pausa estorba antes que en el bloqueo. */
    public static final EnumPref<Linger> ISLAND_LINGER = new EnumPref<>(
            "island_linger", R.string.pill_linger, R.array.pill_linger_names, Linger.ONE);
    /** Lo mismo que deja Android los suyos. */
    public static final IntPref ISLAND_SECONDS =
            new IntPref("island_seconds", R.string.island_seconds, 5, 2, 15, 1);
    public static final EnumPref<IslandView.First> ISLAND_FIRST = new EnumPref<>(
            "island_first", R.string.island_first, R.array.island_first_names,
            IslandView.First.AUTO);
    public static final EnumPref<IslandView.Gesture> ISLAND_TAP = new EnumPref<>(
            "island_tap", R.string.pill_tap, R.array.island_gesture_names,
            IslandView.Gesture.CARD);
    public static final EnumPref<IslandView.Gesture> ISLAND_HOLD = new EnumPref<>(
            "island_hold", R.string.pill_long_press, R.array.island_gesture_names,
            IslandView.Gesture.APP);
    public static final EnumPref<IslandView.Swipe> ISLAND_SWIPE = new EnumPref<>(
            "island_swipe", R.string.island_swipe, R.array.island_swipe_names,
            IslandView.Swipe.SWITCH);
    /** Lo que sobresale de la cámara por arriba y por abajo. */
    public static final IntPref ISLAND_SIZE =
            new IntPref("island_size", R.string.island_size, 3, 0, 8, 1);
    public static final BoolPref PANEL_ENABLED =
            new BoolPref("panel_enabled", R.string.panel_enabled, false);
    public static final BoolPref PANEL_LOCKED =
            new BoolPref("panel_locked", R.string.panel_locked, true);
    public static final BoolPref PANEL_SPLIT =
            new BoolPref("panel_split", R.string.panel_split, true);
    public static final IntPref PANEL_OPACITY =
            new IntPref("panel_opacity", R.string.pill_opacity, 65, 40, 100, 5);

    public static final BoolPref CONTROLS_ENABLED =
            new BoolPref("controls_enabled", R.string.controls_enabled, false);
    public static final BoolPref CONTROLS_TILES =
            new BoolPref("controls_tiles", R.string.controls_tiles, true);
    public static final BoolPref CONTROLS_LIGHT =
            new BoolPref("controls_light", R.string.controls_light, true);
    public static final BoolPref CONTROLS_SONG =
            new BoolPref("controls_song", R.string.controls_song, true);
    /** El de lo que está encendido. */
    public static final EnumPref<MainColor.Use> CONTROLS_COLOR = new EnumPref<>(
            "controls_color", R.string.controls_color, R.array.controls_color_names,
            MainColor.Use.ANDROID);

    public static final BoolPref SHORTCUTS_ENABLED =
            new BoolPref("shortcuts_enabled", R.string.shortcuts_enabled, false);
    public static final BoolPref SHORTCUTS_RING =
            new BoolPref("shortcuts_ring", R.string.shortcuts_ring, true);

    public static final BoolPref STATUS_ENABLED =
            new BoolPref("status_enabled", R.string.status_enabled, false);
    public static final EnumPref<MainColor.Use> STATUS_COLOR = new EnumPref<>(
            "status_color", R.string.status_color, R.array.status_color_names,
            MainColor.Use.ANDROID);
    public static final EnumPref<Type.Weight> STATUS_CLOCK = new EnumPref<>(
            "status_clock", R.string.status_clock, R.array.status_clock_names,
            Type.Weight.SEMIBOLD);
    public static final BoolPref STATUS_ROLL =
            new BoolPref("status_roll", R.string.status_roll, true);
    public static final EnumPref<Cell.Look> STATUS_BATTERY = new EnumPref<>(
            "status_battery", R.string.status_battery, R.array.status_battery_names,
            Cell.Look.NUMBER);
    /** Qué iconos se ven. LineageOS tiene su propia lista, que sigue valiendo aparte. */
    public static final BoolPref STATUS_NOTES =
            new BoolPref("status_notes", R.string.status_notes, true);
    public static final BoolPref STATUS_ALARM =
            new BoolPref("status_alarm", R.string.status_alarm, true);
    public static final BoolPref STATUS_SILENT =
            new BoolPref("status_silent", R.string.status_silent, true);
    public static final BoolPref STATUS_BLUETOOTH =
            new BoolPref("status_bluetooth", R.string.status_bluetooth, true);
    public static final BoolPref STATUS_VPN =
            new BoolPref("status_vpn", R.string.status_vpn, true);
    public static final BoolPref STATUS_HOTSPOT =
            new BoolPref("status_hotspot", R.string.status_hotspot, true);
    public static final BoolPref STATUS_NFC =
            new BoolPref("status_nfc", R.string.status_nfc, true);
    public static final BoolPref STATUS_WIFI =
            new BoolPref("status_wifi", R.string.status_wifi, true);
    public static final BoolPref STATUS_MOBILE =
            new BoolPref("status_mobile", R.string.status_mobile, true);

    public static final BoolPref VOLUME_ENABLED =
            new BoolPref("volume_enabled", R.string.volume_enabled, false);
    public static final BoolPref VOLUME_LOCKED =
            new BoolPref("volume_locked", R.string.volume_locked, true);
    public static final EnumPref<VolumeView.Side> VOLUME_SIDE = new EnumPref<>(
            "volume_side", R.string.volume_side, R.array.volume_side_names, VolumeView.Side.RIGHT);
    /** Por donde caen los botones de un Pixel 9a. */
    public static final IntPref VOLUME_HEIGHT =
            new IntPref("volume_height", R.string.volume_height, 44, 15, 85, 1);
    public static final EnumPref<VolumeView.Fill> VOLUME_COLOR = new EnumPref<>(
            "volume_color", R.string.volume_color, R.array.volume_color_names,
            VolumeView.Fill.WHITE);
    public static final IntPref VOLUME_LENGTH =
            new IntPref("volume_length", R.string.volume_length, 164, 130, 200, 2);

    public static final BoolPref BACK_ENABLED =
            new BoolPref("back_enabled", R.string.back_enabled, false);
    public static final IntPref BACK_SIZE =
            new IntPref("back_size", R.string.back_size, 100, 70, 140, 5);

    public static final BoolPref POWER_ENABLED =
            new BoolPref("power_enabled", R.string.power_enabled, false);
    public static final BoolPref POWER_BLUR =
            new BoolPref("power_blur", R.string.power_blur, true);

    public static final BoolPref FOLDERS_ENABLED =
            new BoolPref("folders_enabled", R.string.folders_enabled, false);
    public static final BoolPref FOLDERS_BLUR =
            new BoolPref("folders_blur", R.string.folders_blur, true);

    public static final BoolPref MENU_ENABLED =
            new BoolPref("menu_enabled", R.string.menu_enabled, false);

    public static final BoolPref DRAWER_ENABLED =
            new BoolPref("drawer_enabled", R.string.drawer_enabled, false);

    public static final BoolPref PIN_ENABLED = new BoolPref("pin_enabled", R.string.pin_enabled, false);
    public static final BoolPref PIN_DROPS = new BoolPref("pin_drops", R.string.pin_drops, true);

    public static final BoolPref PRINT_ENABLED =
            new BoolPref("print_enabled", R.string.print_enabled, false);
    public static final EnumPref<PrintStyle> PRINT_STYLE = new EnumPref<>(
            "print_style", R.string.print_style, R.array.print_style_names, PrintStyle.LINES);
    public static final EnumPref<MainColor.Use> PRINT_COLOR = new EnumPref<>(
            "print_color", R.string.color, R.array.controls_color_names, MainColor.Use.MAIN);
    public static final IntPref PRINT_SIZE =
            new IntPref("print_size", R.string.print_size, 100, 70, 130, 5);
    public static final BoolPref PRINT_DROP = new BoolPref("print_drop", R.string.print_drop, true);
    public static final BoolPref PRINT_RING = new BoolPref("print_ring", R.string.print_ring, true);
    public static final BoolPref PRINT_ENTRANCE =
            new BoolPref("print_entrance", R.string.print_entrance, true);
    public static final BoolPref PRINT_AOD = new BoolPref("print_aod", R.string.print_aod, true);

    public static final BoolPref DESK_ENABLED =
            new BoolPref("desk_enabled", R.string.desk_enabled, false);
    public static final BoolPref DESK_DOTS = new BoolPref("desk_dots", R.string.desk_dots, true);
    public static final BoolPref DESK_PRESS = new BoolPref("desk_press", R.string.desk_press, true);
    public static final BoolPref DESK_THEMED = new BoolPref("desk_themed", R.string.desk_themed, true);

    public static final EnumPref<IslandView.Tint> ISLAND_TINT = new EnumPref<>(
            "island_tint", R.string.island_tint, R.array.island_tint_names,
            IslandView.Tint.CONTENT);
    public static final BoolPref RECENTS_ENABLED =
            new BoolPref("recents_enabled", R.string.recents_enabled, false);
    public static final BoolPref RECENTS_CORNERS =
            new BoolPref("recents_corners", R.string.recents_corners, true);
    public static final BoolPref RECENTS_LINE =
            new BoolPref("recents_line", R.string.recents_line, true);
    public static final BoolPref RECENTS_BUTTONS =
            new BoolPref("recents_buttons", R.string.recents_buttons, true);
    public static final EnumPref<CardLayout> RECENTS_LAYOUT = new EnumPref<>(
            "recents_layout", R.string.recents_layout, R.array.recents_layouts, CardLayout.STOCK);
    public static final IntPref RECENTS_AMOUNT =
            new IntPref("recents_amount", R.string.recents_amount, 50, 0, 100, 5);
    public static final IntPref RECENTS_SIZE =
            new IntPref("recents_size", R.string.recents_size, 100, 75, 110, 5);
    public static final IntPref RECENTS_DIM =
            new IntPref("recents_dim", R.string.recents_dim, 0, 0, 60, 5);
    public static final IntPref RECENTS_BACK =
            new IntPref("recents_back", R.string.recents_back, 100, 0, 100, 5);
    public static final BoolPref RECENTS_SCREENSHOT =
            new BoolPref("recents_screenshot", R.string.recents_screenshot, true);
    public static final BoolPref RECENTS_CLEAR =
            new BoolPref("recents_clear", R.string.recents_clear, false);
    public static final BoolPref RECENTS_MEMORY =
            new BoolPref("recents_memory", R.string.recents_memory, false);

    /** La isla, la píldora y la burbuja. La clave es de cuando solo la tenía la isla. */
    public static final BoolPref OUTLINE =
            new BoolPref("island_outline", R.string.outline, false);

    /** Lo siguen las partes que lo tengan elegido: de serie, el efecto de la huella. */
    public static final EnumPref<MainColor.From> MAIN_COLOR = new EnumPref<>(
            "main_color", R.string.main_color, R.array.main_color_names, MainColor.From.WALLPAPER);
    public static final IntPref MAIN_HUE = new IntPref("main_hue", R.string.hue, 210, 0, 360, 5);
    public static final IntPref MAIN_SATURATION =
            new IntPref("main_saturation", R.string.saturation, 70, 0, 100, 5);

    /**
     * Lo que cambia de una vez al elegir un estilo listo: también qué partes siguen el color principal,
     * pero no cuál es, que lo elige el usuario.
     */
    static final List<Setting> LOOK = List.of(MOTION, PILL_MATERIAL, PILL_BACKGROUND, PILL_OPACITY,
            PILL_CORNERS, PILL_BORDER, PILL_TEXT_COLOR, PILL_PROGRESS, PLAYER_TINT, PLAYER_BLUR,
            PLAYER_DIM, ISLAND_TINT, OUTLINE, VOLUME_COLOR, RIPPLE_COLOR, STATUS_COLOR,
            CONTROLS_COLOR);

    /**
     * @param key con la que se guarda; no puede cambiar
     * @param values lo que tiene distinto; lo demás de {@link #LOOK}, como de serie
     */
    public record Look(String key, int name, Map<Setting, Object> values) {
        public boolean isOn(Bundle b) {
            return LOOK.stream().allMatch(setting -> value(setting).equals(valueOf(setting, b)));
        }

        public void put(SharedPreferences.Editor edit) {
            for (Setting setting : LOOK) Prefs.put(edit, setting, value(setting));
        }

        /** Todo lo que cambia, también lo que lleva como de serie. */
        Bundle all() {
            Bundle all = new Bundle();
            for (Setting setting : LOOK) Prefs.put(all, setting, value(setting));
            return all;
        }

        private Object value(Setting setting) {
            Object value = values.get(setting);
            return value == null ? valueOf(setting, Bundle.EMPTY) : value;
        }
    }

    public static final List<Look> LOOKS = List.of(
            new Look("subtle", R.string.look_sober, Map.of()),
            new Look("glass", R.string.look_glass, Map.of(PILL_MATERIAL, Material.GLASS, PILL_OPACITY, 15,
                    PLAYER_BLUR, 20, PLAYER_DIM, 35, MOTION, Motion.SPRINGY)),
            new Look("vivid", R.string.look_vivid, Map.of(PILL_BACKGROUND, PillView.Background.ART,
                    PILL_OPACITY, 60, PLAYER_BLUR, 45, PLAYER_DIM, 40, PILL_PROGRESS, true,
                    MOTION, Motion.SPRINGY, OUTLINE, true, VOLUME_COLOR, VolumeView.Fill.ACCENT)),
            new Look("minimal", R.string.look_minimal, Map.of(PILL_MATERIAL, Material.PLAIN,
                    PILL_OPACITY, 60, PLAYER_TINT, false, PLAYER_DIM, 70, MOTION, Motion.CRISP,
                    ISLAND_TINT, IslandView.Tint.BLACK,
                    RIPPLE_COLOR, RippleEffect.ColorMode.WHITE)),
            // Todo del color principal.
            new Look("one", R.string.look_one, Map.of(PILL_BACKGROUND, PillView.Background.ACCENT,
                    PILL_OPACITY, 60, ISLAND_TINT, IslandView.Tint.ACCENT, OUTLINE, true,
                    VOLUME_COLOR, VolumeView.Fill.ACCENT, STATUS_COLOR, MainColor.Use.MAIN,
                    CONTROLS_COLOR, MainColor.Use.MAIN)));

    /** @return un Integer, un Boolean o la opción de su enum, siempre dentro de sus límites */
    static Object valueOf(Setting setting, Bundle b) {
        if (setting instanceof IntPref pref) return pref.get(b);
        if (setting instanceof BoolPref pref) return pref.get(b);
        return ((EnumPref<?>) setting).get(b);
    }

    /** Saca de un archivo los valores que se conozcan. Aún sin comprobar: de eso se encarga valueOf. */
    static void read(JSONObject from, List<Setting> wanted, Bundle into) {
        for (Setting setting : wanted) {
            Object value = from.opt(setting.key());
            if (value instanceof Boolean on) into.putInt(setting.key(), on ? 1 : 0);
            if (value instanceof Number number) into.putInt(setting.key(), number.intValue());
            if (value instanceof String option) into.putString(setting.key(), option);
        }
    }

    static void put(Bundle b, Setting setting, Object value) {
        if (value instanceof Integer number) b.putInt(setting.key(), number);
        if (value instanceof Boolean on) b.putInt(setting.key(), on ? 1 : 0);
        if (value instanceof Enum<?> option) b.putString(setting.key(), option.name());
    }

    static void put(SharedPreferences.Editor edit, Setting setting, Object value) {
        if (value instanceof Integer number) edit.putInt(setting.key(), number);
        if (value instanceof Boolean on) edit.putInt(setting.key(), on ? 1 : 0);
        if (value instanceof Enum<?> option) edit.putString(setting.key(), option.name());
    }

    private static final Predicate<Bundle> EXIT_MOVES =
            b -> not(EXIT_STYLE.get(b), ExitEffect.STOCK, ExitEffect.INSTANT);
    private static final Predicate<Bundle> EXIT_CUSTOM =
            b -> EXIT_STYLE.get(b) == ExitEffect.CUSTOM;
    private static final Predicate<Bundle> RIPPLE_DRAWS =
            b -> not(RIPPLE_STYLE.get(b), RippleEffect.STOCK, RippleEffect.NONE);
    private static final Predicate<Bundle> RIPPLE_CUSTOM_COLOR = RIPPLE_DRAWS.and(
            b -> RIPPLE_COLOR.get(b) == RippleEffect.ColorMode.CUSTOM);
    private static final Predicate<Bundle> MAIN_CUSTOM =
            b -> MAIN_COLOR.get(b) == MainColor.From.CUSTOM;
    /** El reproductor va siempre con los de la carátula. */
    private static final Predicate<Bundle> CONTROLS_COLORED = b -> CONTROLS_ENABLED.get(b)
            && (CONTROLS_TILES.get(b) || CONTROLS_LIGHT.get(b));
    private static final Predicate<Bundle> BOUNCER_MOVES =
            b -> not(BOUNCER_STYLE.get(b), BouncerEffect.STOCK, BouncerEffect.INSTANT);
    private static final Predicate<Bundle> BOUNCER_KEYS =
            b -> BOUNCER_STYLE.get(b).isPerKey() || BOUNCER_STYLE.get(b) == BouncerEffect.RANDOM;

    public static final List<Section> SECTIONS = List.of(
            new Section("exit", R.string.exit_title, EXIT_STYLE, List.of(
                    new Row(EXIT_DURATION, false, EXIT_MOVES),
                    new Row(EXIT_INTENSITY, false, EXIT_MOVES.and(EXIT_CUSTOM.negate())),
                    new Row(EXIT_SCALE, false, EXIT_CUSTOM),
                    new Row(EXIT_X, false, EXIT_CUSTOM),
                    new Row(EXIT_Y, false, EXIT_CUSTOM),
                    new Row(EXIT_ROTATION, false, EXIT_CUSTOM),
                    new Row(EXIT_TILT, false, EXIT_CUSTOM),
                    new Row(EXIT_FLIP, false, EXIT_CUSTOM),
                    new Row(EXIT_BLUR, false, EXIT_CUSTOM),
                    new Row(EXIT_MIRROR, false, EXIT_CUSTOM),
                    new Row(EXIT_CURVE, true, EXIT_MOVES),
                    new Row(EXIT_STAGGER, true, EXIT_MOVES),
                    new Row(EXIT_FADE_START, true, EXIT_MOVES))),
            new Section("ripple", R.string.ripple_title, RIPPLE_STYLE, List.of(
                    new Row(RIPPLE_DURATION, false, RIPPLE_DRAWS),
                    new Row(RIPPLE_COLOR, false, RIPPLE_DRAWS),
                    new Row(RIPPLE_HUE, false, RIPPLE_CUSTOM_COLOR),
                    new Row(RIPPLE_SATURATION, false, RIPPLE_CUSTOM_COLOR),
                    new Row(RIPPLE_BRIGHTNESS, false, RIPPLE_CUSTOM_COLOR),
                    new Row(RIPPLE_OPACITY, true, RIPPLE_DRAWS),
                    new Row(RIPPLE_SIZE, true, RIPPLE_DRAWS.and(
                            b -> RIPPLE_STYLE.get(b) != RippleEffect.GLOW)),
                    new Row(RIPPLE_REACH, true, RIPPLE_DRAWS),
                    new Row(RIPPLE_RINGS, true, b -> any(RIPPLE_STYLE.get(b),
                            RippleEffect.RINGS, RippleEffect.HEXAGONS, RippleEffect.RANDOM)),
                    new Row(RIPPLE_PARTICLES, true, b -> any(RIPPLE_STYLE.get(b),
                            RippleEffect.PARTICLES, RippleEffect.CONFETTI, RippleEffect.SPIRAL,
                            RippleEffect.RANDOM)),
                    new Row(RIPPLE_CURVE, true, RIPPLE_DRAWS),
                    new Row(RIPPLE_HIDE_DWELL, true, b -> true))),
            new Section("bouncer", R.string.bouncer_title, BOUNCER_STYLE, List.of(
                    new Row(BOUNCER_DURATION, false, BOUNCER_MOVES),
                    new Row(BOUNCER_INTENSITY, false, BOUNCER_MOVES.and(
                            b -> BOUNCER_STYLE.get(b) != BouncerEffect.POP)),
                    new Row(BOUNCER_ORDER, true, BOUNCER_KEYS),
                    new Row(BOUNCER_STAGGER, true, BOUNCER_KEYS),
                    new Row(BOUNCER_CURVE, true, BOUNCER_MOVES))),
            new Section("pill", R.string.pill_title, null, List.of(
                    new Row(PILL_ENABLED, false, b -> true),
                    new Row(PILL_SHAPE, false, PILL_ENABLED::get),
                    new Row(PILL_HIDE_PLAYER, false, PILL_ENABLED::get),
                    new Row(PILL_CONTENT, false, PILL_ENABLED::get),
                    new Row(PILL_ICON, false, PILL_ENABLED::get),
                    new Row(PILL_TAP, false, PILL_ENABLED::get),
                    new Row(PILL_LONG_PRESS, false, PILL_ENABLED::get),
                    new Row(PILL_SWIPE, false, PILL_ENABLED::get),
                    new Row(PLAYER_TINT, false, Prefs::opensControls),
                    new Row(PLAYER_FLOW, false,
                            b -> opensControls(b) && PLAYER_TINT.get(b)),
                    new Row(PLAYER_LYRICS, false, Prefs::opensControls),
                    new Row(PILL_LINGER, false, PILL_ENABLED::get),
                    new Row(PILL_AOD, false, PILL_ENABLED::get),
                    new Row(PLAYER_LYRICS_SIZE, true,
                            b -> opensControls(b) && PLAYER_LYRICS.get(b)),
                    new Row(PLAYER_LYRICS_BLUR, true,
                            b -> opensControls(b) && PLAYER_LYRICS.get(b)),
                    new Row(PLAYER_BLUR, true, Prefs::opensControls),
                    new Row(PILL_CARD_DURATION, true, Prefs::opensControls),
                    new Row(PLAYER_DIM, true, Prefs::opensControls),
                    new Row(PILL_TEXT_SIZE, true, PILL_ENABLED::get),
                    new Row(PILL_HEIGHT, true, PILL_ENABLED::get),
                    new Row(PILL_WIDTH, true, PILL_ENABLED::get),
                    new Row(PILL_OFFSET, true, PILL_ENABLED::get),
                    new Row(PILL_PROGRESS, true, PILL_ENABLED::get),
                    new Row(PILL_YIELD, true, PILL_ENABLED::get))),
            // El tamaño del texto es el de la píldora.
            new Section("bubble", R.string.bubble_title, null, List.of(
                    new Row(BUBBLE_ENABLED, false, b -> true),
                    new Row(BUBBLE_ICONS, false, BUBBLE_ENABLED::get),
                    new Row(BUBBLE_ANNOUNCE, false, BUBBLE_ENABLED::get),
                    new Row(BUBBLE_AOD, false, BUBBLE_ENABLED::get),
                    new Row(BUBBLE_HEIGHT, true, BUBBLE_ENABLED::get),
                    new Row(BUBBLE_DURATION, true, BUBBLE_ENABLED::get))),
            new Section("shortcuts", R.string.shortcuts_title, null, List.of(
                    new Row(SHORTCUTS_ENABLED, false, b -> true),
                    // El mismo que en los ajustes rápidos: la linterna se enciende igual en los dos sitios.
                    new Row(CONTROLS_COLOR, false, SHORTCUTS_ENABLED::get),
                    new Row(SHORTCUTS_RING, false, SHORTCUTS_ENABLED::get))),
            new Section("island", R.string.island_title, null, List.of(
                    new Row(ISLAND_ENABLED, false, b -> true),
                    new Row(ISLAND_MUSIC, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_BANNERS, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_NOTES, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_CHARGING, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_TORCH, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_NOTICES, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_LOCKED, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_FACE, false,
                            b -> ISLAND_ENABLED.get(b) && ISLAND_LOCKED.get(b)),
                    new Row(ISLAND_LINGER, false,
                            b -> ISLAND_ENABLED.get(b) && ISLAND_MUSIC.get(b)),
                    new Row(ISLAND_TINT, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_TAP, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_HOLD, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_SWIPE, false, ISLAND_ENABLED::get),
                    new Row(ISLAND_FIRST, true, ISLAND_ENABLED::get),
                    new Row(ISLAND_SECONDS, true,
                            b -> ISLAND_ENABLED.get(b) && ISLAND_BANNERS.get(b)),
                    new Row(ISLAND_SIZE, true, ISLAND_ENABLED::get),
                    new Row(ISLAND_CHIPS, true,
                            b -> ISLAND_ENABLED.get(b) && ISLAND_NOTES.get(b)),
                    new Row(ISLAND_BRACKETS, true, ISLAND_ENABLED::get))),
            new Section("status", R.string.status_title, null, List.of(
                    new Row(STATUS_ENABLED, false, b -> true),
                    new Row(STATUS_COLOR, false, STATUS_ENABLED::get),
                    new Row(STATUS_CLOCK, false, STATUS_ENABLED::get),
                    new Row(STATUS_ROLL, false, STATUS_ENABLED::get),
                    new Row(STATUS_BATTERY, false, STATUS_ENABLED::get),
                    new Row(STATUS_NOTES, false, STATUS_ENABLED::get),
                    new Row(STATUS_WIFI, true, STATUS_ENABLED::get),
                    new Row(STATUS_MOBILE, true, STATUS_ENABLED::get),
                    new Row(STATUS_BLUETOOTH, true, STATUS_ENABLED::get),
                    new Row(STATUS_SILENT, true, STATUS_ENABLED::get),
                    new Row(STATUS_ALARM, true, STATUS_ENABLED::get),
                    new Row(STATUS_VPN, true, STATUS_ENABLED::get),
                    new Row(STATUS_HOTSPOT, true, STATUS_ENABLED::get),
                    new Row(STATUS_NFC, true, STATUS_ENABLED::get))),
            new Section("controls", R.string.controls_title, null, List.of(
                    new Row(CONTROLS_ENABLED, false, b -> true),
                    new Row(CONTROLS_COLOR, false, CONTROLS_COLORED),
                    new Row(CONTROLS_TILES, false, CONTROLS_ENABLED::get),
                    new Row(CONTROLS_LIGHT, false, CONTROLS_ENABLED::get),
                    new Row(CONTROLS_SONG, false, CONTROLS_ENABLED::get),
                    // La misma que la de las tarjetas: están en el mismo panel.
                    new Row(PANEL_OPACITY, false, b -> CONTROLS_COLORED.test(b)
                            && PILL_MATERIAL.get(b) != Material.PLAIN))),
            new Section("panel", R.string.panel_title, null, List.of(
                    new Row(PANEL_ENABLED, false, b -> true),
                    new Row(PANEL_LOCKED, false, PANEL_ENABLED::get),
                    new Row(PANEL_SPLIT, false, PANEL_ENABLED::get),
                    new Row(ISLAND_TINT, false, PANEL_ENABLED::get),
                    new Row(PANEL_OPACITY, false,
                            b -> PANEL_ENABLED.get(b) && PILL_MATERIAL.get(b) != Material.PLAIN))),
            new Section("volume", R.string.volume_title, null, List.of(
                    new Row(VOLUME_ENABLED, false, b -> true),
                    new Row(VOLUME_LOCKED, false, VOLUME_ENABLED::get),
                    new Row(VOLUME_SIDE, false, VOLUME_ENABLED::get),
                    new Row(VOLUME_HEIGHT, false, VOLUME_ENABLED::get),
                    new Row(VOLUME_COLOR, false, VOLUME_ENABLED::get),
                    new Row(VOLUME_LENGTH, true, VOLUME_ENABLED::get))),
            new Section("back", R.string.back_title, null, List.of(
                    new Row(BACK_ENABLED, false, b -> true),
                    new Row(BACK_SIZE, false, BACK_ENABLED::get),
                    // El de lo encendido en los ajustes rápidos: aquí, el de la flecha.
                    new Row(CONTROLS_COLOR, false, BACK_ENABLED::get))),
            new Section("power", R.string.power_title, null, List.of(
                    new Row(POWER_ENABLED, false, b -> true),
                    new Row(POWER_BLUR, false, POWER_ENABLED::get),
                    // El de las notificaciones y los ajustes rápidos.
                    new Row(PANEL_OPACITY, false, b -> POWER_ENABLED.get(b)
                            && PILL_MATERIAL.get(b) != Material.PLAIN))),
            new Section("pin", R.string.pin_title, null, List.of(
                    new Row(PIN_ENABLED, false, b -> true),
                    // El de lo encendido: es el que llena la tecla que se toca.
                    new Row(CONTROLS_COLOR, false, PIN_ENABLED::get),
                    new Row(PIN_DROPS, false, PIN_ENABLED::get))),
            new Section("print", R.string.print_title, null, List.of(
                    new Row(PRINT_ENABLED, false, b -> true),
                    new Row(PRINT_STYLE, false, PRINT_ENABLED::get),
                    new Row(PRINT_COLOR, false, PRINT_ENABLED::get),
                    new Row(PRINT_SIZE, false, PRINT_ENABLED::get),
                    new Row(PRINT_DROP, false, PRINT_ENABLED::get),
                    new Row(PRINT_RING, false, PRINT_ENABLED::get),
                    new Row(PRINT_ENTRANCE, false, PRINT_ENABLED::get),
                    new Row(PRINT_AOD, false, PRINT_ENABLED::get))),
            // Desde aquí, las del launcher; ver HOME.
            new Section("folders", R.string.folders_title, null, List.of(
                    new Row(FOLDERS_ENABLED, false, b -> true),
                    new Row(FOLDERS_BLUR, false, FOLDERS_ENABLED::get))),
            new Section("menu", R.string.menu_title, null, List.of(
                    new Row(MENU_ENABLED, false, b -> true))),
            new Section("drawer", R.string.drawer_title, null, List.of(
                    new Row(DRAWER_ENABLED, false, b -> true),
                    // El de las notificaciones y los ajustes rápidos.
                    new Row(PANEL_OPACITY, false, b -> DRAWER_ENABLED.get(b)
                            && PILL_MATERIAL.get(b) != Material.PLAIN))),
            new Section("desk", R.string.desk_title, null, List.of(
                    new Row(DESK_ENABLED, false, b -> true),
                    new Row(DESK_DOTS, false, DESK_ENABLED::get),
                    new Row(DESK_PRESS, false, DESK_ENABLED::get),
                    new Row(DESK_THEMED, false, DESK_ENABLED::get))),
            new Section("recents", R.string.recents_title, null, List.of(
                    new Row(RECENTS_ENABLED, false, b -> true),
                    new Row(RECENTS_LAYOUT, false, RECENTS_ENABLED::get),
                    new Row(RECENTS_AMOUNT, false, b -> RECENTS_ENABLED.get(b)
                            && RECENTS_LAYOUT.get(b) != CardLayout.STOCK),
                    new Row(RECENTS_SIZE, false, RECENTS_ENABLED::get),
                    new Row(RECENTS_DIM, false, RECENTS_ENABLED::get),
                    new Row(RECENTS_CORNERS, false, RECENTS_ENABLED::get),
                    // La línea es del estilo, y puede que no la lleve.
                    new Row(RECENTS_LINE, false, b -> RECENTS_ENABLED.get(b) && OUTLINE.get(b)),
                    new Row(RECENTS_BUTTONS, false, RECENTS_ENABLED::get),
                    new Row(RECENTS_CLEAR, false, RECENTS_ENABLED::get),
                    new Row(RECENTS_MEMORY, false, RECENTS_ENABLED::get),
                    new Row(RECENTS_SCREENSHOT, true, RECENTS_ENABLED::get),
                    new Row(RECENTS_BACK, true, RECENTS_ENABLED::get))),
            // Lo que comparten todas.
            new Section("style", R.string.style, null, List.of(
                    new Row(MAIN_COLOR, false, b -> true),
                    new Row(MAIN_HUE, false, MAIN_CUSTOM),
                    new Row(MAIN_SATURATION, false, MAIN_CUSTOM),
                    new Row(MOTION, false, b -> true),
                    new Row(PILL_MATERIAL, false, b -> true),
                    new Row(PILL_BACKGROUND, false, b -> true),
                    new Row(PILL_OPACITY, false, b -> true),
                    new Row(PILL_CORNERS, false, b -> true),
                    new Row(OUTLINE, false, b -> true),
                    new Row(PILL_BORDER, false, b -> PILL_MATERIAL.get(b) == Material.PLAIN),
                    new Row(PILL_TEXT_COLOR, true, b -> true),
                    new Row(PILL_FONT, true, b -> true),
                    new Row(HAPTICS, true, b -> true))));

    /**
     * Cómo se ve y se mueve todo: lo que se guarda en un estilo propio. Qué se enseña, los gestos y
     * dónde va cada cosa son de cada uno y de su móvil.
     */
    static final List<Setting> APPEARANCE = Stream.concat(
            SECTIONS.stream().filter(s -> any(s.key(), "exit", "ripple", "bouncer")).flatMap(
                    s -> Stream.concat(Stream.of(s.style()), s.rows().stream().map(Row::setting))),
            Stream.concat(LOOK.stream(), Stream.of(MAIN_COLOR, MAIN_HUE, MAIN_SATURATION, PILL_FONT,
                    PILL_SHAPE, PILL_ICON, PILL_TEXT_SIZE, PILL_HEIGHT, PILL_WIDTH, PILL_CARD_DURATION,
                    PLAYER_LYRICS_SIZE, PLAYER_LYRICS_BLUR, BUBBLE_HEIGHT, BUBBLE_DURATION,
                    ISLAND_SIZE, ISLAND_BRACKETS, VOLUME_LENGTH, PANEL_SPLIT, PANEL_OPACITY,
                    SHORTCUTS_RING, BACK_SIZE, POWER_BLUR, FOLDERS_BLUR, STATUS_CLOCK, STATUS_ROLL, STATUS_BATTERY)))
            .distinct().toList();

    /** Las partes que no pinta SystemUI, sino el launcher. */
    private static final List<String> HOME = List.of("folders", "menu", "drawer", "desk", "recents");

    /** Todos los de las páginas. */
    static final List<Setting> ALL = SECTIONS.stream().flatMap(s -> Stream.concat(
            Stream.ofNullable(s.style()), s.rows().stream().map(Row::setting))).distinct().toList();

    private Prefs() {}

    /** @return null si no hay ninguna */
    static Section section(String key) {
        return SECTIONS.stream().filter(s -> s.key().equals(key)).findFirst().orElse(null);
    }

    static boolean isHome(Section section) {
        return HOME.contains(section.key());
    }

    /** Las que están encendidas en el launcher. */
    public static List<String> atHome(Bundle b) {
        return HOME.stream().filter(key -> section(key).main().get(b)).toList();
    }

    public static boolean usesHome(Bundle b) {
        return !atHome(b).isEmpty();
    }

    public static int customColor(Bundle b) {
        return Color.HSVToColor(new float[] {RIPPLE_HUE.get(b), RIPPLE_SATURATION.percent(b),
                RIPPLE_BRIGHTNESS.percent(b)});
    }

    /** El principal que ha elegido el usuario; lo claro o lo oscuro lo pone cada parte. */
    public static int mainColor(Bundle b) {
        return Color.HSVToColor(new float[] {MAIN_HUE.get(b), MAIN_SATURATION.percent(b), 1f});
    }

    /** Copia de los ajustes que puede viajar a otro proceso. */
    public static Bundle toBundle(SharedPreferences prefs) {
        Bundle out = new Bundle();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            if (e.getValue() instanceof Integer i) out.putInt(e.getKey(), i);
            if (e.getValue() instanceof String s) out.putString(e.getKey(), s);
        }
        return out;
    }

    /** Si hay píldora y algo de ella abre el reproductor. */
    static boolean opensControls(Bundle b) {
        return PILL_ENABLED.get(b) && (PILL_SWIPE.get(b)
                || PILL_TAP.get(b) == PillView.Action.EXPAND
                || PILL_LONG_PRESS.get(b) == PillView.Action.EXPAND);
    }

    private static boolean any(Object value, Object... options) {
        return List.of(options).contains(value);
    }

    private static boolean not(Object value, Object... options) {
        return !any(value, options);
    }
}
