package com.btvolumetuner.core;

/** Attenuation range supported by an audio effect implementation. */
public enum EngineCapability {
    /** Full dynamics processing range, down to -60 dB. */
    DYNAMICS_PROCESSING(-60.0),
    /** Equalizer-only fallback with a conservative -15 dB floor. */
    EQUALIZER_FALLBACK(-15.0),
    /** No usable processing engine; only unity gain can be requested. */
    UNAVAILABLE(0.0);

    private final double minimumAttenuationDb;

    EngineCapability(double minimumAttenuationDb) {
        this.minimumAttenuationDb = minimumAttenuationDb;
    }

    public double getMinimumAttenuationDb() { return minimumAttenuationDb; }

    /** Clamps a finite requested attenuation to the capability's supported range. */
    public double clampAttenuationDb(double attenuationDb) {
        if (!Double.isFinite(attenuationDb)) {
            throw new IllegalArgumentException("attenuationDb must be finite");
        }
        return AudioMath.clamp(attenuationDb, minimumAttenuationDb, 0.0);
    }
}
