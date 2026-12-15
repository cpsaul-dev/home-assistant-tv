package org.homeruntime.tv;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public final class BatteryAlerts extends JobService {
    private static final String PREFERENCES = "battery_alerts";
    private static final String CHANNEL = "casa_battery";
    private static final int LOW = 20;
    private static final int RECOVERED = 25;
    private static final int PERIODIC = 38102;
    private static final int FOREGROUND = 38103;
    private final java.util.concurrent.ConcurrentMap<JobParameters, Thread> jobs =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return settings(context).getBoolean("enabled", false);
    }

    static boolean notificationsAllowed(Context context) {
        var manager = context.getSystemService(NotificationManager.class);
        return manager != null && manager.areNotificationsEnabled()
                && (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED);
    }

    static boolean enable(Context context) {
        var scheduler = context.getSystemService(JobScheduler.class);
        if (!notificationsAllowed(context) || scheduler == null
                || scheduler.schedule(job(context, PERIODIC).setPersisted(true)
                        .setPeriodic(TimeUnit.HOURS.toMillis(4)).build()) != JobScheduler.RESULT_SUCCESS) return false;
        settings(context).edit().putBoolean("enabled", true).apply();
        foreground(context);
        return true;
    }

    static synchronized void disable(Context context) {
        var preferences = settings(context);
        // Keep the scope while acknowledging no notifications from the old setting.
        var manager = context.getSystemService(NotificationManager.class);
        for (String id : preferences.getStringSet("reported_low", Set.of())) {
            if (manager != null) manager.cancel(id, PERIODIC);
        }
        preferences.edit().clear().apply();
        var scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null) {
            scheduler.cancel(PERIODIC);
            scheduler.cancel(FOREGROUND);
        }
    }

    static void foreground(Context context) {
        if (!enabled(context) || !notificationsAllowed(context)) return;
        var scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null && scheduler.getPendingJob(FOREGROUND) == null) {
            scheduler.schedule(job(context, FOREGROUND).build());
        }
    }

    private static JobInfo.Builder job(Context context, int id) {
        return new JobInfo.Builder(id, new ComponentName(context, BatteryAlerts.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    @Override public boolean onStartJob(JobParameters parameters) {
        if (!enabled(this) || !notificationsAllowed(this)) return false;
        var connection = getSharedPreferences("connection", MODE_PRIVATE);
        if (!connection.contains("url")) return false;
        var scope = HomeConnection.scope(connection);
        var task = new Thread(() -> {
            try {
                var hidden = new HashSet<>(connection.getStringSet("hidden_dashboard_tiles", Set.of()));
                var readings = HomeConnection.open(connection).deviceBatteries(hidden);
                if (jobs.containsKey(parameters) && scope.equals(HomeConnection.scope(connection))) {
                    publish(getApplicationContext(), scope, readings);
                }
            } catch (Exception ignored) {
                // A failed check leaves existing notifications and their acknowledgement intact.
            } finally {
                if (jobs.remove(parameters) != null) jobFinished(parameters, false);
            }
        }, "hogar-battery");
        jobs.put(parameters, task);
        task.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        var task = jobs.remove(parameters);
        if (task != null) task.interrupt();
        return false;
    }

    @SuppressLint("MissingPermission")
    private static synchronized void publish(Context context, String scope, List<HomeAssistant.DeviceBattery> readings) {
        if (!enabled(context) || !notificationsAllowed(context)) return;
        var preferences = settings(context);
        var previous = new HashSet<>(preferences.getStringSet("reported_low", Set.of()));
        var manager = context.getSystemService(NotificationManager.class);
        if (!scope.equals(preferences.getString("scope", ""))) {
            for (String old : previous) manager.cancel(old, PERIODIC);
            previous.clear();
        }
        var channel = new NotificationChannel(CHANNEL, context.getText(R.string.battery_alerts_title),
                NotificationManager.IMPORTANCE_DEFAULT);
        manager.createNotificationChannel(channel);
        if (manager.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) return;
        var seen = new HashSet<String>();
        for (var reading : readings) {
            seen.add(reading.id());
            if (reading.percent() >= RECOVERED && previous.remove(reading.id())) {
                manager.cancel(reading.id(), PERIODIC);
            } else if (reading.percent() <= LOW && previous.add(reading.id())) {
                var open = PendingIntent.getActivity(context, PERIODIC, new Intent(context, HomeActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                manager.notify(reading.id(), PERIODIC, new Notification.Builder(context, CHANNEL)
                        .setSmallIcon(R.drawable.ic_robot_battery)
                        .setContentTitle(context.getText(R.string.battery_alerts_low))
                        .setContentText(context.getString(R.string.battery_alerts_level, reading.label(), reading.percent()))
                        .setVisibility(Notification.VISIBILITY_PRIVATE)
                        .setAutoCancel(true)
                        .setContentIntent(open)
                        .build());
            }
        }
        for (String old : previous) {
            if (!seen.contains(old)) manager.cancel(old, PERIODIC);
        }
        preferences.edit().putString("scope", scope).putStringSet("reported_low", previous).apply();
    }
}
