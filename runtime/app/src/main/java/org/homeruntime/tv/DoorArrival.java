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

/** Opens a bounded BLE window when Android reports arrival in Home Assistant's home zone. */
final class DoorArrival {
    static final String ZONE = "org.homeruntime.tv.DOOR_HOME_ZONE";
    static final String EXPIRE = "org.homeruntime.tv.DOOR_SCAN_EXPIRE";
    private static final long WINDOW_MS = 3 * 60_000L;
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

    static boolean active(Context context) {
        long remaining = preferences(context).getLong("deadline", 0) - SystemClock.elapsedRealtime();
        return remaining > 0 && remaining <= WINDOW_MS;
    }

    static void transition(Context context, boolean entering) {
        if (!hasZone(context) || !DoorProximity.backgroundPermission(context)) return;
        var settings = preferences(context);
        if (entering == settings.getBoolean("inside", false)) return;
        settings.edit().putBoolean("inside", entering).apply();
        if (!entering) {
            closeWindow(context);
            return;
        }
        long deadline = SystemClock.elapsedRealtime() + WINDOW_MS;
        settings.edit().putLong("deadline", deadline).apply();
        Context app = context.getApplicationContext();
        MAIN.postDelayed(() -> expire(app), WINDOW_MS);
        var alarm = app.getSystemService(AlarmManager.class);
        if (alarm != null) {
            alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline,
                    signal(app, EXPIRE, PendingIntent.FLAG_UPDATE_CURRENT));
        }
        DoorProximity.ensureScan(app);
    }

    static void expire(Context context) {
        if (!active(context)) closeWindow(context);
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
        preferences(context).edit().remove("deadline").apply();
        MAIN.removeCallbacksAndMessages(null);
        var pending = signal(context, EXPIRE, PendingIntent.FLAG_NO_CREATE);
        if (pending != null) {
            var alarm = context.getSystemService(AlarmManager.class);
            if (alarm != null) alarm.cancel(pending);
            pending.cancel();
        }
        DoorProximity.endArrivalScan(context);
    }

    private static PendingIntent signal(Context context, String action, int flags) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, DoorProximity.class).setAction(action),
                flags | (ZONE.equals(action) ? PendingIntent.FLAG_MUTABLE : PendingIntent.FLAG_IMMUTABLE));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("door_arrival", Context.MODE_PRIVATE);
    }
}
