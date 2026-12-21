package org.homeruntime.tv;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executor;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Alarmo's settings inside Hogar: modes and their delays, which sensors watch in each mode, people
 * and their codes, and push alerts. Everything is stored in Alarmo, so the web panel shows the same.
 */
final class AlarmSettings {
    private static final int[] DELAYS = {0, 10, 20, 30, 45, 60, 90, 120, 180, 300};
    private static final int[] RINGING = {60, 180, 300, 600, 900, 1800, 0};
    private static final String NOTICE_TRIGGERED = "Hogar: alarma disparada";
    private static final String NOTICE_FAILED = "Hogar: no se pudo activar";
    private static final Set<String> CANDIDATE_CLASSES = Set.of("door", "window", "opening", "garage_door", "motion",
            "occupancy", "presence", "smoke", "moisture", "gas", "carbon_monoxide", "safety", "tamper", "vibration", "sound");

    /** What Hogar read from Alarmo for one screen. */
    private record Snapshot(JSONObject config, String areaId, JSONObject modes, JSONObject sensors, JSONObject users,
                            JSONObject automations, boolean notices, String userId, JSONArray states,
                            java.util.Map<String, HomeAssistant.SensorLabel> labels) {}

    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final Executor worker;
    private final Runnable back;
    private Snapshot data;
    /** Last settings read, so reopening them shows at once while a fresh copy loads behind. */
    private static Snapshot cached;
    private static HomeAssistant cachedFor;
    /** Counts pages shown; a background read only redraws the page it was started for. */
    private int screen;
    private boolean busy;
    private boolean reverting;

    AlarmSettings(HomeActivity activity, HomeAssistant connection, Executor worker, Runnable back) {
        this.activity = activity;
        this.connection = connection;
        this.worker = worker;
        this.back = back;
    }

    /** Adds Alarmo if it is missing (it ships with Casa Server), then shows the settings. */
    void openOrAdd() {
        var panel = page(R.string.alarm_title, back);
        var status = panel.status();
        status.setText(R.string.checking);
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        worker.execute(() -> {
            int problem = 0;
            try {
                if (!connection.alarmoRunning()) {
                    activity.runOnUiThread(() -> status.setText(R.string.alarm_adding));
                    if (!connection.addAlarmo()) problem = R.string.alarm_missing;
                    else {
                        long until = android.os.SystemClock.elapsedRealtime() + 20_000;
                        while (!connection.alarmoRunning() && android.os.SystemClock.elapsedRealtime() < until) Thread.sleep(700);
                        if (!connection.alarmoRunning()) problem = R.string.alarm_error;
                    }
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception error) {
                problem = R.string.alarm_error;
            }
            int shown = problem;
            activity.runOnUiThread(() -> {
                if (!status.isAttachedToWindow()) return;
                if (shown != 0) status.setText(shown);
                else show();
            });
        });
    }

    void show() {
        if (data == null && cachedFor == connection) data = cached;
        if (data != null) {
            render();
            revalidate(this::render);
            return;
        }
        var panel = page(R.string.alarm_title, back);
        var status = panel.status();
        status.setText(R.string.checking);
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        reload(status, this::render);
    }

    private NordicPanel page(int title, Runnable onBack) {
        screen++;
        activity.setPanelBack(onBack);
        return new NordicPanel(activity, title, true);
    }

    private void reload(TextView status, Runnable done) {
        worker.execute(() -> {
            Snapshot read;
            try {
                read = read();
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    if (status.isAttachedToWindow()) status.setText(R.string.alarm_error);
                });
                return;
            }
            activity.runOnUiThread(() -> {
                if (!status.isAttachedToWindow() || activity.isDestroyed()) return;
                keep(read);
                done.run();
            });
        });
    }

    private void keep(Snapshot read) {
        data = read;
        cached = read;
        cachedFor = connection;
    }

    /**
     * Reads Alarmo again behind the page on screen and redraws it only if something changed there
     * (for example from the web panel), so changes made here never wait for the server.
     */
    private void revalidate(Runnable redraw) {
        int shown = screen;
        String before = signature(data);
        worker.execute(() -> {
            Snapshot read;
            try {
                read = read();
            } catch (Exception error) {
                return;
            }
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed()) return;
                keep(read);
                if (screen == shown && !busy && !signature(read).equals(before)) redraw.run();
            });
        });
    }

    private static String signature(Snapshot snapshot) {
        if (snapshot == null) return "";
        return snapshot.config() + "|" + snapshot.modes() + "|" + snapshot.sensors() + "|" + snapshot.users() + "|"
                + snapshot.automations() + "|" + snapshot.notices();
    }

    /** Shows {@code next} at once from what Hogar already has, then checks it against Alarmo behind it. */
    private void refresh(Runnable next) {
        next.run();
        revalidate(next);
    }

    private Snapshot read() throws Exception {
        var config = (JSONObject) connection.alarmo("config");
        var areas = (JSONObject) connection.alarmo("areas");
        var keys = areas.keys();
        if (!keys.hasNext()) throw new java.io.IOException("No Alarmo area");
        String areaId = keys.next();
        var area = areas.getJSONObject(areaId);
        var modes = area.optJSONObject("modes");
        var sensors = (JSONObject) connection.alarmo("sensors");
        var users = (JSONObject) connection.alarmo("users");
        var automations = (JSONObject) connection.alarmo("automations");
        boolean notices = false;
        String userId = "";
        try {
            notices = connection.hasService("casa_ntfy", "send");
            if (notices) userId = connection.currentUser().id();
        } catch (Exception unavailable) {
            notices = false;
        }
        java.util.Map<String, HomeAssistant.SensorLabel> labels;
        try {
            labels = connection.sensorLabels();
        } catch (Exception unavailable) {
            // Without the registries the list falls back to Home Assistant's own names.
            labels = java.util.Map.of();
        }
        return new Snapshot(config, areaId, modes == null ? new JSONObject() : modes, sensors, users, automations,
                notices && !userId.isEmpty(), userId, connection.allStates(), labels);
    }

    // ---- Main page ----------------------------------------------------------------------------

    private void render() {
        var panel = page(R.string.alarm_title, back);
        var modes = card(panel, R.string.alarm_modes);
        for (var mode : List.of(AlarmPanel.Mode.AWAY, AlarmPanel.Mode.HOME, AlarmPanel.Mode.NIGHT, AlarmPanel.Mode.VACATION)) {
            var entry = data.modes().optJSONObject(mode.state);
            navRow(modes, mode.icon, activity.getText(mode.label), modeSummary(entry), false, view -> showMode(mode));
        }

        var sensors = card(panel, R.string.alarm_sensors);
        int watching = data.sensors().length();
        CharSequence count = watching == 0 ? activity.getText(R.string.alarm_sensors_none)
                : watching == 1 ? activity.getText(R.string.alarm_sensors_one)
                : activity.getString(R.string.alarm_sensors_count, watching);
        navRow(sensors, 0, count, sensorSummary(), false, view -> showSensors());

        var codes = card(panel, R.string.alarm_codes);
        boolean anyCode = false;
        for (String id : keys(data.users())) {
            var user = data.users().optJSONObject(id);
            if (user == null) continue;
            if (!user.optString("code").isEmpty()) anyCode = true;
            navRow(codes, 0, user.optString("name"), permissions(user), false, view -> showPerson(user));
        }
        navRow(codes, 0, activity.getText(R.string.alarm_add_person), "", true, view -> showPerson(null));
        boolean hasCode = anyCode;
        configSwitch(panel, codes, R.string.alarm_code_arm, "code_arm_required", hasCode);
        configSwitch(panel, codes, R.string.alarm_code_disarm, "code_disarm_required", hasCode);
        if (hasCode && data.config().optBoolean("code_disarm_required") && AlarmFingerprint.supported(activity)) {
            fingerprintRow(panel, codes);
        }

        if (data.notices()) {
            var notices = card(panel, R.string.alarm_notices);
            noticeSwitch(panel, notices, R.string.alarm_notice_triggered, NOTICE_TRIGGERED, "triggered",
                    R.string.alarm_notice_triggered_message).setText(R.string.alarm_notice_triggered_detail);
            noticeSwitch(panel, notices, R.string.alarm_notice_failed, NOTICE_FAILED, "failed_to_arm",
                    R.string.alarm_notice_failed_message);
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    /** A settings card a shade lighter than the sheet, as in the approved design. */
    private LinearLayout card(NordicPanel panel, int heading) {
        var card = panel.settingsCard(heading);
        // Rows draw a hairline above themselves after the first child; an empty first child keeps that true without a heading.
        if (heading == 0) card.addView(new View(activity), new LinearLayout.LayoutParams(-1, 0));
        card.setBackground(HomeVisual.shape(AlarmLook.CARD, HomeVisual.dp(activity, HomeVisual.TILE_RADIUS)));
        return card;
    }

    /** A whole-row link: optional icon, title, detail and a chevron (or + to add). */
    private void navRow(LinearLayout card, int icon, CharSequence label, CharSequence detailText, boolean add,
                        View.OnClickListener listener) {
        var visual = HomeVisual.cream(activity);
        var row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(HomeVisual.dp(activity, 56));
        row.setPadding(0, HomeVisual.dp(activity, 6), HomeVisual.dp(activity, 4), HomeVisual.dp(activity, 6));
        if (icon != 0) {
            int size = HomeVisual.dp(activity, 24);
            var placement = new LinearLayout.LayoutParams(size, size);
            placement.setMarginEnd(HomeVisual.dp(activity, 14));
            row.addView(AlarmLook.rowIcon(activity, icon), placement);
        }
        var text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        var title = new TextView(activity);
        title.setText(label);
        title.setTextSize(16);
        title.setTextColor(visual.ink);
        text.addView(title);
        if (detailText != null && detailText.length() > 0) {
            var detail = new TextView(activity);
            detail.setText(detailText);
            detail.setTextSize(13);
            detail.setTextColor(visual.muted);
            text.addView(detail);
        }
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        var end = new TextView(activity);
        end.setText(add ? "+" : "\u203A");
        end.setTextSize(add ? 22 : 24);
        end.setTextColor(visual.muted);
        end.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(end, new LinearLayout.LayoutParams(-2, -2));
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(focusable());
        row.setContentDescription(detailText == null || detailText.length() == 0 ? label : label + ", " + detailText);
        row.setOnClickListener(listener);
        divider(card);
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Touch ripple and a remote-focus outline for whole rows. */
    private android.graphics.drawable.Drawable focusable() {
        var states = new android.graphics.drawable.StateListDrawable();
        var focused = HomeVisual.shape(AlarmLook.KEY, HomeVisual.dp(activity, 12));
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22262832), states,
                HomeVisual.shape(android.graphics.Color.WHITE, HomeVisual.dp(activity, 12)));
    }

    private void divider(LinearLayout card) {
        // The first child is the card's heading (or an empty spacer); rows after another row get a hairline.
        if (card.getChildCount() > 1) {
            var line = new View(activity);
            line.setBackgroundColor(HomeVisual.cream(activity).border);
            card.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, HomeVisual.dp(activity, 1) / 2)));
        }
    }

    /** Opt-in on this phone: the code is kept behind the fingerprint so the card can disarm with it. */
    private void fingerprintRow(NordicPanel panel, LinearLayout card) {
        boolean on = AlarmFingerprint.saved(activity);
        var detail = panel.switchRow(card, R.string.alarm_fingerprint, on, (toggle, checked) -> {
            if (reverting) return;
            if (checked) {
                revert(toggle);
                showFingerprintSetup();
            } else {
                AlarmFingerprint.forget(activity);
            }
        });
        detail.setText(R.string.alarm_fingerprint_detail);
        var row = (LinearLayout) ((View) detail.getParent()).getParent();
        int size = HomeVisual.dp(activity, 24);
        var placement = new LinearLayout.LayoutParams(size, size);
        placement.setMarginEnd(HomeVisual.dp(activity, 14));
        row.addView(AlarmLook.rowIcon(activity, R.drawable.ic_alarm_fingerprint), 0, placement);
    }

    private void showFingerprintSetup() {
        var panel = page(R.string.alarm_fingerprint, this::show);
        var intro = card(panel, 0);
        var text = new TextView(activity);
        text.setText(R.string.alarm_fingerprint_intro);
        text.setTextSize(15);
        text.setTextColor(HomeVisual.MUTED);
        text.setPadding(0, HomeVisual.dp(activity, 6), 0, HomeVisual.dp(activity, 6));
        intro.addView(text);

        var pad = card(panel, 0);
        pad.addView(AlarmLook.label(activity, activity.getText(R.string.alarm_code), false, true),
                new LinearLayout.LayoutParams(-1, -2));
        var typed = new StringBuilder();
        var dots = new LinearLayout(activity);
        dots.setGravity(Gravity.CENTER);
        var dotsPlacement = new LinearLayout.LayoutParams(-1, -2);
        dotsPlacement.topMargin = HomeVisual.dp(activity, 6);
        dotsPlacement.bottomMargin = HomeVisual.dp(activity, 6);
        pad.addView(dots, dotsPlacement);
        Button[] save = new Button[1];
        Runnable update = () -> {
            AlarmLook.dots(dots, typed.length(), false);
            if (save[0] != null) save[0].setEnabled(typed.length() > 0);
        };
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<"};
        for (int first = 0; first < keys.length; first += 3) {
            var row = new NordicPanel.EqualHeightRow(activity);
            var placement = new LinearLayout.LayoutParams(-1, -2);
            placement.topMargin = HomeVisual.dp(activity, 6);
            pad.addView(row, placement);
            for (int i = first; i < first + 3; i++) {
                String key = keys[i];
                Button button = panel.compactAction(row, 0, view -> {
                    if (key.equals("<")) {
                        if (typed.length() > 0) typed.setLength(typed.length() - 1);
                    } else if (typed.length() < 16) {
                        typed.append(key);
                    }
                    update.run();
                });
                button.setGravity(Gravity.CENTER);
                AlarmLook.key(button, 12);
                if (key.equals("<")) {
                    button.setText(AlarmLook.glyph(activity, R.drawable.ic_alarm_backspace, HomeVisual.INK, ""));
                    button.setContentDescription(activity.getString(R.string.alarm_delete_digit));
                } else if (key.isEmpty()) {
                    button.setVisibility(View.INVISIBLE);
                } else {
                    button.setText(key);
                    button.setTextSize(20);
                }
            }
        }
        save[0] = panel.compactAction(pad, 0, view -> AlarmFingerprint.save(activity, typed.toString(), saved -> {
            typed.setLength(0);
            if (saved) {
                show();
            } else {
                update.run();
                Toast.makeText(activity, R.string.alarm_fingerprint_failed, Toast.LENGTH_LONG).show();
            }
        }));
        save[0].setText(AlarmLook.glyph(activity, R.drawable.ic_alarm_fingerprint, android.graphics.Color.WHITE,
                activity.getString(R.string.alarm_fingerprint_save)));
        save[0].setGravity(Gravity.CENTER);
        panel.stylePrimary(save[0]);
        update.run();
        panel.action(R.string.setup_guide_back, view -> show());
        panel.show();
    }

    private CharSequence modeSummary(JSONObject mode) {
        if (mode == null || !mode.optBoolean("enabled")) return activity.getText(R.string.alarm_mode_off);
        int exit = mode.optInt("exit_time", 0), entry = mode.optInt("entry_time", 0);
        if (exit > 0 && entry > 0) return activity.getString(R.string.alarm_exit_entry, duration(exit), duration(entry));
        if (exit > 0) return activity.getString(R.string.alarm_exit_only, duration(exit));
        if (entry > 0) return activity.getString(R.string.alarm_entry_only, duration(entry));
        return activity.getText(R.string.alarm_no_delays);
    }

    private String duration(int seconds) {
        if (seconds == 0) return activity.getString(R.string.alarm_forever);
        if (seconds >= 120 && seconds % 60 == 0) return activity.getString(R.string.alarm_minutes, seconds / 60);
        return activity.getString(R.string.alarm_seconds, seconds);
    }

    private CharSequence sensorSummary() {
        var parts = new ArrayList<String>();
        int[] kinds = new int[4];
        for (String id : keys(data.sensors())) {
            switch (data.sensors().optJSONObject(id).optString("type")) {
                case "door" -> kinds[0]++;
                case "window" -> kinds[1]++;
                case "motion" -> kinds[2]++;
                default -> kinds[3]++;
            }
        }
        int[] labels = {R.string.alarm_kind_door, R.string.alarm_kind_window, R.string.alarm_kind_motion, R.string.alarm_kind_other};
        for (int i = 0; i < kinds.length; i++) {
            if (kinds[i] > 0) parts.add(kinds[i] + " " + activity.getString(labels[i]).toLowerCase(Locale.getDefault()));
        }
        return String.join(", ", parts);
    }

    private CharSequence permissions(JSONObject user) {
        boolean arm = user.optBoolean("can_arm"), disarm = user.optBoolean("can_disarm");
        return activity.getText(arm && disarm ? R.string.alarm_person_arm_disarm : arm ? R.string.alarm_person_arm
                : disarm ? R.string.alarm_person_disarm : R.string.alarm_person_none);
    }

    private void configSwitch(NordicPanel panel, LinearLayout card, int label, String key, boolean hasCode) {
        boolean on = data.config().optBoolean(key);
        var detail = panel.switchRow(card, label, on, (toggle, checked) -> {
            if (reverting) return;
            if (checked && !hasCode) {
                revert(toggle);
                Toast.makeText(activity, R.string.alarm_code_first, Toast.LENGTH_SHORT).show();
                return;
            }
            save(toggle, () -> {
                var body = new JSONObject().put(key, checked);
                // Changing mode while armed asks for the same code as arming.
                if (key.equals("code_arm_required")) body.put("code_mode_change_required", checked);
                return connection.saveAlarmo("config", body);
            }, () -> data.config().put(key, checked));
        });
        if (!hasCode && !on) detail.setText(R.string.alarm_code_first);
    }

    private TextView noticeSwitch(NordicPanel panel, LinearLayout card, int label, String name, String event, int message) {
        String existing = notice(name);
        return panel.switchRow(card, label, existing != null, (toggle, checked) -> save(toggle, () -> {
            String current = notice(name);
            if (!checked) {
                if (current != null) connection.saveAlarmo("automations",
                        new JSONObject().put("automation_id", current).put("remove", true));
                return null;
            }
            if (current != null) return null;
            var action = new JSONObject().put("service", "casa_ntfy.send").put("data", new JSONObject()
                    .put("user_id", data.userId()).put("title", activity.getString(R.string.alarm_notice_title))
                    .put("message", activity.getString(message)).put("priority", 5));
            var trigger = new JSONObject().put("event", event).put("area", data.areaId()).put("modes", new JSONArray());
            return connection.saveAlarmo("automations", new JSONObject().put("name", name).put("type", "notification")
                    .put("enabled", true).put("triggers", new JSONArray().put(trigger))
                    .put("actions", new JSONArray().put(action)));
        }, () -> revalidate(this::render)));
    }

    /** Id of the alert Hogar created for this user, if any. */
    private String notice(String name) {
        for (String id : keys(data.automations())) {
            var automation = data.automations().optJSONObject(id);
            if (automation == null || !name.equals(automation.optString("name"))) continue;
            var actions = automation.optJSONArray("actions");
            var first = actions == null ? null : actions.optJSONObject(0);
            var payload = first == null ? null : first.optJSONObject("data");
            if (payload != null && data.userId().equals(payload.optString("user_id"))) return id;
        }
        return null;
    }

    // ---- One mode -----------------------------------------------------------------------------

    private void showMode(AlarmPanel.Mode mode) {
        var panel = page(mode.label, this::show);
        var current = data.modes().optJSONObject(mode.state);
        boolean[] enabled = {current != null && current.optBoolean("enabled")};
        int[] exit = {current == null ? 60 : current.optInt("exit_time", 0)};
        int[] entry = {current == null ? 30 : current.optInt("entry_time", 0)};
        int[] ringing = {current == null ? 180 : current.optInt("trigger_time", 180)};
        var card = card(panel, 0);
        panel.switchRow(card, R.string.alarm_use_mode, enabled[0], (toggle, checked) -> enabled[0] = checked);
        stepper(panel, card, R.string.alarm_exit_time, DELAYS, exit);
        stepper(panel, card, R.string.alarm_entry_time, DELAYS, entry);
        stepper(panel, card, R.string.alarm_trigger_time, RINGING, ringing);
        var save = panel.primaryAction(R.string.alarm_save, null);
        save.setOnClickListener(view -> {
            var modes = new JSONObject();
            try {
                for (String key : keys(data.modes())) modes.put(key, data.modes().getJSONObject(key));
                modes.put(mode.state, new JSONObject().put("enabled", enabled[0]).put("exit_time", exit[0])
                        .put("entry_time", entry[0]).put("trigger_time", ringing[0]));
            } catch (JSONException impossible) {
                return;
            }
            save(save, () -> connection.saveAlarmo("area", new JSONObject().put("area_id", data.areaId()).put("modes", modes)),
                    () -> {
                        data.modes().put(mode.state, modes.getJSONObject(mode.state));
                        show();
                    });
        });
        panel.action(R.string.setup_guide_back, view -> show());
        panel.show();
    }

    private void stepper(NordicPanel panel, LinearLayout card, int label, int[] steps, int[] value) {
        var visual = HomeVisual.cream(activity);
        var row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(HomeVisual.dp(activity, 56));
        var title = new TextView(activity);
        title.setText(label);
        title.setTextSize(16);
        title.setTextColor(visual.ink);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        var shown = new TextView(activity);
        shown.setTextSize(16);
        shown.setTextColor(visual.ink);
        shown.setGravity(Gravity.CENTER);
        shown.setMinWidth(HomeVisual.dp(activity, 76));
        shown.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Runnable update = () -> shown.setText(value[0] == 0 && steps != RINGING
                ? activity.getString(R.string.alarm_seconds, 0) : duration(value[0]));
        Button less = round(row, "\u2212", R.string.alarm_less, label, view -> {
            value[0] = step(steps, value[0], -1);
            update.run();
        });
        row.addView(shown, new LinearLayout.LayoutParams(-2, -2));
        round(row, "+", R.string.alarm_more, label, view -> {
            value[0] = step(steps, value[0], 1);
            update.run();
        });
        update.run();
        if (card.getChildCount() > 1) {
            var divider = new View(activity);
            divider.setBackgroundColor(visual.border);
            card.addView(divider, new LinearLayout.LayoutParams(-1, Math.max(1, HomeVisual.dp(activity, 1) / 2)));
        }
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        less.setNextFocusLeftId(View.NO_ID);
    }

    private Button round(LinearLayout row, String text, int action, int label, View.OnClickListener listener) {
        var visual = HomeVisual.cream(activity);
        var button = new Button(activity);
        button.setText(text);
        button.setTextSize(20);
        button.setTextColor(visual.ink);
        button.setAllCaps(false);
        button.setPadding(0, 0, 0, 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        AlarmLook.key(button, HomeVisual.PILL_RADIUS);
        button.setContentDescription(activity.getString(action) + " · " + activity.getString(label));
        button.setOnClickListener(listener);
        int size = HomeVisual.dp(activity, HomeVisual.TOUCH_TARGET - 4);
        row.addView(button, new LinearLayout.LayoutParams(size, size));
        return button;
    }

    /** Next value in {@code steps}; 0 in the ringing list means no limit and sits at its end. */
    static int step(int[] steps, int current, int direction) {
        int index = 0;
        for (int i = 0; i < steps.length; i++) if (steps[i] == current) index = i;
        boolean found = false;
        for (int value : steps) if (value == current) found = true;
        if (!found) {
            index = 0;
            for (int i = 0; i < steps.length; i++) if (steps[i] != 0 && steps[i] <= current) index = i;
        }
        return steps[Math.max(0, Math.min(steps.length - 1, index + direction))];
    }

    // ---- Sensors ------------------------------------------------------------------------------

    private record Candidate(String id, String name, String deviceClass) {}

    private void showSensors() {
        var panel = page(R.string.alarm_sensors, this::show);
        var candidates = candidates();
        var watching = candidates.stream().filter(c -> data.sensors().has(c.id())).collect(java.util.stream.Collectors.toList());
        var unused = candidates.stream().filter(c -> !data.sensors().has(c.id())).collect(java.util.stream.Collectors.toList());
        if (candidates.isEmpty()) panel.status().setText(R.string.alarm_no_candidates);
        if (!watching.isEmpty()) {
            var card = card(panel, 0);
            for (var sensor : watching) sensorRow(card, sensor, true);
        }
        if (!unused.isEmpty()) {
            var card = card(panel, R.string.alarm_unused);
            for (var sensor : unused) sensorRow(card, sensor, false);
        }
        panel.action(R.string.setup_guide_back, view -> show());
        panel.show();
    }

    /**
     * Sensors that can guard the home, named after their device. Settings, diagnostics and hidden
     * entities (such as a smoke detector's link alarm) are left out unless Alarmo already uses them.
     */
    private List<Candidate> candidates() {
        var found = new ArrayList<String[]>();
        for (int i = 0; i < data.states().length(); i++) {
            var state = data.states().optJSONObject(i);
            if (state == null) continue;
            String id = state.optString("entity_id");
            var attributes = state.optJSONObject("attributes");
            String deviceClass = attributes == null ? "" : attributes.optString("device_class");
            boolean configured = data.sensors().has(id);
            if (!id.startsWith("binary_sensor.") || (!CANDIDATE_CLASSES.contains(deviceClass) && !configured)) continue;
            var label = data.labels().get(id);
            if (label != null && label.secondary() && !configured) continue;
            String friendly = attributes == null ? id : attributes.optString("friendly_name", id);
            found.add(new String[]{id, deviceClass, friendly, label == null ? "" : label.device(), label == null ? "" : label.own()});
        }
        var perDevice = new java.util.HashMap<String, Integer>();
        for (var entry : found) if (!entry[3].isBlank()) perDevice.merge(entry[3], 1, Integer::sum);
        var result = new ArrayList<Candidate>();
        for (var entry : found) {
            result.add(new Candidate(entry[0], sensorName(entry[3], entry[4], entry[2],
                    perDevice.getOrDefault(entry[3], 0) > 1), entry[1]));
        }
        result.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return result;
    }

    /**
     * The device's name, which people chose; the sensor's own name only tells apart two sensors of
     * the same device. Falls back to Home Assistant's full name when the device is unknown.
     */
    static String sensorName(String device, String own, String friendly, boolean shared) {
        if (device == null || device.isBlank()) return friendly;
        if (!shared) return device;
        String part = own == null ? "" : own.trim();
        if (part.isEmpty() && friendly != null && friendly.startsWith(device)) part = friendly.substring(device.length()).trim();
        return part.isEmpty() || part.equalsIgnoreCase(device) ? device : device + " · " + part;
    }

    private static int sensorIcon(String type, String deviceClass) {
        return switch (type.isEmpty() ? deviceClass : type) {
            case "door", "window", "opening", "garage_door" -> R.drawable.ic_alarm_door;
            case "motion", "occupancy", "presence" -> R.drawable.ic_motion;
            case "moisture" -> R.drawable.ic_sensor_humidity;
            case "environmental", "smoke", "gas", "carbon_monoxide", "safety" -> R.drawable.ic_home_smoke;
            default -> R.drawable.ic_shield;
        };
    }

    private void sensorRow(LinearLayout card, Candidate sensor, boolean on) {
        var visual = HomeVisual.cream(activity);
        var config = on ? data.sensors().optJSONObject(sensor.id()) : null;
        var row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(HomeVisual.dp(activity, 56));
        row.setPadding(0, HomeVisual.dp(activity, 8), 0, HomeVisual.dp(activity, 8));
        String deviceClass = sensor.deviceClass();
        String type = config == null ? "" : config.optBoolean("always_on") ? "environmental" : config.optString("type");
        int size = HomeVisual.dp(activity, 24);
        var iconPlacement = new LinearLayout.LayoutParams(size, size);
        iconPlacement.setMarginEnd(HomeVisual.dp(activity, 14));
        row.addView(AlarmLook.rowIcon(activity, sensorIcon(type, deviceClass)), iconPlacement);
        var text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        var title = new TextView(activity);
        title.setText(sensor.name());
        title.setTextSize(16);
        title.setTextColor(visual.ink);
        text.addView(title);
        if (config != null) {
            var detail = new TextView(activity);
            detail.setText(kindText(config));
            detail.setTextSize(13);
            detail.setTextColor(visual.muted);
            text.addView(detail);
        }
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        var theme = new android.view.ContextThemeWrapper(activity, com.google.android.material.R.style.Theme_Material3_Light_NoActionBar);
        var toggle = new com.google.android.material.materialswitch.MaterialSwitch(theme);
        toggle.setChecked(on);
        toggle.setContentDescription(sensor.name());
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new android.content.res.ColorStateList(states, new int[]{visual.onPrimary, visual.muted}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(states, new int[]{visual.primary, AlarmLook.KEY}));
        toggle.setOnCheckedChangeListener((button, checked) -> save(button, () -> {
            var body = checked ? defaults(sensor) : new JSONObject().put("remove", true);
            return connection.saveAlarmo("sensors", body.put("entity_id", sensor.id()));
        }, () -> {
            if (checked) data.sensors().put(sensor.id(), defaults(sensor).put("entity_id", sensor.id()));
            else data.sensors().remove(sensor.id());
            refresh(this::showSensors);
        }));
        var togglePlacement = new LinearLayout.LayoutParams(-2, HomeVisual.dp(activity, HomeVisual.TOUCH_TARGET));
        togglePlacement.setMarginStart(HomeVisual.dp(activity, 8));
        row.addView(toggle, togglePlacement);
        divider(card);
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        if (config != null && !config.optBoolean("always_on")) {
            // Below the whole row, across the card's width, so the four modes fit on one line.
            var chips = new AlarmLook.Flow(activity);
            chips.setPadding(0, 0, 0, HomeVisual.dp(activity, 10));
            modeChips(chips, sensor, config);
            card.addView(chips, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void modeChips(AlarmLook.Flow chips, Candidate sensor, JSONObject config) {
        var modes = config.optJSONArray("modes");
        for (var mode : List.of(AlarmPanel.Mode.AWAY, AlarmPanel.Mode.HOME, AlarmPanel.Mode.NIGHT, AlarmPanel.Mode.VACATION)) {
            boolean selected = contains(modes, mode.state);
            var chip = chip(chips, mode.label, selected);
            chip.setOnClickListener(view -> save(chip, () -> {
                var body = new JSONObject().put("entity_id", sensor.id()).put("modes", toggled(modes, mode, selected));
                var groups = config.optJSONArray("groups");
                if (groups != null) body.put("groups", groups);
                return connection.saveAlarmo("sensors", body);
            }, () -> {
                config.put("modes", toggled(modes, mode, selected));
                showSensors();
            }));
        }
    }

    private static JSONArray toggled(JSONArray modes, AlarmPanel.Mode mode, boolean selected) {
        var next = new JSONArray();
        for (var other : AlarmPanel.Mode.values()) {
            boolean keep = other == mode ? !selected : contains(modes, other.state);
            if (keep) next.put(other.state);
        }
        return next;
    }

    private Button chip(android.view.ViewGroup row, int label, boolean selected) {
        var chip = new Button(activity);
        chip.setText(label);
        chip.setAllCaps(false);
        chip.setTextSize(13);
        chip.setMinWidth(0);
        chip.setMinimumWidth(0);
        chip.setMinHeight(0);
        chip.setMinimumHeight(0);
        chip.setStateListAnimator(null);
        chip.setPadding(HomeVisual.dp(activity, 10), 0, HomeVisual.dp(activity, 10), 0);
        if (selected) AlarmLook.selected(chip, HomeVisual.PILL_RADIUS);
        else AlarmLook.key(chip, HomeVisual.PILL_RADIUS);
        chip.setSelected(selected);
        chip.setContentDescription(activity.getString(label));
        row.addView(chip, new android.view.ViewGroup.LayoutParams(-2, HomeVisual.dp(activity, HomeVisual.SECONDARY_PILL_HEIGHT)));
        return chip;
    }

    private CharSequence kindText(JSONObject config) {
        String type = config.optString("type");
        if (config.optBoolean("always_on")) return activity.getText(R.string.alarm_kind_environmental);
        int kind = switch (type) {
            case "door" -> R.string.alarm_kind_door;
            case "window" -> R.string.alarm_kind_window;
            case "motion" -> R.string.alarm_kind_motion;
            case "tamper" -> R.string.alarm_kind_tamper;
            case "environmental" -> R.string.alarm_kind_environmental;
            default -> R.string.alarm_kind_other;
        };
        return activity.getString(kind) + " · " + activity.getString(config.optBoolean("use_entry_delay")
                ? R.string.alarm_with_entry_delay : R.string.alarm_instant);
    }

    /** Alarmo settings for a sensor that is turned on in Hogar, by what it detects. */
    static JSONObject defaults(String deviceClass, String areaId) throws JSONException {
        var body = new JSONObject().put("area", areaId).put("enabled", true);
        switch (deviceClass) {
            case "door", "garage_door", "opening" -> body.put("type", "door")
                    .put("modes", new JSONArray().put("armed_away").put("armed_night").put("armed_vacation"))
                    .put("use_exit_delay", true).put("use_entry_delay", true);
            case "window" -> body.put("type", "window")
                    .put("modes", new JSONArray().put("armed_away").put("armed_home").put("armed_night").put("armed_vacation"))
                    .put("use_exit_delay", false).put("use_entry_delay", false);
            case "motion", "occupancy", "presence" -> body.put("type", "motion")
                    .put("modes", new JSONArray().put("armed_away").put("armed_vacation"))
                    .put("use_exit_delay", true).put("use_entry_delay", true);
            case "tamper", "vibration", "sound" -> body.put("type", "tamper").put("modes", new JSONArray()
                    .put("armed_away").put("armed_home").put("armed_night").put("armed_vacation"))
                    .put("use_exit_delay", false).put("use_entry_delay", false);
            case "smoke", "moisture", "gas", "carbon_monoxide", "safety" -> body.put("type", "environmental")
                    .put("modes", new JSONArray()).put("always_on", true)
                    .put("use_exit_delay", false).put("use_entry_delay", false);
            default -> body.put("type", "other").put("modes", new JSONArray().put("armed_away").put("armed_vacation"))
                    .put("use_exit_delay", true).put("use_entry_delay", true);
        }
        return body;
    }

    private JSONObject defaults(Candidate sensor) throws JSONException {
        return defaults(sensor.deviceClass(), data.areaId());
    }

    // ---- People and codes ---------------------------------------------------------------------

    private void showPerson(JSONObject user) {
        boolean adding = user == null;
        var panel = page(R.string.alarm_codes, this::show);
        if (!adding) panel.heading.setText(activity.getString(R.string.alarm_person_code_of, user.optString("name")));
        else panel.heading.setText(R.string.alarm_add_person);
        var form = card(panel, 0);
        var name = field(panel, form, R.string.alarm_person_name, false);
        if (!adding) name.setText(user.optString("name"));
        EditText old = null;
        if (!adding && !user.optString("code").isEmpty()) old = field(panel, form, R.string.alarm_person_old_code, true);
        var code = field(panel, form, R.string.alarm_person_code, true);
        if (!adding) {
            var hint = new TextView(activity);
            hint.setText(R.string.alarm_person_code_hint);
            hint.setTextSize(13);
            hint.setTextColor(HomeVisual.MUTED);
            hint.setPadding(HomeVisual.dp(activity, 4), 0, 0, HomeVisual.dp(activity, 4));
            form.addView(hint);
        }
        var card = card(panel, 0);
        boolean[] arm = {adding || user.optBoolean("can_arm")};
        boolean[] disarm = {adding || user.optBoolean("can_disarm")};
        panel.switchRow(card, R.string.alarm_can_arm, arm[0], (toggle, checked) -> arm[0] = checked);
        panel.switchRow(card, R.string.alarm_can_disarm, disarm[0], (toggle, checked) -> disarm[0] = checked);
        var oldCode = old;
        var save = panel.primaryAction(R.string.alarm_save, null);
        save.setOnClickListener(view -> save(save, () -> {
            var body = new JSONObject().put("name", name.getText().toString().trim()).put("enabled", true)
                    .put("can_arm", arm[0]).put("can_disarm", disarm[0]);
            String typed = code.getText().toString();
            if (!adding) body.put("user_id", user.optString("user_id"));
            if (adding || !typed.isEmpty()) {
                body.put("code", typed);
                if (!adding) body.put("old_code", oldCode == null ? "" : oldCode.getText().toString());
            }
            String error = connection.saveAlarmo("users", body);
            if (error == null) {
                if (!adding) {
                    user.put("name", body.getString("name")).put("can_arm", arm[0]).put("can_disarm", disarm[0]);
                    if (!typed.isEmpty()) user.put("code", "set");
                }
                return null;
            }
            return error.toLowerCase(Locale.ROOT).contains("name") ? activity.getString(R.string.alarm_error_name)
                    : activity.getString(R.string.alarm_error_code);
        }, this::show));
        if (!adding) {
            panel.action(R.string.alarm_person_remove, view -> save(view, () -> connection.saveAlarmo("users",
                    new JSONObject().put("user_id", user.optString("user_id")).put("remove", true)), () -> {
                for (String id : keys(data.users())) {
                    var other = data.users().optJSONObject(id);
                    if (other != null && user.optString("user_id").equals(other.optString("user_id"))) data.users().remove(id);
                }
                show();
            }));
        }
        panel.action(R.string.setup_guide_back, view -> show());
        panel.show();
    }

    private EditText field(NordicPanel panel, LinearLayout card, int label, boolean secret) {
        var input = new EditText(activity);
        input.setSingleLine(true);
        input.setHint(label);
        input.setContentDescription(activity.getString(label));
        if (secret) {
            input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            input.setTypeface(android.graphics.Typeface.DEFAULT);
        } else {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        }
        panel.formInput(input);
        // The panel styles the field; it then lives in the card with the others.
        ((android.view.ViewGroup) input.getParent()).removeView(input);
        card.addView(input, new LinearLayout.LayoutParams(-1, -2));
        return input;
    }

    // ---- Saving -------------------------------------------------------------------------------

    private interface Change {
        String apply() throws Exception;
    }

    private interface Update {
        void apply() throws Exception;
    }

    /** Sends one change; on success runs {@code done}, otherwise restores the control and says why. */
    private void save(View control, Change change, Update done) {
        if (reverting) return;
        if (busy) {
            revert(control);
            return;
        }
        busy = true;
        control.setEnabled(false);
        worker.execute(() -> {
            String error;
            try {
                error = change.apply();
            } catch (Exception failed) {
                error = activity.getString(R.string.alarm_save_failed);
            }
            String problem = error;
            activity.runOnUiThread(() -> {
                busy = false;
                if (activity.isDestroyed()) return;
                control.setEnabled(true);
                if (problem != null) {
                    revert(control);
                    Toast.makeText(activity, problem.equals("failed") ? activity.getString(R.string.alarm_save_failed) : problem,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    done.apply();
                } catch (Exception ignored) {
                    show();
                }
            });
        });
    }

    private void revert(View control) {
        if (!(control instanceof CompoundButton toggle)) return;
        reverting = true;
        toggle.setChecked(!toggle.isChecked());
        reverting = false;
    }

    private static boolean contains(JSONArray values, String value) {
        if (values == null) return false;
        for (int i = 0; i < values.length(); i++) if (value.equals(values.optString(i))) return true;
        return false;
    }

    private static List<String> keys(JSONObject object) {
        var result = new ArrayList<String>();
        for (Iterator<String> it = object.keys(); it.hasNext(); ) result.add(it.next());
        return result;
    }
}
