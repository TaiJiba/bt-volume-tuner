package com.btvolumetuner.core;

import java.util.Locale;

/** Deterministic command-line demonstration of the core attenuation behavior. */
public final class CliSimulator {
    private static final String DEVICE_ID = "demo-headphones";
    private static final String DEVICE_NAME = "Demo Bluetooth Headphones";

    private CliSimulator() {
    }

    /** Runs the non-interactive demo and returns its complete, deterministic report. */
    public static String runDemo() {
        RecordingEffectGateway effect = new RecordingEffectGateway(EngineCapability.DYNAMICS_PROCESSING);
        InMemoryProfileStore store = new InMemoryProfileStore();
        VolumeTunerController controller = new VolumeTunerController(
                effect, new FixedSystemVolumeGateway(), store, () -> 1_700_000_000_000L);

        controller.setBluetoothOnlyMode(true);
        controller.setEnabled(true);
        controller.setAttenuationDb(-20.0);
        controller.onBluetoothDeviceConnected(
                new AudioDeviceSnapshot(DEVICE_ID, DEVICE_NAME, true, true));
        TunerState bluetoothState = controller.getState();

        controller.onBluetoothDeviceDisconnected();
        TunerState speakerState = controller.getState();

        StringBuilder report = new StringBuilder();
        report.append("BT Volume Tuner CLI demo\n");
        report.append("Bluetooth connected: ").append(bluetoothState.getConnectedBluetoothDisplayName())
                .append("\n");
        report.append(String.format(Locale.ROOT, "Night attenuation: %.1f dB\n",
                bluetoothState.getAppliedAttenuationDb()));
        report.append(String.format(Locale.ROOT, "Bluetooth effective loudness: %.1f%%\n",
                loudnessPercent(bluetoothState.getAppliedAttenuationDb())));
        report.append(String.format(Locale.ROOT, "Speaker auto-bypass: %.1f dB\n",
                speakerState.getAppliedAttenuationDb()));
        report.append("Effective loudness table:\n");
        report.append("attenuation | relative loudness\n");
        for (double attenuationDb : new double[] { 0.0, -3.0, -6.0, -10.0, -20.0, -40.0 }) {
            report.append(String.format(Locale.ROOT, "%10.1f dB | %6.1f%%\n",
                    attenuationDb, loudnessPercent(attenuationDb)));
        }
        return report.toString();
    }

    /** Runs the demo when invoked as {@code java ... CliSimulator --demo}. */
    public static void main(String[] args) {
        if (args.length == 1 && "--demo".equals(args[0])) {
            System.out.print(runDemo());
            return;
        }
        System.err.println("Usage: CliSimulator --demo");
        System.exit(2);
    }

    private static double loudnessPercent(double attenuationDb) {
        return AudioMath.dbToLinear(attenuationDb) * 100.0;
    }

    private static final class FixedSystemVolumeGateway implements SystemVolumeGateway {
        @Override
        public double getMusicVolumeRatio() {
            return 0.25;
        }
    }

    private static final class RecordingEffectGateway implements AudioEffectGateway {
        private final EngineCapability capability;

        private RecordingEffectGateway(EngineCapability capability) {
            this.capability = capability;
        }

        @Override
        public EngineCapability getCapability() {
            return capability;
        }

        @Override
        public void setAttenuationDb(double attenuationDb) {
        }
    }

    private static final class InMemoryProfileStore implements ProfileStore {
        private String payload;

        @Override
        public String load() {
            return payload;
        }

        @Override
        public void save(String encodedProfilesAndSettings) {
            payload = encodedProfilesAndSettings;
        }
    }
}
