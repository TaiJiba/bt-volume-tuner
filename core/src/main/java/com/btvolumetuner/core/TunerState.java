package com.btvolumetuner.core;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/** Immutable point-in-time snapshot delivered to controller listeners. */
public final class TunerState {
    private final boolean enabled;
    private final boolean bluetoothOnlyMode;
    private final boolean lowVolumeGuardMode;
    private final boolean lowVolumeGuardEngaged;
    private final double lowVolumeGuardThreshold;
    private final double musicVolumeRatio;
    private final double targetAttenuationDb;
    private final double globalTargetAttenuationDb;
    private final double effectiveAttenuationDb;
    private final double appliedAttenuationDb;
    private final EngineCapability engineCapability;
    private final String connectedBluetoothDeviceId;
    private final String connectedBluetoothDisplayName;
    private final boolean activeProfileEnabled;
    private final Map<String, DeviceProfile> deviceProfiles;
    private final String lastError;

    TunerState(boolean enabled, boolean bluetoothOnlyMode, boolean lowVolumeGuardMode,
            boolean lowVolumeGuardEngaged, double lowVolumeGuardThreshold, double musicVolumeRatio,
            double targetAttenuationDb, double globalTargetAttenuationDb,
            double effectiveAttenuationDb, double appliedAttenuationDb,
            EngineCapability engineCapability, String connectedBluetoothDeviceId,
            String connectedBluetoothDisplayName, boolean activeProfileEnabled,
            Map<String, DeviceProfile> deviceProfiles, String lastError) {
        this.enabled = enabled;
        this.bluetoothOnlyMode = bluetoothOnlyMode;
        this.lowVolumeGuardMode = lowVolumeGuardMode;
        this.lowVolumeGuardEngaged = lowVolumeGuardEngaged;
        this.lowVolumeGuardThreshold = lowVolumeGuardThreshold;
        this.musicVolumeRatio = musicVolumeRatio;
        this.targetAttenuationDb = targetAttenuationDb;
        this.globalTargetAttenuationDb = globalTargetAttenuationDb;
        this.effectiveAttenuationDb = effectiveAttenuationDb;
        this.appliedAttenuationDb = appliedAttenuationDb;
        this.engineCapability = engineCapability;
        this.connectedBluetoothDeviceId = connectedBluetoothDeviceId;
        this.connectedBluetoothDisplayName = connectedBluetoothDisplayName;
        this.activeProfileEnabled = activeProfileEnabled;
        this.deviceProfiles = Collections.unmodifiableMap(new TreeMap<>(deviceProfiles));
        this.lastError = lastError;
    }

    public boolean isEnabled() { return enabled; }
    public boolean isBluetoothOnlyMode() { return bluetoothOnlyMode; }
    public boolean isLowVolumeGuardMode() { return lowVolumeGuardMode; }
    public boolean isLowVolumeGuardEngaged() { return lowVolumeGuardEngaged; }
    public double getLowVolumeGuardThreshold() { return lowVolumeGuardThreshold; }
    /** Returns NaN when no guarded volume sample has been read successfully. */
    public double getMusicVolumeRatio() { return musicVolumeRatio; }
    public double getTargetAttenuationDb() { return targetAttenuationDb; }
    /** Global target used when no Bluetooth profile is active. */
    public double getGlobalTargetAttenuationDb() { return globalTargetAttenuationDb; }
    /** Desired attenuation after enable, device, guard, and engine capability gates. */
    public double getEffectiveAttenuationDb() { return effectiveAttenuationDb; }
    /** Last attenuation command accepted by the effect gateway. */
    public double getAppliedAttenuationDb() { return appliedAttenuationDb; }
    public EngineCapability getEngineCapability() { return engineCapability; }
    public String getConnectedBluetoothDeviceId() { return connectedBluetoothDeviceId; }
    public String getConnectedBluetoothDisplayName() { return connectedBluetoothDisplayName; }
    public boolean isActiveProfileEnabled() { return activeProfileEnabled; }
    public Map<String, DeviceProfile> getDeviceProfiles() { return deviceProfiles; }
    public String getLastError() { return lastError; }
    public boolean isAttenuationActive() { return appliedAttenuationDb < 0.0; }
    public boolean isAttenuationRequested() { return effectiveAttenuationDb < 0.0; }
}


