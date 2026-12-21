package org.homeruntime.tv;

import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Button;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.NumberFormat;
import java.util.LinkedHashMap;
import java.util.Map;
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
    private final EnumMap<Kettle.Control, Integer> labels = new EnumMap<>(Kettle.Control.class);
    private final TextView status;
    private final EnumMap<Kettle.Control, Button> buttons = new EnumMap<>(Kettle.Control.class);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = () -> load(null, null);
    private record Confirmation(Object value, long deadline) {}

    private final KettleSheet sheet;
    private final Map<Kettle.Control, Object> pending = new LinkedHashMap<>();
    private final Map<Kettle.Control, Confirmation> confirming = new EnumMap<>(Kettle.Control.class);
    private Kettle.Control sendingControl;
    private Object sendingValue;
    private boolean responding;
    private Kettle kettle;
    private boolean busy;
    // Hogar does not poll the kettle over Bluetooth: opening its card asks for one fresh reading.
    private boolean refreshed;

    KettlePanel(HomeActivity activity, HomeAssistant connection, HomeAssistant.Device device, Executor worker,
                BooleanSupplier connected, boolean quickHome) {
        this.activity = activity;
        this.connection = connection;
        this.device = device;
        this.worker = worker;
        this.connected = connected;
        this.quickHome = quickHome;
        kettle = device.kettle();
        boolean fullPage = activity.isPhoneClient() && !quickHome;
        dialog = new CardReturn(activity, activity, device.id(), fullPage);
        var configuration = activity.getResources().getConfiguration();
        boolean touchLayout = !quickHome
                && (configuration.uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK)
                    != android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
        if (touchLayout) {
            sheet = new KettleSheet(activity, dialog, fullPage, device.label(), this::changeSetting);
            panel = null;
            temperature = null;
            telemetry = null;
            status = null;
        } else {
            sheet = null;
            panel = new NordicPanel(activity, R.string.kettle_title, true, quickHome);
            if (!device.label().isBlank()) panel.heading.setText(device.label());
            temperature = panel.status();
            temperature.setTextSize(48);
            temperature.setTypeface(android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL));
            telemetry = panel.status();
            telemetry.setTextSize(14);
            status = panel.status();
            status.setVisibility(View.GONE);
            addPair(Kettle.Control.KEEP_WARM_TEMPERATURE, Kettle.Control.KEEP_WARM_TIME_LIMIT);
            addPair(Kettle.Control.PRESET, Kettle.Control.KEEP_WARM_TYPE);
            addControl(controlRow(), Kettle.Control.TURN_OFF_AFTER_BOIL, R.string.kettle_short_auto_off);
            panel.compactAction(panel.content, R.string.setup_guide_back, view -> dialog.dismiss());
        }
        dialog.setOnDismissListener(ignored -> {
            handler.removeCallbacks(poll);
            pending.clear();
            if (sheet != null) sheet.cancelEdits();
        });
    }

    void show() {
        if (sheet != null) {
            renderSheet(false);
            sheet.show();
        } else {
            render();
            message(R.string.kettle_sheet_checking);
            panel.showCompactDialog(dialog);
        }
        load(null, null);
    }

    private void changeSetting(Kettle.Control control, Object value) {
        if (!responding || !dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
        pending.put(control, value);
        renderSheet(true);
        sendNext();
    }

    private void sendNext() {
        if (busy || pending.isEmpty()) return;
        var next = pending.entrySet().iterator().next();
        var control = next.getKey();
        var value = pending.remove(control);
        load(control, value);
    }

    private void renderSheet(boolean hasRead) {
        var desired = new EnumMap<Kettle.Control, Object>(Kettle.Control.class);
        confirming.forEach((control, confirmation) -> desired.put(control, confirmation.value()));
        if (sendingControl != null) desired.put(sendingControl, sendingValue);
        desired.putAll(pending);
        sheet.render(kettle, responding, hasRead, desired);
    }

    private LinearLayout controlRow() {
        var row = new NordicPanel.EqualHeightRow(activity);
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.bottomMargin = Math.round(6 * activity.getResources().getDisplayMetrics().density);
        panel.content.addView(row, placement);
        return row;
    }

    private void addPair(Kettle.Control first, Kettle.Control second) {
        if (!kettle.entities().containsKey(first) && !kettle.entities().containsKey(second)) return;
        var row = controlRow();
        addControl(row, first, first == Kettle.Control.PRESET ? R.string.kettle_short_preset : R.string.kettle_short_temperature);
        addControl(row, second, second == Kettle.Control.KEEP_WARM_TYPE ? R.string.kettle_mode : R.string.kettle_short_duration);
    }

    private void addControl(LinearLayout container, Kettle.Control control, int label) {
        if (!kettle.entities().containsKey(control)) return;
        var button = panel.compactAction(container, label, view -> choose(control));
        button.setSingleLine(false);
        labels.put(control, label);
        buttons.put(control, button);
    }

    private Button presetOption(NordicPanel options, String choice, View.OnClickListener selected) {
        var button = options.compactAction(options.content, 0, selected);
        var preset = Kettle.Preset.forOption(choice);
        int icon = preset == null ? 0 : preset.icon;
        int use = preset == null ? 0 : preset.label;
        if (icon != 0) options.presetIcon(button, icon);
        String label = stateLabel(activity, choice);
        button.setText(use == 0 ? label
                : activity.getString(R.string.kettle_preset_with_use, label, activity.getString(use)));
        button.setSingleLine(false);
        return button;
    }

    private void load(Kettle.Control control, Object value) {
        if (busy || !dialog.isShowing() || activity.isDestroyed()) return;
        if (!connected.getAsBoolean()) {
            if (sheet != null) finishSheetRequest(control, false, null);
            return;
        }
        handler.removeCallbacks(poll);
        busy = true;
        if (control != null) {
            if (sheet == null) message(R.string.kettle_sending);
            else sheet.message(0);
        }
        sendingControl = control;
        sendingValue = value;
        var setting = control == null ? null : kettle.entities().get(control);
        var refresh = control == null && !refreshed ? kettle.entities().get(Kettle.Control.REFRESH) : null;
        worker.execute(() -> {
            boolean sent = false;
            Kettle latest = null;
            if (refresh != null) {
                try {
                    connection.writeKettle(refresh, Kettle.Control.REFRESH, null);
                } catch (Exception unreachable) {
                    // The kettle may be off its base: show what Home Assistant last knew.
                }
            }
            try {
                if (control != null) {
                    if (sheet == null) connection.changeKettle(device.id(), control, value);
                    else connection.writeKettle(setting, control, value);
                    sent = true;
                }
                if (sheet == null || control == null) latest = connection.readKettle(device.id());
            } catch (Exception ignored) {
                // Keep the last reading. The sheet reports the error and refreshes the actual state.
            }
            boolean accepted = sent;
            Kettle observation = latest;
            activity.runOnUiThread(() -> {
                busy = false;
                if (control == null) refreshed = true;
                if (!dialog.isShowing() || activity.isDestroyed()) return;
                if (sheet != null) {
                    finishSheetRequest(control, accepted, connected.getAsBoolean() ? observation : null);
                    return;
                }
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
                } else if (status.getVisibility() == View.VISIBLE
                        && !status.getText().toString().equals(activity.getString(R.string.kettle_write_error))) {
                    status.setVisibility(android.view.View.GONE);
                    renderTelemetry();
                    panel.resizeCompactDialog(dialog);
                }
                panel.resizeCompactDialog(dialog);
                handler.postDelayed(poll, 12_000);
            });
        });
    }

    private void finishSheetRequest(Kettle.Control control, boolean accepted, Kettle observation) {
        boolean connectedNow = connected.getAsBoolean();
        boolean timedOut = false;
        if (control != null) {
            if (accepted && connectedNow) {
                confirming.put(control, new Confirmation(sendingValue, SystemClock.uptimeMillis() + 4_000));
            } else {
                sheet.message(R.string.kettle_write_error);
            }
        } else if (observation != null) {
            kettle = observation;
            var reading = kettle.entities().get(Kettle.Control.CURRENT_TEMPERATURE);
            responding = reading != null && Kettle.available(reading);
            var confirmations = confirming.entrySet().iterator();
            while (confirmations.hasNext()) {
                var entry = confirmations.next();
                var entity = kettle.entities().get(entry.getKey());
                var confirmation = entry.getValue();
                boolean matches = entity != null && (confirmation.value() instanceof Double number
                        ? Math.abs(entity.optDouble("state") - number) < 1e-8
                        : confirmation.value().equals(entity.optString("state")));
                if (matches || SystemClock.uptimeMillis() >= confirmation.deadline()) {
                    confirmations.remove();
                    timedOut |= !matches;
                }
            }
        } else {
            // The badge turns to "Sin conexión": a second line saying the same would repeat it.
            responding = false;
            sheet.message(0);
        }
        sendingControl = null;
        sendingValue = null;
        if (!responding || !connectedNow) {
            responding = false;
            pending.clear();
            confirming.clear();
            sheet.cancelEdits();
        }
        renderSheet(true);
        if (timedOut) sheet.message(R.string.kettle_write_error);
        else if (control == null && observation != null) sheet.clearReadError();
        if (!pending.isEmpty()) sendNext();
        else if (connectedNow) handler.postDelayed(poll,
                !confirming.isEmpty() || control != null && !accepted ? 650 : 12_000);
    }

    private void message(int message) {
        NordicPanel.updateText(status, activity.getText(message));
        status.setVisibility(android.view.View.VISIBLE);
        renderTelemetry();
        panel.resizeCompactDialog(dialog);
    }

    /** One status line only: what the kettle is doing, or "Sin conexión" when no message says it already. */
    private void renderTelemetry() {
        var action = kettle.entities().get(Kettle.Control.ACTION);
        boolean known = action != null && Kettle.available(action);
        String text = known ? display(activity, action)
                : refreshed && status.getVisibility() != View.VISIBLE
                ? activity.getString(R.string.kettle_sheet_disconnected) : "";
        NordicPanel.updateText(telemetry, text);
        telemetry.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void render() {
        var reading = kettle.entities().get(Kettle.Control.CURRENT_TEMPERATURE);
        NordicPanel.updateText(temperature, reading != null && Kettle.available(reading)
                ? display(activity, reading) : "—");
        renderTelemetry();
        buttons.forEach((control, button) -> {
            var entity = kettle.entities().get(control);
            String label = activity.getString(labels.get(control));
            boolean push = control.domain.equals("button");
            String value = display(activity, entity);
            if (control == Kettle.Control.KEEP_WARM_TYPE && entity != null) {
                value = switch (entity.optString("state")) {
                    case "cool_down" -> activity.getString(R.string.kettle_short_cool);
                    case "warm_up" -> activity.getString(R.string.kettle_short_warm);
                    default -> value;
                };
            }
            boolean known = entity != null && Kettle.available(entity);
            String text = !known || push ? label : value + "\n" + label;
            var caption = new android.text.SpannableString(text);
            if (!push && known) {
                caption.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                        0, value.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                caption.setSpan(new android.text.style.RelativeSizeSpan(0.82f), value.length() + 1,
                        text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (!android.text.TextUtils.equals(button.getText(), caption)) button.setText(caption);
            button.setContentDescription(activity.getString(control.label) + (push ? "" : " · " + value));
            button.setEnabled(refreshed && entity != null && !"unavailable".equals(entity.optString("state"))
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
        editor.setOnDismissListener(ignored -> {
            if (!dialog.isShowing() || activity.isDestroyed()) return;
            handler.removeCallbacks(poll);
            handler.postDelayed(poll, 12_000);
        });
        var options = new NordicPanel(activity, control.label, true, quickHome);
        if (control.domain.equals("select")) {
            var choices = Kettle.attributes(entity).optJSONArray("options");
            if (choices != null) for (int i = 0; i < choices.length(); i++) {
                String option = choices.optString(i);
                if (option.isEmpty()) continue;
                if (control == Kettle.Control.PRESET) {
                    var button = presetOption(options, option, view -> {
                        editor.dismiss();
                        load(control, option);
                    });
                    button.setSelected(option.equals(entity.optString("state")));
                } else {
                    options.categoryRow(options.content, stateLabel(activity, option), view -> {
                        editor.dismiss();
                        load(control, option);
                    });
                }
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

    static String number(double value, String unit) {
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
