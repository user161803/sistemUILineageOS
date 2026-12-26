package com.android.systemui.volume;

import android.util.SparseArray;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedBridge;

/** Imita al de SystemUI en lo que usa el módulo: un estado, y un solo sitio desde el que se pide el panel. */
public class VolumeDialogControllerImpl {
    public static final class StreamState {
        public int level;
        public int levelMin;
        public int levelMax;
        public boolean muted;
        public boolean routedToBluetooth;
        public String remoteLabel;

        StreamState(int level, int levelMin, int levelMax) {
            this.level = level;
            this.levelMin = levelMin;
            this.levelMax = levelMax;
        }
    }

    public static final class State {
        public final SparseArray<StreamState> states = new SparseArray<>();
        public int activeStream = -1;
        public int ringerModeInternal = 2;
    }

    /** A quien avisa: el panel de Android. */
    public final class C {
        public void onStateChanged(State state) {
            XposedBridge.call(C.class, "onStateChanged", this, () -> null, state);
        }

        public void onShowRequested(int reason, boolean keyguardLocked, int lockTaskModeState) {
            XposedBridge.call(C.class, "onShowRequested", this, () -> panels++,
                    reason, keyguardLocked, lockTaskModeState);
        }

        public void onDismissRequested(int reason) {
            XposedBridge.call(C.class, "onDismissRequested", this, () -> null, reason);
        }

        public void onScreenOff() {
            XposedBridge.call(C.class, "onScreenOff", this, () -> null);
        }
    }

    public final State mState = new State();
    public final C mCallbacks = new C();
    /** Cuántas veces ha salido el panel de Android. */
    public int panels;
    public final List<String> calls = new ArrayList<>();

    public VolumeDialogControllerImpl() {
        mState.states.put(0, new StreamState(4, 1, 7));
        mState.states.put(2, new StreamState(5, 0, 7));
        mState.states.put(3, new StreamState(10, 0, 25));
        mState.states.put(4, new StreamState(6, 1, 7));
        mState.states.put(5, new StreamState(5, 0, 7));
        XposedBridge.call(VolumeDialogControllerImpl.class, "<init>", this, () -> null);
    }

    /** Como al pulsar un botón de volumen. */
    public void press(int stream, int level, boolean locked) {
        mState.activeStream = stream;
        mState.states.get(stream).level = level;
        mCallbacks.onStateChanged(mState);
        mCallbacks.onShowRequested(1, locked, 0);
    }

    public void setStreamVolume(int stream, int level, boolean now) {
        calls.add("volume " + stream + " " + level);
        mState.states.get(stream).level = level;
        mCallbacks.onStateChanged(mState);
    }

    public void setActiveStream(int stream, boolean now) {
        mState.activeStream = stream;
    }

    public void setRingerMode(int mode, boolean external) {
        calls.add("ringer " + mode + " " + external);
    }

    public void notifyVisible(boolean visible) {
        calls.add("visible " + visible);
    }

    public void userActivity() {
        calls.add("touch");
    }
}
