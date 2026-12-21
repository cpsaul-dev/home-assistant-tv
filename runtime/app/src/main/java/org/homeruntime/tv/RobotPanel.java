package org.homeruntime.tv;

import android.app.Dialog;
import android.content.Context;
import android.widget.ScrollView;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.function.Consumer;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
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
    private final HomeVisual visual;
    private final Context themed;
    private final int ink, surface, tonal, border, muted, primary, statusFill, statusInk;
    private static final int SEGMENT_HEIGHT = 52;
    private static final int SEGMENT_INSET = 2;

    private record Caption(String text, int color, int icon) {}
    private record TankTile(TextView value, int icon) {}

    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final HomeAssistant.Device device;
    private final Executor worker;
    private final BooleanSupplier connected;
    private final Runnable changed;
    private final Dialog dialog;
    private final boolean fullPage;
    private final LinearLayout content;
    private LinearLayout overview;
    private LinearLayout cleaningOptions;
    private com.google.android.material.bottomsheet.BottomSheetDialog optionsDialog;
    private Button mapButton;
    private ImageView mapPreview;
    private Button showCleaningOptions;
    private String previewSource = "";
    private long nextPreview;
    private boolean previewLoading;
    private final TextView state;
    private final android.widget.ProgressBar progressBar;
    private final TextView progressText;
    private final TextView battery;
    private final TextView filter;
    private final TextView feedback;
    private TextView optionsFeedback;
    private final TextView noTargets;
    private final HorizontalScrollView targetScroll;
    private final LinearLayout targetRow;
    private final SeekBar power;
    private final LinearLayout powerLabels;
    private final EnumMap<RobotVacuum.Tank, TankTile> tanks = new EnumMap<>(RobotVacuum.Tank.class);
    private final EnumMap<RobotVacuum.Scope, Button> scopes = new EnumMap<>(RobotVacuum.Scope.class);
    private final Map<Integer, Button> passes = new LinkedHashMap<>();
    private final EnumMap<RobotVacuum.CleaningMode, Button> modes = new EnumMap<>(RobotVacuum.CleaningMode.class);
    private final TextView modeHeading;
    private final LinearLayout powerSection;
    private final LinearLayout waterSection;
    private final SeekBar water;
    private final TextView waterValue;
    private final TextView waterScaleStart;
    private final TextView waterScaleMiddle;
    private final TextView waterScaleEnd;
    private final WaterThumb waterThumb;
    private boolean numericWater;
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
        visual = HomeVisual.cream(activity);
        themed = visual.context;
        surface = visual.surface;
        tonal = visual.tonal;
        ink = visual.ink;
        muted = visual.muted;
        border = visual.border;
        primary = visual.primary;
        statusFill = visual.successSurface;
        statusInk = visual.successText;
        fullPage = activity.isPhoneClient() && !activity.isQuickHome();
        dialog = new CardReturn(activity, themed, device.id(), fullPage);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        content = column();
        int inset = dp(fullPage ? HomeVisual.PAGE_INSET : 10);
        content.setPadding(inset, dp(fullPage ? HomeVisual.CONTROL_GAP : HomeVisual.SECTION_GAP),
                inset, dp(HomeVisual.CONTROL_GAP));
        var heading = text(HomeVisual.TITLE_SP, true);
        heading.setText(device.label().isBlank() ? activity.getString(R.string.robot_title) : device.label());
        heading.setGravity(Gravity.CENTER);
        ViewCompat.setAccessibilityHeading(heading, true);
        add(heading, 0);
        state = text(14, true);
        state.setPaddingRelative(dp(12), dp(4), dp(12), dp(4));
        state.setGravity(Gravity.CENTER);
        state.setCompoundDrawablePadding(dp(6));
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var badge = new LinearLayout.LayoutParams(-2, -2);
        badge.gravity = Gravity.CENTER_HORIZONTAL;
        badge.topMargin = dp(HomeVisual.CONTROL_GAP);
        content.addView(state, badge);
        // Progress of the current clean, when the integration reports it.
        progressBar = new android.widget.ProgressBar(themed, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(ColorStateList.valueOf(statusInk));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(border));
        progressBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        progressBar.setVisibility(View.GONE);
        var barPlacement = new LinearLayout.LayoutParams(-1, dp(5));
        barPlacement.setMargins(dp(8), dp(HomeVisual.CONTROL_GAP), dp(8), 0);
        content.addView(progressBar, barPlacement);
        progressText = text(12, false);
        progressText.setTextColor(muted);
        progressText.setGravity(Gravity.CENTER);
        progressText.setVisibility(View.GONE);
        content.addView(progressText, new LinearLayout.LayoutParams(-1, -2));

        // Small icons with a traffic-light dot; only the battery shows its number.
        var stats = row();
        stats.setGravity(Gravity.CENTER);
        battery = stat(stats);
        tanks.put(RobotVacuum.Tank.WATER,
                new TankTile(stat(stats), R.drawable.ic_robot_water));
        tanks.put(RobotVacuum.Tank.SOAP,
                new TankTile(stat(stats), R.drawable.ic_robot_detergent));
        filter = stat(stats);
        tanks.put(RobotVacuum.Tank.WASTE,
                new TankTile(stat(stats), R.drawable.ic_robot_waste));
        add(stats, HomeVisual.CONTROL_GAP);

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
        var targetPlacement = new LinearLayout.LayoutParams(-1, -2);
        targetPlacement.topMargin = dp(SEGMENT_INSET * 2);
        area.addView(targetScroll, targetPlacement);
        noTargets = text(13, false);
        noTargets.setTextColor(muted);
        area.addView(noTargets, new LinearLayout.LayoutParams(-1, -2));

        var modesSection = section(R.string.robot_cleaning_mode, R.drawable.ic_robot_broom);
        modeHeading = (TextView) modesSection.getChildAt(0);
        var modeRow = new NordicPanel.EqualHeightRow(themed);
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
            var button = segmentButton(activity.getString(R.string.robot_passes_value, count), HomeVisual.SECONDARY_PILL_HEIGHT);
            button.setOnClickListener(view -> {
                repeat = selected;
                render();
            });
            passes.put(count, button);
            passRow.addView(button, slot());
        }
        add(passesSection, sectionGap());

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
        styleSlider(power);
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
        powerSection.addView(power, sliderPlacement());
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
        styleSlider(water);
        waterThumb = new WaterThumb();
        water.setThumb(waterThumb);
        water.setThumbOffset(waterThumb.getIntrinsicWidth() / 2);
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
        waterSection.addView(water, sliderPlacement());
        var waterScale = row();
        waterScaleStart = scaleLabel(waterScale, Gravity.START);
        waterScaleMiddle = scaleLabel(waterScale, Gravity.CENTER);
        waterScaleEnd = scaleLabel(waterScale, Gravity.END);
        waterSection.addView(waterScale, new LinearLayout.LayoutParams(-1, -2));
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
        start.setMinHeight(dp(HomeVisual.TOUCH_TARGET));
        start.setOnClickListener(view -> startCleaning());
        add(start, HomeVisual.CONTROL_GAP);
        var actions = new NordicPanel.EqualHeightRow(themed);
        dock = action(actions, R.string.robot_to_base, RobotVacuum.Command.DOCK);
        locate = action(actions, R.string.robot_locate, RobotVacuum.Command.LOCATE);
        var tools = new RobotToolsPanel(activity, connection, device, worker, connected);
        var toolsRow = new NordicPanel.EqualHeightRow(themed);
        tool(toolsRow, R.string.robot_schedule_action, R.drawable.ic_robot_calendar, tools::openSchedule);
        mapButton = tool(toolsRow, R.string.robot_map_action, R.drawable.ic_robot_map, tools::openMaps);
        add(toolsRow, 8);
        add(actions, 8);
        feedback = text(13, false);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.setVisibility(View.GONE);
        add(feedback, 6);
        if (fullPage) {
            arrangeMobileOverview(area, modesSection, passesSection, toolsRow, actions,
                    () -> openTool(tools::openMaps));
        }
        dialog.setOnDismissListener(ignored -> {
            if (optionsDialog != null) optionsDialog.dismiss();
            handler.removeCallbacks(poll);
            clearPowerEdit();
            handler.removeCallbacks(commitWater);
            waterPending = false;
        });
    }

    void show(Runnable configureCard) {
        if (configureCard != null) {
            var action = button(activity.getText(R.string.card_quick_action), false);
            action.setBackground(buttonBackground(false, true));
            action.setOnClickListener(view -> {
                dialog.dismiss();
                configureCard.run();
            });
            if (overview != null) {
                var placement = new LinearLayout.LayoutParams(-1, -2);
                placement.topMargin = dp(HomeVisual.CONTROL_GAP);
                overview.addView(action, placement);
            } else add(action, HomeVisual.CONTROL_GAP);
        }
        render();
        var scroll = new ScrollView(themed);
        // When a sheet is taller than the screen (TV), fade the last row instead of cutting it.
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(32));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        var shell = column();
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (fullPage) {
            dialog.setContentView(shell);
            MobileDevicePage.show(dialog, shell, visual);
            load(null);
            return;
        }
        shell.setBackground(shape(surface, HomeVisual.SHEET_RADIUS, Color.TRANSPARENT));
        shell.setClipToOutline(true);
        var back = NordicPanel.backButton(activity, visual, view -> dialog.dismiss());
        var footer = new LinearLayout.LayoutParams(-1, -2);
        footer.setMargins(dp(10), 0, dp(10), dp(6));
        shell.addView(back, footer);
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

    private void arrangeMobileOverview(View area, View modes, View passes, View tools, View actions,
                                       Runnable openMap) {
        overview = column();
        cleaningOptions = column();
        var title = text(HomeVisual.LABEL_SP, true);
        title.setText(R.string.robot_cleaning_options);
        ViewCompat.setAccessibilityHeading(title, true);
        cleaningOptions.addView(title);
        title.setTextSize(20);
        mapPreview = new ImageView(themed);
        mapPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mapPreview.setPadding(dp(8), dp(8), dp(8), dp(8));
        mapPreview.setBackground(shape(tonal, HomeVisual.SHEET_RADIUS, border));
        mapPreview.setContentDescription(activity.getText(R.string.robot_current_map));
        mapPreview.setOnClickListener(view -> openMap.run());
        mapPreview.setVisibility(View.GONE);
        int previewHeight = Math.min(285, Math.max(160, activity.getResources().getConfiguration().screenHeightDp / 3));
        var previewPlacement = new LinearLayout.LayoutParams(-1, dp(previewHeight));
        previewPlacement.topMargin = dp(HomeVisual.CONTROL_GAP);
        overview.addView(mapPreview, previewPlacement);
        showCleaningOptions = button(activity.getText(R.string.robot_cleaning_options), false);
        showCleaningOptions.setBackground(buttonBackground(false, true));
        var expand = AppCompatResources.getDrawable(activity, R.drawable.ic_robot_expand).mutate();
        expand.setTint(visual.ink);
        showCleaningOptions.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, expand, null);
        showCleaningOptions.setPaddingRelative(dp(HomeVisual.PAGE_INSET), 0, dp(HomeVisual.PAGE_INSET), 0);
        showCleaningOptions.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        showCleaningOptions.setSingleLine(true);
        showCleaningOptions.setEllipsize(android.text.TextUtils.TruncateAt.END);
        showCleaningOptions.setContentDescription(activity.getText(R.string.robot_cleaning_options));
        showCleaningOptions.setOnClickListener(view -> openCleaningOptions());
        var optionPlacement = new LinearLayout.LayoutParams(-1, -2);
        optionPlacement.topMargin = dp(HomeVisual.CONTROL_GAP);
        // Order: map, where to clean, options, then the main button and one row of tools.
        content.removeView(area);
        overview.addView(area);
        overview.addView(showCleaningOptions, optionPlacement);
        for (View part : List.of(start, tools)) {
            content.removeView(part);
            overview.addView(part);
        }
        // Four tools in one row get cut ("Progr…") on a phone: keep two rows of two.
        content.removeView(actions);
        var actionsPlacement = new LinearLayout.LayoutParams(-1, -2);
        actionsPlacement.topMargin = dp(HomeVisual.CONTROL_GAP);
        overview.addView(actions, actionsPlacement);
        for (View option : List.of(modes, passes, powerSection, waterSection)) {
            content.removeView(option);
            cleaningOptions.addView(option);
        }
        optionsFeedback = text(13, false);
        optionsFeedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        optionsFeedback.setVisibility(View.GONE);
        cleaningOptions.addView(optionsFeedback);
        content.addView(overview, content.indexOfChild(feedback), new LinearLayout.LayoutParams(-1, -2));
    }

    private boolean optionsVisible() {
        return optionsDialog != null && optionsDialog.isShowing();
    }

    private void openCleaningOptions() {
        if (optionsDialog != null) return;
        var sheet = new com.google.android.material.bottomsheet.BottomSheetDialog(themed);
        optionsDialog = sheet;
        var body = column();
        var handle = new com.google.android.material.bottomsheet.BottomSheetDragHandleView(themed);
        handle.setImageTintList(ColorStateList.valueOf(visual.muted));
        var handlePlacement = new LinearLayout.LayoutParams(-2, -2);
        handlePlacement.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(handle, handlePlacement);
        var scroll = new androidx.core.widget.NestedScrollView(themed);
        int inset = dp(HomeVisual.PAGE_INSET);
        cleaningOptions.setPadding(inset, 0, inset, inset);
        var previousParent = cleaningOptions.getParent();
        if (previousParent instanceof android.view.ViewGroup group) group.removeView(cleaningOptions);
        scroll.addView(cleaningOptions, new android.widget.FrameLayout.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        ViewCompat.setAccessibilityPaneTitle(body, activity.getText(R.string.robot_cleaning_options));
        sheet.setContentView(body);
        sheet.setDismissWithAnimation(true);
        sheet.setOnDismissListener(ignored -> {
            if (optionsDialog != sheet) return;
            optionsDialog = null;
            if (dialog.isShowing()) {
                if (!showCleaningOptions.isInTouchMode()) showCleaningOptions.requestFocus();
                loadMapPreview();
            }
        });
        sheet.getBehavior().setSkipCollapsed(true);
        var container = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (container != null) {
            var height = container.getLayoutParams();
            int screenHeight = Math.round(activity.getResources().getConfiguration().screenHeightDp * .78f);
            sheet.getBehavior().setMaxHeight(dp(screenHeight));
            height.height = -2;
            container.setLayoutParams(height);
            container.setBackgroundTintList(ColorStateList.valueOf(surface));
        }
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    private void loadMapPreview() {
        if (mapPreview == null || optionsVisible() || observation == null || !dialog.isShowing()) return;
        var camera = observation.dreame() ? observation.settings().get("map") : null;
        if (camera == null) {
            previewSource = "";
            mapPreview.setVisibility(View.GONE);
            mapButton.setVisibility(View.VISIBLE);
            return;
        }
        String source = camera.optString("entity_id") + "\n" + observation.mapKey();
        if (!source.equals(previewSource)) {
            previewSource = source;
            nextPreview = 0;
            // Keep the map link and the controls below it stable while decoding.
            var placeholder = AppCompatResources.getDrawable(activity, R.drawable.ic_robot_map).mutate();
            placeholder.setTint(visual.muted);
            mapPreview.setScaleType(ImageView.ScaleType.CENTER);
            mapPreview.setImageDrawable(placeholder);
            mapPreview.setVisibility(View.VISIBLE);
            mapButton.setVisibility(View.GONE);
        }
        long now = SystemClock.elapsedRealtime();
        if (previewLoading || now < nextPreview) return;
        previewLoading = true;
        nextPreview = now + 30_000;
        worker.execute(() -> {
            android.graphics.Bitmap image = null;
            try {
                image = RobotToolsPanel.decodeMap(connection.robotMap(camera, null));
            } catch (IOException | JSONException ignored) {
                // Keep the last map for this floor while the camera reconnects.
            }
            var bitmap = image;
            activity.runOnUiThread(() -> {
                previewLoading = false;
                if (!dialog.isShowing() || activity.isDestroyed() || !connected.getAsBoolean()) return;
                if (!source.equals(previewSource)) {
                    loadMapPreview();
                    return;
                }
                if (bitmap == null) return;
                mapPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
                mapPreview.setImageBitmap(bitmap);
            });
        });
    }

    private void startCleaning() {
        if (observation == null || busy || !reachable) return;
        String current = observedState(observation.state());
        if ("paused".equals(current)) {
            if (!RobotVacuum.washingPaused(observation.state(),observation.settings().get("self_wash_base_status")))
                load(() -> connection.controlRobot(device.id(), RobotVacuum.Command.RESUME, null));
            return;
        }
        if (canPause(observation.state(), current)) {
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
        boolean readDetails = !reachable || previous == null || action != null
                || previous.settings().containsKey("self_wash_base_status")
                || requestedMode != null || requestedWater != null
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
                // The badge already reads "No disponible" when the robot can't be read.
                else if (!reachable) setFeedback(0);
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
        if (optionsFeedback != null) {
            boolean show = message != 0 && !hasSelectionHint();
            if (show) NordicPanel.updateText(optionsFeedback, activity.getText(message));
            optionsFeedback.setVisibility(show ? View.VISIBLE : View.GONE);
        }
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
        String robotState = readAttempted && !reachable ? "unavailable"
                : current != null ? observedState(current) : device.state();
        renderBadge(robotState);
        String charge = observation == null ? "" : observation.battery();
        updateStat(battery, R.string.robot_battery_short, R.drawable.ic_robot_battery,
                charge.isEmpty() ? "—" : charge, RobotVacuum.percentLevel(charge, 50, 20), true);
        String filterLife = observation == null ? "" : observation.filterLife();
        updateStat(filter, R.string.robot_filter, R.drawable.ic_robot_filter,
                filterLife.isEmpty() ? "—" : filterLife, RobotVacuum.percentLevel(filterLife, 30, 10), false);
        tanks.forEach((tank, tile) -> {
            String value = observation == null ? "—" : observation.tank(activity, tank, false);
            int level = observation == null ? -1 : observation.tankLevel(tank);
            updateStat(tile.value(), tank.label, tile.icon(), value, level, false);
            String description = activity.getString(R.string.robot_tank_value, activity.getString(tank.label), value);
            if (!android.text.TextUtils.equals(tile.value().getContentDescription(), description)) {
                tile.value().setContentDescription(description);
                tile.value().setTooltipText(description);
            }
        });
        renderProgress(robotState);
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
        boolean pause = current != null && canPause(current, robotState);
        boolean stationBusy = "drying".equals(robotState) || "washing".equals(robotState);
        boolean paused = "paused".equals(robotState);
        boolean washPaused = paused && RobotVacuum.washingPaused(current,observation.settings().get("self_wash_base_status"));
        start.setEnabled(ready && !stationBusy && (paused
                ? !washPaused && RobotVacuum.Command.RESUME.supported(current) && RobotVacuum.Command.RESUME.available(current)
                : pause || RobotVacuum.Command.START.available(current)
                && (scope != RobotVacuum.Scope.ALL || repeat > 1 || RobotVacuum.Command.START.supported(current))));
        iconLabel(start, activity.getString(pause ? R.string.robot_pause : washPaused ? R.string.robot_wash_paused
                : paused ? R.string.robot_resume : R.string.robot_start),
                pause ? android.R.drawable.ic_media_pause : R.drawable.ic_robot_play, 20);
        dock.setEnabled(ready && !stationBusy && RobotVacuum.Command.DOCK.supported(current) && RobotVacuum.Command.DOCK.available(current));
        locate.setEnabled(ready && RobotVacuum.Command.LOCATE.supported(current));
        iconLabel(dock, activity.getString(R.string.robot_to_base), R.drawable.ic_room_home, 20);
        // In the single row of tools on the phone the short word fits on one line.
        iconLabel(locate, activity.getString(fullPage ? R.string.robot_locate_short : R.string.robot_locate),
                R.drawable.ic_robot_speaker, 20);
        locate.setContentDescription(activity.getString(R.string.robot_locate));
        renderOptionsSummary();
        loadMapPreview();
    }

    private void renderProgress(String robotState) {
        var values = observation == null || !RobotVacuum.isCleaning(robotState)
                ? new double[]{-1, -1, -1} : observation.progress();
        progressBar.setVisibility(values[0] >= 0 ? View.VISIBLE : View.GONE);
        if (values[0] >= 0) progressBar.setProgress((int) Math.round(Math.min(100, values[0])), true);
        var parts = new java.util.ArrayList<String>();
        if (values[1] >= 0) parts.add(activity.getString(R.string.robot_progress_area, Math.round(values[1])));
        if (values[2] >= 0) parts.add(activity.getString(R.string.robot_progress_minutes, Math.round(values[2])));
        progressText.setVisibility(parts.isEmpty() ? View.GONE : View.VISIBLE);
        NordicPanel.updateText(progressText, String.join(" · ", parts));
    }

    /** "Opciones de limpieza" followed, in a quieter colour, by what is chosen inside. */
    private void renderOptionsSummary() {
        if (showCleaningOptions == null) return;
        var parts = new java.util.ArrayList<CharSequence>();
        modes.values().stream().filter(button -> button.isSelected() && button.getVisibility() == View.VISIBLE)
                .findFirst().ifPresent(button -> parts.add(button.getText()));
        if (repeat > 1) parts.add(activity.getString(R.string.robot_passes_value, repeat));
        if (powerSection.getVisibility() == View.VISIBLE && speeds != null && !speeds.isEmpty()) {
            int index = Math.max(0, Math.min(speeds.size() - 1, power.getProgress()));
            parts.add(speedLabel(speeds.get(index)));
        }
        if (waterSection.getVisibility() == View.VISIBLE && waterValue.getVisibility() == View.VISIBLE
                && waterValue.getText().length() > 0) parts.add(waterValue.getText());
        // One line: the short title plus the choices, cut with "…" if they still don't fit.
        var label = new android.text.SpannableStringBuilder(activity.getText(parts.isEmpty()
                ? R.string.robot_cleaning_options : R.string.robot_options_short));
        if (!parts.isEmpty()) {
            int start = label.length();
            label.append("  ").append(android.text.TextUtils.join(" · ", parts));
            label.setSpan(new android.text.style.ForegroundColorSpan(muted), start, label.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (!android.text.TextUtils.equals(showCleaningOptions.getText(), label)) showCleaningOptions.setText(label);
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

    private String observedState(JSONObject current) {
        return RobotVacuum.activityState(current, observation.settings().get("self_wash_base_status"));
    }

    private boolean canPause(JSONObject current, String observed) {
        return (RobotVacuum.isCleaning(observed) || "returning".equals(observed))
                && RobotVacuum.Command.PAUSE.supported(current) && RobotVacuum.Command.PAUSE.available(current);
    }

    private void renderBadge(String robotState) {
        if (robotState.equals(renderedState)) return;
        renderedState = robotState;
        boolean docked = List.of("docked", "charging", "charged").contains(robotState);
        int color = docked ? statusInk : muted;
        NordicPanel.updateText(state, activity.getText(RobotVacuum.stateLabel(robotState)));
        state.setTextColor(color);
        state.setBackground(shape(docked ? statusFill : tonal, HomeVisual.PILL_RADIUS, Color.TRANSPARENT));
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
                chip.setMinHeight(dp(HomeVisual.SECONDARY_PILL_HEIGHT));
                chip.setTextSize(12);
                chip.setPaddingRelative(dp(HomeVisual.CONTROL_GAP), dp(2), dp(HomeVisual.CONTROL_GAP), dp(2));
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
        numericWater = setting.optString("entity_id").startsWith("number.");
        boolean humidityScale = numericWater && waterStops.size() > 3;
        NordicPanel.updateText(waterScaleStart, humidityScale ? activity.getText(R.string.robot_wetness_dry)
                : waterStops.isEmpty() ? "" : waterLabel(waterStops.get(0)));
        NordicPanel.updateText(waterScaleMiddle, humidityScale ? activity.getText(R.string.robot_wetness_moist)
                : waterStops.size() == 3 ? waterLabel(waterStops.get(1)) : "");
        NordicPanel.updateText(waterScaleEnd, humidityScale ? activity.getText(R.string.robot_wetness_wet)
                : waterStops.size() < 2 ? "" : waterLabel(waterStops.get(waterStops.size() - 1)));
        waterValue.setVisibility(numericWater ? View.GONE : View.VISIBLE);
        int position = requestedWater == null ? RobotVacuum.waterPosition(setting, waterStops)
                : waterStops.indexOf(requestedWater);
        water.setProgress(Math.max(0, position));
        water.setEnabled(ready && requestedWater == null && waterStops.size() > 1);
        updateWaterLabel(position);
    }

    private void updateWaterLabel(int progress) {
        CharSequence value = progress >= 0 && progress < waterStops.size()
                ? waterLabel(waterStops.get(progress)) : "";
        if (numericWater) waterThumb.setReading(progress >= 0 && progress < waterStops.size() ? value.toString() : "");
        else {
            waterThumb.setReading("");
            NordicPanel.updateText(waterValue, value);
        }
        ViewCompat.setStateDescription(water, value);
    }

    private CharSequence waterLabel(String value) {
        return switch (value) {
            case "low", "slightly_dry" -> activity.getText(R.string.robot_water_low);
            case "medium", "moist" -> activity.getText(R.string.robot_water_medium);
            case "high", "wet" -> activity.getText(R.string.robot_water_high);
            default -> value.replace('_', ' ');
        };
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
            powerLabels.removeAllViews();
            for (int i = 0; i < speeds.size(); i++) {
                String speed = speeds.get(i);
                var caption = text(12, false);
                caption.setText(speedLabel(speed));
                caption.setGravity(i == 0 ? Gravity.START : i == speeds.size() - 1 ? Gravity.END : Gravity.CENTER);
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
            case "silent", "quiet", "min", "minimum", "low", "eco", "gentle" -> R.string.robot_fan_silent;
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
        button.setMinHeight(dp(HomeVisual.TOUCH_TARGET));
        button.setBackground(buttonBackground(false, true));
        button.setOnClickListener(view -> load(() -> connection.controlRobot(device.id(), command, null)));
        fitOneLine(button);
        var placement = slot();
        if (row.getChildCount() != 0) placement.setMarginStart(dp(8));
        placement.height = -2;
        row.addView(button, placement);
        return button;
    }

    private Button tool(LinearLayout row, int label, int icon, Consumer<Runnable> open) {
        var control = button(activity.getText(label), false);
        control.setMinHeight(dp(HomeVisual.TOUCH_TARGET));
        control.setBackground(buttonBackground(false, true));
        iconLabel(control, activity.getString(label), icon, 20);
        control.setOnClickListener(view -> openTool(open));
        fitOneLine(control);
        var placement = slot();
        if (row.getChildCount() != 0) placement.setMarginStart(dp(8));
        placement.height = -2;
        row.addView(control, placement);
        return control;
    }

    /** Keeps a label with its icon on one line, shrinking the text a little before it would wrap. */
    private void fitOneLine(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(view, 10, 13, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
    }

    private void openTool(Consumer<Runnable> open) {
        if (busy || toolsOpen || !connected.getAsBoolean()) return;
        toolsOpen = true;
        handler.removeCallbacks(poll);
        if (!fullPage) RobotToolsPanel.setCovered(dialog, true);
        open.accept(() -> {
            toolsOpen = false;
            if (dialog.isShowing() && !activity.isDestroyed()) {
                if (!fullPage) RobotToolsPanel.setCovered(dialog, false);
                handler.removeCallbacks(poll);
                handler.postDelayed(poll, 400);
            }
        });
    }

    private void addScope(LinearLayout row, RobotVacuum.Scope option, int label) {
        var button = segmentButton(activity.getText(label), HomeVisual.COMPACT_PILL_HEIGHT);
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
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(3), dp(4), dp(3), dp(4));
        int display = switch (mode) {
            case SWEEP -> R.string.robot_mode_card_vacuum;
            case SWEEP_AND_MOP -> R.string.robot_mode_card_combo;
            case MOP -> R.string.robot_mode_card_mop;
            case MOP_AFTER_SWEEP -> R.string.robot_mode_card_sequence;
        };
        button.setText(display);
        button.setContentDescription(activity.getText(mode.label));
        button.setCompoundDrawablePadding(dp(4));
        var glyph = drawable(mode.icon, 18);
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
        if (row.getChildCount() != 0) placement.setMarginStart(dp(4));
        placement.height = -2;
        row.addView(button, placement);
    }

    private void iconLabel(TextView view, String label, int resource, int size) {
        int color = view.getCurrentTextColor();
        var caption = new Caption(label, color, resource);
        if (caption.equals(view.getTag())) return;
        var icon = AppCompatResources.getDrawable(activity, resource).mutate();
        icon.setBounds(0, 0, dp(size), dp(size));
        icon.setTint(color);
        var text = new android.text.SpannableString("\ufffc\u00a0 " + label);
        text.setSpan(new android.text.style.ReplacementSpan() {
            @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
                return icon.getBounds().width();
            }

            @Override public void draw(Canvas canvas, CharSequence text, int start, int end,
                                       float x, int top, int baseline, int bottom, Paint paint) {
                var metrics = paint.getFontMetrics();
                float center = baseline + (metrics.ascent + metrics.descent) / 2f;
                canvas.save();
                canvas.translate(x, center - icon.getBounds().height() / 2f);
                icon.draw(canvas);
                canvas.restore();
            }
        }, 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setText(text);
        view.setContentDescription(label);
        view.setTag(caption);
    }

    private TextView scaleLabel(LinearLayout row, int gravity) {
        var label = text(12, false);
        label.setGravity(gravity);
        label.setTextColor(muted);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(label, slot());
        return label;
    }

    private final class WaterThumb extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String reading = "";

        WaterThumb() {
            fill.setColor(primary);
            text.setColor(visual.onPrimary);
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setTextAlign(Paint.Align.CENTER);
        }

        void setReading(String value) {
            if (value.equals(reading)) return;
            reading = value;
            invalidateSelf();
        }

        @Override public int getIntrinsicWidth() { return dp(21); }
        @Override public int getIntrinsicHeight() { return dp(21); }

        @Override public void draw(Canvas canvas) {
            var bounds = getBounds();
            float x = bounds.exactCenterX();
            float y = bounds.exactCenterY();
            float radius = Math.min(bounds.width(), bounds.height()) / 2f;
            canvas.drawCircle(x, y, radius, fill);
            if (reading.isEmpty()) return;
            text.setTextSize(dp(10));
            float width = text.measureText(reading);
            if (width > radius * 1.65f) text.setTextSize(text.getTextSize() * radius * 1.65f / width);
            canvas.drawText(reading, x, y - (text.ascent() + text.descent()) / 2f, text);
        }

        @Override public void setAlpha(int alpha) {
            fill.setAlpha(alpha);
            text.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter filter) {
            fill.setColorFilter(filter);
            text.setColorFilter(filter);
        }

        @SuppressWarnings("deprecation")
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private LinearLayout.LayoutParams sliderPlacement() {
        return new LinearLayout.LayoutParams(-1, dp(HomeVisual.TOUCH_TARGET));
    }

    private void styleSlider(SeekBar slider) {
        slider.setProgressTintList(ColorStateList.valueOf(primary));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(border));
        var thumb = shape(primary, 12, surface);
        thumb.setSize(dp(21), dp(21));
        slider.setThumb(thumb);
        slider.setThumbTintList(null);
        slider.setThumbOffset(dp(10));
        slider.setPaddingRelative(dp(HomeVisual.SECTION_GAP), 0, dp(HomeVisual.SECTION_GAP), 0);
        slider.setTickMark(null);
    }

    private LinearLayout segmented() {
        var row = row();
        int inset = dp(SEGMENT_INSET);
        row.setPadding(inset, inset, inset, inset);
        row.setBackground(shape(tonal, HomeVisual.PILL_RADIUS, border));
        return row;
    }

    private Button segmentButton(CharSequence label, int height) {
        var button = button(label, false);
        int visualHeight = dp(height) - 2 * dp(SEGMENT_INSET);
        if (height <= HomeVisual.COMPACT_PILL_HEIGHT) {
            button.setMinHeight(visualHeight);
            button.setPaddingRelative(dp(7), dp(2), dp(7), dp(2));
        } else button.setMinHeight(Math.max(dp(HomeVisual.TOUCH_TARGET), visualHeight));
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
        add(section, sectionGap());
        return section;
    }

    private int sectionGap() {
        return fullPage ? HomeVisual.CONTROL_GAP : HomeVisual.SECTION_GAP;
    }

    private void decorateSection(LinearLayout section) {
        if (!fullPage) section.setPadding(dp(6), dp(5), dp(6), dp(5));
    }

    private LinearLayout column() {
        var column = new LinearLayout(themed);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private TextView stat(LinearLayout row) {
        var view = text(12, false);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPaddingRelative(dp(7), dp(6), dp(7), dp(6));
        view.setCompoundDrawablePadding(dp(3));
        // Touch shows the full reading; the row itself stays quiet.
        view.setOnClickListener(View::performLongClick);
        row.addView(view, new LinearLayout.LayoutParams(-2, -2));
        return view;
    }

    private static final int[] LEVEL_COLORS = {0xff3c9a5f, 0xffe0a021, 0xffc9473b};

    private void updateStat(TextView view, int title, int icon, String value, int level, boolean showValue) {
        view.setVisibility("—".equals(value) || value.isEmpty() ? View.GONE : View.VISIBLE);
        Object key = icon * 4 + level + 1;
        if (!key.equals(view.getTag())) {
            view.setTag(key);
            var glyph = drawable(icon, 16);
            glyph.setTint(muted);
            android.graphics.drawable.Drawable dot = null;
            if (level >= 0 && !showValue) {
                var shape = new android.graphics.drawable.GradientDrawable();
                shape.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                shape.setColor(LEVEL_COLORS[level]);
                shape.setBounds(0, 0, dp(7), dp(7));
                dot = shape;
            }
            view.setCompoundDrawablesRelative(glyph, null, dot, null);
            view.setTextColor(level >= 0 ? LEVEL_COLORS[level] : muted);
        }
        NordicPanel.updateText(view, showValue ? value : "");
        var description = activity.getString(R.string.robot_status_inline, activity.getString(title), value);
        if (!android.text.TextUtils.equals(view.getContentDescription(), description)) {
            view.setContentDescription(description);
            view.setTooltipText(description);
        }
    }

    private android.graphics.drawable.Drawable drawable(int resource, int size) {
        var glyph = AppCompatResources.getDrawable(themed, resource).mutate();
        glyph.setBounds(0, 0, dp(size), dp(size));
        return glyph;
    }

    private Button button(CharSequence label, boolean primary) {
        var button = new Button(themed);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(HomeVisual.TOUCH_TARGET));
        button.setMinimumHeight(0);
        button.setPadding(dp(7), dp(5), dp(7), dp(5));
        button.setStateListAnimator(null);
        button.setBackground(buttonBackground(primary, false));
        button.setTextColor(visual.controlText(primary));
        return button;
    }

    private RippleDrawable buttonBackground(boolean primary, boolean outlined) {
        return buttonBackground(primary, outlined, HomeVisual.PILL_RADIUS);
    }

    private RippleDrawable buttonBackground(boolean primary, boolean outlined, int radius) {
        return visual.controlBackground(primary, outlined, radius);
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
        return visual.shape(fill, radius, stroke);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
