package com.btvolumetuner.core;

/** A monotonic linear-in-gain ramp sampled over time to avoid abrupt gain changes. */
public final class GainRamp {
    private final double startGain;
    private final double targetGain;
    private final long durationMs;
    private final long tickIntervalMs;

    /**
     * @param startGain current non-negative amplitude gain
     * @param targetGain desired non-negative amplitude gain
     * @param durationMs ramp duration; zero makes the target immediate
     * @param tickIntervalMs positive interval used when producing sample values
     */
    public GainRamp(double startGain, double targetGain, long durationMs, long tickIntervalMs) {
        if (!Double.isFinite(startGain) || startGain < 0.0
                || !Double.isFinite(targetGain) || targetGain < 0.0) {
            throw new IllegalArgumentException("gains must be finite and non-negative");
        }
        if (durationMs < 0) {
            throw new IllegalArgumentException("durationMs must be non-negative");
        }
        if (tickIntervalMs <= 0) {
            throw new IllegalArgumentException("tickIntervalMs must be positive");
        }
        this.startGain = startGain;
        this.targetGain = targetGain;
        this.durationMs = durationMs;
        this.tickIntervalMs = tickIntervalMs;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public long getTickIntervalMs() {
        return tickIntervalMs;
    }

    /**
     * Returns the gain at elapsed time, clamping times before or after the ramp to its ends.
     * Interpolation is linear in amplitude gain, so values remain monotonic in either direction.
     */
    public double valueAt(long elapsedMs) {
        if (durationMs == 0 || elapsedMs >= durationMs) {
            return targetGain;
        }
        if (elapsedMs <= 0) {
            return startGain;
        }
        double fraction = (double) elapsedMs / durationMs;
        return startGain + (targetGain - startGain) * fraction;
    }

    /**
     * Returns gains at time zero, each fixed tick, and the exact endpoint. The returned array is
     * newly allocated for each call. For a zero-duration ramp, the sole value is the target.
     */
    public double[] getSampleValues() {
        if (durationMs == 0) {
            return new double[] { targetGain };
        }

        long fullTicks = durationMs / tickIntervalMs;
        boolean hasPartialFinalTick = durationMs % tickIntervalMs != 0;
        if (fullTicks >= Integer.MAX_VALUE
                || (hasPartialFinalTick && fullTicks >= Integer.MAX_VALUE - 1L)) {
            throw new IllegalStateException("too many samples to fit in a Java array");
        }
        int sampleCount = (int) fullTicks + 1 + (hasPartialFinalTick ? 1 : 0);
        double[] samples = new double[sampleCount];
        for (int index = 0; index < sampleCount; index++) {
            long elapsedMs;
            if (index == sampleCount - 1) {
                elapsedMs = durationMs;
            } else {
                elapsedMs = (long) index * tickIntervalMs;
            }
            samples[index] = valueAt(elapsedMs);
        }
        return samples;
    }
}
