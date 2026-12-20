package org.homeruntime.tv;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Build;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofenceStatusCodes;
import com.google.android.gms.location.GeofencingEvent;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.Tasks;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

/**
 * "Estoy en casa": tells Home Assistant when this phone enters or leaves zone.home, through the
 * mobile_app device_tracker. Only the crossings are sent, never a continuous trail.
 */
final class HomePresence {
    private static final String FENCE = "hogar_presence_home";
    private static final String ACTION = "org.homeruntime.tv.PRESENCE_FENCE";
    private static final int REQUEST = 38120;

    private HomePresence() {}

    private static SharedPreferences settings(Context context) {
        return PhoneSensors.settings(context);
    }

    static boolean enabled(Context context) {
        return settings(context).getBoolean("presence_on", false);
    }

    static boolean permitted(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED);
    }

    /** Last state sent: "home", "not_home" or "" when nothing was sent yet. */
    static String state(Context context) {
        return settings(context).getString("presence_state", "");
    }

    static long since(Context context) {
        return settings(context).getLong("presence_since", 0);
    }

    /** Pure payload for mobile_app update_location. {@code home} null lets Home Assistant pick the zone. */
    static JSONObject locationUpdate(double latitude, double longitude, float accuracy, Boolean home) throws JSONException {
        var data = new JSONObject()
                .put("gps", new JSONArray().put(latitude).put(longitude))
                .put("gps_accuracy", Math.max(0, Math.round(accuracy)));
        if (Boolean.TRUE.equals(home)) data.put("location_name", "home");
        return new JSONObject().put("type", "update_location").put("data", data);
    }

    /** Turns presence on: reads zone.home, arms the fence and sends the current state. Worker thread. */
    static void enable(Context context) throws Exception {
        var connection = RingWatch.settings(context);
        var zone = HomeConnection.open(connection).homeZone();
        if (!Double.isFinite(zone.latitude()) || !Double.isFinite(zone.longitude())
                || !(zone.radius() > 0) || zone.radius() > 100_000) throw new IllegalStateException("Invalid home zone");
        settings(context).edit().putBoolean("presence_on", true)
                .putLong("zone_lat", Double.doubleToRawLongBits(zone.latitude()))
                .putLong("zone_lon", Double.doubleToRawLongBits(zone.longitude()))
                .putFloat("zone_radius", (float) Math.max(100, zone.radius())).apply();
        arm(context);
        PhoneSensorsJob.reschedule(context);
    }

    static void disable(Context context) {
        settings(context).edit().putBoolean("presence_on", false).remove("presence_state").remove("presence_since").apply();
        LocationServices.getGeofencingClient(context).removeGeofences(pending(context));
        PhoneSensorsJob.reschedule(context);
    }

    /** Arms (or re-arms after a restart) the fence. The initial trigger resends the current side. */
    @SuppressLint("MissingPermission")
    static void arm(Context context) {
        if (!enabled(context) || !permitted(context)) return;
        var preferences = settings(context);
        double latitude = Double.longBitsToDouble(preferences.getLong("zone_lat", 0));
        double longitude = Double.longBitsToDouble(preferences.getLong("zone_lon", 0));
        float radius = preferences.getFloat("zone_radius", 0);
        if (radius <= 0) return;
        var fence = new Geofence.Builder().setRequestId(FENCE)
                .setCircularRegion(latitude, longitude, radius)
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER | Geofence.GEOFENCE_TRANSITION_EXIT)
                .setNotificationResponsiveness((int) TimeUnit.MINUTES.toMillis(1))
                .build();
        var request = new GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER | GeofencingRequest.INITIAL_TRIGGER_EXIT)
                .addGeofence(fence).build();
        LocationServices.getGeofencingClient(context).addGeofences(request, pending(context))
                .addOnFailureListener(error -> Diagnostics.record(context, "presence_arm_error"));
    }

    private static PendingIntent pending(Context context) {
        // Play services fills in the event, so the intent must stay mutable.
        return PendingIntent.getBroadcast(context, REQUEST,
                new Intent(context, Transitions.class).setAction(ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
    }

    /** Sends one crossing. Worker thread. */
    static synchronized void report(Context context, boolean home, Location location) throws Exception {
        if (!enabled(context)) return;
        var connection = RingWatch.settings(context);
        if (!connection.contains("url")) return;
        var homeAssistant = HomeConnection.open(connection);
        var command = locationUpdate(location.getLatitude(), location.getLongitude(),
                location.hasAccuracy() ? location.getAccuracy() : 0, home ? Boolean.TRUE : null);
        try {
            homeAssistant.mobileWebhook(PhoneSensors.hook(context, connection, homeAssistant), command);
        } catch (PhoneSensors.Gone gone) {
            PhoneSensors.forget(context, connection);
            homeAssistant.mobileWebhook(PhoneSensors.hook(context, connection, homeAssistant), command);
        }
        String state = home ? "home" : "not_home";
        var preferences = settings(context);
        if (!state.equals(preferences.getString("presence_state", ""))) {
            preferences.edit().putString("presence_state", state).putLong("presence_since", System.currentTimeMillis()).apply();
        }
    }

    /** Current position for the first report when the fence has not answered yet. Worker thread. */
    @SuppressLint("MissingPermission")
    static Location current(Context context) throws Exception {
        if (!permitted(context)) return null;
        return Tasks.await(LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null), 30, TimeUnit.SECONDS);
    }

    public static final class Transitions extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (!ACTION.equals(intent.getAction())) return;
            var event = GeofencingEvent.fromIntent(intent);
            if (event == null) return;
            if (event.hasError()) {
                // Location turned off: Android dropped every fence. They are armed again later.
                if (event.getErrorCode() == GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE) {
                    Diagnostics.record(context, "presence_unavailable");
                }
                return;
            }
            int transition = event.getGeofenceTransition();
            var location = event.getTriggeringLocation();
            if (location == null || transition != Geofence.GEOFENCE_TRANSITION_ENTER
                    && transition != Geofence.GEOFENCE_TRANSITION_EXIT) return;
            boolean home = transition == Geofence.GEOFENCE_TRANSITION_ENTER;
            var app = context.getApplicationContext();
            var done = goAsync();
            new Thread(() -> {
                try {
                    report(app, home, location);
                } catch (Exception offline) {
                    // Keep the side so the periodic job can resend it when Home Assistant answers again.
                    settings(app).edit().putString("presence_pending", home ? "home" : "not_home").apply();
                    Diagnostics.record(app, "presence_send_error");
                } finally {
                    done.finish();
                }
            }, "hogar-presence").start();
        }
    }

    /** Resends a crossing that failed earlier. Worker thread, from the periodic job. */
    static void retry(Context context) {
        var preferences = settings(context);
        String pending = preferences.getString("presence_pending", "");
        if (!enabled(context) || pending.isEmpty()) return;
        try {
            var location = current(context);
            if (location == null) return;
            // Send the side the phone is on now, which may differ from the failed crossing.
            var distance = new float[1];
            Location.distanceBetween(location.getLatitude(), location.getLongitude(),
                    Double.longBitsToDouble(preferences.getLong("zone_lat", 0)),
                    Double.longBitsToDouble(preferences.getLong("zone_lon", 0)), distance);
            report(context, distance[0] <= preferences.getFloat("zone_radius", 0), location);
            preferences.edit().remove("presence_pending").apply();
        } catch (Exception stillOffline) {
            Diagnostics.record(context, "presence_retry_error");
        }
    }
}
