package org.homeruntime.tv;

import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import java.util.EnumMap;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class RobotPanel {
    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final HomeAssistant.Device device;
    private final Executor worker;
    private final BooleanSupplier connected;
    private final boolean quickHome;
    private final Runnable changed;
    private final Consumer<HomeAssistant.Camera> openCamera;
    private final Dialog dialog;
    private final NordicPanel panel;
    private final TextView state;
    private final TextView battery;
    private final TextView feedback;
    private final Button details;
    private final EnumMap<RobotVacuum.Command, Button> commands = new EnumMap<>(RobotVacuum.Command.class);
    private RobotVacuum.Details observation;
    private boolean busy;
    private Dialog childDialog;
    private int commandGeneration;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::pollState;

    RobotPanel(HomeActivity activity, HomeAssistant connection, HomeAssistant.Device device, Executor worker,
               BooleanSupplier connected, boolean quickHome, Runnable changed,
               Consumer<HomeAssistant.Camera> openCamera) {
        this.activity = activity;
        this.connection = connection;
        this.device = device;
        this.worker = worker;
        this.connected = connected;
        this.quickHome = quickHome;
        this.changed = changed;
        this.openCamera = openCamera;
        dialog = new Dialog(activity);
        panel = new NordicPanel(activity, R.string.robot_title, true, quickHome);
        panel.heading.setText(device.label());
        state = panel.status();
        state.setTextSize(24);
        state.setText(RobotVacuum.stateLabel(device.state()));
        battery = panel.status();
        battery.setTextSize(15);
        feedback = panel.status();
        feedback.setTextSize(14);
        for (var command : RobotVacuum.Command.values()) {
            commands.put(command, panel.compactAction(panel.content, command.label, view -> choose(command)));
        }
        details = panel.compactAction(panel.content, R.string.robot_details, view -> showDetails());
        panel.compactAction(panel.content, R.string.setup_guide_back, view -> dialog.dismiss());
        dialog.setOnDismissListener(ignored -> handler.removeCallbacks(poll));
    }

    void show() {
        render();
        panel.showCompactDialog(dialog);
        load(null, null);
    }

    private void choose(RobotVacuum.Command command) {
        if (busy || observation == null) return;
        if (command != RobotVacuum.Command.FAN) {
            load(command, null);
            return;
        }
        var picker = new Dialog(activity);
        var options = new NordicPanel(activity, R.string.robot_fan, true, quickHome);
        for (String speed : RobotVacuum.fanSpeeds(observation.state())) {
            options.categoryRow(options.content, speed, view -> {
                picker.dismiss();
                load(command, speed);
            });
        }
        options.compactAction(options.content, R.string.setup_guide_back, view -> picker.dismiss());
        childDialog = picker;
        options.showCompactDialog(picker);
    }

    private void showDetails() {
        if (observation == null) return;
        var dialog = new Dialog(activity);
        var options = new NordicPanel(activity, R.string.robot_details, false, quickHome);
        for (var entity : observation.linked()) {
            String id = entity.optString("entity_id");
            String label = RobotVacuum.label(entity);
            if (HomeAssistant.isCamera(id) && !"unavailable".equals(entity.optString("state"))
                    && !"unknown".equals(entity.optString("state"))) {
                options.categoryRow(options.content, label, view -> {
                    dialog.dismiss();
                    openCamera.accept(new HomeAssistant.Camera(id, label, true));
                });
            } else {
                var value = options.status();
                value.setTextSize(15);
                value.setText(activity.getString(R.string.robot_detail_value, label, RobotVacuum.reading(activity, entity)));
            }
        }
        options.compactAction(options.content, R.string.setup_guide_back, view -> dialog.dismiss());
        childDialog = dialog;
        options.showCompactDialog(dialog);
    }

    private void load(RobotVacuum.Command command, String speed) {
        if (busy || !connected.getAsBoolean()) return;
        handler.removeCallbacks(poll);
        commandGeneration++;
        busy = true;
        setFeedback(R.string.robot_loading);
        render();
        worker.execute(() -> {
            RobotVacuum.Details updated = null;
            boolean sent = false;
            try {
                if (command != null) {
                    connection.controlRobot(device.id(), command, speed);
                    sent = true;
                }
                updated = connection.robotDetails(device.id());
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // A failed command is never repeated automatically.
            }
            var latest = updated;
            boolean accepted = sent;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || !connected.getAsBoolean()) return;
                if (accepted) changed.run();
                if (!dialog.isShowing()) return;
                busy = false;
                observation = latest;
                setFeedback(latest != null ? 0 : command != null && !accepted
                        ? R.string.robot_command_error : R.string.robot_read_error);
                render();
                handler.postDelayed(poll, accepted ? 1_500 : 8_000);
            });
        });
    }

    private void pollState() {
        if (busy || !dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
        if (childDialog != null && childDialog.isShowing()) {
            handler.postDelayed(poll, 8_000);
            return;
        }
        if (observation == null) {
            load(null, null);
            return;
        }
        int generation = commandGeneration;
        worker.execute(() -> {
            org.json.JSONObject latest = null;
            try {
                latest = connection.robotState(device.id());
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // A failed state read disables writes until a fresh observation is available.
            }
            var current = latest;
            activity.runOnUiThread(() -> {
                if (generation != commandGeneration || !dialog.isShowing() || activity.isDestroyed()
                        || !connected.getAsBoolean()) return;
                observation = current == null ? null : new RobotVacuum.Details(current, observation.linked());
                setFeedback(current == null ? R.string.robot_read_error : 0);
                render();
                handler.postDelayed(poll, 8_000);
            });
        });
    }

    private void setFeedback(int message) {
        if (message != 0) feedback.setText(message);
        feedback.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
    }

    private void render() {
        var current = observation == null ? null : observation.state();
        if (current != null) {
            NordicPanel.updateText(state, activity.getText(RobotVacuum.stateLabel(current.optString("state"))));
        }
        String charge = observation == null ? "" : observation.battery();
        battery.setVisibility(charge.isEmpty() ? View.GONE : View.VISIBLE);
        if (!charge.isEmpty()) NordicPanel.updateText(battery, activity.getString(R.string.robot_battery, charge));
        commands.forEach((command, button) -> {
            boolean supported = current != null && command.supported(current);
            if (supported && command == RobotVacuum.Command.FAN && RobotVacuum.fanSpeeds(current).isEmpty()) {
                supported = false;
            }
            button.setVisibility(supported ? View.VISIBLE : View.GONE);
            button.setEnabled(supported && !busy && command.available(current));
        });
        details.setVisibility(observation == null || observation.linked().isEmpty() ? View.GONE : View.VISIBLE);
        details.setEnabled(!busy);
        panel.resizeCompactDialog(dialog);
    }
}
