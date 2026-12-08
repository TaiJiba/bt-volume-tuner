package com.btvolumetuner.app.audio;

import android.media.audiofx.AudioEffect;
import android.media.audiofx.Equalizer;
import android.os.Build;

import com.btvolumetuner.core.EngineCapability;
import com.btvolumetuner.core.EqualizerLevelMapper;

/** Equalizer-based global-session attenuation for devices without DynamicsProcessing. */
@SuppressWarnings("deprecation") // The output-mix session is intentional.
public final class EqualizerFallbackEngine implements AutoCloseable {
    private static final int OUTPUT_MIX_SESSION = 0;

    private Equalizer equalizer;
    private final short bandCount;
    private final short minimumBandLevelMb;
    private final short maximumBandLevelMb;
    private short lastBandLevelMb;

    public EqualizerFallbackEngine() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            throw new UnsupportedOperationException("Equalizer requires Android 8 or newer");
        }

        Equalizer created = new Equalizer(0, OUTPUT_MIX_SESSION);
        equalizer = created;
        try {
            bandCount = created.getNumberOfBands();
            short[] range = created.getBandLevelRange();
            if (!created.hasControl() || bandCount <= 0 || range == null || range.length < 2
                    || range[0] >= 0 || range[1] < 0) {
                throw new UnsupportedOperationException("Equalizer has no usable attenuation range");
            }
            minimumBandLevelMb = range[0];
            maximumBandLevelMb = range[1];
            writeBandLevels(created, (short) 0);
            int status = created.setEnabled(true);
            if (status != AudioEffect.SUCCESS) {
                throw new IllegalStateException("Unable to enable Equalizer: " + status);
            }
        } catch (RuntimeException | LinkageError failure) {
            detachAfterFailure(failure);
            throw failure;
        }
    }

    public EngineCapability getCapability() {
        return EngineCapability.EQUALIZER_FALLBACK;
    }

    double getMinimumAttenuationDb() {
        return mapAttenuation(getCapability().getMinimumAttenuationDb()).getAppliedDb();
    }

    /** Applies one millibel value to all bands and returns the represented dB value. */
    public double setAttenuationDb(double attenuationDb) {
        EqualizerLevelMapper.Mapping mapping = mapAttenuation(attenuationDb);
        Equalizer current = equalizer;
        if (current == null) {
            throw new IllegalStateException("EqualizerFallbackEngine is detached");
        }
        try {
            if (!current.hasControl()) {
                throw new IllegalStateException("Lost control of Equalizer");
            }
            if (lastBandLevelMb != mapping.getLevelMb()) {
                writeBandLevels(current, mapping.getLevelMb());
            }
            return mapping.getAppliedDb();
        } catch (RuntimeException | LinkageError failure) {
            detachAfterFailure(failure);
            throw failure;
        }
    }

    private EqualizerLevelMapper.Mapping mapAttenuation(double attenuationDb) {
        return EqualizerLevelMapper.map(getCapability().clampAttenuationDb(attenuationDb),
                minimumBandLevelMb, maximumBandLevelMb);
    }

    private void writeBandLevels(Equalizer target, short levelMb) {
        for (short band = 0; band < bandCount; band++) {
            target.setBandLevel(band, levelMb);
        }
        lastBandLevelMb = levelMb;
    }

    /** Releases the platform effect. Safe to call more than once. */
    public void detach() {
        Equalizer current = equalizer;
        equalizer = null;
        if (current != null) {
            current.release();
        }
    }

    private void detachAfterFailure(Throwable failure) {
        try {
            detach();
        } catch (RuntimeException | LinkageError cleanupFailure) {
            if (cleanupFailure != failure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
    }

    @Override
    public void close() {
        detach();
    }
}
