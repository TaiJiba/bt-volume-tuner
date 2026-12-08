package com.btvolumetuner.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Mock-based checks for controller transitions and the persistence codec. */
public final class ControllerAndProfileTests {
    private ControllerAndProfileTests() {
    }

    public static void runAll() {
        bluetoothConnectDisconnectAndProfileSwitching();
        disabledDeviceProfilesStayBypassedAcrossReconnects();
        deviceTargetsNeverOverwriteGlobalTarget();
        lowVolumeGuardTransitions();
        masterAdjustmentsPresetsAndReset();
        equalizerCapabilityClampsTargets();
        engineCapabilityChangesDynamicallyAfterProbeAndFallback();
        engineFailuresRemainObservableAndRecoverable();
        listenersReceiveImmutableSnapshots();
        profileCodecRoundTripsAndSkipsCorruptEntries();
    }

    private static void bluetoothConnectDisconnectAndProfileSwitching() {
        ProfileCodec.GlobalSettings settings = new ProfileCodec.GlobalSettings(
                true, true, false, 0.25, -20.0);
        MemoryStore store = new MemoryStore(ProfileCodec.encode(Map.of(), settings));
        FakeEffect effect = new FakeEffect(EngineCapability.DYNAMICS_PROCESSING);
        VolumeTunerController controller = new VolumeTunerController(
                effect, new FakeSystemVolume(0.5), store, () -> 1234L);

        TestAssert.assertEquals(0.0, controller.getState().getAppliedAttenuationDb(), 0.0);
        AudioDeviceSnapshot headset = new AudioDeviceSnapshot("headset-A", "Quiet Buds", true, true);
        controller.onBluetoothDeviceConnected(headset);
        TestAssert.assertEquals("headset-A", controller.getState().getConnectedBluetoothDeviceId());
        TestAssert.assertEquals(-20.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(1234L,
                controller.getState().getDeviceProfiles().get("headset-A").getLastUsedEpochMs());

        controller.onBluetoothDeviceDisconnected();
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(-20.0, controller.getState().getTargetAttenuationDb(), 0.0);
        TestAssert.assertEquals(-20.0,
                controller.getState().getDeviceProfiles().get("headset-A").getAttenuationDb(), 0.0);
        controller.onBluetoothDeviceConnected(headset);
        TestAssert.assertEquals(-20.0, effect.lastAppliedDb(), 0.0);

        Map<String, DeviceProfile> savedProfiles = new LinkedHashMap<>();
        savedProfiles.put("headset-A", new DeviceProfile("headset-A", "Quiet Buds", true, -9.0, 10));
        savedProfiles.put("headset-B", new DeviceProfile("headset-B", "Night Pods", true, -31.0, 20));
        MemoryStore switchingStore = new MemoryStore(ProfileCodec.encode(savedProfiles,
                new ProfileCodec.GlobalSettings(true, false, false, 0.25, -4.0)));
        FakeEffect switchingEffect = new FakeEffect(EngineCapability.DYNAMICS_PROCESSING);
        VolumeTunerController switchingController = new VolumeTunerController(
                switchingEffect, new FakeSystemVolume(1.0), switchingStore, () -> 100L);
        switchingController.onBluetoothDeviceConnected(headset);
        TestAssert.assertEquals(-9.0, switchingController.getState().getTargetAttenuationDb(), 0.0);
        switchingController.onBluetoothDeviceConnected(
                new AudioDeviceSnapshot("headset-B", "Night Pods", true, true));
        TestAssert.assertEquals(-31.0, switchingEffect.lastAppliedDb(), 0.0);
        switchingController.onBluetoothDeviceConnected(headset);
        TestAssert.assertEquals(-9.0, switchingEffect.lastAppliedDb(), 0.0);
    }

    private static void disabledDeviceProfilesStayBypassedAcrossReconnects() {
        Map<String, DeviceProfile> profiles = Map.of(
                "headset-off", new DeviceProfile("headset-off", "Disabled headset", false, -17.0, 5));
        MemoryStore store = new MemoryStore(ProfileCodec.encode(profiles,
                new ProfileCodec.GlobalSettings(true, true, false, 0.25, -3.0)));
        FakeEffect effect = new FakeEffect(EngineCapability.DYNAMICS_PROCESSING);
        VolumeTunerController controller = new VolumeTunerController(
                effect, new FakeSystemVolume(1.0), store, () -> 10L);
        AudioDeviceSnapshot headset = new AudioDeviceSnapshot(
                "headset-off", "Disabled headset", true, true);

        controller.onBluetoothDeviceConnected(headset);
        TestAssert.assertFalse(controller.getState().isActiveProfileEnabled());
        TestAssert.assertEquals(-17.0, controller.getState().getTargetAttenuationDb(), 0.0);
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);

        controller.setActiveProfileEnabled(true);
        TestAssert.assertEquals(-17.0, effect.lastAppliedDb(), 0.0);
        controller.onBluetoothDeviceDisconnected();
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        controller.onBluetoothDeviceConnected(headset);
        TestAssert.assertTrue(controller.getState().isActiveProfileEnabled());
        TestAssert.assertEquals(-17.0, effect.lastAppliedDb(), 0.0);

        controller.setActiveProfileEnabled(false);
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        controller.onBluetoothDeviceDisconnected();
        controller.onBluetoothDeviceConnected(headset);
        TestAssert.assertFalse(controller.getState().isActiveProfileEnabled());
        TestAssert.assertEquals(-17.0, controller.getState().getTargetAttenuationDb(), 0.0);
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
    }
    private static void deviceTargetsNeverOverwriteGlobalTarget() {
        Map<String, DeviceProfile> profiles = new LinkedHashMap<>();
        profiles.put("night", new DeviceProfile("night", "Night Pods", true, -31.0, 1));
        profiles.put("disabled", new DeviceProfile("disabled", "Headset Off", false, -17.0, 2));
        MemoryStore store = new MemoryStore(ProfileCodec.encode(profiles,
                new ProfileCodec.GlobalSettings(true, false, false, 0.25, -3.0)));
        FakeEffect effect = new FakeEffect(EngineCapability.DYNAMICS_PROCESSING);
        VolumeTunerController controller = new VolumeTunerController(
                effect, new FakeSystemVolume(1.0), store, () -> 10L);

        controller.onBluetoothDeviceConnected(
                new AudioDeviceSnapshot("night", "Night Pods", true, true));
        TestAssert.assertEquals(-31.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(-31.0, controller.getState().getTargetAttenuationDb(), 0.0);
        TestAssert.assertEquals(-3.0, controller.getState().getGlobalTargetAttenuationDb(), 0.0);
        controller.nudgeAttenuationDb(-1.0);
        TestAssert.assertEquals(-32.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(-3.0,
                ProfileCodec.decode(store.load()).getSettings().getAttenuationDb(), 0.0);
        controller.onBluetoothDeviceDisconnected();
        TestAssert.assertEquals(-3.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(-3.0, controller.getState().getTargetAttenuationDb(), 0.0);

        controller.onBluetoothDeviceConnected(
                new AudioDeviceSnapshot("disabled", "Headset Off", true, true));
        TestAssert.assertFalse(controller.getState().isActiveProfileEnabled());
        TestAssert.assertEquals(-17.0, controller.getState().getTargetAttenuationDb(), 0.0);
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(-3.0, controller.getState().getGlobalTargetAttenuationDb(), 0.0);
        controller.onBluetoothDeviceDisconnected();
        TestAssert.assertEquals(-3.0, effect.lastAppliedDb(), 0.0);

        controller.onBluetoothDeviceConnected(
                new AudioDeviceSnapshot("new-headset", "New headset", true, true));
        TestAssert.assertEquals(-3.0, controller.getState().getTargetAttenuationDb(), 0.0);
        TestAssert.assertEquals(-3.0, effect.lastAppliedDb(), 0.0);
    }

    private static void lowVolumeGuardTransitions() {
        ProfileCodec.GlobalSettings settings = new ProfileCodec.GlobalSettings(
                true, false, true, 0.25, -18.0);
        MemoryStore store = new MemoryStore(ProfileCodec.encode(Map.of(), settings));
        FakeEffect effect = new FakeEffect(EngineCapability.DYNAMICS_PROCESSING);
        FakeSystemVolume volume = new FakeSystemVolume(0.25);
        VolumeTunerController controller = new VolumeTunerController(effect, volume, store, () -> 1L);

        TestAssert.assertTrue(controller.getState().isLowVolumeGuardEngaged());
        TestAssert.assertEquals(-18.0, effect.lastAppliedDb(), 0.0);
        volume.setRatio(0.25001);
        controller.onSystemVolumeChanged();
        TestAssert.assertFalse(controller.getState().isLowVolumeGuardEngaged());
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(-18.0, controller.getState().getTargetAttenuationDb(), 0.0);
        volume.setRatio(0.1);
        controller.onSystemVolumeChanged();
        TestAssert.assertTrue(controller.getState().isLowVolumeGuardEngaged());
        TestAssert.assertEquals(-18.0, effect.lastAppliedDb(), 0.0);
    }

    private static void masterAdjustmentsPresetsAndReset() {
        FakeEffect effect = new FakeEffect(EngineCapability.DYNAMICS_PROCESSING);
        VolumeTunerController controller = new VolumeTunerController(
                effect, new FakeSystemVolume(1.0), new MemoryStore(null), () -> 1L);
        controller.applyPreset(VolumePreset.NIGHT);
        TestAssert.assertEquals(-24.0, controller.getState().getTargetAttenuationDb(), 0.0);
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        controller.setEnabled(true);
        TestAssert.assertEquals(-24.0, effect.lastAppliedDb(), 0.0);
        controller.nudgeAttenuationDb(-1.5);
        TestAssert.assertEquals(-25.5, effect.lastAppliedDb(), 0.0);
        controller.nudgeAttenuationDb(100.0);
        TestAssert.assertEquals(0.0, controller.getState().getTargetAttenuationDb(), 0.0);
        controller.applyPreset(VolumePreset.WHISPER);
        TestAssert.assertEquals(-36.0, effect.lastAppliedDb(), 0.0);
        controller.instantReset();
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        controller.setEnabled(false);
        controller.setAttenuationDb(-12.0);
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        controller.setEnabled(true);
        TestAssert.assertEquals(-12.0, effect.lastAppliedDb(), 0.0);
    }
    private static void equalizerCapabilityClampsTargets() {
        FakeEffect effect = new FakeEffect(EngineCapability.EQUALIZER_FALLBACK);
        VolumeTunerController controller = new VolumeTunerController(
                effect, new FakeSystemVolume(1.0), new MemoryStore(null), () -> 1L);
        controller.setAttenuationDb(-40.0);
        TestAssert.assertEquals(-15.0, controller.getState().getTargetAttenuationDb(), 0.0);
        controller.setEnabled(true);
        TestAssert.assertEquals(-15.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(EngineCapability.EQUALIZER_FALLBACK,
                controller.getState().getEngineCapability());
    }

    private static void engineCapabilityChangesDynamicallyAfterProbeAndFallback() {
        ProfileCodec.GlobalSettings settings = new ProfileCodec.GlobalSettings(
                true, false, false, 0.25, -30.0);
        MemoryStore store = new MemoryStore(ProfileCodec.encode(Map.of(), settings));
        FakeEffect effect = new FakeEffect(EngineCapability.UNAVAILABLE);
        VolumeTunerController controller = new VolumeTunerController(
                effect, new FakeSystemVolume(1.0), store, () -> 1L);

        // Provisional UNAVAILABLE while async probe is in flight: stays bypassed at 0 dB.
        TestAssert.assertEquals(EngineCapability.UNAVAILABLE, controller.getState().getEngineCapability());
        TestAssert.assertEquals(0.0, controller.getState().getAppliedAttenuationDb(), 0.0);

        // Background probe attaches DynamicsProcessing -> full -30 dB target is applied.
        effect.setCapability(EngineCapability.DYNAMICS_PROCESSING);
        controller.onEngineCapabilityChanged();
        TestAssert.assertEquals(EngineCapability.DYNAMICS_PROCESSING, controller.getState().getEngineCapability());
        TestAssert.assertEquals(-30.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(-30.0, controller.getState().getAppliedAttenuationDb(), 0.0);

        // Runtime fallback to Equalizer -> clamps effective/applied attenuation to -15 dB.
        effect.setCapability(EngineCapability.EQUALIZER_FALLBACK);
        controller.onEngineCapabilityChanged();
        TestAssert.assertEquals(EngineCapability.EQUALIZER_FALLBACK, controller.getState().getEngineCapability());
        TestAssert.assertEquals(-15.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(-15.0, controller.getState().getAppliedAttenuationDb(), 0.0);

        // All engines lost -> drops cleanly to UNAVAILABLE / 0 dB.
        effect.setCapability(EngineCapability.UNAVAILABLE);
        controller.onEngineCapabilityChanged();
        TestAssert.assertEquals(EngineCapability.UNAVAILABLE, controller.getState().getEngineCapability());
        TestAssert.assertEquals(0.0, effect.lastAppliedDb(), 0.0);
        TestAssert.assertEquals(0.0, controller.getState().getAppliedAttenuationDb(), 0.0);
    }

    private static void engineFailuresRemainObservableAndRecoverable() {
        FakeEffect effect = new FakeEffect(EngineCapability.DYNAMICS_PROCESSING);
        VolumeTunerController controller = new VolumeTunerController(
                effect, new FakeSystemVolume(1.0), new MemoryStore(null), () -> 1L);
        controller.setAttenuationDb(-12.0);
        effect.failWhenAttenuated = true;
        controller.setEnabled(true);
        TestAssert.assertEquals(-12.0, controller.getState().getEffectiveAttenuationDb(), 0.0);
        TestAssert.assertEquals(0.0, controller.getState().getAppliedAttenuationDb(), 0.0);
        TestAssert.assertTrue(controller.getState().getLastError().contains("Unable to apply"));

        effect.failWhenAttenuated = false;
        controller.onSystemVolumeChanged();
        TestAssert.assertEquals(-12.0, controller.getState().getAppliedAttenuationDb(), 0.0);
        TestAssert.assertEquals(null, controller.getState().getLastError());
    }

    private static void listenersReceiveImmutableSnapshots() {
        VolumeTunerController controller = new VolumeTunerController(
                new FakeEffect(EngineCapability.DYNAMICS_PROCESSING),
                new FakeSystemVolume(1.0), new MemoryStore(null), () -> 1L);
        final int[] notifications = { 0 };
        controller.addListener(state -> notifications[0]++);
        controller.setEnabled(true);
        controller.setAttenuationDb(-6.0);
        TestAssert.assertEquals(3, notifications[0]); // initial snapshot plus two changes
        TestAssert.assertThrows(UnsupportedOperationException.class,
                () -> controller.getState().getDeviceProfiles().put("x", null));
    }

    private static void profileCodecRoundTripsAndSkipsCorruptEntries() {
        Map<String, DeviceProfile> profiles = new LinkedHashMap<>();
        String specialId = "device\\\t\n\r-id";
        String specialName = "Buds\\ \t\n\r\u97f3\u4e50";
        profiles.put(specialId, new DeviceProfile(specialId, specialName, true, -22.5, 987654321L));
        profiles.put("plain", new DeviceProfile("plain", "Plain headset", false, -3.0, 0));
        ProfileCodec.GlobalSettings settings = new ProfileCodec.GlobalSettings(
                true, true, true, 0.2, -22.5);
        String encoded = ProfileCodec.encode(profiles, settings);
        TestAssert.assertEquals(encoded, ProfileCodec.encode(profiles, settings));
        ProfileCodec.DecodedData decoded = ProfileCodec.decode(encoded);
        TestAssert.assertEquals(settings.isEnabled(), decoded.getSettings().isEnabled());
        TestAssert.assertEquals(settings.isBluetoothOnlyMode(), decoded.getSettings().isBluetoothOnlyMode());
        TestAssert.assertEquals(settings.isLowVolumeGuardMode(), decoded.getSettings().isLowVolumeGuardMode());
        TestAssert.assertEquals(settings.getLowVolumeGuardThreshold(),
                decoded.getSettings().getLowVolumeGuardThreshold(), 0.0);
        TestAssert.assertEquals(settings.getAttenuationDb(), decoded.getSettings().getAttenuationDb(), 0.0);
        TestAssert.assertEquals(profiles, decoded.getProfiles());

        String withCorruption = encoded
                + "P\tcorrupt-id\tbroken\tperhaps\t-2.0\t5\n"
                + "P\tbad\tbad\ttrue\t-2.0\t\n"
                + "P\tbad\\qescape\tbad\ttrue\t-2.0\t5\n"
                + "P\tbad-id\\\tbad\ttrue\t-2.0\t5\n"
                + "P\tlater\tValid later profile\ttrue\t-6.0\t7\n";
        ProfileCodec.DecodedData recovered = ProfileCodec.decode(withCorruption);
        Map<String, DeviceProfile> expectedRecovered = new LinkedHashMap<>(profiles);
        expectedRecovered.put("later", new DeviceProfile("later", "Valid later profile", true, -6.0, 7));
        TestAssert.assertEquals(expectedRecovered, recovered.getProfiles());

        int headerEnd = encoded.indexOf('\n') + 1;
        String corruptSettingsPayload = encoded.substring(0, headerEnd)
                + "S\ttrue\ttrue\tinvalid\t0.2\t-22.5\n"
                + "P\tbad\\qescape\tbad\ttrue\t-2.0\t5\n"
                + "P\tstill-valid\tValid profile\ttrue\t-8.0\t9\n";
        ProfileCodec.DecodedData settingsFallback = ProfileCodec.decode(corruptSettingsPayload);
        TestAssert.assertFalse(settingsFallback.getSettings().isEnabled());
        TestAssert.assertFalse(settingsFallback.getSettings().isBluetoothOnlyMode());
        TestAssert.assertFalse(settingsFallback.getSettings().isLowVolumeGuardMode());
        TestAssert.assertEquals(0.25, settingsFallback.getSettings().getLowVolumeGuardThreshold(), 0.0);
        TestAssert.assertEquals(0.0, settingsFallback.getSettings().getAttenuationDb(), 0.0);
        TestAssert.assertEquals(Map.of("still-valid",
                new DeviceProfile("still-valid", "Valid profile", true, -8.0, 9)),
                settingsFallback.getProfiles());
        TestAssert.assertEquals(0, ProfileCodec.decode("truncated data").getProfiles().size());
        TestAssert.assertFalse(ProfileCodec.decode("truncated data").getSettings().isEnabled());
    }

    private static final class FakeEffect implements AudioEffectGateway {
        private EngineCapability capability;
        private double lastApplied = Double.NaN;
        private boolean failWhenAttenuated;

        private FakeEffect(EngineCapability capability) {
            this.capability = capability;
        }

        private void setCapability(EngineCapability capability) {
            this.capability = capability;
        }

        @Override
        public EngineCapability getCapability() {
            return capability;
        }

        @Override
        public void setAttenuationDb(double attenuationDb) {
            if (failWhenAttenuated && attenuationDb < 0.0) {
                throw new IllegalStateException("mock engine failure");
            }
            lastApplied = attenuationDb;
        }

        private double lastAppliedDb() { return lastApplied; }
    }

    private static final class FakeSystemVolume implements SystemVolumeGateway {
        private double ratio;

        private FakeSystemVolume(double ratio) { this.ratio = ratio; }
        private void setRatio(double ratio) { this.ratio = ratio; }

        @Override
        public double getMusicVolumeRatio() { return ratio; }
    }

    private static final class MemoryStore implements ProfileStore {
        private String encoded;

        private MemoryStore(String encoded) { this.encoded = encoded; }
        @Override
        public String load() { return encoded; }
        @Override
        public void save(String encodedProfilesAndSettings) { encoded = encodedProfilesAndSettings; }
    }
}




