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
    private final LinearLayout header;
    private final LinearLayout body;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = () -> load(false);
    private final StringBuilder code = new StringBuilder();

    private JSONObject entity;
    private Mode selected;
    private String message;
    private List<String> openSensors = List.of();
    private boolean busy;
    /** The fingerprint opens by itself once per card, the first time a code is needed to disarm. */
    private boolean fingerprintOffered;
    private boolean viaFingerprint;
    private boolean alarmo;
    private double remaining;
    private long remainingAt;
    /** The card opens once its first state is drawn, so it never appears half built. */
    private boolean opened;
    private boolean closed;
    private final Runnable openAnyway = this::open;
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
        // The status card names the state; the sheet needs no title of its own.
        panel.heading.setVisibility(View.GONE);
        header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(header, new LinearLayout.LayoutParams(-1, -2));
        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(body);
        dialog.setOnDismissListener(ignored -> {
            closed = true;
            handler.removeCallbacks(poll);
            handler.removeCallbacks(openAnyway);
        });
        dialog.setOnKeyListener((ignored, key, event) -> typed(key, event));
    }

    void show() {
        load(true);
        // On a slow connection open with what the dashboard already knows instead of waiting.
        handler.postDelayed(openAnyway, 1200);
    }

    private void open() {
        handler.removeCallbacks(openAnyway);
        if (opened || closed || activity.isDestroyed()) return;
        opened = true;
        if (entity == null && header.getChildCount() == 0) {
            statusHeader(R.drawable.ic_shield, stateText(activity, device.state(), ""), "", false);
            footer();
        }
        panel.showCompactDialog(dialog);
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
                if (closed || activity.isDestroyed()) return;
                alarmo = alarmoPanel;
                if (read == null) {
                    if (entity == null) {
                        header.removeAllViews();
                        body.removeAllViews();
                        statusHeader(R.drawable.ic_shield, activity.getString(R.string.alarm_error), "", false);
                        panel.compactAction(body, R.string.retry_connection, view -> load(true));
                        footer();
                        panel.resizeCompactDialog(dialog);
                        open();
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
                    // Arming failed at the end of the exit delay. Alarmo keeps these sensors on the
                    // disarmed state for good, so they are only shown when this card saw it happen.
                    var attributes = read.optJSONObject("attributes");
                    var open = attributes == null ? null : attributes.optJSONObject("open_sensors");
                    if (before.equals("arming") && read.optString("state").equals("disarmed") && open != null
                            && open.length() > 0) openSensors = names(open);
                    refresh.run();
                }
                render();
                open();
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
        boolean counting = state.equals("arming") || state.equals("pending");
        boolean needsCode = !attributes.isNull("code_format") && !attributes.optString("code_format").isEmpty();

        header.removeAllViews();
        body.removeAllViews();
        if (counting) {
            countdownHeader(state, text, attributes);
        } else if (state.equals("triggered")) {
            triggeredHeader(attributes);
        } else {
            String hint = message != null ? message
                    : state.equals("disarmed") && openSensors.isEmpty() ? activity.getString(R.string.alarm_ready) : "";
            int icon = active(state) ? R.drawable.ic_alarm_armed : R.drawable.ic_shield;
            statusHeader(icon, text, hint, active(state));
        }
        if (unavailable) {
            footer();
            panel.resizeCompactDialog(dialog);
            return;
        }
        if (state.equals("disarmed")) {
            int features = attributes.optInt("supported_features");
            var modes = new ArrayList<Mode>();
            for (Mode mode : Mode.values()) if ((features & mode.feature) != 0) modes.add(mode);
            if (modes.isEmpty()) {
                text(body, R.string.alarm_no_modes);
            } else {
                if (selected == null || !modes.contains(selected)) selected = modes.get(0);
                var modeCard = section(R.string.alarm_activate);
                modeGrid(modeCard, modes);
                LinearLayout actions = modeCard;
                if (needsCode) actions = keypad();
                if (!openSensors.isEmpty()) {
                    failure(!needsCode || code.length() > 0);
                } else {
                    Button arm = panel.compactAction(actions, 0, view -> command(selected, false));
                    arm.setText(withIcon(R.drawable.ic_alarm_armed,
                            activity.getString(R.string.alarm_arm_mode, activity.getString(selected.label))));
                    if (!quick) panel.stylePrimary(arm);
                    arm.setGravity(Gravity.CENTER);
                    arm.setEnabled(!needsCode || code.length() > 0);
                }
            }
        } else {
            LinearLayout actions = counting && !needsCode && header.getChildCount() > 0
                    ? (LinearLayout) header.getChildAt(0) : body;
            if (needsCode) actions = keypad(fingerprint());
            Button disarm = panel.compactAction(actions, state.equals("arming") ? R.string.alarm_cancel : R.string.alarm_disarm,
                    view -> command(null, false));
            disarm.setGravity(Gravity.CENTER);
            if (state.equals("triggered") || state.equals("pending")) danger(disarm);
            else if (state.equals("arming") && !quick) AlarmLook.key(disarm, HomeVisual.PILL_RADIUS);
            else if (!quick) panel.stylePrimary(disarm);
            disarm.setEnabled(!needsCode || code.length() > 0);
        }
        footer();
        panel.resizeCompactDialog(dialog);
    }

    private int ink() {
        return quick ? Color.WHITE : HomeVisual.INK;
    }

    private int muted() {
        return quick ? 0xccffffff : HomeVisual.MUTED;
    }

    private LinearLayout card() {
        var card = AlarmLook.card(activity, quick);
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = HomeVisual.dp(activity, 10);
        (header.getChildCount() == 0 && body.getChildCount() == 0 ? header : body).addView(card, placement);
        return card;
    }

    private LinearLayout section(int label) {
        var card = card();
        card.addView(AlarmLook.label(activity, activity.getText(label), quick, false));
        return card;
    }

    /** Icon in a circle, the state and one line under it, as in the approved card. */
    private void statusHeader(int icon, CharSequence title, CharSequence hint, boolean armed) {
        var card = card();
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int fill = quick ? 0x33ffffff : armed ? HomeVisual.NAVY : AlarmLook.KEY;
        int tint = quick || armed ? Color.WHITE : HomeVisual.INK;
        int size = HomeVisual.dp(activity, 56);
        card.addView(AlarmLook.badge(activity, icon, fill, tint, 56), new LinearLayout.LayoutParams(size, size));
        var texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        var name = new TextView(activity);
        name.setText(title);
        name.setTextSize(20);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        name.setTextColor(ink());
        texts.addView(name);
        if (hint != null && hint.length() > 0) {
            var line = new TextView(activity);
            line.setText(hint);
            line.setTextSize(14);
            line.setTextColor(message != null && hint.equals(message) ? (quick ? Color.WHITE : ALARM_RED) : muted());
            texts.addView(line);
        }
        texts.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var placement = new LinearLayout.LayoutParams(0, -2, 1);
        placement.setMarginStart(HomeVisual.dp(activity, 14));
        card.addView(texts, placement);
    }

    /** Exit or entry delay: a ring with the time left, the state and what to do. */
    private void countdownHeader(String state, String title, JSONObject attributes) {
        var card = card();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        double left = Math.max(0, remaining - (android.os.SystemClock.elapsedRealtime() - remainingAt) / 1000.0);
        int whole = (int) Math.ceil(left);
        int total = Math.max(attributes.optInt("delay", 0), whole);
        boolean entry = state.equals("pending");
        var ring = new AlarmLook.Ring(activity, quick, entry ? ALARM_RED : quick ? Color.WHITE : HomeVisual.NAVY);
        ring.set(total == 0 ? 0 : (float) (left / total),
                remaining > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d", whole / 60, whole % 60) : "");
        int size = HomeVisual.dp(activity, 120);
        var ringPlacement = new LinearLayout.LayoutParams(size, size);
        ringPlacement.topMargin = HomeVisual.dp(activity, 4);
        card.addView(ring, ringPlacement);
        var name = new TextView(activity);
        name.setText(title);
        name.setTextSize(20);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        name.setTextColor(ink());
        name.setGravity(Gravity.CENTER);
        name.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var namePlacement = new LinearLayout.LayoutParams(-2, -2);
        namePlacement.topMargin = HomeVisual.dp(activity, 10);
        card.addView(name, namePlacement);
        var hint = new TextView(activity);
        hint.setText(message != null ? message
                : activity.getString(entry ? R.string.alarm_pending_hint : R.string.alarm_arming_hint));
        hint.setTextSize(14);
        hint.setTextColor(muted());
        hint.setGravity(Gravity.CENTER);
        card.addView(hint);
    }

    /** Red card: the alarm is sounding, which sensors set it off and when. */
    private void triggeredHeader(JSONObject attributes) {
        var card = card();
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(HomeVisual.shape(ALARM_RED, HomeVisual.dp(activity, HomeVisual.TILE_RADIUS)));
        int size = HomeVisual.dp(activity, 56);
        card.addView(AlarmLook.badge(activity, R.drawable.ic_alarm_alert, 0x33ffffff, Color.WHITE, 56),
                new LinearLayout.LayoutParams(size, size));
        var texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        var name = new TextView(activity);
        name.setText(R.string.alarm_triggered);
        name.setTextSize(20);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        name.setTextColor(Color.WHITE);
        texts.addView(name);
        var parts = new ArrayList<String>();
        String sensors = sensorNames(attributes.optJSONObject("open_sensors"));
        if (!sensors.isEmpty()) parts.add(sensors);
        String time = clock(entity.optString("last_changed"));
        if (!time.isEmpty()) parts.add(time);
        if (message != null) parts.add(message);
        if (!parts.isEmpty()) {
            var line = new TextView(activity);
            line.setText(String.join(" · ", parts));
            line.setTextSize(14);
            line.setTextColor(0xe6ffffff);
            texts.addView(line);
        }
        texts.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var placement = new LinearLayout.LayoutParams(0, -2, 1);
        placement.setMarginStart(HomeVisual.dp(activity, 14));
        card.addView(texts, placement);
    }

    private String clock(String iso) {
        try {
            var at = java.time.OffsetDateTime.parse(iso).atZoneSameInstant(java.time.ZoneId.systemDefault());
            return android.text.format.DateFormat.getTimeFormat(activity).format(java.util.Date.from(at.toInstant()));
        } catch (RuntimeException unreadable) {
            return "";
        }
    }

    /** Button text with a small line icon before it, centred like the text. */
    private CharSequence withIcon(int resource, String text) {
        return AlarmLook.glyph(activity, resource, Color.WHITE, text);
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

    private void modeGrid(LinearLayout parent, List<Mode> modes) {
        int columns = modes.size() == 3 ? 3 : 2;
        for (int first = 0; first < modes.size(); first += columns) {
            var row = new NordicPanel.EqualHeightRow(activity);
            var placement = new LinearLayout.LayoutParams(-1, -2);
            placement.topMargin = HomeVisual.dp(activity, first == 0 ? 2 : 8);
            parent.addView(row, placement);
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
                button.setMinHeight(HomeVisual.dp(activity, 72));
                button.setSelected(mode == selected);
                if (!quick) {
                    if (mode == selected) AlarmLook.selected(button, 16);
                    else AlarmLook.key(button, 16);
                }
                androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(button, ColorStateList.valueOf(
                        mode == selected ? (quick ? HomeVisual.INK : Color.WHITE) : quick ? Color.WHITE : HomeVisual.INK));
            }
            if (modes.size() - first < columns) {
                var spacer = new LinearLayout.LayoutParams(0, 0, 1f);
                spacer.setMarginStart(HomeVisual.dp(activity, 8));
                row.addView(new View(activity), spacer);
            }
        }
    }

    /** Code card: dots for the digits typed and a 3 × 4 pad. Returns the card for the action under it. */
    private LinearLayout keypad() {
        return keypad(false);
    }

    /** Whether this phone keeps the code behind the fingerprint (phones only, not the TV quick panel). */
    private boolean fingerprint() {
        return !quick && activity.isPhoneClient() && AlarmFingerprint.saved(activity);
    }

    private void disarmWithFingerprint() {
        if (busy || entity == null || closed) return;
        String subtitle = stateText(activity, entity.optString("state"),
                entity.optJSONObject("attributes") == null ? "" : entity.optJSONObject("attributes").optString("arm_mode"));
        AlarmFingerprint.read(activity, subtitle, result -> {
            if (closed || activity.isDestroyed()) return;
            if (result.invalid()) {
                message = activity.getString(R.string.alarm_fingerprint_stale);
                render();
                return;
            }
            if (result.code() == null) return;
            code.setLength(0);
            code.append(result.code());
            viaFingerprint = true;
            command(null, false);
        });
    }

    private LinearLayout keypad(boolean fingerprint) {
        var card = card();
        if (fingerprint) {
            Button finger = panel.compactAction(card, 0, view -> disarmWithFingerprint());
            finger.setText(AlarmLook.glyph(activity, R.drawable.ic_alarm_fingerprint, Color.WHITE,
                    activity.getString(R.string.alarm_fingerprint)));
            finger.setGravity(Gravity.CENTER);
            panel.stylePrimary(finger);
            var spacer = new View(activity);
            card.addView(spacer, new LinearLayout.LayoutParams(-1, HomeVisual.dp(activity, 12)));
            if (!fingerprintOffered) {
                fingerprintOffered = true;
                // After the card is on screen, so the system sheet opens over it.
                handler.postDelayed(() -> {
                    if (dialog.isShowing()) disarmWithFingerprint();
                }, 350);
            }
        }
        card.addView(AlarmLook.label(activity, activity.getText(fingerprint ? R.string.alarm_fingerprint_or_code
                : R.string.alarm_code), quick, true), new LinearLayout.LayoutParams(-1, -2));
        var dots = new LinearLayout(activity);
        dots.setGravity(Gravity.CENTER);
        dots.setContentDescription(activity.getString(R.string.alarm_code));
        int shown = Math.max(4, code.length());
        int size = HomeVisual.dp(activity, 12);
        for (int i = 0; i < shown; i++) {
            var dot = new View(activity);
            var fill = new GradientDrawable();
            fill.setShape(GradientDrawable.OVAL);
            int color = quick ? Color.WHITE : HomeVisual.NAVY;
            if (i < code.length()) fill.setColor(color);
            else fill.setStroke(HomeVisual.dp(activity, 2), quick ? 0x99ffffff : 0xff8a8f9c);
            dot.setBackground(fill);
            var placement = new LinearLayout.LayoutParams(size, size);
            placement.setMargins(HomeVisual.dp(activity, 6), 0, HomeVisual.dp(activity, 6), 0);
            dots.addView(dot, placement);
        }
        var dotsPlacement = new LinearLayout.LayoutParams(-1, -2);
        dotsPlacement.topMargin = HomeVisual.dp(activity, 6);
        dotsPlacement.bottomMargin = HomeVisual.dp(activity, 6);
        card.addView(dots, dotsPlacement);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<"};
        for (int first = 0; first < keys.length; first += 3) {
            var row = new NordicPanel.EqualHeightRow(activity);
            var placement = new LinearLayout.LayoutParams(-1, -2);
            placement.topMargin = HomeVisual.dp(activity, 6);
            card.addView(row, placement);
            for (int i = first; i < first + 3; i++) {
                String key = keys[i];
                Button button = panel.compactAction(row, 0, view -> press(key));
                button.setGravity(Gravity.CENTER);
                if (!quick) AlarmLook.key(button, 12);
                if (key.equals("<")) {
                    // An image in the text keeps the icon centred like the digits.
                    button.setText(AlarmLook.glyph(activity, R.drawable.ic_alarm_backspace, quick ? Color.WHITE : HomeVisual.INK, ""));
                    button.setContentDescription(activity.getString(R.string.alarm_delete_digit));
                } else if (key.isEmpty()) {
                    button.setVisibility(View.INVISIBLE);
                } else {
                    button.setText(key);
                    button.setTextSize(20);
                }
            }
        }
        return card;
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
        warning.setTextColor(AlarmLook.WARNING_TEXT);
        warning.setBackground(HomeVisual.shape(AlarmLook.WARNING_SURFACE, HomeVisual.dp(activity, HomeVisual.TILE_RADIUS)));
        int pad = HomeVisual.dp(activity, 12);
        warning.setPadding(pad, pad, pad, pad);
        warning.setCompoundDrawablesRelative(tinted(R.drawable.ic_alarm_alert, AlarmLook.WARNING_TEXT), null, null, null);
        warning.setCompoundDrawablePadding(HomeVisual.dp(activity, 10));
        warning.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = HomeVisual.dp(activity, 10);
        body.addView(warning, placement);
        var row = new LinearLayout(activity);
        var rowPlacement = new LinearLayout.LayoutParams(-1, -2);
        rowPlacement.topMargin = HomeVisual.dp(activity, 4);
        body.addView(row, rowPlacement);
        Button retry = panel.compactAction(row, R.string.alarm_retry, view -> command(selected, false));
        retry.setGravity(Gravity.CENTER);
        if (!quick && alarmo) AlarmLook.key(retry, HomeVisual.PILL_RADIUS);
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
        boolean fingerprintUsed = viaFingerprint;
        viaFingerprint = false;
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
            // A refused arm still changes the entity (its open sensors), so judge by the state it is in now.
            String now = after == null ? "" : after.optString("state");
            boolean ok = changed && (mode == null ? now.equals("disarmed") : !now.equals("disarmed"));
            boolean error = failed;
            JSONObject latest = after;
            activity.runOnUiThread(() -> {
                if (closed || activity.isDestroyed()) return;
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
                        if (fingerprintUsed) {
                            // The code changed since it was saved: ask for the new one through the settings.
                            AlarmFingerprint.forget(activity);
                            message = activity.getString(R.string.alarm_fingerprint_stale);
                        } else {
                            message = activity.getString(typed.isEmpty() ? R.string.alarm_code_needed : R.string.alarm_wrong_code);
                        }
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
