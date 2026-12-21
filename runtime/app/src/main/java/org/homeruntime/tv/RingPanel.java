package org.homeruntime.tv;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.view.ViewCompat;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.function.Consumer;

final class RingPanel {
    private static final String RING_APP = "com.ringapp";
    private final HomeActivity activity;
    private final HomeVisual visual;
    private final NordicPanel panel;
    private final HomeAssistant.Device device;
    private final RingDevice ring;
    private final DateTimeFormatter eventTime;
    private final boolean fullPage;

    RingPanel(HomeActivity activity, HomeAssistant.Device device) {
        this.activity = activity;
        this.device = device;
        ring = device.ring();
        visual = HomeVisual.cream(activity);
        fullPage = !ring.camera().isBlank() && !activity.isTvClient() && !activity.isQuickHome();
        panel = new NordicPanel(activity, R.string.home_ring, !fullPage);
        panel.heading.setText(device.label());
        panel.heading.setTypeface(HomeVisual.DISPLAY);
        panel.heading.setTextSize(HomeVisual.TITLE_SP);
        var locale = activity.getResources().getConfiguration().getLocales().get(0);
        eventTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                .withLocale(locale).withZone(java.time.ZoneId.systemDefault());
    }

    void show(Consumer<HomeAssistant.Camera> openCamera, Runnable configureCard) {
        var dialog = new CardReturn(activity, activity, device.id(), fullPage);
        panel.showDeviceBattery(ring.battery());
        if (ring.camera().isEmpty()) {
            showAudioAccess(dialog);
        } else {
            var live = primaryAction(R.string.home_ring_live, view -> openCamera.accept(
                    new HomeAssistant.Camera(ring.camera(), device.label(), ring.cameraAvailable())));
            live.setEnabled(ring.cameraAvailable());
            if (!ring.cameraAvailable()) status(R.string.home_ring_live_unavailable);
        }

        String doorbell = formattedEvent(ring.doorbellAt());
        String motion = formattedEvent(ring.motionAt());
        if (!doorbell.isEmpty() || !motion.isEmpty()) {
            var details = column();
            details.setBackground(visual.shape(visual.tonal, HomeVisual.TILE_RADIUS, Color.TRANSPARENT));
            details.setPadding(dp(HomeVisual.PAGE_INSET), dp(4), dp(HomeVisual.PAGE_INSET), dp(4));
            if (!doorbell.isEmpty()) metric(details, R.string.home_ring_doorbell, doorbell);
            if (!motion.isEmpty()) metric(details, R.string.home_ring_motion, motion);
            var heading = label(activity.getText(R.string.home_ring_activity), true);
            ViewCompat.setAccessibilityHeading(heading, true);
            add(panel.content, heading, HomeVisual.SECTION_GAP);
            add(panel.content, details, HomeVisual.CONTROL_GAP);
        }

        if (activity.isPhoneClient() && ring.camera().isEmpty()) {
            // Same switch as in the intercom settings: clearer voice in Hogar's own calls.
            var prefs = RingWatch.settings(activity);
            var voice = panel.action(prefs.getBoolean(RingCallActivity.VOICE, true)
                    ? R.string.ring_voice_on : R.string.ring_voice_off, null);
            voice.setOnClickListener(view -> {
                boolean enabled = !prefs.getBoolean(RingCallActivity.VOICE, true);
                prefs.edit().putBoolean(RingCallActivity.VOICE, enabled).apply();
                voice.setText(enabled ? R.string.ring_voice_on : R.string.ring_voice_off);
            });
        }

        if (configureCard != null) {
            panel.action(R.string.card_quick_action, view -> {
                dialog.dismiss();
                configureCard.run();
            });
        }
        if (fullPage) {
            showPage(dialog);
        } else {
            if (!activity.isPhoneClient()) panel.compactAction(panel.content, R.string.setup_guide_back, view -> dialog.dismiss());
            panel.showCompactDialog(dialog);
        }
    }

    private void showAudioAccess(Dialog dialog) {
        if (activity.isPhoneClient()) {
            // Hogar's own call screen: the way to listen when a tap on the tile opens the door.
            var listen = primaryAction(R.string.ring_answer, view -> {
                dialog.dismiss();
                activity.openIntercomCall(device);
            });
            var icon = androidx.appcompat.content.res.AppCompatResources.getDrawable(activity, R.drawable.ic_ring_listen).mutate();
            icon.setTintList(listen.getTextColors());
            listen.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
            listen.setCompoundDrawablePadding(dp(HomeVisual.CONTROL_GAP));
        }
        var launch = activity.getPackageManager().getLaunchIntentForPackage(RING_APP);
        if (launch != null) {
            panel.action(R.string.home_ring_open_app, button -> {
                try {
                    activity.startActivity(launch);
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    button.setEnabled(false);
                }
            });
        }
        if (!activity.isPhoneClient()) status(R.string.home_ring_audio_in_app);
    }

    private android.widget.Button primaryAction(int label, View.OnClickListener action) {
        var button = panel.action(label, action);
        button.setTextColor(visual.controlText(true));
        button.setBackground(visual.controlBackground(true, false, HomeVisual.TILE_RADIUS));
        button.setMinHeight(dp(HomeVisual.TOUCH_TARGET));
        return button;
    }

    private void status(int message) {
        var line = label(activity.getText(message), false);
        line.setTextColor(visual.muted);
        add(panel.content, line, HomeVisual.CONTROL_GAP);
    }

    private void showPage(Dialog dialog) {
        int inset = dp(HomeVisual.PAGE_INSET);
        panel.content.setPadding(inset, dp(HomeVisual.SECTION_GAP), inset, inset);
        var scroll = new ScrollView(activity);
        var frame = new FrameLayout(activity);
        int outer = dp(Math.max(0, (activity.getResources().getConfiguration().screenWidthDp - 560) / 2));
        frame.setPadding(outer, 0, outer, 0);
        frame.addView(panel.content, new FrameLayout.LayoutParams(-1, -2));
        scroll.addView(frame);
        var page = column();
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (!activity.isPhoneClient()) {
            MobileDevicePage.addFooter(page, NordicPanel.backButton(activity, visual, view -> dialog.dismiss()), visual);
        }
        dialog.setContentView(page);
        MobileDevicePage.show(dialog, page, visual);
    }

    private void metric(LinearLayout details, int name, String value) {
        if (details.getChildCount() != 0) {
            var divider = new View(activity);
            divider.setBackgroundColor(visual.border);
            details.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        }
        var row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(HomeVisual.CONTROL_GAP), 0, dp(HomeVisual.CONTROL_GAP));
        var title = label(activity.getText(name), false);
        var placement = new LinearLayout.LayoutParams(0, -2, 1);
        placement.setMarginEnd(dp(HomeVisual.CONTROL_GAP));
        row.addView(title, placement);
        var reading = label(value, true);
        reading.setGravity(Gravity.END);
        row.addView(reading, new LinearLayout.LayoutParams(0, -2, 1));
        details.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private String formattedEvent(String timestamp) {
        if (timestamp.isEmpty()) return "";
        try {
            return eventTime.format(Instant.parse(timestamp));
        } catch (DateTimeParseException invalid) {
            return "";
        }
    }

    private TextView label(CharSequence text, boolean emphasized) {
        var view = new TextView(activity);
        view.setText(text);
        view.setTextSize(HomeVisual.LABEL_SP);
        view.setTextColor(visual.ink);
        if (emphasized) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private LinearLayout column() {
        var column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private void add(LinearLayout parent, View child, int gap) {
        var position = new LinearLayout.LayoutParams(-1, -2);
        position.topMargin = dp(gap);
        parent.addView(child, position);
    }

    private int dp(int value) {
        return HomeVisual.dp(activity, value);
    }
}
