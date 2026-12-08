package com.btvolumetuner.app.audio;

import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.os.Build;

import androidx.annotation.RequiresApi;

import com.btvolumetuner.core.EngineCapability;

/** Global-session DynamicsProcessing adapter that changes input gain only. */
@RequiresApi(Build.VERSION_CODES.P)
public final class DynamicsProcessingEngine implements AutoCloseable {
    private static final int OUTPUT_MIX_SESSION = 0;

    private DynamicsProcessing effect;

    public DynamicsProcessingEngine() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            throw new UnsupportedOperationException("DynamicsProcessing requires Android 9 or newer");
        }

        // The input gain stage is always present. Disable all EQ, compressor and limiter stages.
        DynamicsProcessing.Config config = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                false, 0, false, 0, false, 0, false).build();
        DynamicsProcessing created = new DynamicsProcessing(0, OUTPUT_MIX_SESSION, config);
        effect = created;
        try {
            if (!created.hasControl() || created.getChannelCount() <= 0) {
                throw new IllegalStateException("DynamicsProcessing has no controllable channels");
            }
            created.setInputGainAllChannelsTo(0.0f);
            int status = created.setEnabled(true);
            if (status != AudioEffect.SUCCESS) {
                throw new IllegalStateException("Unable to enable DynamicsProcessing: " + status);
            }
        } catch (RuntimeException | LinkageError failure) {
            detachAfterFailure(failure);
            throw failure;
        }
    }

    public EngineCapability getCapability() {
        return EngineCapability.DYNAMICS_PROCESSING;
    }

    /** Applies uniform input gain in dB and returns the gain written to the effect. */
    public double setAttenuationDb(double attenuationDb) {
        float appliedDb = (float) getCapability().clampAttenuationDb(attenuationDb);
        DynamicsProcessing current = effect;
        if (current == null) {
            throw new IllegalStateException("DynamicsProcessingEngine is detached");
        }
        try {
            if (!current.hasControl()) {
                throw new IllegalStateException("Lost control of DynamicsProcessing");
            }
            current.setInputGainAllChannelsTo(appliedDb);
            return appliedDb;
        } catch (RuntimeException | LinkageError failure) {
            detachAfterFailure(failure);
            throw failure;
        }
    }

    /** Releases the platform effect. Safe to call more than once. */
    public void detach() {
        DynamicsProcessing current = effect;
        effect = null;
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
