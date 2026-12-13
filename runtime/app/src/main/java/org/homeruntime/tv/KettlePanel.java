package org.homeruntime.tv;

import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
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
    private final TextView details;
    private final EnumMap<Kettle.Control, Integer> labels = new EnumMap<>(Kettle.Control.class);
    private final TextView status;
    private final EnumMap<Kettle.Control, Button> buttons = new EnumMap<>(Kettle.Control.class);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = () -> load(null, null);
    private final EnumMap<Kettle.Control, SettingSlider> sliders = new EnumMap<>(Kettle.Control.class);
    private Kettle kettle;
    private boolean busy;
    private LinearLayout presetPicker;
    private java.util.List<String> presetOptions = java.util.List.of();
    private final java.util.Map<String, Button> presetButtons = new java.util.LinkedHashMap<>();
    private Button customTemperatureButton;
    private boolean customTemperature;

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
        temperature.setTextSize(48);
        temperature.setTypeface(android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL));
        telemetry = panel.status();
        telemetry.setTextSize(14);
        status = panel.status();
        status.setVisibility(View.GONE);
        var configuration = activity.getResources().getConfiguration();
        boolean touchLayout = !quickHome
                && (configuration.uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK)
                    != android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
        if (touchLayout) {
            addSlider(Kettle.Control.KEEP_WARM_TIME_LIMIT);
            presetPicker = new LinearLayout(activity);
            presetPicker.setOrientation(LinearLayout.VERTICAL);
            panel.content.addView(presetPicker);
            addSlider(Kettle.Control.KEEP_WARM_TEMPERATURE);
            var mode = controlRow();
            addControl(mode, Kettle.Control.KEEP_WARM_TYPE, R.string.kettle_mode);
        } else {
            addPair(Kettle.Control.KEEP_WARM_TEMPERATURE, Kettle.Control.KEEP_WARM_TIME_LIMIT);
            addPair(Kettle.Control.PRESET, Kettle.Control.KEEP_WARM_TYPE);
        }
        var bottom = controlRow();
        addControl(bottom, Kettle.Control.TURN_OFF_AFTER_BOIL, R.string.kettle_short_auto_off);
        if (touchLayout) {
            var advanced = new LinearLayout(activity);
            advanced.setOrientation(LinearLayout.VERTICAL);
            advanced.setVisibility(View.GONE);
            details = panel.status();
            panel.content.removeView(details);
            advanced.addView(details);
            details.setTextSize(14);
            addControl(advanced, Kettle.Control.REFRESH, R.string.kettle_refresh);
            addControl(advanced, Kettle.Control.BLE_PAUSE, R.string.kettle_ble_pause);
            addControl(advanced, Kettle.Control.DUMP_CHARACTERISTICS, R.string.kettle_diagnostics);
            var more = panel.compactAction(bottom, R.string.kettle_more, view -> {
                boolean expanded = !advanced.isShown();
                advanced.setVisibility(expanded ? View.VISIBLE : View.GONE);
                ((Button) view).setText(expanded ? R.string.kettle_less : R.string.kettle_more);
                panel.resizeCompactDialog(dialog);
            });
            more.setSingleLine(false);
            panel.content.addView(advanced);
        } else {
            details = null;
        }
        panel.compactAction(panel.content, R.string.setup_guide_back, view -> dialog.dismiss());
        dialog.setOnDismissListener(ignored -> {
            handler.removeCallbacks(poll);
            sliders.values().forEach(slider -> handler.removeCallbacks(slider.commit));
        });
    }

    void show() {
        render();
        panel.showCompactDialog(dialog);
        load(null, null);
    }

    private LinearLayout controlRow() {
        var row = new LinearLayout(activity);
        row.setBaselineAligned(false);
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

    private void addSlider(Kettle.Control control) {
        if (kettle.entities().containsKey(control)) sliders.put(control, new SettingSlider(control));
    }

    private final class SettingSlider implements SeekBar.OnSeekBarChangeListener {
        private final Kettle.Control control;
        private final LinearLayout container;
        private final TextView value;
        private final SeekBar bar;
        private final Runnable commit = this::commitDraft;
        private boolean tracking;
        private boolean dirty;
        private double min;
        private double max;
        private double step;
        private String unit = "";

        @android.annotation.SuppressLint("AppCompatCustomView")
        SettingSlider(Kettle.Control control) {
            this.control = control;
            container = new LinearLayout(activity);
            container.setOrientation(LinearLayout.VERTICAL);
            panel.content.addView(container);
            var header = new LinearLayout(activity);
            header.setGravity(android.view.Gravity.CENTER_VERTICAL);
            var label = new TextView(activity);
            label.setText(control == Kettle.Control.KEEP_WARM_TEMPERATURE
                    ? R.string.kettle_short_temperature : R.string.kettle_short_duration);
            label.setTextSize(14);
            panel.foregroundText(label);
            header.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            value = new TextView(activity);
            value.setTextSize(17);
            value.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            panel.foregroundText(value);
            header.addView(value);
            container.addView(header);

            bar = new SeekBar(activity) {
                @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                    if (event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                        tracking = false;
                        dirty = false;
                        handler.removeCallbacks(commit);
                        render(kettle.entities().get(control));
                    }
                    return super.dispatchTouchEvent(event);
                }
            };
            bar.setContentDescription(activity.getString(control.label));
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff47668e));
            bar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xff23395b));
            bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffd9d4cd));
            int height = Math.round(48 * activity.getResources().getDisplayMetrics().density);
            container.addView(bar, new LinearLayout.LayoutParams(-1, height));
            bar.setOnSeekBarChangeListener(this);

            var limits = new LinearLayout(activity);
            var low = new TextView(activity);
            var high = new TextView(activity);
            low.setTextSize(12);
            high.setTextSize(12);
            panel.foregroundText(low);
            panel.foregroundText(high);
            limits.addView(low, new LinearLayout.LayoutParams(0, -2, 1));
            limits.addView(high);
            var spacing = new LinearLayout.LayoutParams(-1, -2);
            spacing.bottomMargin = Math.round(12 * activity.getResources().getDisplayMetrics().density);
            container.addView(limits, spacing);
            lowLimit = low;
            highLimit = high;
        }

        private final TextView lowLimit;
        private final TextView highLimit;

        void render(JSONObject entity) {
            if (tracking || dirty) return;
            var attributes = entity == null ? new JSONObject() : Kettle.attributes(entity);
            min = attributes.optDouble("min");
            max = attributes.optDouble("max");
            step = attributes.optDouble("step");
            unit = attributes.optString("unit_of_measurement");
            if (control == Kettle.Control.KEEP_WARM_TEMPERATURE && "°C".equals(unit)
                    && presetOptions.contains("p40") && presetOptions.contains("p90") && step > 0) {
                double base = min;
                min = base + Math.max(0, Math.ceil((40 - base) / step - 1e-8)) * step;
                max = base + Math.floor((Math.min(max, 90) - base) / step + 1e-8) * step;
            }
            double positions = (max - min) / step;
            boolean usable = entity != null && Kettle.available(entity) && step > 0
                    && Double.isFinite(positions) && positions >= 1 && positions <= 10_000
                    && Kettle.validNumber(entity, entity.optDouble("state"));
            bar.setEnabled(usable);
            showValue(display(activity, entity));
            lowLimit.setText(usable ? number(min, unit) : "");
            highLimit.setText(usable ? number(max, unit) : "");
            if (usable) {
                bar.setMax((int) Math.floor(positions + 1e-8));
                bar.setProgress((int) Math.round((entity.optDouble("state") - min) / step));
            }
        }

        @Override public void onStartTrackingTouch(SeekBar bar) {
            tracking = true;
            handler.removeCallbacks(commit);
        }

        @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            if (!fromUser) return;
            dirty = true;
            showValue(number(draft(), unit));
            handler.removeCallbacks(commit);
            // TalkBack and keyboard steps may change progress without a touch gesture.
            if (!tracking) handler.postDelayed(commit, 300);
        }

        @Override public void onStopTrackingTouch(SeekBar bar) {
            tracking = false;
            commitDraft();
        }

        private void showValue(String text) {
            NordicPanel.updateText(value, text);
            androidx.core.view.ViewCompat.setStateDescription(bar, text);
        }

        private double draft() {
            return Math.min(max, min + bar.getProgress() * step);
        }

        private void commitDraft() {
            if (!dirty || tracking || !dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
            if (busy) {
                handler.postDelayed(commit, 200);
                return;
            }
            double desired = draft();
            dirty = false;
            var current = kettle.entities().get(control);
            if (current != null && Kettle.available(current) && Kettle.validNumber(current, desired)
                    && Math.abs(desired - current.optDouble("state")) > 1e-8) {
                load(control, desired);
            } else {
                render(current);
            }
        }
    }

    private void renderPresets() {
        if (presetPicker == null) return;
        var preset = kettle.entities().get(Kettle.Control.PRESET);
        var slider = sliders.get(Kettle.Control.KEEP_WARM_TEMPERATURE);
        var labels = preset == null ? null : Kettle.attributes(preset).optJSONArray("options");
        var choices = new java.util.ArrayList<String>();
        if (labels != null) for (int i = 0; i < labels.length(); i++) {
            String choice = labels.optString(i);
            if (!choice.isBlank()) choices.add(choice);
        }
        if (!choices.equals(presetOptions)) {
            presetOptions = java.util.List.copyOf(choices);
            presetPicker.removeAllViews();
            presetButtons.clear();
            customTemperatureButton = null;
            if (!choices.isEmpty()) buildPresetButtons(choices, slider != null);
        }
        presetPicker.setVisibility(choices.isEmpty() ? View.GONE : View.VISIBLE);
        String selected = preset == null ? "" : preset.optString("state");
        boolean custom = choices.isEmpty() || customTemperature || !choices.contains(selected);
        if (slider != null) slider.container.setVisibility(custom ? View.VISIBLE : View.GONE);
        if (customTemperatureButton != null) markPreset(customTemperatureButton, custom);
        presetButtons.forEach((choice, button) -> {
            button.setEnabled(preset != null && !"unavailable".equals(selected));
            markPreset(button, !custom && choice.equals(selected));
        });
    }

    private void buildPresetButtons(java.util.List<String> choices, boolean allowCustom) {
        LinearLayout row = null;
        int count = choices.size() + (allowCustom ? 1 : 0);
        for (int i = 0; i < count; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(activity);
                row.setBaselineAligned(false);
                var spacing = new LinearLayout.LayoutParams(-1, -2);
                spacing.bottomMargin = Math.round(6 * activity.getResources().getDisplayMetrics().density);
                presetPicker.addView(row, spacing);
            }
            if (i == choices.size()) {
                customTemperatureButton = panel.compactAction(row, R.string.kettle_custom_temperature, view -> {
                    customTemperature = true;
                    renderPresets();
                    panel.resizeCompactDialog(dialog);
                });
                customTemperatureButton.setTextSize(13);
                customTemperatureButton.setSingleLine(false);
                panel.presetIcon(customTemperatureButton, R.drawable.ic_kettle_custom);
                continue;
            }
            String choice = choices.get(i);
            var button = panel.compactAction(row, 0, view -> {
                if (busy) return;
                customTemperature = false;
                load(Kettle.Control.PRESET, choice);
            });
            String temperature = stateLabel(activity, choice);
            int icon = switch (choice) {
                case "p90" -> R.drawable.ic_kettle_coffee;
                case "p80" -> R.drawable.ic_kettle_tea;
                case "p70" -> R.drawable.ic_kettle_rice;
                case "p50" -> R.drawable.ic_kettle_milk;
                case "p40" -> R.drawable.ic_kettle_probiotics;
                default -> 0;
            };
            int use = switch (choice) {
                case "p90" -> R.string.kettle_use_coffee;
                case "p80" -> R.string.kettle_use_tea;
                case "p70" -> R.string.kettle_use_rice;
                case "p50" -> R.string.kettle_use_milk;
                case "p40" -> R.string.kettle_use_probiotics;
                default -> 0;
            };
            if (icon != 0) panel.presetIcon(button, icon);
            button.setText(use == 0 ? temperature
                    : activity.getString(R.string.kettle_preset_with_use, temperature, activity.getString(use)));
            button.setTextSize(13);
            button.setSingleLine(false);
            presetButtons.put(choice, button);
        }
    }

    private static void markPreset(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTypeface(android.graphics.Typeface.DEFAULT,
                selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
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
                    sliders.values().forEach(slider -> slider.bar.setEnabled(false));
                    presetButtons.values().forEach(button -> button.setEnabled(false));
                    message(accepted ? R.string.kettle_sent
                            : control == null ? R.string.kettle_read_error : R.string.kettle_write_error);
                } else if (control != null) {
                    message(accepted ? R.string.kettle_sent : R.string.kettle_read_error);
                } else if (status.getVisibility() == View.VISIBLE
                        && !status.getText().toString().equals(activity.getString(R.string.kettle_write_error))) {
                    status.setVisibility(android.view.View.GONE);
                    panel.resizeCompactDialog(dialog);
                }
                panel.resizeCompactDialog(dialog);
                handler.postDelayed(poll, 12_000);
            });
        });
    }

    private void message(int message) {
        NordicPanel.updateText(status, activity.getText(message));
        status.setVisibility(android.view.View.VISIBLE);
        panel.resizeCompactDialog(dialog);
    }

    private void render() {
        NordicPanel.updateText(temperature, display(activity, kettle.entities().get(Kettle.Control.CURRENT_TEMPERATURE)));
        var action = kettle.entities().get(Kettle.Control.ACTION);
        NordicPanel.updateText(telemetry, display(activity, action));
        if (details != null) {
            var lines = new java.util.ArrayList<String>();
            for (var control : new Kettle.Control[]{Kettle.Control.MODE, Kettle.Control.TARGET_TEMPERATURE,
                    Kettle.Control.KEEP_WARM_ELAPSED}) {
                var entity = kettle.entities().get(control);
                if (entity != null) lines.add(activity.getString(control.label) + " · " + display(activity, entity));
            }
            lines.add(activity.getString(R.string.kettle_physical_start));
            details.setText(String.join("\n", lines));
        }
        renderPresets();
        sliders.forEach((control, slider) -> slider.render(kettle.entities().get(control)));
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
            String text = entity == null || push ? label : value + "\n" + label;
            var caption = new android.text.SpannableString(text);
            if (!push && entity != null) {
                caption.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                        0, value.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                caption.setSpan(new android.text.style.RelativeSizeSpan(0.82f), value.length() + 1,
                        text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (!android.text.TextUtils.equals(button.getText(), caption)) button.setText(caption);
            button.setContentDescription(activity.getString(control.label) + (push ? "" : " · " + value));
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
