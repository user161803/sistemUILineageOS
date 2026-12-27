package androidx.compose.runtime;

import kotlin.Unit;
import kotlin.jvm.functions.Function2;

/** Imitación. */
public interface ScopeUpdateScope {
    void updateScope(Function2<? super Composer, ? super Integer, Unit> block);
}
