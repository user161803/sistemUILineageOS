package androidx.compose.runtime;

/** Imitación: solo lo que usan los dobles de SystemUI. */
public interface Composer {
    Composer startRestartGroup(int key);

    ScopeUpdateScope endRestartGroup();
}
