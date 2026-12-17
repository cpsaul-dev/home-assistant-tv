package org.homeruntime.tv;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.google.android.gms.location.ActivityRecognition;
import com.google.android.gms.location.ActivityRecognitionResult;
import com.google.android.gms.location.DetectedActivity;

/** Uses Android activity estimates only while the phone is inside Casa. */
final class DoorMotion {
    static final String UPDATE = "org.homeruntime.tv.DOOR_MOTION";
    private static final long DETECTION_INTERVAL_MS = 8_000;
    private static final int CONFIDENCE = 65;
    private static PendingIntent subscription;
    private static boolean failed;

    private DoorMotion() { }

    static boolean allowed(Context context) {
        return Build.VERSION.SDK_INT >= 29
                && DoorProximity.granted(context, Manifest.permission.ACTIVITY_RECOGNITION);
    }

    static boolean failed() {
        return failed;
    }

    @SuppressLint("MissingPermission")
    static void register(Context context) {
        if (subscription != null || !allowed(context)) return;
        var app = context.getApplicationContext();
        var pending = token(app, PendingIntent.FLAG_UPDATE_CURRENT);
        subscription = pending;
        failed = false;
        try {
            ActivityRecognition.getClient(app).requestActivityUpdates(DETECTION_INTERVAL_MS, pending)
                    .addOnFailureListener(error -> {
                        if (subscription == pending) fail(pending);
                    });
        } catch (IllegalStateException | SecurityException unavailable) {
            fail(pending);
        }
    }

    private static void fail(PendingIntent pending) {
        subscription = null;
        failed = true;
        pending.cancel();
    }

    @SuppressLint("MissingPermission")
    static void unregister(Context context) {
        var pending = token(context, PendingIntent.FLAG_NO_CREATE);
        subscription = null;
        failed = false;
        if (pending == null) return;
        try {
            if (allowed(context)) ActivityRecognition.getClient(context).removeActivityUpdates(pending);
        } catch (IllegalStateException | SecurityException unavailable) {
            // Canceling the intent also blocks further deliveries.
        } finally {
            pending.cancel();
        }
    }

    static void receive(Context context, Intent intent) {
        if (!allowed(context)) return;
        var result = ActivityRecognitionResult.extractResult(intent);
        if (result == null) return;
        var activity = result.getMostProbableActivity();
        if (activity.getConfidence() < CONFIDENCE) return;
        switch (activity.getType()) {
            case DetectedActivity.ON_FOOT, DetectedActivity.WALKING, DetectedActivity.RUNNING ->
                    DoorArrival.motion(context, result.getElapsedRealtimeMillis(), true);
            case DetectedActivity.STILL, DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE ->
                    DoorArrival.motion(context, result.getElapsedRealtimeMillis(), false);
            default -> { }
        }
    }

    private static PendingIntent token(Context context, int flags) {
        return PendingIntent.getBroadcast(context, 44, new Intent(context, DoorProximity.class).setAction(UPDATE),
                PendingIntent.FLAG_MUTABLE | flags);
    }
}
