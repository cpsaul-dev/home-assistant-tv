package org.homeruntime.tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

/** Keeps the hardware step detector available in Casa while the screen is locked. */
public final class DoorStepService extends Service implements SensorEventListener {
    private static final String CHANNEL = "casa_door_steps";
    private static final int NOTICE = 46;
    private static final long STILL_MS = 3_000;
    private static boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable still = () -> DoorArrival.motion(this, SystemClock.elapsedRealtime(), false);
    private SensorManager manager;

    static boolean supported(Context context) {
        var sensors = context.getSystemService(SensorManager.class);
        return sensors != null && sensors.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR, true) != null;
    }

    static boolean enabled(Context context) {
        return context.getSharedPreferences("door_steps", MODE_PRIVATE).getBoolean("enabled", false);
    }

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("door_steps", MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply();
        if (!enabled) {
            stop(context);
            DoorArrival.stopPulse(context);
        }
        DoorArrival.resume(context);
    }

    static boolean start(Context context) {
        if (!enabled(context) || !canRun(context) || !supported(context)) return false;
        if (running) return true;
        try {
            context.startForegroundService(new Intent(context, DoorStepService.class));
            return true;
        } catch (IllegalStateException | SecurityException unavailable) {
            return false;
        }
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, DoorStepService.class));
    }

    static Intent notificationSettings(Context context) {
        return new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.getPackageName())
                .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL);
    }

    static boolean running() {
        return running;
    }

    private static boolean canRun(Context context) {
        return DoorArrival.inside(context) && DoorMotion.allowed(context) && DoorProximity.binding(context) != null;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (running) return START_STICKY;
        try {
            if (Build.VERSION.SDK_INT < 31) {
                stopSelf();
                return START_NOT_STICKY;
            }
            startForeground(NOTICE, indicator(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            if (enabled(this) && canRun(this)) {
                manager = getSystemService(SensorManager.class);
                var sensor = manager == null ? null : manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR, true);
                if (sensor != null && manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL, handler)) {
                    running = true;
                    DoorMotion.unregister(this);
                    return START_STICKY;
                }
                DoorMotion.register(this);
            }
        } catch (IllegalStateException | SecurityException unavailable) {
            if (canRun(this)) DoorMotion.register(this);
        }
        stopSelf();
        return START_NOT_STICKY;
    }

    private Notification indicator() {
        var notifications = getSystemService(NotificationManager.class);
        var channel = new NotificationChannel(CHANNEL, getText(R.string.door_steps_title), NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        notifications.createNotificationChannel(channel);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_home_lock)
                .setContentTitle(getText(R.string.door_steps_indicator))
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setOngoing(true)
                .build();
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!running || !canRun(this)) {
            stopSelf();
            return;
        }
        DoorArrival.motion(this, event.timestamp / 1_000_000L, true);
        handler.removeCallbacks(still);
        handler.postDelayed(still, STILL_MS);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override public void onDestroy() {
        running = false;
        if (manager != null) manager.unregisterListener(this);
        handler.removeCallbacksAndMessages(null);
        DoorArrival.stopPulse(this);
        super.onDestroy();
    }
}
