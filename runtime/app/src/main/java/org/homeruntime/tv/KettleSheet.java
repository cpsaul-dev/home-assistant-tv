package org.homeruntime.tv;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.util.TypedValue;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.TextView;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.TextViewCompat;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import org.homeruntime.tv.Kettle.HeatingPreset;
import org.json.JSONObject;

final class KettleSheet {
    private static final int NAVY = 0xff0f1b35;
    private static final int CREAM = 0xfff7f1e4;
    private static final int CARD = 0xfffff9ed;
    private static final int BORDER = 0xffddd5c5;
    private static final int MUTED = 0xff666055;
    private static final int GREEN = 0xff267346;
    private static final int GREEN_SURFACE = 0xffe1f1e0;
    private static final int PILL_RADIUS = 9999;
    private static final int SHEET_SIDE_PADDING = 18;
    private static final ColorStateList MODE_COLORS = new ColorStateList(new int[][]{
            {android.R.attr.state_selected}, {-android.R.attr.state_enabled}, {}
    }, new int[]{Color.WHITE, MUTED, NAVY});

    private record HeatingMode(String option, int label, int icon) {}

    private final HomeActivity activity;
    private final Dialog dialog;
    private final BiConsumer<Kettle.Control, Object> change;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView connection;
    private final TextView temperature;
    private final TextView status;
    private final Map<HeatingMode, Button> modes = new LinkedHashMap<>();
    private final Map<HeatingPreset, PresetTile> presets = new EnumMap<>(HeatingPreset.class);
    private final Slider heatingTemperature;
    private final Slider duration;
    private int statusMessage;
    private int connectionLabel;

    KettleSheet(HomeActivity activity, Dialog dialog, BiConsumer<Kettle.Control, Object> change) {
        this.activity = activity;
        this.dialog = dialog;
        this.change = change;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = column();
        sheet.setBackground(shape(CREAM, 22, Color.TRANSPARENT));
        sheet.setClipToOutline(true);
        var scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(14));
        sheet.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = column();
        body.setPadding(dp(SHEET_SIDE_PADDING), dp(14), dp(SHEET_SIDE_PADDING), dp(4));
        scroll.addView(body);

        TextView title = text(R.string.kettle_sheet_title, 29, false);
        title.setTypeface(Typeface.SERIF);
        ViewCompat.setAccessibilityHeading(title, true);
        centered(body, title, 0);
        connection = text(0, 13, false);
        connection.setPaddingRelative(dp(12), dp(5), dp(12), dp(5));
        connection.setMinHeight(dp(36));
        connection.setGravity(Gravity.CENTER);
        connection.setCompoundDrawablePadding(dp(6));
        connection.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        centered(body, connection, 9);
        centered(body, text(R.string.kettle_sheet_current_temperature, 14, false), 9);
        temperature = text(0, 48, false);
        temperature.setTypeface(Typeface.SERIF);
        centered(body, temperature, 1);

        TextView modeTitle = text(R.string.kettle_sheet_heating_mode, 16, true);
        var heatIcon = AppCompatResources.getDrawable(activity, R.drawable.ic_kettle_heat).mutate();
        heatIcon.setBounds(0, 0, dp(18), dp(18));
        heatIcon.setTint(NAVY);
        modeTitle.setCompoundDrawablesRelative(heatIcon, null, null, null);
        modeTitle.setCompoundDrawablePadding(dp(7));
        ViewCompat.setAccessibilityHeading(modeTitle, true);
        add(body, modeTitle, 12);
        addHeatingModes(body);

        LinearLayout heating = card(body, R.string.kettle_sheet_heating_temperature);
        addPresets(heating);
        heatingTemperature = new Slider(heating, Kettle.Control.KEEP_WARM_TEMPERATURE,
                R.string.kettle_sheet_maintenance_temperature);
        add(heating, heatingTemperature.readout, 4);

        LinearLayout keepWarm = card(body, R.string.kettle_short_temperature);
        duration = new Slider(keepWarm, Kettle.Control.KEEP_WARM_TIME_LIMIT, R.string.kettle_sheet_duration);

        status = text(0, 13, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        status.setPadding(0, dp(3), 0, dp(3));
        add(body, status, 6);

        Button back = NordicPanel.backButton(activity, false, view -> dialog.dismiss());
        var footer = new LinearLayout.LayoutParams(-1, -2);
        footer.setMargins(dp(SHEET_SIDE_PADDING), 0, dp(SHEET_SIDE_PADDING), dp(6));
        sheet.addView(back, footer);
        dialog.setContentView(sheet);
    }

    void show() {
        var window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setDimAmount(0.24f);
            window.setLayout(sheetWidth(), sheetHeight());
        }
        dialog.show();
    }

    void render(Kettle kettle, boolean responding, boolean hasRead, Map<Kettle.Control, Object> desired) {
        var entities = kettle.entities();
        var reading = entities.get(Kettle.Control.CURRENT_TEMPERATURE);
        boolean online = responding && reading != null && Kettle.available(reading);
        renderConnection(online ? R.string.kettle_sheet_connected
                : hasRead ? R.string.kettle_sheet_disconnected : R.string.kettle_sheet_checking);
        NordicPanel.updateText(temperature, reading != null && Kettle.available(reading)
                ? KettlePanel.display(activity, reading) : "—");
        var mode = entities.get(Kettle.Control.KEEP_WARM_TYPE);
        String activeMode = desired.get(Kettle.Control.KEEP_WARM_TYPE) instanceof String draft
                ? draft : mode == null ? "" : mode.optString("state");
        modes.forEach((choice, button) -> renderOption(button, mode, choice.option(), online,
                choice.option().equals(activeMode)));
        var warm = entities.get(Kettle.Control.KEEP_WARM_TEMPERATURE);
        heatingTemperature.render(warm, online, desired.get(Kettle.Control.KEEP_WARM_TEMPERATURE));
        duration.render(entities.get(Kettle.Control.KEEP_WARM_TIME_LIMIT), online,
                desired.get(Kettle.Control.KEEP_WARM_TIME_LIMIT));
    }

    private void highlightPreset(JSONObject warm, boolean online, double selection) {
        presets.forEach((preset, tile) -> {
            boolean available = preset.supported(warm) && Kettle.available(warm);
            tile.render(online && available, available && Math.abs(selection - preset.degrees) < 1e-8);
        });
    }

    void message(int message) {
        statusMessage = message;
        status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message != 0) NordicPanel.updateText(status, activity.getText(message));
    }

    void clearReadError() {
        if (statusMessage == R.string.kettle_read_error) message(0);
    }

    void cancelEdits() {
        heatingTemperature.cancelEdit();
        duration.cancelEdit();
    }

    private void renderConnection(int label) {
        if (connectionLabel == label) return;
        connectionLabel = label;
        boolean online = label == R.string.kettle_sheet_connected;
        int color = online ? GREEN : MUTED;
        connection.setText(label);
        connection.setTextColor(color);
        connection.setBackground(shape(online ? GREEN_SURFACE : CARD, 20, online ? 0xffb3d2b5 : BORDER));
        var dot = shape(color, 4, Color.TRANSPARENT);
        dot.setBounds(0, 0, dp(7), dp(7));
        connection.setCompoundDrawablesRelative(dot, null, null, null);
    }

    private void addHeatingModes(LinearLayout body) {
        var cool = new HeatingMode("cool_down", R.string.kettle_sheet_boil_and_cool, R.drawable.ic_kettle_boil_and_cool);
        var warm = new HeatingMode("warm_up", R.string.kettle_sheet_heat_to_temperature, R.drawable.ic_sensor_temperature);
        Button coolButton = modeButton(cool);
        Button warmButton = modeButton(warm);
        var segments = new LinearLayout(activity);
        segments.setBaselineAligned(false);
        segments.setPadding(dp(2), dp(2), dp(2), dp(2));
        segments.setBackground(shape(CARD, PILL_RADIUS, BORDER));
        segments.addView(coolButton, new LinearLayout.LayoutParams(0, -1, 1));
        segments.addView(warmButton, new LinearLayout.LayoutParams(0, -1, 1));
        add(body, segments, 6);
    }

    private Button modeButton(HeatingMode choice) {
        Button button = heatingModeControl();
        var screen = activity.getResources().getConfiguration();
        boolean largeText = screen.fontScale > 1.3f;
        boolean inline = !largeText && screen.screenWidthDp >= 420;
        button.setPaddingRelative(dp(12), dp(4), dp(12), dp(4));
        button.setMaxLines(largeText ? 2 : 1);
        button.setText(choice.label());
        if (!largeText) button.setAutoSizeTextTypeUniformWithConfiguration(10, 12, 1, TypedValue.COMPLEX_UNIT_SP);
        var icon = AppCompatResources.getDrawable(activity, choice.icon()).mutate();
        icon.setBounds(0, 0, dp(18), dp(18));
        button.setCompoundDrawablesRelative(inline ? icon : null, inline ? null : icon, null, null);
        TextViewCompat.setCompoundDrawableTintList(button, MODE_COLORS);
        button.setCompoundDrawablePadding(dp(4));
        button.setOnClickListener(view -> {
            if (!button.isSelected()) change.accept(Kettle.Control.KEEP_WARM_TYPE, choice.option());
        });
        modes.put(choice, button);
        return button;
    }

    private void addPresets(LinearLayout card) {
        var screen = activity.getResources().getConfiguration();
        int columns = presetColumns(screen);
        HeatingPreset[] available = HeatingPreset.values();
        for (int start = 0; start < available.length; start += columns) {
            int count = Math.min(columns, available.length - start);
            float gutter = (columns - count) / 2f;
            var row = new LinearLayout(activity);
            row.setBaselineAligned(false);
            add(card, row, start == 0 ? 2 : 4);
            if (gutter > 0) row.addView(new Space(activity), new LinearLayout.LayoutParams(0, -1, gutter));
            for (int position = start; position < start + count; position++) {
                HeatingPreset preset = available[position];
                var tile = new PresetTile(preset);
                presets.put(preset, tile);
                row.addView(tile, new LinearLayout.LayoutParams(0, -1, 1));
            }
            if (gutter > 0) row.addView(new Space(activity), new LinearLayout.LayoutParams(0, -1, gutter));
        }
    }

    private static int presetColumns(android.content.res.Configuration screen) {
        if (screen.fontScale >= 1.6f) return 2;
        return screen.screenWidthDp < 350 || screen.fontScale > 1.2f ? 3 : HeatingPreset.values().length;
    }

    private final class PresetTile extends LinearLayout {
        private final ImageView icon;
        private final TextView degrees;
        private final TextView name;
        private final View underline;

        PresetTile(HeatingPreset preset) {
            super(activity);
            setOrientation(VERTICAL);
            setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            setPadding(dp(2), dp(4), dp(2), dp(5));
            setMinimumHeight(dp(48));
            setFocusable(true);
            var background = new StateListDrawable();
            background.addState(new int[]{android.R.attr.state_focused}, shape(CARD, 10, NAVY));
            background.addState(new int[0], shape(Color.TRANSPARENT, 10, Color.TRANSPARENT));
            setBackground(new RippleDrawable(ColorStateList.valueOf(0x33557098), background,
                    shape(Color.WHITE, 10, Color.TRANSPARENT)));

            icon = new ImageView(activity);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setPadding(dp(6), dp(6), dp(6), dp(6));
            icon.setImageResource(preset.icon);
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            var iconBackground = new StateListDrawable();
            iconBackground.addState(new int[]{android.R.attr.state_selected}, shape(NAVY, PILL_RADIUS, Color.TRANSPARENT));
            iconBackground.addState(new int[0], shape(Color.TRANSPARENT, PILL_RADIUS, Color.TRANSPARENT));
            icon.setBackground(iconBackground);
            addView(icon, new LayoutParams(dp(36), dp(36)));

            underline = new View(activity);
            underline.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(underline, new LayoutParams(dp(20), dp(2)));
            degrees = text(0, 12, true);
            String temperature = KettlePanel.number(preset.degrees, "°C");
            degrees.setText(temperature.replace(' ', '\u00a0'));
            degrees.setGravity(Gravity.CENTER_HORIZONTAL);
            degrees.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            centered(this, degrees, 3);

            name = text(preset.label, 11, false);
            name.setGravity(Gravity.CENTER_HORIZONTAL);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            add(this, name, 1);
            setContentDescription(activity.getString(R.string.kettle_preset_with_use,
                    temperature, activity.getString(preset.label)));
            setOnClickListener(view -> {
                if (!isSelected()) {
                    heatingTemperature.cancelEdit();
                    change.accept(Kettle.Control.KEEP_WARM_TEMPERATURE, (double) preset.degrees);
                }
            });
        }

        @Override public CharSequence getAccessibilityClassName() {
            return Button.class.getName();
        }

        void render(boolean enabled, boolean selected) {
            setEnabled(enabled);
            setSelected(selected);
            icon.setSelected(selected);
            underline.setBackgroundColor(selected ? NAVY : Color.TRANSPARENT);
            icon.setColorFilter(selected ? Color.WHITE : enabled ? NAVY : MUTED);
            degrees.setTextColor(enabled || selected ? NAVY : MUTED);
            name.setTextColor(enabled || selected ? NAVY : MUTED);
        }
    }

    private void renderOption(Button button, JSONObject entity, String option, boolean responding, boolean selected) {
        button.setSelected(selected);
        button.setEnabled(responding && entity != null && !"unavailable".equals(entity.optString("state"))
                && Kettle.validOption(entity, option));
    }

    private final class Slider implements SeekBar.OnSeekBarChangeListener {
        private final Kettle.Control control;
        private final LinearLayout readout;
        private final TextView value;
        private final SeekBar bar;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Runnable commit = this::commitDraft;
        private double[] stops = {};
        private boolean[] selectable = {};
        private String unit = "";
        private double confirmed = Double.NaN;
        private JSONObject entity;
        private boolean online;
        private boolean tracking;
        private boolean dirty;
        private boolean cancelled;
        private boolean showThumb;

        @android.annotation.SuppressLint("AppCompatCustomView")
        Slider(LinearLayout card, Kettle.Control control, int label) {
            this.control = control;
            readout = new LinearLayout(activity);
            readout.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = text(label, 14, false);
            title.setPaddingRelative(0, 0, dp(8), 0);
            readout.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            value = text(0, 14, true);
            readout.addView(value, new LinearLayout.LayoutParams(-2, -2));
            if (control == Kettle.Control.KEEP_WARM_TIME_LIMIT) add(card, readout, 8);

            bar = new SeekBar(activity) {
                @Override protected synchronized void onDraw(Canvas canvas) {
                    var thumb = getThumb().getBounds();
                    float left = getPaddingLeft();
                    float right = getWidth() - getPaddingRight();
                    float centerY = thumb.exactCenterY() + getPaddingTop();
                    float halfHeight = dp(4) / 2f;
                    trackPaint.setColor(BORDER);
                    canvas.drawRoundRect(left, centerY - halfHeight, right, centerY + halfHeight,
                            halfHeight, halfHeight, trackPaint);
                    if (showThumb) {
                        float centerX = thumb.exactCenterX() + left - getThumbOffset();
                        float origin = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? right : left;
                        trackPaint.setColor(NAVY);
                        canvas.drawRoundRect(Math.min(origin, centerX), centerY - halfHeight,
                                Math.max(origin, centerX), centerY + halfHeight, halfHeight, halfHeight, trackPaint);
                    }
                    super.onDraw(canvas);
                }

                @Override public boolean dispatchTouchEvent(MotionEvent event) {
                    if (event.getActionMasked() != MotionEvent.ACTION_CANCEL) return super.dispatchTouchEvent(event);
                    cancelled = true;
                    boolean handled = super.dispatchTouchEvent(event);
                    cancelled = false;
                    cancelEdit();
                    showConfirmed();
                    return handled;
                }
            };
            bar.setContentDescription(activity.getString(label));
            int columns = presetColumns(activity.getResources().getConfiguration());
            boolean alignPresets = control == Kettle.Control.KEEP_WARM_TEMPERATURE
                    && columns == HeatingPreset.values().length;
            int inset = alignPresets ? 0 : dp(10);
            bar.setPaddingRelative(inset, 0, inset, 0);
            bar.setTickMark(null);
            bar.setProgressDrawable(null);
            var thumb = shape(NAVY, 12, Color.WHITE);
            thumb.setSize(dp(18), dp(18));
            bar.setThumb(thumb);
            bar.setThumbTintList(null);
            bar.setThumbOffset(dp(9));
            bar.setOnSeekBarChangeListener(this);
            if (alignPresets) {
                var trackRow = new LinearLayout(activity);
                trackRow.setClipChildren(false);
                trackRow.addView(new Space(activity), new LinearLayout.LayoutParams(0, 1, 1));
                trackRow.addView(bar, new LinearLayout.LayoutParams(0, dp(44), (columns - 1) * 2));
                trackRow.addView(new Space(activity), new LinearLayout.LayoutParams(0, 1, 1));
                card.addView(trackRow, new LinearLayout.LayoutParams(-1, dp(44)));
            } else {
                card.addView(bar, new LinearLayout.LayoutParams(-1, dp(44)));
            }
            if (control == Kettle.Control.KEEP_WARM_TIME_LIMIT) {
                TextView continuous = text(R.string.kettle_sheet_continuous, 12, false);
                continuous.setGravity(Gravity.END);
                continuous.setTextColor(MUTED);
                continuous.setEnabled(false);
                continuous.setContentDescription(activity.getString(R.string.kettle_sheet_continuous_unavailable));
                add(card, continuous, 0);
            }
        }

        void render(JSONObject entity, boolean responding, Object desired) {
            this.entity = entity;
            online = responding;
            if (tracking || dirty) {
                if (!responding || entity == null || !Kettle.available(entity)) bar.setEnabled(false);
                return;
            }
            JSONObject attributes = entity == null ? new JSONObject() : Kettle.attributes(entity);
            unit = attributes.optString("unit_of_measurement");
            confirmed = desired instanceof Double number ? number
                    : entity != null && Kettle.available(entity) ? entity.optDouble("state") : Double.NaN;
            var allowed = Kettle.numberSettings(control, entity);
            if (control == Kettle.Control.KEEP_WARM_TEMPERATURE && "°C".equals(unit)) {
                var ordered = HeatingPreset.values();
                stops = new double[ordered.length];
                selectable = new boolean[ordered.length];
                for (int i = 0; i < ordered.length; i++) {
                    stops[i] = ordered[i].degrees;
                    selectable[i] = ordered[i].supported(entity);
                }
            } else {
                stops = allowed;
                selectable = new boolean[stops.length];
                java.util.Arrays.fill(selectable, true);
            }
            bar.setMax(Math.max(0, stops.length - 1));
            bar.setKeyProgressIncrement(1);
            bar.setEnabled(responding && Double.isFinite(confirmed) && allowed.length > 1);
            showConfirmed();
        }

        private int nearestAllowed(double reading) {
            int nearest = -1;
            for (int i = 0; i < stops.length; i++) {
                if (selectable[i] && (nearest == -1 || Math.abs(stops[i] - reading) < Math.abs(stops[nearest] - reading))) {
                    nearest = i;
                }
            }
            return nearest;
        }

        private void showConfirmed() {
            int nearest = nearestAllowed(confirmed);
            bar.setProgress(Math.max(nearest, 0));
            showValue(confirmed, nearest >= 0 && Math.abs(stops[nearest] - confirmed) < 1e-8);
        }

        private void showValue(double reading, boolean onScale) {
            if (control == Kettle.Control.KEEP_WARM_TEMPERATURE) highlightPreset(entity, online, reading);
            String label = Double.isFinite(reading) ? KettlePanel.number(reading, unit)
                    : activity.getString(R.string.home_tile_unavailable);
            NordicPanel.updateText(value, label);
            ViewCompat.setStateDescription(bar, label);
            showThumb = onScale;
            bar.getThumb().setAlpha(onScale ? 255 : 0);
            bar.invalidate();
        }

        @Override public void onStartTrackingTouch(SeekBar bar) {
            tracking = true;
            handler.removeCallbacks(commit);
        }

        @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            if (!fromUser || !bar.isEnabled() || progress >= stops.length) return;
            int nearest = selectable[progress] ? progress : nearestAllowed(stops[progress]);
            if (nearest < 0) return;
            if (nearest != progress) bar.setProgress(nearest);
            dirty = true;
            showValue(stops[nearest], true);
            handler.removeCallbacks(commit);
            if (!tracking) handler.postDelayed(commit, 160);
        }

        @Override public void onStopTrackingTouch(SeekBar bar) {
            tracking = false;
            if (!cancelled) {
                dirty |= bar.isEnabled() && bar.getThumb().getAlpha() == 0;
                commitDraft();
            }
        }

        private void commitDraft() {
            if (!dirty || tracking || !bar.isEnabled()) return;
            dirty = false;
            double desired = stops[bar.getProgress()];
            if (!Double.isFinite(confirmed) || Math.abs(confirmed - desired) > 1e-8) change.accept(control, desired);
            else showConfirmed();
        }

        private void cancelEdit() {
            tracking = false;
            dirty = false;
            handler.removeCallbacks(commit);
        }
    }

    private Button heatingModeControl() {
        Button button = new Button(activity);
        button.setTextSize(13);
        button.setTextColor(MODE_COLORS);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(44));
        button.setMinimumHeight(0);
        button.setStateListAnimator(null);
        button.setGravity(Gravity.CENTER);
        var background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_selected, android.R.attr.state_focused},
                shape(NAVY, PILL_RADIUS, 0xff94aac8));
        background.addState(new int[]{android.R.attr.state_selected}, shape(NAVY, PILL_RADIUS, Color.TRANSPARENT));
        background.addState(new int[]{android.R.attr.state_focused}, shape(CARD, PILL_RADIUS, NAVY));
        background.addState(new int[0], shape(Color.TRANSPARENT, PILL_RADIUS, Color.TRANSPARENT));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33557098), background,
                shape(Color.WHITE, PILL_RADIUS, Color.TRANSPARENT)));
        return button;
    }

    private LinearLayout column() {
        var layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout card(LinearLayout parent, int label) {
        var card = column();
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(shape(CARD, 14, BORDER));
        add(parent, card, 12);
        var heading = text(label, 17, true);
        ViewCompat.setAccessibilityHeading(heading, true);
        add(card, heading, 0);
        return card;
    }

    private TextView text(int label, int size, boolean bold) {
        var view = new TextView(activity);
        if (label != 0) view.setText(label);
        view.setTextSize(size);
        view.setTextColor(NAVY);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private void centered(LinearLayout parent, View view, int gap) {
        var placement = new LinearLayout.LayoutParams(-2, -2);
        placement.gravity = Gravity.CENTER_HORIZONTAL;
        placement.topMargin = dp(gap);
        parent.addView(view, placement);
    }

    private void add(LinearLayout parent, View view, int gap) {
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = dp(gap);
        parent.addView(view, placement);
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

    private int sheetHeight() {
        int height = dp(activity.getResources().getConfiguration().screenHeightDp);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var insets = ViewCompat.getRootWindowInsets(activity.getWindow().getDecorView());
            if (insets != null) {
                var safe = insets.getInsetsIgnoringVisibility(
                        WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                height = activity.getWindowManager().getCurrentWindowMetrics().getBounds().height()
                        - safe.top - safe.bottom;
            }
        }
        return Math.min(dp(720), height - dp(24));
    }

    private int sheetWidth() {
        return dp(Math.min(440, activity.getResources().getConfiguration().screenWidthDp - 28));
    }
}
