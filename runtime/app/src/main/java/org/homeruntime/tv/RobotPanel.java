package org.homeruntime.tv;

import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.view.ContextThemeWrapper;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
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
    private final Context themed;
    private final int ink, surface, tonal, border, muted, primary, onPrimary, pressed, statusFill, statusInk;
    private static final int PILL_RADIUS = 9999;
    private static final int SEGMENT_HEIGHT = 52;
    private static final int SEGMENT_INSET = 2;

    private record Caption(String text, int color, int icon) {}
    private record TankTile(TextView value, int label, int icon) {}

    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final HomeAssistant.Device device;
    private final Executor worker;
    private final BooleanSupplier connected;
    private final Runnable changed;
    private final Dialog dialog;
    private final LinearLayout toolbar;
    private final LinearLayout content;
    private final TextView state;
    private final TextView battery;
    private final TextView filter;
    private final TextView feedback;
    private final TextView noTargets;
    private final HorizontalScrollView targetScroll;
    private final LinearLayout targetRow;
    private final SeekBar power;
    private final LinearLayout powerLabels;
    private final LinearLayout.LayoutParams powerTrack;
    private final LinearLayout.LayoutParams powerInsetStart;
    private final LinearLayout.LayoutParams powerInsetEnd;
    private final EnumMap<RobotVacuum.Tank, TankTile> tanks = new EnumMap<>(RobotVacuum.Tank.class);
    private final EnumMap<RobotVacuum.Scope, Button> scopes = new EnumMap<>(RobotVacuum.Scope.class);
    private final Map<Integer, Button> passes = new LinkedHashMap<>();
    private final EnumMap<RobotVacuum.CleaningMode, Button> modes = new EnumMap<>(RobotVacuum.CleaningMode.class);
    private final TextView modeHeading;
    private final LinearLayout modeRow;
    private final LinearLayout powerSection;
    private final LinearLayout waterSection;
    private final SeekBar water;
    private final TextView waterValue;
    private List<String> waterStops = List.of();
    private boolean waterTracking;
    private boolean waterCancelled;
    private boolean waterPending;
    private String requestedWater;
    private long confirmWaterBy;
    private final Runnable commitWater = this::commitWater;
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
        boolean night = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        themed = DynamicColors.wrapContextIfAvailable(new ContextThemeWrapper(activity,
                night ? com.google.android.material.R.style.Theme_Material3_Dark_NoActionBar
                        : com.google.android.material.R.style.Theme_Material3_Light_NoActionBar));
        int themedSurface = color(com.google.android.material.R.attr.colorSurface);
        int themedTonal = color(com.google.android.material.R.attr.colorSurfaceContainerLow);
        int themedPrimary = color(androidx.appcompat.R.attr.colorPrimary);
        int themedBorder = color(com.google.android.material.R.attr.colorOutlineVariant);
        surface = night ? themedSurface : blend(NordicPanel.PAPER, themedSurface, .30f);
        tonal = night ? themedTonal : blend(themedSurface, NordicPanel.PAPER, .32f);
        ink = night ? color(com.google.android.material.R.attr.colorOnSurface) : NordicPanel.INK;
        muted = color(com.google.android.material.R.attr.colorOnSurfaceVariant);
        border = blend(tonal, themedBorder, .55f);
        primary = night ? themedPrimary : blend(NordicPanel.INK_BLUE, themedPrimary, .25f);
        onPrimary = color(com.google.android.material.R.attr.colorOnPrimary);
        statusFill = night ? color(com.google.android.material.R.attr.colorSecondaryContainer) : NordicPanel.SUCCESS_SURFACE;
        statusInk = night ? color(com.google.android.material.R.attr.colorOnSecondaryContainer) : NordicPanel.SUCCESS_TEXT;
        pressed = withAlpha(ink, 28);
        dialog = new Dialog(themed);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        content = column();
        content.setPadding(dp(10), 0, dp(10), dp(10));
        toolbar = row();
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(10), dp(5), dp(10), 0);
        var back = iconButton(R.drawable.ic_robot_back, R.string.setup_guide_back);
        back.setOnClickListener(view -> dialog.dismiss());
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        var heading = text(25, true);
        heading.setText(device.label().isBlank() ? activity.getString(R.string.robot_title) : device.label());
        heading.setGravity(Gravity.CENTER);
        ViewCompat.setAccessibilityHeading(heading, true);
        toolbar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        var more = iconButton(R.drawable.ic_home_more, R.string.robot_more);
        toolbar.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        state = text(14, true);
        state.setPaddingRelative(dp(12), dp(4), dp(12), dp(4));
        state.setGravity(Gravity.CENTER);
        state.setCompoundDrawablePadding(dp(6));
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var badge = new LinearLayout.LayoutParams(-2, -2);
        badge.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(state, badge);

        var telemetry = new HorizontalScrollView(themed);
        telemetry.setHorizontalScrollBarEnabled(false);
        telemetry.setFillViewport(true);
        telemetry.setBackground(shape(tonal, 18, Color.TRANSPARENT));
        var stats = row();
        stats.setGravity(Gravity.CENTER);
        stats.setPadding(dp(2), dp(2), dp(2), dp(2));
        telemetry.addView(stats);
        battery = stat(stats);
        tanks.put(RobotVacuum.Tank.WATER,
                new TankTile(stat(stats), R.string.robot_water_short, R.drawable.ic_robot_water));
        filter = stat(stats);
        tanks.put(RobotVacuum.Tank.WASTE,
                new TankTile(stat(stats), R.string.robot_bin, R.drawable.ic_robot_waste));
        add(telemetry, 8);

        var area = section(R.string.robot_cleaning_area, R.drawable.ic_robot_pin);
        var scopeRow = segmented();
        area.addView(scopeRow, new LinearLayout.LayoutParams(-1, -2));
        addScope(scopeRow, RobotVacuum.Scope.ALL, R.string.robot_scope_all);
        addScope(scopeRow, RobotVacuum.Scope.ROOMS, R.string.robot_scope_rooms);
        addScope(scopeRow, RobotVacuum.Scope.ZONES, R.string.robot_scope_zones);
        targetScroll = new HorizontalScrollView(activity);
        targetScroll.setHorizontalScrollBarEnabled(false);
        targetScroll.setHorizontalFadingEdgeEnabled(false);
        targetRow = row();
        targetScroll.addView(targetRow);
        area.addView(targetScroll, new LinearLayout.LayoutParams(-1, -2));
        noTargets = text(13, false);
        noTargets.setTextColor(muted);
        area.addView(noTargets, new LinearLayout.LayoutParams(-1, -2));

        var modesSection = section(R.string.robot_cleaning_mode, R.drawable.ic_robot_broom);
        modeHeading = (TextView) modesSection.getChildAt(0);
        modeRow = row();
        modesSection.addView(modeRow, new LinearLayout.LayoutParams(-1, -2));
        for (var mode : RobotVacuum.CleaningMode.values()) addMode(modeRow, mode);

        var passesSection = row();
        passesSection.setGravity(Gravity.CENTER_VERTICAL);
        decorateSection(passesSection);
        var passTitle = sectionTitle(R.string.robot_passes, R.drawable.ic_robot_repeat);
        passesSection.addView(passTitle, new LinearLayout.LayoutParams(0, -2, 1));
        var passRow = segmented();
        passesSection.addView(passRow, new LinearLayout.LayoutParams(0, -2, 1.25f));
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
        add(passesSection, 8);

        powerSection = section(R.string.robot_fan, R.drawable.ic_home_wind);
        powerLabels = row();
        power = new SeekBar(themed) {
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
        power.setProgressTintList(ColorStateList.valueOf(primary));
        power.setProgressBackgroundTintList(ColorStateList.valueOf(border));
        var thumb = shape(primary, 12, surface);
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
        powerTrack = new LinearLayout.LayoutParams(0, dp(48), 1);
        powerInsetStart = new LinearLayout.LayoutParams(0, 1, 0);
        powerInsetEnd = new LinearLayout.LayoutParams(0, 1, 0);
        trackRow.addView(new View(activity), powerInsetStart);
        trackRow.addView(power, powerTrack);
        trackRow.addView(new View(activity), powerInsetEnd);
        powerSection.addView(trackRow, new LinearLayout.LayoutParams(-1, -2));
        powerSection.addView(powerLabels, new LinearLayout.LayoutParams(-1, -2));

        waterSection = section(R.string.robot_mop_water, R.drawable.ic_robot_water);
        water = new SeekBar(themed) {
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                if (event.getActionMasked() != android.view.MotionEvent.ACTION_CANCEL) return super.dispatchTouchEvent(event);
                waterCancelled = true;
                boolean handled = super.dispatchTouchEvent(event);
                waterCancelled = false;
                waterTracking = false;
                waterPending = false;
                handler.removeCallbacks(commitWater);
                renderWater(reachable && !busy);
                return handled;
            }
        };
        water.setProgressTintList(ColorStateList.valueOf(primary));
        water.setProgressBackgroundTintList(ColorStateList.valueOf(border));
        var waterThumb = shape(primary, 12, surface);
        waterThumb.setSize(dp(21), dp(21));
        water.setThumb(waterThumb);
        water.setThumbTintList(null);
        water.setThumbOffset(dp(10));
        water.setTickMark(null);
        water.setContentDescription(activity.getText(R.string.robot_mop_water));
        water.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {
                waterTracking = true;
                handler.removeCallbacks(commitWater);
            }
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser || progress >= waterStops.size()) return;
                updateWaterLabel(progress);
                handler.removeCallbacks(commitWater);
                if (!waterTracking) {
                    waterPending = true;
                    handler.postDelayed(commitWater, 250);
                }
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                waterTracking = false;
                if (!waterCancelled) commitWater();
            }
        });
        waterSection.addView(water, new LinearLayout.LayoutParams(-1, dp(48)));
        waterValue = text(13, true);
        waterValue.setGravity(Gravity.CENTER);
        View waterTitle = waterSection.getChildAt(0);
        waterSection.removeViewAt(0);
        var waterHeading = row();
        waterHeading.setGravity(Gravity.CENTER_VERTICAL);
        waterHeading.addView(waterTitle, new LinearLayout.LayoutParams(0, -2, 1));
        waterHeading.addView(waterValue, new LinearLayout.LayoutParams(-2, -2));
        waterSection.addView(waterHeading, 0, new LinearLayout.LayoutParams(-1, -2));

        start = button(activity.getText(R.string.robot_start), true);
        start.setMinHeight(dp(54));
        start.setOnClickListener(view -> startCleaning());
        add(start, 10);
        var actions = row();
        dock = action(actions, R.string.robot_to_base, RobotVacuum.Command.DOCK);
        locate = action(actions, R.string.robot_locate, RobotVacuum.Command.LOCATE);
        var tools = new RobotToolsPanel(activity, connection, device, worker, connected);
        var toolsRow = row();
        tool(toolsRow, R.string.robot_schedule_action, R.drawable.ic_robot_calendar, tools::openSchedule);
        tool(toolsRow, R.string.robot_map_action, R.drawable.ic_robot_map, tools::openMaps);
        add(toolsRow, 8);
        add(actions, 8);
        more.setOnClickListener(view -> {
            var menu = new PopupMenu(themed, more);
            menu.getMenu().add(R.string.robot_consumables);
            menu.setOnMenuItemClickListener(item -> {
                showConsumables();
                return true;
            });
            menu.show();
        });
        feedback = text(13, false);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.setVisibility(View.GONE);
        add(feedback, 6);
        dialog.setOnDismissListener(ignored -> {
            handler.removeCallbacks(poll);
            clearPowerEdit();
            handler.removeCallbacks(commitWater);
            waterPending = false;
        });
    }

    void show() {
        render();
        var scroll = new ScrollView(themed);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        var shell = column();
        shell.setBackground(shape(surface, 24, Color.TRANSPARENT));
        shell.setClipToOutline(true);
        shell.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        dialog.setContentView(shell);
        var window = dialog.getWindow();
        if (window != null) {
            var screen = activity.getResources().getConfiguration();
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setDimAmount(.24f);
            int height = dp(screen.screenHeightDp);
            var insets = ViewCompat.getRootWindowInsets(activity.getWindow().getDecorView());
            if (android.os.Build.VERSION.SDK_INT >= 30 && insets != null) {
                var safe = insets.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                        | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
                height = activity.getWindowManager().getCurrentWindowMetrics().getBounds().height()
                        - safe.top - safe.bottom;
            }
            window.setLayout(dp(Math.min(460, screen.screenWidthDp - 20)), Math.min(dp(720), height - dp(20)));
        }
        dialog.show();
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
        if (action == null && (powerTracking || powerDirty || waterTracking || waterPending)) {
            handler.postDelayed(poll, 800);
            return;
        }
        handler.removeCallbacks(poll);
        int request = ++generation;
        boolean sendsMode = action != null && requestedMode != null && confirmModeBy == 0;
        boolean sendsPower = action != null && requestedSpeed != null && confirmPowerBy == 0;
        boolean sendsWater = action != null && requestedWater != null && confirmWaterBy == 0;
        reading = true;
        busy = action != null;
        if (observation == null) setFeedback(R.string.robot_loading);
        if (action != null) render();
        var previous = observation;
        boolean readDetails = !reachable || previous == null || requestedMode != null || requestedWater != null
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
                if (sendsWater && sent) confirmWaterBy = now + 5_000;
                if (requestedWater != null && (!sameConnection || sendsWater && !sent
                        || reachable && confirmedWater()
                        || confirmWaterBy != 0 && now >= confirmWaterBy)) {
                    requestedWater = null;
                    confirmWaterBy = 0;
                }
                if (action != null && !sent) setFeedback(R.string.robot_command_error);
                else if (!reachable) setFeedback(R.string.robot_read_error);
                else if (!hasSelectionHint()) setFeedback(0);
                render();
                if (sameConnection && !toolsOpen) handler.postDelayed(poll, sent || requestedMode != null || requestedSpeed != null || requestedWater != null ? 1_500 : 8_000);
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
        boolean ready = current != null && reachable && !busy && RobotVacuum.Command.LOCATE.available(current);
        String robotState = current != null ? current.optString("state")
                : readAttempted ? "unavailable" : device.state();
        renderBadge(robotState);
        String charge = observation == null ? "" : observation.battery();
        updateStat(battery, R.string.robot_battery_short, R.drawable.ic_robot_battery,
                charge.isEmpty() ? "—" : charge);
        String filterLife = observation == null ? "" : observation.filterLife();
        updateStat(filter, R.string.robot_filter, R.drawable.ic_robot_filter,
                filterLife.isEmpty() ? "—" : filterLife);
        tanks.forEach((tank, tile) -> {
            String value = observation == null ? "—" : observation.tank(activity, tank, false);
            String compact = observation == null ? "—" : observation.tank(activity, tank, true);
            updateStat(tile.value(), tile.label(), tile.icon(), compact);
            String description = activity.getString(R.string.robot_tank_value, activity.getString(tank.label), value);
            if (!android.text.TextUtils.equals(tile.value().getContentDescription(), description)) {
                tile.value().setContentDescription(description);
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
        renderWater(ready);
        boolean pause = current != null && canPause(current);
        start.setEnabled(ready && (pause || RobotVacuum.Command.START.available(current)
                && (scope != RobotVacuum.Scope.ALL || repeat > 1 || RobotVacuum.Command.START.supported(current))));
        iconLabel(start, activity.getString(pause ? R.string.robot_pause : R.string.robot_start),
                pause ? android.R.drawable.ic_media_pause : R.drawable.ic_robot_play, 20);
        dock.setEnabled(ready && RobotVacuum.Command.DOCK.supported(current) && RobotVacuum.Command.DOCK.available(current));
        locate.setEnabled(ready && RobotVacuum.Command.LOCATE.supported(current));
        iconLabel(dock, activity.getString(R.string.robot_to_base), R.drawable.ic_room_home, 20);
        iconLabel(locate, activity.getString(R.string.robot_locate), R.drawable.ic_robot_speaker, 20);
    }

    private void renderModes(boolean ready) {
        var active = observation == null ? null : observation.activeMode();
        modes.forEach((mode, button) -> {
            String option = observation == null ? "" : observation.modeOption(mode);
            button.setVisibility(mode == active || !option.isEmpty() ? View.VISIBLE : View.GONE);
            button.setEnabled(ready && !option.isEmpty());
            button.setSelected(mode == (requestedMode == null ? active : requestedMode));
        });
        boolean visible = modes.values().stream().anyMatch(button -> button.getVisibility() == View.VISIBLE);
        ((View) modeHeading.getParent()).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private boolean canPause(JSONObject current) {
        return RobotVacuum.Command.PAUSE.supported(current) && RobotVacuum.Command.PAUSE.available(current);
    }

    private void renderBadge(String robotState) {
        if (robotState.equals(renderedState)) return;
        renderedState = robotState;
        boolean docked = "docked".equals(robotState);
        int color = docked ? statusInk : muted;
        NordicPanel.updateText(state, activity.getText(RobotVacuum.stateLabel(robotState)));
        state.setTextColor(color);
        state.setBackground(shape(docked ? statusFill : tonal, PILL_RADIUS, Color.TRANSPARENT));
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
                chip.setMinHeight(dp(48));
                chip.setBackground(buttonBackground(false, true));
                chip.setOnClickListener(view -> {
                    if (!selectedTargets.remove(id)) {
                        selectedTargets.add(id);
                    }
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

    private RobotVacuum.CleaningMode selectedMode() {
        return requestedMode != null ? requestedMode : observation == null ? null : observation.activeMode();
    }

    private void renderWater(boolean ready) {
        var mode = observation == null ? null : observation.activeMode();
        var setting = mode == null || mode == RobotVacuum.CleaningMode.SWEEP || requestedMode != null
                ? null : observation.waterSetting();
        waterSection.setVisibility(setting == null ? View.GONE : View.VISIBLE);
        if (setting == null) return;
        if (busy) {
            water.setEnabled(false);
            return;
        }
        if (waterTracking || waterPending) return;
        waterStops = RobotVacuum.waterStops(setting);
        water.setMax(Math.max(0, waterStops.size() - 1));
        water.setKeyProgressIncrement(1);
        int position = requestedWater == null ? RobotVacuum.waterPosition(setting, waterStops)
                : waterStops.indexOf(requestedWater);
        water.setProgress(Math.max(0, position));
        water.setEnabled(ready && requestedWater == null && waterStops.size() > 1);
        updateWaterLabel(position);
    }

    private void updateWaterLabel(int progress) {
        CharSequence value = activity.getText(R.string.home_tile_unavailable);
        if (progress >= 0 && progress < waterStops.size()) {
            String actual = waterStops.get(progress);
            value = switch (actual) {
                case "low", "slightly_dry" -> activity.getText(R.string.robot_water_low);
                case "medium", "moist" -> activity.getText(R.string.robot_water_medium);
                case "high", "wet" -> activity.getText(R.string.robot_water_high);
                default -> actual.replace('_', ' ');
            };
        }
        NordicPanel.updateText(waterValue, value);
        ViewCompat.setStateDescription(water, value);
    }

    private boolean confirmedWater() {
        var setting = observation.waterSetting();
        if (setting == null) return false;
        var stops = RobotVacuum.waterStops(setting);
        int selected = RobotVacuum.waterPosition(setting, stops);
        return selected >= 0 && requestedWater.equals(stops.get(selected));
    }

    private void commitWater() {
        handler.removeCallbacks(commitWater);
        waterPending = false;
        if (busy || toolsOpen || !reachable || !water.isShown() || !water.isEnabled() || observation == null) return;
        var robot = observation;
        var setting = robot.waterSetting();
        int progress = water.getProgress();
        if (setting == null || progress >= waterStops.size()
                || RobotVacuum.waterPosition(setting, waterStops) == progress) return;
        String value = waterStops.get(progress);
        requestedWater = value;
        confirmWaterBy = 0;
        nextDetailsRead = 0;
        load(() -> connection.setRobotWater(robot, value));
    }

    private void renderPower(JSONObject current, boolean ready) {
        if (powerTracking || powerDirty) return;
        var mode = selectedMode();
        boolean supportsFan = current != null && RobotVacuum.Command.FAN.supported(current)
                && mode != RobotVacuum.CleaningMode.MOP;
        var available = supportsFan ? RobotVacuum.fanSpeeds(current) : List.<String>of();
        powerSection.setVisibility(available.isEmpty() ? View.GONE : View.VISIBLE);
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
        power.setEnabled(ready && speeds.size() > 1);
        highlightPower(selected, selected >= 0);
    }

    private void highlightPower(int selected, boolean known) {
        if (highlightedPower == selected) return;
        highlightedPower = selected;
        power.getThumb().setAlpha(known ? 255 : 0);
        power.setProgressTintList(ColorStateList.valueOf(known ? primary : Color.TRANSPARENT));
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
        if (row.getChildCount() != 0) placement.setMarginStart(dp(8));
        row.addView(button, placement);
        return button;
    }

    private void tool(LinearLayout row, int label, int icon, Consumer<Runnable> open) {
        var control = button(activity.getText(label), false);
        control.setMinHeight(dp(48));
        control.setBackground(buttonBackground(false, true));
        iconLabel(control, activity.getString(label), icon, 20);
        control.setOnClickListener(view -> openTool(open));
        var placement = slot();
        if (row.getChildCount() != 0) placement.setMarginStart(dp(8));
        row.addView(control, placement);
    }

    private void openTool(Consumer<Runnable> open) {
        if (busy || toolsOpen || !connected.getAsBoolean()) return;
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
    }

    private void addScope(LinearLayout row, RobotVacuum.Scope option, int label) {
        var button = segmentButton(activity.getText(label), SEGMENT_HEIGHT);
        button.setMaxLines(1);
        button.setPaddingRelative(dp(3), dp(5), dp(3), dp(5));
        button.setAutoSizeTextTypeUniformWithConfiguration(11, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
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
        button.setTextSize(12);
        button.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        button.setPadding(dp(3), dp(7), dp(3), dp(6));
        button.setMinHeight(dp(80));
        int display = switch (mode) {
            case SWEEP -> R.string.robot_mode_card_vacuum;
            case SWEEP_AND_MOP -> R.string.robot_mode_card_combo;
            case MOP -> R.string.robot_mode_card_mop;
            case MOP_AFTER_SWEEP -> R.string.robot_mode_card_sequence;
        };
        button.setText(display);
        button.setContentDescription(activity.getText(mode.label));
        button.setCompoundDrawablePadding(dp(4));
        var glyph = drawable(mode.icon, 20);
        button.setCompoundDrawablesRelative(null, glyph, null, null);
        androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(button, button.getTextColors());
        button.setBackground(buttonBackground(false, true, 14));
        button.setOnClickListener(view -> {
            var current = observation;
            if (current == null || busy || !reachable || toolsOpen || button.isSelected()) return;
            requestedMode = mode;
            confirmModeBy = 0;
            load(() -> connection.setRobotMode(current, mode));
        });
        modes.put(mode, button);
        var placement = slot();
        if (row.getChildCount() != 0) placement.setMarginStart(dp(3));
        row.addView(button, placement);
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
        row.setBackground(shape(tonal, PILL_RADIUS, border));
        return row;
    }

    private Button segmentButton(CharSequence label, int height) {
        var button = button(label, false);
        button.setMinHeight(Math.max(dp(48), dp(height) - 2 * dp(SEGMENT_INSET)));
        return button;
    }

    private TextView sectionTitle(int label, int icon) {
        TextView header = text(15, false);
        header.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        iconLabel(header, activity.getString(label), icon, 20);
        ViewCompat.setAccessibilityHeading(header, true);
        return header;
    }

    private LinearLayout section(int title, int icon) {
        var section = column();
        decorateSection(section);
        var titlePlacement = new LinearLayout.LayoutParams(-1, -2);
        titlePlacement.bottomMargin = dp(4);
        section.addView(sectionTitle(title, icon), titlePlacement);
        add(section, 8);
        return section;
    }

    private void decorateSection(LinearLayout section) {
        section.setPadding(dp(6), dp(5), dp(6), dp(5));
        section.setBackground(shape(tonal, 18, Color.TRANSPARENT));
    }

    private LinearLayout column() {
        var column = new LinearLayout(themed);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private TextView stat(LinearLayout row) {
        if (row.getChildCount() != 0) {
            var line = new View(themed);
            line.setBackgroundColor(border);
            row.addView(line, new LinearLayout.LayoutParams(dp(1), dp(13)));
        }
        var view = text(10, false);
        view.setSingleLine(true);
        view.setGravity(Gravity.CENTER);
        view.setPaddingRelative(dp(5), dp(7), dp(5), dp(7));
        row.addView(view, new LinearLayout.LayoutParams(-2, -2, 1));
        return view;
    }

    private void updateStat(TextView view, int title, int icon, String value) {
        iconLabel(view, activity.getString(R.string.robot_status_inline, activity.getString(title), value), icon, 12);
    }

    private android.graphics.drawable.Drawable drawable(int resource, int size) {
        var glyph = AppCompatResources.getDrawable(themed, resource).mutate();
        glyph.setBounds(0, 0, dp(size), dp(size));
        return glyph;
    }

    private void showConsumables() {
        var details = new Dialog(themed);
        details.requestWindowFeature(Window.FEATURE_NO_TITLE);
        var panel = new NordicPanel(activity, R.string.robot_consumables, true);
        for (var tank : RobotVacuum.Tank.values()) {
            String reading = observation == null ? "—" : observation.tank(activity, tank, false);
            panel.status().setText(activity.getString(R.string.robot_tank_value,
                    activity.getString(tank.label), reading));
        }
        String reading = observation == null ? "" : observation.filterLife();
        panel.status().setText(activity.getString(R.string.robot_tank_value, activity.getString(R.string.robot_filter),
                reading.isEmpty() ? "—" : reading));
        panel.compactAction(panel.content, R.string.setup_guide_back, ignored -> details.dismiss());
        panel.showCompactDialog(details);
    }

    private Button iconButton(int resource, int label) {
        var control = button("", false);
        var glyph = drawable(resource, 22);
        glyph.setTint(ink);
        control.setCompoundDrawablesRelative(null, glyph, null, null);
        control.setContentDescription(activity.getText(label));
        return control;
    }

    private int color(int attribute) {
        return MaterialColors.getColor(themed, attribute, "RobotPanel");
    }

    private static int blend(int base, int tint, float ratio) {
        return androidx.core.graphics.ColorUtils.blendARGB(base, tint, ratio);
    }

    private static int withAlpha(int color, int alpha) {
        return androidx.core.graphics.ColorUtils.setAlphaComponent(color, alpha);
    }

    private Button button(CharSequence label, boolean primary) {
        var button = new Button(themed);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(0);
        button.setPadding(dp(7), dp(5), dp(7), dp(5));
        button.setStateListAnimator(null);
        button.setBackground(buttonBackground(primary, false));
        button.setTextColor(primary ? ColorStateList.valueOf(onPrimary) : new ColorStateList(new int[][] {
                {android.R.attr.state_selected}, {-android.R.attr.state_enabled}, {}},
                new int[]{onPrimary, muted, ink}));
        return button;
    }

    private RippleDrawable buttonBackground(boolean primary, boolean outlined) {
        return buttonBackground(primary, outlined, PILL_RADIUS);
    }

    private RippleDrawable buttonBackground(boolean primary, boolean outlined, int radius) {
        var states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected, android.R.attr.state_focused},
                shape(this.primary, radius, border));
        states.addState(new int[]{android.R.attr.state_selected}, shape(this.primary, radius, Color.TRANSPARENT));
        states.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                shape(primary ? this.primary : tonal, radius, ink));
        states.addState(new int[0], shape(primary ? this.primary : outlined ? tonal : Color.TRANSPARENT,
                radius, outlined ? border : Color.TRANSPARENT));
        return new RippleDrawable(ColorStateList.valueOf(pressed), states,
                shape(Color.WHITE, radius, Color.TRANSPARENT));
    }

    private LinearLayout row() {
        var row = new LinearLayout(themed);
        row.setBaselineAligned(false);
        return row;
    }

    private LinearLayout.LayoutParams slot() {
        return new LinearLayout.LayoutParams(0, -1, 1);
    }

    private TextView text(int size, boolean bold) {
        var text = new TextView(themed);
        text.setTextSize(size);
        text.setTextColor(ink);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private void add(View view, int gap) {
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = dp(gap);
        content.addView(view, placement);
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
