package com.btvolumetuner.app.service;

import android.app.Notification;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import com.btvolumetuner.app.TunerRuntime;
import com.btvolumetuner.app.VolumeTunerApp;
import com.btvolumetuner.core.TunerState;
import com.btvolumetuner.core.VolumeTunerController;

/** Owns a listening session; all notification and tile commands go through the controller. */
public final class VolumeTunerService extends Service {
    private static final String TAG = "VolumeTunerService";
    private static final long RENDER_INTERVAL_MS = 250L;
    private static final String PREFIX = "com.btvolumetuner.app.action.";
    public static final String ACTION_START = PREFIX + "START";   // Preserve the UI's master switch.
    static final String ACTION_TILE_CLICK = PREFIX + "TILE_CLICK";
    public static final String ACTION_TOGGLE = PREFIX + "TOGGLE";
    public static final String ACTION_QUIETER = PREFIX + "QUIETER";
    public static final String ACTION_LOUDER = PREFIX + "LOUDER";
    public static final String ACTION_RESET = PREFIX + "RESET";
    public static final String ACTION_STOP = PREFIX + "STOP";
    static final String ACTION_SHOW_MORE = PREFIX + "SHOW_MORE";
    static final String ACTION_SHOW_VOLUME = PREFIX + "SHOW_VOLUME";

    // Not a public SDK broadcast. Use it for immediate hardware-key feedback where
    // available; the Settings observer also covers persisted per-output volume indices.
    private static final String VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
    private static final String VOLUME_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE";
    private final Handler main = new Handler(Looper.getMainLooper());
    private TunerRuntime runtime;
    private TunerNotificationHelper notifications;
    private AudioManager audioManager;
    private int lastMusicIndex = -1;
    private boolean observingSettings;
    private boolean receivingVolume;
    private boolean moreControls;
    private long lastRenderMs;
    private boolean renderQueued;

    private final ContentObserver settingsObserver = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) { checkMusicVolume(); }
    };
    private final BroadcastReceiver volumeReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (VOLUME_CHANGED.equals(intent.getAction()) &&
                    intent.getIntExtra(VOLUME_STREAM, AudioManager.STREAM_MUSIC) == AudioManager.STREAM_MUSIC) {
                checkMusicVolume();
            }
        }
    };
    private final VolumeTunerController.Listener stateListener = ignored -> {
        if (Looper.myLooper() == main.getLooper()) scheduleRender();
        else main.post(this::scheduleRender);
    };
    private final Runnable render = this::renderLatest;

    @Override public void onCreate() {
        super.onCreate();
        notifications = new TunerNotificationHelper(this);
        audioManager = getSystemService(AudioManager.class);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        // A sticky restart has a null intent. Restore saved settings, never replay a nudge or toggle.
        String action = intent == null || intent.getAction() == null ? ACTION_START : intent.getAction();
        boolean newSession = runtime == null;
        if (newSession) {
            try {
                // Meet the FGS deadline immediately; runtime initialization is non-blocking.
                Notification initial = notifications.startingNotification();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(TunerNotificationHelper.NOTIFICATION_ID, initial,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                } else {
                    startForeground(TunerNotificationHelper.NOTIFICATION_ID, initial);
                }
                // Acquiring the shared runtime also starts its BluetoothAudioRouteMonitor.
                runtime = app().acquireRuntime();
                startVolumeWatch();
                runtime.getController().addListener(stateListener);
            } catch (RuntimeException failure) {
                Log.e(TAG, "Cannot start the listening session", failure);
                stopSelfResult(startId);
                endSession();
                return START_NOT_STICKY;
            }
        }
        try {
            VolumeTunerController controller = runtime.getController();
            switch (action) {
                // Decide on the service queue, not from the tile's last (possibly stale) render.
                case ACTION_TILE_CLICK -> controller.setEnabled(newSession || !controller.getState().isEnabled());
                case ACTION_TOGGLE -> controller.setEnabled(!controller.getState().isEnabled());
                case ACTION_QUIETER -> controller.nudgeAttenuationDb(-3.0);
                case ACTION_LOUDER -> controller.nudgeAttenuationDb(3.0);
                case ACTION_RESET -> controller.instantReset();
                case ACTION_STOP -> {
                    controller.setEnabled(false); // Retain the target for the next listening session.
                    if (stopSelfResult(startId)) endSession();
                    return START_NOT_STICKY;
                }
                case ACTION_SHOW_MORE -> moreControls = true;
                case ACTION_START, ACTION_SHOW_VOLUME -> moreControls = false;
                default -> Log.w(TAG, "Ignoring unknown service action");
            }
            if (ACTION_TOGGLE.equals(action) || ACTION_RESET.equals(action) || ACTION_TILE_CLICK.equals(action)) {
                moreControls = false;
            }
            scheduleRender();
        } catch (RuntimeException failure) {
            Log.e(TAG, "Cannot handle service command: " + action, failure);
            if (runtime == null) {
                stopSelfResult(startId);
                endSession();
                return START_NOT_STICKY;
            }
            scheduleRender();
        }
        return START_STICKY;
    }

    private void startVolumeWatch() {
        try {
            getContentResolver().registerContentObserver(Settings.System.CONTENT_URI, true, settingsObserver);
            observingSettings = true;
        } catch (SecurityException failure) {
            Log.w(TAG, "System volume settings are not observable", failure);
        }
        IntentFilter filter = new IntentFilter(VOLUME_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(volumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(volumeReceiver, filter);
        }
        receivingVolume = true;
        checkMusicVolume();
    }

    private void checkMusicVolume() {
        if (runtime == null) return;
        int index;
        try {
            index = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        } catch (RuntimeException failure) {
            Log.w(TAG, "Unable to sample music volume", failure);
            lastMusicIndex = -1;
            runtime.onSystemVolumeChanged(); // Let the controller fail its guard safely.
            return;
        }
        if (index != lastMusicIndex) {
            lastMusicIndex = index;
            runtime.onSystemVolumeChanged();
        }
    }

    private void scheduleRender() {
        if (runtime != null && !renderQueued) {
            // Coalesce a burst of slider or device events without postponing the final value.
            renderQueued = true;
            main.postAtTime(render, Math.max(SystemClock.uptimeMillis(), lastRenderMs + RENDER_INTERVAL_MS));
        }
    }

    private void renderLatest() {
        renderQueued = false;
        if (runtime == null) return;
        lastRenderMs = SystemClock.uptimeMillis();
        TunerState state = runtime.getController().getState();
        app().publishServiceState(state);
        notifications.update(state, moreControls);
    }

    private VolumeTunerApp app() { return (VolumeTunerApp) getApplication(); }

    private void endSession() {
        main.removeCallbacksAndMessages(null);
        renderQueued = false;
        if (receivingVolume) {
            unregisterReceiver(volumeReceiver);
            receivingVolume = false;
        }
        if (observingSettings) {
            getContentResolver().unregisterContentObserver(settingsObserver);
            observingSettings = false;
        }
        if (runtime != null) {
            runtime.getController().removeListener(stateListener);
            app().releaseRuntime(runtime);
            runtime = null;
        }
        lastMusicIndex = -1;
        moreControls = false;
        app().publishServiceState(null);
        stopForeground(STOP_FOREGROUND_REMOVE);
    }

    @Override public void onDestroy() {
        endSession();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
