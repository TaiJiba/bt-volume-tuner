package com.btvolumetuner.core;

/** Conversions between amplitude gain and decibels, and inclusive range helpers. */
public final class AudioMath {
    private AudioMath() {
    }

    /** Converts amplitude dB to linear gain. Negative infinity represents silence. */
    public static double dbToLinear(double db) {
        if (Double.isNaN(db)) {
            throw new IllegalArgumentException("db must be a number");
        }
        return Math.pow(10.0, db / 20.0);
    }

    /** Converts non-negative amplitude gain to dB. Zero gain returns negative infinity. */
    public static double linearToDb(double gain) {
        if (Double.isNaN(gain) || gain < 0.0) {
            throw new IllegalArgumentException("gain must be non-negative");
        }
        return 20.0 * Math.log10(gain);
    }

    public static int clamp(int value, int min, int max) {
        if (min > max) {
            throw new IllegalArgumentException("min must be <= max");
        }
        return Math.max(min, Math.min(max, value));
    }

    public static double clamp(double value, double min, double max) {
        if (Double.isNaN(value) || Double.isNaN(min) || Double.isNaN(max) || min > max) {
            throw new IllegalArgumentException("clamp requires numeric values and min <= max");
        }
        return Math.max(min, Math.min(max, value));
    }
}
