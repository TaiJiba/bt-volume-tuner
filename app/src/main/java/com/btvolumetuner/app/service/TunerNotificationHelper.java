package com.btvolumetuner.app.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;

import com.btvolumetuner.app.R;
import com.btvolumetuner.core.TunerState;

/** Builds the ongoing notification without assuming POST_NOTIFICATIONS was granted. */
final class TunerNotificationHelper {
    static final int NOTIFICATION_ID = 1;
    private static final String CHANNEL_ID = "attenuation_controls";
    private static final int INTENT_FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;

    private final Context context;
    private final NotificationManager manager;

    TunerNotificationHelper(Context context) {
        this.context = context;
        manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.tuner_channel_name), NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(context.getString(R.string.tuner_channel_description));
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.enableLights(false);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    Notification startingNotification() {
        return builder().setContentTitle(context.getString(R.string.app_name))
                .setContentText(context.getString(R.string.tuner_starting)).build();
    }

    void update(TunerState state, boolean moreControls) {
        manager.notify(NOTIFICATION_ID, build(state, moreControls));
    }

    private Notification.Builder builder() {
        Notification.Builder builder = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_volume)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder;
    }

    private Notification build(TunerState state, boolean moreControls) {
        String device = state.getConnectedBluetoothDisplayName();
        if (device == null || device.isEmpty()) device = context.getString(R.string.tuner_no_bluetooth);
        int engine = switch (state.getEngineCapability()) {
            case DYNAMICS_PROCESSING -> R.string.tuner_engine_dynamics;
            case EQUALIZER_FALLBACK -> R.string.tuner_engine_equalizer;
            case UNAVAILABLE -> R.string.tuner_engine_unavailable;
        };
        String route = context.getString(R.string.tuner_notification_route, device, context.getString(engine));
        Notification.Builder builder = builder()
                .setContentTitle(context.getString(R.string.tuner_notification_title,
                        formatDb(context, state.getAppliedAttenuationDb()),
                        context.getString(state.isEnabled() ? R.string.tuner_enabled : R.string.tuner_paused)))
                .setContentText(route)
                .setStyle(new Notification.BigTextStyle().bigText(context.getString(
                        R.string.tuner_notification_target, route, formatDb(context, state.getTargetAttenuationDb()))));

        // Standard notifications display at most three actions. Use a second row of
        // commands on demand, rather than registering actions SystemUI would truncate.
        if (!moreControls) {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
            if (launch != null) builder.setContentIntent(PendingIntent.getActivity(context, 0, launch, INTENT_FLAGS));
            addAction(builder, R.string.tuner_action_quieter, VolumeTunerService.ACTION_QUIETER);
            addAction(builder, R.string.tuner_action_louder, VolumeTunerService.ACTION_LOUDER);
            addAction(builder, R.string.tuner_action_more, VolumeTunerService.ACTION_SHOW_MORE);
        } else {
            builder.setSubText(context.getString(R.string.tuner_back_hint))
                    .setContentIntent(command(VolumeTunerService.ACTION_SHOW_VOLUME));
            addAction(builder, state.isEnabled() ? R.string.tuner_action_pause : R.string.tuner_action_enable,
                    VolumeTunerService.ACTION_TOGGLE);
            addAction(builder, R.string.tuner_action_reset, VolumeTunerService.ACTION_RESET);
            addAction(builder, R.string.tuner_action_stop, VolumeTunerService.ACTION_STOP);
        }
        return builder.build();
    }

    static String formatDb(Context context, double db) {
        return Double.isFinite(db) ? context.getString(R.string.tuner_db, db)
                : context.getString(R.string.tuner_db_unknown);
    }

    private void addAction(Notification.Builder builder, int label, String action) {
        builder.addAction(action(label, command(action)));
    }

    private Notification.Action action(int label, PendingIntent intent) {
        return new Notification.Action.Builder((Icon) null, context.getString(label), intent).build();
    }

    private PendingIntent command(String action) {
        // Explicit component and distinct action are part of the PendingIntent identity.
        return PendingIntent.getForegroundService(context, 0,
                new Intent(context, VolumeTunerService.class).setAction(action), INTENT_FLAGS);
    }
}
