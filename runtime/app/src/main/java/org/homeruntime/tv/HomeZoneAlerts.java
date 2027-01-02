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
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.PersistableBundle;
import android.os.SystemClock;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public final class HomeZoneAlerts extends JobService {
    private static final String ZONE = "org.homeruntime.tv.AUTOMATION_HOME_ZONE";
    private static final String APPROVE = "org.homeruntime.tv.APPROVE_LIGHTS_NOTICE";
    private static final String DECLINE = "org.homeruntime.tv.DECLINE_LIGHTS_NOTICE";
    private static final String CHANNEL = "casa_zone_automation";
    private static final int DEPARTURE = 38104;
    private static final int APPROVAL = 38105;
    private static final int ARRIVAL = 38106;
    private static final long REPORT_LIMIT = TimeUnit.MINUTES.toMillis(2);
    private static final long NOTICE_LIMIT = TimeUnit.MINUTES.toMillis(60);
    private final ConcurrentHashMap<JobParameters, Thread> jobs = new ConcurrentHashMap<>();
    private static boolean registered;

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("home_zone_alerts", MODE_PRIVATE);
    }

    private static SharedPreferences connection(Context context) {
        return context.getSharedPreferences("connection", MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return settings(context).getBoolean("enabled", false);
    }

    static boolean permitted(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                && context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == PackageManager.PERMISSION_GRANTED && BatteryAlerts.notificationsAllowed(context);
    }

    static boolean enable(Context context, String scope, HomeAssistant.HomeZone zone) {
        if (!permitted(context) || !scope.equals(HomeConnection.scope(connection(context)))
                || !Double.isFinite(zone.latitude()) || Math.abs(zone.latitude()) > 90
                || !Double.isFinite(zone.longitude()) || Math.abs(zone.longitude()) > 180
                || !Double.isFinite(zone.radius()) || zone.radius() <= 0 || zone.radius() > Float.MAX_VALUE) return false;
        disable(context);
        settings(context).edit().putBoolean("enabled", true).putString("scope", scope)
                .putLong("latitude", Double.doubleToRawLongBits(zone.latitude()))
                .putLong("longitude", Double.doubleToRawLongBits(zone.longitude()))
                .putFloat("radius", (float) zone.radius()).apply();
        if (register(context)) return true;
        disable(context);
        return false;
    }

    @SuppressLint("MissingPermission")
    static boolean register(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !enabled(context)) return false;
        var preferences = settings(context);
        if (!preferences.getString("scope", "").equals(HomeConnection.scope(connection(context)))) {
            disable(context);
            return false;
        }
        var manager = context.getSystemService(LocationManager.class);
        if (!permitted(context) || manager == null || !manager.isLocationEnabled()) return false;
        if (registered) return true;
        try {
            manager.addProximityAlert(Double.longBitsToDouble(preferences.getLong("latitude", 0)),
                    Double.longBitsToDouble(preferences.getLong("longitude", 0)),
                    preferences.getFloat("radius", 0), -1, zoneIntent(context, PendingIntent.FLAG_UPDATE_CURRENT));
            registered = true;
        } catch (IllegalArgumentException | IllegalStateException | SecurityException unavailable) {
            registered = false;
        }
        return registered;
    }

    static void disable(Context context) {
        registered = false;
        clearNotice(context);
        settings(context).edit().clear().apply();
        var pending = zoneIntent(context, PendingIntent.FLAG_NO_CREATE);
        if (pending == null) return;
        var manager = context.getSystemService(LocationManager.class);
        try {
            if (manager != null) manager.removeProximityAlert(pending);
        } catch (SecurityException unavailable) {
            // The token is also cancelled if the permission was revoked.
        }
        pending.cancel();
    }

    private static PendingIntent zoneIntent(Context context, int flags) {
        return PendingIntent.getBroadcast(context, DEPARTURE,
                new Intent(context, Signals.class).setAction(ZONE), flags | PendingIntent.FLAG_MUTABLE);
    }

    private static void clearNotice(Context context) {
        settings(context).edit().remove("request").remove("expires").apply();
        var notifications = context.getSystemService(NotificationManager.class);
        if (notifications != null) notifications.cancel(DEPARTURE);
        var scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null) {
            scheduler.cancel(DEPARTURE);
            scheduler.cancel(APPROVAL);
            scheduler.cancel(ARRIVAL);
        }
    }

    private static void transition(Context context, boolean entering) {
        var preferences = settings(context);
        if (!register(context)) return;
        if (!preferences.contains("inside")) {
            preferences.edit().putBoolean("inside", entering).apply();
            return;
        }
        if (preferences.getBoolean("inside", false) == entering) return;
        preferences.edit().putBoolean("inside", entering).apply();
        clearNotice(context);
        var id = UUID.randomUUID().toString().replace("-", "");
        preferences.edit().remove("question").putString("request", id)
                .putLong("expires", SystemClock.elapsedRealtime() + REPORT_LIMIT).apply();
        schedule(context, entering ? ARRIVAL : DEPARTURE, id);
    }

    private static boolean current(Context context, String id, boolean entering) {
        var preferences = settings(context);
        long remaining = preferences.getLong("expires", 0) - SystemClock.elapsedRealtime();
        return enabled(context) && permitted(context) && !id.isEmpty()
                && id.equals(preferences.getString("request", ""))
                && preferences.getBoolean("inside", false) == entering && remaining > 0 && remaining <= NOTICE_LIMIT
                && preferences.getString("scope", "").equals(HomeConnection.scope(connection(context)));
    }

    private static void schedule(Context context, int job, String id) {
        var scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        var extras = new PersistableBundle();
        extras.putString("request", id);
        var request = new JobInfo.Builder(job, new ComponentName(context, HomeZoneAlerts.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setExtras(extras);
        if (Build.VERSION.SDK_INT >= 31) {
            if (scheduler.schedule(request.setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS) return;
            request.setExpedited(false);
        }
        scheduler.schedule(request.build());
    }

    public static final class Signals extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (!enabled(context)) return;
            var action = intent.getAction();
            if (ZONE.equals(action)) {
                if (intent.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) {
                    transition(context, intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false));
                }
            } else if (APPROVE.equals(action) || DECLINE.equals(action)) {
                var id = intent.getStringExtra("request");
                var prefs = settings(context);
                if (id == null || !current(context, id, false)) return;
                var reply = LightsReply.resolve(id, prefs.getString("question", ""), APPROVE.equals(action));
                if (reply != LightsReply.STALE) {
                    var answer = prefs.edit().remove("question");
                    if (reply == LightsReply.KEEP) answer.remove("request").remove("expires");
                    answer.apply();
                    var notifications = context.getSystemService(NotificationManager.class);
                    if (notifications != null) notifications.cancel(DEPARTURE);
                    if (reply == LightsReply.OFF) schedule(context, APPROVAL, id);
                }
            } else {
                registered = false;
                clearNotice(context);
                settings(context).edit().remove("inside").apply();
                register(context);
            }
        }
    }

    @Override public boolean onStartJob(JobParameters parameters) {
        var id = parameters.getExtras().getString("request", "");
        boolean entering = parameters.getJobId() == ARRIVAL;
        if (!current(this, id, entering)) return false;
        var task = new Thread(() -> {
            try {
                var assistant = HomeConnection.open(connection(this));
                if (!current(this, id, entering) || Thread.currentThread().isInterrupted()) return;
                if (entering || parameters.getJobId() == APPROVAL) {
                    if (entering) assistant.enterHomeZone(id);
                    else assistant.confirmZoneNotice(id);
                    if (current(this, id, entering)) settings(this).edit().remove("request").remove("expires").apply();
                } else {
                    var left = assistant.leaveHomeZone(id);
                    if (!left.empty() && jobs.containsKey(parameters)) {
                        new android.os.Handler(getMainLooper()).post(() -> {
                            if (current(this, id, false)) notifyLeft(id, left);
                        });
                    }
                }
            } catch (Exception unavailable) {
                Diagnostics.record(this, "automation_event_unconfirmed");
            } finally {
                if (jobs.remove(parameters) != null) jobFinished(parameters, false);
            }
        }, "hogar-home-zone");
        jobs.put(parameters, task);
        task.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        var task = jobs.remove(parameters);
        if (task != null) task.interrupt();
        return false;
    }

    private void notifyLeft(String id, LeavingHome.Notice left) {
        var manager = getSystemService(NotificationManager.class);
        if (manager == null || !permitted(this)) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                getText(R.string.zone_alert_settings), NotificationManager.IMPORTANCE_DEFAULT));
        var open = PendingIntent.getActivity(this, DEPARTURE, new Intent(this, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        var notice = new Notification.Builder(this, CHANNEL)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open);
        if (left.on() == 0) {
            // Nothing to turn off: the door is only reported, until the phone comes back home.
            settings(this).edit().remove("question").apply();
            manager.notify(DEPARTURE, notice.setSmallIcon(R.drawable.ic_home_lock_open).setAutoCancel(true)
                    .setContentTitle(getResources().getQuantityString(R.plurals.leaving_doors, left.doors(), left.doors()))
                    .setContentText(getText(R.string.leaving_door_detail)).build());
            return;
        }
        // Home Assistant stops waiting for the answer a minute after the question disappears.
        long limit = TimeUnit.MINUTES.toMillis(left.minutes() - 1);
        settings(this).edit().putString("question", id).putLong("expires", SystemClock.elapsedRealtime() + limit).apply();
        var intent = new Intent(this, Signals.class).setAction(APPROVE).putExtra("request", id);
        var confirm = PendingIntent.getBroadcast(this, APPROVAL, intent,
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
        var decline = PendingIntent.getBroadcast(this, DEPARTURE,
                new Intent(this, Signals.class).setAction(DECLINE).putExtra("request", id),
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
        var yes = new Notification.Action.Builder((android.graphics.drawable.Icon) null,
                getText(R.string.leaving_turn_off), confirm);
        if (Build.VERSION.SDK_INT >= 31) yes.setAuthenticationRequired(true);
        var no = new Notification.Action.Builder((android.graphics.drawable.Icon) null,
                getText(R.string.leaving_keep), decline).build();
        manager.notify(DEPARTURE, notice.setSmallIcon(R.drawable.ic_home_bulb)
                .setContentTitle(getText(R.string.leaving_notice_title))
                .setContentText(summary(getResources(), left))
                .setDeleteIntent(decline).setTimeoutAfter(limit)
                .addAction(yes.build()).addAction(no).build());
    }

    /** «2 luces y 1 enchufe · Puerta sin cerrar» */
    static String summary(android.content.res.Resources text, LeavingHome.Notice left) {
        String lights = text.getQuantityString(R.plurals.leaving_lights, left.lights(), left.lights());
        String outlets = text.getQuantityString(R.plurals.leaving_outlets, left.outlets(), left.outlets());
        String on = left.lights() == 0 ? outlets : left.outlets() == 0 ? lights
                : text.getString(R.string.leaving_both, lights, outlets);
        return left.doors() == 0 ? on
                : on + " · " + text.getQuantityString(R.plurals.leaving_doors, left.doors(), left.doors());
    }
}
