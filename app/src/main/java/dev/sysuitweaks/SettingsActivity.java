package dev.sysuitweaks;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.RippleEffect;

public final class SettingsActivity extends Activity {
    private SharedPreferences prefs;
    private PreviewView preview;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean active = openPrefs();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });

        preview = new PreviewView(this);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(190), dp(290));
        previewParams.gravity = Gravity.CENTER_HORIZONTAL;
        previewParams.topMargin = previewParams.bottomMargin = dp(16);
        root.addView(preview, previewParams);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), 0, dp(24), dp(24));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        text(getString(active ? R.string.active : R.string.inactive), 14, active ? 0 : 1);

        section(R.string.exit_title, R.array.exit_names, ExitEffect.values(),
                Prefs.EXIT_STYLE, Prefs.exitStyle(prefs),
                Prefs.EXIT_DURATION, Prefs.exitDuration(prefs), 150, 900,
                Prefs.EXIT_INTENSITY,
                () -> preview.playExit(Prefs.exitStyle(prefs), Prefs.exitDuration(prefs),
                        Prefs.intensity(prefs, Prefs.EXIT_INTENSITY)));
        // SystemUI retira la onda a los 800 ms.
        section(R.string.ripple_title, R.array.ripple_names, RippleEffect.values(),
                Prefs.RIPPLE_STYLE, Prefs.rippleStyle(prefs),
                Prefs.RIPPLE_DURATION, Prefs.rippleDuration(prefs), 200, 800,
                Prefs.RIPPLE_INTENSITY,
                () -> preview.playRipple(Prefs.rippleStyle(prefs), Prefs.rippleDuration(prefs),
                        Prefs.intensity(prefs, Prefs.RIPPLE_INTENSITY)));
        // El móvil no se desbloquea hasta que acaba: por eso el máximo es bajo.
        section(R.string.bouncer_title, R.array.bouncer_names, BouncerEffect.values(),
                Prefs.BOUNCER_STYLE, Prefs.bouncerStyle(prefs),
                Prefs.BOUNCER_DURATION, Prefs.bouncerDuration(prefs), 100, 500,
                Prefs.BOUNCER_INTENSITY,
                () -> preview.playBouncer(Prefs.bouncerStyle(prefs), Prefs.bouncerDuration(prefs),
                        Prefs.intensity(prefs, Prefs.BOUNCER_INTENSITY)));

        setContentView(root);
    }

    /**
     * Con el módulo activo, el framework permite MODE_WORLD_READABLE para que SystemUI pueda leer
     * las preferencias. Sin él, Android lanza SecurityException.
     */
    @SuppressWarnings("deprecation")
    private boolean openPrefs() {
        try {
            prefs = getSharedPreferences(Prefs.FILE, Context.MODE_WORLD_READABLE);
            return true;
        } catch (SecurityException e) {
            prefs = getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE);
            return false;
        }
    }

    private <E extends Enum<E>> void section(int title, int names, E[] values,
            String styleKey, E style, String durationKey, int duration, int min, int max,
            String intensityKey, Runnable play) {
        TextView heading = text(getString(title), 20, 0);
        heading.setPadding(0, dp(24), 0, dp(4));
        heading.setAccessibilityHeading(true);

        Spinner spinner = new Spinner(this);
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(
                this, names, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setMinimumHeight(dp(48));
        spinner.setContentDescription(getString(title));
        spinner.setSelection(style.ordinal());
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            private int last = style.ordinal();

            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == last) return; // Android avisa también al crear la lista.
                last = position;
                prefs.edit().putString(styleKey, values[position].name()).apply();
                play.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        content.addView(spinner);

        slider(R.string.duration, durationKey, duration, min, max, 10, play);
        slider(R.string.intensity, intensityKey,
                prefs.getInt(intensityKey, Prefs.DEFAULT_INTENSITY), 0, 100, 5, play);

        Button button = new Button(this);
        button.setText(R.string.play);
        button.setOnClickListener(v -> play.run());
        content.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private void slider(int label, String key, int value, int min, int max, int step,
            Runnable play) {
        TextView caption = text(getString(label, value), 14, 0);
        SeekBar bar = new SeekBar(this);
        bar.setMin(min / step);
        bar.setMax(max / step);
        bar.setProgress(value / step);
        bar.setMinimumHeight(dp(48));
        bar.setStateDescription(caption.getText());
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                caption.setText(getString(label, progress * step));
                bar.setStateDescription(caption.getText());
                prefs.edit().putInt(key, progress * step).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                play.run();
            }
        });
        content.addView(bar);
    }

    private TextView text(String value, int sp, int bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTypeface(null, bold);
        view.setPadding(0, dp(8), 0, 0);
        content.addView(view);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
