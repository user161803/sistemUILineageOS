package dev.sysuitweaks;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.RadioButton;

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.Pose;
import dev.sysuitweaks.anim.RippleEffect;
import dev.sysuitweaks.pill.CardLayout;
import dev.sysuitweaks.pill.Glide;

/**
 * Una opción en pequeño, con el mismo cálculo que harán SystemUI o el launcher. Quieta enseña un momento a
 * medias, que es lo que distingue a una de otra; al tocarla, entera.
 */
final class EffectTile extends FrameLayout {
    private static final int ROUND_DP = 14;
    private static final int RING_DP = 2;
    private static final int GAP_DP = 3;
    private static final float TALL = 1.22f;
    private static final int CHOOSE_MS = 320;
    private static final int PRESS_MS = 180;
    private static final float SINK = 0.05f;
    /** En qué momento se queda, y lo que se ve entonces de lo que se va y de donde estaba. */
    private static final float EXIT_AT = 0.68f;
    private static final float RIPPLE_AT = 0.42f;
    private static final float BOUNCER_AT = 0.6f;
    private static final float GHOST = 0.22f;
    private static final float LEAST_MS = 420;
    private static final int BACK_MS = 260;
    private static final int CARDS_MS = 1300;
    /** Lo que mediría la pantalla que se encoge, y a qué altura está el sensor. */
    private static final float SCREEN_DP = 240f;
    private static final float SENSOR = 0.62f;

    /** Lo que enseña, en cualquier momento. */
    private interface Scene {
        void at(float p);
    }

    private final FrameLayout screen;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF around = new RectF();
    private final Glide chosen = Glide.fraction(this::invalidate);
    private final Glide press = Glide.fraction(this::sink);
    private final Glide back = Glide.fraction(this::rest);
    private final Prefs.EnumPref<?> pref;
    private final int which;
    private final Bundle settings;
    private final int accent;
    private Scene scene;
    /** Donde estaba lo que se va: solo se ve parado. */
    private View ghost;
    /** Lo que se va; al volver, aparece poco a poco. */
    private View moving;
    private float restsAt;
    private int duration;
    private Animator running;

    /**
     * @param which cuál, por su orden en la lista
     * @param accent el color de lo elegido
     */
    EffectTile(Context context, Prefs.EnumPref<?> pref, int which, int accent) {
        super(context);
        this.pref = pref;
        this.which = which;
        this.accent = accent;
        // Con lo demás de serie: se compara la forma, no lo que se haya retocado.
        settings = new Bundle();
        settings.putString(pref.key(), pref.values()[which].name());
        setWillNotDraw(false);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(dp(RING_DP));
        ring.setColor(accent);

        screen = new FrameLayout(context);
        screen.setBackground(wall());
        screen.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(ROUND_DP));
            }
        });
        screen.setClipToOutline(true);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        int out = dp(RING_DP + GAP_DP);
        params.setMargins(out, out, out, out);
        addView(screen, params);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        screen.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        // Los efectos necesitan saber cuánto mide.
        screen.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight,
                oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                view.post(this::stage);
            }
        });
    }

    /** Como una pantalla, pero algo más baja para que quepan. */
    @Override
    protected void onMeasure(int width, int height) {
        int tall = Math.round(MeasureSpec.getSize(width) * TALL);
        super.onMeasure(width, MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY));
    }

    void choose(boolean on, boolean atOnce) {
        setSelected(on);
        if (atOnce) chosen.set(on ? 1f : 0f);
        else chosen.springTo(on ? 1f : 0f, CHOOSE_MS);
    }

    /** Monta su pantalla y la deja a medias. */
    private void stage() {
        if (screen.getWidth() == 0 || running != null) return;
        screen.removeAllViews();
        ghost = moving = null;
        if (pref == Prefs.EXIT_STYLE) exit();
        else if (pref == Prefs.RIPPLE_STYLE) ripple();
        else if (pref == Prefs.BOUNCER_STYLE) bouncer();
        else cards();
        back.set(1f);
        rest();
    }

    private void exit() {
        ExitEffect.Params params = new ExitEffect.Params(settings);
        duration = params.duration;
        restsAt = EXIT_AT;
        if (params.style == ExitEffect.CUSTOM) {
            sign(R.drawable.ic_custom);
            return;
        }
        ghost = new LockScreen(getContext(), true, true);
        FrameLayout both = new FrameLayout(getContext());
        View clock = new LockScreen(getContext(), true, false);
        View cards = new LockScreen(getContext(), false, true);
        both.addView(clock);
        both.addView(cards);
        moving = both;
        screen.addView(ghost);
        screen.addView(both);
        Pose pose = new Pose();
        Pose.Base clockBase = new Pose.Base(clock);
        Pose.Base cardsBase = new Pose.Base(cards);
        int width = screen.getWidth();
        int height = screen.getHeight();
        scene = p -> {
            // Con las vistas aún sin medir girarían sobre una esquina.
            for (View view : new View[] {clock, cards}) {
                view.setPivotX(width / 2f);
                view.setPivotY(height / 2f);
            }
            params.pose(p, false, width, height, pose);
            clockBase.apply(pose);
            params.pose(p, true, width, height, pose);
            cardsBase.apply(pose);
        };
    }

    private void ripple() {
        RippleEffect.Params params = new RippleEffect.Params(settings);
        duration = params.duration;
        restsAt = RIPPLE_AT;
        float[] progress = {1f};
        View view = new View(getContext()) {
            @Override
            protected void onDraw(Canvas canvas) {
                // El efecto cuenta con una pantalla entera: se dibuja así y se encoge.
                float scale = getWidth() / dpf(SCREEN_DP);
                canvas.scale(scale, scale);
                float width = getWidth() / scale;
                float height = getHeight() / scale;
                params.draw(canvas, progress[0], width / 2f, height * SENSOR, width, height, accent);
            }
        };
        screen.addView(view);
        scene = p -> {
            progress[0] = p;
            view.invalidate();
        };
    }

    private void bouncer() {
        BouncerEffect.Params params = new BouncerEffect.Params(settings);
        duration = params.duration;
        restsAt = BOUNCER_AT;
        ghost = keys();
        moving = keys();
        screen.addView(ghost, center());
        screen.addView(moving, center());
        // Las teclas se reparten el turno según dónde están: antes hay que colocarlas.
        int size = MeasureSpec.makeMeasureSpec(screen.getWidth(), MeasureSpec.AT_MOST);
        moving.measure(size, MeasureSpec.makeMeasureSpec(screen.getHeight(), MeasureSpec.AT_MOST));
        int left = (screen.getWidth() - moving.getMeasuredWidth()) / 2;
        int top = (screen.getHeight() - moving.getMeasuredHeight()) / 2;
        moving.layout(left, top, left + moving.getMeasuredWidth(), top + moving.getMeasuredHeight());
        BouncerEffect.Frames frames = new BouncerEffect.Frames(params, moving);
        scene = params.style == BouncerEffect.INSTANT
                ? p -> moving.setAlpha(p < 0.5f ? 1f : 0f) : frames::at;
    }

    /** Las apps recientes, pasando de una a otra y volviendo. */
    private void cards() {
        duration = CARDS_MS;
        restsAt = 0f;
        SmallCards view = new SmallCards(getContext(), CardLayout.values()[which]);
        screen.addView(view);
        scene = p -> {
            view.page = 0.5f - 0.5f * (float) Math.cos(2 * Math.PI * p);
            view.invalidate();
        };
    }

    /** Lo que no se puede dibujar sin elegir antes cómo es. */
    private void sign(int icon) {
        ImageView image = new ImageView(getContext());
        image.setImageResource(icon);
        image.setImageTintList(ColorStateList.valueOf(0xE6FFFFFF));
        screen.addView(image, new LayoutParams(dp(28), dp(28), Gravity.CENTER));
        scene = p -> { };
    }

    private void rest() {
        if (scene == null || running != null) return;
        scene.at(restsAt);
        float here = Math.max(0f, Math.min(1f, back.get()));
        if (ghost != null) ghost.setAlpha(GHOST * here);
        // A medias ya se habría desvanecido: aquí importa ver hacia dónde va.
        if (moving != null) {
            if (moving instanceof FrameLayout both) {
                for (int i = 0; i < both.getChildCount(); i++) solid(both.getChildAt(i), here);
            } else {
                solid(moving, here);
            }
        }
    }

    private static void solid(View view, float here) {
        view.setAlpha(view.getAlpha() == 0f ? 0f : Math.max(view.getAlpha(), 0.85f) * here);
    }

    /** El efecto entero, y luego vuelve a donde estaba. */
    void play() {
        if (scene == null) return;
        if (running != null) running.cancel();
        back.stop();
        if (ghost != null) ghost.setAlpha(0f);
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setInterpolator(new LinearInterpolator());
        animator.setDuration((long) Math.max(LEAST_MS, duration));
        animator.addUpdateListener(a -> scene.at((float) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                running = null;
                back.set(0f);
                rest();
                back.springTo(1f, BACK_MS);
            }
        });
        running = animator;
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (running != null) running.cancel();
        for (Glide glide : new Glide[] {chosen, press, back}) glide.stop();
    }

    /** Las teclas de dentro son de adorno. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return true;
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (press != null) press.springTo(isPressed() ? 1f : 0f, PRESS_MS);
    }

    private void sink() {
        float scale = 1f - SINK * press.get();
        setScaleX(scale);
        setScaleY(scale);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float on = Math.max(0f, chosen.get());
        if (on == 0f) return;
        // El aro sale de la propia pantalla.
        float in = dp(RING_DP + GAP_DP) * (1f - Math.min(1f, on)) + dp(RING_DP) / 2f;
        around.set(in, in, getWidth() - in, getHeight() - in);
        ring.setAlpha(Math.round(255 * Math.min(1f, on)));
        float corner = dp(ROUND_DP + GAP_DP + RING_DP) - in;
        canvas.drawRoundRect(around, corner, corner, ring);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(RadioButton.class.getName());
        info.setCheckable(true);
        info.setChecked(isSelected());
    }

    private static GradientDrawable wall() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF16454F, 0xFF1F7268});
    }

    private GridLayout keys() {
        GridLayout grid = new GridLayout(getContext());
        grid.setColumnCount(3);
        int size = Math.round(Math.min(screen.getWidth() / 4.6f, screen.getHeight() / 6f));
        int gap = Math.max(1, size / 7);
        for (int i = 0; i < 12; i++) {
            View key = new View(getContext());
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(0xD9FFFFFF);
            key.setBackground(dot);
            // Así reconoce BouncerEffect las teclas, igual que en SystemUI.
            key.setClickable(true);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = params.height = size;
            params.setMargins(gap, gap, gap, gap);
            grid.addView(key, params);
        }
        return grid;
    }

    private static LayoutParams center() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
    }

    private static final class SmallCards extends View {
        private static final float WIDE = 0.5f;
        private static final float TALL = 0.62f;
        private static final int CARDS = 4;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final CardLayout layout;
        private final CardLayout.Place place = new CardLayout.Place();
        float page;

        SmallCards(Context context, CardLayout layout) {
            super(context);
            this.layout = layout;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float width = WIDE * getWidth();
            float height = TALL * getHeight();
            float step = width * 1.08f;
            // De la más vieja a la más nueva, que va encima.
            for (int i = CARDS - 1; i >= 0; i--) {
                float away = page - i;
                layout.place(away, width, height, step, 0.5f, -1, 1f, place);
                canvas.save();
                canvas.translate(getWidth() / 2f + away * step + place.x, getHeight() / 2f + place.y);
                canvas.rotate(place.turn);
                canvas.scale(place.scale, place.scale);
                float dark = Math.min(0.55f, 0.28f * Math.abs(away) + place.shade * 0.6f);
                paint.setColor(blend(0xFFFFFFFF, 0xFF1B5A5C, dark));
                float corner = width * 0.16f;
                canvas.drawRoundRect(-width / 2f, -height / 2f, width / 2f, height / 2f, corner, corner,
                        paint);
                canvas.restore();
            }
        }

        private static int blend(int from, int to, float part) {
            return androidx.core.graphics.ColorUtils.blendARGB(from, to, part);
        }
    }

    /** El reloj, las notificaciones, o las dos cosas. */
    private static final class LockScreen extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean clock;
        private final boolean cards;

        LockScreen(Context context, boolean clock, boolean cards) {
            super(context);
            this.clock = clock;
            this.cards = cards;
            paint.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float width = getWidth();
            float height = getHeight();
            if (clock) {
                float tall = height * 0.13f;
                canvas.drawRoundRect(width * 0.27f, height * 0.17f, width * 0.73f, height * 0.17f + tall,
                        tall / 3f, tall / 3f, paint);
            }
            if (!cards) return;
            float tall = height * 0.13f;
            for (int i = 0; i < 2; i++) {
                float top = height * (0.5f + 0.18f * i);
                canvas.drawRoundRect(width * 0.17f, top, width * 0.83f, top + tall, tall / 2.6f,
                        tall / 2.6f, paint);
            }
        }
    }

    private float dpf(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private int dp(float value) {
        return Math.round(dpf(value));
    }
}
