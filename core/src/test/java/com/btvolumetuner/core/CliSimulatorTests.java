package com.btvolumetuner.core;

/** Tests for the deterministic command-line demo. */
public final class CliSimulatorTests {
    private CliSimulatorTests() {
    }

    public static void runAll() {
        String first = CliSimulator.runDemo();
        String second = CliSimulator.runDemo();
        TestAssert.assertEquals(first, second);
        TestAssert.assertTrue(first.contains("Bluetooth connected: Demo Bluetooth Headphones"));
        TestAssert.assertTrue(first.contains("Night attenuation: -20.0 dB"));
        TestAssert.assertTrue(first.contains("Speaker auto-bypass: 0.0 dB"));
        TestAssert.assertTrue(first.contains("Effective loudness table:"));
        TestAssert.assertTrue(first.contains("-20.0 dB |   10.0%"));
        TestAssert.assertTrue(first.contains("-40.0 dB |    1.0%"));
    }
}
