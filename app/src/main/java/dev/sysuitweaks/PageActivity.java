package dev.sysuitweaks;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

/**
 * Una página con el aspecto de las de los Ajustes de Android: título que se despliega al tirar,
 * y filas. De paso comprueba que el módulo funcione, y avisa si no.
 */
abstract class PageActivity extends AppCompatActivity {
    private static final long ANSWER_TIMEOUT_MS = 2000;
    private static final long RESTART_TIMEOUT_MS = 20000;
    private static final int TITLE_DP = 179;
    private static final int BAR_DP = 56;
    /** La vista previa ocupa esta parte del alto, sin pasarse. */
    private static final float PREVIEW_PART = 0.4f;
    private static final int PREVIEW_MOST_DP = 380;

    SharedPreferences prefs;
    Controls make;
    MaterialToolbar toolbar;
    /** Donde va el contenido, de arriba abajo. */
    LinearLayout column;
    NestedScrollView scroll;
    /** Null en las que no la tienen. */
    PreviewView preview;
    /** Aviso de que algo no va; null si no hay ninguno. */
    private View warning;
    /** Versión del módulo cargada en SystemUI; 0 si no se sabe. */
    private int loadedVersion;
    /** Y en el launcher. */
    private int homeVersion;
    /** Qué le pasa a cada uno; 0 si nada. */
    private int trouble;
    private int homeTrouble;
    private final Runnable noAnswer = () -> setTrouble(R.string.inactive);
    private final Runnable noHome = () -> setHomeTrouble(R.string.home_inactive);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = SettingsProvider.prefs(this);
        make = new Controls(this);

        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(make.dp(16), make.dp(8), make.dp(16), 0);
        scroll = new NestedScrollView(this);
        scroll.addView(column);
        scroll.setClipToPadding(false);

        // La vista previa se queda quieta: encima de las filas, o al lado con el móvil tumbado.
        boolean sideways = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(sideways ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        View stage = stage(sideways);
        if (stage != null) {
            body.addView(stage, sideways ? new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f) : Controls.wide());
        }
        body.addView(scroll, sideways ? new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f) : new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        CoordinatorLayout root = new CoordinatorLayout(this);
        root.setBackgroundColor(background());
        root.addView(titleBar(), new CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        CoordinatorLayout.LayoutParams below = new CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        below.setBehavior(new AppBarLayout.ScrollingViewBehavior());
        root.addView(body, below);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, 0);
            // La lista pasa por debajo de la barra de gestos.
            scroll.setPadding(0, 0, 0, bars.bottom + make.dp(12));
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
    }

    /** @return lo que se queda siempre a la vista, o null */
    View stage(boolean sideways) {
        return null;
    }

    /** Para las que enseñan {@link #preview}: se repite al tocarla, y si cambia el fondo de pantalla. */
    void play() {}

    /** Si lo de esta página lo pinta el launcher, que entonces también tiene que contestar. */
    boolean needsHome() {
        return false;
    }

    /** Crea {@link #preview} y la deja lista para {@link #stage}. */
    final View preview(boolean sideways) {
        float screen = getResources().getConfiguration().screenHeightDp;
        float height = Math.min(PREVIEW_MOST_DP, screen * (sideways ? 0.6f : PREVIEW_PART));
        float zoom = height / PreviewView.HEIGHT_DP;
        preview = new PreviewView(this, zoom);
        preview.setWallpaper(SettingsProvider.wallpaper);
        preview.setContentDescription(getString(R.string.play));
        preview.setOnClickListener(v -> play());
        FrameLayout frame = new FrameLayout(this);
        frame.addView(preview, new FrameLayout.LayoutParams(
                make.dp(Math.round(PreviewView.WIDTH_DP * zoom)), make.dp(Math.round(height)),
                Gravity.CENTER_HORIZONTAL));
        View again = make.round(R.drawable.ic_replay, this::play);
        // Es lo mismo que tocarla, que es lo que oye TalkBack.
        again.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(
                make.dp(48), make.dp(48), Gravity.BOTTOM | Gravity.END);
        corner.setMarginEnd(make.dp(16));
        frame.addView(again, corner);
        frame.setPadding(0, make.dp(4), 0, make.dp(8));
        return frame;
    }

    private int background() {
        return make.color(com.google.android.material.R.attr.colorSurfaceContainer);
    }

    private View titleBar() {
        toolbar = new MaterialToolbar(this);
        toolbar.setBackgroundColor(0);
        toolbar.setContentInsetStartWithNavigation(make.dp(64));
        // Desde el lanzador no hay a dónde volver.
        if (!isTaskRoot()) {
            toolbar.setNavigationIcon(R.drawable.ic_back);
            toolbar.setNavigationContentDescription(R.string.back);
            toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        }
        toolbar.getMenu().add(R.string.restart).setOnMenuItemClickListener(item -> {
            restartSystemUi();
            return true;
        });

        CollapsingToolbarLayout title = new CollapsingToolbarLayout(this);
        title.setTitle(getTitle());
        title.setTitleCollapseMode(CollapsingToolbarLayout.TITLE_COLLAPSE_MODE_FADE);
        title.setMaxLines(3);
        title.setCollapsedTitleTextAppearance(R.style.Text_PageTitle);
        title.setExpandedTitleTextAppearance(R.style.Text_PageTitle_Large);
        title.setExpandedTitleGravity(Gravity.BOTTOM | Gravity.START);
        title.setExpandedTitleMargin(make.dp(24), 0, make.dp(24), make.dp(28));
        title.setBackgroundColor(background());
        title.setContentScrimColor(background());
        title.setStatusBarScrim(null);
        CollapsingToolbarLayout.LayoutParams pinned = new CollapsingToolbarLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, make.dp(BAR_DP));
        if (!isTaskRoot()) pinned.setMarginStart(make.dp(16));
        pinned.setCollapseMode(CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_PIN);
        title.addView(toolbar, pinned);

        AppBarLayout bar = new AppBarLayout(this);
        bar.setBackgroundColor(background());
        bar.setStateListAnimator(null);
        bar.setElevation(0f);
        AppBarLayout.LayoutParams params = new AppBarLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, make.dp(TITLE_DP));
        params.setScrollFlags(AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL
                | AppBarLayout.LayoutParams.SCROLL_FLAG_EXIT_UNTIL_COLLAPSED
                | AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP);
        bar.addView(title, params);
        bar.setExpanded(false, false);
        return bar;
    }

    /** Pide a SystemUI que relea los ajustes: si lo hace, el módulo funciona de verdad. */
    @Override
    protected void onResume() {
        super.onResume();
        SettingsProvider.onSystemUiRead = version -> {
            toolbar.removeCallbacks(noAnswer);
            loadedVersion = version;
            boolean current = version == BuildConfig.VERSION_CODE;
            setTrouble(SettingsProvider.paused ? R.string.paused : current ? 0 : R.string.outdated);
            if (trouble == 0) onModuleActive();
        };
        SettingsProvider.onHomeRead = version -> {
            toolbar.removeCallbacks(noHome);
            homeVersion = version;
            boolean current = version == BuildConfig.VERSION_CODE;
            setHomeTrouble(!needsHome() ? 0 : SettingsProvider.homePaused ? R.string.home_paused
                    : current ? 0 : R.string.home_outdated);
        };
        SettingsProvider.onWallpaper = this::onWallpaper;
        toolbar.postDelayed(noAnswer, ANSWER_TIMEOUT_MS);
        if (needsHome()) toolbar.postDelayed(noHome, ANSWER_TIMEOUT_MS);
        else setHomeTrouble(0);
        // De paso, el fondo de pantalla: puede haber cambiado.
        save(prefs.edit().putString(SettingsProvider.WALLPAPER_REQUEST, "1"));
    }

    @Override
    protected void onPause() {
        super.onPause();
        SettingsProvider.onSystemUiRead = null;
        SettingsProvider.onHomeRead = null;
        SettingsProvider.onWallpaper = null;
        toolbar.removeCallbacks(noAnswer);
        toolbar.removeCallbacks(noHome);
    }

    void onModuleActive() {}

    private void onWallpaper() {
        if (preview == null) return;
        preview.setWallpaper(SettingsProvider.wallpaper);
        play();
    }

    /**
     * Carga la versión nueva del módulo sin reiniciar el móvil. Lo hace el propio módulo; si el
     * que está cargado no sabe o no hay ninguno, se recurre a root.
     */
    private void restartSystemUi() {
        toolbar.removeCallbacks(noAnswer);
        setTrouble(R.string.restarting);
        if (loadedVersion >= SettingsProvider.FIRST_RESTARTABLE) {
            loadedVersion = 0;
            save(prefs.edit().putString(SettingsProvider.RESTART_REQUEST,
                    UUID.randomUUID().toString()));
            toolbar.postDelayed(noAnswer, RESTART_TIMEOUT_MS);
            return;
        }
        new Thread(() -> {
            boolean done = killWithRoot("com.android.systemui");
            runOnUiThread(() -> {
                if (!done) setTrouble(R.string.no_root);
                else if (SettingsProvider.onSystemUiRead != null) {
                    toolbar.postDelayed(noAnswer, RESTART_TIMEOUT_MS);
                }
            });
        }).start();
    }

    /** Lo mismo con el launcher. La primera vez no sabe hacerlo solo: aún no tiene dentro el módulo. */
    private void restartHome() {
        toolbar.removeCallbacks(noHome);
        setHomeTrouble(R.string.home_restarting);
        if (homeVersion > 0) {
            homeVersion = 0;
            save(prefs.edit().putString(SettingsProvider.HOME_RESTART_REQUEST,
                    UUID.randomUUID().toString()));
            toolbar.postDelayed(noHome, RESTART_TIMEOUT_MS);
            return;
        }
        new Thread(() -> {
            boolean done = killWithRoot("com.android.launcher3");
            runOnUiThread(() -> {
                if (!done) setHomeTrouble(R.string.home_no_root);
                else if (SettingsProvider.onHomeRead != null) {
                    toolbar.postDelayed(noHome, RESTART_TIMEOUT_MS);
                }
            });
        }).start();
    }

    /** Puede tardar: el gestor de root pregunta al usuario. */
    private static boolean killWithRoot(String process) {
        try {
            return new ProcessBuilder("su", "-c", "kill $(pidof " + process + ")")
                    .redirectErrorStream(true)
                    .redirectOutput(new File("/dev/null"))
                    .start().waitFor() == 0;
        } catch (IOException | InterruptedException e) {
            return false; // Sin root, o el gestor lo oculta a esta app.
        }
    }

    private void setTrouble(int message) {
        trouble = message;
        showTrouble();
    }

    private void setHomeTrouble(int message) {
        homeTrouble = message;
        showTrouble();
    }

    /** De una en una, y primero lo de SystemUI: sin él no funciona nada. */
    private void showTrouble() {
        if (trouble != 0) showWarning(trouble, this::restartSystemUi);
        else if (homeTrouble != 0) showWarning(homeTrouble, this::restartHome);
        else hideWarning();
    }

    private void showWarning(int message, Runnable restarts) {
        hideWarning();
        boolean busy = message == R.string.restarting || message == R.string.home_restarting;
        LinearLayout group = make.group(column, busy ? Controls.HIGHLIGHT : Controls.WARNING);
        LinearLayout inside = new LinearLayout(this);
        inside.setOrientation(LinearLayout.VERTICAL);
        inside.setPadding(0, make.dp(16), 0, make.dp(busy ? 4 : 12));
        group.addView(inside, Controls.wide());
        make.note(inside, getString(message)).setTextColor(make.color(
                busy ? Controls.ON_HIGHLIGHT : Controls.ON_WARNING));
        if (!busy) {
            MaterialButton restart = new MaterialButton(this);
            restart.setText(message == R.string.paused || message == R.string.home_paused
                    ? R.string.resume
                    : message == homeTrouble ? R.string.home_restart : R.string.restart);
            restart.setOnClickListener(v -> restarts.run());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.leftMargin = params.rightMargin = make.dp(16);
            inside.addView(restart, params);
        }
        warning = group;
        // Lo primero de todo.
        column.removeView(warning);
        column.addView(warning, 0);
    }

    private void hideWarning() {
        if (warning != null) column.removeView(warning);
        warning = null;
    }

    /** Abre la página de una parte. */
    void open(String section) {
        startActivity(new Intent(this, SectionActivity.class)
                .putExtra(SectionActivity.SECTION, section));
    }

    void save(SharedPreferences.Editor edit) {
        edit.apply();
        SettingsProvider.notifyChanged(this);
    }

    /** Una parte entera. */
    void turn(Prefs.Section section, boolean on) {
        SharedPreferences.Editor edit = prefs.edit();
        section.turn(prefs, edit, on);
        save(edit);
    }

    void turn(Prefs.BoolPref pref, boolean on) {
        save(prefs.edit().putInt(pref.key(), on ? 1 : 0));
    }

    Bundle current() {
        return Prefs.toBundle(prefs);
    }
}
