package org.homeruntime.tv;

import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.view.ViewCompat;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.homeruntime.tv.robot.ui.RobotMapView;
import org.json.JSONException;
import org.json.JSONObject;

final class RobotToolsPanel {
    private static final int PAPER = 0xfff7f1e8;
    private static final int CREAM = 0xfffff9ed;
    private static final int NAVY = 0xff142236;
    private static final int MUTED = 0xff6a6259;
    private static final int BORDER = 0xffddd5c5;
    private static final int SUCCESS = 0xff266340;
    private static final int ALERT = 0xff854331;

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
        var editor = new ScheduleEditor(new Page(R.string.robot_schedule, 600, closed));
        editor.load();
    }

    void openMaps(Runnable closed) {
        var browser = new MapBrowser(new Page(R.string.robot_maps_history, 620, closed));
        browser.load();
    }

    private record SavedSchedule(JSONObject config, RobotSchedule schedule) {}

    private final class ScheduleEditor {
        private final Page page;
        private final LinkedHashSet<String> selectedDays = new LinkedHashSet<>();
        private final List<Button> dayButtons = new ArrayList<>();
        private JSONObject original;
        private LocalTime time;
        private SwitchCompat enabled;
        private Button clock;
        private Button save;
        private Button reload;
        private TextView feedback;
        private TextView empty;
        private boolean conflict;

        ScheduleEditor(Page page) {
            this.page = page;
        }

        void load() {
            page.message(R.string.robot_loading, null);
            worker.execute(() -> {
                try {
                    var existing = readSchedule();
                    activity.runOnUiThread(() -> {
                        if (page.active()) render(existing);
                    });
                } catch (IOException | JSONException failure) {
                    activity.runOnUiThread(() -> {
                        if (page.active()) page.message(R.string.robot_schedule_error, this::load);
                    });
                }
            });
        }

        private SavedSchedule readSchedule() throws IOException, JSONException {
            var config = connection.robotScheduleConfig(device.id());
            if (config == null) return new SavedSchedule(null, null);
            var schedule = RobotSchedule.read(config, device.id());
            for (var entry : connection.automationCatalog()) {
                if (RobotSchedule.id(device.id()).equals(entry.configId())
                        && ("on".equals(entry.state()) || "off".equals(entry.state()))) {
                    return new SavedSchedule(config,
                            new RobotSchedule(schedule.time(), schedule.days(), "on".equals(entry.state())));
                }
            }
            return new SavedSchedule(config, schedule);
        }

        private void render(SavedSchedule existing) {
            original = existing.config();
            conflict = false;
            page.reset();
            dayButtons.clear();
            selectedDays.clear();
            var schedule = existing.schedule();
            selectedDays.addAll(schedule == null ? RobotSchedule.WEEK : schedule.days());
            time = schedule == null ? LocalTime.of(9, 0) : schedule.time();

            empty = label(R.string.robot_schedule_empty, 14, false, MUTED);
            empty.setVisibility(schedule == null ? View.VISIBLE : View.GONE);
            add(page.body, empty, 0);
            var card = card();
            enabled = new SwitchCompat(activity);
            enabled.setShowText(false);
            enabled.setClickable(true);
            enabled.setFocusable(true);
            var thumb = shape(Color.WHITE, 12, Color.TRANSPARENT);
            thumb.setSize(dp(18), dp(18));
            enabled.setThumbDrawable(thumb);
            var track = shape(Color.WHITE, 14, Color.TRANSPARENT);
            track.setSize(dp(44), dp(24));
            enabled.setTrackDrawable(track);
            enabled.setSwitchMinWidth(dp(44));
            enabled.setSwitchPadding(dp(10));
            enabled.setText(R.string.robot_schedule_enabled);
            enabled.setTextSize(15);
            enabled.setTextColor(NAVY);
            enabled.setGravity(Gravity.CENTER_VERTICAL);
            enabled.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{NAVY, 0xff9b9186}));
            enabled.setMinHeight(dp(48));
            enabled.setChecked(schedule == null || schedule.enabled());
            add(card, enabled, 0);
            add(card, label(R.string.robot_schedule_hint, 13, false, MUTED), 1);
            add(page.body, card, 4);

            clock = button(timeLabel(time), false, () -> new TimePickerDialog(activity,
                    (picker, hour, minute) -> {
                        if (!page.active()) return;
                        time = LocalTime.of(hour, minute);
                        clock.setText(timeLabel(time));
                        changed();
                    }, time.getHour(), time.getMinute(),
                    android.text.format.DateFormat.is24HourFormat(activity)).show());
            add(page.body, clock, 12);
            add(page.body, label(R.string.robot_schedule_days, 15, true, NAVY), 14);
            addDayRow(0, 4);
            addDayRow(4, 7);

            feedback = label(0, 14, false, MUTED);
            feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            feedback.setVisibility(View.GONE);
            add(page.body, feedback, 10);
            reload = button(activity.getText(R.string.robot_tools_reload), false, this::load);
            reload.setVisibility(View.GONE);
            add(page.body, reload, 6);
            save = button(activity.getText(R.string.robot_schedule_save), true, this::save);
            add(page.body, save, 14);
            enabled.setOnCheckedChangeListener((control, checked) -> changed());
        }

        private void addDayRow(int first, int end) {
            var days = new LinearLayout(activity);
            days.setBaselineAligned(false);
            var locale = activity.getResources().getConfiguration().getLocales().get(0);
            for (int i = first; i < end; i++) {
                String value = RobotSchedule.WEEK.get(i);
                var day = DayOfWeek.of(i + 1);
                var chip = button(day.getDisplayName(TextStyle.SHORT, locale), false, () -> {
                    if (!selectedDays.remove(value)) selectedDays.add(value);
                    updateDays();
                    changed();
                });
                chip.setContentDescription(day.getDisplayName(TextStyle.FULL, locale));
                chip.setSelected(selectedDays.contains(value));
                dayButtons.add(chip);
                addWeighted(days, chip);
            }
            if (end - first < 4) addWeighted(days, new View(activity));
            add(page.body, days, 6);
        }

        private void updateDays() {
            for (int i = 0; i < dayButtons.size(); i++) {
                dayButtons.get(i).setSelected(selectedDays.contains(RobotSchedule.WEEK.get(i)));
            }
        }

        private void changed() {
            if (!conflict) feedback.setVisibility(View.GONE);
        }

        private void save() {
            if (selectedDays.isEmpty()) {
                writeFeedback(R.string.robot_schedule_choose_days, ALERT);
                return;
            }
            var draft = new RobotSchedule(time, List.copyOf(selectedDays), enabled.isChecked());
            var revision = original == null ? null : original.toString();
            setEditing(false);
            writeFeedback(R.string.robot_loading, MUTED);
            worker.execute(() -> {
                JSONObject confirmed = null;
                int message;
                try {
                    var current = connection.robotScheduleConfig(device.id());
                    if (!Objects.equals(revision, current == null ? null : current.toString())) {
                        message = R.string.robot_schedule_changed;
                    } else {
                        var config = current == null
                                ? draft.config(device.id(), activity.getString(R.string.robot_schedule_alias, device.label()))
                                : current;
                        if (current != null) draft.update(config);
                        if (!page.activeConnection()) throw new IOException("Home Assistant connection changed");
                        connection.saveAutomation(RobotSchedule.id(device.id()), config);
                        message = R.string.robot_schedule_verify_error;
                        try {
                            var saved = connection.robotScheduleConfig(device.id());
                            if (saved != null && draft.equals(RobotSchedule.read(saved, device.id()))) {
                                confirmed = saved;
                                message = R.string.robot_schedule_saved;
                            }
                        } catch (IOException | JSONException ignored) {
                            // Acknowledged by HA. Reload before sending another edit.
                        }
                    }
                } catch (IOException | JSONException failure) {
                    message = R.string.robot_schedule_error;
                }
                var stored = confirmed;
                int result = message;
                activity.runOnUiThread(() -> {
                    if (!page.active()) return;
                    if (stored != null) {
                        original = stored;
                        empty.setVisibility(View.GONE);
                    }
                    conflict = result == R.string.robot_schedule_changed || result == R.string.robot_schedule_verify_error;
                    reload.setVisibility(conflict ? View.VISIBLE : View.GONE);
                    setEditing(true);
                    writeFeedback(result, result == R.string.robot_schedule_saved ? SUCCESS : ALERT);
                });
            });
        }

        private void setEditing(boolean editing) {
            enabled.setEnabled(editing);
            clock.setEnabled(editing);
            for (var day : dayButtons) day.setEnabled(editing);
            save.setEnabled(editing && !conflict);
        }

        private void writeFeedback(int message, int color) {
            feedback.setText(message);
            feedback.setTextColor(color);
            feedback.setVisibility(View.VISIBLE);
        }
    }

    private final class MapBrowser {
        private final Page page;
        private Button mapTab;
        private Button historyTab;
        private MapSection current;
        private LinearLayout historyPane;
        private boolean showingMap = true;

        MapBrowser(Page page) {
            this.page = page;
        }

        void load() {
            page.message(R.string.robot_loading, null);
            worker.execute(() -> {
                try {
                    var details = connection.robotDetails(device.id());
                    var camera = details.dreame() ? details.settings().get("map") : null;
                    var sensor = details.dreame() ? details.settings().get("cleaning_history") : null;
                    var runs = RobotCleaningHistory.read(camera, sensor);
                    activity.runOnUiThread(() -> {
                        if (page.active()) render(camera, sensor, runs);
                    });
                } catch (IOException | JSONException failure) {
                    activity.runOnUiThread(() -> {
                        if (page.active()) page.message(R.string.robot_read_error, this::load);
                    });
                }
            });
        }

        private void render(JSONObject camera, JSONObject sensor, List<RobotCleaningHistory.Run> runs) {
            if (camera == null && sensor == null) {
                page.message(R.string.robot_maps_unavailable, this::load);
                return;
            }
            current = camera == null ? null : new MapSection(page, camera, null);
            historyPane = column();
            add(historyPane, button(activity.getText(R.string.robot_tools_reload), false, this::load), 0);
            if (runs.isEmpty()) {
                add(historyPane, label(R.string.robot_history_empty, 15, false, MUTED), 10);
            }
            for (var run : runs) {
                var item = card();
                addRunSummary(item, run);
                var details = button(activity.getText(R.string.robot_run_details), false,
                        () -> openRun(page, camera, run));
                details.setContentDescription(activity.getString(R.string.robot_run_open, runDateTime(run)));
                add(item, details, 10);
                add(historyPane, item, 10);
            }
            page.tabs.removeAllViews();
            mapTab = button(activity.getText(R.string.robot_current_map), false, () -> show(true));
            mapTab.setEnabled(current != null);
            historyTab = button(activity.getText(R.string.robot_cleaning_history), false, () -> show(false));
            addWeighted(page.tabs, mapTab);
            addWeighted(page.tabs, historyTab);
            page.tabs.setVisibility(View.VISIBLE);
            show(showingMap && current != null);
        }

        private void show(boolean map) {
            showingMap = map;
            page.reset();
            mapTab.setSelected(map);
            historyTab.setSelected(!map);
            add(page.body, map ? current.content : historyPane, 0);
            if (map) current.load(false);
        }
    }

    private void openRun(Page parent, JSONObject camera, RobotCleaningHistory.Run run) {
        setCovered(parent.dialog, true);
        var page = new Page(R.string.robot_run_details, 620, () -> setCovered(parent.dialog, false));
        var summary = card();
        addRunSummary(summary, run);
        add(page.body, summary, 0);
        if (camera == null || run.mapIndex() == 0) {
            add(page.body, label(R.string.robot_run_map_unavailable, 14, false, MUTED), 12);
        } else {
            var map = new MapSection(page, camera, run);
            add(page.body, map.content, 12);
            map.load(false);
        }
    }

    private void addRunSummary(LinearLayout parent, RobotCleaningHistory.Run run) {
        var heading = label(0, 16, true, NAVY);
        heading.setText(runDateTime(run));
        ViewCompat.setAccessibilityHeading(heading, true);
        add(parent, heading, 0);
        if (run.completed() != null) add(parent, label(run.completed() ? R.string.robot_cleaning_completed
                : R.string.robot_cleaning_interrupted, 13, true, run.completed() ? SUCCESS : ALERT), 4);
        var metrics = new LinearLayout(activity);
        if (!run.area().isBlank()) addWeighted(metrics, metric(R.string.robot_run_area, run.area()));
        if (!run.duration().isBlank()) addWeighted(metrics, metric(R.string.robot_run_duration, run.duration()));
        if (metrics.getChildCount() > 0) add(parent, metrics, 9);
    }

    private String runDateTime(RobotCleaningHistory.Run run) {
        var date = new Date(run.timestamp() * 1_000);
        var dates = android.text.format.DateFormat.getMediumDateFormat(activity);
        var hours = android.text.format.DateFormat.getTimeFormat(activity);
        return activity.getString(R.string.robot_run_datetime, dates.format(date), hours.format(date));
    }

    static void setCovered(Dialog dialog, boolean covered) {
        var window = dialog.getWindow();
        if (window == null || !dialog.isShowing()) return;
        window.getDecorView().setAlpha(covered ? 0f : 1f);
        window.setDimAmount(covered ? 0f : .24f);
    }

    private View metric(int name, String reading) {
        var metric = column();
        add(metric, label(name, 12, false, MUTED), 0);
        var value = label(0, 16, true, NAVY);
        value.setText(reading);
        add(metric, value, 2);
        return metric;
    }

    private final class MapSection {
        final LinearLayout content = column();
        private final Page page;
        private final JSONObject camera;
        private final RobotCleaningHistory.Run run;
        private final RobotMapView image;
        private final TextView message;
        private final TextView notice;
        private final Button refresh;
        private final Button zoomIn;
        private final Button zoomOut;
        private boolean loading;
        private boolean loaded;

        MapSection(Page page, JSONObject camera, RobotCleaningHistory.Run run) {
            this.page = page;
            this.camera = camera;
            this.run = run;
            var surface = new android.widget.FrameLayout(activity);
            surface.setBackground(shape(PAPER, 14, BORDER));
            surface.setClipToOutline(true);
            image = new RobotMapView(activity);
            image.setOnZoomChanged(this::updateZoomButtons);
            image.setContentDescription(activity.getText(run == null ? R.string.robot_current_map : R.string.robot_run_map));
            image.setVisibility(View.INVISIBLE);
            surface.addView(image, new android.widget.FrameLayout.LayoutParams(-1, -1));
            message = label(R.string.robot_loading, 14, false, MUTED);
            message.setGravity(Gravity.CENTER);
            message.setPadding(dp(12), 0, dp(12), 0);
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            surface.addView(message, new android.widget.FrameLayout.LayoutParams(-1, -1));
            int height = Math.min(330, activity.getResources().getConfiguration().screenHeightDp / 2);
            content.addView(surface, new LinearLayout.LayoutParams(-1, dp(height)));
            notice = label(R.string.robot_map_error, 14, false, ALERT);
            notice.setVisibility(View.GONE);
            notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            add(content, notice, 6);

            var buttons = new LinearLayout(activity);
            zoomOut = button("−", false, () -> image.zoom(false));
            zoomOut.setContentDescription(activity.getText(R.string.robot_map_zoom_out));
            zoomIn = button("+", false, () -> image.zoom(true));
            zoomIn.setContentDescription(activity.getText(R.string.robot_map_zoom_in));
            refresh = button(activity.getText(R.string.robot_tools_reload), false, () -> load(true));
            updateZoomButtons();
            addWeighted(buttons, zoomOut);
            addWeighted(buttons, zoomIn);
            addWeighted(buttons, refresh);
            add(content, buttons, 8);
        }

        void load(boolean refreshMap) {
            if (loading || !refreshMap && loaded) return;
            loading = true;
            refresh.setEnabled(false);
            notice.setVisibility(View.GONE);
            if (!loaded) {
                message.setVisibility(View.VISIBLE);
                message.setText(R.string.robot_loading);
            }
            worker.execute(() -> {
                Bitmap result = null;
                try {
                    result = decodeMap(connection.robotMap(camera, run));
                } catch (IOException | JSONException ignored) {
                    // Keep a previously loaded map available on a failed manual refresh.
                }
                var bitmap = result;
                activity.runOnUiThread(() -> {
                    if (!page.active()) return;
                    loading = false;
                    refresh.setEnabled(true);
                    refresh.setText(bitmap == null ? R.string.robot_tools_retry : R.string.robot_tools_reload);
                    if (bitmap == null) {
                        if (loaded) {
                            notice.setVisibility(View.VISIBLE);
                        } else {
                            message.setText(R.string.robot_map_error);
                            message.setVisibility(View.VISIBLE);
                        }
                        return;
                    }
                    loaded = true;
                    message.setVisibility(View.GONE);
                    image.setVisibility(View.VISIBLE);
                    image.showMap(bitmap);
                });
            });
        }

        private void updateZoomButtons() {
            zoomIn.setEnabled(image.canZoomIn());
            zoomOut.setEnabled(image.canZoomOut());
        }
    }

    private final class Page {
        final Dialog dialog = new Dialog(activity);
        final LinearLayout tabs = new LinearLayout(activity);
        final LinearLayout body = column();
        final ScrollView scroll = new ScrollView(activity);

        Page(int title, int height, Runnable closed) {
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            var shell = column();
            shell.setBackground(shape(PAPER, 24, Color.TRANSPARENT));
            shell.setClipToOutline(true);
            shell.setPadding(dp(16), dp(14), dp(16), dp(8));
            var heading = label(title, 24, false, NAVY);
            heading.setTypeface(Typeface.SERIF);
            heading.setGravity(Gravity.CENTER);
            ViewCompat.setAccessibilityHeading(heading, true);
            add(shell, heading, 0);
            tabs.setVisibility(View.GONE);
            add(shell, tabs, 8);
            body.setPadding(0, dp(12), 0, dp(8));
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(body);
            shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            add(shell, NordicPanel.backButton(activity, false, view -> dialog.dismiss()), 0);
            dialog.setContentView(shell);
            var window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.setDimAmount(.24f);
                var screen = activity.getResources().getConfiguration();
                window.setLayout(dp(Math.min(480, screen.screenWidthDp - 32)), dp(Math.min(height, screen.screenHeightDp - 40)));
            }
            if (closed != null) dialog.setOnDismissListener(ignored -> closed.run());
            dialog.show();
        }

        void reset() {
            body.removeAllViews();
            scroll.scrollTo(0, 0);
        }

        void message(int message, Runnable retry) {
            reset();
            tabs.setVisibility(View.GONE);
            var status = label(message, 15, false, MUTED);
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            add(body, status, 0);
            if (retry != null) add(body, button(activity.getText(R.string.robot_tools_retry), false, retry), 10);
        }

        boolean active() {
            return dialog.isShowing() && !activity.isDestroyed() && activeConnection();
        }

        boolean activeConnection() {
            return connected.getAsBoolean();
        }
    }

    private static Bitmap decodeMap(byte[] bytes) {
        var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0) return null;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 2048) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private CharSequence timeLabel(LocalTime time) {
        var locale = activity.getResources().getConfiguration().getLocales().get(0);
        var format = DateTimeFormatter.ofPattern(android.text.format.DateFormat.is24HourFormat(activity)
                ? "HH:mm" : "h:mm a", locale);
        return activity.getString(R.string.robot_schedule_time, time.format(format));
    }

    private LinearLayout column() {
        var layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout card() {
        var card = column();
        card.setBackground(shape(CREAM, 14, BORDER));
        card.setPadding(dp(12), dp(8), dp(12), dp(10));
        return card;
    }

    private TextView label(int text, int size, boolean bold, int color) {
        var view = new TextView(activity);
        if (text != 0) view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(CharSequence text, boolean primary, Runnable pressed) {
        var button = new Button(activity);
        button.setText(text);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        button.setMinimumHeight(0);
        button.setMinHeight(dp(48));
        button.setPadding(dp(5), dp(4), dp(5), dp(4));
        button.setStateListAnimator(null);
        int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_selected}, {}};
        button.setTextColor(new ColorStateList(states, new int[]{MUTED, Color.WHITE, primary ? Color.WHITE : NAVY}));
        var background = new StateListDrawable();
        background.addState(states[0], shape(PAPER, 24, BORDER));
        background.addState(new int[]{android.R.attr.state_selected, android.R.attr.state_focused},
                shape(NAVY, 24, 0xff88a2c3));
        background.addState(states[1], shape(NAVY, 24, Color.TRANSPARENT));
        background.addState(new int[]{android.R.attr.state_focused},
                shape(primary ? NAVY : CREAM, 24, primary ? 0xff88a2c3 : NAVY));
        background.addState(states[2], shape(primary ? NAVY : CREAM, 24, primary ? Color.TRANSPARENT : BORDER));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33557098), background, null));
        button.setOnClickListener(view -> pressed.run());
        return button;
    }

    private GradientDrawable shape(int color, int radius, int stroke) {
        var shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private void add(LinearLayout parent, View child, int topMargin) {
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = dp(topMargin);
        parent.addView(child, placement);
    }

    private void addWeighted(LinearLayout parent, View child) {
        var placement = new LinearLayout.LayoutParams(0, -2, 1);
        if (parent.getChildCount() > 0) placement.setMarginStart(dp(6));
        parent.addView(child, placement);
    }

    private int dp(int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
    }
}
