package com.btvolumetuner.core;

/** Platform adapter that reads the current STREAM_MUSIC volume as a 0..1 ratio. */
public interface SystemVolumeGateway {
    /** Returns current music volume divided by its maximum. */
    double getMusicVolumeRatio() throws Exception;
}
