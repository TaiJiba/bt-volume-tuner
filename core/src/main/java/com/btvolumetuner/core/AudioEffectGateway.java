package com.btvolumetuner.core;

/** Platform adapter for applying extra output attenuation. */
public interface AudioEffectGateway {
    /** Returns the best available processing engine. */
    EngineCapability getCapability();

    /** Applies an attenuation in dB, where 0 dB bypasses extra attenuation. */
    void setAttenuationDb(double attenuationDb) throws Exception;
}
