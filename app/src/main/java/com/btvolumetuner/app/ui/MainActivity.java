package com.btvolumetuner.app.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.btvolumetuner.app.R;
import com.btvolumetuner.app.TunerRuntime;
import com.btvolumetuner.app.VolumeTunerApp;
import com.btvolumetuner.app.service.VolumeTunerService;
import com.btvolumetuner.core.AudioMath;
import com.btvolumetuner.core.TunerState;
import com.btvolumetuner.core.VolumePreset;
import com.btvolumetuner.core.VolumeTunerController;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

import java.text.NumberFormat;
import java.util.LinkedHashMap;
import java.util.Map;

public final class MainActivity extends AppCompatActivity {
    private static final String TAG = "VolumeTunerActivity";
    private static final String ASKED_NOTIFICATIONS = "asked_notifications";
    private static final int MUSIC = AudioManager.STREAM_MUSIC;
    private static final float MIN_DB = -40f;
    private static final float STEP_DB = 0.5f;
    // The core presets have stable IDs. Gentle is an additional UI shortcut between Normal and Quiet.
    private static final double GENTLE_DB = -6.0;

    private final Map<Chip, Double> presets = new LinkedHashMap<>();
    private final Map<MaterialButton, Double> nudges = new LinkedHashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final VolumeTunerController.Listener stateListener = ignored -> runOnUiThread(() -> {
        if (controller() != null) render(controller().getState());
    });
    private final ContentObserver volumeObserver = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) {
            if (controller() == null) return;
            if (controller().getState().isLowVolumeGuardMode()) controller().onSystemVolumeChanged();
            else syncMediaVolume();
        }
    };
    private final ActivityResultLauncher<String> notificationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) showMessage(R.string.ui_notifications_off);
            });

    private VolumeTunerApp app;
    private TunerRuntime runtime;
    private AudioManager audio;
    private boolean observingVolume;
    private boolean renderingSwitches;
    private NumberFormat dbNumber;
    private MaterialSwitch masterSwitch, bluetoothOnlySwitch, guardSwitch;
    private Slider attenuationSlider, mediaSlider;
    private TextView appliedDb, effectiveLevel, engineBadge, bypassReason, deviceName, profileStatus;
    private TextView targetDb, mediaValue, guardHint;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // A restored view hierarchy must never replay pre-rotation values into a live session.
        findViewById(R.id.tuner_controls).setSaveFromParentEnabled(false);
        app = (VolumeTunerApp) getApplication();
        audio = getSystemService(AudioManager.class);
        setVolumeControlStream(MUSIC);
        dbNumber = NumberFormat.getNumberInstance(getResources().getConfiguration().getLocales().get(0));
        dbNumber.setGroupingUsed(false);
        dbNumber.setMinimumFractionDigits(1);
        dbNumber.setMaximumFractionDigits(340);

        appliedDb = findViewById(R.id.applied_db);
        effectiveLevel = findViewById(R.id.effective_level);
        engineBadge = findViewById(R.id.engine_badge);
        bypassReason = findViewById(R.id.bypass_reason);
        deviceName = findViewById(R.id.device_name);
        profileStatus = findViewById(R.id.profile_status);
        targetDb = findViewById(R.id.target_db);
        mediaValue = findViewById(R.id.media_volume_value);
        guardHint = findViewById(R.id.guard_hint);
        masterSwitch = findViewById(R.id.master_switch);
        bluetoothOnlySwitch = findViewById(R.id.bluetooth_only_switch);
        guardSwitch = findViewById(R.id.guard_switch);
        attenuationSlider = findViewById(R.id.attenuation_slider);
        mediaSlider = findViewById(R.id.media_volume_slider);

        masterSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (renderingSwitches || controller() == null) return;
            controller().setEnabled(checked);
            if (checked) startListeningSession();
            else stopService(new Intent(this, VolumeTunerService.class));
        });
        bluetoothOnlySwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!renderingSwitches && controller() != null) controller().setBluetoothOnlyMode(checked);
        });
        guardSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!renderingSwitches && controller() != null) controller().setLowVolumeGuardMode(checked);
        });
        attenuationSlider.setLabelFormatter(this::formatDb);
        attenuationSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser && controller() != null) controller().setAttenuationDb(value);
        });
        addNudge(R.id.minus_two, -2.0);
        addNudge(R.id.minus_half, -0.5);
        addNudge(R.id.plus_half, 0.5);
        addNudge(R.id.plus_two, 2.0);
        addPreset(R.id.preset_normal, R.string.volume_preset_normal, VolumePreset.NORMAL.getAttenuationDb());
        addPreset(R.id.preset_gentle, R.string.volume_preset_gentle, GENTLE_DB);
        addPreset(R.id.preset_quiet, R.string.volume_preset_quiet, VolumePreset.QUIET.getAttenuationDb());
        addPreset(R.id.preset_night, R.string.volume_preset_night, VolumePreset.NIGHT.getAttenuationDb());
        addPreset(R.id.preset_whisper, R.string.volume_preset_whisper, VolumePreset.WHISPER.getAttenuationDb());
        findViewById(R.id.reset_button).setOnClickListener(v -> controller().instantReset());
        mediaSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser || controller() == null) return;
            try {
                audio.setStreamVolume(MUSIC, Math.round(value), 0);
            } catch (SecurityException denied) {
                showMessage(R.string.ui_volume_write_denied);
            }
            // Re-read the accepted index, including any limit imposed by the output device.
            controller().onSystemVolumeChanged();
        });
        findViewById(R.id.bluetooth_tips).setOnClickListener(v -> {
            if (getSupportFragmentManager().findFragmentByTag(BluetoothTipsDialog.TAG) == null) {
                new BluetoothTipsDialog().show(getSupportFragmentManager(), BluetoothTipsDialog.TAG);
            }
        });
    }

    @Override protected void onStart() {
        super.onStart();
        runtime = app.acquireRuntime();
        controller().addListener(stateListener); // Immediately delivers the current snapshot.
        try {
            getContentResolver().registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver);
            observingVolume = true;
        } catch (SecurityException denied) {
            Log.w(TAG, "Cannot observe system volume settings", denied);
        }
        if (controller().getState().isEnabled()) {
            if (app.getServiceState() == null) startListeningSession();
            else requestNotificationPermission(); // The tile may have started the session.
        }
    }

    @Override protected void onStop() {
        if (observingVolume) {
            getContentResolver().unregisterContentObserver(volumeObserver);
            observingVolume = false;
        }
        controller().removeListener(stateListener);
        app.releaseRuntime(runtime);
        runtime = null;
        super.onStop();
    }

    private VolumeTunerController controller() {
        return runtime == null ? null : runtime.getController();
    }

    private void startListeningSession() {
        try {
            startForegroundService(new Intent(this, VolumeTunerService.class)
                    .setAction(VolumeTunerService.ACTION_START));
        } catch (IllegalStateException | SecurityException denied) {
            Log.w(TAG, "Cannot start foreground listening session", denied);
            showMessage(R.string.ui_background_unavailable);
            return;
        }
        requestNotificationPermission();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !getPreferences(MODE_PRIVATE).getBoolean(ASKED_NOTIFICATIONS, false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean(ASKED_NOTIFICATIONS, true).apply();
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void addPreset(int id, int name, double db) {
        Chip chip = findViewById(id);
        presets.put(chip, db);
        chip.setText(getString(R.string.ui_preset_label, getString(name), formatDb(db)));
        chip.setOnClickListener(v -> controller().setAttenuationDb(db));
    }

    private void addNudge(int id, double delta) {
        MaterialButton button = findViewById(id);
        nudges.put(button, delta);
        button.setText(getString(R.string.ui_nudge_label, delta));
        button.setOnClickListener(v -> {
            TunerState state = controller().getState();
            double target = state.getTargetAttenuationDb();
            if (delta < 0 && target <= sliderFloor(state)) return;
            double boundedDelta = delta < 0 ? Math.max(delta, sliderFloor(state) - target) : delta;
            controller().nudgeAttenuationDb(boundedDelta);
        });
    }

    private static float sliderFloor(TunerState state) {
        return switch (state.getEngineCapability()) {
            case DYNAMICS_PROCESSING -> MIN_DB;
            case EQUALIZER_FALLBACK -> -15f;
            case UNAVAILABLE -> 0f;
        };
    }

    private void render(TunerState state) {
        renderingSwitches = true;
        masterSwitch.setChecked(state.isEnabled());
        bluetoothOnlySwitch.setChecked(state.isBluetoothOnlyMode());
        guardSwitch.setChecked(state.isLowVolumeGuardMode());
        renderingSwitches = false;

        double applied = state.getAppliedAttenuationDb();
        appliedDb.setText(formatDb(applied));
        effectiveLevel.setText(Double.isFinite(applied)
                ? getString(R.string.ui_effective_level, 100.0 * AudioMath.dbToLinear(applied))
                : getString(R.string.ui_level_unknown));
        int engineName = switch (state.getEngineCapability()) {
            case DYNAMICS_PROCESSING -> R.string.tuner_engine_dynamics;
            case EQUALIZER_FALLBACK -> R.string.tuner_engine_equalizer;
            case UNAVAILABLE -> R.string.tuner_engine_unavailable;
        };
        engineBadge.setText(getString(R.string.ui_engine_badge, getString(engineName)));
        int reason = bypassReason(state);
        bypassReason.setVisibility(reason == 0 ? View.GONE : View.VISIBLE);
        if (reason != 0) bypassReason.setText(reason);
        guardHint.setText(getString(R.string.ui_guard_hint, state.getLowVolumeGuardThreshold() * 100.0));

        String id = state.getConnectedBluetoothDeviceId();
        if (id == null) {
            deviceName.setText(R.string.tuner_no_bluetooth);
            profileStatus.setText(R.string.ui_global_profile);
        } else {
            String name = state.getConnectedBluetoothDisplayName();
            deviceName.setText(name == null || name.isEmpty() ? getString(R.string.ui_bluetooth_device) : name);
            profileStatus.setText(state.getDeviceProfiles().containsKey(id)
                    ? R.string.ui_profile_saved : R.string.ui_global_profile);
        }
        renderFineControls(state);
        syncMediaVolume();
    }

    private int bypassReason(TunerState state) {
        if (!state.isEnabled()) return 0; // The master switch already communicates this state.
        if (state.isBluetoothOnlyMode() && state.getConnectedBluetoothDeviceId() == null) {
            return R.string.ui_waiting_for_bluetooth;
        }
        if (!state.isActiveProfileEnabled()) return R.string.ui_profile_paused;
        if (state.isLowVolumeGuardMode() && !state.isLowVolumeGuardEngaged()) return R.string.ui_guard_bypass;
        return 0;
    }

    private void renderFineControls(TunerState state) {
        double target = state.getTargetAttenuationDb();
        targetDb.setText(getString(R.string.ui_target_value, formatDb(target)));
        float floor = sliderFloor(state);
        boolean available = floor < 0;
        // Material Slider requires a nonempty range even when disabled.
        float trackFloor = available ? floor : MIN_DB;
        attenuationSlider.setValueFrom(trackFloor);
        double bounded = AudioMath.clamp(target, trackFloor, 0.0);
        attenuationSlider.setValue(Math.round(bounded / STEP_DB) * STEP_DB);
        attenuationSlider.setEnabled(available);
        nudges.forEach((button, delta) -> button.setEnabled(available && (delta < 0 ? target > floor : target < 0)));
        presets.forEach((chip, db) -> {
            chip.setEnabled(available && db >= floor);
            chip.setChecked(target == db);
        });
    }

    private void syncMediaVolume() {
        try {
            int min = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? audio.getStreamMinVolume(MUSIC) : 0;
            int max = audio.getStreamMaxVolume(MUSIC);
            int current = audio.getStreamVolume(MUSIC);
            if (min < 0 || max < min || current < 0 || current > max) {
                throw new IllegalStateException("Invalid media volume range");
            }
            boolean adjustable = max > min && !audio.isVolumeFixed();
            mediaSlider.setEnabled(adjustable);
            mediaSlider.setValueFrom(min);
            mediaSlider.setValueTo(max > min ? max : min + 1);
            // Android can report zero for a muted stream with a positive minimum index.
            mediaSlider.setValue(Math.max(min, current));
            mediaValue.setText(getString(adjustable ? R.string.ui_volume_index : R.string.ui_volume_fixed,
                    current, max));
        } catch (RuntimeException unavailable) {
            mediaSlider.setEnabled(false);
            mediaValue.setText(R.string.ui_volume_unavailable);
        }
    }

    private String formatDb(double db) {
        return Double.isFinite(db) ? getString(R.string.ui_db, dbNumber.format(db == 0.0 ? 0.0 : db))
                : getString(R.string.tuner_db_unknown);
    }

    private void showMessage(int message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
