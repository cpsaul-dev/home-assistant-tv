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
import java.util.function.IntFunction;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The card for lights, outlets and switches. Lights get a brightness slider; white-spectrum lights add a
 * warm-to-cool slider; colour lights add a colour editor. See {@link LightKind}.
 */
final class PowerCard {
    enum Setting {
        POWER("", 0), BRIGHTNESS("brightness_pct", R.string.power_brightness),
        WHITE("color_temp_kelvin", R.string.power_white), HUE("hs_color", R.string.power_color), EFFECT("effect", R.string.power_effect);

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
                case HUE -> containsAny(modes, "hs", "xy", "rgb", "rgbw", "rgbww");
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
                case HUE -> value instanceof JSONArray hs && hs.length() == 2
                        && hs.opt(0) instanceof Integer hue && hue >= 0 && hue <= 360
                        && hs.opt(1) instanceof Integer saturation && saturation >= 0 && saturation <= 100;
                case EFFECT -> value instanceof String name && containsAny(attributes.optJSONArray("effect_list"), name);
            };
        }
    }

    /** Quick colours, as hue and saturation, so the bulb keeps its brightness. */
    private record Swatch(int label, int hue, int saturation) {}
    private static final Swatch[] PALETTE = {
            new Swatch(R.string.power_red, 0, 100), new Swatch(R.string.power_orange, 25, 100),
            new Swatch(R.string.power_amber, 40, 100), new Swatch(R.string.power_green, 120, 100),
            new Swatch(R.string.power_cyan, 180, 100), new Swatch(R.string.power_blue, 225, 100),
            new Swatch(R.string.power_violet, 275, 100), new Swatch(R.string.power_pink, 320, 70)
    };
    private static final int[] HUES = {0xffff0000, 0xffffff00, 0xff00ff00, 0xff00ffff, 0xff0000ff, 0xffff00ff, 0xffff0000};
    /** Brightness reads from dim to bright on the bar itself, like the white tone reads from warm to cool. */
    private static final int[] BRIGHTS = {0xff5a4a33, 0xffa8742a, 0xffe6a438, 0xffffd27a, 0xfffff3c9};
    private static final int[] WHITES = {0xffffa94d, 0xffffd8a8, 0xfffff4e8, 0xffe8f0ff, 0xffbfd7ff};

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

    /** A slider that sends its value after the finger lifts, or shortly after the last remote key press. */
    private final class InlineSlider {
        final LinearLayout section;
        final TextView value;
        final SeekBar bar;
        final Setting setting;
        final IntFunction<String> describe;
        boolean adjusting;
        /** The value last sent, shown until Home Assistant reports it, so the slider never jumps back. */
        int pending = -1;
        long pendingSince;
        /** A value chosen while another command was running; sent as soon as that one ends. */
        int queued = -1;
        private final Runnable commit = this::commit;

        InlineSlider(Setting setting, int label, int icon, int[] scale, IntFunction<String> describe) {
            this.setting = setting;
            this.describe = describe;
            var visuals = HomeVisual.cream(activity);
            // One compact block per slider: icon, slider and value, with the same size and weight.
            section = new LinearLayout(activity);
            section.setGravity(Gravity.CENTER_VERTICAL);
            int inset = HomeVisual.dp(activity, HomeVisual.SECTION_GAP);
            section.setPadding(inset, 0, inset, 0);
            section.setMinimumHeight(HomeVisual.dp(activity, 64));
            section.setBackground(visuals.shape(visuals.tonal, HomeVisual.SHEET_RADIUS, Color.TRANSPARENT));
            var position = new LinearLayout.LayoutParams(-1, -2);
            position.topMargin = HomeVisual.dp(activity, HomeVisual.CONTROL_GAP);
            panel.content.addView(section, position);
            section.setVisibility(View.GONE);
            var image = new android.widget.ImageView(activity);
            image.setImageResource(icon);
            image.setColorFilter(visuals.ink);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int iconSize = HomeVisual.dp(activity, 22);
            section.addView(image, new LinearLayout.LayoutParams(iconSize, iconSize));
            value = new TextView(activity);
            value.setTextSize(HomeVisual.LABEL_SP);
            value.setTextColor(visuals.ink);
            value.setGravity(Gravity.END);
            value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            bar = new androidx.appcompat.widget.AppCompatSeekBar(activity) {
                @Override public boolean dispatchTouchEvent(MotionEvent event) {
                    // Keep a sideways drag on the slider even if the finger drifts up or down in the card.
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        adjusting = false;
                        ui.removeCallbacks(commit);
                        if (observation != null) render();
                    }
                    return super.dispatchTouchEvent(event);
                }
            };
            // Only the handle's radius as padding, so the track reaches as far right as it can.
            int edge = HomeVisual.dp(activity, 9);
            if (scale == null) visuals.styleSlider(bar, HomeVisual.LIGHT_WARM, visuals.primary, edge);
            else visuals.styleScaleSlider(bar, scale, visuals.primary, edge);
            bar.setContentDescription(activity.getText(label));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar seekBar) {
                    adjusting = true;
                    ui.removeCallbacks(commit);
                }

                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    value.setText(describe.apply(progress));
                    if (!adjusting) {
                        ui.removeCallbacks(commit);
                        // Remote keys: wait for a pause so a run of presses sends one command.
                        ui.postDelayed(commit, 600);
                    }
                }

                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (!adjusting) return;
                    adjusting = false;
                    commit.run();
                }
            });
            var barPosition = new LinearLayout.LayoutParams(0, HomeVisual.dp(activity, HomeVisual.TOUCH_TARGET), 1);
            barPosition.setMarginStart(HomeVisual.dp(activity, 4));
            section.addView(bar, barPosition);
            // Same fixed width in both blocks so the two tracks stay the same length.
            var valuePosition = new LinearLayout.LayoutParams(HomeVisual.dp(activity, 48), -2);
            valuePosition.setMarginStart(HomeVisual.dp(activity, 4));
            section.addView(value, valuePosition);
        }

        void show(boolean visible, int min, int max, int step, int current, boolean known) {
            section.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (!visible || adjusting) return;
            if (bar.getMin() != min || bar.getMax() != max) {
                // Widen first so neither bound is clamped by the other.
                bar.setMin(Math.min(min, bar.getMin()));
                bar.setMax(max);
                bar.setMin(min);
            }
            bar.setKeyProgressIncrement(step);
            if (pending >= 0 && (Math.abs(current - pending) <= tolerance()
                    || android.os.SystemClock.elapsedRealtime() - pendingSince > 5_000)) {
                pending = -1;
            }
            int shown = Math.max(min, Math.min(max, pending >= 0 ? pending : current));
            // Glide to a value that changed elsewhere instead of jumping to it.
            bar.setProgress(shown, section.isShown() && bar.getProgress() != shown);
            // Never disable while a command runs: on a TV that would move the focus off the slider.
            bar.setEnabled(observation != null && available(observation));
            value.setText(known || pending >= 0 ? describe.apply(bar.getProgress()) : "—");
        }

        private int tolerance() {
            // Home Assistant rounds brightness to 1/255 and white tones through mireds.
            return setting == Setting.WHITE ? 60 : 1;
        }

        void dimmed(boolean off) {
            // Still movable: moving it turns the light on at that value.
            float alpha = off ? 0.45f : 1f;
            if (bar.getAlpha() == alpha) return;
            if (section.isShown()) {
                bar.animate().alpha(alpha).setDuration(180).start();
                value.animate().alpha(alpha).setDuration(180).start();
            } else {
                bar.setAlpha(alpha);
                value.setAlpha(alpha);
            }
        }

        void sent(int chosen) {
            pending = chosen;
            pendingSince = android.os.SystemClock.elapsedRealtime();
        }

        /** Sends the value chosen during the last command, if any. Returns true when one was sent. */
        boolean flush() {
            if (queued < 0) return false;
            int chosen = queued;
            queued = -1;
            send(chosen);
            return true;
        }

        void cancel() {
            ui.removeCallbacks(commit);
            queued = -1;
        }

        private void commit() {
            if (!dialog.isShowing() || !bar.isEnabled() || observation == null) return;
            send(bar.getProgress());
        }

        private void send(int chosen) {
            if (busy) {
                queued = chosen;
                return;
            }
            boolean off = !"on".equals(observation.optString("state"));
            int reported = pending >= 0 ? pending : current(setting, observation);
            // Moving a slider on a bulb that is off turns it on at that value.
            if (off || chosen != reported) {
                sent(chosen);
                load(setting, chosen);
            }
        }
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
    private final String model;
    private InlineSlider brightness;
    private InlineSlider white;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String paintedState;
    private JSONObject observation;
    private boolean busy;
    private int commandGeneration;
    private final Runnable refresh = this::refreshIfVisible;
    /** Last brightness and white tone seen per light while it was on, kept while the app runs. */
    private static final java.util.Map<String, Integer> LAST_LEVELS = new java.util.concurrent.ConcurrentHashMap<>();
    /** Quick rereads left after a power change that Home Assistant has not reported yet. */
    private int confirmReads;

    private boolean adjusting() {
        return brightness != null && brightness.adjusting || white != null && white.adjusting;
    }

    private void refreshIfVisible() {
        var window = dialog.getWindow();
        if (!dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
        // No focus check: on a TV the focus can sit elsewhere while the card is still on screen.
        if (window == null || busy || adjusting()) {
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
                if (result != null && generation == commandGeneration && !busy && !adjusting()
                        && (observation == null || !observation.optString("state").equals(result.optString("state"))
                        || !Kettle.attributes(observation).toString().equals(Kettle.attributes(result).toString()))) {
                    observation = result;
                    confirmReads = 0;
                    render();
                    panel.resizeCompactDialog(dialog);
                }
                if (confirmReads > 0) {
                    confirmReads--;
                    ui.postDelayed(refresh, 1_000);
                } else {
                    scheduleRefresh();
                }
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
        model = light ? connection.deviceModel(device.id()) : "";
        dialog = new CardReturn(activity,device.id());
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
        controls.put(Setting.POWER, panel.compactAction(panel.content, R.string.power_on, view -> choose(Setting.POWER)));
        if (light) {
            brightness = new InlineSlider(Setting.BRIGHTNESS, R.string.power_brightness, R.drawable.ic_weather_sun, BRIGHTS,
                    value -> activity.getString(R.string.power_brightness_percent, value));
            white = new InlineSlider(Setting.WHITE, R.string.power_white, R.drawable.ic_sensor_temperature, WHITES,
                    value -> activity.getString(LightKind.toneLabel(value)));
            for (var setting : new Setting[]{Setting.HUE, Setting.EFFECT}) {
                var button = panel.compactAction(panel.content, setting.label, view -> choose(setting));
                button.setVisibility(View.GONE);
                controls.put(setting, button);
            }
        }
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
            if (brightness != null) brightness.cancel();
            if (white != null) white.cancel();
            ui.removeCallbacks(refresh);
        });
    }

    void show() {
        observation = connection.cachedDevice(device.id());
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

    private LightKind kind(JSONObject state) {
        return light ? LightKind.of(Kettle.attributes(state), model) : LightKind.ON_OFF;
    }

    private static int current(Setting setting, JSONObject state) {
        var attributes = Kettle.attributes(state);
        return switch (setting) {
            case BRIGHTNESS -> Math.max(1, Math.min(100, Math.round(attributes.optInt("brightness", 128) * 100f / 255)));
            case WHITE -> attributes.optInt("color_temp_kelvin", (attributes.optInt("min_color_temp_kelvin")
                    + attributes.optInt("max_color_temp_kelvin")) / 2);
            default -> 0;
        };
    }

    private void load(Setting setting, Object value) {
        if (busy || !connected.getAsBoolean()) return;
        busy = true;
        commandGeneration++;
        ui.removeCallbacks(refresh);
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
                // Matter and Thread lights often report the new state a moment later: check again soon
                // instead of showing a "request sent" notice.
                boolean unconfirmedPower = setting == Setting.POWER && result != null
                        && available(result)
                        && !(Boolean.TRUE.equals(value) ? "on" : "off").equals(result.optString("state"));
                if (requestFailed) {
                    message.setText(R.string.power_error);
                    message.setVisibility(View.VISIBLE);
                } else {
                    message.setVisibility(View.GONE);
                }
                panel.resizeCompactDialog(dialog);
                if (brightness != null && brightness.flush() || white != null && white.flush()) return;
                if (unconfirmedPower) {
                    // Reread every second for a while until the new state shows up.
                    confirmReads = 8;
                    ui.removeCallbacks(refresh);
                    ui.postDelayed(refresh, 1_000);
                } else {
                    confirmReads = 0;
                    scheduleRefresh();
                }
            });
        });
    }

    private void render() {
        if (observation == null) return;
        var state = observation;
        var attributes = Kettle.attributes(state);
        var kind = kind(state);
        boolean on = "on".equals(state.optString("state"));
        NordicPanel.fadeText(stateLabel, activity.getText(HomeActivity.deviceState(state.optString("state"))));
        String powerState = state.optString("state");
        if (light && !powerState.equals(paintedState)) {
            paintedState = powerState;
            var visuals = HomeVisual.cream(activity);
            var power = controls.get(Setting.POWER);
            power.setTextColor(visuals.controlText(true));
            power.setBackground(visuals.controlBackground(true, false, HomeVisual.PILL_RADIUS));
            var bulb = androidx.appcompat.content.res.AppCompatResources.getDrawable(activity, R.drawable.ic_home_bulb);
            if (bulb != null) {
                bulb = bulb.mutate();
                bulb.setTint(on ? HomeVisual.LIGHT_WARM : visuals.muted);
                stateLabel.setCompoundDrawablesRelativeWithIntrinsicBounds(bulb, null, null, null);
                stateLabel.setCompoundDrawablePadding(HomeVisual.dp(activity, HomeVisual.CONTROL_GAP));
            }
        }
        var power = controls.get(Setting.POWER);
        power.setEnabled(available(state));
        power.setText(on ? R.string.power_off : R.string.power_on);
        if (!light) return;
        // Home Assistant drops brightness and tone while a light is off: keep the last values it
        // reported, dimmed, so the card shows where the light will come back.
        boolean knownLevel = on && attributes.optInt("brightness", -1) >= 0;
        if (knownLevel) LAST_LEVELS.put(device.id() + "#b", current(Setting.BRIGHTNESS, state));
        if (on && attributes.optInt("color_temp_kelvin") > 0) {
            LAST_LEVELS.put(device.id() + "#w", current(Setting.WHITE, state));
        }
        Integer lastLevel = LAST_LEVELS.get(device.id() + "#b");
        Integer lastTone = LAST_LEVELS.get(device.id() + "#w");
        brightness.dimmed(!on);
        white.dimmed(!on);
        brightness.show(kind.dims(), 1, 100, 5,
                !on && lastLevel != null ? lastLevel : current(Setting.BRIGHTNESS, state),
                knownLevel || !on && lastLevel != null);
        boolean whites = kind.whites() && LightKind.validRange(attributes);
        int min = attributes.optInt("min_color_temp_kelvin");
        int max = attributes.optInt("max_color_temp_kelvin");
        // Show the tone even when the bulb is in colour mode, so the slider says where white will land.
        white.show(whites, min, Math.max(min + 1, max), 100,
                !on && lastTone != null ? lastTone : current(Setting.WHITE, state),
                on && attributes.optInt("color_temp_kelvin") > 0 || !on && lastTone != null);
        // Once a button has appeared it stays, only greyed out, so the card never changes size
        // when Home Assistant leaves out attributes while the light is off.
        var color = controls.get(Setting.HUE);
        boolean colors = kind.colors() && Setting.HUE.supported(state, true);
        if (colors) color.setVisibility(View.VISIBLE);
        color.setEnabled(colors && available(state));
        var effect = controls.get(Setting.EFFECT);
        boolean effects = kind.colors() && Setting.EFFECT.supported(state, true);
        if (effects) effect.setVisibility(View.VISIBLE);
        effect.setEnabled(effects && available(state));
        effect.setText(attributes.isNull("effect") || attributes.optString("effect").isBlank()
                ? activity.getString(Setting.EFFECT.label)
                : activity.getString(R.string.power_label_detail, activity.getString(Setting.EFFECT.label),
                        attributes.optString("effect")));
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
            case HUE -> colorEditor(editor, options, attributes);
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

    private void colorEditor(Dialog editor, NordicPanel options, JSONObject attributes) {
        var visuals = HomeVisual.cream(activity);
        var hs = attributes.optJSONArray("hs_color");
        int[] hue = {hs != null && hs.length() == 2 ? (int) Math.round(hs.optDouble(0, 0)) : 0};
        var preview = options.status();
        preview.setTextSize(20);
        preview.setGravity(Gravity.CENTER);
        int inset = HomeVisual.dp(activity, HomeVisual.SECTION_GAP);
        Runnable paint = () -> {
            int shown = Color.HSVToColor(new float[]{hue[0], 1f, 1f});
            preview.setText(activity.getString(R.string.light_hue_degrees, hue[0]));
            preview.setBackground(visuals.shape(shown, HomeVisual.SHEET_RADIUS, Color.TRANSPARENT));
            preview.setTextColor(androidx.core.graphics.ColorUtils.calculateLuminance(shown) > 0.5 ? Color.BLACK : Color.WHITE);
            preview.setPadding(inset, inset, inset, inset);
        };
        var bar = new androidx.appcompat.widget.AppCompatSeekBar(activity);
        bar.setMin(0);
        bar.setMax(360);
        bar.setKeyProgressIncrement(10);
        bar.setProgress(hue[0]);
        bar.setContentDescription(activity.getText(R.string.light_hue));
        visuals.styleScaleSlider(bar, HUES, visuals.primary, inset);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                hue[0] = progress;
                paint.run();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        options.content.addView(bar, new LinearLayout.LayoutParams(-1, HomeVisual.dp(activity, HomeVisual.TOUCH_TARGET)));
        paint.run();
        options.compactAction(options.content, "off".equals(observation.optString("state"))
                ? R.string.power_apply_and_turn_on : R.string.kettle_apply,
                view -> apply(editor, Setting.HUE, new JSONArray().put(hue[0]).put(100))).requestFocus();
        LinearLayout row = null;
        for (int i = 0; i < PALETTE.length; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(activity);
                options.content.addView(row);
            }
            var swatch = PALETTE[i];
            var button = options.compactAction(row, swatch.label, view -> apply(editor, Setting.HUE,
                    new JSONArray().put(swatch.hue).put(swatch.saturation)));
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(dot(visuals, swatch), null, null, null);
        }
    }

    private android.graphics.drawable.Drawable dot(HomeVisual visuals, Swatch swatch) {
        var dot = visuals.shape(Color.HSVToColor(new float[]{swatch.hue, swatch.saturation / 100f, 1f}),
                HomeVisual.PILL_RADIUS, visuals.border);
        int size = HomeVisual.dp(activity, 12);
        dot.setSize(size, size);
        return dot;
    }

    private void apply(Dialog editor, Setting setting, Object value) {
        editor.dismiss();
        load(setting, value);
    }
}
