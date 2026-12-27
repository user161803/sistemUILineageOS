package dev.sysuitweaks;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import androidx.compose.runtime.Composer;
import androidx.compose.runtime.ParcelableSnapshotMutableIntState;
import androidx.compose.runtime.ScopeUpdateScope;
import androidx.compose.ui.viewinterop.AndroidView_androidKt;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import kotlin.jvm.functions.Function1;

/**
 * Lo mínimo de Compose: compone de arriba abajo, se queda con las vistas de la vez anterior si siguen en su
 * sitio y, si cambia algo que se ha leído, lo vuelve a componer todo.
 */
final class FakeCompose extends FrameLayout implements Composer, AndroidView_androidKt.Host {
    private final List<Function1<?, ?>> factories = new ArrayList<>();
    private final Consumer<Composer> content;
    private int next;
    int times;

    FakeCompose(Context context, Consumer<Composer> content) {
        super(context);
        this.content = content;
        ParcelableSnapshotMutableIntState.recompose = this::compose;
    }

    void compose() {
        next = 0;
        times++;
        content.accept(this);
        while (factories.size() > next) {
            factories.remove(next);
            removeViewAt(next);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public void view(Function1<?, ?> factory, Function1<?, ?> update) {
        if (next == factories.size() || factories.get(next) != factory) {
            if (next < factories.size()) {
                factories.remove(next);
                removeViewAt(next);
            }
            factories.add(next, factory);
            addView((View) ((Function1<Context, ?>) factory).invoke(getContext()), next);
        }
        ((Function1<View, ?>) update).invoke(getChildAt(next++));
    }

    @Override
    public Composer startRestartGroup(int key) {
        return this;
    }

    @Override
    public ScopeUpdateScope endRestartGroup() {
        return null;
    }
}
