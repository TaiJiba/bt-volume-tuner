package com.btvolumetuner.core;

import java.util.Objects;

/** Platform-independent snapshot of an audio output device. */
public final class AudioDeviceSnapshot {
    private final String deviceId;
    private final String displayName;
    private final boolean bluetooth;
    private final boolean connected;

    public AudioDeviceSnapshot(String deviceId, String displayName, boolean bluetooth, boolean connected) {
        if (deviceId == null || deviceId.trim().isEmpty()) {
            throw new IllegalArgumentException("deviceId must not be empty");
        }
        this.deviceId = deviceId;
        this.displayName = Objects.requireNonNull(displayName, "displayName");
        this.bluetooth = bluetooth;
        this.connected = connected;
    }

    public String getDeviceId() { return deviceId; }
    public String getDisplayName() { return displayName; }
    public boolean isBluetooth() { return bluetooth; }
    public boolean isConnected() { return connected; }
}
