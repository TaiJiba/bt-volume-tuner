package com.btvolumetuner.core;

/** Maps a requested attenuation in decibels to an equalizer band level in millibels. */
public final class EqualizerLevelMapper {
    private static final double MILLIBELS_PER_DECIBEL = 100.0;

    private EqualizerLevelMapper() {
    }

    /**
     * Converts requested attenuation to the nearest millibel, clamps it to the band range,
     * and reports how much requested attenuation the band could not apply.
     *
     * @param requestedDb requested attenuation in dB
     * @param minMb minimum supported band level in millibels
     * @param maxMb maximum supported band level in millibels
     */
    public static Mapping map(double requestedDb, short minMb, short maxMb) {
        if (!Double.isFinite(requestedDb)) {
            throw new IllegalArgumentException("requestedDb must be finite");
        }
        if (minMb > maxMb) {
            throw new IllegalArgumentException("minMb must be <= maxMb");
        }

        long roundedMb = Math.round(requestedDb * MILLIBELS_PER_DECIBEL);
        short appliedMb = (short) Math.max(minMb, Math.min((long) maxMb, roundedMb));
        double appliedDb = appliedMb / MILLIBELS_PER_DECIBEL;
        return new Mapping(appliedMb, appliedDb, requestedDb - appliedDb);
    }

    /** The clamped equalizer value and the resulting attenuation error. */
    public static final class Mapping {
        private final short levelMb;
        private final double appliedDb;
        private final double residualDb;

        private Mapping(short levelMb, double appliedDb, double residualDb) {
            this.levelMb = levelMb;
            this.appliedDb = appliedDb;
            this.residualDb = residualDb;
        }

        public short getLevelMb() {
            return levelMb;
        }

        public double getAppliedDb() {
            return appliedDb;
        }

        /** Returns requested attenuation minus the attenuation represented by levelMb. */
        public double getResidualDb() {
            return residualDb;
        }
    }
}
