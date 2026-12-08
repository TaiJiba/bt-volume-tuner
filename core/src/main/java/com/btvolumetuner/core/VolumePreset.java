package com.btvolumetuner.core;

/** Built-in extra attenuation levels for common listening situations. */
public enum VolumePreset {
    /** No attenuation beyond the device's current volume. */
    NORMAL("normal", "volume_preset_normal", 0.0),
    /** A moderate reduction for quiet listening. */
    QUIET("quiet", "volume_preset_quiet", -12.0),
    /** A stronger reduction for night listening. */
    NIGHT("night", "volume_preset_night", -24.0),
    /** The strongest preset, for very low-volume listening. */
    WHISPER("whisper", "volume_preset_whisper", -36.0);

    private final String id;
    private final String displayNameKey;
    private final double attenuationDb;

    VolumePreset(String id, String displayNameKey, double attenuationDb) {
        this.id = id;
        this.displayNameKey = displayNameKey;
        this.attenuationDb = attenuationDb;
    }

    /** Returns this preset's stable, lowercase identifier. */
    public String getId() {
        return id;
    }

    /** Returns the localization key for this preset's display name. */
    public String getDisplayNameKey() {
        return displayNameKey;
    }

    /** Returns the extra amplitude attenuation in decibels. */
    public double getAttenuationDb() {
        return attenuationDb;
    }

    /** Returns this preset's extra attenuation as a linear amplitude gain. */
    public double getLinearGain() {
        return AudioMath.dbToLinear(attenuationDb);
    }

    /**
     * Finds a preset by its stable identifier.
     *
     * @throws IllegalArgumentException if id is null or does not identify a preset
     */
    public static VolumePreset fromId(String id) {
        for (VolumePreset preset : values()) {
            if (preset.id.equals(id)) {
                return preset;
            }
        }
        throw new IllegalArgumentException("Unknown volume preset id: " + id);
    }
}
