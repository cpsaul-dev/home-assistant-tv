package org.homeruntime.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;

/** Settings screen that lists Home Assistant updates and restarts Home Assistant. Admins only. */
final class UpdatesPanel {
    static final int ACCENT = 0xffe0802a;
    private static final String CASA_SERVER = "org.casa.runtimecore";
    private static final String RELEASES =
            "https://api.github.com/repos/cpsaul-dev/home-assistant-tv/releases?per_page=30";
    private static final long POLL_MS = 3000;
    private static final long RESTART_POLL_MS = 5000;
    private static final long RESTART_LIMIT_MS = 5 * 60_000;

    private final Activity activity;
    private final Supplier<HomeAssistant> assistant;
    private final java.util.function.Consumer<Updates.Summary> loaded;
    private final ExecutorService worker;
    private NordicPanel panel;
    private Runnable back;
    private long restartStarted;
    /** Installs started from Hogar, by entity, with when they started. */
    private static final java.util.Map<String, Long> STARTED = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long STARTED_WINDOW_MS = 30 * 60_000;

    private static java.util.Set<String> startedHere() {
        long now = android.os.SystemClock.elapsedRealtime();
        STARTED.values().removeIf(at -> now - at > STARTED_WINDOW_MS);
        return java.util.Set.copyOf(STARTED.keySet());
    }

    UpdatesPanel(Activity activity, ExecutorService worker, Supplier<HomeAssistant> assistant,
                 java.util.function.Consumer<Updates.Summary> loaded) {
        this.activity = activity;
        this.worker = worker;
        this.assistant = assistant;
        this.loaded = loaded;
    }

    /** Reads everything the screen and the badge need. Blocking; call off the main thread. */
    static Updates.Summary load(Context context, HomeAssistant home) throws IOException, org.json.JSONException {
        if (home == null || !home.isAdministrator()) return Updates.Summary.NONE;
        var items = Updates.items(home.updateStates(), startedHere());
        String version = "";
        try { version = home.coreVersion(); } catch (IOException ignored) { }
        boolean restart = false;
        try { restart = Updates.restartNeeded(home.repairIssues()); } catch (IOException ignored) { }
        return new Updates.Summary(true, version, items, restart, casaRelease(context));
    }

    /** A newer Casa Server, checked only where Casa Server is installed on this device. */
    private static Updates.CasaRelease casaRelease(Context context) {
        String installed;
        try {
            installed = context.getPackageManager().getPackageInfo(CASA_SERVER, 0).versionName;
        } catch (Exception notHere) {
            return null;
        }
        try {
            var connection = (HttpURLConnection) new URL(RELEASES).openConnection();
            try {
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(8000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "Hogar");
                if (connection.getResponseCode() != 200) return null;
                try (var stream = connection.getInputStream()) {
                    var output = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    for (int n; (n = stream.read(buffer)) != -1;) {
                        if (output.size() + n > 2 * 1024 * 1024) return null;
                        output.write(buffer, 0, n);
                    }
                    return Updates.newerCasa(new JSONArray(output.toString(StandardCharsets.UTF_8.name())), installed);
                }
            } finally {
                connection.disconnect();
            }
        } catch (Exception offline) {
            return null;
        }
    }

    void show(Runnable back) {
        this.back = back;
        panel = new NordicPanel(activity, R.string.updates_title, true).settingsLayout();
        var status = panel.status();
        status.setText(R.string.updates_checking);
        panel.action(R.string.setup_guide_back, view -> close()).requestFocus();
        panel.show();
        refresh();
    }

    private void close() {
        panel = null;
        back.run();
    }

    private boolean showing(NordicPanel current) {
        return panel == current && !activity.isDestroyed() && current.content.isAttachedToWindow();
    }

    private void refresh() {
        var current = panel;
        worker.execute(() -> {
            Updates.Summary summary;
            try {
                summary = load(activity, assistant.get());
            } catch (Exception failure) {
                summary = null;
            }
            var result = summary;
            activity.runOnUiThread(() -> {
                if (result != null) loaded.accept(result);
                if (showing(current)) render(result);
            });
        });
    }

    private void render(Updates.Summary summary) {
        panel = new NordicPanel(activity, R.string.updates_title, true).settingsLayout();
        var current = panel;
        if (summary == null) {
            panel.status().setText(R.string.updates_failed);
            panel.action(R.string.updates_retry, view -> refresh()).requestFocus();
            panel.action(R.string.setup_guide_back, view -> close());
            panel.show();
            return;
        }
        if (!summary.admin()) {
            panel.status().setText(R.string.updates_admin_only);
            panel.action(R.string.setup_guide_back, view -> close()).requestFocus();
            panel.show();
            return;
        }
        Button focus = null;

        panel.section(R.string.updates_core);
        var coreCard = card();
        Updates.Item coreItem = null;
        for (var item : summary.items()) if (item.core()) coreItem = item;
        if (coreItem != null) {
            focus = row(coreCard, coreItem);
        } else {
            String version = summary.coreVersion().isEmpty() ? "?" : summary.coreVersion();
            var casa = summary.casa();
            String detail = casa != null
                    ? activity.getString(R.string.updates_casa_available, casa.latest(), casa.installed())
                    : activity.getString(R.string.updates_core_with_casa);
            var button = casa == null ? null : rowButton(R.string.updates_install, true,
                    view -> openLink(casa.url()));
            addRow(coreCard, activity.getString(R.string.updates_core_version, version), detail, null, button);
            focus = button;
        }

        panel.section(R.string.updates_integrations);
        var others = card();
        int count = 0;
        for (var item : summary.items()) {
            if (item.core()) continue;
            var button = row(others, item);
            if (focus == null) focus = button;
            count++;
        }
        if (count == 0) addRow(others, activity.getString(R.string.updates_none), null, null, null);

        if (summary.restartNeeded()) {
            var warning = panel.status();
            warning.setText(R.string.updates_restart_needed);
            warning.setTextColor(0xff8a5a12);
            var shape = new GradientDrawable();
            shape.setColor(0xfffff1dd);
            shape.setCornerRadius(dp(20));
            warning.setBackground(shape);
            warning.setPadding(dp(16), dp(12), dp(16), dp(12));
        }
        var restart = summary.restartNeeded()
                ? panel.primaryAction(R.string.updates_restart, view -> confirmRestart())
                : panel.action(R.string.updates_restart, view -> confirmRestart());
        if (focus == null) focus = restart;
        panel.action(R.string.setup_guide_back, view -> close());
        panel.show();
        focus.requestFocus();

        boolean installing = false;
        for (var item : summary.items()) installing |= item.installing();
        if (installing) current.content.postDelayed(() -> {
            if (showing(current)) refresh();
        }, POLL_MS);
    }

    private Button row(LinearLayout card, Updates.Item item) {
        String detail;
        if (item.installing()) {
            detail = item.percent() >= 0 ? activity.getString(R.string.updates_installing_percent, item.percent())
                    : activity.getString(R.string.updates_installing);
        } else if (!item.installed().isEmpty() || !item.latest().isEmpty()) {
            detail = activity.getString(R.string.updates_versions, item.installed(), item.latest());
        } else {
            detail = null;
        }
        Button button = null;
        if (!item.installing()) {
            if (item.installable()) button = rowButton(R.string.updates_install, true, view -> install(item));
            else if (!item.releaseUrl().isEmpty())
                button = rowButton(R.string.updates_notes, false, view -> openLink(item.releaseUrl()));
        }
        ProgressBar progress = null;
        if (item.installing()) {
            progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            progress.setIndeterminate(item.percent() < 0);
            progress.setMax(100);
            if (item.percent() >= 0) progress.setProgress(item.percent());
            progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff2a6b3e));
        }
        addRow(card, item.title(), detail, progress, button);
        return button;
    }

    private LinearLayout card() {
        var card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        var shape = new GradientDrawable();
        shape.setColor(0xfffbf7f0);
        shape.setCornerRadius(dp(22));
        card.setBackground(shape);
        card.setPadding(dp(16), dp(6), dp(16), dp(6));
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = dp(8);
        placement.bottomMargin = dp(6);
        panel.content.addView(card, placement);
        return card;
    }

    private void addRow(LinearLayout card, String title, String detail, ProgressBar progress, Button button) {
        var row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        var texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        var name = new TextView(activity);
        name.setText(title);
        name.setTextColor(NordicPanel.INK);
        name.setTextSize(17);
        texts.addView(name);
        if (detail != null) {
            var line = new TextView(activity);
            line.setText(detail);
            line.setTextColor(0xff6e6556);
            line.setTextSize(14);
            texts.addView(line);
        }
        if (progress != null) {
            var placement = new LinearLayout.LayoutParams(-1, dp(10));
            placement.topMargin = dp(6);
            texts.addView(progress, placement);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        if (button != null) {
            var placement = new LinearLayout.LayoutParams(-2, -2);
            placement.setMarginStart(dp(12));
            row.addView(button, placement);
        }
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private Button rowButton(int label, boolean primary, View.OnClickListener listener) {
        var button = new Button(activity);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setMinHeight(dp(44));
        button.setMinimumHeight(dp(44));
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setStateListAnimator(null);
        int fill = primary ? NordicPanel.INK_BLUE : 0xffefe7da;
        int focused = primary ? 0xff46658b : 0xffded3c2;
        var states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, pill(focused));
        states.addState(new int[]{}, pill(fill));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33ffffff), states, null));
        button.setTextColor(primary ? 0xffffffff : NordicPanel.INK_BLUE);
        button.setOnClickListener(listener);
        return button;
    }

    private GradientDrawable pill(int color) {
        var shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(22));
        return shape;
    }

    private void install(Updates.Item item) {
        var current = panel;
        worker.execute(() -> {
            boolean started;
            try {
                var home = assistant.get();
                if (home == null) throw new IOException("No connection");
                STARTED.put(item.entityId(), android.os.SystemClock.elapsedRealtime());
                home.installUpdate(item.entityId());
                started = true;
            } catch (Exception failure) {
                STARTED.remove(item.entityId());
                started = false;
            }
            boolean ok = started;
            activity.runOnUiThread(() -> {
                if (!showing(current)) return;
                if (!ok) android.widget.Toast.makeText(activity, R.string.updates_install_failed,
                        android.widget.Toast.LENGTH_LONG).show();
                refresh();
            });
        });
        // Show progress right away; Home Assistant marks the entity as installing within a moment.
        current.content.postDelayed(() -> {
            if (showing(current)) refresh();
        }, 1500);
    }

    private void confirmRestart() {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.updates_restart_confirm_title)
                .setMessage(R.string.updates_restart_confirm)
                .setNegativeButton(R.string.updates_cancel, null)
                .setPositiveButton(R.string.updates_restart_confirm_action, (dialog, which) -> restart())
                .show();
    }

    private void restart() {
        panel = new NordicPanel(activity, R.string.updates_title, true).settingsLayout();
        var current = panel;
        var status = current.status();
        status.setText(R.string.updates_restarting);
        current.progress().setIndeterminate(true);
        current.action(R.string.setup_guide_back, view -> close()).requestFocus();
        current.show();
        restartStarted = android.os.SystemClock.elapsedRealtime();
        worker.execute(() -> {
            boolean sent;
            try {
                var home = assistant.get();
                if (home == null) throw new IOException("No connection");
                home.restartCore();
                sent = true;
            } catch (Exception refused) {
                sent = false;
            }
            boolean ok = sent;
            activity.runOnUiThread(() -> {
                if (!showing(current)) return;
                if (!ok) {
                    status.setText(R.string.updates_restart_failed);
                    return;
                }
                // Give Home Assistant time to stop before asking whether it is back.
                current.content.postDelayed(() -> waitForCore(current, status), 15_000);
            });
        });
    }

    private void waitForCore(NordicPanel current, TextView status) {
        if (!showing(current)) return;
        worker.execute(() -> {
            boolean back;
            try {
                var home = assistant.get();
                back = home != null && !home.coreVersion().isEmpty();
            } catch (Exception stillStarting) {
                back = false;
            }
            boolean ready = back;
            activity.runOnUiThread(() -> {
                if (!showing(current)) return;
                if (ready) {
                    android.widget.Toast.makeText(activity, R.string.updates_restarted,
                            android.widget.Toast.LENGTH_LONG).show();
                    refresh();
                } else if (android.os.SystemClock.elapsedRealtime() - restartStarted > RESTART_LIMIT_MS) {
                    status.setText(R.string.updates_restart_slow);
                } else {
                    current.content.postDelayed(() -> waitForCore(current, status), RESTART_POLL_MS);
                }
            });
        });
    }

    private void openLink(String url) {
        if (url == null || !url.startsWith("https://")) return;
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException noBrowser) {
            android.widget.Toast.makeText(activity, url, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int value) {
        return HomeVisual.dp(activity, value);
    }

    /** Puts (or removes) a small orange dot in the top corner of a header button. */
    static void markDot(View anchor, boolean on) {
        if (anchor == null) return;
        if (!on) {
            anchor.setForeground(null);
            return;
        }
        int size = HomeVisual.dp(anchor.getContext(), 11);
        var dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(ACCENT);
        dot.setStroke(HomeVisual.dp(anchor.getContext(), 2), 0xfffbf7f0);
        var layers = new android.graphics.drawable.LayerDrawable(new Drawable[]{dot});
        layers.setLayerSize(0, size, size);
        layers.setLayerGravity(0, Gravity.TOP | Gravity.END);
        int inset = HomeVisual.dp(anchor.getContext(), 4);
        layers.setLayerInsetTop(0, inset);
        layers.setLayerInsetEnd(0, inset);
        anchor.setForeground(layers);
    }

    /** A round orange badge for the end of a settings button: a number, or a dot when count is 0. */
    static void markButton(TextView button, int count) {
        button.setCompoundDrawablesRelative(null, null, new Badge(button.getContext(), count), null);
        button.setCompoundDrawablePadding(HomeVisual.dp(button.getContext(), 8));
    }

    private static final class Badge extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;
        private final int height;
        private final int width;

        Badge(Context context, int count) {
            label = count > 0 ? (count > 99 ? "99+" : String.valueOf(count)) : "";
            fill.setColor(ACCENT);
            text.setColor(0xffffffff);
            text.setTextSize(HomeVisual.dp(context, 13));
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setTextAlign(Paint.Align.CENTER);
            height = HomeVisual.dp(context, label.isEmpty() ? 10 : 22);
            width = label.isEmpty() ? height : Math.max(height, (int) text.measureText(label) + HomeVisual.dp(context, 14));
            setBounds(0, 0, width, height);
        }

        @Override public void draw(Canvas canvas) {
            var bounds = getBounds();
            float radius = bounds.height() / 2f;
            canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius, radius, fill);
            if (!label.isEmpty()) {
                float baseline = bounds.exactCenterY() - (text.descent() + text.ascent()) / 2f;
                canvas.drawText(label, bounds.exactCenterX(), baseline, text);
            }
        }

        @Override public int getIntrinsicWidth() { return width; }
        @Override public int getIntrinsicHeight() { return height; }
        @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); text.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { fill.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
