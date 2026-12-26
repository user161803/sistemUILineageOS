package dev.sysuitweaks;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.widget.LinearLayout;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Todas las apps, para ponerle a cada una su regla. Primero las que ya la tienen y las más recientes. */
public final class AppsActivity extends PageActivity {
    private static final int MOST_RECENT = 6;

    /** @param name su paquete */
    record App(String name, String label, Drawable icon) {}

    private LinearLayout list;
    /** Por orden alfabético; null mientras se leen. */
    private List<App> apps;
    private List<String> recent = List.of();

    @Override
    protected void onCreate(Bundle state) {
        setTitle(R.string.apps_title);
        super.onCreate(state);
        make.note(column, getString(R.string.apps_help));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        column.addView(list, Controls.wide());
        // Los dibujos de todas tardan lo suyo.
        new Thread(() -> {
            List<App> found = installed();
            runOnUiThread(() -> {
                apps = found;
                show();
            });
        }, "apps").start();
    }

    /** La regla se cambia en otra página. */
    @Override
    protected void onRestart() {
        super.onRestart();
        show();
    }

    /** Con la respuesta de SystemUI llegan las más recientes. */
    @Override
    void onModuleActive() {
        // Si ya se está buscando, que no se mueva nada.
        if (!recent.equals(SettingsProvider.recentApps) && scroll.getScrollY() == 0) show();
    }

    private List<App> installed() {
        PackageManager packages = getPackageManager();
        Map<String, App> found = new TreeMap<>();
        for (ResolveInfo one : packages.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            ApplicationInfo app = one.activityInfo.applicationInfo;
            if (app.packageName.equals(getPackageName())) continue;
            found.computeIfAbsent(app.packageName, name -> new App(name,
                    app.loadLabel(packages).toString(), app.loadIcon(packages)));
        }
        List<App> sorted = new ArrayList<>(found.values());
        sorted.sort(Comparator.comparing(App::label, Collator.getInstance()));
        return sorted;
    }

    private void show() {
        if (apps == null) return;
        list.removeAllViews();
        recent = SettingsProvider.recentApps;
        Map<String, AppRule> rules = AppRule.all(current());
        List<App> left = new ArrayList<>(apps);
        List<App> own = left.stream().filter(app -> rules.containsKey(app.name())).toList();
        left.removeAll(own);
        List<App> last = left.stream().filter(app -> recent.contains(app.name()))
                .sorted(Comparator.comparing(app -> recent.indexOf(app.name())))
                .limit(MOST_RECENT).toList();
        left.removeAll(last);
        show(R.string.apps_own, own, rules);
        show(R.string.apps_recent, last, rules);
        show(own.isEmpty() && last.isEmpty() ? 0 : R.string.apps_rest, left, rules);
    }

    /** @param heading 0 para no poner ninguno */
    private void show(int heading, List<App> some, Map<String, AppRule> rules) {
        if (some.isEmpty()) return;
        if (heading != 0) make.heading(list, heading);
        LinearLayout group = make.group(list);
        for (App app : some) {
            AppRule rule = rules.getOrDefault(app.name(), AppRule.NONE);
            String where = rule.where() == AppRule.Where.EVERYWHERE ? null
                    : getResources().getStringArray(R.array.app_where_names)[rule.where().ordinal()];
            make.app(group, app.icon(), app.label(), where, rule.color(), () -> startActivity(
                    new Intent(this, AppActivity.class).putExtra(AppActivity.APP, app.name())));
        }
    }

    /** @return cuántas la tienen, en una línea */
    static String summary(PageActivity page) {
        int count = AppRule.all(page.current()).size();
        return count == 0 ? page.getString(R.string.apps_none)
                : page.getResources().getQuantityString(R.plurals.apps_count, count, count);
    }
}
