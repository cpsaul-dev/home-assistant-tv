package org.homeruntime.tv;

import android.app.Dialog;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.EnumMap;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

final class PowerCard {
    enum Setting {
        POWER("", 0), BRIGHTNESS("brightness_pct", R.string.power_brightness),
        WHITE("color_temp_kelvin", R.string.power_white), COLOR("rgb_color", R.string.power_color),
        EFFECT("effect", R.string.power_effect);

        final String key;
        final int label;

        Setting(String key, int label) {
            this.key = key;
            this.label = label;
        }

        boolean supported(JSONObject state, boolean light) {
            if (this == POWER) return true;
            if (!light) return false;
            var attributes = Kettle.attributes(state);
            var modes = attributes.optJSONArray("supported_color_modes");
            return switch (this) {
                case BRIGHTNESS -> containsAny(modes, "brightness", "color_temp", "hs", "xy", "rgb", "rgbw", "rgbww", "white");
                case WHITE -> containsAny(modes, "color_temp") && attributes.optInt("min_color_temp_kelvin") > 0
                        && attributes.optInt("max_color_temp_kelvin") >= attributes.optInt("min_color_temp_kelvin");
                case COLOR -> containsAny(modes, "hs", "xy", "rgb", "rgbw", "rgbww");
                case EFFECT -> attributes.optJSONArray("effect_list") != null && attributes.optJSONArray("effect_list").length() > 0;
                default -> false;
            };
        }

        boolean accepts(JSONObject state, boolean light, Object value) {
            if (!supported(state, light)) return false;
            var attributes = Kettle.attributes(state);
            return switch (this) {
                case POWER -> value instanceof Boolean;
                case BRIGHTNESS -> value instanceof Integer n && n >= 1 && n <= 100;
                case WHITE -> value instanceof Integer n && n >= attributes.optInt("min_color_temp_kelvin")
                        && n <= attributes.optInt("max_color_temp_kelvin");
                case COLOR -> value instanceof JSONArray rgb && rgb.length() == 3
                        && validChannel(rgb.opt(0)) && validChannel(rgb.opt(1)) && validChannel(rgb.opt(2));
                case EFFECT -> value instanceof String name && containsAny(attributes.optJSONArray("effect_list"), name);
            };
        }
    }

    private record Swatch(int label, int red, int green, int blue) {}
    private static final Swatch[] PALETTE = {
            new Swatch(R.string.power_red, 255, 0, 0), new Swatch(R.string.power_amber, 255, 160, 30),
            new Swatch(R.string.power_green, 0, 255, 60), new Swatch(R.string.power_blue, 0, 100, 255),
            new Swatch(R.string.power_violet, 160, 60, 255), new Swatch(R.string.power_white_color, 255, 255, 255)
    };

    static boolean supports(String id) { return id.matches("(?:light|switch)\\.[a-z0-9_]+"); }

    static boolean available(JSONObject state) {
        return "on".equals(state.optString("state")) || "off".equals(state.optString("state"));
    }

    private static boolean containsAny(JSONArray array, String... options) {
        if (array == null) return false;
        for (int i = 0; i < array.length(); i++) {
            for (String option : options) if (option.equals(array.optString(i))) return true;
        }
        return false;
    }

    private static boolean validChannel(Object value) {
        return value instanceof Integer channel && channel >= 0 && channel <= 255;
    }

    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final HomeAssistant.Device device;
    private final Executor worker;
    private final BooleanSupplier connected;
    private final boolean quickHome;
    private final boolean light;
    private final Dialog dialog;
    private final NordicPanel panel;
    private final TextView stateLabel;
    private final TextView message;
    private final EnumMap<Setting, Button> controls = new EnumMap<>(Setting.class);
    private LinearLayout brightnessSection;
    private SeekBar brightness;
    private TextView brightnessValue;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean adjustingBrightness;
    private String paintedSingleColorState;
    private final Runnable commitBrightness = this::commitInlineBrightness;
    private JSONObject observation;
    private boolean busy;
    private int commandGeneration;
    private final Runnable refresh = this::refreshIfVisible;

    private void refreshIfVisible() {
        var window = dialog.getWindow();
        if (!dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
        if (window == null || !window.getDecorView().hasWindowFocus() || busy || adjustingBrightness) {
            scheduleRefresh();
            return;
        }
        int generation = commandGeneration;
        worker.execute(() -> {
            JSONObject latest = null;
            try {
                latest = connection.powerDevice(device.id());
            } catch (java.io.IOException | org.json.JSONException ignored) { }
            var result = latest;
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
                if (result != null && generation == commandGeneration && !busy && !adjustingBrightness
                        && (observation == null || !observation.optString("state").equals(result.optString("state"))
                        || !Kettle.attributes(observation).toString().equals(Kettle.attributes(result).toString()))) {
                    observation = result;
                    render();
                    panel.resizeCompactDialog(dialog);
                }
                scheduleRefresh();
            });
        });
    }

    private void scheduleRefresh() {
        ui.removeCallbacks(refresh);
        ui.postDelayed(refresh, 6_000);
    }

    PowerCard(HomeActivity activity, HomeAssistant connection, HomeAssistant.Device device, Executor worker,
              BooleanSupplier connected, boolean quickHome, Runnable automate, Runnable manage) {
        this.activity = activity;
        this.connection = connection;
        this.device = device;
        this.worker = worker;
        this.connected = connected;
        this.quickHome = quickHome;
        light = device.id().startsWith("light.");
        dialog = new Dialog(activity);
        panel = new NordicPanel(activity, light ? R.string.power_light
                : device.outlet() ? R.string.power_outlet : R.string.power_switch, true, quickHome);
        panel.heading.setText(device.label());
        stateLabel = new TextView(activity);
        stateLabel.setGravity(Gravity.CENTER_VERTICAL);
        stateLabel.setTextColor(quickHome ? Color.WHITE : HomeVisual.INK);
        var statePosition = new LinearLayout.LayoutParams(-2, -2);
        statePosition.gravity = Gravity.CENTER_HORIZONTAL;
        statePosition.topMargin = HomeVisual.dp(activity, HomeVisual.CONTROL_GAP);
        panel.content.addView(stateLabel, statePosition);
        stateLabel.setTextSize(light ? 17 : 25);
        stateLabel.setText(HomeActivity.deviceState(device.state()));
        message = panel.status();
        message.setVisibility(View.GONE);
        for (var setting : Setting.values()) {
            if (!light && setting != Setting.POWER) continue;
            var button = panel.compactAction(panel.content,
                    setting == Setting.POWER ? R.string.power_on : setting.label, view -> choose(setting));
            button.setVisibility(View.GONE);
            controls.put(setting, button);
            if (light && !quickHome && setting == Setting.BRIGHTNESS) addInlineBrightness();
        }
        panel.compactAction(panel.content, R.string.power_refresh, view -> load(null, null));
        if (automate != null) panel.compactAction(panel.content, R.string.automation_create, view -> {
            dialog.dismiss();
            automate.run();
        });
        if (manage != null) panel.compactAction(panel.content, R.string.home_manage_tile, view -> {
            dialog.dismiss();
            manage.run();
        });
        if (!activity.isPhoneClient()) {
            panel.compactAction(panel.content, R.string.setup_guide_back, view -> dialog.dismiss());
        }
        dialog.setOnDismissListener(ignored -> {
            ui.removeCallbacks(commitBrightness);
            ui.removeCallbacks(refresh);
        });
    }

    void show() {
        observation = connection.cachedPowerDevice(device.id());
        if (observation != null) {
            render();
            panel.showCompactDialog(dialog);
            load(null, null);
            return;
        }
        // Resolve capabilities before measuring the dialog on a cold open.
        worker.execute(() -> {
            JSONObject latest = null;
            try {
                latest = connection.powerDevice(device.id());
            } catch (java.io.IOException | org.json.JSONException ignored) { }
            var result = latest;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || !connected.getAsBoolean()) return;
                observation = result;
                if (result != null) render();
                else {
                    message.setText(R.string.power_error);
                    message.setVisibility(View.VISIBLE);
                }
                panel.showCompactDialog(dialog);
                scheduleRefresh();
            });
        });
    }

    private void commitInlineBrightness() {
        if (dialog.isShowing() && brightness != null && brightness.isEnabled() && observation != null
                && "on".equals(observation.optString("state"))
                && brightness.getProgress() != brightnessPercent(observation)) {
            load(Setting.BRIGHTNESS, brightness.getProgress());
        }
    }

    private static int brightnessPercent(JSONObject state) {
        return Math.max(1, Math.min(100,
                Math.round(Kettle.attributes(state).optInt("brightness", 128) * 100f / 255)));
    }

    private void addInlineBrightness() {
        var visuals = HomeVisual.cream(activity);
        brightnessSection = new LinearLayout(activity);
        brightnessSection.setOrientation(LinearLayout.VERTICAL);
        int inset = HomeVisual.dp(activity, HomeVisual.SECTION_GAP);
        brightnessSection.setPadding(inset, inset, inset, inset);
        brightnessSection.setBackground(visuals.shape(visuals.tonal, HomeVisual.SHEET_RADIUS, Color.TRANSPARENT));
        var position = new LinearLayout.LayoutParams(-1, -2);
        position.topMargin = HomeVisual.dp(activity, HomeVisual.CONTROL_GAP);
        panel.content.addView(brightnessSection, position);
        brightnessSection.setVisibility(View.GONE);
        var heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        brightnessSection.addView(heading);
        var label = new TextView(activity);
        label.setText(R.string.power_brightness);
        label.setTextSize(HomeVisual.LABEL_SP);
        label.setTextColor(visuals.ink);
        heading.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        brightnessValue = new TextView(activity);
        brightnessValue.setTextSize(HomeVisual.LABEL_SP);
        brightnessValue.setTextColor(visuals.ink);
        brightnessValue.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        heading.addView(brightnessValue);
        brightness = new androidx.appcompat.widget.AppCompatSeekBar(activity) {
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    adjustingBrightness = false;
                    ui.removeCallbacks(commitBrightness);
                    if (observation != null) renderInlineBrightness(observation, true);
                }
                return super.dispatchTouchEvent(event);
            }
        };
        brightness.setMin(1);
        brightness.setMax(100);
        brightness.setKeyProgressIncrement(5);
        var track = visuals.shape(visuals.border, 3, Color.TRANSPARENT);
        var level = new android.graphics.drawable.ClipDrawable(
                visuals.shape(HomeVisual.LIGHT_WARM, 3, Color.TRANSPARENT),
                Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        var progress = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{track, level});
        progress.setId(0, android.R.id.background);
        progress.setId(1, android.R.id.progress);
        for (int i = 0; i < progress.getNumberOfLayers(); i++) {
            progress.setLayerHeight(i, HomeVisual.dp(activity, 4));
            progress.setLayerGravity(i, Gravity.FILL_HORIZONTAL | Gravity.CENTER_VERTICAL);
        }
        brightness.setProgressDrawable(progress);
        var thumb = visuals.shape(visuals.primary, HomeVisual.PILL_RADIUS, visuals.surface);
        int diameter = HomeVisual.dp(activity, 18);
        thumb.setSize(diameter, diameter);
        brightness.setThumb(thumb);
        brightness.setThumbOffset(diameter / 2);
        brightness.setPaddingRelative(inset, 0, inset, 0);
        brightness.setContentDescription(activity.getText(R.string.power_brightness));
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {
                adjustingBrightness = true;
                ui.removeCallbacks(commitBrightness);
            }

            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (!fromUser) return;
                brightnessValue.setText(activity.getString(R.string.power_brightness_percent, value));
                if (!adjustingBrightness) {
                    ui.removeCallbacks(commitBrightness);
                    ui.postDelayed(commitBrightness, 260);
                }
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (!adjustingBrightness) return;
                adjustingBrightness = false;
                commitBrightness.run();
            }
        });
        brightnessSection.addView(brightness, new LinearLayout.LayoutParams(-1,
                HomeVisual.dp(activity, HomeVisual.TOUCH_TARGET)));
    }

    private void renderInlineBrightness(JSONObject state, boolean visible) {
        brightnessSection.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible || adjustingBrightness) return;
        boolean on = "on".equals(state.optString("state"));
        int value = brightnessPercent(state);
        brightness.setProgress(value);
        brightness.setEnabled(on && !busy);
        brightnessValue.setText(on && Kettle.attributes(state).optInt("brightness", -1) >= 0
                ? activity.getString(R.string.power_brightness_percent, value) : "—");
    }

    private void load(Setting setting, Object value) {
        if (busy || !connected.getAsBoolean()) return;
        busy = true;
        commandGeneration++;
        ui.removeCallbacks(refresh);
        if (brightness != null && setting != null) brightness.setEnabled(false);
        if (observation == null) {
            NordicPanel.updateText(message, activity.getText(R.string.power_loading));
            if (message.getVisibility() != View.VISIBLE) {
                message.setVisibility(View.VISIBLE);
                panel.resizeCompactDialog(dialog);
            }
        }
        worker.execute(() -> {
            JSONObject current = null;
            boolean failed = false;
            try {
                current = setting == null ? connection.powerDevice(device.id())
                        : connection.changePowerDevice(device.id(), setting, value);
            } catch (Exception ignored) {
                failed = true;
                if (setting != null) try {
                    current = connection.powerDevice(device.id());
                } catch (Exception unreadable) {
                    // A read failure is distinct from a device reporting it is unavailable.
                }
            }
            JSONObject result = current;
            boolean requestFailed = failed;
            activity.runOnUiThread(() -> {
                busy = false;
                if (!dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
                if (result != null) observation = result;
                render();
                boolean unconfirmedPower = setting == Setting.POWER && result != null
                        && available(result)
                        && !(Boolean.TRUE.equals(value) ? "on" : "off").equals(result.optString("state"));
                if (requestFailed || unconfirmedPower) {
                    message.setText(requestFailed ? R.string.power_error : R.string.kettle_sent);
                    message.setVisibility(View.VISIBLE);
                } else {
                    message.setVisibility(View.GONE);
                }
                panel.resizeCompactDialog(dialog);
                scheduleRefresh();
            });
        });
    }

    private void render() {
        if (observation == null) return;
        var state = observation;
        var attributes = Kettle.attributes(state);
        stateLabel.setText(HomeActivity.deviceState(state.optString("state")));
        boolean singleColor = brightness != null && !Setting.COLOR.supported(state, light);
        if (brightness != null) renderInlineBrightness(state, singleColor && Setting.BRIGHTNESS.supported(state, light));
        String powerState = state.optString("state");
        if (singleColor && !powerState.equals(paintedSingleColorState)) {
            paintedSingleColorState = powerState;
            var visuals = HomeVisual.cream(activity);
            var power = controls.get(Setting.POWER);
            power.setTextColor(visuals.controlText(true));
            power.setBackground(visuals.controlBackground(true, false, HomeVisual.PILL_RADIUS));
            var bulb = androidx.appcompat.content.res.AppCompatResources.getDrawable(activity, R.drawable.ic_home_bulb);
            if (bulb != null) {
                bulb = bulb.mutate();
                bulb.setTint("on".equals(state.optString("state")) ? HomeVisual.LIGHT_WARM : visuals.muted);
                stateLabel.setCompoundDrawablesRelativeWithIntrinsicBounds(bulb, null, null, null);
                stateLabel.setCompoundDrawablePadding(HomeVisual.dp(activity, HomeVisual.CONTROL_GAP));
            }
        }
        controls.forEach((setting, button) -> {
            boolean supported = setting.supported(state, light) && !(singleColor && setting == Setting.BRIGHTNESS);
            button.setVisibility(supported ? View.VISIBLE : View.GONE);
            button.setEnabled(supported && available(state));
            if (setting == Setting.POWER) {
                button.setText("on".equals(state.optString("state")) ? R.string.power_off : R.string.power_on);
            } else {
                String detail = switch (setting) {
                    case BRIGHTNESS -> attributes.has("brightness") && !attributes.isNull("brightness")
                            ? Math.round(attributes.optInt("brightness") * 100f / 255) + "%" : "";
                    case WHITE -> attributes.optInt("color_temp_kelvin") > 0
                            ? attributes.optInt("color_temp_kelvin") + " K" : "";
                    case EFFECT -> attributes.isNull("effect") ? "" : attributes.optString("effect");
                    default -> "";
                };
                button.setText(detail.isEmpty() ? activity.getString(setting.label)
                        : activity.getString(R.string.power_label_detail, activity.getString(setting.label), detail));
            }
        });
    }

    private void choose(Setting setting) {
        if (busy || observation == null || !available(observation)) return;
        if (setting == Setting.POWER) {
            load(setting, "off".equals(observation.optString("state")));
            return;
        }
        var editor = new Dialog(activity);
        var options = new NordicPanel(activity, setting.label, true, quickHome);
        var attributes = Kettle.attributes(observation);
        switch (setting) {
            case BRIGHTNESS, WHITE -> rangeEditor(editor, options, setting, attributes);
            case COLOR -> {
                for (var swatch : PALETTE) {
                    options.compactAction(options.content, swatch.label, view -> apply(editor, setting,
                            new JSONArray().put(swatch.red).put(swatch.green).put(swatch.blue)));
                }
            }
            case EFFECT -> {
                var effects = attributes.optJSONArray("effect_list");
                if (effects != null) for (int i = 0; i < effects.length(); i++) {
                    String effect = effects.optString(i);
                    if (!effect.isBlank()) options.categoryRow(options.content, effect, view -> apply(editor, setting, effect));
                }
            }
            default -> { }
        }
        options.compactAction(options.content, R.string.setup_guide_back, view -> editor.dismiss());
        options.showCompactDialog(editor);
    }

    private void rangeEditor(Dialog editor, NordicPanel options, Setting setting, JSONObject attrs) {
        boolean brightness = setting == Setting.BRIGHTNESS;
        int min = brightness ? 1 : attrs.optInt("min_color_temp_kelvin");
        int max = brightness ? 100 : attrs.optInt("max_color_temp_kelvin");
        int initial = brightness ? Math.round(attrs.optInt("brightness", 128) * 100f / 255)
                : attrs.optInt("color_temp_kelvin", min + (max - min) / 2);
        int[] value = {Math.max(min, Math.min(max, initial))};
        int step = brightness ? 5 : 100;
        var reading = options.status();
        reading.setTextSize(25);
        var row = new LinearLayout(activity);
        options.content.addView(row);
        var lower = options.compactAction(row, R.string.kettle_decrease, view -> {});
        var raise = options.compactAction(row, R.string.kettle_increase, view -> {});
        Runnable update = () -> {
            reading.setText(activity.getString(brightness ? R.string.power_brightness_percent
                    : R.string.power_temperature_kelvin, value[0]));
            lower.setEnabled(value[0] > min);
            raise.setEnabled(value[0] < max);
        };
        lower.setOnClickListener(view -> {
            value[0] = Math.max(min, value[0] - step);
            update.run();
        });
        raise.setOnClickListener(view -> {
            value[0] = Math.min(max, value[0] + step);
            update.run();
        });
        update.run();
        options.compactAction(options.content, "off".equals(observation.optString("state"))
                ? R.string.power_apply_and_turn_on : R.string.kettle_apply, view -> apply(editor, setting, value[0]));
    }

    private void apply(Dialog editor, Setting setting, Object value) {
        editor.dismiss();
        load(setting, value);
    }
}
