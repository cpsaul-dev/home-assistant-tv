package org.homeruntime.tv;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class DoorProximity extends BroadcastReceiver {
    static final String ENTRY = "org.homeruntime.tv.DoorProximityEntry";
    static final String OPEN = "org.homeruntime.tv.PROXIMITY_OPEN";
    private static final String SCAN = "org.homeruntime.tv.PROXIMITY_SCAN";
    private static final String CHANNEL = "casa_door_proximity";
    private static final int NOTICE = 42;
    private static final int SCANNER = 43;
    private static boolean scanRegistered;
    private static int lastSignal;
    private static final DoorScanSession<ScanCallback> stepScan = new DoorScanSession<>();
    private static final long NOTICE_TIMEOUT_MS = 60_000;
    private static final Handler NOTICE_HANDLER = new Handler(Looper.getMainLooper());
    private static final int REGISTERED = 0;

    record Binding(String scope, String id, String label, String address, int threshold) {}

    static boolean supported(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE);
    }

    static boolean granted(Context context, String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean scanPermission(Context context) {
        return supported(context) && granted(context, Manifest.permission.BLUETOOTH_SCAN)
                && granted(context, Manifest.permission.BLUETOOTH_CONNECT)
                && granted(context, Manifest.permission.ACCESS_FINE_LOCATION);
    }

    static boolean backgroundPermission(Context context) {
        return scanPermission(context) && granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION);
    }

    @SuppressLint("MissingPermission")
    static BluetoothLeScanner scanner(Context context) {
        if (!scanPermission(context)) return null;
        var manager = context.getSystemService(BluetoothManager.class);
        var adapter = manager == null ? null : manager.getAdapter();
        try {
            return adapter == null || !adapter.isEnabled() ? null : adapter.getBluetoothLeScanner();
        } catch (SecurityException revoked) {
            return null;
        }
    }

    static Binding binding(Context context) {
        var settings = preferences(context);
        String scope = settings.getString("scope", "");
        String entity = settings.getString("entity", "");
        String address = settings.getString("address", "");
        int threshold = settings.getInt("threshold", -65);
        if (scope.isEmpty() || !HomeAssistant.isLock(entity) || !BluetoothAdapter.checkBluetoothAddress(address)) return null;
        return new Binding(scope, entity, settings.getString("label", ""), address, threshold);
    }

    static boolean configure(Context context, Binding binding) {
        if (!backgroundPermission(context)) return false;
        var previous = binding(context);
        boolean automation = previous != null && previous.scope().equals(binding.scope())
                && previous.id().equals(binding.id()) && usesAutomation(context, previous);
        disable(context);
        var settings = preferences(context).edit().putString("scope", binding.scope()).putString("entity", binding.id())
                .putString("label", binding.label()).putString("address", binding.address())
                .putInt("threshold", binding.threshold());
        if (automation) settings.putString("automation_lock", binding.id());
        settings.apply();
        return true;
    }

    static boolean updateThreshold(Context context, Binding expected, int threshold) {
        if (!expected.equals(binding(context)) || !backgroundPermission(context)) return false;
        DoorArrival.stopPulse(context);
        clearPresence(context);
        preferences(context).edit().putInt("threshold", threshold).apply();
        return true;
    }

    @SuppressLint("MissingPermission")
    static boolean ensureScan(Context context) {
        var configured = binding(context);
        var scanner = backgroundPermission(context) ? scanner(context.getApplicationContext()) : null;
        if (!DoorArrival.active(context) || configured == null || scanner == null) return false;
        if (scanRegistered) return true;
        lastSignal = 0;
        try {
            var filter = new ScanFilter.Builder().setDeviceAddress(configured.address()).build();
            var options = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build();
            if (DoorStepService.running()) {
                var app = context.getApplicationContext();
                var callback = new ScanCallback() {
                    @Override public void onScanResult(int type, ScanResult result) {
                        showStepResults(List.of(result));
                    }

                    @Override public void onBatchScanResults(List<ScanResult> results) {
                        showStepResults(List.copyOf(results));
                    }

                    private void showStepResults(List<ScanResult> results) {
                        NOTICE_HANDLER.post(() -> {
                            if (stepScan.owns(this) && DoorArrival.active(app)) receiveReadings(app, results);
                        });
                    }

                    @Override public void onScanFailed(int code) {
                        NOTICE_HANDLER.post(() -> {
                            if (stepScan.owns(this)) {
                                android.util.Log.i(DoorArrival.LOG, "scan_failed");
                                DoorArrival.stopPulse(app);
                            }
                        });
                    }
                };
                var walkingOptions = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
                // Service, receiver and timeout can use different Android contexts.
                // Keep the scanner which registered this callback until the pulse ends.
                stepScan.bind(callback, () -> scanner.stopScan(callback));
                scanner.startScan(List.of(filter), walkingOptions, callback);
                scanRegistered = true;
                return true;
            }
            int result = scanner.startScan(List.of(filter), options, scanIntent(context, PendingIntent.FLAG_UPDATE_CURRENT));
            scanRegistered = result == REGISTERED || result == ScanCallback.SCAN_FAILED_ALREADY_STARTED;
            return scanRegistered;
        } catch (IllegalStateException | SecurityException unavailable) {
            stopStepScan();
            return false;
        }
    }

    static boolean resumeScan(Context context) {
        DoorArrival.resume(context);
        return DoorArrival.active(context) && ensureScan(context);
    }

    static boolean hasRecentReading(Context context) {
        long reading = approach(preferences(context)).lastReading();
        long age = SystemClock.elapsedRealtime() - reading;
        return reading > 0 && age >= 0 && age <= DoorApproach.FRESH_MS;
    }

    static void disable(Context context) {
        DoorRules.reset(context);
        DoorArrival.disable(context);
        preferences(context).edit().clear().apply();
    }

    static void endArrivalScan(Context context) {
        stopScan(context);
        clearPresence(context);
    }

    static void finishPulse(Context context, long started) {
        stopScan(context);
        var settings = preferences(context);
        if (approach(settings).lastReading() >= started) {
            settings.edit().remove("empty_pulses").apply();
        } else if (settings.getInt("empty_pulses", 0) == 0) {
            settings.edit().putInt("empty_pulses", 1).apply();
        } else {
            settings.edit().remove("empty_pulses").remove("near").remove("last_strong")
                    .remove("strong").remove("weak").apply();
            cancelNotice(context);
        }
    }

    private static void stopStepScan() {
        try {
            stepScan.close();
        } catch (IllegalStateException | SecurityException unavailable) {
            android.util.Log.i(DoorArrival.LOG, "scan_stop_unavailable");
        }
    }

    @SuppressLint("MissingPermission")
    private static void stopScan(Context context) {
        scanRegistered = false;
        stopStepScan();
        var pending = scanIntent(context, PendingIntent.FLAG_NO_CREATE);
        if (pending != null) {
            var scanner = scanner(context.getApplicationContext());
            try {
                if (scanner != null) scanner.stopScan(pending);
            } catch (IllegalStateException | SecurityException unavailable) {
                // Invalidating the intent also prevents future deliveries.
            }
            pending.cancel();
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!supported(context) || binding(context) == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || android.location.LocationManager.MODE_CHANGED_ACTION.equals(action)) {
            DoorArrival.restore(context);
        } else if (DoorArrival.ZONE.equals(action)) {
            String entering = android.location.LocationManager.KEY_PROXIMITY_ENTERING;
            if (intent.hasExtra(entering)) DoorArrival.transition(context, intent.getBooleanExtra(entering, false));
        } else if (DoorMotion.UPDATE.equals(action)) {
            DoorMotion.receive(context, intent);
        } else if (DoorMotion.TRANSITION.equals(action)) {
            DoorMotion.receiveTransition(context, intent);
        } else if (DoorArrival.EXPIRE.equals(action)) {
            DoorArrival.expire(context);
        } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
            endArrivalScan(context);
            if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) == BluetoothAdapter.STATE_ON) {
                resumeScan(context);
            }
        } else if (SCAN.equals(action) && backgroundPermission(context) && !stepScan.active()) {
            if (!DoorArrival.active(context)) {
                DoorArrival.expire(context);
                return;
            }
            if (intent.hasExtra(BluetoothLeScanner.EXTRA_ERROR_CODE)) {
                scanRegistered = false;
                clearPresence(context);
            } else {
                var readings = readResults(intent);
                if (readings != null) receiveReadings(context, readings);
            }
        }
    }

    @SuppressLint("MissingPermission")
    private static void receiveReadings(Context context, List<ScanResult> results) {
        var binding = binding(context);
        if (binding == null) return;
        var readings = new ArrayList<>(results);
        var settings = preferences(context);
        long now = SystemClock.elapsedRealtime();
        long started = DoorArrival.pulseStarted(context);
        var prior = approach(settings);
        var approach = prior;
        readings.sort(java.util.Comparator.comparingLong(ScanResult::getTimestampNanos));
        for (var reading : readings) {
            var device = reading.getDevice();
            if (device == null || !binding.address().equals(device.getAddress())) continue;
            long time = reading.getTimestampNanos() / 1_000_000;
            if (time < started || time > now || now - time > DoorApproach.FRESH_MS) continue;
            if (time <= approach.lastReading() || reading.getRssi() >= 0) continue;
            if (DoorWalkWindow.approaching(lastSignal, reading.getRssi(), binding.threshold())) {
                DoorArrival.approaching(context, time);
            }
            lastSignal = reading.getRssi();
            DoorTiming.reading(time);
            approach = approach.sample(time, lastSignal, binding.threshold());
        }
        if (approach.equals(prior)) return;
        if (prior.lastReading() < started) android.util.Log.i(DoorArrival.LOG, "lock_reading");
        if (approach.strongReadings() == 1 && prior.strongReadings() != 1) {
            android.util.Log.i(DoorArrival.LOG, "threshold_reached");
        }
        settings.edit().putLong("reading", approach.lastReading()).putInt("strong", approach.strongReadings())
                .putInt("weak", approach.weakReadings()).putLong("last_strong", approach.lastStrong())
                .putBoolean("near", approach.near()).putLong("notice", approach.lastNotice()).apply();
        if (!approach.near() && prior.near()) cancelNotice(context);
        if (approach.fresh(now) && approach.lastNotice() != prior.lastNotice()
                && DoorArrival.walked(context, now)) notifyNear(context, binding);
    }

    @SuppressWarnings("deprecation")
    private static ArrayList<ScanResult> readResults(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult.class);
        }
        return intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT);
    }

    static boolean notificationsAllowed(Context context) {
        var manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()) return false;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getText(R.string.door_proximity_title), NotificationManager.IMPORTANCE_HIGH));
        var channel = manager.getNotificationChannel(CHANNEL);
        return channel != null && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static Intent notificationSettings(Context context) {
        return new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.getPackageName())
                .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL);
    }

    private static void notifyNear(Context context, Binding binding) {
        if (!notificationsAllowed(context)) {
            android.util.Log.i(DoorArrival.LOG, "notice_channel_off");
            return;
        }
        var manager = context.getSystemService(NotificationManager.class);
        var nonce = UUID.randomUUID().toString();
        preferences(context).edit().putString("nonce", nonce)
                .putLong("expires", SystemClock.elapsedRealtime() + NOTICE_TIMEOUT_MS).apply();
        var route = new Intent(OPEN).setComponent(new ComponentName(context.getPackageName(), ENTRY))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("nonce", nonce);
        var open = PendingIntent.getActivity(context, NOTICE, route,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT);
        var publicNotice = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_home_lock)
                .setContentTitle(context.getText(R.string.door_proximity_title))
                .build();
        manager.notify(NOTICE, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_home_lock)
                .setContentTitle(context.getText(usesAutomation(context, binding)
                        ? R.string.automation_confirm_proximity : R.string.home_unlock_and_open))
                .setContentText(binding.label())
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicNotice)
                .setContentIntent(open)
                .setTimeoutAfter(NOTICE_TIMEOUT_MS)
                .setAutoCancel(true)
                .build());
        DoorTiming.posted(SystemClock.elapsedRealtime());
        android.util.Log.i(DoorArrival.LOG, "notice_posted");
        var app = context.getApplicationContext();
        NOTICE_HANDLER.postDelayed(() -> expireNotice(app, nonce), DoorApproach.FRESH_MS);
    }

    private static void expireNotice(Context context, String nonce) {
        var settings = preferences(context);
        if (!nonce.equals(settings.getString("nonce", ""))) return;
        long now = SystemClock.elapsedRealtime();
        var presence = approach(settings);
        if (!DoorArrival.inside(context) || !DoorMotion.allowed(context) || !presence.fresh(now)) {
            cancelNotice(context);
        } else {
            long remaining = DoorApproach.FRESH_MS - (now - presence.lastStrong()) + 1;
            NOTICE_HANDLER.postDelayed(() -> expireNotice(context, nonce), remaining);
        }
    }

    static Binding consume(Context context, Intent intent, String scope) {
        var entry = intent.getComponent();
        if (!OPEN.equals(intent.getAction()) || entry == null || !ENTRY.equals(entry.getClassName())) return null;
        var settings = preferences(context);
        var nonce = intent.getStringExtra("nonce");
        var binding = binding(context);
        long remaining = settings.getLong("expires", 0) - SystemClock.elapsedRealtime();
        if (binding == null || !binding.scope().equals(scope) || !backgroundPermission(context)
                || nonce == null || !nonce.equals(settings.getString("nonce", "")) || remaining <= 0
                || remaining > NOTICE_TIMEOUT_MS || !hasFreshPresence(context, scope, binding.id())) return null;
        cancelNotice(context);
        return binding;
    }

    static final String AUTOMATION_EVENT = "hogar_proximidad_confirmada";

    static boolean usesAutomation(Context context, Binding binding) {
        return binding.id().equals(preferences(context).getString("automation_lock", ""));
    }

    static void enableAutomation(Context context, String scope, String id) {
        var current = binding(context);
        if (current != null && id.equals(current.id()) && scope.equals(current.scope())) {
            preferences(context).edit().putString("automation_lock", id).apply();
        }
    }

    record Presence(Binding binding, long reading) {
        boolean valid(Context context) {
            long now = SystemClock.elapsedRealtime();
            return eligible(context, binding) && DoorArrival.walked(context, now) && recent(reading, now);
        }

        static boolean recent(long reading, long now) {
            return reading > 0 && reading <= now && now - reading <= DoorApproach.FRESH_MS;
        }
    }

    private static boolean eligible(Context context, Binding binding) {
        return binding != null && binding.equals(binding(context)) && DoorArrival.inside(context)
                && DoorMotion.allowed(context) && scanner(context) != null;
    }

    static boolean hasFreshPresence(Context context, String scope, String id) {
        var current = binding(context);
        return current != null && current.scope().equals(scope) && current.id().equals(id)
                && eligible(context, current) && approach(preferences(context)).fresh(SystemClock.elapsedRealtime());
    }

    @SuppressLint("MissingPermission")
    static void confirmAfterBiometric(Context context, Binding expected,
                                       java.util.function.Consumer<Presence> result) {
        var app = context.getApplicationContext();
        if (!eligible(app, expected)) {
            result.accept(null);
            return;
        }
        var previous = approach(preferences(app));
        if (previous.fresh(SystemClock.elapsedRealtime())) {
            result.accept(new Presence(expected, previous.lastStrong()));
            return;
        }

        DoorArrival.stopPulse(app);
        var scanner = scanner(app);
        if (scanner == null) {
            result.accept(null);
            return;
        }
        var handler = new Handler(Looper.getMainLooper());
        long started = SystemClock.elapsedRealtime();
        class Confirmation extends ScanCallback {
            private boolean finished;
            private DoorApproach measurements = DoorApproach.EMPTY;

            @Override public void onScanResult(int type, ScanResult reading) {
                handler.post(() -> {
                    if (finished) return;
                    if (!eligible(app, expected)) {
                        finish(null);
                        return;
                    }
                    var device = reading.getDevice();
                    long sample = reading.getTimestampNanos() / 1_000_000L;
                    long now = SystemClock.elapsedRealtime();
                    if (device == null || !expected.address().equals(device.getAddress())
                            || sample < started || !Presence.recent(sample, now)) return;
                    measurements = measurements.sample(sample, reading.getRssi(), expected.threshold());
                    if (measurements.fresh(now)) finish(new Presence(expected, measurements.lastStrong()));
                });
            }

            @Override public void onScanFailed(int code) {
                handler.post(() -> finish(null));
            }

            private void finish(Presence presence) {
                if (finished) return;
                finished = true;
                handler.removeCallbacksAndMessages(null);
                try {
                    scanner.stopScan(this);
                } catch (IllegalStateException | SecurityException unavailable) {
                    // Android may already have stopped the scan.
                }
                result.accept(presence);
            }
        }
        var confirmation = new Confirmation();
        try {
            var filter = new ScanFilter.Builder().setDeviceAddress(expected.address()).build();
            var options = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
            scanner.startScan(List.of(filter), options, confirmation);
            handler.postDelayed(() -> confirmation.finish(null), 6_000);
        } catch (IllegalStateException | SecurityException unavailable) {
            confirmation.finish(null);
        }
    }

    private static DoorApproach approach(SharedPreferences settings) {
        return new DoorApproach(settings.getLong("reading", 0), settings.getInt("strong", 0),
                settings.getInt("weak", 0), settings.getLong("last_strong", 0),
                settings.getBoolean("near", false), settings.getLong("notice", 0));
    }

    private static void clearPresence(Context context) {
        preferences(context).edit().remove("reading").remove("strong").remove("weak")
                .remove("last_strong").remove("near").remove("notice").remove("empty_pulses").apply();
        cancelNotice(context);
    }

    private static void cancelNotice(Context context) {
        NOTICE_HANDLER.removeCallbacksAndMessages(null);
        preferences(context).edit().remove("nonce").remove("expires").apply();
        var manager = context.getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(NOTICE);
    }

    private static PendingIntent scanIntent(Context context, int flags) {
        return PendingIntent.getBroadcast(context, SCANNER, new Intent(context, DoorProximity.class).setAction(SCAN),
                PendingIntent.FLAG_MUTABLE | flags);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("door_proximity", Context.MODE_PRIVATE);
    }

}
