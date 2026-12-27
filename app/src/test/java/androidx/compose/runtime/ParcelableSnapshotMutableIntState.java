package androidx.compose.runtime;

/** Imitación: si alguien lo ha leído al componer, al cambiar se vuelve a componer. */
public final class ParcelableSnapshotMutableIntState {
    /** Lo que hay que hacer para volver a componer. */
    public static Runnable recompose = () -> { };

    private int value;
    private boolean wasRead;

    public ParcelableSnapshotMutableIntState(int value) {
        this.value = value;
    }

    public int getIntValue() {
        wasRead = true;
        return value;
    }

    public void setIntValue(int value) {
        if (value == this.value) return;
        this.value = value;
        if (!wasRead) return;
        wasRead = false;
        recompose.run();
    }
}
