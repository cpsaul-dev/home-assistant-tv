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
import com.google.android.gms.location.ActivityTransition;
import com.google.android.gms.location.ActivityTransitionRequest;
import com.google.android.gms.location.ActivityTransitionResult;

import java.util.List;

/** Uses Android activity estimates only while the phone is inside Casa. */
final class DoorMotion {
    static final String UPDATE = "org.homeruntime.tv.DOOR_MOTION";
    static final String TRANSITION = "org.homeruntime.tv.DOOR_MOTION_TRANSITION";
    private static final long DETECTION_INTERVAL_MS = 5_000;
    private static final ActivityTransitionRequest TRANSITIONS = new ActivityTransitionRequest(List.of(
            entering(DetectedActivity.WALKING), entering(DetectedActivity.RUNNING),
            entering(DetectedActivity.STILL)));
    private static final int CONFIDENCE = 65;
    private static PendingIntent subscription;
    private static PendingIntent changeSubscription;
    private static boolean failed;

    private DoorMotion() { }

    private static ActivityTransition entering(int activity) {
        return new ActivityTransition.Builder().setActivityType(activity)
                .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER).build();
    }

    static boolean allowed(Context context) {
        return Build.VERSION.SDK_INT >= 29
                && DoorProximity.granted(context, Manifest.permission.ACTIVITY_RECOGNITION);
    }

    static boolean failed() {
        return failed && changeSubscription == null;
    }

    @SuppressLint("MissingPermission")
    static void register(Context context) {
        if (subscription != null || changeSubscription != null || !allowed(context)) return;
        var app = context.getApplicationContext();
        var pending = token(app, UPDATE, PendingIntent.FLAG_UPDATE_CURRENT);
        var changes = token(app, TRANSITION, PendingIntent.FLAG_UPDATE_CURRENT);
        subscription = pending;
        changeSubscription = changes;
        failed = false;
        try {
            var client = ActivityRecognition.getClient(app);
            client.requestActivityTransitionUpdates(TRANSITIONS, changes)
                    .addOnFailureListener(error -> {
                        if (changeSubscription == changes) {
                            changeSubscription = null;
                            changes.cancel();
                        }
                    });
            client.requestActivityUpdates(DETECTION_INTERVAL_MS, pending)
                    .addOnFailureListener(error -> {
                        if (subscription == pending) fail(pending);
                    });
        } catch (IllegalStateException | SecurityException unavailable) {
            fail(pending);
            changeSubscription = null;
            changes.cancel();
        }
    }

    private static void fail(PendingIntent pending) {
        subscription = null;
        failed = true;
        pending.cancel();
    }

    @SuppressLint("MissingPermission")
    static void unregister(Context context) {
        var pending = token(context, UPDATE, PendingIntent.FLAG_NO_CREATE);
        var changes = token(context, TRANSITION, PendingIntent.FLAG_NO_CREATE);
        subscription = null;
        changeSubscription = null;
        failed = false;
        if (pending == null && changes == null) return;
        try {
            if (allowed(context)) {
                var client = ActivityRecognition.getClient(context);
                if (pending != null) client.removeActivityUpdates(pending);
                if (changes != null) client.removeActivityTransitionUpdates(changes);
            }
        } catch (IllegalStateException | SecurityException unavailable) {
            // Canceling the intents also blocks further deliveries.
        } finally {
            if (pending != null) pending.cancel();
            if (changes != null) changes.cancel();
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

    static void receiveTransition(Context context, Intent intent) {
        if (!allowed(context)) return;
        var result = ActivityTransitionResult.extractResult(intent);
        if (result == null) return;
        for (var event : result.getTransitionEvents()) {
            int type = event.getActivityType();
            boolean walking = type == DetectedActivity.WALKING || type == DetectedActivity.RUNNING;
            if (event.getTransitionType() == ActivityTransition.ACTIVITY_TRANSITION_ENTER
                    && (walking || type == DetectedActivity.STILL)) {
                android.util.Log.d(DoorArrival.LOG, walking ? "walking_transition" : "stationary_transition");
                DoorArrival.motion(context, event.getElapsedRealTimeNanos() / 1_000_000, walking);
            }
        }
    }

    private static PendingIntent token(Context context, String action, int flags) {
        return PendingIntent.getBroadcast(context, 44, new Intent(context, DoorProximity.class).setAction(action),
                PendingIntent.FLAG_MUTABLE | flags);
    }
}
