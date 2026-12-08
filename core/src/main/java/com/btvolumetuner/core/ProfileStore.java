package com.btvolumetuner.core;

/** Persistence boundary for the core's encoded settings and Bluetooth profiles. */
public interface ProfileStore {
    /** Loads a previously saved codec payload, or {@code null} if none exists. */
    String load() throws Exception;

    /** Atomically replaces the previously saved codec payload. */
    void save(String encodedProfilesAndSettings) throws Exception;
}
