package org.homeruntime.tv;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.contract.ActivityResultContracts;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

final class DoorProximitySetup {
    private static final long SCAN_MS = 6_000;
    private static final int CANDIDATE_LIMIT = 12;
    private record Candidate(String address, String name, int strength, int samples) {
        Candidate update(String nextName, int rssi) {
            return new Candidate(address, nextName == null ? name : nextName,
                    Math.round((strength * 2f + rssi) / 3), samples + 1);
        }
    }

    private final HomeActivity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final androidx.activity.result.ActivityResultLauncher<String[]> permissions;
    private android.bluetooth.le.BluetoothLeScanner scanner;
    private ScanCallback callback;
    private Button calibrationCheck;
    private Runnable permissionResult;

    DoorProximitySetup(HomeActivity activity) {
        this.activity = activity;
        permissions = activity.registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
            var next = permissionResult;
            permissionResult = null;
            if (next != null) next.run();
        });
    }

    void show(HomeAssistant.Device device, String scope, Runnable back) {
        stop();
        activity.setPanelBack(back);
        var panel = new NordicPanel(activity, R.string.door_proximity_title, true);
        panel.status().setText(R.string.door_proximity_setup);
        var binding = DoorProximity.binding(activity);
        if (binding != null && binding.scope().equals(scope) && binding.id().equals(device.id())) {
            int state = DoorRules.paused(activity) ? R.string.door_rule_paused
                    : !DoorProximity.backgroundPermission(activity) ? R.string.door_proximity_permissions
                    : !DoorMotion.allowed(activity) ? R.string.door_motion_permission
                    : DoorProximity.scanner(activity) == null ? R.string.door_proximity_bluetooth_needed
                    : !notificationsAllowed() ? R.string.door_proximity_notifications_off
                    : !DoorArrival.ready() ? R.string.door_arrival_no_zone
                    : !DoorArrival.inside(activity) ? R.string.door_arrival_waiting
                    : DoorProximity.hasFreshPresence(activity, scope, device.id()) ? R.string.door_proximity_near
                    : DoorMotion.failed() ? R.string.door_motion_unavailable
                    : !DoorArrival.active(activity) ? R.string.door_motion_waiting
                    : !DoorProximity.resumeScan(activity) ? R.string.door_proximity_unavailable
                    : DoorProximity.hasRecentReading(activity) ? R.string.door_proximity_not_near
                    : R.string.door_proximity_waiting;
            panel.status().setText(state);
            String timing = DoorTiming.summary(activity);
            if (!timing.isEmpty()) panel.status().setText(timing);
            if (state == R.string.door_motion_permission) {
                panel.action(R.string.door_motion_allow, view -> requestMotion(() -> show(device, scope, back)));
            }
            if (state == R.string.door_proximity_notifications_off) {
                panel.action(R.string.door_proximity_notifications_settings,
                        view -> activity.startActivity(DoorProximity.notificationSettings(activity)));
            }
            var checkMessage = panel.status();
            checkMessage.setVisibility(android.view.View.GONE);
            panel.action(R.string.door_proximity_check, view -> {
                checkMessage.setVisibility(android.view.View.VISIBLE);
                checkCalibration(binding, checkMessage, (Button) view);
            });
            panel.action(R.string.door_range_adjust, view -> adjustRange(binding, () -> show(device, scope, back)));
            if (DoorMotion.allowed(activity) && DoorStepService.supported(activity)) {
                panel.action(R.string.door_steps_title, view -> showStepMode(() -> show(device, scope, back)));
            }
            panel.action(R.string.door_proximity_disable, view -> {
                DoorProximity.disable(activity);
                show(device, scope, back);
            });
        }
        panel.action(R.string.door_proximity_scan, view -> start(device, scope, back));
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private void showStepMode(Runnable back) {
        activity.setPanelBack(back);
        var panel = new NordicPanel(activity, R.string.door_steps_title, true);
        panel.status().setText(R.string.door_steps_description);
        boolean enabled = DoorStepService.enabled(activity);
        panel.primaryAction(enabled ? R.string.door_steps_disable : R.string.door_steps_enable, view -> {
            DoorStepService.setEnabled(activity, !enabled);
            back.run();
        });
        if (enabled) {
            panel.action(R.string.door_steps_indicator_settings, view ->
                    activity.startActivity(DoorStepService.notificationSettings(activity)));
        }
        panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private record SignalMeasurements(DoorApproach approach, java.util.List<Integer> strengths, String name) {}

    private void checkCalibration(DoorProximity.Binding binding, TextView message, Button button) {
        readCalibratedSignal(binding, message, button, measurements -> {
            var approach = measurements.approach();
            int state = approach.fresh(android.os.SystemClock.elapsedRealtime())
                    ? R.string.door_proximity_near
                    : approach.lastReading() != 0 ? R.string.door_proximity_not_near
                    : R.string.door_proximity_calibrated_missing;
            message.setText(state);
        });
    }

    private void adjustRange(DoorProximity.Binding binding, Runnable back) {
        activity.setPanelBack(back);
        var panel = new NordicPanel(activity, R.string.door_range_adjust, true);
        panel.status().setText(activity.getString(R.string.door_range_current, binding.threshold()));
        var result = panel.status();
        result.setText(R.string.door_range_instructions);
        var nearby = new java.util.ArrayList<Integer>();
        var away = new java.util.ArrayList<Integer>();
        var measureNear = panel.action(R.string.door_range_measure_near, null);
        var measureAway = panel.action(R.string.door_range_measure_away, null);
        Button save = panel.primaryAction(R.string.door_range_save, view -> {
            var threshold = DoorRangeCalibration.threshold(nearby, away);
            if (threshold.isPresent() && DoorProximity.updateThreshold(activity, binding, threshold.getAsInt())) {
                result.setText(activity.getString(R.string.door_range_saved, threshold.getAsInt()));
                view.setEnabled(false);
            } else result.setText(R.string.door_proximity_unavailable);
        });
        save.setEnabled(false);
        measureAway.setEnabled(false);
        measureNear.setOnClickListener(view -> {
            save.setEnabled(false);
            measureAway.setEnabled(false);
            nearby.clear();
            away.clear();
            readCalibratedSignal(binding, result, measureNear, measurements -> {
                nearby.addAll(measurements.strengths());
                if (nearby.size() < 2) {
                    result.setText(R.string.door_range_insufficient);
                    return;
                }
                String name = measurements.name().isBlank()
                        ? activity.getString(R.string.door_proximity_device) : measurements.name();
                String suffix = binding.address().substring(binding.address().length() - 5);
                result.setText(activity.getString(R.string.door_range_near_result, name, suffix,
                        java.util.Collections.min(nearby)));
                measureAway.setEnabled(true);
            });
        });
        measureAway.setOnClickListener(view -> {
            save.setEnabled(false);
            if (nearby.size() < 2) return;
            readCalibratedSignal(binding, result, measureAway, measurements -> {
                away.clear();
                away.addAll(measurements.strengths());
                var threshold = DoorRangeCalibration.threshold(nearby, away);
                if (threshold.isEmpty()) {
                    result.setText(R.string.door_range_overlap);
                    return;
                }
                String distant = away.isEmpty() ? activity.getString(R.string.door_range_no_signal)
                        : activity.getString(R.string.door_range_dbm, java.util.Collections.max(away));
                result.setText(activity.getString(R.string.door_range_recommended, distant, threshold.getAsInt()));
                save.setEnabled(true);
            });
        });
        panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    @SuppressLint("MissingPermission")
    private void readCalibratedSignal(DoorProximity.Binding binding, TextView message, Button button,
                                      java.util.function.Consumer<SignalMeasurements> completed) {
        stop();
        scanner = DoorProximity.scanner(activity);
        if (scanner == null) {
            message.setText(R.string.door_proximity_bluetooth_needed);
            return;
        }
        calibrationCheck = button;
        button.setEnabled(false);
        message.setText(R.string.door_proximity_searching);
        class Calibration extends ScanCallback {
            private DoorApproach approach = DoorApproach.EMPTY;
            private final java.util.List<Integer> strengths = new java.util.ArrayList<>();
            private String name = "";

            @Override public void onScanResult(int type, ScanResult result) {
                activity.runOnUiThread(() -> {
                    if (callback != this || !message.isAttachedToWindow()
                            || !binding.address().equals(result.getDevice().getAddress())) return;
                    long sample = result.getTimestampNanos() / 1_000_000L;
                    if (sample <= approach.lastReading()) return;
                    int strength = result.getRssi();
                    strengths.add(strength);
                    approach = approach.sample(sample, strength, binding.threshold());
                    var record = result.getScanRecord();
                    if (record != null && record.getDeviceName() != null) name = record.getDeviceName();
                });
            }

            @Override public void onScanFailed(int code) {
                activity.runOnUiThread(() -> {
                    if (callback != this) return;
                    stop();
                    message.setText(R.string.door_proximity_unavailable);
                });
            }

            private void complete() {
                if (callback != this) return;
                stop();
                completed.accept(new SignalMeasurements(approach, java.util.List.copyOf(strengths), name));
            }
        }
        var check = new Calibration();
        callback = check;
        var filter = new ScanFilter.Builder().setDeviceAddress(binding.address()).build();
        var options = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        try {
            scanner.startScan(List.of(filter), options, check);
            handler.postDelayed(check::complete, SCAN_MS);
        } catch (IllegalStateException | SecurityException unavailable) {
            stop();
            message.setText(R.string.door_proximity_unavailable);
        }
    }

    private void start(HomeAssistant.Device device, String scope, Runnable back) {
        if (Build.VERSION.SDK_INT < 31) return;
        if (!activity.strongDoorBiometricAvailable()) {
            toast(R.string.door_biometric_needed);
            return;
        }
        if (!DoorProximity.scanPermission(activity) || !notificationsAllowed()) {
            var needed = new java.util.ArrayList<>(List.of(Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION));
            if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS);
            permissionResult = () -> {
                if (DoorProximity.scanPermission(activity) && notificationsAllowed()) start(device, scope, back);
                else showSystemSettings(device, scope, back);
            };
            permissions.launch(needed.toArray(new String[0]));
            return;
        }
        if (!DoorProximity.backgroundPermission(activity)) {
            showSystemSettings(device, scope, back);
            return;
        }
        if (!DoorMotion.allowed(activity)) {
            requestMotion(() -> {
                if (DoorMotion.allowed(activity)) start(device, scope, back);
                else show(device, scope, back);
            });
            return;
        }
        scan(device, scope, back);
    }

    private void requestMotion(Runnable complete) {
        if (Build.VERSION.SDK_INT < 29) return;
        permissionResult = () -> {
            DoorProximity.resumeScan(activity);
            complete.run();
        };
        permissions.launch(new String[]{Manifest.permission.ACTIVITY_RECOGNITION});
    }

    void showMotionPermission(Runnable complete) {
        var dialog = new android.app.Dialog(activity);
        var panel = new NordicPanel(activity, R.string.door_motion_permission_title, true);
        boolean granted = DoorMotion.allowed(activity);
        panel.status().setText(granted ? R.string.door_motion_granted : R.string.door_motion_permission);
        if (!granted) {
            panel.primaryAction(R.string.door_motion_allow, view -> {
                dialog.dismiss();
                requestMotion(complete);
            });
        }
        panel.action(R.string.door_proximity_settings, view -> activity.startActivity(new Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", activity.getPackageName(), null))));
        panel.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        panel.showCompactDialog(dialog);
    }

    private boolean notificationsAllowed() {
        return DoorProximity.notificationsAllowed(activity);
    }

    private void showSystemSettings(HomeAssistant.Device device, String scope, Runnable back) {
        Runnable returnToSetup = () -> show(device, scope, back);
        activity.setPanelBack(returnToSetup);
        var panel = new NordicPanel(activity, R.string.door_proximity_title, true);
        panel.status().setText(R.string.door_proximity_permissions);
        panel.action(R.string.door_proximity_settings, view -> activity.startActivity(new Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", activity.getPackageName(), null))));
        panel.action(R.string.door_proximity_retry, view -> {
            if (DoorProximity.backgroundPermission(activity) && notificationsAllowed()) start(device, scope, back);
            else toast(R.string.door_proximity_permissions);
        });
        panel.action(R.string.setup_guide_back, view -> returnToSetup.run());
        panel.show();
    }

    @SuppressLint("MissingPermission")
    private void scan(HomeAssistant.Device device, String scope, Runnable back) {
        stop();
        scanner = DoorProximity.scanner(activity);
        if (scanner == null) {
            toast(R.string.door_proximity_bluetooth_needed);
            return;
        }
        Runnable returnToSetup = () -> show(device, scope, back);
        activity.setPanelBack(returnToSetup);
        var panel = new NordicPanel(activity, R.string.door_proximity_title, true);
        var message = panel.status();
        message.setText(R.string.door_proximity_searching);
        var quit = panel.action(R.string.setup_guide_back, view -> returnToSetup.run());
        panel.show();

        var candidates = new HashMap<String, Candidate>();
        callback = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult result) {
                activity.runOnUiThread(() -> {
                    if (callback != this || !message.isAttachedToWindow()) return;
                    String address = result.getDevice().getAddress();
                    var record = result.getScanRecord();
                    String name = record == null ? null : record.getDeviceName();
                    int rssi = result.getRssi();
                    candidates.compute(address, (key, current) -> current == null
                            ? new Candidate(address, name, rssi, 1) : current.update(name, rssi));
                });
            }

            @Override public void onScanFailed(int code) {
                activity.runOnUiThread(() -> {
                    if (callback != this) return;
                    stop();
                    message.setText(R.string.door_proximity_unavailable);
                });
            }
        };
        try {
            scanner.startScan(List.of(), new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build(), callback);
        } catch (IllegalStateException | SecurityException unavailable) {
            stop();
            message.setText(R.string.door_proximity_unavailable);
            return;
        }
        var started = callback;
        handler.postDelayed(() -> {
            if (callback != started) return;
            stop();
            if (!message.isAttachedToWindow()) return;
            var choices = candidates.values().stream().sorted(Comparator.comparingInt(Candidate::strength).reversed())
                    .limit(CANDIDATE_LIMIT).collect(java.util.stream.Collectors.toList());
            int retained = choices.stream().noneMatch(candidate -> candidate.samples() >= 2 && candidate.strength() >= -65)
                    ? R.string.door_proximity_no_results : R.string.door_proximity_choose;
            message.setText(retained);
            panel.content.removeView(quit);
            for (var candidate : choices) {
                var choose = panel.action(R.string.door_proximity_device, view -> confirm(device, scope, candidate, back));
                String suffix = candidate.address().substring(candidate.address().length() - 5);
                choose.setEnabled(candidate.samples() >= 2 && candidate.strength() >= -65);
                choose.setText(activity.getString(R.string.door_proximity_candidate,
                        candidate.name() == null || candidate.name().isBlank()
                                ? activity.getString(R.string.door_proximity_device) : candidate.name(),
                        suffix, candidate.strength()));
            }
            panel.action(R.string.door_proximity_retry, view -> scan(device, scope, back));
            panel.content.addView(quit);
        }, SCAN_MS);
    }

    private void confirm(HomeAssistant.Device device, String scope, Candidate candidate, Runnable back) {
        Runnable returnToSetup = () -> show(device, scope, back);
        activity.setPanelBack(returnToSetup);
        var panel = new NordicPanel(activity, R.string.door_proximity_title, true);
        panel.status().setText(activity.getString(R.string.door_proximity_confirm, device.label()));
        panel.action(R.string.door_proximity_activate, view -> {
            if (!scope.equals(activity.dashboardScope())) return;
            int threshold = candidate.strength() - 3;
            if (DoorProximity.configure(activity,
                    new DoorProximity.Binding(scope, device.id(), device.label(), candidate.address(), threshold))) {
                activity.refreshDoorArrival();
                returnToSetup.run();
            } else toast(R.string.door_proximity_unavailable);
        });
        panel.action(R.string.setup_guide_back, view -> returnToSetup.run());
        panel.show();
    }

    @SuppressLint("MissingPermission")
    void stop() {
        handler.removeCallbacksAndMessages(null);
        if (calibrationCheck != null) calibrationCheck.setEnabled(true);
        calibrationCheck = null;
        var active = callback;
        callback = null;
        if (scanner != null && active != null) {
            try {
                scanner.stopScan(active);
            } catch (IllegalStateException | SecurityException unavailable) {
                // A disabled adapter or revoked permission already prevents delivery.
            }
        }
        scanner = null;
    }

    private void toast(int message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }
}
