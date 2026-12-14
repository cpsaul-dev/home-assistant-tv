package org.homeruntime.tv;

import android.app.Dialog;
import android.app.TimePickerDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.json.JSONException;
import org.json.JSONObject;

final class RobotToolsPanel {
    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final HomeAssistant.Device device;
    private final Executor worker;
    private final BooleanSupplier connected;

    RobotToolsPanel(HomeActivity activity, HomeAssistant connection, HomeAssistant.Device device,
                    Executor worker, BooleanSupplier connected) {
        this.activity = activity;
        this.connection = connection;
        this.device = device;
        this.worker = worker;
        this.connected = connected;
    }

    void openSchedule(Runnable closed) {
        var dialog = new Dialog(activity);
        var panel = new NordicPanel(activity, R.string.robot_schedule, true);
        var status = panel.status();
        status.setText(R.string.robot_loading);
        addBack(panel, dialog);
        dialog.setOnDismissListener(ignored -> closed.run());
        panel.showCompactDialog(dialog);
        worker.execute(() -> {
            try {
                var config = connection.robotScheduleConfig(device.id());
                var schedule = config == null ? null : RobotSchedule.read(config, device.id());
                if (schedule != null) {
                    var saved = schedule;
                    for (var entry : connection.automationCatalog()) {
                        if (RobotSchedule.id(device.id()).equals(entry.configId())
                                && ("on".equals(entry.state()) || "off".equals(entry.state()))) {
                            schedule = new RobotSchedule(saved.time(), saved.days(), "on".equals(entry.state()));
                            break;
                        }
                    }
                }
                var existing = schedule;
                activity.runOnUiThread(() -> {
                    if (!active(dialog)) return;
                    panel.content.removeViews(1, panel.content.getChildCount() - 1);
                    editSchedule(panel, dialog, config, existing);
                });
            } catch (IOException | JSONException failure) {
                showError(panel, dialog, status, R.string.robot_schedule_error);
            }
        });
    }

    private void editSchedule(NordicPanel panel, Dialog dialog, JSONObject original, RobotSchedule existing) {
        var hint = panel.status();
        hint.setTextSize(13);
        hint.setText(R.string.robot_schedule_hint);

        var enabled = new CheckBox(activity);
        enabled.setText(R.string.robot_schedule_enabled);
        enabled.setChecked(existing == null || existing.enabled());
        enabled.setMinHeight(dp(48));
        panel.content.addView(enabled);

        var time = new LocalTime[]{existing == null ? LocalTime.of(9, 0) : existing.time()};
        var clock = panel.compactAction(panel.content, 0, view -> new TimePickerDialog(activity,
                (picker, hour, minute) -> {
                    if (!active(dialog)) return;
                    time[0] = LocalTime.of(hour, minute);
                    ((TextView) view).setText(timeLabel(time[0]));
                }, time[0].getHour(), time[0].getMinute(),
                android.text.format.DateFormat.is24HourFormat(activity)).show());
        clock.setText(timeLabel(time[0]));

        var weekdays = new ArrayList<CheckBox>();
        var locale = activity.getResources().getConfiguration().getLocales().get(0);
        for (int first : new int[]{0, 4}) {
            var row = new LinearLayout(activity);
            row.setBaselineAligned(false);
            panel.content.addView(row);
            for (int i = first; i < Math.min(first + 4, RobotSchedule.WEEK.size()); i++) {
                var day = DayOfWeek.of(i + 1);
                var check = new CheckBox(activity);
                check.setText(day.getDisplayName(TextStyle.SHORT, locale));
                check.setContentDescription(day.getDisplayName(TextStyle.FULL, locale));
                check.setChecked(existing == null || existing.days().contains(RobotSchedule.WEEK.get(i)));
                check.setMinHeight(dp(48));
                row.addView(check, new LinearLayout.LayoutParams(0, -2, 1));
                weekdays.add(check);
            }
            if (first == 4) row.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
        }

        var feedback = panel.status();
        feedback.setTextSize(13);
        feedback.setVisibility(View.GONE);
        panel.compactAction(panel.content, R.string.robot_schedule_save, button -> {
            var days = new ArrayList<String>();
            for (int i = 0; i < weekdays.size(); i++) {
                if (weekdays.get(i).isChecked()) days.add(RobotSchedule.WEEK.get(i));
            }
            feedback.setVisibility(View.VISIBLE);
            if (days.isEmpty()) {
                feedback.setText(R.string.robot_schedule_choose_days);
                panel.resizeCompactDialog(dialog);
                return;
            }
            var draft = new RobotSchedule(time[0], days, enabled.isChecked());
            button.setEnabled(false);
            feedback.setText(R.string.robot_loading);
            panel.resizeCompactDialog(dialog);
            worker.execute(() -> {
                int message;
                try {
                    var current = connection.robotScheduleConfig(device.id());
                    if (!Objects.equals(serialized(original), serialized(current))) {
                        message = R.string.robot_schedule_changed;
                    } else {
                        var config = current == null
                                ? draft.config(device.id(), activity.getString(R.string.robot_schedule_alias, device.label()))
                                : current;
                        if (current != null) draft.update(config);
                        if (!connected.getAsBoolean()) throw new IOException("Home Assistant connection changed");
                        connection.saveAutomation(RobotSchedule.id(device.id()), config);
                        message = R.string.robot_schedule_saved;
                    }
                } catch (IOException | JSONException failure) {
                    message = R.string.robot_schedule_error;
                }
                int result = message;
                activity.runOnUiThread(() -> {
                    if (!active(dialog)) return;
                    if (result == R.string.robot_schedule_saved) {
                        android.widget.Toast.makeText(activity, result, android.widget.Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                        return;
                    }
                    feedback.setText(result);
                    button.setEnabled(result == R.string.robot_schedule_error);
                    panel.resizeCompactDialog(dialog);
                });
            });
        });
        addBack(panel, dialog);
        panel.resizeCompactDialog(dialog);
    }

    void openMaps(Runnable closed) {
        var dialog = new Dialog(activity);
        var panel = new NordicPanel(activity, R.string.robot_maps_history, true);
        var status = panel.status();
        status.setText(R.string.robot_loading);
        addBack(panel, dialog);
        dialog.setOnDismissListener(ignored -> closed.run());
        panel.showCompactDialog(dialog);
        worker.execute(() -> {
            try {
                var details = connection.robotDetails(device.id());
                var camera = details.dreame() ? details.settings().get("map") : null;
                var history = details.dreame() ? details.settings().get("cleaning_history") : null;
                var runs = RobotCleaningHistory.read(camera, history);
                activity.runOnUiThread(() -> {
                    if (!active(dialog)) return;
                    panel.content.removeViews(1, panel.content.getChildCount() - 1);
                    if (camera != null) {
                        panel.compactAction(panel.content, R.string.robot_current_map,
                                view -> openMap(camera, null));
                    }
                    var heading = panel.status();
                    heading.setText(runs.isEmpty()
                            ? camera == null && history == null ? R.string.robot_maps_unavailable : R.string.robot_history_empty
                            : R.string.robot_cleaning_history);
                    heading.setTextSize(14);
                    if (!runs.isEmpty()) showRuns(panel, camera, runs);
                    addBack(panel, dialog);
                    panel.resizeCompactDialog(dialog);
                });
            } catch (IOException | JSONException failure) {
                showError(panel, dialog, status, R.string.robot_read_error);
            }
        });
    }

    private void showRuns(NordicPanel panel, JSONObject camera, List<RobotCleaningHistory.Run> runs) {
        var dates = android.text.format.DateFormat.getMediumDateFormat(activity);
        var hours = android.text.format.DateFormat.getTimeFormat(activity);
        for (var run : runs) {
            var date = new Date(run.timestamp() * 1_000);
            var fields = new ArrayList<String>();
            if (!run.area().isBlank()) fields.add(run.area());
            if (!run.duration().isBlank()) fields.add(run.duration());
            if (run.completed() != null) fields.add(activity.getString(run.completed()
                    ? R.string.robot_cleaning_completed : R.string.robot_cleaning_interrupted));
            var title = dates.format(date) + " · " + hours.format(date);
            String summary = fields.isEmpty() ? title : title + "\n" + String.join(" · ", fields);
            if (camera != null && run.mapIndex() > 0) {
                var button = panel.compactAction(panel.content, 0, view -> openMap(camera, run));
                button.setText(summary);
            } else {
                var reading = panel.status();
                reading.setTextSize(14);
                reading.setText(summary);
            }
        }
    }

    private void openMap(JSONObject camera, RobotCleaningHistory.Run run) {
        var dialog = new Dialog(activity);
        var panel = new NordicPanel(activity, run == null ? R.string.robot_current_map : R.string.robot_run_map, true);
        var status = panel.status();
        status.setText(R.string.robot_loading);
        var image = new ImageView(activity);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setMaxHeight(dp(420));
        image.setContentDescription(panel.heading.getText());
        image.setVisibility(View.GONE);
        panel.content.addView(image, new LinearLayout.LayoutParams(-1, -2));
        addBack(panel, dialog);
        panel.showCompactDialog(dialog);
        worker.execute(() -> {
            try {
                var bitmap = decodeMap(connection.robotMap(camera, run));
                if (bitmap == null) throw new IOException("Invalid vacuum map image");
                activity.runOnUiThread(() -> {
                    if (!active(dialog)) return;
                    status.setVisibility(View.GONE);
                    image.setImageBitmap(bitmap);
                    image.setVisibility(View.VISIBLE);
                    panel.resizeCompactDialog(dialog);
                });
            } catch (IOException | JSONException failure) {
                showError(panel, dialog, status, R.string.robot_map_error);
            }
        });
    }

    private static Bitmap decodeMap(byte[] bytes) {
        var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0) return null;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 2048) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private CharSequence timeLabel(LocalTime time) {
        var format = android.text.format.DateFormat.is24HourFormat(activity)
                ? java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                : java.time.format.DateTimeFormatter.ofPattern("h:mm a");
        return activity.getString(R.string.robot_schedule_time, time.format(format));
    }

    private void showError(NordicPanel panel, Dialog dialog, TextView status, int message) {
        activity.runOnUiThread(() -> {
            if (!active(dialog)) return;
            status.setText(message);
            panel.resizeCompactDialog(dialog);
        });
    }

    private static String serialized(JSONObject config) {
        return config == null ? null : config.toString();
    }

    private void addBack(NordicPanel panel, Dialog dialog) {
        panel.compactAction(panel.content, R.string.setup_guide_back, view -> dialog.dismiss());
    }

    private boolean active(Dialog dialog) {
        return dialog.isShowing() && !activity.isDestroyed() && connected.getAsBoolean();
    }

    private int dp(int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
    }
}
