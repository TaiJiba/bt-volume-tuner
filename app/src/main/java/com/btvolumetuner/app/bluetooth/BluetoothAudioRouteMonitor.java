package com.btvolumetuner.app.bluetooth;

import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.btvolumetuner.core.AudioDeviceSnapshot;

import java.util.Objects;

/** Selects a connected Bluetooth media output using AudioManager device callbacks. */
public final class BluetoothAudioRouteMonitor implements AutoCloseable {
    private static final String TAG = "BluetoothAudioRoute";

    public interface Listener {
        /** Called on the main looper when the selected output changes. */
        void onAudioDeviceChanged(AudioDeviceSnapshot snapshot);
    }

    private final AudioManager audioManager;
    private final Listener listener;
    private final Handler callbackHandler = new Handler(Looper.getMainLooper());

    // Confined to the callback looper, including registration and teardown.
    private AudioDeviceCallback callback;
    private AudioDeviceSnapshot activeDevice;

    public BluetoothAudioRouteMonitor(AudioManager audioManager, Listener listener) {
        this.audioManager = Objects.requireNonNull(audioManager, "audioManager");
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    /** Starts monitoring and reports any Bluetooth media output already present. */
    public void start() {
        callbackHandler.post(this::startMonitoring);
    }

    private void startMonitoring() {
        if (callback != null) return;
        AudioDeviceCallback registration = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                if (callback == this) refreshRoute();
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                if (callback == this) refreshRoute();
            }
        };
        try {
            audioManager.registerAudioDeviceCallback(registration, callbackHandler);
            callback = registration;
            refreshRoute();
        } catch (RuntimeException failure) {
            Log.w(TAG, "Unable to register the audio device callback", failure);
        }
    }

    /** Unregisters the platform callback and reports a final disconnect if needed. */
    public void stop() {
        callbackHandler.post(this::stopMonitoring);
    }

    private void stopMonitoring() {
        AudioDeviceCallback registration = callback;
        if (registration == null) return;
        callback = null;
        try {
            audioManager.unregisterAudioDeviceCallback(registration);
        } catch (RuntimeException failure) {
            Log.w(TAG, "Unable to unregister the audio device callback", failure);
        }
        updateActiveDevice(null);
    }

    private void refreshRoute() {
        try {
            AudioDeviceInfo selected = null;
            int bestPriority = Integer.MAX_VALUE;
            for (AudioDeviceInfo candidate : audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int priority = bluetoothPriority(candidate.getType());
                if (priority < bestPriority || (selected != null && priority == bestPriority
                        && candidate.getId() < selected.getId())) {
                    selected = candidate;
                    bestPriority = priority;
                }
            }
            updateActiveDevice(selected == null ? null : snapshotOf(selected));
        } catch (RuntimeException failure) {
            Log.w(TAG, "Unable to read Bluetooth audio outputs", failure);
            updateActiveDevice(null);
        }
    }

    private void updateActiveDevice(AudioDeviceSnapshot next) {
        AudioDeviceSnapshot previous = activeDevice;
        activeDevice = next;
        if (next == null) {
            if (previous != null) {
                emit(new AudioDeviceSnapshot(previous.getDeviceId(), previous.getDisplayName(), true, false));
            }
        } else if (previous == null || !previous.getDeviceId().equals(next.getDeviceId())
                || !previous.getDisplayName().equals(next.getDisplayName())) {
            // A connected snapshot replaces the controller's previous selection in one update.
            emit(next);
        }
    }

    private static AudioDeviceSnapshot snapshotOf(AudioDeviceInfo device) {
        CharSequence productName = device.getProductName();
        String displayName = productName == null ? "" : productName.toString().trim();
        if (displayName.isEmpty()) displayName = "Bluetooth audio device";
        String address = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? device.getAddress() : null;
        // Audio port IDs can change after a reconnect. Prefer the address when Android exposes it.
        String identity = address == null || address.isEmpty()
                ? "port:" + device.getId() : "address:" + address;
        return new AudioDeviceSnapshot("bt:" + device.getType() + ":" + identity,
                displayName, true, true);
    }

    private static int bluetoothPriority(int type) {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_HEADSET) return 1;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && type == AudioDeviceInfo.TYPE_HEARING_AID) return 2;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_SPEAKER) return 3;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && type == AudioDeviceInfo.TYPE_BLE_BROADCAST) return 4;
        return Integer.MAX_VALUE;
    }

    private void emit(AudioDeviceSnapshot snapshot) {
        try {
            listener.onAudioDeviceChanged(snapshot);
        } catch (RuntimeException failure) {
            Log.w(TAG, "Audio device listener failed", failure);
        }
    }


    @Override
    public void close() {
        stop();
    }
}
