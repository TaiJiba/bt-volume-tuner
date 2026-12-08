package com.btvolumetuner.core;

import java.util.Objects;

/** Saved tuning choice for one Bluetooth output device. */
public final class DeviceProfile {
    private final String deviceId;
    private final String displayName;
    private final boolean enabled;
    private final double attenuationDb;
    private final long lastUsedEpochMs;

    public DeviceProfile(String deviceId, String displayName, boolean enabled,
            double attenuationDb, long lastUsedEpochMs) {
        if (deviceId == null || deviceId.trim().isEmpty()) {
            throw new IllegalArgumentException("deviceId must not be empty");
        }
        this.deviceId = deviceId;
        this.displayName = Objects.requireNonNull(displayName, "displayName");
        if (!Double.isFinite(attenuationDb) || attenuationDb > 0.0) {
            throw new IllegalArgumentException("attenuationDb must be finite and <= 0");
        }
        if (lastUsedEpochMs < 0) {
            throw new IllegalArgumentException("lastUsedEpochMs must be non-negative");
        }
        this.enabled = enabled;
        this.attenuationDb = attenuationDb;
        this.lastUsedEpochMs = lastUsedEpochMs;
    }

    public String getDeviceId() { return deviceId; }
    public String getDisplayName() { return displayName; }
    public boolean isEnabled() { return enabled; }
    public double getAttenuationDb() { return attenuationDb; }
    public long getLastUsedEpochMs() { return lastUsedEpochMs; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof DeviceProfile)) return false;
        DeviceProfile that = (DeviceProfile) other;
        return enabled == that.enabled
                && Double.compare(attenuationDb, that.attenuationDb) == 0
                && lastUsedEpochMs == that.lastUsedEpochMs
                && deviceId.equals(that.deviceId)
                && displayName.equals(that.displayName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(deviceId, displayName, enabled, attenuationDb, lastUsedEpochMs);
    }
}
