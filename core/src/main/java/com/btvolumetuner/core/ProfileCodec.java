package com.btvolumetuner.core;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Deterministic, dependency-free text codec for profiles and global tuner settings. */
public final class ProfileCodec {
    private static final String HEADER = "BT_VOLUME_TUNER\t1";
    private static final double DEFAULT_GUARD_THRESHOLD = 0.25;

    private ProfileCodec() {
    }

    /** Encodes profiles in device-id order so identical data always produces identical text. */
    public static String encode(Map<String, DeviceProfile> profiles, GlobalSettings settings) {
        Objects.requireNonNull(profiles, "profiles");
        Objects.requireNonNull(settings, "settings");
        StringBuilder encoded = new StringBuilder(HEADER).append('\n');
        encoded.append("S\t")
                .append(settings.isEnabled()).append('\t')
                .append(settings.isBluetoothOnlyMode()).append('\t')
                .append(settings.isLowVolumeGuardMode()).append('\t')
                .append(Double.toString(settings.getLowVolumeGuardThreshold())).append('\t')
                .append(Double.toString(settings.getAttenuationDb())).append('\n');

        TreeMap<String, DeviceProfile> ordered = new TreeMap<>();
        for (Map.Entry<String, DeviceProfile> entry : profiles.entrySet()) {
            String id = Objects.requireNonNull(entry.getKey(), "profile device id");
            DeviceProfile profile = Objects.requireNonNull(entry.getValue(), "profile");
            if (!id.equals(profile.getDeviceId())) {
                throw new IllegalArgumentException("profile map key must match profile deviceId");
            }
            ordered.put(id, profile);
        }
        for (DeviceProfile profile : ordered.values()) {
            encoded.append("P\t")
                    .append(escape(profile.getDeviceId())).append('\t')
                    .append(escape(profile.getDisplayName())).append('\t')
                    .append(profile.isEnabled()).append('\t')
                    .append(Double.toString(profile.getAttenuationDb())).append('\t')
                    .append(profile.getLastUsedEpochMs()).append('\n');
        }
        return encoded.toString();
    }

    /**
     * Decodes valid entries and silently skips malformed profile rows. A missing or invalid
     * document header returns default settings and an empty profile map.
     */
    public static DecodedData decode(String encoded) {
        if (encoded == null) {
            return new DecodedData(GlobalSettings.defaults(), Collections.emptyMap());
        }
        String[] lines = encoded.split("\\n", -1);
        if (lines.length == 0 || !HEADER.equals(stripCarriageReturn(lines[0]))) {
            return new DecodedData(GlobalSettings.defaults(), Collections.emptyMap());
        }

        GlobalSettings settings = GlobalSettings.defaults();
        boolean settingsSeen = false;
        TreeMap<String, DeviceProfile> profiles = new TreeMap<>();
        for (int index = 1; index < lines.length; index++) {
            String line = stripCarriageReturn(lines[index]);
            if (line.isEmpty()) continue;
            String[] fields = line.split("\\t", -1);
            if (fields.length == 0) continue;
            if ("S".equals(fields[0])) {
                if (!settingsSeen) {
                    GlobalSettings parsed = parseSettings(fields);
                    if (parsed != null) {
                        settings = parsed;
                        settingsSeen = true;
                    }
                }
            } else if ("P".equals(fields[0])) {
                DeviceProfile profile = parseProfile(fields);
                if (profile != null) profiles.put(profile.getDeviceId(), profile);
            }
        }
        return new DecodedData(settings, profiles);
    }

    private static GlobalSettings parseSettings(String[] fields) {
        if (fields.length != 6) return null;
        try {
            return new GlobalSettings(
                    parseBoolean(fields[1]),
                    parseBoolean(fields[2]),
                    parseBoolean(fields[3]),
                    Double.parseDouble(fields[4]),
                    Double.parseDouble(fields[5]));
        } catch (IllegalArgumentException failure) {
            return null;
        }
    }

    private static DeviceProfile parseProfile(String[] fields) {
        if (fields.length != 6) return null;
        try {
            return new DeviceProfile(
                    unescape(fields[1]),
                    unescape(fields[2]),
                    parseBoolean(fields[3]),
                    Double.parseDouble(fields[4]),
                    Long.parseLong(fields[5]));
        } catch (IllegalArgumentException failure) {
            return null;
        }
    }

    private static boolean parseBoolean(String value) {
        if ("true".equals(value)) return true;
        if ("false".equals(value)) return false;
        throw new IllegalArgumentException("invalid boolean");
    }

    private static String escape(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '\\': escaped.append("\\\\"); break;
                case '\t': escaped.append("\\t"); break;
                case '\n': escaped.append("\\n"); break;
                case '\r': escaped.append("\\r"); break;
                default: escaped.append(character);
            }
        }
        return escaped.toString();
    }

    private static String unescape(String value) {
        StringBuilder unescaped = new StringBuilder(value.length());
        boolean escaped = false;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (!escaped) {
                if (character == '\\') escaped = true;
                else unescaped.append(character);
                continue;
            }
            switch (character) {
                case '\\': unescaped.append('\\'); break;
                case 't': unescaped.append('\t'); break;
                case 'n': unescaped.append('\n'); break;
                case 'r': unescaped.append('\r'); break;
                default: throw new IllegalArgumentException("invalid escape sequence");
            }
            escaped = false;
        }
        if (escaped) throw new IllegalArgumentException("unfinished escape sequence");
        return unescaped.toString();
    }

    private static String stripCarriageReturn(String value) {
        return value.endsWith("\r") ? value.substring(0, value.length() - 1) : value;
    }

    /** Immutable global preferences persisted alongside device profiles. */
    public static final class GlobalSettings {
        private final boolean enabled;
        private final boolean bluetoothOnlyMode;
        private final boolean lowVolumeGuardMode;
        private final double lowVolumeGuardThreshold;
        private final double attenuationDb;

        public GlobalSettings(boolean enabled, boolean bluetoothOnlyMode, boolean lowVolumeGuardMode,
                double lowVolumeGuardThreshold, double attenuationDb) {
            if (!Double.isFinite(lowVolumeGuardThreshold)
                    || lowVolumeGuardThreshold < 0.0 || lowVolumeGuardThreshold > 1.0) {
                throw new IllegalArgumentException("lowVolumeGuardThreshold must be between 0 and 1");
            }
            if (!Double.isFinite(attenuationDb) || attenuationDb > 0.0) {
                throw new IllegalArgumentException("attenuationDb must be finite and <= 0");
            }
            this.enabled = enabled;
            this.bluetoothOnlyMode = bluetoothOnlyMode;
            this.lowVolumeGuardMode = lowVolumeGuardMode;
            this.lowVolumeGuardThreshold = lowVolumeGuardThreshold;
            this.attenuationDb = attenuationDb;
        }

        public static GlobalSettings defaults() {
            return new GlobalSettings(false, false, false, DEFAULT_GUARD_THRESHOLD, 0.0);
        }

        public boolean isEnabled() { return enabled; }
        public boolean isBluetoothOnlyMode() { return bluetoothOnlyMode; }
        public boolean isLowVolumeGuardMode() { return lowVolumeGuardMode; }
        public double getLowVolumeGuardThreshold() { return lowVolumeGuardThreshold; }
        public double getAttenuationDb() { return attenuationDb; }
    }

    /** Immutable decoded settings and device-profile collection. */
    public static final class DecodedData {
        private final GlobalSettings settings;
        private final Map<String, DeviceProfile> profiles;

        private DecodedData(GlobalSettings settings, Map<String, DeviceProfile> profiles) {
            this.settings = settings;
            this.profiles = Collections.unmodifiableMap(new TreeMap<>(profiles));
        }

        public GlobalSettings getSettings() { return settings; }
        public Map<String, DeviceProfile> getProfiles() { return profiles; }
    }
}
