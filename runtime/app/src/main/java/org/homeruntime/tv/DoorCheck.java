package org.homeruntime.tv;

import android.app.Activity;
import android.app.Dialog;
import android.location.Location;
import android.location.LocationManager;
import android.os.*;
import java.util.concurrent.Executor;

/** One foreground request. A zone check can only skip the gesture, never the biometric. */
final class DoorCheck {
    private final Handler main = new Handler(Looper.getMainLooper());
    private CancellationSignal pending;
    private Dialog dialog;

    void cancel() {
        main.removeCallbacksAndMessages(null);
        if (pending != null) pending.cancel();
        pending = null;
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }

    void begin(Activity host, HomeAssistant server, Executor worker, int title, String label, boolean preview, Runnable verify) {
        begin(host,server,worker,null,title,label,preview,verify);
    }

    void begin(Activity host, HomeAssistant server, Executor worker, String source, int title, String label, boolean preview, Runnable verify) {
        if (pending != null || dialog != null || host.isFinishing() || host.isDestroyed()) return;
        var request = new CancellationSignal();
        pending = request;
        java.util.function.Consumer<Boolean> resolved = inside -> {
            if (request != pending) return;
            cancel();
            if (host.isFinishing() || host.isDestroyed()) return;
            if (inside && !preview) { verify.run(); return; }
            var sheet = source != null && host instanceof HomeActivity home ? new CardReturn(home,source) : new Dialog(host);
            dialog = sheet;
            var panel = new NordicPanel(host,title,true);
            panel.heading.setText(label);
            long deadline = SystemClock.elapsedRealtime() + (inside ? 10000 : 30000);
            Runnable next = () -> {
                if (sheet != dialog || !sheet.isShowing() || SystemClock.elapsedRealtime() >= deadline) return;
                cancel();
                verify.run();
            };
            if (inside) {
                panel.primaryAction(title,v -> next.run()).setFilterTouchesWhenObscured(true);
            } else {
                panel.status().setText(host.getString(R.string.door_slide_verify,host.getText(title)));
                var slider = new DoorSlide(host);
                slider.onComplete(next);
                panel.content.addView(slider,new android.widget.LinearLayout.LayoutParams(-1,HomeVisual.dp(host,64)));
            }
            panel.navigationAction(android.R.string.cancel,v -> sheet.dismiss());
            sheet.setOnDismissListener(d -> { if (dialog == sheet) cancel(); });
            panel.showCompactDialog(sheet);
            main.postDelayed(sheet::dismiss,inside ? 10000 : 30000);
        };
        Runnable reinforce = () -> resolved.accept(false);
        var manager = host.getSystemService(LocationManager.class);
        var prefs = RingWatch.settings(host);
        if (Build.VERSION.SDK_INT < 30 || manager == null || !prefs.getBoolean("use_home_location",false)
                || host.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            reinforce.run();
            return;
        }
        main.postDelayed(reinforce,4000);
        try {
            manager.getCurrentLocation(LocationManager.NETWORK_PROVIDER,request,host.getMainExecutor(),fix -> {
                if (request != pending) return;
                if (!fresh(fix)) { reinforce.run(); return; }
                worker.execute(() -> {
                    boolean near = false;
                    try {
                        var zone = server.homeZone();
                        float[] distance = new float[1];
                        Location.distanceBetween(fix.getLatitude(),fix.getLongitude(),zone.latitude(),zone.longitude(),distance);
                        near = insideZone(zone.latitude(),zone.longitude(),zone.radius(),distance[0],fix.getAccuracy());
                    } catch (java.io.IOException | org.json.JSONException | IllegalArgumentException ignored) {
                        // Require the gesture when Home Assistant cannot confirm its zone.
                    }
                    boolean inside = near;
                    main.post(() -> {
                        if (request != pending) return;
                        if (!inside || !fresh(fix) || !prefs.getBoolean("use_home_location",false)) reinforce.run();
                        else resolved.accept(true);
                    });
                });
            });
        } catch (IllegalArgumentException | SecurityException unavailable) { reinforce.run(); }
    }

    private static boolean fresh(Location fix) {
        if (fix == null || !fix.hasAccuracy() || fix.isFromMockProvider()) return false;
        long age = SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos();
        return recent(age);
    }

    static boolean recent(long ageNanos) {
        return ageNanos >= 0 && ageNanos <= 15_000_000_000L;
    }

    static boolean insideZone(double latitude, double longitude, double radius, double distance, double accuracy) {
        return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180
                && Double.isFinite(radius) && radius > 0 && distance >= 0 && accuracy > 0
                && distance + 2 * accuracy < radius;
    }
}
