package com.btvolumetuner.app.service;

import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.widget.Toast;

import com.btvolumetuner.app.R;
import com.btvolumetuner.app.VolumeTunerApp;
import com.btvolumetuner.core.TunerState;

/** Passive tile: opening the shade observes state but never probes hardware or starts a service. */
public final class VolumeTunerTileService extends TileService {
    private final VolumeTunerApp.SessionListener listener = this::render;

    @Override public void onStartListening() {
        super.onStartListening();
        app().addSessionListener(listener);
    }

    @Override public void onStopListening() {
        app().removeSessionListener(listener);
        super.onStopListening();
    }

    @Override public void onDestroy() {
        app().removeSessionListener(listener);
        super.onDestroy();
    }

    @Override public void onClick() {
        super.onClick();
        try {
            startForegroundService(new Intent(this, VolumeTunerService.class)
                    .setAction(VolumeTunerService.ACTION_TILE_CLICK));
        } catch (IllegalStateException | SecurityException denied) {
            Log.w("VolumeTunerTile", "Foreground session start was denied", denied);
            Toast.makeText(this, R.string.tuner_start_failed, Toast.LENGTH_SHORT).show();
            render(app().getServiceState());
        }
    }

    private void render(TunerState state) {
        Tile tile = getQsTile();
        if (tile == null) return;
        // The toggle controls the master switch, not the guard. An enabled but bypassed
        // session is correctly shown as enabled with 0 dB, not as switched off.
        boolean enabled = state != null && state.isEnabled();
        String label = getString(R.string.tuner_tile_label);
        String db = TunerNotificationHelper.formatDb(this, state == null ? 0.0 : state.getAppliedAttenuationDb());
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(label);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.setSubtitle(db);
        tile.setContentDescription(getString(R.string.tuner_tile_description, label,
                getString(enabled ? R.string.tuner_enabled : R.string.tuner_paused), db));
        tile.updateTile();
    }

    private VolumeTunerApp app() { return (VolumeTunerApp) getApplication(); }
}
