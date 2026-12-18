package org.homeruntime.tv;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Schedules brief BLE scans when Android detects walking inside Home Assistant's home zone. */
final class DoorArrival {
    static final String LOG = "HogarDoor";
    static final String ZONE = "org.homeruntime.tv.DOOR_HOME_ZONE";
    static final String EXPIRE = "org.homeruntime.tv.DOOR_SCAN_EXPIRE";
    private static final String OLD_PULSE = "org.homeruntime.tv.DOOR_SCAN_PULSE";
    private static final float MIN_RADIUS_METRES = 150;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean registered;
    private static android.os.CancellationSignal initialFix;
    private static long lastAttempt = -1;

    private DoorArrival() { }

    static boolean hasZone(Context context) {
        return preferences(context).contains("radius");
    }

    static boolean ready() {
        return registered;
    }

    static boolean setZone(Context context, HomeAssistant.HomeZone zone) {
        if (!Double.isFinite(zone.latitude()) || Math.abs(zone.latitude()) > 90
                || !Double.isFinite(zone.longitude()) || Math.abs(zone.longitude()) > 180
                || !Double.isFinite(zone.radius()) || zone.radius() <= 0 || zone.radius() > Float.MAX_VALUE) return false;
        preferences(context).edit()
                .putLong("latitude", Double.doubleToRawLongBits(zone.latitude()))
                .putLong("longitude", Double.doubleToRawLongBits(zone.longitude()))
                .putFloat("radius", Math.max(MIN_RADIUS_METRES, (float) zone.radius()))
                .apply();
        return ensureRegistered(context);
    }

    @SuppressLint("MissingPermission")
    static boolean ensureRegistered(Context context) {
        if (Build.VERSION.SDK_INT < 31 || !hasZone(context) || !DoorProximity.backgroundPermission(context)) {
            return false;
        }
        var manager = context.getSystemService(LocationManager.class);
        if (manager == null || !manager.isLocationEnabled()) {
            registered = false;
            return false;
        }
        if (registered) return true;
        var settings = preferences(context);
        try {
            manager.addProximityAlert(Double.longBitsToDouble(settings.getLong("latitude", 0)),
                    Double.longBitsToDouble(settings.getLong("longitude", 0)), settings.getFloat("radius", MIN_RADIUS_METRES),
                    -1, signal(context, ZONE, PendingIntent.FLAG_UPDATE_CURRENT));
            registered = true;
        } catch (IllegalArgumentException | IllegalStateException | SecurityException unavailable) {
            registered = false;
        }
        return registered;
    }

    // A replacement APK resets the geofence. Android may not send ENTER
    // until the user actually leaves and returns. Never replay a zone event.
    @SuppressLint("MissingPermission")
    static void resolveUnknownZone(HomeActivity activity) {
        if (Build.VERSION.SDK_INT < 31 || !registered || initialFix != null
                || !DoorProximity.backgroundPermission(activity)) return;
        var app = activity.getApplicationContext();
        var prefs = preferences(app);
        if (prefs.contains("inside") || !hasZone(app)) return;
        long now = SystemClock.elapsedRealtime();
        if (lastAttempt >= 0 && now - lastAttempt < 60_000) return;
        var manager = app.getSystemService(LocationManager.class);
        var binding = DoorProximity.binding(app);
        if (manager == null || binding == null) return;
        var cancel = new android.os.CancellationSignal();
        try {
            if (!manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return;
            initialFix = cancel;
            lastAttempt = now;
            var handler = new Handler(Looper.getMainLooper());
            Runnable timeout = () -> {
                if (initialFix == cancel) {
                    initialFix = null;
                    cancel.cancel();
                }
            };
            handler.postDelayed(timeout, 8_000);
            manager.getCurrentLocation(LocationManager.NETWORK_PROVIDER, cancel, app.getMainExecutor(), point -> {
                handler.removeCallbacks(timeout);
                if (initialFix != cancel) return;
                initialFix = null;
                if (point == null || point.isMock() || !point.hasAccuracy() || !registered
                        || prefs.contains("inside") || !hasZone(app)
                        || !binding.equals(DoorProximity.binding(app))) return;
                var distance = new float[1];
                android.location.Location.distanceBetween(point.getLatitude(), point.getLongitude(),
                        Double.longBitsToDouble(prefs.getLong("latitude", 0)),
                        Double.longBitsToDouble(prefs.getLong("longitude", 0)), distance);
                long age = SystemClock.elapsedRealtime() - point.getElapsedRealtimeNanos() / 1_000_000L;
                if (DoorWalkWindow.insideZone(age, distance[0], point.getAccuracy(), prefs.getFloat("radius", 0))) {
                    transition(app, true);
                }
            });
        } catch (IllegalArgumentException | SecurityException unavailable) {
            initialFix = null;
            cancel.cancel();
        }
    }

    static boolean inside(Context context) {
        if (DoorRules.paused(context)) return false;
        var manager = context.getSystemService(LocationManager.class);
        return preferences(context).getBoolean("inside", false) && DoorProximity.backgroundPermission(context)
                && manager != null && manager.isLocationEnabled();
    }

    static long pulseStarted(Context context) {
        return preferences(context).getLong("started", 0);
    }

    static boolean active(Context context) {
        long started = pulseStarted(context);
        long now = SystemClock.elapsedRealtime();
        return inside(context) && DoorMotion.allowed(context) && (DoorWalkWindow.scanning(started, now)
                || (started > 0 && started <= now && now < preferences(context).getLong("extended_until", 0)));
    }

    static void transition(Context context, boolean entering) {
        if (!hasZone(context) || !DoorProximity.backgroundPermission(context)) return;
        preferences(context).edit().putBoolean("inside", entering).apply();
        resume(context);
    }

    static void resume(Context context) {
        if (inside(context) && DoorMotion.allowed(context)) {
            if (!DoorStepService.start(context)) DoorMotion.register(context);
        } else {
            closeWindow(context);
        }
    }

    static void motion(Context context, long sample, boolean walking) {
        if (!inside(context) || !DoorMotion.allowed(context)) {
            closeWindow(context);
            return;
        }
        var settings = preferences(context);
        long now = SystemClock.elapsedRealtime();
        if (!DoorWalkWindow.accepts(sample, settings.getLong("last_motion", 0), now)) return;
        settings.edit().putLong("last_motion", sample).apply();
        if (walking) settings.edit().putLong("step", sample).apply();
        if (!walking) {
            long delay = DoorWalkWindow.stopDelay(pulseStarted(context), now);
            if (delay == 0) stopPulse(context);
            else {
                Context app = context.getApplicationContext();
                MAIN.postDelayed(() -> {
                    if (preferences(app).getLong("last_motion", 0) == sample) stopPulse(app);
                }, delay);
            }
            return;
        }
        expire(context);
        if (!DoorWalkWindow.canStart(pulseStarted(context), settings.getLong("stopped", 0), now)) return;
        if (DoorProximity.scanner(context) == null) return;

        settings.edit().putLong("started", now).remove("extended_until").remove("approaching").apply();
        DoorTiming.start(sample, now);
        if (!DoorProximity.ensureScan(context)) {
            settings.edit().remove("started").apply();
            android.util.Log.i(LOG, "scan_unavailable");
            return;
        }
        android.util.Log.i(LOG, "scan_started");
        scheduleExpiry(context, now + DoorWalkWindow.SCAN_MS);
    }

    private static void scheduleExpiry(Context context, long until) {
        Context app = context.getApplicationContext();
        MAIN.postDelayed(() -> expire(app), Math.max(0, until - SystemClock.elapsedRealtime()));
        var alarm = app.getSystemService(AlarmManager.class);
        if (alarm != null) {
            alarm.set(AlarmManager.ELAPSED_REALTIME, until,
                    signal(context, EXPIRE, PendingIntent.FLAG_UPDATE_CURRENT));
        }
    }

    static void expire(Context context) {
        if (active(context)) return;
        var settings = preferences(context);
        long now = SystemClock.elapsedRealtime();
        long started = pulseStarted(context);
        long step = settings.getLong("step", 0);
        if (inside(context) && DoorMotion.allowed(context) && step == settings.getLong("last_motion", 0)
                && DoorWalkWindow.extend(started, now, step, settings.getLong("approaching", 0))) {
            // Keep the existing registration and the original start time. Never chain extensions.
            long until = started + DoorWalkWindow.SCAN_MS + DoorWalkWindow.EXTENSION_MS;
            settings.edit().putLong("extended_until", until).apply();
            scheduleExpiry(context, until);
        } else stopPulse(context);
    }

    static void approaching(Context context, long sample) {
        preferences(context).edit().putLong("approaching", sample).apply();
    }

    static boolean walked(Context context, long now) {
        return DoorWalkWindow.recent(preferences(context).getLong("step", 0), now, DoorApproach.FRESH_MS);
    }

    static void stopPulse(Context context) {
        long started = pulseStarted(context);
        MAIN.removeCallbacksAndMessages(null);
        cancel(context, EXPIRE);
        if (started == 0) return;
        preferences(context).edit().remove("started").putLong("stopped", SystemClock.elapsedRealtime()).apply();
        DoorProximity.finishPulse(context, started);
        android.util.Log.i(LOG, "scan_stopped");
    }

    static void restore(Context context) {
        registered = false;
        preferences(context).edit().remove("inside").apply();
        closeWindow(context);
        ensureRegistered(context);
    }

    @SuppressLint("MissingPermission")
    static void disable(Context context) {
        registered = false;
        closeWindow(context);
        preferences(context).edit().clear().apply();
        var pending = signal(context, ZONE, PendingIntent.FLAG_NO_CREATE);
        if (pending == null) return;
        var manager = context.getSystemService(LocationManager.class);
        try {
            if (manager != null) manager.removeProximityAlert(pending);
        } catch (SecurityException unavailable) {
            // Invalidating the intent also prevents future deliveries.
        }
        pending.cancel();
    }

    private static void closeWindow(Context context) {
        if (initialFix != null) {
            initialFix.cancel();
            initialFix = null;
        }
        preferences(context).edit().remove("deadline").remove("next").remove("started")
                .remove("last_motion").remove("stopped").remove("step").remove("extended_until").remove("approaching").apply();
        MAIN.removeCallbacksAndMessages(null);
        cancel(context, EXPIRE);
        cancel(context, OLD_PULSE);
        DoorMotion.unregister(context);
        DoorStepService.stop(context);
        DoorProximity.endArrivalScan(context);
    }

    private static void cancel(Context context, String action) {
        var pending = signal(context, action, PendingIntent.FLAG_NO_CREATE);
        if (pending == null) return;
        var alarm = context.getSystemService(AlarmManager.class);
        if (alarm != null) alarm.cancel(pending);
        pending.cancel();
    }

    private static PendingIntent signal(Context context, String action, int flags) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, DoorProximity.class).setAction(action),
                flags | (ZONE.equals(action) ? PendingIntent.FLAG_MUTABLE : PendingIntent.FLAG_IMMUTABLE));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("door_arrival", Context.MODE_PRIVATE);
    }
}
