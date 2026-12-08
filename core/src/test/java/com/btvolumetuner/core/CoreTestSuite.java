package com.btvolumetuner.core;

import java.util.ArrayList;
import java.util.List;

/** Zero-dependency test runner for core tests. */
public final class CoreTestSuite {
    @FunctionalInterface
    private interface TestBody {
        void run() throws Throwable;
    }

    private static final class TestCase {
        private final String name;
        private final TestBody body;

        private TestCase(String name, TestBody body) {
            this.name = name;
            this.body = body;
        }
    }

    private CoreTestSuite() {
    }

    private static void gainConversions() {
        TestAssert.assertEquals(0.1, AudioMath.dbToLinear(-20.0), 1e-9);
        TestAssert.assertEquals(-6.0206, AudioMath.linearToDb(0.5), 1e-3);
        TestAssert.assertEquals(0.0, AudioMath.dbToLinear(Double.NEGATIVE_INFINITY), 0.0);
        TestAssert.assertEquals(Double.NEGATIVE_INFINITY, AudioMath.linearToDb(0.0), 0.0);
        TestAssert.assertEquals(20.0, AudioMath.linearToDb(10.0), 1e-12);
        TestAssert.assertThrows(IllegalArgumentException.class, () -> AudioMath.linearToDb(-0.1));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> AudioMath.linearToDb(Double.NaN));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> AudioMath.dbToLinear(Double.NaN));
    }

    private static void clampRanges() {
        TestAssert.assertEquals(2, AudioMath.clamp(1, 2, 4));
        TestAssert.assertEquals(3, AudioMath.clamp(3, 2, 4));
        TestAssert.assertEquals(4, AudioMath.clamp(5, 2, 4));
        TestAssert.assertEquals(-1.0, AudioMath.clamp(-2.0, -1.0, 1.0), 0.0);
        TestAssert.assertEquals(0.5, AudioMath.clamp(0.5, -1.0, 1.0), 0.0);
        TestAssert.assertEquals(1.0, AudioMath.clamp(2.0, -1.0, 1.0), 0.0);
        TestAssert.assertThrows(IllegalArgumentException.class, () -> AudioMath.clamp(0, 1, 0));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> AudioMath.clamp(0.0, 1.0, 0.0));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> AudioMath.clamp(Double.NaN, 0.0, 1.0));
    }

    private static void perceptualSteps() {
        PerceptualVolumeCurve curve = new PerceptualVolumeCurve(100, -60.0);
        TestAssert.assertEquals(Double.NEGATIVE_INFINITY, curve.stepToDb(0), 0.0);
        TestAssert.assertEquals(0.0, curve.stepToGain(0), 0.0);
        TestAssert.assertEquals(0, curve.gainToStep(curve.stepToGain(0)));
        TestAssert.assertEquals(-60.0, curve.stepToDb(1), 0.0);
        TestAssert.assertEquals(0.001, curve.stepToGain(1), 1e-12);
        TestAssert.assertEquals(0.0, curve.stepToDb(100), 0.0);
        TestAssert.assertEquals(1.0, curve.stepToGain(100), 0.0);

        double previousGain = 0.0;
        for (int step = 1; step <= 100; step++) {
            double gain = curve.stepToGain(step);
            TestAssert.assertTrue(gain > previousGain, "Gain must increase at step " + step);
            TestAssert.assertEquals(-60.0 + (step - 1) * 60.0 / 99, AudioMath.linearToDb(gain), 1e-9);
            TestAssert.assertEquals(step, curve.gainToStep(gain));
            previousGain = gain;
        }
    }

    private static void nearestStep() {
        PerceptualVolumeCurve curve = new PerceptualVolumeCurve(4, -60.0);
        // Steps 2 and 3 are -40 and -20 dB. Their perceptual midpoint is -30 dB.
        TestAssert.assertEquals(2, curve.gainToStep(AudioMath.dbToLinear(-30.1)));
        TestAssert.assertEquals(3, curve.gainToStep(AudioMath.dbToLinear(-30.0)));
        TestAssert.assertEquals(3, curve.gainToStep(AudioMath.dbToLinear(-29.9)));
        TestAssert.assertEquals(1, curve.gainToStep(Double.MIN_VALUE));
        TestAssert.assertEquals(4, curve.gainToStep(2.0));
    }

    private static void singleAudibleStep() {
        PerceptualVolumeCurve curve = new PerceptualVolumeCurve(1, -48.0);
        TestAssert.assertEquals(0.0, curve.stepToGain(0), 0.0);
        TestAssert.assertEquals(1.0, curve.stepToGain(1), 0.0);
        TestAssert.assertEquals(0, curve.gainToStep(0.0));
        TestAssert.assertEquals(1, curve.gainToStep(0.001));
        TestAssert.assertEquals(1, curve.gainToStep(1.0));
    }

    private static void invalidCurveInputs() {
        TestAssert.assertThrows(IllegalArgumentException.class, () -> new PerceptualVolumeCurve(0, -60.0));
        for (double floor : new double[] { 0.0, 1.0, Double.NaN, Double.NEGATIVE_INFINITY }) {
            TestAssert.assertThrows(IllegalArgumentException.class, () -> new PerceptualVolumeCurve(2, floor));
        }
        // Such floors would coincide with mute or unity when converted to gain.
        TestAssert.assertThrows(IllegalArgumentException.class, () -> new PerceptualVolumeCurve(4, -7000.0));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> new PerceptualVolumeCurve(4, -1e-20));
        PerceptualVolumeCurve curve = new PerceptualVolumeCurve(2, -48.0);
        TestAssert.assertThrows(IllegalArgumentException.class, () -> curve.stepToGain(-1));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> curve.stepToDb(3));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> curve.gainToStep(-1.0));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> curve.gainToStep(Double.NaN));
    }

    private static void equalizerLevelMapping() {
        EqualizerLevelMapper.Mapping sixDb = EqualizerLevelMapper.map(-6.0, (short) -1500, (short) 1500);
        TestAssert.assertEquals(-600, sixDb.getLevelMb());
        TestAssert.assertEquals(-6.0, sixDb.getAppliedDb(), 0.0);
        TestAssert.assertEquals(0.0, sixDb.getResidualDb(), 0.0);

        EqualizerLevelMapper.Mapping belowRange = EqualizerLevelMapper.map(
                -30.0, (short) -1500, (short) 1500);
        TestAssert.assertEquals(-1500, belowRange.getLevelMb());
        TestAssert.assertEquals(-15.0, belowRange.getAppliedDb(), 0.0);
        TestAssert.assertEquals(-15.0, belowRange.getResidualDb(), 0.0);

        EqualizerLevelMapper.Mapping rounded = EqualizerLevelMapper.map(
                -1.234, (short) -1500, (short) 1500);
        TestAssert.assertEquals(-123, rounded.getLevelMb());
        TestAssert.assertEquals(-0.004, rounded.getResidualDb(), 1e-12);
        TestAssert.assertThrows(IllegalArgumentException.class,
                () -> EqualizerLevelMapper.map(-6.0, (short) 100, (short) -100));
        TestAssert.assertThrows(IllegalArgumentException.class,
                () -> EqualizerLevelMapper.map(Double.NaN, (short) -1500, (short) 1500));
    }

    private static void gainRamps() {
        GainRamp ramp = new GainRamp(1.0, 0.1, 100, 10);
        TestAssert.assertEquals(1.0, ramp.valueAt(0), 0.0);
        TestAssert.assertEquals(0.55, ramp.valueAt(50), 1e-12);
        TestAssert.assertEquals(0.1, ramp.valueAt(100), 0.0);
        TestAssert.assertEquals(1.0, ramp.valueAt(-1), 0.0);
        TestAssert.assertEquals(0.1, ramp.valueAt(101), 0.0);

        double[] samples = ramp.getSampleValues();
        TestAssert.assertEquals(11, samples.length);
        for (int index = 1; index < samples.length; index++) {
            TestAssert.assertTrue(samples[index] <= samples[index - 1],
                    "Descending ramp must be monotonic at sample " + index);
        }
        TestAssert.assertEquals(0.1, samples[samples.length - 1], 0.0);

        GainRamp immediate = new GainRamp(1.0, 0.1, 0, 10);
        TestAssert.assertEquals(0.1, immediate.valueAt(0), 0.0);
        TestAssert.assertEquals(1, immediate.getSampleValues().length);
        TestAssert.assertEquals(0.1, immediate.getSampleValues()[0], 0.0);
        GainRamp ascending = new GainRamp(0.1, 1.0, 20, 7);
        double[] ascendingSamples = ascending.getSampleValues();
        TestAssert.assertEquals(0.1, ascendingSamples[0], 0.0);
        for (int index = 1; index < ascendingSamples.length; index++) {
            TestAssert.assertTrue(ascendingSamples[index] >= ascendingSamples[index - 1],
                    "Ascending ramp must be monotonic at sample " + index);
        }
        TestAssert.assertEquals(1.0, ascendingSamples[ascendingSamples.length - 1], 0.0);
        TestAssert.assertThrows(IllegalArgumentException.class, () -> new GainRamp(1.0, 0.5, -1, 10));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> new GainRamp(1.0, 0.5, 10, 0));
        TestAssert.assertThrows(IllegalArgumentException.class, () -> new GainRamp(-1.0, 0.5, 10, 1));
    }

    private static void volumePresets() {
        VolumePreset[] presets = VolumePreset.values();
        TestAssert.assertTrue(presets.length > 0, "At least one volume preset must be defined");
        for (int index = 0; index < presets.length; index++) {
            VolumePreset preset = presets[index];
            TestAssert.assertTrue(preset.getId() != null && !preset.getId().isEmpty(),
                    "Preset id must not be empty");
            TestAssert.assertTrue(preset.getDisplayNameKey() != null
                            && !preset.getDisplayNameKey().isEmpty(),
                    "Preset display name key must not be empty");
            TestAssert.assertEquals(AudioMath.dbToLinear(preset.getAttenuationDb()),
                    preset.getLinearGain(), 1e-9);
            TestAssert.assertEquals(preset, VolumePreset.fromId(preset.getId()));
            if (index > 0) {
                TestAssert.assertTrue(presets[index - 1].getAttenuationDb()
                                > preset.getAttenuationDb(),
                        "Presets must be ordered from loudest to quietest");
            }
        }

        TestAssert.assertEquals("normal", VolumePreset.NORMAL.getId());
        TestAssert.assertEquals("quiet", VolumePreset.QUIET.getId());
        TestAssert.assertEquals("night", VolumePreset.NIGHT.getId());
        TestAssert.assertEquals("whisper", VolumePreset.WHISPER.getId());
        TestAssert.assertEquals(0.0, VolumePreset.NORMAL.getAttenuationDb(), 0.0);
        TestAssert.assertEquals(-12.0, VolumePreset.QUIET.getAttenuationDb(), 0.0);
        TestAssert.assertEquals(-24.0, VolumePreset.NIGHT.getAttenuationDb(), 0.0);
        TestAssert.assertEquals(-36.0, VolumePreset.WHISPER.getAttenuationDb(), 0.0);
        TestAssert.assertThrows(IllegalArgumentException.class,
                () -> VolumePreset.fromId("unknown"));
        TestAssert.assertThrows(IllegalArgumentException.class,
                () -> VolumePreset.fromId(null));
    }

    public static void main(String[] args) {
        List<TestCase> tests = new ArrayList<>();
        tests.add(new TestCase("assertTrue accepts true", () -> TestAssert.assertTrue(true)));
        tests.add(new TestCase("assertFalse accepts false", () -> TestAssert.assertFalse(false)));
        tests.add(new TestCase("assertEquals compares values", () -> TestAssert.assertEquals("core", "core")));
        tests.add(new TestCase("assertThrows returns expected exception", () -> {
            IllegalArgumentException exception = TestAssert.assertThrows(
                    IllegalArgumentException.class,
                    () -> { throw new IllegalArgumentException("expected"); });
            TestAssert.assertEquals("expected", exception.getMessage());
        }));

        tests.add(new TestCase("amplitude gain and dB conversions", CoreTestSuite::gainConversions));
        tests.add(new TestCase("inclusive clamp ranges", CoreTestSuite::clampRanges));
        tests.add(new TestCase("equal dB steps and exact slider round trips", CoreTestSuite::perceptualSteps));
        tests.add(new TestCase("nearest audible step in dB", CoreTestSuite::nearestStep));
        tests.add(new TestCase("single audible step", CoreTestSuite::singleAudibleStep));
        tests.add(new TestCase("invalid curve inputs", CoreTestSuite::invalidCurveInputs));
        tests.add(new TestCase("equalizer millibel mapping", CoreTestSuite::equalizerLevelMapping));
        tests.add(new TestCase("monotonic gain ramps", CoreTestSuite::gainRamps));
        tests.add(new TestCase("ordered night-listening volume presets", CoreTestSuite::volumePresets));
        tests.add(new TestCase("Bluetooth controller and profile codec", ControllerAndProfileTests::runAll));
        tests.add(new TestCase("deterministic CLI attenuation demo", CliSimulatorTests::runAll));

        int failures = 0;
        for (TestCase test : tests) {
            try {
                test.body.run();
                System.out.println("[PASS] " + test.name);
            } catch (Throwable failure) {
                failures++;
                System.err.println("[FAIL] " + test.name + ": " + failure);
                failure.printStackTrace(System.err);
            }
        }

        System.out.println("Core tests: " + (tests.size() - failures) + " passed, " + failures + " failed");
        if (failures != 0) {
            System.exit(1);
        }
    }
}
