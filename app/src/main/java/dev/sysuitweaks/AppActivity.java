package dev.sysuitweaks;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;

/** La regla de una app: dónde sale y de qué color, con una notificación suya de muestra. */
public final class AppActivity extends PageActivity {
    /** Su paquete. */
    static final String APP = "app";

    private String app;
    private CharSequence label;
    private Drawable icon;
    private LinearLayout options;

    @Override
    protected void onCreate(Bundle state) {
        app = getIntent().getStringExtra(APP);
        PackageManager packages = getPackageManager();
        try {
            ApplicationInfo info = packages.getApplicationInfo(app, 0);
            label = info.loadLabel(packages);
            icon = info.loadIcon(packages).mutate();
        } catch (PackageManager.NameNotFoundException e) {
            // Se ha desinstalado con la lista abierta.
            super.onCreate(state);
            finish();
            return;
        }
        setTitle(label);
        super.onCreate(state);
        toolbar.getMenu().add(R.string.reset).setOnMenuItemClickListener(item -> {
            reset();
            return true;
        });
        options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        column.addView(options, Controls.wide());
        show();
        play();
    }

    @Override
    View stage(boolean sideways) {
        return icon == null ? null : preview(sideways);
    }

    @Override
    void play() {
        preview.playApp(app, label.toString(), icon, current());
    }

    void reset() {
        put(AppRule.NONE);
        show();
    }

    private void show() {
        options.removeAllViews();
        AppRule rule = AppRule.of(current(), app);
        make.heading(options, R.string.app_where);
        make.options(make.group(options), getResources().getStringArray(R.array.app_where_names),
                getResources().getStringArray(R.array.app_where_details), rule.where().ordinal(),
                which -> put(new AppRule(AppRule.Where.values()[which],
                        AppRule.of(current(), app).color())));
        make.note(options, getString(R.string.app_where_help));
        make.heading(options, R.string.color);
        make.colors(make.group(options), getResources().getIntArray(R.array.app_colors),
                getResources().getStringArray(R.array.app_color_names), rule.color(),
                color -> put(new AppRule(AppRule.of(current(), app).where(), color)));
        make.note(options, getString(R.string.app_color_help));
        make.action(make.group(options), getString(R.string.app_android), () -> startActivity(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, app)));
    }

    private void put(AppRule rule) {
        var edit = prefs.edit();
        rule.put(edit, app);
        save(edit);
        play();
    }
}
