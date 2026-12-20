package org.homeruntime.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.io.IOException;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Reconcile only an already paired, automation-backed lock. Never switch to direct unlock. */
final class DoorRules {
    private static final java.util.concurrent.Executor IO = Executors.newSingleThreadExecutor();
    private static volatile int generation;
    private static long lastCheck = -1;

    private DoorRules() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("door_rules", Context.MODE_PRIVATE);
    }

    static boolean paused(Context context) {
        return prefs(context).getBoolean("paused", false);
    }

    static void reset(Context context) {
        generation++;
        lastCheck = -1;
        prefs(context).edit().clear().apply();
    }

    static boolean matches(JSONObject config, String lock) {
        Object raw = config.opt(config.has("triggers") ? "triggers" : "trigger");
        JSONArray triggers = raw instanceof JSONArray array ? array : new JSONArray().put(raw);
        for (int i = 0; i < triggers.length(); i++) {
            var trigger = triggers.optJSONObject(i);
            if (trigger == null || !trigger.optBoolean("enabled", true)) continue;
            var data = trigger.optJSONObject("event_data");
            Object type = trigger.opt("event_type");
            boolean proximity = DoorProximity.AUTOMATION_EVENT.equals(type);
            if (type instanceof JSONArray types) {
                for (int n = 0; n < types.length(); n++) {
                    proximity |= DoorProximity.AUTOMATION_EVENT.equals(types.optString(n));
                }
            }
            if (proximity && data != null && lock.equals(data.optString("entity_id"))) return true;
        }
        return false;
    }

    static void refresh(Context context, HomeAssistant server, String scope, boolean force) {
        var lock = DoorProximity.binding(context);
        if (server == null || lock == null || !scope.equals(lock.scope())
                || !DoorProximity.usesAutomation(context, lock)) return;
        long now = SystemClock.elapsedRealtime();
        if (!force && lastCheck >= 0 && now - lastCheck < 30_000) return;
        lastCheck = now;
        int ticket = ++generation;
        var app = context.getApplicationContext();
        IO.execute(() -> {
            if (ticket != generation) return;
            try {
                var entries = new java.util.ArrayList<>(server.automationCatalog(30_000));
                String known = prefs(app).getString("matched", "");
                entries.sort(java.util.Comparator.comparing(entry -> !known.equals(entry.configId())));
                String found = "";
                boolean complete = true;
                for (var entry : entries) {
                    if (ticket != generation) return;
                    if (!HomeAssistant.isAutomation(entry.id()) || !"on".equals(entry.state())
                            || entry.configId().isEmpty()) continue;
                    try {
                        if (matches(server.automationConfig(entry.configId()), lock.id())) {
                            found = entry.configId();
                            break;
                        }
                    } catch (IOException | JSONException | IllegalArgumentException unavailable) {
                        complete = false;
                    }
                }
                if (!complete && found.isEmpty()) return;
                String match = found;
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (ticket != generation || !lock.equals(DoorProximity.binding(app))
                            || !DoorProximity.usesAutomation(app, lock)) return;
                    boolean wasPaused = paused(app);
                    prefs(app).edit().putBoolean("paused", match.isEmpty()).putString("matched", match).apply();
                    if (wasPaused != match.isEmpty()) DoorArrival.resume(app);
                });
            } catch (IOException | JSONException unavailable) {
                // A failed catalogue read is not proof of deletion.
                android.util.Log.i(DoorArrival.LOG, "automation_sync_unavailable");
            }
        });
    }
}
