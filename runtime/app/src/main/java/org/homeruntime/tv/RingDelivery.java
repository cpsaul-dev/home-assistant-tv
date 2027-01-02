package org.homeruntime.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Verify bell delivery. Only ntfy uses a direct listener until verified. */
final class RingDelivery {
    private static final java.util.concurrent.ExecutorService worker=Executors.newSingleThreadExecutor();
    private static volatile String probe="", pendingRoute="", verified="";
    private static volatile long started;
    private static final String VERIFIED="verified_ring_route";
    private static final String CHECKED="verified_ring_time";

    private static String route(SharedPreferences p) {
        String bell=RingWatch.selected(p), mode=HomePush.mode(p);
        if (bell.isEmpty() || MobileChannel.MODE.equals(mode) || "off".equals(mode)) return "";
        return HomeConnection.scope(p)+":"+mode+":"+bell;
    }

    static boolean active(SharedPreferences p) {
        String route=route(p);
        if (route.isEmpty()) return false;
        if ("ntfy".equals(HomePush.mode(p))) return HomePush.connected() && route.equals(verified);
        long age=System.currentTimeMillis()-p.getLong(CHECKED,0);
        return age>=0 && age<86400000L && route.equals(p.getString(VERIFIED,""));
    }

    static synchronized void confirmed(SharedPreferences p) {
        String current=route(p);
        if (current.isEmpty()) return;
        probe="";
        pendingRoute="";
        p.edit().putString(VERIFIED,current).putLong(CHECKED,System.currentTimeMillis()).apply();
    }

    static synchronized void changed(Context c) {
        verified="";
        probe="";
        pendingRoute="";
        RingWatch.settings(c).edit().remove(VERIFIED).remove(CHECKED).apply();
        sync(c,true);
    }

    static synchronized void sync(Context c,boolean force) {
        var app=c.getApplicationContext();
        var p=RingWatch.settings(app);
        String scope=HomeConnection.scope(p);
        String route=route(p), mode=HomePush.mode(p);
        if (!force && (active(p) || route.isEmpty() ||
                (route.equals(pendingRoute) && SystemClock.elapsedRealtime()-started<60000))) return;
        if (!route.isEmpty() && "ntfy".equals(mode) && !HomePush.connected()) return;
        String challenge=UUID.randomUUID().toString();
        String bell=route.isEmpty() ? "" : RingWatch.selected(p);
        started=SystemClock.elapsedRealtime();
        probe=challenge;
        pendingRoute=route;
        worker.execute(() -> {
            try {
                if (!scope.equals(HomeConnection.scope(p)) || !challenge.equals(probe)) return;
                HomeConnection.open(p).bindBell(FirebaseAlerts.device(p),bell,mode,challenge);
            } catch (Exception offline) { Diagnostics.record(app,"fcm".equals(mode) ? "ring_fcm_unverified" : "ring_delivery_fallback"); }
        });
    }

    static synchronized void receive(Context c,JSONObject data,String channel) {
        var p=RingWatch.settings(c);
        String bell=data.optString("bell");
        if (bell.isEmpty() || !bell.equals(RingWatch.selected(p)) || !channel.equals(HomePush.mode(p))) return;
        if (data.has("probe")) {
            if (probe.isEmpty() || !probe.equals(data.optString("probe"))
                    || !pendingRoute.equals(route(p)) || SystemClock.elapsedRealtime()-started>10000
                    || !FirebaseAlerts.device(p).equals(data.optString("device"))) return;
            verified=pendingRoute;
            probe="";
            p.edit().putString(VERIFIED,verified).putLong(CHECKED,System.currentTimeMillis()).apply();
            c.stopService(new Intent(c,RingWatch.class));
            return;
        }
        RingWatch.deliver(c,bell,data.optLong("at"));
    }

    static void disconnected(Context c) {
        verified="";
        if ("ntfy".equals(HomePush.mode(RingWatch.settings(c)))) RingWatch.recover(c);
    }
}
