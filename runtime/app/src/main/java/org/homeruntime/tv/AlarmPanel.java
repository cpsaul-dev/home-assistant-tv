package org.homeruntime.tv;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Card for an alarm panel (Alarmo or any alarm_control_panel): arm in a mode, disarm, code pad. */
final class AlarmPanel {
    static final int ALARM_RED = 0xffb3372f;

    /** Arm modes in the order they are offered, with Home Assistant's feature bit and service suffix. */
    enum Mode {
        AWAY("away", "armed_away", 2, R.string.alarm_mode_away, R.drawable.ic_alarm_away),
        HOME("home", "armed_home", 1, R.string.alarm_mode_home, R.drawable.ic_room_home),
        NIGHT("night", "armed_night", 4, R.string.alarm_mode_night, R.drawable.ic_weather_moon),
        VACATION("vacation", "armed_vacation", 32, R.string.alarm_mode_vacation, R.drawable.ic_alarm_vacation),
        CUSTOM("custom_bypass", "armed_custom_bypass", 16, R.string.alarm_mode_custom, R.drawable.ic_alarm_custom);

        final String service;
        final String state;
        final int feature;
        final int label;
        final int icon;

        Mode(String service, String state, int feature, int label, int icon) {
            this.service = service;
            this.state = state;
            this.feature = feature;
            this.label = label;
            this.icon = icon;
        }

        static Mode ofState(String state) {
            for (Mode mode : values()) if (mode.state.equals(state)) return mode;
            return null;
        }
    }

    /** Tile and card text for an alarm state, such as "Armed · Away". */
    static String stateText(android.content.Context context, String state, String armMode) {
        Mode mode = Mode.ofState(armMode == null || armMode.isEmpty() ? state : armMode);
        String modeName = mode == null ? "" : context.getString(mode.label);
        return switch (state) {
            case "disarmed" -> context.getString(R.string.alarm_disarmed);
            case "arming" -> mode == null ? context.getString(R.string.alarm_activating)
                    : context.getString(R.string.alarm_arming_mode, modeName);
            case "pending" -> context.getString(R.string.alarm_pending);
            case "triggered" -> context.getString(R.string.alarm_triggered);
            default -> mode != null ? context.getString(R.string.alarm_armed_mode, modeName)
                    : context.getString(Appliance.state(new HomeAssistant.Device("alarm_control_panel.x", "", state, null, false)));
        };
    }

    static boolean active(String state) {
        return state != null && (state.startsWith("armed_") || state.equals("arming")
                || state.equals("pending") || state.equals("triggered"));
    }

    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final HomeAssistant.Device device;
    private final Executor worker;
    private final BooleanSupplier connected;
    private final Runnable refresh;
    private final Runnable settings;
    private final boolean quick;
    private final Dialog dialog;
    private final NordicPanel panel;
    private final TextView status;
    private final TextView detail;
    private final LinearLayout body;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = () -> load(false);
    private final StringBuilder code = new StringBuilder();

    private JSONObject entity;
    private Mode selected;
    private String message;
    private List<String> openSensors = List.of();
    private boolean busy;
    private boolean alarmo;
    private double remaining;
    private long remainingAt;
    private final java.util.Map<String, String> names = new java.util.concurrent.ConcurrentHashMap<>();

    AlarmPanel(HomeActivity activity, HomeAssistant connection, HomeAssistant.Device device, Executor worker,
               BooleanSupplier connected, boolean quick, Runnable refresh, Runnable settings) {
        this.activity = activity;
        this.connection = connection;
        this.device = device;
        this.worker = worker;
        this.connected = connected;
        this.quick = quick;
        this.refresh = refresh;
        this.settings = settings;
        dialog = new CardReturn(activity, device.id());
        panel = new NordicPanel(activity, R.string.alarm_title, true, quick);
        if (!device.label().isBlank()) panel.heading.setText(device.label());
        status = panel.compactStatus(R.drawable.ic_shield);
        status.setTextSize(19);
        detail = panel.status();
        detail.setTextSize(14);
        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(body);
        dialog.setOnDismissListener(ignored -> handler.removeCallbacks(poll));
        dialog.setOnKeyListener((ignored, key, event) -> typed(key, event));
    }

    void show() {
        status.setText(stateText(activity, device.state(), ""));
        detail.setVisibility(View.GONE);
        footer();
        panel.showCompactDialog(dialog);
        load(true);
    }

    private boolean live() {
        return dialog.isShowing() && !activity.isDestroyed() && connected.getAsBoolean();
    }

    private void load(boolean first) {
        handler.removeCallbacks(poll);
        if (!first && !live()) return;
        worker.execute(() -> {
            JSONObject latest = null;
            double left = 0;
            boolean isAlarmo = alarmo;
            try {
                latest = connection.alarm(device.id());
                if (first) isAlarmo = connection.alarmoEntity(device.id());
                String state = latest.optString("state");
                if (isAlarmo && (state.equals("arming") || state.equals("pending"))) left = connection.alarmCountdown(device.id());
                resolve(latest);
            } catch (Exception unavailable) {
                // Shown below as a connection error; the next poll tries again.
            }
            JSONObject read = latest;
            double seconds = left;
            boolean alarmoPanel = isAlarmo;
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing() || activity.isDestroyed()) return;
                alarmo = alarmoPanel;
                if (read == null) {
                    if (entity == null) {
                        status.setText(R.string.alarm_error);
                        body.removeAllViews();
                        panel.compactAction(body, R.string.retry_connection, view -> load(true));
                        panel.resizeCompactDialog(dialog);
                    }
                    handler.postDelayed(poll, 5000);
                    return;
                }
                String before = entity == null ? "" : entity.optString("state");
                entity = read;
                remaining = seconds;
                remainingAt = android.os.SystemClock.elapsedRealtime();
                if (!before.equals(read.optString("state")) && !before.isEmpty()) {
                    code.setLength(0);
                    openSensors = List.of();
                    refresh.run();
                }
                render();
                String state = read.optString("state");
                handler.postDelayed(poll, state.equals("arming") || state.equals("pending") || state.equals("triggered") ? 1000 : 5000);
            });
        });
    }

    private void render() {
        if (busy) return;
        String state = entity.optString("state");
        var attributes = entity.optJSONObject("attributes");
        if (attributes == null) attributes = new JSONObject();
        String armMode = attributes.optString("arm_mode", "");
        if ("null".equals(armMode)) armMode = "";
        boolean unavailable = state.equals("unavailable") || state.equals("unknown");
        String text = unavailable ? activity.getString(R.string.home_tile_unavailable) : stateText(activity, state, armMode);
        String countdown = "";
        if ((state.equals("arming") || state.equals("pending")) && remaining > 0) {
            double left = remaining - (android.os.SystemClock.elapsedRealtime() - remainingAt) / 1000.0;
            int whole = (int) Math.max(0, Math.ceil(left));
            countdown = String.format(java.util.Locale.ROOT, "%d:%02d", whole / 60, whole % 60);
        }
        NordicPanel.updateText(status, countdown.isEmpty() ? text : text + " · " + countdown);
        int icon = state.equals("triggered") || state.equals("pending") ? R.drawable.ic_alarm_alert
                : active(state) ? R.drawable.ic_alarm_armed : R.drawable.ic_shield;
        status.setCompoundDrawablesRelative(state.equals("triggered") && !quick ? tinted(icon, ALARM_RED) : icon(icon),
                null, null, null);
        status.setTextColor(state.equals("triggered") && !quick ? ALARM_RED : quick ? Color.WHITE : HomeVisual.INK);

        String hint = "";
        if (state.equals("arming")) hint = activity.getString(R.string.alarm_arming_hint);
        else if (state.equals("pending")) hint = activity.getString(R.string.alarm_pending_hint);
        else if (state.equals("triggered")) hint = sensorNames(attributes.optJSONObject("open_sensors"));
        else if (state.equals("disarmed") && message == null && openSensors.isEmpty()
                && (attributes.optJSONObject("open_sensors") == null || attributes.optJSONObject("open_sensors").length() == 0))
            hint = activity.getString(R.string.alarm_ready);
        if (message != null) hint = message;
        detail.setText(hint);
        detail.setVisibility(hint.isEmpty() ? View.GONE : View.VISIBLE);

        body.removeAllViews();
        if (unavailable) {
            footer();
            panel.resizeCompactDialog(dialog);
            return;
        }
        boolean needsCode = !attributes.isNull("code_format") && !attributes.optString("code_format").isEmpty();
        if (state.equals("disarmed")) {
            int features = attributes.optInt("supported_features");
            var modes = new ArrayList<Mode>();
            for (Mode mode : Mode.values()) if ((features & mode.feature) != 0) modes.add(mode);
            if (modes.isEmpty()) {
                text(body, R.string.alarm_no_modes);
            } else {
                if (selected == null || !modes.contains(selected)) selected = modes.get(0);
                // Alarmo keeps the open sensors when arming failed, also at the end of the exit delay.
                var open = attributes.optJSONObject("open_sensors");
                if (openSensors.isEmpty() && open != null && open.length() > 0) openSensors = names(open);
                modeGrid(modes);
                if (needsCode) keypad();
                if (!openSensors.isEmpty()) {
                    failure(!needsCode || code.length() > 0);
                } else {
                    Button arm = panel.compactAction(body, 0, view -> command(selected, false));
                    arm.setText(activity.getString(R.string.alarm_arm_mode, activity.getString(selected.label)));
                    if (!quick) panel.stylePrimary(arm);
                    arm.setGravity(Gravity.CENTER);
                    arm.setEnabled(!needsCode || code.length() > 0);
                }
            }
        } else {
            if (needsCode) keypad();
            Button disarm = panel.compactAction(body, state.equals("arming") ? R.string.alarm_cancel : R.string.alarm_disarm,
                    view -> command(null, false));
            disarm.setGravity(Gravity.CENTER);
            if (state.equals("triggered") || state.equals("pending")) danger(disarm);
            else if (!quick) panel.stylePrimary(disarm);
            disarm.setEnabled(!needsCode || code.length() > 0);
        }
        footer();
        panel.resizeCompactDialog(dialog);
    }

    private void footer() {
        var row = new LinearLayout(activity);
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = HomeVisual.dp(activity, 12);
        body.addView(row, placement);
        if (settings != null && alarmo && !quick) {
            panel.compactAction(row, R.string.alarm_settings, view -> {
                dialog.dismiss();
                settings.run();
            });
        }
        if (!activity.isPhoneClient() || quick || row.getChildCount() == 0) {
            var back = panel.compactAction(row, R.string.setup_guide_back, view -> dialog.dismiss());
            if (!activity.isPhoneClient()) back.setFocusableInTouchMode(true);
        }
    }

    private void modeGrid(List<Mode> modes) {
        int columns = modes.size() == 3 ? 3 : 2;
        for (int first = 0; first < modes.size(); first += columns) {
            var row = new NordicPanel.EqualHeightRow(activity);
            var placement = new LinearLayout.LayoutParams(-1, -2);
            placement.topMargin = HomeVisual.dp(activity, 6);
            body.addView(row, placement);
            for (int i = first; i < Math.min(modes.size(), first + columns); i++) {
                Mode mode = modes.get(i);
                Button button = panel.compactAction(row, mode.label, view -> {
                    selected = mode;
                    openSensors = List.of();
                    message = null;
                    render();
                });
                panel.presetIcon(button, mode.icon);
                button.setGravity(Gravity.CENTER);
                button.setMinHeight(HomeVisual.dp(activity, 64));
                button.setSelected(mode == selected);
                if (mode == selected && !quick) panel.stylePrimary(button);
                if (mode == selected) androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(button,
                        ColorStateList.valueOf(quick ? HomeVisual.INK : Color.WHITE));
            }
            if (modes.size() - first < columns) {
                var spacer = new LinearLayout.LayoutParams(0, 0, 1f);
                spacer.setMarginStart(HomeVisual.dp(activity, 8));
                row.addView(new View(activity), spacer);
            }
        }
    }

    private void keypad() {
        var dots = new TextView(activity);
        StringBuilder shown = new StringBuilder();
        for (int i = 0; i < code.length(); i++) shown.append(i == 0 ? "" : " ").append('\u25CF');
        dots.setText(code.length() == 0 ? activity.getString(R.string.alarm_code) : shown);
        dots.setTextSize(code.length() == 0 ? 14 : 20);
        dots.setTextColor(quick ? Color.WHITE : HomeVisual.MUTED);
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(0, HomeVisual.dp(activity, 12), 0, HomeVisual.dp(activity, 2));
        dots.setContentDescription(activity.getString(R.string.alarm_code));
        body.addView(dots, new LinearLayout.LayoutParams(-1, -2));
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<"};
        for (int first = 0; first < keys.length; first += 3) {
            var row = new NordicPanel.EqualHeightRow(activity);
            var placement = new LinearLayout.LayoutParams(-1, -2);
            placement.topMargin = HomeVisual.dp(activity, 6);
            body.addView(row, placement);
            for (int i = first; i < first + 3; i++) {
                String key = keys[i];
                Button button = panel.compactAction(row, 0, view -> press(key));
                button.setGravity(Gravity.CENTER);
                if (key.equals("<")) {
                    // An image in the text keeps the icon centred like the digits.
                    var glyph = new android.text.SpannableString(" ");
                    glyph.setSpan(new android.text.style.ImageSpan(icon(R.drawable.ic_alarm_backspace),
                            android.text.style.DynamicDrawableSpan.ALIGN_CENTER), 0, 1, 0);
                    button.setText(glyph);
                    button.setContentDescription(activity.getString(R.string.alarm_delete_digit));
                } else if (key.isEmpty()) {
                    button.setVisibility(View.INVISIBLE);
                } else {
                    button.setText(key);
                    button.setTextSize(20);
                }
            }
        }
    }

    private void press(String key) {
        if (busy) return;
        if (key.equals("<")) {
            if (code.length() > 0) code.setLength(code.length() - 1);
        } else if (code.length() < 16) {
            code.append(key);
        }
        message = null;
        render();
    }

    /** Digits typed on a keyboard or remote go to the code pad. */
    private boolean typed(int key, KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || entity == null) return false;
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) {
            press(String.valueOf(key - KeyEvent.KEYCODE_0));
            return true;
        }
        if (key == KeyEvent.KEYCODE_DEL && code.length() > 0) {
            press("<");
            return true;
        }
        return false;
    }

    private void failure(boolean ready) {
        var warning = new TextView(activity);
        warning.setText(activity.getString(R.string.alarm_failed) + "\n"
                + activity.getString(R.string.alarm_failed_open, String.join(", ", openSensors)));
        warning.setTextSize(14);
        warning.setTextColor(0xff6b4a10);
        warning.setBackground(HomeVisual.shape(0xfffdf2df, HomeVisual.dp(activity, HomeVisual.TILE_RADIUS)));
        int pad = HomeVisual.dp(activity, 12);
        warning.setPadding(pad, pad, pad, pad);
        warning.setCompoundDrawablesRelative(tinted(R.drawable.ic_alarm_alert, 0xff6b4a10), null, null, null);
        warning.setCompoundDrawablePadding(HomeVisual.dp(activity, 10));
        warning.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = HomeVisual.dp(activity, 6);
        body.addView(warning, placement);
        var row = new LinearLayout(activity);
        var rowPlacement = new LinearLayout.LayoutParams(-1, -2);
        rowPlacement.topMargin = HomeVisual.dp(activity, 6);
        body.addView(row, rowPlacement);
        Button retry = panel.compactAction(row, R.string.alarm_retry, view -> command(selected, false));
        retry.setGravity(Gravity.CENTER);
        retry.setEnabled(ready);
        if (alarmo) {
            Button force = panel.compactAction(row, R.string.alarm_force, view -> command(selected, true));
            force.setGravity(Gravity.CENTER);
            force.setEnabled(ready);
            if (!quick) panel.stylePrimary(force);
        } else if (!quick) {
            panel.stylePrimary(retry);
        }
    }

    private void command(Mode mode, boolean force) {
        if (busy || entity == null || !live()) return;
        busy = true;
        message = null;
        String typed = code.toString();
        for (int i = 0; i < body.getChildCount(); i++) disable(body.getChildAt(i));
        handler.removeCallbacks(poll);
        worker.execute(() -> {
            boolean changed = false;
            boolean failed = false;
            JSONObject after = null;
            try {
                changed = connection.alarmCommand(device.id(), mode == null ? null : mode.service, typed, force);
                after = connection.alarm(device.id());
                resolve(after);
            } catch (Exception error) {
                failed = true;
            }
            boolean ok = changed;
            boolean error = failed;
            JSONObject latest = after;
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing() || activity.isDestroyed()) return;
                busy = false;
                code.setLength(0);
                openSensors = List.of();
                if (latest != null) entity = latest;
                if (error) {
                    message = activity.getString(R.string.alarm_error);
                } else if (!ok) {
                    var attributes = latest == null ? null : latest.optJSONObject("attributes");
                    var open = attributes == null ? null : attributes.optJSONObject("open_sensors");
                    if (mode != null && open != null && open.length() > 0) {
                        openSensors = names(open);
                    } else {
                        message = activity.getString(typed.isEmpty() ? R.string.alarm_code_needed : R.string.alarm_wrong_code);
                    }
                } else {
                    refresh.run();
                }
                load(false);
                render();
            });
        });
    }

    private void disable(View view) {
        view.setEnabled(false);
        if (view instanceof LinearLayout group) for (int i = 0; i < group.getChildCount(); i++) disable(group.getChildAt(i));
    }

    private List<String> names(JSONObject sensors) {
        var result = new ArrayList<String>();
        var keys = sensors.keys();
        while (keys.hasNext()) result.add(friendly(keys.next()));
        return result;
    }

    private String sensorNames(JSONObject sensors) {
        return sensors == null || sensors.length() == 0 ? "" : String.join(", ", names(sensors));
    }

    private String friendly(String entityId) {
        return names.getOrDefault(entityId, entityId);
    }

    /** Looks up the names of the open sensors, on the worker thread. */
    private void resolve(JSONObject state) {
        var attributes = state == null ? null : state.optJSONObject("attributes");
        var open = attributes == null ? null : attributes.optJSONObject("open_sensors");
        if (open == null) return;
        var keys = open.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            if (!names.containsKey(id)) names.put(id, connection.friendlyName(id));
        }
    }

    private void text(LinearLayout parent, int label) {
        var view = new TextView(activity);
        view.setText(label);
        view.setTextColor(quick ? Color.WHITE : HomeVisual.MUTED);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, HomeVisual.dp(activity, 8), 0, HomeVisual.dp(activity, 8));
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private void danger(Button button) {
        var fill = new GradientDrawable();
        fill.setColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {android.R.attr.state_focused}, {}},
                new int[]{0xffe6ded5, 0xffcc4a40, ALARM_RED}));
        fill.setCornerRadius(HomeVisual.dp(activity, HomeVisual.PILL_RADIUS));
        button.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33ffffff), fill, null));
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{0xff625a56, Color.WHITE}));
    }

    private android.graphics.drawable.Drawable icon(int resource) {
        return tinted(resource, quick ? Color.WHITE : HomeVisual.INK);
    }

    private android.graphics.drawable.Drawable tinted(int resource, int color) {
        var drawable = androidx.appcompat.content.res.AppCompatResources.getDrawable(activity, resource).mutate();
        int size = HomeVisual.dp(activity, 24);
        drawable.setBounds(0, 0, size, size);
        drawable.setTint(color);
        return drawable;
    }
}
