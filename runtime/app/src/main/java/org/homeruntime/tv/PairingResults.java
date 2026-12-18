package org.homeruntime.tv;

import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/** Short-lived registry comparison, independent of dashboard entities and device classes. */
final class PairingResults {
    private final HomeActivity activity;
    private final HomeAssistant server;
    private final Executor worker;
    private final NordicPanel panel;
    private final TextView message;
    private final LinearLayout rows;
    private final Runnable back;
    private List<HomeAssistant.RegisteredDevice> shown = List.of();
    private int generation;

    PairingResults(HomeActivity activity, HomeAssistant server, Executor worker, NordicPanel panel, Runnable back) {
        this.activity = activity;
        this.server = server;
        this.worker = worker;
        this.panel = panel;
        this.back = back;
        message = panel.status();
        if (activity.savedBackdrop() != 0) panel.foregroundText(message);
        message.setVisibility(View.GONE);
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(rows);
        panel.action(R.string.pairing_registry, view -> activity.showDeviceRegistry(back));
        rows.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) { generation++; }
        });
    }

    static Set<String> capture(HomeActivity activity, HomeAssistant server) {
        try {
            return server.pairingRegistry().stream().map(HomeAssistant.RegisteredDevice::id).collect(Collectors.toSet());
        } catch (Exception unavailable) {
            Diagnostics.record(activity, "pairing_inventory_unavailable");
            return null;
        }
    }

    static List<HomeAssistant.RegisteredDevice> additions(Set<String> before, List<HomeAssistant.RegisteredDevice> now) {
        if (before == null) return List.of();
        return now.stream().filter(device -> !before.contains(device.id())).collect(Collectors.toList());
    }

    void watch(Set<String> before, boolean zigbee) {
        int ticket = ++generation;
        shown = List.of();
        rows.removeAllViews();
        message.setVisibility(View.VISIBLE);
        message.setText(before == null ? R.string.pairing_no_baseline : R.string.pairing_watching);
        if (before == null) return;
        long deadline = SystemClock.elapsedRealtime() + (zigbee ? 80_000 : 35_000);
        rows.post(() -> poll(ticket, before, deadline));
    }

    private boolean active(int ticket) {
        return generation == ticket && !activity.isDestroyed() && rows.isAttachedToWindow()
                && activity.usesConnection(server);
    }

    private void poll(int ticket, Set<String> before, long deadline) {
        if (!active(ticket)) return;
        if (!activity.getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            if (SystemClock.elapsedRealtime() < deadline) rows.postDelayed(() -> poll(ticket, before, deadline), 2000);
            else if (shown.isEmpty()) message.setText(R.string.pairing_none);
            return;
        }
        worker.execute(() -> {
            List<HomeAssistant.RegisteredDevice> result;
            try {
                result = additions(before, server.pairingRegistry());
            } catch (Exception unavailable) {
                result = null;
            }
            var found = result;
            activity.runOnUiThread(() -> {
                if (!active(ticket)) return;
                boolean done = SystemClock.elapsedRealtime() >= deadline;
                if (found != null && !found.isEmpty() && !found.equals(shown)) {
                    if (shown.isEmpty()) Diagnostics.record(activity, "pairing_registry_added");
                    shown = found;
                    rows.removeAllViews();
                    for (var device : found) activity.registeredRow(panel, rows, server, device, back);
                }
                if (!shown.isEmpty()) message.setText(R.string.pairing_found);
                else if (found == null) message.setText(R.string.home_registry_unavailable);
                else message.setText(done ? R.string.pairing_none : R.string.pairing_watching);
                if (!done) rows.postDelayed(() -> poll(ticket, before, deadline), 4000);
                else if (shown.isEmpty()) Diagnostics.record(activity, found == null
                        ? "pairing_inventory_unavailable" : "pairing_no_new_registration");
            });
        });
    }
}
