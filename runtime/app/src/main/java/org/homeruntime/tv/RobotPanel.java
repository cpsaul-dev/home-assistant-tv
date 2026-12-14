package org.homeruntime.tv;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.function.Consumer;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.view.ViewCompat;
import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.json.JSONException;
import org.json.JSONObject;

final class RobotPanel {
    private static final int NAVY = 0xff142236;
    private static final int CREAM = 0xfffff9ed;
    private static final int BORDER = 0xffddd5c5;
    private static final int MUTED = 0xff6a6259;
    private static final int GREEN = 0xff267346;
    private static final int PILL_RADIUS = 9999;
    private static final int SEGMENT_HEIGHT = 46;
    private static final int SEGMENT_INSET = 2;

    private record Caption(String text, int color, int icon) {}

    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final HomeAssistant.Device device;
    private final Executor worker;
    private final BooleanSupplier connected;
    private final Runnable changed;
    private final Dialog dialog;
    private final NordicPanel panel;
    private final TextView state;
    private final TextView battery;
    private final TextView feedback;
    private final TextView noTargets;
    private final HorizontalScrollView targetScroll;
    private final LinearLayout targetRow;
    private final SeekBar power;
    private final LinearLayout powerLabels;
    private final LinearLayout.LayoutParams powerTrack;
    private final LinearLayout.LayoutParams powerInsetStart;
    private final LinearLayout.LayoutParams powerInsetEnd;
    private final EnumMap<RobotVacuum.Tank, TextView> tanks = new EnumMap<>(RobotVacuum.Tank.class);
    private final EnumMap<RobotVacuum.Scope, Button> scopes = new EnumMap<>(RobotVacuum.Scope.class);
    private final Map<Integer, Button> passes = new LinkedHashMap<>();
    private final EnumMap<RobotVacuum.CleaningMode, Button> modes = new EnumMap<>(RobotVacuum.CleaningMode.class);
    private final TextView modeHeading;
    private final LinearLayout modeGrid;
    private final Button back;
    private final LinearLayout modeRow;
    private final LinearLayout extraModeRow;
    private final Map<Integer, Button> targetButtons = new LinkedHashMap<>();
    private final Set<Integer> selectedTargets = new LinkedHashSet<>();
    private final Button start;
    private final Button dock;
    private final Button locate;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = () -> load(null);
    private final Runnable commitPower = this::commitPower;
    private RobotVacuum.Details observation;
    private RobotVacuum.Scope scope = RobotVacuum.Scope.ALL;
    private String map = "";
    private Map<Integer, String> targets = Map.of();
    private List<String> speeds = List.of();
    private int repeat = 1;
    private String renderedState;
    private int highlightedPower = Integer.MIN_VALUE;
    private boolean reachable;
    private RobotVacuum.CleaningMode requestedMode;
    private long confirmModeBy;
    private int feedbackMessage;
    private long nextDetailsRead;
    private boolean toolsOpen;
    private boolean reading;
    private boolean busy;
    private boolean readAttempted;
    private int failedReads;
    private String requestedSpeed;
    private long confirmPowerBy;
    private int generation;
    private boolean powerTracking;
    private boolean powerDirty;
    private boolean powerCancelled;

    @FunctionalInterface
    private interface Action {
        void run() throws IOException, JSONException;
    }

    @android.annotation.SuppressLint("AppCompatCustomView")
    RobotPanel(HomeActivity activity, HomeAssistant connection, HomeAssistant.Device device, Executor worker,
               BooleanSupplier connected, Runnable changed) {
        this.activity = activity;
        this.connection = connection;
        this.device = device;
        this.worker = worker;
        this.connected = connected;
        this.changed = changed;
        observation = connection.cachedRobotDetails(device.id());
        reachable = observation != null;
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        panel = new NordicPanel(activity, R.string.robot_title, true);
        if (!device.label().isBlank()) panel.heading.setText(device.label());
        panel.heading.setTextColor(NAVY);
        state = text(14, true);
        state.setPaddingRelative(dp(2), dp(2), dp(2), dp(2));
        state.setGravity(Gravity.CENTER);
        state.setCompoundDrawablePadding(dp(6));
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var badge = new LinearLayout.LayoutParams(-2, -2);
        badge.gravity = Gravity.CENTER_HORIZONTAL;
        badge.topMargin = dp(8);
        panel.content.addView(state, badge);
        battery = text(13, false);
        battery.setGravity(Gravity.CENTER);
        add(battery, 4);

        var tankRow = row();
        for (var tank : RobotVacuum.Tank.values()) {
            var indicator = text(12, false);
            indicator.setTextColor(MUTED);
            indicator.setGravity(Gravity.CENTER);
            indicator.setSingleLine(true);
            indicator.setEllipsize(android.text.TextUtils.TruncateAt.END);
            indicator.setPaddingRelative(dp(2), dp(3), dp(2), dp(3));
            tankRow.addView(indicator, slot());
            tanks.put(tank, indicator);
        }
        add(tankRow, 4);

        header(R.string.robot_cleaning_area, R.drawable.ic_robot_pin);
        var scopeRow = segmented();
        addScope(scopeRow, RobotVacuum.Scope.ALL, R.string.robot_scope_all);
        addScope(scopeRow, RobotVacuum.Scope.ROOMS, R.string.robot_scope_rooms);
        addScope(scopeRow, RobotVacuum.Scope.ZONES, R.string.robot_scope_zones);
        targetScroll = new HorizontalScrollView(activity);
        targetScroll.setHorizontalScrollBarEnabled(false);
        targetScroll.setHorizontalFadingEdgeEnabled(false);
        targetRow = row();
        targetScroll.addView(targetRow);
        add(targetScroll, 5);
        noTargets = text(13, false);
        noTargets.setTextColor(MUTED);
        add(noTargets, 5);

        header(R.string.robot_passes, R.drawable.ic_robot_repeat);
        var passRow = segmented();
        for (int count = 1; count <= 3; count++) {
            int selected = count;
            var button = segmentButton(activity.getString(R.string.robot_passes_value, count), SEGMENT_HEIGHT);
            button.setOnClickListener(view -> {
                repeat = selected;
                render();
            });
            passes.put(count, button);
            passRow.addView(button, slot());
        }

        modeHeading = header(R.string.robot_cleaning_mode, R.drawable.ic_robot_broom, 7);
        modeGrid = new LinearLayout(activity);
        modeGrid.setOrientation(LinearLayout.VERTICAL);
        int modeInset = dp(SEGMENT_INSET);
        modeGrid.setPadding(modeInset, modeInset, modeInset, modeInset);
        modeGrid.setBackground(shape(CREAM, 18, BORDER));
        modeRow = row();
        extraModeRow = row();
        modeGrid.addView(modeRow, new LinearLayout.LayoutParams(-1, -2));
        var extraPlacement = new LinearLayout.LayoutParams(-1, -2);
        extraPlacement.topMargin = dp(2);
        modeGrid.addView(extraModeRow, extraPlacement);
        add(modeGrid, 5);
        addMode(modeRow, RobotVacuum.CleaningMode.SWEEP);
        addMode(modeRow, RobotVacuum.CleaningMode.SWEEP_AND_MOP);
        addMode(extraModeRow, RobotVacuum.CleaningMode.MOP);
        addMode(extraModeRow, RobotVacuum.CleaningMode.MOP_AFTER_SWEEP);

        header(R.string.robot_fan, R.drawable.ic_home_wind);
        powerLabels = row();
        power = new SeekBar(activity) {
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                if (event.getActionMasked() != android.view.MotionEvent.ACTION_CANCEL) return super.dispatchTouchEvent(event);
                powerCancelled = true;
                boolean handled = super.dispatchTouchEvent(event);
                powerCancelled = false;
                clearPowerEdit();
                render();
                return handled;
            }
        };
        power.setContentDescription(activity.getString(R.string.robot_fan));
        power.setPadding(0, 0, 0, 0);
        power.setTickMark(null);
        power.setProgressTintList(ColorStateList.valueOf(NAVY));
        power.setProgressBackgroundTintList(ColorStateList.valueOf(BORDER));
        var thumb = shape(NAVY, 12, Color.WHITE);
        thumb.setSize(dp(21), dp(21));
        power.setThumb(thumb);
        power.setThumbTintList(null);
        power.setThumbOffset(dp(10));
        power.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {
                powerTracking = true;
                handler.removeCallbacks(commitPower);
            }

            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser || progress >= speeds.size()) return;
                powerDirty = true;
                highlightPower(progress, true);
                handler.removeCallbacks(commitPower);
                if (!powerTracking) handler.postDelayed(commitPower, 300);
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                powerTracking = false;
                if (!powerCancelled) {
                    powerDirty |= power.isEnabled() && power.getThumb().getAlpha() == 0;
                    commitPower();
                }
            }
        });
        var trackRow = row();
        trackRow.setClipChildren(false);
        powerTrack = new LinearLayout.LayoutParams(0, dp(40), 1);
        powerInsetStart = new LinearLayout.LayoutParams(0, 1, 0);
        powerInsetEnd = new LinearLayout.LayoutParams(0, 1, 0);
        trackRow.addView(new View(activity), powerInsetStart);
        trackRow.addView(power, powerTrack);
        trackRow.addView(new View(activity), powerInsetEnd);
        add(trackRow, 0);
        add(powerLabels, 0);

        start = button(activity.getText(R.string.robot_start), true);
        start.setMinHeight(dp(56));
        start.setOnClickListener(view -> startCleaning());
        add(start, 14);
        var actions = row();
        dock = action(actions, R.string.robot_to_base, RobotVacuum.Command.DOCK);
        locate = action(actions, R.string.robot_locate, RobotVacuum.Command.LOCATE);
        add(actions, 6);
        var tools = new RobotToolsPanel(activity, connection, device, worker, connected);
        var toolsRow = row();
        tool(toolsRow, R.string.robot_schedule, tools::openSchedule);
        tool(toolsRow, R.string.robot_maps_history, tools::openMaps);
        add(toolsRow, 3);
        feedback = text(13, false);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.setVisibility(View.GONE);
        add(feedback, 6);
        back = NordicPanel.backButton(activity, false, view -> dialog.dismiss());
        dialog.setOnDismissListener(ignored -> {
            handler.removeCallbacks(poll);
            clearPowerEdit();
        });
    }

    void show() {
        render();
        panel.showCompactDialog(dialog, 26, 680, back);
        load(null);
    }

    private void startCleaning() {
        if (observation == null || busy || !reachable) return;
        if (canPause(observation.state())) {
            load(() -> connection.controlRobot(device.id(), RobotVacuum.Command.PAUSE, null));
            return;
        }
        if (scope != RobotVacuum.Scope.ALL && selectedTargets.isEmpty()) {
            setFeedback(scope == RobotVacuum.Scope.ROOMS
                    ? R.string.robot_select_rooms : R.string.robot_select_zones);
            feedback.post(() -> feedback.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, feedback.getWidth(), feedback.getHeight())));
            return;
        }
        var cleaning = new RobotVacuum.Cleaning(scope, observation.mapKey(), List.copyOf(selectedTargets), repeat);
        load(() -> connection.cleanRobot(device.id(), cleaning));
    }

    private void load(Action action) {
        if (toolsOpen || busy || (reading && action == null) || (action != null && !reachable)
                || !dialog.isShowing() || activity.isDestroyed()
                || !connected.getAsBoolean()) return;
        if (action == null && (powerTracking || powerDirty)) {
            handler.postDelayed(poll, 800);
            return;
        }
        handler.removeCallbacks(poll);
        int request = ++generation;
        boolean sendsMode = action != null && requestedMode != null && confirmModeBy == 0;
        boolean sendsPower = action != null && requestedSpeed != null && confirmPowerBy == 0;
        reading = true;
        busy = action != null;
        if (observation == null) setFeedback(R.string.robot_loading);
        if (sendsMode) renderModes(true);
        var previous = observation;
        boolean readDetails = !reachable || previous == null || requestedMode != null
                || SystemClock.elapsedRealtime() >= nextDetailsRead;
        worker.execute(() -> {
            boolean accepted = false;
            if (action != null) try {
                action.run();
                accepted = true;
            } catch (IOException | JSONException failure) {
                // Refresh the actual state without repeating the command.
            }
            RobotVacuum.Details latest = null;
            try {
                latest = readDetails ? connection.robotDetails(device.id())
                        : new RobotVacuum.Details(connection.robotState(device.id()), previous.linked(),
                                previous.dreame(), previous.settings());
            } catch (IOException | JSONException unavailable) {
                // Clear the available controls until a new reading succeeds.
            }
            boolean sent = accepted;
            var updated = latest;
            activity.runOnUiThread(() -> {
                if (request != generation || activity.isDestroyed()) return;
                boolean sameConnection = connected.getAsBoolean();
                if (sent && sameConnection) changed.run();
                if (!dialog.isShowing()) return;
                busy = false;
                reading = false;
                readAttempted = true;
                reachable = sameConnection && updated != null
                        && RobotVacuum.Command.LOCATE.available(updated.state());
                failedReads = reachable ? 0 : failedReads + 1;
                if (!reachable && sameConnection && action == null && observation != null && failedReads == 1) {
                    if (!toolsOpen) handler.postDelayed(poll, 800);
                    return;
                }
                if (reachable) observation = updated;
                else clearPowerEdit();
                long now = SystemClock.elapsedRealtime();
                if (reachable && readDetails) nextDetailsRead = now + 24_000;
                if (sendsMode && sent) confirmModeBy = now + 5_000;
                if (requestedMode != null && (!sameConnection || (sendsMode && !sent)
                        || (reachable && requestedMode == observation.activeMode())
                        || (confirmModeBy != 0 && now >= confirmModeBy))) {
                    requestedMode = null;
                    confirmModeBy = 0;
                }
                if (sendsPower && sent) confirmPowerBy = now + 5_000;
                if (requestedSpeed != null && (!sameConnection || (sendsPower && !sent)
                        || (reachable && requestedSpeed.equals(observation.attributes().optString("fan_speed")))
                        || (confirmPowerBy != 0 && now >= confirmPowerBy))) {
                    requestedSpeed = null;
                    confirmPowerBy = 0;
                }
                if (action != null && !sent) setFeedback(R.string.robot_command_error);
                else if (!reachable) setFeedback(R.string.robot_read_error);
                else if (!hasSelectionHint()) setFeedback(0);
                render();
                if (sameConnection && !toolsOpen) handler.postDelayed(poll, sent || requestedMode != null || requestedSpeed != null ? 1_500 : 8_000);
            });
        });
    }

    private void setFeedback(int message) {
        if (feedbackMessage == message) return;
        feedbackMessage = message;
        if (message != 0) NordicPanel.updateText(feedback, activity.getText(message));
        feedback.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
    }

    private void clearSelectionHint() {
        if (hasSelectionHint()) setFeedback(0);
    }

    private boolean hasSelectionHint() {
        return feedbackMessage == R.string.robot_select_rooms || feedbackMessage == R.string.robot_select_zones;
    }

    private void render() {
        var current = observation == null ? null : observation.state();
        boolean ready = current != null && reachable && RobotVacuum.Command.LOCATE.available(current);
        String robotState = current != null ? current.optString("state")
                : readAttempted ? "unavailable" : device.state();
        renderBadge(robotState);
        String charge = observation == null ? "" : observation.battery();
        iconLabel(battery, activity.getString(R.string.robot_battery, charge.isEmpty() ? "—" : charge),
                R.drawable.ic_robot_battery, 15);
        tanks.forEach((tank, pill) -> {
            int icon = switch (tank) {
                case WATER -> R.drawable.ic_robot_water;
                case SOAP -> R.drawable.ic_robot_detergent;
                case WASTE -> R.drawable.ic_robot_waste;
            };
            String value = observation == null ? "—" : observation.tank(activity, tank, false);
            String compact = observation == null ? "—" : observation.tank(activity, tank, true);
            iconLabel(pill, compact, icon, 13);
            String description = activity.getString(R.string.robot_tank_value, activity.getString(tank.label), value);
            if (!android.text.TextUtils.equals(pill.getContentDescription(), description)) {
                pill.setContentDescription(description);
            }
        });
        renderTargets();
        boolean canRepeat = observation != null && observation.repeatSupported(scope);
        if (!canRepeat) repeat = 1;
        scopes.forEach((choice, button) -> {
            button.setSelected(choice == scope);
            button.setEnabled(current != null);
        });
        passes.forEach((count, button) -> {
            button.setEnabled(ready && (count == 1 || canRepeat));
            button.setSelected(repeat == count);
        });
        renderModes(ready);
        renderPower(current, ready);
        boolean pause = current != null && canPause(current);
        start.setEnabled(ready && (pause || RobotVacuum.Command.START.available(current)
                && (scope != RobotVacuum.Scope.ALL || repeat > 1 || RobotVacuum.Command.START.supported(current))));
        iconLabel(start, activity.getString(pause ? R.string.robot_pause : R.string.robot_start),
                pause ? android.R.drawable.ic_media_pause : R.drawable.ic_robot_play, 15);
        dock.setEnabled(ready && RobotVacuum.Command.DOCK.supported(current) && RobotVacuum.Command.DOCK.available(current));
        locate.setEnabled(ready && RobotVacuum.Command.LOCATE.supported(current));
        iconLabel(dock, activity.getString(R.string.robot_to_base), R.drawable.ic_room_home, 15);
        iconLabel(locate, activity.getString(R.string.robot_locate), R.drawable.ic_robot_speaker, 15);
    }

    private void renderModes(boolean ready) {
        var active = observation == null ? null : observation.activeMode();
        modes.forEach((mode, button) -> {
            String option = observation == null ? "" : observation.modeOption(mode);
            button.setVisibility(mode == active || !option.isEmpty() ? View.VISIBLE : View.GONE);
            button.setEnabled(ready && !option.isEmpty());
            button.setSelected(mode == (requestedMode == null ? active : requestedMode));
        });
        boolean first = rowHasModes(modeRow);
        boolean extra = rowHasModes(extraModeRow);
        int visibility = first || extra ? View.VISIBLE : View.GONE;
        modeHeading.setVisibility(visibility);
        modeGrid.setVisibility(visibility);
        modeRow.setVisibility(first ? View.VISIBLE : View.GONE);
        extraModeRow.setVisibility(extra ? View.VISIBLE : View.GONE);
    }

    private static boolean rowHasModes(LinearLayout row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            if (row.getChildAt(i).getVisibility() == View.VISIBLE) return true;
        }
        return false;
    }

    private boolean canPause(JSONObject current) {
        return RobotVacuum.Command.PAUSE.supported(current) && RobotVacuum.Command.PAUSE.available(current);
    }

    private void renderBadge(String robotState) {
        if (robotState.equals(renderedState)) return;
        renderedState = robotState;
        boolean docked = "docked".equals(robotState);
        int color = docked ? GREEN : MUTED;
        NordicPanel.updateText(state, activity.getText(RobotVacuum.stateLabel(robotState)));
        state.setTextColor(color);
        var dot = shape(color, 4, Color.TRANSPARENT);
        dot.setBounds(0, 0, dp(7), dp(7));
        state.setCompoundDrawablesRelative(dot, null, null, null);
    }

    private void renderTargets() {
        String currentMap = observation == null ? "" : observation.mapKey();
        if (!map.equals(currentMap)) selectedTargets.clear();
        map = currentMap;
        Map<Integer, String> available = new LinkedHashMap<>();
        if (observation != null && scope == RobotVacuum.Scope.ROOMS) available.putAll(observation.rooms());
        if (observation != null && scope == RobotVacuum.Scope.ZONES) {
            observation.zones().forEach((id, zone) -> available.put(id, zone.name()));
        }
        if (!targets.equals(available)) {
            targets = available;
            targetButtons.clear();
            targetRow.removeAllViews();
            available.forEach((id, label) -> {
                var chip = button(label, false);
                chip.setMinHeight(dp(36));
                chip.setBackground(buttonBackground(false, true));
                chip.setOnClickListener(view -> {
                    if (!selectedTargets.remove(id)) selectedTargets.add(id);
                    clearSelectionHint();
                    render();
                });
                var position = new LinearLayout.LayoutParams(-2, -2);
                if (!targetButtons.isEmpty()) position.setMarginStart(dp(5));
                targetButtons.put(id, chip);
                targetRow.addView(chip, position);
            });
        }
        selectedTargets.retainAll(available.keySet());
        targetButtons.forEach((id, chip) -> {
            chip.setSelected(selectedTargets.contains(id));
        });
        targetScroll.setVisibility(available.isEmpty() ? View.GONE : View.VISIBLE);
        noTargets.setVisibility(available.isEmpty() && scope != RobotVacuum.Scope.ALL ? View.VISIBLE : View.GONE);
        NordicPanel.updateText(noTargets, activity.getText(
                scope == RobotVacuum.Scope.ZONES ? R.string.robot_no_zones : R.string.robot_no_rooms));
    }

    private void renderPower(JSONObject current, boolean ready) {
        if (powerTracking || powerDirty) return;
        var available = current == null ? List.<String>of() : RobotVacuum.fanSpeeds(current);
        if (!available.equals(speeds)) {
            speeds = available;
            highlightedPower = Integer.MIN_VALUE;
            power.setMax(Math.max(0, speeds.size() - 1));
            power.setKeyProgressIncrement(1);
            // The first and last stops sit over the centers of the outer captions.
            powerInsetStart.weight = speeds.size() > 1 ? 1 : 0;
            powerInsetEnd.weight = powerInsetStart.weight;
            powerTrack.weight = Math.max(1, (speeds.size() - 1) * 2);
            powerLabels.removeAllViews();
            for (String speed : speeds) {
                var caption = text(12, false);
                caption.setText(speedLabel(speed));
                caption.setGravity(Gravity.CENTER);
                caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                powerLabels.addView(caption, slot());
            }
            power.requestLayout();
        }
        int selected = requestedSpeed == null
                ? observation == null ? -1 : speeds.indexOf(observation.attributes().optString("fan_speed"))
                : speeds.indexOf(requestedSpeed);
        power.setProgress(Math.max(0, selected));
        power.setEnabled(ready && speeds.size() > 1 && RobotVacuum.Command.FAN.supported(current));
        highlightPower(selected, selected >= 0);
    }

    private void highlightPower(int selected, boolean known) {
        if (highlightedPower == selected) return;
        highlightedPower = selected;
        power.getThumb().setAlpha(known ? 255 : 0);
        power.setProgressTintList(ColorStateList.valueOf(known ? NAVY : Color.TRANSPARENT));
        for (int index = 0; index < powerLabels.getChildCount(); index++) {
            ((TextView) powerLabels.getChildAt(index)).setTypeface(Typeface.DEFAULT,
                    index == selected ? Typeface.BOLD : Typeface.NORMAL);
        }
        ViewCompat.setStateDescription(power, known ? speedLabel(speeds.get(selected))
                : activity.getText(R.string.home_tile_unavailable));
    }

    private CharSequence speedLabel(String speed) {
        int label = switch (speed.toLowerCase(java.util.Locale.ROOT)) {
            case "silent", "quiet" -> R.string.robot_fan_silent;
            case "standard", "normal", "balanced", "medium" -> R.string.robot_fan_standard;
            case "strong", "high", "powerful" -> R.string.robot_fan_turbo;
            case "turbo" -> speeds.contains("strong") ? R.string.robot_fan_max : R.string.robot_fan_turbo;
            case "max", "maximum", "max_plus", "max+", "full_power" -> R.string.robot_fan_max;
            case "auto", "automatic" -> R.string.robot_fan_auto;
            default -> 0;
        };
        return label == 0 ? speed : activity.getText(label);
    }

    private void commitPower() {
        if (!powerDirty || powerTracking || !power.isEnabled() || observation == null) return;
        clearPowerEdit();
        String selected = speeds.get(power.getProgress());
        if (!busy && reachable && !toolsOpen && !selected.equals(requestedSpeed)
                && (requestedSpeed != null || !selected.equals(observation.attributes().optString("fan_speed")))) {
            requestedSpeed = selected;
            confirmPowerBy = 0;
            load(() -> connection.controlRobot(device.id(), RobotVacuum.Command.FAN, selected));
        } else renderPower(observation.state(), reachable);
    }

    private void clearPowerEdit() {
        powerDirty = false;
        powerTracking = false;
        handler.removeCallbacks(commitPower);
    }

    private Button action(LinearLayout row, int label, RobotVacuum.Command command) {
        var button = button(activity.getText(label), false);
        button.setMinHeight(dp(48));
        button.setBackground(buttonBackground(false, true));
        button.setOnClickListener(view -> load(() -> connection.controlRobot(device.id(), command, null)));
        var placement = slot();
        if (row.getChildCount() != 0) placement.setMarginStart(dp(12));
        row.addView(button, placement);
        return button;
    }

    private void tool(LinearLayout row, int label, Consumer<Runnable> open) {
        var control = button(activity.getText(label), false);
        control.setMinHeight(dp(48));
        control.setBackground(buttonBackground(false, true));
        control.setOnClickListener(view -> {
            if (toolsOpen || !connected.getAsBoolean()) return;
            toolsOpen = true;
            handler.removeCallbacks(poll);
            RobotToolsPanel.setCovered(dialog, true);
            open.accept(() -> {
                toolsOpen = false;
                if (dialog.isShowing() && !activity.isDestroyed()) {
                    RobotToolsPanel.setCovered(dialog, false);
                    handler.removeCallbacks(poll);
                    handler.postDelayed(poll, 400);
                }
            });
        });
        var placement = slot();
        if (row.getChildCount() != 0) placement.setMarginStart(dp(12));
        row.addView(control, placement);
    }

    private void addScope(LinearLayout row, RobotVacuum.Scope option, int label) {
        var button = segmentButton(activity.getText(label), SEGMENT_HEIGHT);
        button.setOnClickListener(view -> {
            if (scope != option) selectedTargets.clear();
            scope = option;
            clearSelectionHint();
            render();
        });
        scopes.put(option, button);
        row.addView(button, slot());
    }

    private void addMode(LinearLayout row, RobotVacuum.CleaningMode mode) {
        var button = segmentButton(activity.getText(mode.label), SEGMENT_HEIGHT);
        button.setPadding(dp(9), dp(3), dp(9), dp(3));
        button.setMinHeight(Math.max(dp(46), 2 * button.getLineHeight() + dp(10)));
        button.setBackground(buttonBackground(false, false, 14));
        button.setOnClickListener(view -> {
            var current = observation;
            if (current == null || busy || !reachable || toolsOpen || button.isSelected()) return;
            requestedMode = mode;
            confirmModeBy = 0;
            load(() -> connection.setRobotMode(current, mode));
        });
        modes.put(mode, button);
        row.addView(button, slot());
    }

    private void iconLabel(TextView view, String label, int resource, int size) {
        int color = view.getCurrentTextColor();
        var caption = new Caption(label, color, resource);
        if (caption.equals(view.getTag())) return;
        var icon = AppCompatResources.getDrawable(activity, resource).mutate();
        icon.setBounds(0, 0, dp(size), dp(size));
        icon.setTint(color);
        var text = new SpannableString("\ufffc\u00a0 " + label);
        text.setSpan(new ImageSpan(icon, ImageSpan.ALIGN_BASELINE), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setText(text);
        view.setContentDescription(label);
        view.setTag(caption);
    }

    private LinearLayout segmented() {
        var row = row();
        int inset = dp(SEGMENT_INSET);
        row.setPadding(inset, inset, inset, inset);
        row.setBackground(shape(CREAM, PILL_RADIUS, BORDER));
        add(row, 5);
        return row;
    }

    private Button segmentButton(CharSequence label, int height) {
        var button = button(label, false);
        button.setMinHeight(dp(height) - 2 * dp(SEGMENT_INSET));
        return button;
    }

    private TextView header(int label, int icon) {
        return header(label, icon, 11);
    }

    private TextView header(int label, int icon, int topMargin) {
        TextView header = text(15, false);
        header.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        iconLabel(header, activity.getString(label), icon, 16);
        ViewCompat.setAccessibilityHeading(header, true);
        add(header, topMargin);
        return header;
    }

    private Button button(CharSequence label, boolean primary) {
        var button = new Button(activity);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(39));
        button.setMinimumHeight(0);
        button.setPadding(dp(7), dp(5), dp(7), dp(5));
        button.setStateListAnimator(null);
        button.setBackground(buttonBackground(primary, false));
        button.setTextColor(primary ? ColorStateList.valueOf(Color.WHITE) : new ColorStateList(new int[][] {
                {android.R.attr.state_selected}, {-android.R.attr.state_enabled}, {}},
                new int[]{Color.WHITE, MUTED, NAVY}));
        return button;
    }

    private RippleDrawable buttonBackground(boolean primary, boolean outlined) {
        return buttonBackground(primary, outlined, PILL_RADIUS);
    }

    private RippleDrawable buttonBackground(boolean primary, boolean outlined, int radius) {
        var states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected, android.R.attr.state_focused},
                shape(NAVY, radius, 0xff8299b6));
        states.addState(new int[]{android.R.attr.state_selected}, shape(NAVY, radius, Color.TRANSPARENT));
        states.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                shape(primary ? NAVY : CREAM, radius, primary ? 0xff8299b6 : NAVY));
        states.addState(new int[0], shape(primary ? NAVY : outlined ? CREAM : Color.TRANSPARENT,
                radius, outlined ? BORDER : Color.TRANSPARENT));
        return new RippleDrawable(ColorStateList.valueOf(0x33557098), states,
                shape(Color.WHITE, radius, Color.TRANSPARENT));
    }

    private LinearLayout row() {
        var row = new LinearLayout(activity);
        row.setBaselineAligned(false);
        return row;
    }

    private LinearLayout.LayoutParams slot() {
        return new LinearLayout.LayoutParams(0, -1, 1);
    }

    private TextView text(int size, boolean bold) {
        var text = new TextView(activity);
        text.setTextSize(size);
        text.setTextColor(NAVY);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private void add(View view, int gap) {
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = dp(gap);
        panel.content.addView(view, placement);
    }

    private GradientDrawable shape(int fill, int radius, int stroke) {
        var shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
