package com.btvolumetuner.app;

import android.app.Application;
import android.util.Log;

import com.btvolumetuner.core.TunerState;

import java.util.ArrayList;
import java.util.List;

/** Main-thread component coordination. Merely creating the process must not attach an effect. */
public final class VolumeTunerApp extends Application {
    private TunerRuntime runtime;
    private int runtimeOwners;
    private TunerState serviceState;
    private final List<SessionListener> sessionListeners = new ArrayList<>();

    /** The activity and foreground service each acquire once and release on teardown. */
    public TunerRuntime acquireRuntime() {
        if (runtime == null) runtime = TunerRuntime.getInstance(this);
        runtimeOwners++;
        return runtime;
    }

    public void releaseRuntime(TunerRuntime owner) {
        if (owner == null || owner != runtime || runtimeOwners == 0) {
            throw new IllegalStateException("Unbalanced tuner runtime release");
        }
        if (--runtimeOwners == 0) {
            runtime.close();
            runtime = null;
        }
    }

    /** Null means no foreground session. The shade observes this without acquiring the runtime. */
    public TunerState getServiceState() {
        return serviceState;
    }

    public interface SessionListener {
        void onSessionChanged(TunerState state);
    }

    public void addSessionListener(SessionListener listener) {
        if (!sessionListeners.contains(listener)) sessionListeners.add(listener);
        listener.onSessionChanged(serviceState);
    }

    public void removeSessionListener(SessionListener listener) {
        sessionListeners.remove(listener);
    }

    public void publishServiceState(TunerState state) {
        serviceState = state;
        for (SessionListener listener : new ArrayList<>(sessionListeners)) {
            try {
                listener.onSessionChanged(state);
            } catch (RuntimeException failure) {
                // Losing the SystemUI tile binding must not interrupt audio processing.
                Log.w("VolumeTunerApp", "Unable to update session listener", failure);
            }
        }
    }
}
