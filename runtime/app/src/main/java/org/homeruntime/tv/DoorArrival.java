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

/** Schedules brief BLE scans while Android reports presence in Home Assistant's home zone. */
final class DoorArrival {
    static final String ZONE = "org.homeruntime.tv.DOOR_HOME_ZONE";
    static final String EXPIRE = "org.homeruntime.tv.DOOR_SCAN_EXPIRE";
    static final String PULSE = "org.homeruntime.tv.DOOR_SCAN_PULSE";
    private static final long SCAN_MS = 12_000;
    private static final long INTERVAL_MS = 60_000;
    private static final float MIN_RADIUS_METRES = 150;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean registered;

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

    static boolean inside(Context context) {
        var manager = context.getSystemService(LocationManager.class);
        return preferences(context).getBoolean("inside", false) && DoorProximity.backgroundPermission(context)
                && manager != null && manager.isLocationEnabled();
    }

    static long pulseStarted(Context context) {
        return preferences(context).getLong("started", 0);
    }

    static boolean active(Context context) {
        long started = pulseStarted(context);
        long elapsed = SystemClock.elapsedRealtime() - started;
        return started > 0 && elapsed >= 0 && elapsed < SCAN_MS && inside(context);
    }

    static void transition(Context context, boolean entering) {
        if (!hasZone(context) || !DoorProximity.backgroundPermission(context)) return;
        preferences(context).edit().putBoolean("inside", entering).apply();
        if (entering) resume(context);
        else closeWindow(context);
    }

    static void resume(Context context) {
        if (!inside(context)) {
            closeWindow(context);
        } else if (SystemClock.elapsedRealtime() >= preferences(context).getLong("next", 0)) {
            pulse(context);
        }
    }

    static void pulse(Context context) {
        if (!inside(context)) {
            closeWindow(context);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        var settings = preferences(context);
        if (now < settings.getLong("next", 0)) return;
        expire(context);
        var alarm = context.getSystemService(AlarmManager.class);
        long next = now + INTERVAL_MS;
        settings.edit().putLong("next", next).apply();
        if (alarm != null) {
            alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, next,
                    signal(context, PULSE, PendingIntent.FLAG_UPDATE_CURRENT));
        }
        if (DoorProximity.scanner(context) == null) return;
        settings.edit().putLong("started", now).apply();
        if (!DoorProximity.ensureScan(context)) {
            settings.edit().remove("started").apply();
            return;
        }
        Context app = context.getApplicationContext();
        MAIN.postDelayed(() -> expire(app), SCAN_MS);
        if (alarm != null) {
            alarm.set(AlarmManager.ELAPSED_REALTIME, now + SCAN_MS,
                    signal(context, EXPIRE, PendingIntent.FLAG_UPDATE_CURRENT));
        }
    }

    static void expire(Context context) {
        if (active(context)) return;
        long started = pulseStarted(context);
        preferences(context).edit().remove("started").apply();
        MAIN.removeCallbacksAndMessages(null);
        cancel(context, EXPIRE);
        if (started > 0) DoorProximity.finishPulse(context, started);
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
        preferences(context).edit().remove("deadline").remove("started").remove("next").apply();
        MAIN.removeCallbacksAndMessages(null);
        cancel(context, EXPIRE);
        cancel(context, PULSE);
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
