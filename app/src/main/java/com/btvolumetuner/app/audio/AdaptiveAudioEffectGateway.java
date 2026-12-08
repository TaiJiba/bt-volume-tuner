package com.btvolumetuner.app.audio;

import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;

import com.btvolumetuner.core.AudioEffectGateway;
import com.btvolumetuner.core.AudioMath;
import com.btvolumetuner.core.EngineCapability;
import com.btvolumetuner.core.GainRamp;

/** Owns the platform effects and performs gain changes on a dedicated looper. */
public final class AdaptiveAudioEffectGateway implements AudioEffectGateway, AutoCloseable {
    private static final String TAG = "AdaptiveAudioEffect";
    private static final long RAMP_DURATION_MS = 180L;
    private static final long RAMP_TICK_MS = 20L;

    private static HandlerThread worker;
    private static int workerUsers;

    private final Object lifecycleLock = new Object();
    private final Handler audioHandler;
    private final Runnable updateTarget = this::updateTarget;
    private volatile EngineCapability capability = EngineCapability.UNAVAILABLE;
    private volatile Runnable capabilityChangedListener;
    private volatile boolean closed;
    private double requestedDb;

    // Accessed only on the audio looper.
    private DynamicsProcessingEngine dynamicsEngine;
    private EqualizerFallbackEngine equalizerEngine;
    private double currentGain = 1.0;
    private Ramp activeRamp;

    public AdaptiveAudioEffectGateway() {
        audioHandler = new Handler(acquireWorker().getLooper());
        audioHandler.post(this::initialize);
    }

    /** Registers a callback invoked whenever the active engine capability changes. */
    public void setCapabilityChangedListener(Runnable listener) {
        capabilityChangedListener = listener;
    }

    // Serialize release and attachment when the shared runtime is closed and recreated.
    private static synchronized HandlerThread acquireWorker() {
        if (worker == null) {
            worker = new HandlerThread("BtVolumeTuner-AudioEffects");
            worker.start();
        }
        workerUsers++;
        return worker;
    }

    private static synchronized void releaseWorker() {
        if (--workerUsers == 0) {
            worker.quitSafely();
            worker = null;
        }
    }

    @Override
    public EngineCapability getCapability() {
        // Non-blocking: returns UNAVAILABLE while the background probe is in flight, then
        // notifies capabilityChangedListener when DynamicsProcessing or Equalizer attaches.
        return closed ? EngineCapability.UNAVAILABLE : capability;
    }

    @Override
    public void setAttenuationDb(double attenuationDb) {
        if (!Double.isFinite(attenuationDb)) {
            throw new IllegalArgumentException("attenuationDb must be finite");
        }
        synchronized (lifecycleLock) {
            if (closed) return;
            requestedDb = attenuationDb;
            audioHandler.removeCallbacks(updateTarget);
            audioHandler.post(updateTarget);
        }
    }

    private void initialize() {
        if (closed) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                dynamicsEngine = new DynamicsProcessingEngine();
                updateCapability(dynamicsEngine.getCapability());
                return;
            } catch (RuntimeException | LinkageError failure) {
                Log.w(TAG, "Global DynamicsProcessing is unavailable", failure);
            }
        }
        attachEqualizer();
    }

    private void attachEqualizer() {
        if (closed || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            equalizerEngine = new EqualizerFallbackEngine();
            updateCapability(equalizerEngine.getCapability());
        } catch (RuntimeException | LinkageError failure) {
            Log.w(TAG, "Global Equalizer is unavailable", failure);
        }
    }

    private void updateCapability(EngineCapability next) {
        EngineCapability resolved = next == null ? EngineCapability.UNAVAILABLE : next;
        EngineCapability previous = capability;
        capability = resolved;
        if (previous != resolved) {
            notifyCapabilityChanged();
        }
    }

    private void notifyCapabilityChanged() {
        if (closed) return;
        Runnable listener = capabilityChangedListener;
        if (listener != null) {
            try {
                listener.run();
            } catch (RuntimeException failure) {
                Log.w(TAG, "Capability change listener failed", failure);
            }
        }
    }

    private void updateTarget() {
        double targetDb;
        synchronized (lifecycleLock) {
            if (closed) return;
            targetDb = requestedDb;
        }
        startRamp(targetDb);
    }

    private void startRamp(double targetDb) {
        if (closed || capability == EngineCapability.UNAVAILABLE) return;
        double boundedDb = capability.clampAttenuationDb(targetDb);
        if (equalizerEngine != null) {
            boundedDb = Math.max(boundedDb, equalizerEngine.getMinimumAttenuationDb());
        }
        double targetGain = AudioMath.dbToLinear(boundedDb);
        if (currentGain == targetGain) {
            cancelRamp();
        } else if (activeRamp == null) {
            activeRamp = new Ramp(targetDb, targetGain);
            audioHandler.postDelayed(activeRamp, RAMP_TICK_MS);
        } else {
            activeRamp.retarget(targetDb, targetGain);
        }
    }

    private void cancelRamp() {
        if (activeRamp != null) {
            audioHandler.removeCallbacks(activeRamp);
            activeRamp = null;
        }
    }

    private final class Ramp implements Runnable {
        private double targetDb = Double.NaN;
        private GainRamp ramp;
        private long lastTickMs = SystemClock.uptimeMillis();
        private long startMs;

        private Ramp(double targetDb, double targetGain) {
            retarget(targetDb, targetGain);
        }

        private void retarget(double newTargetDb, double targetGain) {
            if (targetDb == newTargetDb) return;
            targetDb = newTargetDb;
            // Keep the pending tick so rapid slider events cannot postpone all gain changes.
            startMs = lastTickMs;
            ramp = new GainRamp(currentGain, targetGain, RAMP_DURATION_MS, RAMP_TICK_MS);
        }

        @Override
        public void run() {
            if (closed || activeRamp != this) return;
            lastTickMs = SystemClock.uptimeMillis();
            long elapsedMs = lastTickMs - startMs;
            double attenuationDb = AudioMath.linearToDb(ramp.valueAt(elapsedMs));
            try {
                double appliedDb = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dynamicsEngine != null)
                        ? dynamicsEngine.setAttenuationDb(attenuationDb)
                        : equalizerEngine.setAttenuationDb(attenuationDb);
                currentGain = AudioMath.dbToLinear(appliedDb);
            } catch (RuntimeException | LinkageError failure) {
                onEffectFailure(failure, targetDb);
                return;
            }
            if (elapsedMs >= ramp.getDurationMs()) {
                activeRamp = null;
            } else {
                audioHandler.postDelayed(this, Math.min(RAMP_TICK_MS, ramp.getDurationMs() - elapsedMs));
            }
        }
    }

    private void onEffectFailure(Throwable failure, double targetDb) {
        Log.w(TAG, "Unable to apply attenuation with " + capability, failure);
        EngineCapability previousCapability = capability;
        boolean tryEqualizer = dynamicsEngine != null;
        double previousDb = AudioMath.linearToDb(currentGain);
        if (!tryEqualizer || closed) {
            releaseEffects(true);
            return;
        }
        // Detach DynamicsProcessing quietly before attempting Equalizer fallback to avoid
        // emitting a transient UNAVAILABLE state if Equalizer attaches immediately.
        releaseEffects(false);

        attachEqualizer();
        if (equalizerEngine != null) {
            try {
                currentGain = AudioMath.dbToLinear(equalizerEngine.setAttenuationDb(previousDb));
                startRamp(targetDb);
            } catch (RuntimeException | LinkageError fallbackFailure) {
                Log.w(TAG, "Unable to apply attenuation with fallback Equalizer", fallbackFailure);
                releaseEffects(true);
            }
        } else if (previousCapability != EngineCapability.UNAVAILABLE) {
            notifyCapabilityChanged();
        }
    }

    private void releaseEffects(boolean notifyCapabilityChange) {
        cancelRamp();
        if (notifyCapabilityChange) {
            updateCapability(EngineCapability.UNAVAILABLE);
        } else {
            capability = EngineCapability.UNAVAILABLE;
        }
        currentGain = 1.0;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dynamicsEngine != null) {
                dynamicsEngine.detach();
            }
            if (equalizerEngine != null) equalizerEngine.detach();
        } catch (RuntimeException | LinkageError failure) {
            Log.w(TAG, "Unable to release audio effect cleanly", failure);
        } finally {
            // Only one engine is ever attached at a time.
            dynamicsEngine = null;
            equalizerEngine = null;
        }
    }

    @Override
    public void close() {
        synchronized (lifecycleLock) {
            if (closed) return;
            closed = true;
            capabilityChangedListener = null;
            audioHandler.removeCallbacks(updateTarget);
            audioHandler.post(() -> {
                try {
                    releaseEffects(false);
                } finally {
                    releaseWorker();
                }
            });
        }
    }
}
