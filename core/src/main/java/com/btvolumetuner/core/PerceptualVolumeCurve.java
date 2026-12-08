package com.btvolumetuner.core;

/** A slider with a mute position followed by audible positions equally spaced in dB. */
public final class PerceptualVolumeCurve {
    private final int steps;
    private final double minDb;

    /**
     * The highest step is unity gain. Step 1 is minDb unless it is the only audible step.
     * The finite, negative dB floor and step count must allow distinct double gains.
     */
    public PerceptualVolumeCurve(int steps, double minDb) {
        if (steps < 1 || !Double.isFinite(minDb) || minDb >= 0.0) {
            throw new IllegalArgumentException("steps must be positive and minDb finite and negative");
        }
        if (steps > 1) {
            // Normal gains have relative precision; near underflow the absolute spacing is fixed.
            double floorGain = AudioMath.dbToLinear(minDb);
            double relativeSpacing = Math.max(Math.ulp(1.0), Double.MIN_VALUE / floorGain);
            double resolutionDb = 20.0 * Math.log1p(relativeSpacing) / Math.log(10.0);
            if (-minDb / (steps - 1) <= resolutionDb) {
                throw new IllegalArgumentException("dB range and step count exceed gain precision");
            }
        }
        this.steps = steps;
        this.minDb = minDb;
    }

    /** Returns the level in dB, or negative infinity at mute. */
    public double stepToDb(int step) {
        if (step < 0 || step > steps) {
            throw new IllegalArgumentException("step must be between 0 and " + steps);
        }
        if (step == 0) {
            return Double.NEGATIVE_INFINITY;
        }
        if (step == steps) {
            return 0.0;
        }
        return minDb * ((double) (steps - step) / (steps - 1));
    }

    public double stepToGain(int step) {
        return AudioMath.dbToLinear(stepToDb(step));
    }

    /**
     * Rounds to the nearest audible step in dB, saturating at either end.
     * Only zero gain selects mute. Half steps round toward the louder position.
     */
    public int gainToStep(double gain) {
        double db = AudioMath.linearToDb(gain);
        if (db == Double.NEGATIVE_INFINITY) {
            return 0;
        }
        double fractionFromFloor = (AudioMath.clamp(db, minDb, 0.0) - minDb) / -minDb;
        return 1 + (int) Math.round(fractionFromFloor * (steps - 1));
    }
}
