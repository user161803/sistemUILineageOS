package dev.sysuitweaks.hook;

import android.view.View;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;

import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.NoteCard;

/**
 * Las notificaciones que van juntas. Cerradas son una sola tarjeta; abiertas, la cabecera y cada una de las de
 * dentro tienen la suya.
 *
 * <p>Android cambia los fondos de golpe, y al abrir lo hace cuando ya ha terminado de estirarlo. Aquí lo lleva
 * todo un solo fundido que empieza con el toque. Lo de Android se sigue apuntando, para poder dejarlo como
 * estaba. No retiene ninguna vista: Android las tira.
 */
final class OpenGroup {
    /** Entre las de un grupo: menos que entre unas y otras, para que se vea que van juntas. */
    private static final int GAP_DP = 4;
    private static final int FADE_MS = 260;

    private final WeakReference<View> row;
    private WeakReference<NoteCard> head = new WeakReference<>(null);
    /** 0 una sola tarjeta, 1 cada una con la suya. */
    private final Glide apart;
    private boolean dressed;
    /** Lo que separa Android a las de dentro, y lo que se ha puesto en su lugar; -1 si nada. */
    private int usualGap;
    private int ourGap = -1;

    /** @param show que tiene que acabar llamando a {@link #show} */
    OpenGroup(View row, Runnable show) {
        this.row = new WeakReference<>(row);
        apart = Glide.fraction(show);
    }

    NoteCard head() {
        return head.get();
    }

    boolean isDressed() {
        return dressed;
    }

    /**
     * Android acaba de decidir quién lleva fondo.
     *
     * @param card la de esta fila
     * @param split si van separadas
     */
    void update(View row, NoteCard card, boolean split, float corner, float pace) {
        Object inside = inside(row);
        if (inside == null || !XposedHelpers.getBooleanField(row, "mIsSummaryWithChildren")) {
            undo(row);
            return;
        }
        float next = (boolean) XposedHelpers.callMethod(row, "isGroupExpanded") ? 1f : 0f;
        if (dressed && row.isShown()) apart.springTo(next, FADE_MS * pace);
        else apart.set(next);
        dressed = true;
        gap(inside, split ? Math.round(GAP_DP * row.getResources().getDisplayMetrics().density) : -1);
        if (!isTogether()) dressHead(inside, card, split, corner);
        show();
    }

    /** Lo deja como en Android. */
    void undo(View row) {
        if (!dressed) return;
        dressed = false;
        apart.set(0f);
        restore(row);
        Object inside = inside(row);
        if (inside != null) {
            for (View child : children(inside)) restore(child);
            gap(inside, -1);
            undressHead(row, inside);
        }
        head.clear();
    }

    /** El fondo de esa fila, como lo quiere Android. */
    static void restore(View row) {
        NoteCard card = PanelHook.card(row);
        if (card != null) card.setFade(1f);
        ((View) XposedHelpers.getObjectField(row, "mBackgroundNormal")).setVisibility(
                XposedHelpers.getBooleanField(row, "mShowNoBackground") ? View.INVISIBLE : View.VISIBLE);
    }

    /** @return la del grupo de esa fila, o null si va suelta o en un montón de Android */
    static View of(View row) {
        if (!(boolean) XposedHelpers.callMethod(row, "isChildInGroup")) return null;
        View parent = (View) XposedHelpers.getObjectField(row, "mNotificationParent");
        return parent == null || inside(parent) == null ? null : parent;
    }

    /** @return donde van las de dentro, o null si no es un grupo de una app */
    private static Object inside(View row) {
        return XposedHelpers.getBooleanField(row, "mIsBundle") ? null
                : XposedHelpers.getObjectField(row, "mChildrenContainer");
    }

    @SuppressWarnings("unchecked")
    private static List<View> children(Object inside) {
        return (List<View>) XposedHelpers.getObjectField(inside, "mAttachedChildren");
    }

    private boolean isTogether() {
        return apart.get() == 0f && apart.target() == 0f;
    }

    /** @param wanted -1 para la de Android; solo se nota con el grupo abierto */
    private void gap(Object inside, int wanted) {
        int now = XposedHelpers.getIntField(inside, "mDividerHeight");
        // Android la vuelve a poner, p. ej. al cambiar el tamaño de la pantalla.
        if (now != ourGap) usualGap = now;
        int next = wanted < 0 ? usualGap : wanted;
        ourGap = wanted;
        if (next == now) return;
        XposedHelpers.setIntField(inside, "mDividerHeight", next);
        ((View) inside).requestLayout();
    }

    private void dressHead(Object inside, NoteCard card, boolean split, float corner) {
        View header = (View) XposedHelpers.getObjectField(inside, "mGroupHeader");
        if (header == null) return;
        NoteCard now = head.get();
        if (now == null || now.view != header) {
            now = new NoteCard(header, null);
            head = new WeakReference<>(now);
        }
        now.take(card);
        float[] radii = new float[8];
        Arrays.fill(radii, corner);
        if (!split) Arrays.fill(radii, 4, 8, 0f);
        now.setCornerRadii(radii);
        // La recorta Android, con las esquinas suyas.
        Object wrapper = XposedHelpers.getObjectField(inside, "mGroupHeaderWrapper");
        if (wrapper != null) {
            XposedHelpers.setFloatField(XposedHelpers.getObjectField(wrapper, "mRoundableState"),
                    "maxRadius", corner);
        }
        XposedHelpers.callMethod(header, "setHeaderBackgroundDrawable", now);
    }

    private void undressHead(View row, Object inside) {
        if (head.get() == null) return;
        head.clear();
        XposedHelpers.callMethod(inside, "updateHeaderForExpansion",
                XposedHelpers.getBooleanField(row, "mShowNoBackground"));
    }

    /** Justo antes de dibujar, cuando Android ya ha movido las de dentro. */
    void follow() {
        if (apart.isMoving()) show();
    }

    /** Lo que pierde la tarjeta del grupo lo ganan las demás. */
    void show() {
        View row = this.row.get();
        if (row == null || !dressed) return;
        Object inside = inside(row);
        if (inside == null) return;
        float now = Math.max(0f, Math.min(1f, apart.get()));
        fill(row, 1f - now);
        List<View> children = children(inside);
        for (View child : children) fill(child, now);
        if (isTogether()) {
            undressHead(row, inside);
            return;
        }
        NoteCard top = head.get();
        if (top == null) return;
        top.setFade(now);
        // Mientras se estira, la primera aún está más arriba de donde acaba la cabecera.
        top.setLimit(children.isEmpty() ? 0 : Math.round(children.get(0).getTranslationY())
                - XposedHelpers.getIntField(inside, "mDividerHeight"));
    }

    private static void fill(View row, float amount) {
        NoteCard card = PanelHook.card(row);
        if (card == null) return;
        card.setFade(amount);
        card.view.setVisibility(amount > 0f ? View.VISIBLE : View.INVISIBLE);
    }
}
