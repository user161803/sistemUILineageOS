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
    private final Runnable noAnswer = () -> showWarning(R.string.inactive);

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
            if (SettingsProvider.paused) {
                showWarning(R.string.paused);
            } else if (version == BuildConfig.VERSION_CODE) {
                hideWarning();
                onModuleActive();
            } else {
                showWarning(R.string.outdated);
            }
        };
        SettingsProvider.onWallpaper = this::onWallpaper;
        toolbar.postDelayed(noAnswer, ANSWER_TIMEOUT_MS);
        // De paso, el fondo de pantalla: puede haber cambiado.
        save(prefs.edit().putString(SettingsProvider.WALLPAPER_REQUEST, "1"));
    }

    @Override
    protected void onPause() {
        super.onPause();
        SettingsProvider.onSystemUiRead = null;
        SettingsProvider.onWallpaper = null;
        toolbar.removeCallbacks(noAnswer);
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
        showWarning(R.string.restarting);
        if (loadedVersion >= SettingsProvider.FIRST_RESTARTABLE) {
            loadedVersion = 0;
            save(prefs.edit().putString(SettingsProvider.RESTART_REQUEST,
                    UUID.randomUUID().toString()));
            toolbar.postDelayed(noAnswer, RESTART_TIMEOUT_MS);
            return;
        }
        new Thread(() -> {
            boolean done = killWithRoot();
            runOnUiThread(() -> {
                if (!done) showWarning(R.string.no_root);
                else if (SettingsProvider.onSystemUiRead != null) {
                    toolbar.postDelayed(noAnswer, RESTART_TIMEOUT_MS);
                }
            });
        }).start();
    }

    /** Puede tardar: el gestor de root pregunta al usuario. */
    private static boolean killWithRoot() {
        try {
            return new ProcessBuilder("su", "-c", "kill $(pidof com.android.systemui)")
                    .redirectErrorStream(true)
                    .redirectOutput(new File("/dev/null"))
                    .start().waitFor() == 0;
        } catch (IOException | InterruptedException e) {
            return false; // Sin root, o el gestor lo oculta a esta app.
        }
    }

    private void showWarning(int message) {
        hideWarning();
        boolean busy = message == R.string.restarting;
        LinearLayout group = make.group(column, busy ? Controls.HIGHLIGHT : Controls.WARNING);
        LinearLayout inside = new LinearLayout(this);
        inside.setOrientation(LinearLayout.VERTICAL);
        inside.setPadding(0, make.dp(16), 0, make.dp(busy ? 4 : 12));
        group.addView(inside, Controls.wide());
        make.note(inside, getString(message)).setTextColor(make.color(
                busy ? Controls.ON_HIGHLIGHT : Controls.ON_WARNING));
        if (!busy) {
            MaterialButton restart = new MaterialButton(this);
            restart.setText(message == R.string.paused ? R.string.resume : R.string.restart);
            restart.setOnClickListener(v -> restartSystemUi());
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

    void turn(Prefs.BoolPref pref, boolean on) {
        save(prefs.edit().putInt(pref.key(), on ? 1 : 0));
    }

    Bundle current() {
        return Prefs.toBundle(prefs);
    }
}
