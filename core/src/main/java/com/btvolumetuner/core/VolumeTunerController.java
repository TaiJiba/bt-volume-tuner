package com.btvolumetuner.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/** Coordinates tuner settings, output-device profiles, safety gates, and platform gateways. */
public final class VolumeTunerController {
    public interface Listener {
        void onTunerStateChanged(TunerState state);
    }

    private final Object lock = new Object();
    private final AudioEffectGateway audioEffectGateway;
    private final SystemVolumeGateway systemVolumeGateway;
    private final ProfileStore profileStore;
    private final LongSupplier clock;
    private final List<Listener> listeners = new ArrayList<>();
    private final Map<String, DeviceProfile> profiles = new HashMap<>();

    private ProfileCodec.GlobalSettings settings = ProfileCodec.GlobalSettings.defaults();
    private EngineCapability engineCapability = EngineCapability.UNAVAILABLE;
    private String activeDeviceId;
    private String activeDeviceName;
    private boolean activeProfileEnabled = true;
    private boolean lowVolumeGuardEngaged;
    private double musicVolumeRatio = Double.NaN;
    private double effectiveAttenuationDb;
    private double appliedAttenuationDb = Double.NaN;
    private String lastError;
    private TunerState state;

    public VolumeTunerController(AudioEffectGateway audioEffectGateway,
            SystemVolumeGateway systemVolumeGateway, ProfileStore profileStore) {
        this(audioEffectGateway, systemVolumeGateway, profileStore, System::currentTimeMillis);
    }

    /** Clock-injecting constructor keeps profile timestamps deterministic in tests. */
    public VolumeTunerController(AudioEffectGateway audioEffectGateway,
            SystemVolumeGateway systemVolumeGateway, ProfileStore profileStore, LongSupplier clock) {
        this.audioEffectGateway = Objects.requireNonNull(audioEffectGateway, "audioEffectGateway");
        this.systemVolumeGateway = Objects.requireNonNull(systemVolumeGateway, "systemVolumeGateway");
        this.profileStore = Objects.requireNonNull(profileStore, "profileStore");
        this.clock = Objects.requireNonNull(clock, "clock");

        try {
            ProfileCodec.DecodedData data = ProfileCodec.decode(profileStore.load());
            settings = data.getSettings();
            profiles.putAll(data.getProfiles());
        } catch (Exception failure) {
            settings = ProfileCodec.GlobalSettings.defaults();
            profiles.clear();
            recordFailure("Unable to load tuner profiles", failure);
        }
        synchronized (lock) {
            refreshLocked();
            state = snapshotLocked();
        }
    }

    public TunerState getState() {
        synchronized (lock) {
            return state;
        }
    }

    /** Adds a listener and immediately gives it the current immutable state. */
    public void addListener(Listener listener) {
        Objects.requireNonNull(listener, "listener");
        TunerState current;
        synchronized (lock) {
            if (!listeners.contains(listener)) listeners.add(listener);
            current = state;
        }
        notifyOne(listener, current);
    }

    public void removeListener(Listener listener) {
        synchronized (lock) {
            listeners.remove(listener);
        }
    }

    /** Enables or disables the global master switch. */
    public void setEnabled(boolean enabled) {
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            settings = withSettings(enabled, settings.isBluetoothOnlyMode(),
                    settings.isLowVolumeGuardMode(), settings.getLowVolumeGuardThreshold(),
                    settings.getAttenuationDb());
            persistLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    /** Sets the configured target, clamped to the active engine's supported range. */
    public void setAttenuationDb(double attenuationDb) {
        requireFinite(attenuationDb, "attenuationDb");
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            setTargetLocked(normalizeTarget(attenuationDb));
            persistLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    /** Changes attenuation by a dB delta; negative values make output quieter. */
    public void nudgeAttenuationDb(double deltaDb) {
        requireFinite(deltaDb, "deltaDb");
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            double requested = configuredTargetLocked() + deltaDb;
            if (!Double.isFinite(requested)) {
                throw new IllegalArgumentException("nudge would produce a non-finite attenuation");
            }
            setTargetLocked(normalizeTarget(requested));
            persistLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    public void applyPreset(VolumePreset preset) {
        Objects.requireNonNull(preset, "preset");
        setAttenuationDb(preset.getAttenuationDb());
    }

    /** Immediately sets the configured target to 0 dB while keeping enable switches unchanged. */
    public void instantReset() {
        setAttenuationDb(0.0);
    }

    public void setBluetoothOnlyMode(boolean enabled) {
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            settings = withSettings(settings.isEnabled(), enabled,
                    settings.isLowVolumeGuardMode(), settings.getLowVolumeGuardThreshold(),
                    settings.getAttenuationDb());
            persistLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    public void setLowVolumeGuardMode(boolean enabled) {
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            settings = withSettings(settings.isEnabled(), settings.isBluetoothOnlyMode(), enabled,
                    settings.getLowVolumeGuardThreshold(), settings.getAttenuationDb());
            persistLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    /** Sets the low-volume guard threshold as a fraction of the system music-volume range. */
    public void setLowVolumeGuardThreshold(double threshold) {
        if (!Double.isFinite(threshold) || threshold < 0.0 || threshold > 1.0) {
            throw new IllegalArgumentException("threshold must be between 0 and 1");
        }
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            settings = withSettings(settings.isEnabled(), settings.isBluetoothOnlyMode(),
                    settings.isLowVolumeGuardMode(), threshold, settings.getAttenuationDb());
            persistLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    /** Enables/disables tuning for the currently connected Bluetooth device only. */
    public void setActiveProfileEnabled(boolean enabled) {
        Change change;
        synchronized (lock) {
            if (activeDeviceId == null) {
                throw new IllegalStateException("no Bluetooth device is connected");
            }
            beginOperationLocked();
            activeProfileEnabled = enabled;
            updateActiveProfileLocked(enabled, configuredTargetLocked());
            persistLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    /** Applies or restores the saved profile when a Bluetooth output connects. */
    public void onBluetoothDeviceConnected(AudioDeviceSnapshot device) {
        Objects.requireNonNull(device, "device");
        if (!device.isBluetooth() || !device.isConnected()) return;
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            activeDeviceId = device.getDeviceId();
            activeDeviceName = device.getDisplayName();
            DeviceProfile existing = profiles.get(activeDeviceId);
            activeProfileEnabled = existing == null || existing.isEnabled();
            double target = existing == null
                    ? normalizeTarget(settings.getAttenuationDb())
                    : normalizeTarget(existing.getAttenuationDb());
            updateActiveProfileLocked(activeProfileEnabled, target);
            persistLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    /** Handles a Bluetooth disconnect, bypassing attenuation in Bluetooth-only mode. */
    public void onBluetoothDeviceDisconnected() {
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            activeDeviceId = null;
            activeDeviceName = null;
            activeProfileEnabled = true;
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    /** Convenience callback for platform audio-device change notifications. */
    public void onAudioDeviceChanged(AudioDeviceSnapshot device) {
        Objects.requireNonNull(device, "device");
        if (!device.isBluetooth()) return;
        if (device.isConnected()) {
            onBluetoothDeviceConnected(device);
        } else {
            synchronized (lock) {
                if (activeDeviceId == null || !activeDeviceId.equals(device.getDeviceId())) return;
            }
            onBluetoothDeviceDisconnected();
        }
    }

    /** Call after STREAM_MUSIC volume changes to reevaluate low-volume guard gating. */
    public void onSystemVolumeChanged() {
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    /** Re-reads audio engine capability after an asynchronous probe or runtime fallback. */
    public void onEngineCapabilityChanged() {
        Change change;
        synchronized (lock) {
            beginOperationLocked();
            change = refreshAndSnapshotLocked();
        }
        notifyListeners(change);
    }

    private void setTargetLocked(double target) {
        if (activeDeviceId != null) {
            updateActiveProfileLocked(activeProfileEnabled, target);
        } else {
            setSettingsTargetLocked(target);
        }
    }

    /** Uses the connected device's private target, otherwise the global speaker target. */
    private double configuredTargetLocked() {
        if (activeDeviceId != null) {
            DeviceProfile profile = profiles.get(activeDeviceId);
            if (profile != null) return profile.getAttenuationDb();
        }
        return settings.getAttenuationDb();
    }

    private void setSettingsTargetLocked(double target) {
        settings = withSettings(settings.isEnabled(), settings.isBluetoothOnlyMode(),
                settings.isLowVolumeGuardMode(), settings.getLowVolumeGuardThreshold(), target);
    }

    private void updateActiveProfileLocked(boolean enabled, double target) {
        if (activeDeviceId == null) return;
        DeviceProfile old = profiles.get(activeDeviceId);
        long usedAt = nowEpochMs();
        if (old != null) usedAt = Math.max(usedAt, old.getLastUsedEpochMs());
        profiles.put(activeDeviceId, new DeviceProfile(activeDeviceId,
                activeDeviceName == null ? "" : activeDeviceName, enabled,
                normalizeTarget(target), usedAt));
    }

    private long nowEpochMs() {
        try {
            return Math.max(0L, clock.getAsLong());
        } catch (RuntimeException failure) {
            recordFailure("Unable to read clock for profile timestamp", failure);
            return 0L;
        }
    }

    private double normalizeTarget(double target) {
        if (engineCapability == EngineCapability.UNAVAILABLE) return Math.min(0.0, target);
        return engineCapability.clampAttenuationDb(target);
    }

    private void refreshCapabilityLocked() {
        try {
            EngineCapability capability = audioEffectGateway.getCapability();
            engineCapability = capability == null ? EngineCapability.UNAVAILABLE : capability;
        } catch (Exception failure) {
            engineCapability = EngineCapability.UNAVAILABLE;
            recordFailure("Unable to read audio engine capability", failure);
        }
    }

    private void refreshLocked() {
        refreshCapabilityLocked();
        lowVolumeGuardEngaged = false;
        if (settings.isLowVolumeGuardMode()) {
            try {
                double ratio = systemVolumeGateway.getMusicVolumeRatio();
                if (!Double.isFinite(ratio) || ratio < 0.0 || ratio > 1.0) {
                    throw new IllegalStateException("music volume ratio must be between 0 and 1");
                }
                musicVolumeRatio = ratio;
                lowVolumeGuardEngaged = ratio <= settings.getLowVolumeGuardThreshold();
            } catch (Exception failure) {
                musicVolumeRatio = Double.NaN;
                recordFailure("Unable to read system music volume; attenuation bypassed", failure);
            }
        }

        double desired = configuredTargetLocked();
        if (!settings.isEnabled()
                || (settings.isBluetoothOnlyMode() && activeDeviceId == null)
                || (activeDeviceId != null && !activeProfileEnabled)
                || (settings.isLowVolumeGuardMode() && !lowVolumeGuardEngaged)) {
            desired = 0.0;
        }
        effectiveAttenuationDb = engineCapability.clampAttenuationDb(desired);
        if (Double.compare(appliedAttenuationDb, effectiveAttenuationDb) != 0) {
            try {
                audioEffectGateway.setAttenuationDb(effectiveAttenuationDb);
                appliedAttenuationDb = effectiveAttenuationDb;
            } catch (Exception failure) {
                recordFailure("Unable to apply audio attenuation", failure);
            }
        }
    }

    private Change refreshAndSnapshotLocked() {
        refreshLocked();
        state = snapshotLocked();
        return new Change(state, new ArrayList<>(listeners));
    }

    private TunerState snapshotLocked() {
        return new TunerState(settings.isEnabled(), settings.isBluetoothOnlyMode(),
                settings.isLowVolumeGuardMode(), lowVolumeGuardEngaged,
                settings.getLowVolumeGuardThreshold(), musicVolumeRatio,
                configuredTargetLocked(), settings.getAttenuationDb(), effectiveAttenuationDb, appliedAttenuationDb,
                engineCapability, activeDeviceId, activeDeviceName, activeProfileEnabled,
                profiles, lastError);
    }

    private void persistLocked() {
        try {
            profileStore.save(ProfileCodec.encode(profiles, settings));
        } catch (Exception failure) {
            recordFailure("Unable to save tuner profiles", failure);
        }
    }

    private void beginOperationLocked() {
        lastError = null;
    }

    private void recordFailure(String message, Exception failure) {
        String detail = failure.getMessage();
        String entry = message + (detail == null || detail.isEmpty()
                ? " (" + failure.getClass().getSimpleName() + ")"
                : ": " + detail);
        if (lastError == null || lastError.isEmpty()) lastError = entry;
        else lastError += "; " + entry;
    }

    private ProfileCodec.GlobalSettings withSettings(boolean enabled, boolean bluetoothOnly,
            boolean lowGuard, double threshold, double target) {
        return new ProfileCodec.GlobalSettings(enabled, bluetoothOnly, lowGuard, threshold, target);
    }

    private void notifyListeners(Change change) {
        for (Listener listener : change.listeners) notifyOne(listener, change.state);
    }

    private void notifyOne(Listener listener, TunerState snapshot) {
        try {
            listener.onTunerStateChanged(snapshot);
        } catch (RuntimeException ignored) {
            // A presentation callback cannot interrupt the controller or other listeners.
        }
    }

    private static void requireFinite(double value, String name) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException(name + " must be finite");
    }

    private static final class Change {
        private final TunerState state;
        private final List<Listener> listeners;

        private Change(TunerState state, List<Listener> listeners) {
            this.state = state;
            this.listeners = Collections.unmodifiableList(listeners);
        }
    }
}


