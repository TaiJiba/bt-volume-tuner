package com.btvolumetuner.app.audio;

import android.media.AudioManager;
import android.os.Build;

import com.btvolumetuner.core.SystemVolumeGateway;

import java.util.Objects;

/** STREAM_MUSIC adapter used by the low-volume guard and system volume controls. */
public final class AndroidSystemVolumeGateway implements SystemVolumeGateway {
    private static final int STREAM = AudioManager.STREAM_MUSIC;

    private final AudioManager audioManager;

    public AndroidSystemVolumeGateway(AudioManager audioManager) {
        this.audioManager = Objects.requireNonNull(audioManager, "audioManager");
    }

    @Override
    public double getMusicVolumeRatio() {
        int maximum = getMusicMaxVolume();
        return clamp(audioManager.getStreamVolume(STREAM), 0, maximum) / (double) maximum;
    }

    /** Sets the absolute STREAM_MUSIC index, clamped to the supported range. */
    public void setMusicVolume(int volume) {
        writeVolume(volume, getMusicMaxVolume());
    }

    /** Sets STREAM_MUSIC to the closest supported index for a fraction of maximum volume. */
    public void setMusicVolumeRatio(double ratio) {
        if (!Double.isFinite(ratio)) {
            throw new IllegalArgumentException("ratio must be finite");
        }
        int maximum = getMusicMaxVolume();
        double boundedRatio = Math.max(0.0, Math.min(1.0, ratio));
        writeVolume((int) Math.round(boundedRatio * maximum), maximum);
    }

    private int getMusicMaxVolume() {
        int maximum = audioManager.getStreamMaxVolume(STREAM);
        if (maximum <= 0) {
            throw new IllegalStateException("STREAM_MUSIC has no available volume range");
        }
        return maximum;
    }

    private void writeVolume(int index, int maximum) {
        int minimum = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? audioManager.getStreamMinVolume(STREAM) : 0;
        if (minimum < 0 || minimum > maximum) {
            throw new IllegalStateException("Invalid STREAM_MUSIC volume range");
        }
        audioManager.setStreamVolume(STREAM, clamp(index, minimum, maximum), 0);
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
