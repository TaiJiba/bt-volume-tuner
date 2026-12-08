package com.btvolumetuner.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.btvolumetuner.core.ProfileStore;

import java.util.Objects;

/** Persists the controller's complete ProfileCodec payload as one private preference value. */
public final class SharedPrefsProfileStore implements ProfileStore {
    private static final String PREFERENCES_NAME = "bt_volume_tuner_profiles";
    private static final String PAYLOAD_KEY = "profiles_and_settings_v1";

    private final SharedPreferences preferences;

    public SharedPrefsProfileStore(Context context) {
        preferences = Objects.requireNonNull(context, "context")
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }

    @Override
    public String load() {
        return preferences.getString(PAYLOAD_KEY, null);
    }

    @Override
    public void save(String encodedProfilesAndSettings) {
        Objects.requireNonNull(encodedProfilesAndSettings, "encodedProfilesAndSettings");
        preferences.edit().putString(PAYLOAD_KEY, encodedProfilesAndSettings).apply();
    }
}
