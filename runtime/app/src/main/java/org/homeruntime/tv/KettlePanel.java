package org.homeruntime.tv;

import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.NumberFormat;
import java.util.EnumMap;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

final class KettlePanel {
    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final HomeAssistant.Device device;
    private final Executor worker;
    private final BooleanSupplier connected;
    private final boolean quickHome;
    private final Dialog dialog;
    private final NordicPanel panel;
    private final TextView temperature;
    private final TextView telemetry;
    private final TextView status;
    private final EnumMap<Kettle.Control, Button> buttons = new EnumMap<>(Kettle.Control.class);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = () -> load(null, null);
    private Kettle kettle;
    private boolean busy;

    KettlePanel(HomeActivity activity, HomeAssistant connection, HomeAssistant.Device device, Executor worker,
                BooleanSupplier connected, boolean quickHome) {
        this.activity = activity;
        this.connection = connection;
        this.device = device;
        this.worker = worker;
        this.connected = connected;
        this.quickHome = quickHome;
        kettle = device.kettle();
        dialog = new Dialog(activity);
        panel = new NordicPanel(activity, R.string.kettle_title, true, quickHome);
        if (!device.label().isBlank()) panel.heading.setText(device.label());
        temperature = panel.status();
        temperature.setTextSize(32);
        telemetry = panel.status();
        var note = panel.status();
        note.setText(R.string.kettle_physical_start);
        status = panel.status();
        status.setVisibility(android.view.View.GONE);
        for (var control : Kettle.Control.values()) {
            if (control == Kettle.Control.BLE_PAUSE || control == Kettle.Control.DUMP_CHARACTERISTICS) continue;
            if (!control.domain.equals("sensor")) addControl(panel.content, control);
        }
        var advanced = new LinearLayout(activity);
        advanced.setOrientation(LinearLayout.VERTICAL);
        addControl(advanced, Kettle.Control.BLE_PAUSE);
        addControl(advanced, Kettle.Control.DUMP_CHARACTERISTICS);
        if (advanced.getChildCount() != 0) {
            advanced.setVisibility(android.view.View.GONE);
            panel.compactAction(panel.content, R.string.kettle_advanced, view -> {
                advanced.setVisibility(advanced.isShown() ? android.view.View.GONE : android.view.View.VISIBLE);
                panel.resizeCompactDialog(dialog);
            });
            panel.content.addView(advanced);
        }
        panel.compactAction(panel.content, R.string.setup_guide_back, view -> dialog.dismiss());
        dialog.setOnDismissListener(ignored -> handler.removeCallbacks(poll));
    }

    void show() {
        render();
        panel.showCompactDialog(dialog);
        load(null, null);
    }

    private void addControl(LinearLayout container, Kettle.Control control) {
        if (!kettle.entities().containsKey(control)) return;
        buttons.put(control, panel.compactAction(container, control.label, view -> choose(control)));
    }

    private void load(Kettle.Control control, Object value) {
        if (busy || !dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
        handler.removeCallbacks(poll);
        busy = true;
        if (control != null) message(R.string.kettle_sending);
        worker.execute(() -> {
            boolean sent = false;
            Kettle latest = null;
            try {
                if (control != null) {
                    connection.changeKettle(device.id(), control, value);
                    sent = true;
                }
                latest = connection.readKettle(device.id());
            } catch (Exception ignored) {
                // Keep the last reading visible and prevent writes until the next successful read.
            }
            boolean accepted = sent;
            Kettle observation = latest;
            activity.runOnUiThread(() -> {
                busy = false;
                if (!dialog.isShowing() || activity.isDestroyed()) return;
                if (!connected.getAsBoolean()) {
                    dialog.dismiss();
                    return;
                }
                if (observation != null) kettle = observation;
                render();
                if (observation == null) {
                    buttons.values().forEach(button -> button.setEnabled(false));
                    message(accepted ? R.string.kettle_sent
                            : control == null ? R.string.kettle_read_error : R.string.kettle_write_error);
                } else if (control != null) {
                    message(accepted ? R.string.kettle_sent : R.string.kettle_read_error);
                } else if (status.getText().toString().equals(activity.getString(R.string.kettle_read_error))) {
                    status.setVisibility(android.view.View.GONE);
                    panel.resizeCompactDialog(dialog);
                }
                handler.postDelayed(poll, 12_000);
            });
        });
    }

    private void message(int message) {
        status.setText(message);
        status.setVisibility(android.view.View.VISIBLE);
        panel.resizeCompactDialog(dialog);
    }

    private void render() {
        temperature.setText(display(activity, kettle.entities().get(Kettle.Control.CURRENT_TEMPERATURE)));
        var lines = new java.util.ArrayList<String>();
        for (var control : new Kettle.Control[]{Kettle.Control.ACTION, Kettle.Control.MODE,
                Kettle.Control.TARGET_TEMPERATURE, Kettle.Control.KEEP_WARM_ELAPSED}) {
            var entity = kettle.entities().get(control);
            if (entity != null) lines.add(activity.getString(control.label) + " · " + display(activity, entity));
        }
        telemetry.setText(String.join("\n", lines));
        buttons.forEach((control, button) -> {
            var entity = kettle.entities().get(control);
            String label = activity.getString(control.label);
            boolean push = control.domain.equals("button");
            button.setText(entity == null || push ? label : label + " · " + display(activity, entity));
            button.setEnabled(entity != null && !"unavailable".equals(entity.optString("state"))
                    && (push || control.domain.equals("select") || Kettle.available(entity)));
        });
    }

    private void choose(Kettle.Control control) {
        if (busy) return;
        var entity = kettle.entities().get(control);
        if (entity == null) return;
        switch (control.domain) {
            case "switch" -> load(control, "off".equals(entity.optString("state")));
            case "button" -> load(control, null);
            case "select", "number" -> openEditor(control, entity);
        }
    }

    private void openEditor(Kettle.Control control, JSONObject entity) {
        handler.removeCallbacks(poll);
        var editor = new Dialog(activity);
        editor.setOnDismissListener(ignored -> handler.postDelayed(poll, 12_000));
        var options = new NordicPanel(activity, control.label, true, quickHome);
        if (control.domain.equals("select")) {
            var choices = Kettle.attributes(entity).optJSONArray("options");
            if (choices != null) for (int i = 0; i < choices.length(); i++) {
                String option = choices.optString(i);
                if (option.isEmpty()) continue;
                options.categoryRow(options.content, stateLabel(activity, option), view -> {
                    editor.dismiss();
                    load(control, option);
                });
            }
        } else {
            var attributes = Kettle.attributes(entity);
            double step = attributes.optDouble("step");
            double[] draft = {entity.optDouble("state")};
            String unit = attributes.optString("unit_of_measurement");
            var reading = options.status();
            reading.setTextSize(26);
            var row = new LinearLayout(activity);
            options.content.addView(row);
            var lower = options.compactAction(row, R.string.kettle_decrease, view -> {});
            var raise = options.compactAction(row, R.string.kettle_increase, view -> {});
            Runnable update = () -> {
                reading.setText(number(draft[0], unit));
                lower.setEnabled(Kettle.validNumber(entity, draft[0] - step));
                raise.setEnabled(Kettle.validNumber(entity, draft[0] + step));
            };
            lower.setOnClickListener(view -> {
                draft[0] -= step;
                update.run();
                if (!lower.isEnabled()) raise.requestFocus();
            });
            raise.setOnClickListener(view -> {
                draft[0] += step;
                update.run();
                if (!raise.isEnabled()) lower.requestFocus();
            });
            update.run();
            var save = options.compactAction(options.content, R.string.kettle_apply, view -> {
                editor.dismiss();
                load(control, draft[0]);
            });
            save.setEnabled(Kettle.validNumber(entity, draft[0]));
        }
        options.compactAction(options.content, R.string.setup_guide_back, view -> editor.dismiss());
        options.showCompactDialog(editor);
    }

    static String display(android.content.Context activity, JSONObject entity) {
        if (entity == null || !Kettle.available(entity)) return activity.getString(R.string.home_tile_unavailable);
        String unit = Kettle.attributes(entity).optString("unit_of_measurement");
        if (!unit.isBlank() && Double.isFinite(entity.optDouble("state"))) return number(entity.optDouble("state"), unit);
        return stateLabel(activity, entity.optString("state"));
    }

    private static String number(double value, String unit) {
        var format = NumberFormat.getNumberInstance();
        format.setMaximumFractionDigits(2);
        return format.format(value) + (unit.isBlank() ? "" : " " + unit);
    }

    private static String stateLabel(android.content.Context activity, String value) {
        int label = switch (value) {
            case "idle" -> R.string.kettle_idle;
            case "heating" -> R.string.kettle_heating;
            case "cooling" -> R.string.kettle_cooling;
            case "keep_warm" -> R.string.kettle_warming;
            case "boil" -> R.string.kettle_boiling;
            case "none" -> R.string.kettle_no_mode;
            case "cool_down" -> R.string.kettle_cool_down;
            case "warm_up" -> R.string.kettle_warm_up;
            case "p90" -> R.string.kettle_preset_90;
            case "p80" -> R.string.kettle_preset_80;
            case "p70" -> R.string.kettle_preset_70;
            case "p50" -> R.string.kettle_preset_50;
            case "p40" -> R.string.kettle_preset_40;
            case "on", "off" -> HomeActivity.deviceState(value);
            default -> 0;
        };
        return label == 0 ? value : activity.getString(label);
    }
}
