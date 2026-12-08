package com.btvolumetuner.app.ui;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.fragment.app.DialogFragment;

import com.btvolumetuner.app.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class BluetoothTipsDialog extends DialogFragment {
    static final String TAG = "BluetoothTips";

    @Override public Dialog onCreateDialog(Bundle savedInstanceState) {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext());
        View content = LayoutInflater.from(builder.getContext()).inflate(R.layout.dialog_bluetooth_tips, null);
        content.findViewById(R.id.developer_settings).setOnClickListener(v -> openSettings(
                new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), new Intent(Settings.ACTION_SETTINGS)));
        content.findViewById(R.id.battery_settings).setOnClickListener(v -> openSettings(
                new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", requireContext().getPackageName(), null)),
                new Intent(Settings.ACTION_SETTINGS)));
        return builder.setTitle(R.string.tips_title)
                .setView(content)
                .setPositiveButton(R.string.tips_close, null)
                .create();
    }

    private void openSettings(Intent... destinations) {
        for (Intent destination : destinations) {
            try {
                startActivity(destination);
                return;
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                // Some manufacturers remove or restrict specific Settings screens.
            }
        }
        Toast.makeText(requireContext(), R.string.tips_settings_unavailable, Toast.LENGTH_LONG).show();
    }
}
