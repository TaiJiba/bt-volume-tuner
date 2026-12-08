package com.btvolumetuner.app;

import android.content.Context;
import android.media.AudioManager;

import com.btvolumetuner.app.audio.AdaptiveAudioEffectGateway;
import com.btvolumetuner.app.audio.AndroidSystemVolumeGateway;
import com.btvolumetuner.app.bluetooth.BluetoothAudioRouteMonitor;
import com.btvolumetuner.app.data.SharedPrefsProfileStore;
import com.btvolumetuner.core.VolumeTunerController;

import java.util.Objects;

/** Process-wide dependency container shared by UI components and Android services. */
public final class TunerRuntime implements AutoCloseable {
    private static TunerRuntime instance;

    private final VolumeTunerController controller;
    private final AdaptiveAudioEffectGateway audioEffectGateway;
    private final BluetoothAudioRouteMonitor bluetoothRouteMonitor;
    private volatile boolean closed;

    private TunerRuntime(Context applicationContext) {
        AudioManager audioManager = applicationContext.getSystemService(AudioManager.class);
        if (audioManager == null) {
            throw new IllegalStateException("AudioManager is unavailable");
        }
        SharedPrefsProfileStore profileStore = new SharedPrefsProfileStore(applicationContext);
        audioEffectGateway = new AdaptiveAudioEffectGateway();
        try {
            controller = new VolumeTunerController(
                    audioEffectGateway, new AndroidSystemVolumeGateway(audioManager), profileStore);
            audioEffectGateway.setCapabilityChangedListener(() -> {
                if (!closed) controller.onEngineCapabilityChanged();
            });
            // Pick up a probe that already completed before the listener was attached.
            controller.onEngineCapabilityChanged();
            bluetoothRouteMonitor = new BluetoothAudioRouteMonitor(audioManager, device -> {
                if (!closed) controller.onAudioDeviceChanged(device);
            });
            bluetoothRouteMonitor.start();
        } catch (RuntimeException | Error failure) {
            audioEffectGateway.close();
            throw failure;
        }
    }

    /** Returns the process-wide runtime. Components share ownership of its controller. */
    public static synchronized TunerRuntime getInstance(Context context) {
        if (instance == null) {
            Context applicationContext = Objects.requireNonNull(context, "context").getApplicationContext();
            instance = new TunerRuntime(applicationContext);
        }
        return instance;
    }

    public VolumeTunerController getController() {
        return controller;
    }

    /** Rechecks the low-volume guard after an external STREAM_MUSIC change. */
    public void onSystemVolumeChanged() {
        if (!closed) controller.onSystemVolumeChanged();
    }

    /** Shuts down process-wide resources. Call only when the shared runtime is being retired. */
    @Override
    public void close() {
        synchronized (TunerRuntime.class) {
            if (closed) return;
            closed = true;
            try {
                bluetoothRouteMonitor.stop();
            } finally {
                audioEffectGateway.close();
                if (instance == this) instance = null;
            }
        }
    }
}
